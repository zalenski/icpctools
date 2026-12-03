package org.icpc.tools.presentation.contest.internal.presentations.photobooth;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import javax.imageio.ImageIO;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class CameraLockTest {
	@Test
	public void defaultLockFileIsInTheWorkingDirectory() {
		Path path = CameraLock.defaultPath();
		assertEquals(CameraLock.FILE_NAME, path.getFileName().toString());
		assertEquals(Path.of(System.getProperty("user.dir")), path.getParent());
	}

	@Test
	public void flockIsCreatedImmediatelyAndIsExclusive() throws Exception {
		Path dir = Files.createTempDirectory("photobooth-flock");
		String previousDir = System.getProperty("user.dir");
		System.setProperty("user.dir", dir.toAbsolutePath().toString());
		CameraLock first = null;
		try {
			Path path = CameraLock.defaultPath();
			assertEquals(dir.toAbsolutePath().resolve(CameraLock.FILE_NAME), path);
			assertTrue(!Files.exists(path));

			long started = System.nanoTime();
			first = CameraLock.tryAcquireFlock(path);
			long elapsedMs = (System.nanoTime() - started) / 1_000_000L;
			assertNotNull(first);
			assertTrue(Files.isRegularFile(path));
			assertTrue("lock waited " + elapsedMs + "ms", elapsedMs < 1000L);

			long blockedAt = System.nanoTime();
			CameraLock second = CameraLock.tryAcquireFlock(path);
			long blockedMs = (System.nanoTime() - blockedAt) / 1_000_000L;
			assertNull(second);
			assertTrue("contended lock waited " + blockedMs + "ms", blockedMs < 1000L);

			Process held = new ProcessBuilder("flock", "-n", path.toString(), "-c", "true").start();
			assertTrue(held.waitFor(5, TimeUnit.SECONDS));
			assertTrue(held.exitValue() != 0);
		} finally {
			if (first != null) {
				first.close();
			}
			System.setProperty("user.dir", previousDir);
		}

		Path path = dir.resolve(CameraLock.FILE_NAME);
		Process free = new ProcessBuilder("flock", "-n", path.toString(), "-c", "true").start();
		assertTrue(free.waitFor(5, TimeUnit.SECONDS));
		assertEquals(0, free.exitValue());
		CameraLock again = CameraLock.tryAcquireFlock(path);
		try {
			assertNotNull(again);
		} finally {
			if (again != null) {
				again.close();
			}
			Files.deleteIfExists(path);
			Files.deleteIfExists(dir);
		}
	}

	@Test
	public void plainFileLockIsExclusive() throws Exception {
		Path path = Files.createTempDirectory("photobooth-filelock").resolve(CameraLock.FILE_NAME);
		CameraLock first = CameraLock.tryAcquireFile(path);
		try {
			assertNotNull(first);
			assertTrue(Files.isRegularFile(path));
			assertNull(CameraLock.tryAcquireFile(path));
		} finally {
			if (first != null) {
				first.close();
			}
		}
		CameraLock again = CameraLock.tryAcquireFile(path);
		try {
			assertNotNull(again);
		} finally {
			again.close();
		}
	}
}
