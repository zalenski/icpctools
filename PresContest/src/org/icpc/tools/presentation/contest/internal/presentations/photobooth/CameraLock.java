package org.icpc.tools.presentation.contest.internal.presentations.photobooth;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * Exclusive camera ownership. On Linux and macOS this is {@code flock(2)} through the Java 25
 * foreign function interface, on a lock file that is created if it is missing. A test run, with
 * nobody else holding the lock, acquires it immediately. Ansible should flock the same file and
 * leave the camera alone while this presentation holds it. Closing the presentation unlocks the
 * file so ordinary streaming can resume.
 * <p>
 * Windows has no {@code flock(2)}. There the same path is held with a {@link FileLock}.
 * The default path is {@code /tmp/icpc-camera.lock} (or the temp directory on Windows).
 */
public final class CameraLock implements AutoCloseable {
	static final int LOCK_EX = 2;
	static final int LOCK_NB = 4;
	static final int LOCK_UN = 8;

	private final Path path;
	private final MethodHandle flock;
	private final MethodHandle closeFd;
	private int fd = -1;
	private FileChannel channel;
	private FileLock fileLock;

	private CameraLock(Path path, MethodHandle flock, MethodHandle closeFd, int fd) {
		this.path = path;
		this.flock = flock;
		this.closeFd = closeFd;
		this.fd = fd;
	}

	private CameraLock(Path path, FileChannel channel, FileLock fileLock) {
		this.path = path;
		this.flock = null;
		this.closeFd = null;
		this.channel = channel;
		this.fileLock = fileLock;
	}

	public static boolean windows() {
		return System.getProperty("os.name", "").toLowerCase().contains("win");
	}

	public static Path defaultPath() {
		if (windows()) {
			return Path.of(System.getProperty("java.io.tmpdir"), "icpc-camera.lock");
		}
		return Path.of("/tmp/icpc-camera.lock");
	}

	/** @return the lock, or null when another process already holds it */
	public static CameraLock tryAcquire(Path path) throws IOException {
		if (windows()) {
			return tryAcquireFile(path);
		}
		return tryAcquireFlock(path);
	}

	static CameraLock tryAcquireFlock(Path path) throws IOException {
		if (path == null) {
			throw new IOException("No camera lock path");
		}
		Path parent = path.getParent();
		if (parent != null) {
			Files.createDirectories(parent);
		}
		Native nativeFlock = Native.get();
		int flags = openFlags();
		int fd;
		try (Arena arena = Arena.ofConfined()) {
			MemorySegment cPath = arena.allocateFrom(path.toString());
			try {
				fd = (int) nativeFlock.open.invokeExact(cPath, flags, 0666);
			} catch (Throwable t) {
				throw new IOException("Could not open " + path, t);
			}
		}
		if (fd < 0) {
			throw new IOException("Could not open " + path);
		}
		int rc;
		try {
			rc = (int) nativeFlock.flock.invokeExact(fd, LOCK_EX | LOCK_NB);
		} catch (Throwable t) {
			nativeClose(nativeFlock.close, fd);
			throw new IOException("flock failed for " + path, t);
		}
		if (rc != 0) {
			nativeClose(nativeFlock.close, fd);
			return null;
		}
		return new CameraLock(path, nativeFlock.flock, nativeFlock.close, fd);
	}

	static CameraLock tryAcquireFile(Path path) throws IOException {
		if (path == null) {
			throw new IOException("No camera lock path");
		}
		Path parent = path.getParent();
		if (parent != null) {
			Files.createDirectories(parent);
		}
		FileChannel channel = FileChannel.open(path, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
				StandardOpenOption.READ);
		FileLock lock;
		try {
			lock = channel.tryLock();
		} catch (OverlappingFileLockException e) {
			channel.close();
			return null;
		}
		if (lock == null) {
			channel.close();
			return null;
		}
		return new CameraLock(path, channel, lock);
	}

	public Path path() {
		return path;
	}

	@Override
	public void close() throws IOException {
		if (fd >= 0) {
			int held = fd;
			fd = -1;
			try {
				int rc = (int) flock.invokeExact(held, LOCK_UN);
				if (rc != 0) {
					nativeClose(closeFd, held);
					throw new IOException("Could not unlock " + path);
				}
			} catch (IOException e) {
				throw e;
			} catch (Throwable t) {
				nativeClose(closeFd, held);
				throw new IOException("Could not unlock " + path, t);
			}
			nativeClose(closeFd, held);
		}
		if (fileLock != null) {
			fileLock.release();
			fileLock = null;
		}
		if (channel != null) {
			channel.close();
			channel = null;
		}
	}

	private static void nativeClose(MethodHandle close, int fd) throws IOException {
		try {
			int rc = (int) close.invokeExact(fd);
			if (rc != 0) {
				throw new IOException("Could not close the camera lock");
			}
		} catch (IOException e) {
			throw e;
		} catch (Throwable t) {
			throw new IOException("Could not close the camera lock", t);
		}
	}

	private static int openFlags() {
		String os = System.getProperty("os.name", "").toLowerCase();
		if (os.contains("mac")) {
			int oRdwr = 0x2;
			int oCreat = 0x200;
			int oCloexec = 0x1000000;
			return oRdwr | oCreat | oCloexec;
		}
		int oRdwr = 0x2;
		int oCreat = 0x40;
		int oCloexec = 0x80000;
		return oRdwr | oCreat | oCloexec;
	}

	private static final class Native {
		final MethodHandle open;
		final MethodHandle flock;
		final MethodHandle close;
		private static Native instance;

		private Native(MethodHandle open, MethodHandle flock, MethodHandle close) {
			this.open = open;
			this.flock = flock;
			this.close = close;
		}

		static synchronized Native get() throws IOException {
			if (instance == null) {
				instance = load();
			}
			return instance;
		}

		private static Native load() throws IOException {
			Linker linker = Linker.nativeLinker();
			SymbolLookup libc = linker.defaultLookup();
			MemorySegment openSymbol = libc.find("open").orElseThrow(() -> new IOException("libc open is missing"));
			MemorySegment flockSymbol = libc.find("flock").orElseThrow(() -> new IOException("libc flock is missing"));
			MemorySegment closeSymbol = libc.find("close").orElseThrow(() -> new IOException("libc close is missing"));
			MethodHandle open = linker.downcallHandle(openSymbol,
					FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT,
							ValueLayout.JAVA_INT),
					Linker.Option.firstVariadicArg(2));
			MethodHandle flock = linker.downcallHandle(flockSymbol,
					FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT));
			MethodHandle close = linker.downcallHandle(closeSymbol,
					FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT));
			return new Native(open, flock, close);
		}
	}
}
