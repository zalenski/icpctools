package org.icpc.tools.cds.photobooth;

/**
 * One target rate, in bytes per second, shared by every upload on this CDS. Zero is unlimited.
 * Each upload asks to consume the bytes it is about to read; the waits are stacked so concurrent
 * uploads together stay at the target rate.
 */
public final class PhotoboothRate {
	private volatile long bytesPerSecond;
	private long nextNs;

	public void setBytesPerSecond(long rate) {
		if (rate < 0L) {
			throw new IllegalArgumentException("rate");
		}
		bytesPerSecond = rate;
	}

	public long getBytesPerSecond() {
		return bytesPerSecond;
	}

	public void consume(int bytes) throws InterruptedException {
		if (bytes <= 0) {
			return;
		}
		long rate = bytesPerSecond;
		if (rate <= 0L) {
			return;
		}
		long sleepNs;
		synchronized (this) {
			long now = System.nanoTime();
			if (nextNs < now) {
				nextNs = now;
			}
			nextNs += (bytes * 1_000_000_000L) / rate;
			sleepNs = nextNs - now;
		}
		if (sleepNs > 0L) {
			Thread.sleep(sleepNs / 1_000_000L, (int) (sleepNs % 1_000_000L));
		}
	}
}
