package org.icpc.tools.presentation.contest.internal.presentations.photobooth;

import java.nio.file.Path;
import java.time.Instant;

import org.icpc.tools.presentation.contest.internal.ClientLauncher;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class PhotoboothPropertiesTest {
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
		assertEquals(PhotoboothProperties.Action.IGNORED, PhotoboothProperties.parse("lock:/tmp/other.lock").action);
		assertEquals(PhotoboothProperties.Action.IGNORED, PhotoboothProperties.parse("upload_delay:").action);
		assertEquals(PhotoboothProperties.Action.IGNORED, PhotoboothProperties.parse("upload_delay:soon").action);
		assertEquals(PhotoboothProperties.Action.IGNORED, PhotoboothProperties.parse("upload_delay:-1").action);
		assertEquals(PhotoboothProperties.Action.IGNORED, PhotoboothProperties.parse("name:").action);
	}

	@Test
	public void sessionResetsOnlyTheSequenceAndUploadDelayIsMilliseconds() {
		PhotoboothProperties.Parsed session = PhotoboothProperties.parse("session:ceremony");
		assertEquals(PhotoboothProperties.Action.SESSION, session.action);
		assertEquals("ceremony", session.text);
		assertEquals(PhotoboothProperties.Action.SESSION, PhotoboothProperties.parse("session").action);
		assertEquals("", PhotoboothProperties.parse("  Session ").text);

		PhotoboothProperties.Parsed delay = PhotoboothProperties.parse("upload_delay:2500");
		assertEquals(PhotoboothProperties.Action.UPLOAD_DELAY, delay.action);
		assertEquals("2500", delay.text);
		assertEquals("0", PhotoboothProperties.parse("upload_delay:0").text);
		assertEquals("client12", PhotoboothProperties.parse("name:client12").text);
	}

	@Test
	public void previewSourceAndDirectory() {
		assertTrue(PhotoboothProperties.parse("preview:on").preview.booleanValue());
		assertTrue(PhotoboothProperties.parse("preview:TRUE").preview.booleanValue());
		assertFalse(PhotoboothProperties.parse("preview:off").preview.booleanValue());
		assertFalse(PhotoboothProperties.parse("preview:false").preview.booleanValue());

		assertEquals("udp://@127.0.0.1:5000", PhotoboothProperties.parse("source:udp://@127.0.0.1:5000").text);
		assertEquals("v4l2:///dev/video2", PhotoboothProperties.parse("source:v4l2:///dev/video2").text);
		assertEquals("/tmp/photobooth", PhotoboothProperties.parse("dir:/tmp/photobooth").text);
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
		presentation.setProperty("photo:not-a-time");
		assertEquals(Path.of("/tmp/photobooth-out"), presentation.directory());
		assertEquals(CameraLock.defaultPath(), presentation.cameraLockPath());
		assertNull(ClientLauncher.getInstance());

		presentation.setProperty("name:client12");
		presentation.setProperty("upload_delay:2500");
		assertEquals(2500L, presentation.uploadDelayMs());
		presentation.setProperty("upload_delay:nope");
		assertEquals(2500L, presentation.uploadDelayMs());

		long millis = Instant.parse("2026-12-02T21:52:45.370Z").toEpochMilli();
		String first = presentation.captureFileName(millis, "jpg");
		String second = presentation.captureFileName(millis, "ts");
		assertTrue(first.endsWith("_001_client12.jpg"));
		assertTrue(first.startsWith("20261202T215245.370Z_"));
		assertTrue(second.endsWith("_002_client12.ts"));
		presentation.setProperty("session");
		assertTrue(presentation.captureFileName(millis, "jpg").endsWith("_001_client12.jpg"));
		presentation.aboutToShow();
		assertTrue(presentation.captureFileName(millis, "jpg").endsWith("_001_client12.jpg"));
		assertEquals(2, presentation.nextSequence());
	}

	@Test
	public void streamMatchesTheTeamWebcam() {
		String sout = PhotoboothStream.sout(null);
		assertTrue(sout.contains("venc=x264{keyint=15}"));
		assertTrue(sout.contains("vcodec=h264"));
		assertTrue(sout.contains("mux=ts"));
		assertTrue(sout.contains("dst=:" + PhotoboothStream.PORT));
		assertTrue(sout.contains("dst=display"));
		assertEquals(8554, PhotoboothStream.PORT);

		String clip = PhotoboothStream.sout("/tmp/photobooth-clip.ts");
		assertEquals("#duplicate{dst=display,dst='transcode{venc=x264{keyint=15},vcodec=h264,vb=0,scale=0,fps=30}:http{mux=ts,dst=:8554}',dst='transcode{venc=x264{keyint=15},vcodec=h264,vb=0,scale=0,fps=30}:std{access=file,mux=ts,dst=\"/tmp/photobooth-clip.ts\"}'}",
				clip);
		assertTrue(PhotoboothStream.options(null)[0].startsWith(":sout="));
		assertTrue(PhotoboothStream.repeats("file:///tmp/photobooth-test.mp4"));
		assertFalse(PhotoboothStream.repeats("v4l2:///dev/video0"));
		assertFalse(PhotoboothStream.repeats("udp://@127.0.0.1:5000"));
	}

	@Test
	public void clipSoutQuotesAPathWithSpacesAndCommas() {
		String clip = PhotoboothStream.sout("/home/Team Name/clip,1.ts");
		assertEquals("#duplicate{dst=display,dst='transcode{venc=x264{keyint=15},vcodec=h264,vb=0,scale=0,fps=30}:http{mux=ts,dst=:8554}',dst='transcode{venc=x264{keyint=15},vcodec=h264,vb=0,scale=0,fps=30}:std{access=file,mux=ts,dst=\"/home/Team Name/clip,1.ts\"}'}",
				clip);
		String escaped = PhotoboothStream.sout("/tmp/a\"b\\c.ts");
		assertTrue(escaped.contains("dst=\"/tmp/a\\\\\"b\\\\\\\\c.ts\""));
	}
}
