package org.icpc.tools.presentation.contest.internal.presentations.photobooth;

/**
 * Wall clock used to schedule a capture. Starts as the local clock and follows the same
 * correction the presentation client applies when the CDS sends a time delta.
 */
public final class PhotoboothClock {
	private static volatile long nanoTimeDelta = System.currentTimeMillis() * 1_000_000L - System.nanoTime();

	private PhotoboothClock() {
	}

	public static void noteDelta(long deltaNanos) {
		nanoTimeDelta = deltaNanos;
	}

	public static long nowMs() {
		return (System.nanoTime() + nanoTimeDelta) / 1_000_000L;
	}
}
