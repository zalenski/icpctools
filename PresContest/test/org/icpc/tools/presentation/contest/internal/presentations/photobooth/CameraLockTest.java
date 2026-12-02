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
	public void defaultLockFileIsStable() {
		if (CameraLock.windows()) {
			assertTrue(CameraLock.defaultPath().getFileName().toString().equals("icpc-camera.lock"));
		} else {
			assertEquals(Path.of("/tmp/icpc-camera.lock"), CameraLock.defaultPath());
		}
	}

	@Test
	public void flockIsCreatedImmediatelyAndIsExclusive() throws Exception {
		Path dir = Files.createTempDirectory("photobooth-flock");
		Path path = dir.resolve("nested").resolve("camera.lock");
		assertTrue(!Files.exists(path));

		long started = System.nanoTime();
		CameraLock first = CameraLock.tryAcquireFlock(path);
		long elapsedMs = (System.nanoTime() - started) / 1_000_000L;
		try {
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
		}

		Process free = new ProcessBuilder("flock", "-n", path.toString(), "-c", "true").start();
		assertTrue(free.waitFor(5, TimeUnit.SECONDS));
		assertEquals(0, free.exitValue());
		CameraLock again = CameraLock.tryAcquire(path);
		try {
			assertNotNull(again);
		} finally {
			if (again != null) {
				again.close();
			}
		}
	}

	@Test
	public void plainFileLockIsExclusive() throws Exception {
		Path path = Files.createTempDirectory("photobooth-filelock").resolve("camera.lock");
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
