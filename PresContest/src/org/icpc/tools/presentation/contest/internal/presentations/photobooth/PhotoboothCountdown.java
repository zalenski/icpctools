package org.icpc.tools.presentation.contest.internal.presentations.photobooth;

/**
 * Fixed countdown and clip lengths for this iteration. Change the constants to retune them.
 * The number shown counts down to 0: 10 for the first second, then 9, through 1, and 0 at the
 * capture instant. A clip file starts {@link #CLIP_PREROLL_MS} before that instant and continues
 * for {@link #CLIP_MS} after it. The number is drawn on the preview and is not in the file.
 * <p>
 * A property timestamp is T-0, the shutter. The countdown starts {@link #COUNTDOWN_MS} before it.
 * If less than a full countdown remains, including a shutter that has already passed, the capture
 * is not skipped and the countdown is not shortened: a full countdown runs from now.
 */
public final class PhotoboothCountdown {
	public static final long COUNTDOWN_MS = 10_000L;
	public static final long CLIP_MS = 10_000L;
	/** How long before countdown zero a clip starts recording. */
	public static final long CLIP_PREROLL_MS = 3_000L;
	public static final long FLASH_MS = 200L;
	public static final long ZERO_HOLD_MS = 400L;

	public enum Kind {
		PHOTO, CLIP
	}

	public static final class Request {
		public final Kind kind;
		public final long captureAtMs;
		/**
		 * Planned shutter (the property's T-0) for the file name when a full countdown fits.
		 * Null when no time was sent or the shutter is too soon, so the file uses the actual take.
		 */
		public final Long fileAtMs;

		public Request(Kind kind, long captureAtMs) {
			this(kind, captureAtMs, null);
		}

		public Request(Kind kind, long captureAtMs, Long fileAtMs) {
			this.kind = kind;
			this.captureAtMs = captureAtMs;
			this.fileAtMs = fileAtMs;
		}
	}

	private PhotoboothCountdown() {
	}

	/**
	 * @param shutterMs T-0, the shutter instant, or null to start the countdown now
	 * @return null when {@code kind} is null
	 */
	public static Request schedule(Kind kind, Long shutterMs, long nowMs) {
		if (kind == null) {
			return null;
		}
		if (shutterMs == null || shutterMs.longValue() < nowMs + COUNTDOWN_MS) {
			return new Request(kind, nowMs + COUNTDOWN_MS, null);
		}
		return new Request(kind, shutterMs.longValue(), shutterMs);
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
