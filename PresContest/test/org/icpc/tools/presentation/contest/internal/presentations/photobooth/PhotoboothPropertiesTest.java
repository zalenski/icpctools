package org.icpc.tools.presentation.contest.internal.presentations.photobooth;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

import org.junit.After;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class PhotoboothPropertiesTest {
	@After
	public void clearLockPath() {
		PhotoboothPresentation.resetConfiguredLockPath();
	}

	@Test
	public void captureWithoutATimestampStartsImmediately() {
		PhotoboothProperties.Parsed photo = PhotoboothProperties.parse("photo");
		assertEquals(PhotoboothProperties.Action.CAPTURE, photo.action);
		assertEquals(PhotoboothCountdown.Kind.PHOTO, photo.kind);
		assertNull(photo.captureAtMs);

		PhotoboothProperties.Parsed clip = PhotoboothProperties.parse("  CLIP:  ");
		assertEquals(PhotoboothCountdown.Kind.CLIP, clip.kind);
		assertNull(clip.captureAtMs);
	}

	@Test
	public void timestampsAcceptMillisSecondsAndIso() {
		PhotoboothProperties.Parsed millis = PhotoboothProperties.parse("photo:1700000000000");
		assertEquals(Long.valueOf(1_700_000_000_000L), millis.captureAtMs);

		PhotoboothProperties.Parsed seconds = PhotoboothProperties.parse("clip:1700000000");
		assertEquals(Long.valueOf(1_700_000_000_000L), seconds.captureAtMs);

		long expected = Instant.parse("2026-12-02T22:00:00Z").toEpochMilli();
		PhotoboothProperties.Parsed iso = PhotoboothProperties.parse("photo:2026-12-02T22:00:00Z");
		assertEquals(Long.valueOf(expected), iso.captureAtMs);

		PhotoboothProperties.Parsed local = PhotoboothProperties.parse("photo:2026-12-02T22:00:00");
		assertEquals(Long.valueOf(expected), local.captureAtMs);
	}

	@Test
	public void badCaptureValuesAreIgnored() {
		assertEquals(PhotoboothProperties.Action.IGNORED, PhotoboothProperties.parse(null).action);
		assertEquals(PhotoboothProperties.Action.IGNORED, PhotoboothProperties.parse("").action);
		assertEquals(PhotoboothProperties.Action.IGNORED, PhotoboothProperties.parse("photo:soon").action);
		assertEquals(PhotoboothProperties.Action.IGNORED, PhotoboothProperties.parse("picture:1").action);
		assertEquals(PhotoboothProperties.Action.IGNORED, PhotoboothProperties.parse("preview:maybe").action);
		assertEquals(PhotoboothProperties.Action.IGNORED, PhotoboothProperties.parse("source:").action);
		assertEquals(PhotoboothProperties.Action.IGNORED, PhotoboothProperties.parse("dir:").action);
	}

	@Test
	public void previewSourceDirectoryAndLock() {
		assertTrue(PhotoboothProperties.parse("preview:on").preview.booleanValue());
		assertTrue(PhotoboothProperties.parse("preview:TRUE").preview.booleanValue());
		assertFalse(PhotoboothProperties.parse("preview:off").preview.booleanValue());
		assertFalse(PhotoboothProperties.parse("preview:false").preview.booleanValue());

		assertEquals("udp://@127.0.0.1:5000", PhotoboothProperties.parse("source:udp://@127.0.0.1:5000").text);
		assertEquals("v4l2:///dev/video2", PhotoboothProperties.parse("source:v4l2:///dev/video2").text);
		assertEquals("/tmp/photobooth", PhotoboothProperties.parse("dir:/tmp/photobooth").text);
		assertEquals("/tmp/custom.lock", PhotoboothProperties.parse("lock:/tmp/custom.lock").text);
	}

	@Test
	public void presentationKeepsTheParsedChoices() {
		PhotoboothPresentation presentation = new PhotoboothPresentation();
		assertTrue(presentation.previewOn());
		assertEquals(PhotoboothStream.defaultMrl(), presentation.source());
		assertEquals(PhotoboothFiles.defaultDirectory(), presentation.directory());
		assertEquals(CameraLock.defaultPath(), presentation.cameraLockPath());

		presentation.setProperty("lightMode:light");
		assertTrue(presentation.isLightMode());
		presentation.setProperty("preview:off");
		assertFalse(presentation.previewOn());
		presentation.setProperty("source:file:///tmp/photobooth-test.mp4");
		assertEquals("file:///tmp/photobooth-test.mp4", presentation.source());
		presentation.setProperty("dir:/tmp/photobooth-out");
		assertEquals(Path.of("/tmp/photobooth-out"), presentation.directory());
		presentation.setProperty("lock:/tmp/custom-camera.lock");
		assertEquals(Path.of("/tmp/custom-camera.lock"), presentation.cameraLockPath());
		presentation.setProperty("photo:not-a-time");
		assertEquals(Path.of("/tmp/custom-camera.lock"), presentation.cameraLockPath());
	}

	@Test
	public void replayedLockPathIsTakenBeforeTheCameraAndALaterPathOnTheNextOpen() throws Exception {
		Path dir = Files.createTempDirectory("photobooth-lock-path");
		Path first = dir.resolve("other.lock");
		Path second = dir.resolve("next.lock");
		PhotoboothPresentation.resetConfiguredLockPath();
		PhotoboothPresentation presentation = new PhotoboothPresentation();
		PhotoboothPresentation next = null;
		presentation.setStartPlayer(false);
		try {
			presentation.init();
			presentation.setProperty("lock:" + first.toAbsolutePath());
			assertEquals(first.toAbsolutePath(), presentation.cameraLockPath().toAbsolutePath());
			waitUntilHeld(first);

			presentation.setProperty("lock:" + second.toAbsolutePath());
			assertEquals(first.toAbsolutePath(), presentation.cameraLockPath().toAbsolutePath());
			CameraLock notYet = CameraLock.tryAcquire(second);
			assertNotNull(notYet);
			notYet.close();

			presentation.dispose();
			presentation = null;

			next = new PhotoboothPresentation();
			next.setStartPlayer(false);
			next.init();
			assertEquals(second.toAbsolutePath(), next.cameraLockPath().toAbsolutePath());
			waitUntilHeld(second);
		} finally {
			if (presentation != null) {
				presentation.dispose();
			}
			if (next != null) {
				next.dispose();
			}
			Files.deleteIfExists(first);
			Files.deleteIfExists(second);
			Files.deleteIfExists(dir);
		}
	}

	private static void waitUntilHeld(Path path) throws Exception {
		long deadline = System.currentTimeMillis() + 5000L;
		while (System.currentTimeMillis() < deadline) {
			if (Files.exists(path)) {
				CameraLock probe = CameraLock.tryAcquire(path);
				if (probe == null) {
					return;
				}
				probe.close();
			}
			Thread.sleep(20L);
		}
		fail("camera lock was not taken on " + path);
	}

	@Test
	public void streamMatchesTheTeamWebcam() {
		String sout = PhotoboothStream.sout(null);
		assertTrue(sout.contains("venc=x264{keyint=15}"));
		assertTrue(sout.contains("vcodec=h264"));
		assertTrue(sout.contains("mux=ts"));
		assertTrue(sout.contains("dst=:" + PhotoboothStream.PORT));
		assertTrue(sout.contains("dst=display"));
		assertEquals(8080, PhotoboothStream.PORT);

		String clip = PhotoboothStream.sout("/tmp/photobooth-clip.ts");
		assertTrue(clip.contains("mux=ts,dst=/tmp/photobooth-clip.ts"));
		assertTrue(PhotoboothStream.options(null)[0].startsWith(":sout="));
		assertTrue(PhotoboothStream.repeats("file:///tmp/photobooth-test.mp4"));
		assertFalse(PhotoboothStream.repeats("v4l2:///dev/video0"));
		assertFalse(PhotoboothStream.repeats("udp://@127.0.0.1:5000"));
	}

	@Test
	public void unsafeClipPathsAreRecordedSomewhereSafe() {
		assertFalse(PhotoboothStream.soutSafe("/home/Team Name/clip.ts"));
		Path target = Path.of("/home/Team Name/clip.ts");
		Path recording = PhotoboothStream.recordingPath(target, 1700000000000L);
		assertTrue(PhotoboothStream.soutSafe(recording.toString()));
		assertTrue(!recording.equals(target));
		assertEquals(Path.of("/tmp/safe.ts"), PhotoboothStream.recordingPath(Path.of("/tmp/safe.ts"), 1L));
	}
}
