package org.icpc.tools.cds.photobooth;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.Set;

import org.icpc.tools.cds.CDSConfig;
import org.icpc.tools.contest.Trace;

/**
 * Captured files live in {@code photobooth/<session>/} next to {@code present/}, or in the folder
 * named by the {@code photobooth} attribute of {@code cdsConfig.xml}. A path inside {@code present/}
 * is refused. Each upload is written to its own temporary file and moved into place, with no lock
 * around the write, so uploads proceed in parallel.
 */
public final class PhotoboothStore {
	static final String DEFAULT_SESSION = "default";

	/**
	 * Owner read/write and group read. Personal photos should not be world readable. The mode is
	 * set when the temp file is created, so the move into place keeps it. A umask can only remove
	 * bits, and 022 does not change 640.
	 */
	private static final Set<PosixFilePermission> PERMISSIONS = Collections
			.unmodifiableSet(PosixFilePermissions.fromString("rw-r-----"));

	private final Path root;
	private final Object lock = new Object();
	private final PhotoboothRate rate = new PhotoboothRate();
	private String session = DEFAULT_SESSION;

	public PhotoboothStore(Path root) {
		this.root = root.toAbsolutePath().normalize();
		loadSettings();
	}

	private static volatile PhotoboothStore instance;

	public static PhotoboothStore get() {
		Path root = configuredRoot();
		if (root == null) {
			throw new IllegalStateException("CDS configuration is not available");
		}
		PhotoboothStore local = instance;
		if (local != null && local.root.equals(root)) {
			return local;
		}
		synchronized (PhotoboothStore.class) {
			if (instance == null || !instance.root.equals(root)) {
				instance = new PhotoboothStore(root);
			}
			return instance;
		}
	}

	static Path configuredRoot() {
		CDSConfig config = CDSConfig.getInstance();
		if (config == null || CDSConfig.getFolder() == null) {
			return null;
		}
		return chooseRoot(CDSConfig.getFolder().toPath(), config.getPhotoboothPath());
	}

	/** The storage folder. An override that lands in {@code present/} falls back to the default. */
	public static Path chooseRoot(Path configFolder, String override) {
		Path folder = configFolder.toAbsolutePath().normalize();
		Path present = folder.resolve("present").normalize();
		Path chosen;
		if (override == null || override.trim().isEmpty()) {
			chosen = folder.resolve("photobooth");
		} else {
			Path path = Path.of(override.trim());
			if (!path.isAbsolute()) {
				path = folder.resolve(path);
			}
			chosen = path;
		}
		chosen = chosen.toAbsolutePath().normalize();
		if (chosen.startsWith(present)) {
			Trace.trace(Trace.ERROR, "Photobooth path is inside present/; using photobooth/ next to it");
			return folder.resolve("photobooth").normalize();
		}
		return chosen;
	}

	public Path root() {
		return root;
	}

	public PhotoboothRate rateLimit() {
		return rate;
	}

	public long getBytesPerSecond() {
		return rate.getBytesPerSecond();
	}

	public void setBytesPerSecond(long bytesPerSecond) {
		rate.setBytesPerSecond(bytesPerSecond);
		synchronized (lock) {
			saveSettings();
		}
		if (bytesPerSecond == 0L) {
			Trace.trace(Trace.USER, "Photobooth upload rate is unlimited");
		} else {
			Trace.trace(Trace.USER, "Photobooth upload rate is " + bytesPerSecond + " bytes/s");
		}
	}

	public String session() {
		synchronized (lock) {
			return session;
		}
	}

	/** @return false when the name is empty, reserved, or not a single safe path segment */
	public boolean setSession(String name) {
		String safe = sanitizeSession(name);
		if (safe == null) {
			return false;
		}
		synchronized (lock) {
			session = safe;
			saveSettings();
		}
		Trace.trace(Trace.USER, "Photobooth session is " + safe);
		return true;
	}

	public static String sanitizeSession(String raw) {
		if (raw == null) {
			return null;
		}
		String name = raw.trim();
		if (name.length() < 1 || name.length() > 64) {
			return null;
		}
		if (!isAlnum(name.charAt(0))) {
			return null;
		}
		for (int i = 1; i < name.length(); i++) {
			char ch = name.charAt(i);
			if (!isAlnum(ch) && ch != '_' && ch != '-') {
				return null;
			}
		}
		if (name.equals("session") || name.equals("rate")) {
			return null;
		}
		return name;
	}

	public static String sanitizeFileName(String raw) {
		if (raw == null) {
			return null;
		}
		String name = raw.trim();
		if (name.isEmpty() || name.length() > 200 || name.startsWith(".")) {
			return null;
		}
		if (name.contains("..") || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0) {
			return null;
		}
		int dot = name.lastIndexOf('.');
		if (dot <= 0 || dot == name.length() - 1) {
			return null;
		}
		for (int i = 0; i < name.length(); i++) {
			char ch = name.charAt(i);
			if (!isAlnum(ch) && ch != '_' && ch != '-' && ch != '.') {
				return null;
			}
		}
		return name;
	}

	private static boolean isAlnum(char ch) {
		if (ch >= 'a' && ch <= 'z') {
			return true;
		}
		if (ch >= 'A' && ch <= 'Z') {
			return true;
		}
		return ch >= '0' && ch <= '9';
	}

	/**
	 * Read the body straight into a temporary file in the active session, pacing with the shared
	 * rate, then move it onto the final name. The session is the one active when the upload starts.
	 *
	 * @return false when the filename is rejected
	 */
	public boolean write(String filename, InputStream in) throws IOException {
		String safe = sanitizeFileName(filename);
		if (safe == null) {
			return false;
		}
		String sessionName = session();
		Path dir = root.resolve(sessionName).normalize();
		if (!dir.startsWith(root)) {
			throw new IOException("Rejected session path");
		}
		Files.createDirectories(dir);
		Path realRoot = root.toRealPath();
		Path realDir = dir.toRealPath();
		if (!realDir.startsWith(realRoot)) {
			throw new IOException("Rejected photobooth directory");
		}
		Path target = dir.resolve(safe).normalize();
		if (!target.startsWith(dir)) {
			return false;
		}
		Path tmp = createTempFile(dir, ".part-", ".tmp");
		boolean moved = false;
		try {
			try (OutputStream out = Files.newOutputStream(tmp)) {
				byte[] buf = new byte[8192];
				int n;
				while ((n = in.read(buf)) != -1) {
					rate.consume(n);
					out.write(buf, 0, n);
				}
			}
			moveIntoPlace(tmp, target);
			moved = true;
			Trace.trace(Trace.USER, "Photobooth stored " + sessionName + "/" + safe);
			return true;
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException("Photobooth upload interrupted", e);
		} finally {
			if (!moved) {
				Files.deleteIfExists(tmp);
			}
		}
	}

	private static Path createTempFile(Path dir, String prefix, String suffix) throws IOException {
		if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
			return Files.createTempFile(dir, prefix, suffix, PosixFilePermissions.asFileAttribute(PERMISSIONS));
		}
		return Files.createTempFile(dir, prefix, suffix);
	}

	private static void moveIntoPlace(Path tmp, Path target) throws IOException {
		try {
			Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
		} catch (AtomicMoveNotSupportedException e) {
			Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	public List<String> sessions() throws IOException {
		List<String> names = new ArrayList<>();
		if (Files.isDirectory(root)) {
			try (DirectoryStream<Path> stream = Files.newDirectoryStream(root)) {
				for (Path path : stream) {
					if (!Files.isDirectory(path)) {
						continue;
					}
					String name = path.getFileName().toString();
					if (sanitizeSession(name) != null) {
						names.add(name);
					}
				}
			}
		}
		String active = session();
		if (!names.contains(active)) {
			names.add(active);
		}
		Collections.sort(names);
		return names;
	}

	/** @return null when the session name is illegal or the directory does not exist */
	public List<StoredFile> files(String sessionName) throws IOException {
		String safe = sanitizeSession(sessionName);
		if (safe == null) {
			return null;
		}
		Path dir = root.resolve(safe).normalize();
		if (!dir.startsWith(root) || !Files.isDirectory(dir)) {
			return null;
		}
		List<StoredFile> found = new ArrayList<>();
		try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
			for (Path path : stream) {
				String name = path.getFileName().toString();
				if (name.startsWith(".") || !Files.isRegularFile(path)) {
					continue;
				}
				if (sanitizeFileName(name) == null) {
					continue;
				}
				found.add(new StoredFile(name, Files.size(path)));
			}
		}
		Collections.sort(found, (a, b) -> a.name.compareTo(b.name));
		return found;
	}

	/** @return null when the name is illegal or the file is not a regular file in the session */
	public Path file(String sessionName, String filename) throws IOException {
		String safeSession = sanitizeSession(sessionName);
		String safeName = sanitizeFileName(filename);
		if (safeSession == null || safeName == null) {
			return null;
		}
		Path dir = root.resolve(safeSession).normalize();
		Path target = dir.resolve(safeName).normalize();
		if (!dir.startsWith(root) || !target.startsWith(dir) || !Files.isRegularFile(target)) {
			return null;
		}
		Path realRoot = root.toRealPath();
		Path real = target.toRealPath();
		if (!real.startsWith(realRoot)) {
			return null;
		}
		return target;
	}

	private void loadSettings() {
		Path file = root.resolve(".settings");
		if (!Files.isRegularFile(file)) {
			return;
		}
		Properties props = new Properties();
		try (InputStream in = Files.newInputStream(file)) {
			props.load(in);
		} catch (IOException e) {
			Trace.trace(Trace.WARNING, "Could not read photobooth settings", e);
			return;
		}
		String savedSession = sanitizeSession(props.getProperty("session"));
		if (savedSession != null) {
			session = savedSession;
		}
		String savedRate = props.getProperty("rate");
		if (savedRate != null) {
			try {
				long value = Long.parseLong(savedRate.trim());
				if (value >= 0L) {
					rate.setBytesPerSecond(value);
				}
			} catch (NumberFormatException e) {
				// keep unlimited
			}
		}
	}

	private void saveSettings() {
		try {
			Files.createDirectories(root);
			Properties props = new Properties();
			props.setProperty("session", session);
			props.setProperty("rate", Long.toString(rate.getBytesPerSecond()));
			try (OutputStream out = Files.newOutputStream(root.resolve(".settings"))) {
				props.store(out, "photobooth");
			}
		} catch (IOException e) {
			Trace.trace(Trace.ERROR, "Could not save photobooth settings", e);
		}
	}

	public static final class StoredFile {
		public final String name;
		public final long bytes;

		StoredFile(String name, long bytes) {
			this.name = name;
			this.bytes = bytes;
		}
	}
}
