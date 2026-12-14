package org.icpc.tools.presentation.contest.internal.presentations.photobooth;

import org.icpc.tools.presentation.contest.internal.presentations.photobooth.PhotoboothCountdown.Kind;
import org.icpc.tools.presentation.contest.internal.presentations.photobooth.PhotoboothCountdown.Request;

/**
 * One capture at a time. A plan received before its countdown can be replaced. Once the countdown
 * or the recording has started, further plans are ignored until it finishes. A clip starts
 * recording {@link PhotoboothCountdown#CLIP_PREROLL_MS} before countdown zero. The stop time is
 * the clip length after zero, both taken from the scheduled capture instant.
 */
public final class PhotoboothController {
	public enum Phase {
		IDLE, ARMED, COUNTDOWN, RECORDING
	}

	public enum Event {
		NONE, TAKE_PHOTO, START_CLIP, STOP_CLIP
	}

	private Request request;
	private Phase phase = Phase.IDLE;
	private long flashUntil;
	private long zeroUntil;
	private long recordUntil;
	/** Planned shutter for the file name, or null when the name is the actual take. */
	private Long savedFileAtMs;
	/** First clock reading at or after countdown zero. Zero until that moment. */
	private long takenAtMs;

	public synchronized boolean offer(Request request, long now) {
		if (request == null) {
			return false;
		}
		if (phase == Phase.COUNTDOWN || phase == Phase.RECORDING) {
			return false;
		}
		this.request = request;
		this.flashUntil = 0L;
		if (now >= request.captureAtMs - PhotoboothCountdown.COUNTDOWN_MS) {
			phase = Phase.COUNTDOWN;
		} else {
			phase = Phase.ARMED;
		}
		return true;
	}

	public synchronized Event poll(long now) {
		if (phase == Phase.RECORDING) {
			if (takenAtMs == 0L && now >= request.captureAtMs) {
				takenAtMs = now;
			}
			if (now >= recordUntil) {
				phase = Phase.IDLE;
				request = null;
				return Event.STOP_CLIP;
			}
			return Event.NONE;
		}
		if (request == null) {
			return Event.NONE;
		}
		if (phase == Phase.ARMED && now >= request.captureAtMs - PhotoboothCountdown.COUNTDOWN_MS) {
			phase = Phase.COUNTDOWN;
		}
		if (request.kind == Kind.CLIP && now >= PhotoboothCountdown.clipRecordStartMs(request.captureAtMs)) {
			phase = Phase.RECORDING;
			recordUntil = PhotoboothCountdown.clipRecordStopMs(request.captureAtMs);
			zeroUntil = request.captureAtMs + PhotoboothCountdown.ZERO_HOLD_MS;
			rememberFileName(request, now);
			return Event.START_CLIP;
		}
		if (now < request.captureAtMs) {
			return Event.NONE;
		}
		rememberFileName(request, now);
		flashUntil = now + PhotoboothCountdown.FLASH_MS;
		request = null;
		phase = Phase.IDLE;
		return Event.TAKE_PHOTO;
	}

	private void rememberFileName(Request request, long now) {
		savedFileAtMs = request.fileAtMs;
		if (now >= request.captureAtMs) {
			takenAtMs = now;
		} else {
			takenAtMs = 0L;
		}
	}

	public synchronized boolean hasPlannedFileTime() {
		return savedFileAtMs != null;
	}

	/** Planned shutter when the start was kept, otherwise the actual take, otherwise {@code actualNow}. */
	public synchronized long fileEpochMs(long actualNow) {
		if (savedFileAtMs != null) {
			return savedFileAtMs.longValue();
		}
		if (takenAtMs != 0L) {
			return takenAtMs;
		}
		return actualNow;
	}

	public synchronized long millisUntilNext(long now) {
		if (phase == Phase.RECORDING) {
			if (savedFileAtMs == null && takenAtMs == 0L && now < request.captureAtMs) {
				return Math.max(1L, request.captureAtMs - now);
			}
			return Math.max(1L, recordUntil - now);
		}
		if (request == null) {
			return 200L;
		}
		long start = request.captureAtMs - PhotoboothCountdown.COUNTDOWN_MS;
		if (now < start) {
			return Math.max(1L, start - now);
		}
		if (request.kind == Kind.CLIP) {
			long recordStart = PhotoboothCountdown.clipRecordStartMs(request.captureAtMs);
			if (now < recordStart) {
				return Math.max(1L, recordStart - now);
			}
		}
		if (now < request.captureAtMs) {
			return Math.max(1L, request.captureAtMs - now);
		}
		return 1L;
	}

	public synchronized Integer overlayNumber(long now) {
		if (phase == Phase.RECORDING) {
			if (now < request.captureAtMs) {
				return PhotoboothCountdown.displayedSecond(now, request.captureAtMs);
			}
			if (now < zeroUntil) {
				return Integer.valueOf(0);
			}
			return null;
		}
		if (request == null) {
			return null;
		}
		return PhotoboothCountdown.displayedSecond(now, request.captureAtMs);
	}

	public synchronized boolean flash(long now) {
		return now < flashUntil;
	}

	public synchronized boolean showPreview(boolean previewEnabled, long now) {
		if (flash(now)) {
			return false;
		}
		if (previewEnabled) {
			return true;
		}
		if (phase == Phase.RECORDING) {
			return true;
		}
		return overlayNumber(now) != null;
	}

	public synchronized boolean isRecording() {
		return phase == Phase.RECORDING;
	}

	public synchronized Phase phase() {
		return phase;
	}
}
