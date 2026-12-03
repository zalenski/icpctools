package org.icpc.tools.presentation.contest.internal.presentations.photobooth;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class PhotoboothCountdownTest {
	private static final long CAPTURE = 1_700_000_000_000L;

	@Test
	public void countdownIsTenSecondsDownToZero() {
		assertEquals(10_000L, PhotoboothCountdown.COUNTDOWN_MS);
		assertNull(PhotoboothCountdown.displayedSecond(CAPTURE - 10_001L, CAPTURE));
		assertEquals(Integer.valueOf(10), PhotoboothCountdown.displayedSecond(CAPTURE - 10_000L, CAPTURE));
		assertEquals(Integer.valueOf(10), PhotoboothCountdown.displayedSecond(CAPTURE - 9_001L, CAPTURE));
		assertEquals(Integer.valueOf(9), PhotoboothCountdown.displayedSecond(CAPTURE - 9_000L, CAPTURE));
		assertEquals(Integer.valueOf(1), PhotoboothCountdown.displayedSecond(CAPTURE - 1L, CAPTURE));
		assertEquals(Integer.valueOf(0), PhotoboothCountdown.displayedSecond(CAPTURE, CAPTURE));
		assertNull(PhotoboothCountdown.displayedSecond(CAPTURE + 1L, CAPTURE));
	}

	@Test
	public void futureCaptureWaitsUntilTheCountdownWindow() {
		long now = CAPTURE - 30_000L;
		PhotoboothController controller = new PhotoboothController();
		PhotoboothCountdown.Request request = PhotoboothCountdown.schedule(PhotoboothCountdown.Kind.PHOTO,
				Long.valueOf(CAPTURE), now);
		assertEquals(CAPTURE, request.captureAtMs);
		assertEquals(Long.valueOf(CAPTURE), request.fileAtMs);
		assertTrue(controller.offer(request, now));
		assertEquals(PhotoboothController.Phase.ARMED, controller.phase());
		assertNull(controller.overlayNumber(now));
		assertEquals(PhotoboothController.Event.NONE, controller.poll(now));

		long visible = CAPTURE - 10_000L;
		assertEquals(PhotoboothController.Event.NONE, controller.poll(visible));
		assertEquals(PhotoboothController.Phase.COUNTDOWN, controller.phase());
		assertEquals(Integer.valueOf(10), controller.overlayNumber(visible));
		assertEquals(20_000L, controller.millisUntilNext(now));
	}

	@Test
	public void missingTimestampStartsTheCountdownImmediately() {
		long now = 5_000L;
		PhotoboothCountdown.Request request = PhotoboothCountdown.schedule(PhotoboothCountdown.Kind.CLIP, null, now);
		assertEquals(now + PhotoboothCountdown.COUNTDOWN_MS, request.captureAtMs);
		assertNull(request.fileAtMs);
		assertEquals(Integer.valueOf(10), PhotoboothCountdown.displayedSecond(now, request.captureAtMs));
	}

	@Test
	public void aShutterInsideTheWindowRunsAFullCountdown() {
		long now = CAPTURE - 3_200L;
		PhotoboothCountdown.Request request = PhotoboothCountdown.schedule(PhotoboothCountdown.Kind.PHOTO,
				Long.valueOf(CAPTURE), now);
		assertEquals(now + PhotoboothCountdown.COUNTDOWN_MS, request.captureAtMs);
		assertNull(request.fileAtMs);
		assertEquals(Integer.valueOf(10), PhotoboothCountdown.displayedSecond(now, request.captureAtMs));

		PhotoboothCountdown.Request exact = PhotoboothCountdown.schedule(PhotoboothCountdown.Kind.CLIP,
				Long.valueOf(now + PhotoboothCountdown.COUNTDOWN_MS), now);
		assertEquals(now + PhotoboothCountdown.COUNTDOWN_MS, exact.captureAtMs);
		assertEquals(Long.valueOf(now + PhotoboothCountdown.COUNTDOWN_MS), exact.fileAtMs);
	}

	@Test
	public void aMissedStartRunsAFullCountdownFromNow() {
		long now = CAPTURE;
		long start = CAPTURE - 5_000L;
		PhotoboothCountdown.Request request = PhotoboothCountdown.schedule(PhotoboothCountdown.Kind.PHOTO,
				Long.valueOf(start), now);
		assertEquals(now + PhotoboothCountdown.COUNTDOWN_MS, request.captureAtMs);
		assertNull(request.fileAtMs);
		assertEquals(Integer.valueOf(10), PhotoboothCountdown.displayedSecond(now, request.captureAtMs));

		PhotoboothController controller = new PhotoboothController();
		assertTrue(controller.offer(request, now));
		assertEquals(PhotoboothController.Phase.COUNTDOWN, controller.phase());
		long taken = request.captureAtMs + 25L;
		assertEquals(PhotoboothController.Event.NONE, controller.poll(request.captureAtMs - 1L));
		assertEquals(PhotoboothController.Event.TAKE_PHOTO, controller.poll(taken));
		assertTrue(!controller.hasPlannedFileTime());
		assertEquals(taken, controller.fileEpochMs(0L));
	}

	@Test
	public void anHonouredShutterNamesThePlannedTime() {
		long now = CAPTURE - 30_000L;
		PhotoboothCountdown.Request request = PhotoboothCountdown.schedule(PhotoboothCountdown.Kind.PHOTO,
				Long.valueOf(CAPTURE), now);
		PhotoboothController controller = new PhotoboothController();
		assertTrue(controller.offer(request, now));
		long taken = CAPTURE + 40L;
		assertEquals(PhotoboothController.Event.TAKE_PHOTO, controller.poll(taken));
		assertTrue(controller.hasPlannedFileTime());
		assertEquals(CAPTURE, controller.fileEpochMs(taken));
	}

	@Test
	public void aPlannedClipIsNamedWithTheShutterNotThePreroll() {
		long now = CAPTURE - 30_000L;
		PhotoboothCountdown.Request request = PhotoboothCountdown.schedule(PhotoboothCountdown.Kind.CLIP,
				Long.valueOf(CAPTURE), now);
		assertEquals(CAPTURE, request.captureAtMs);
		PhotoboothController controller = new PhotoboothController();
		assertTrue(controller.offer(request, now));
		long recordStart = PhotoboothCountdown.clipRecordStartMs(CAPTURE);
		assertEquals(PhotoboothController.Event.START_CLIP, controller.poll(recordStart));
		assertTrue(controller.hasPlannedFileTime());
		assertEquals(CAPTURE, controller.fileEpochMs(recordStart));
	}

	@Test
	public void oneCaptureAtATimeAndAPhotoFlashesWhite() {
		PhotoboothController controller = new PhotoboothController();
		long now = CAPTURE - 1_000L;
		assertTrue(controller.offer(new PhotoboothCountdown.Request(PhotoboothCountdown.Kind.PHOTO, CAPTURE), now));
		assertTrue(!controller.offer(new PhotoboothCountdown.Request(PhotoboothCountdown.Kind.CLIP, CAPTURE + 20_000L),
				now));
		assertEquals(PhotoboothController.Event.NONE, controller.poll(CAPTURE - 1L));
		assertEquals(PhotoboothController.Event.TAKE_PHOTO, controller.poll(CAPTURE));
		assertEquals(PhotoboothController.Event.NONE, controller.poll(CAPTURE));
		assertTrue(controller.flash(CAPTURE));
		assertTrue(controller.flash(CAPTURE + PhotoboothCountdown.FLASH_MS - 1L));
		assertTrue(!controller.flash(CAPTURE + PhotoboothCountdown.FLASH_MS));
		assertTrue(!controller.showPreview(true, CAPTURE));
	}

	@Test
	public void clipCoversTheFixedIntervalAndHoldsZero() {
		assertEquals(3_000L, PhotoboothCountdown.CLIP_PREROLL_MS);
		PhotoboothController controller = new PhotoboothController();
		PhotoboothCountdown.Request request = new PhotoboothCountdown.Request(PhotoboothCountdown.Kind.CLIP, CAPTURE,
				Long.valueOf(CAPTURE));
		long recordStart = PhotoboothCountdown.clipRecordStartMs(request.captureAtMs);
		long recordStop = PhotoboothCountdown.clipRecordStopMs(request.captureAtMs);
		assertEquals(CAPTURE - PhotoboothCountdown.CLIP_PREROLL_MS, recordStart);
		assertEquals(CAPTURE + PhotoboothCountdown.CLIP_MS, recordStop);
		assertTrue(controller.offer(request, CAPTURE - 10_000L));
		assertEquals(7_000L, controller.millisUntilNext(CAPTURE - 10_000L));
		assertEquals(PhotoboothController.Event.NONE, controller.poll(recordStart - 1L));
		assertEquals(Integer.valueOf(4), controller.overlayNumber(recordStart - 1L));
		assertEquals(PhotoboothController.Event.START_CLIP, controller.poll(recordStart));
		assertEquals(Integer.valueOf(3), controller.overlayNumber(recordStart));
		assertEquals(Integer.valueOf(1), controller.overlayNumber(CAPTURE - 1L));
		assertEquals(Integer.valueOf(0), controller.overlayNumber(CAPTURE));
		assertEquals(Integer.valueOf(0),
				controller.overlayNumber(CAPTURE + PhotoboothCountdown.ZERO_HOLD_MS - 1L));
		assertNull(controller.overlayNumber(CAPTURE + PhotoboothCountdown.ZERO_HOLD_MS));
		assertTrue(controller.showPreview(false, CAPTURE + 1_000L));
		assertEquals(recordStop - recordStart, controller.millisUntilNext(recordStart));
		assertEquals(PhotoboothController.Event.NONE, controller.poll(recordStop - 1L));
		assertEquals(PhotoboothController.Event.STOP_CLIP, controller.poll(recordStop));
		assertEquals(PhotoboothController.Phase.IDLE, controller.phase());
		assertTrue(controller.offer(new PhotoboothCountdown.Request(PhotoboothCountdown.Kind.PHOTO, CAPTURE + 30_000L),
				recordStop));
	}

	@Test
	public void immediateClipStartsSevenSecondsIntoTheCountdown() {
		long now = 5_000L;
		PhotoboothCountdown.Request request = PhotoboothCountdown.schedule(PhotoboothCountdown.Kind.CLIP, null, now);
		assertEquals(now + PhotoboothCountdown.COUNTDOWN_MS, request.captureAtMs);
		long recordStart = PhotoboothCountdown.clipRecordStartMs(request.captureAtMs);
		long recordStop = PhotoboothCountdown.clipRecordStopMs(request.captureAtMs);
		assertEquals(now + 7_000L, recordStart);
		assertEquals(request.captureAtMs + PhotoboothCountdown.CLIP_MS, recordStop);

		PhotoboothController controller = new PhotoboothController();
		assertTrue(controller.offer(request, now));
		assertEquals(7_000L, controller.millisUntilNext(now));
		assertEquals(PhotoboothController.Event.NONE, controller.poll(recordStart - 1L));
		assertEquals(Integer.valueOf(4), controller.overlayNumber(recordStart - 1L));
		assertEquals(PhotoboothController.Event.START_CLIP, controller.poll(recordStart));
		assertEquals(Integer.valueOf(3), controller.overlayNumber(recordStart));
		assertTrue(!controller.hasPlannedFileTime());
		assertEquals(PhotoboothCountdown.CLIP_PREROLL_MS, controller.millisUntilNext(recordStart));
		long taken = request.captureAtMs + 20L;
		assertEquals(PhotoboothController.Event.NONE, controller.poll(taken));
		assertEquals(taken, controller.fileEpochMs(0L));
		assertEquals(Integer.valueOf(0), controller.overlayNumber(request.captureAtMs));
		assertEquals(PhotoboothController.Event.NONE, controller.poll(recordStop - 1L));
		assertEquals(PhotoboothController.Event.STOP_CLIP, controller.poll(recordStop));
	}

	@Test
	public void blankPreviewReturnsDuringTheCountdown() {
		PhotoboothController controller = new PhotoboothController();
		long now = CAPTURE - 30_000L;
		controller.offer(new PhotoboothCountdown.Request(PhotoboothCountdown.Kind.PHOTO, CAPTURE), now);
		assertTrue(!controller.showPreview(false, now));
		assertTrue(controller.showPreview(false, CAPTURE - 5_000L));
		assertTrue(controller.showPreview(true, now));
	}

	@Test
	public void anArmedPlanCanBeReplaced() {
		PhotoboothController controller = new PhotoboothController();
		long now = CAPTURE - 30_000L;
		controller.offer(new PhotoboothCountdown.Request(PhotoboothCountdown.Kind.PHOTO, CAPTURE), now);
		assertTrue(controller.offer(new PhotoboothCountdown.Request(PhotoboothCountdown.Kind.CLIP, CAPTURE + 60_000L),
				now));
		assertNull(controller.overlayNumber(CAPTURE - 10_000L));
		assertEquals(Integer.valueOf(10), controller.overlayNumber(CAPTURE + 50_000L));
	}

	@Test
	public void countdownLengthIsAParameter() {
		assertEquals(Integer.valueOf(3), PhotoboothCountdown.displayedSecond(1_000L, 4_000L, 3_000L));
		assertNull(PhotoboothCountdown.displayedSecond(1_000L, 4_000L, 2_000L));
		assertNull(PhotoboothCountdown.displayedSecond(0L, 1_000L, 0L));
	}
}
