package org.icpc.tools.presentation.contest.internal.presentations.photobooth;

/**
 * Fixed countdown and clip lengths for this iteration. Change the constants to retune them.
 * The number shown counts down to 0: 10 for the first second, then 9, through 1, and 0 at the
 * capture instant. A clip file starts {@link #CLIP_PREROLL_MS} before that instant and continues
 * for {@link #CLIP_MS} after it. The number is drawn on the preview and is not in the file.
 */
public final class PhotoboothCountdown {
	public static final long COUNTDOWN_MS = 10_000L;
	public static final long CLIP_MS = 10_000L;
	/** How long before countdown zero a clip starts recording. */
	public static final long CLIP_PREROLL_MS = 3_000L;
	public static final long FLASH_MS = 200L;
	public static final long ZERO_HOLD_MS = 400L;
	/** A timestamp this far in the past is ignored. A slightly late one still fires. */
	public static final long LATE_GRACE_MS = 2_000L;

	public enum Kind {
		PHOTO, CLIP
	}

	public static final class Request {
		public final Kind kind;
		public final long captureAtMs;

		public Request(Kind kind, long captureAtMs) {
			this.kind = kind;
			this.captureAtMs = captureAtMs;
		}
	}

	private PhotoboothCountdown() {
	}

	/**
	 * @param timestampMs capture instant, or null to start the countdown now
	 * @return null when the requested instant is already too late
	 */
	public static Request schedule(Kind kind, Long timestampMs, long nowMs) {
		if (kind == null) {
			return null;
		}
		long captureAt = timestampMs == null ? nowMs + COUNTDOWN_MS : timestampMs.longValue();
		if (captureAt < nowMs - LATE_GRACE_MS) {
			return null;
		}
		if (captureAt < nowMs) {
			captureAt = nowMs;
		}
		return new Request(kind, captureAt);
	}

	/** Wall time when a clip file starts, taken from the scheduled capture instant. */
	public static long clipRecordStartMs(long captureAtMs) {
		return captureAtMs - CLIP_PREROLL_MS;
	}

	/** Wall time when a clip file stops: the clip length after countdown zero. */
	public static long clipRecordStopMs(long captureAtMs) {
		return captureAtMs + CLIP_MS;
	}

	public static Integer displayedSecond(long nowMs, long captureAtMs) {
		return displayedSecond(nowMs, captureAtMs, COUNTDOWN_MS);
	}

	public static Integer displayedSecond(long nowMs, long captureAtMs, long countdownMs) {
		if (countdownMs <= 0L) {
			return null;
		}
		long remaining = captureAtMs - nowMs;
		if (remaining < 0L || remaining > countdownMs) {
			return null;
		}
		if (remaining == 0L) {
			return Integer.valueOf(0);
		}
		int seconds = (int) ((remaining + 999L) / 1000L);
		int limit = (int) ((countdownMs + 999L) / 1000L);
		if (seconds > limit) {
			return null;
		}
		return Integer.valueOf(seconds);
	}
}
