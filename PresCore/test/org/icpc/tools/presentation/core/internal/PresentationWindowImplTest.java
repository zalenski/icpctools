package org.icpc.tools.presentation.core.internal;

import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.icpc.tools.presentation.core.Presentation;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class PresentationWindowImplTest {
	@Test
	public void nowSwitchDisposesThePreviousPlanOnce() {
		ClockWindow window = new ClockWindow();
		try {
			window.now = 5_000L;
			CountingPresentation first = new CountingPresentation();
			window.setPresentations(0, new Presentation[] { first }, null);
			window.paintAt(5_000L);
			assertEquals(0, first.disposes.get());
			assertTrue(first.paints.get() > 0);

			CountingPresentation second = new CountingPresentation();
			window.setPresentations(0, new Presentation[] { second }, null);
			window.paintAt(5_000L);

			assertEquals(1, first.disposes.get());
			assertEquals(0, second.disposes.get());
			assertTrue(second.paints.get() > 0);
			window.paintAt(5_100L);
			assertEquals(1, first.disposes.get());
			assertEquals(0, second.disposes.get());
		} finally {
			window.dispose();
		}
	}

	@Test
	public void fadeOutKeepsThePlanUntilItStopsPainting() {
		ClockWindow window = new ClockWindow();
		try {
			window.now = 1_000L;
			CountingPresentation current = new CountingPresentation();
			window.setPresentations(1_000L, new Presentation[] { current }, null);
			window.paintAt(1_000L);
			int paintsBeforeFade = current.paints.get();

			CountingPresentation upcoming = new CountingPresentation();
			window.setPresentations(5_000L, new Presentation[] { upcoming }, null);
			window.paintAt(4_600L);

			assertTrue(current.paints.get() > paintsBeforeFade);
			assertEquals(0, current.disposes.get());
			assertEquals(0, upcoming.paints.get());
			assertEquals(0, upcoming.disposes.get());

			window.paintAt(5_000L);
			assertEquals(1, current.disposes.get());
			assertEquals(0, upcoming.disposes.get());
			assertTrue(upcoming.paints.get() > 0);
			window.paintAt(6_000L);
			assertEquals(1, current.disposes.get());
		} finally {
			window.dispose();
		}
	}

	@Test
	public void planThatEndsWithNoSuccessorIsDisposedOnce() {
		ClockWindow window = new ClockWindow();
		try {
			window.now = 1_000L;
			CountingPresentation current = new CountingPresentation();
			window.setPresentations(1_000L, new Presentation[] { current }, null);
			window.paintAt(1_000L);
			window.setPresentations(2_000L, new Presentation[0], null);
			window.paintAt(1_600L);
			assertEquals(0, current.disposes.get());
			assertTrue(current.paints.get() > 0);

			window.paintAt(2_000L);
			assertEquals(1, current.disposes.get());
			window.paintAt(3_000L);
			assertEquals(1, current.disposes.get());
		} finally {
			window.dispose();
		}
	}

	@Test
	public void replacingAPlanBeforeItBecomesCurrentDisposesIt() {
		ClockWindow window = new ClockWindow();
		try {
			window.now = 1_000L;
			CountingPresentation current = new CountingPresentation();
			window.setPresentations(1_000L, new Presentation[] { current }, null);
			window.paintAt(1_000L);

			CountingPresentation queued = new CountingPresentation();
			window.setPresentations(8_000L, new Presentation[] { queued }, null);
			assertEquals(1, queued.inits.get());
			assertEquals(0, queued.disposes.get());

			CountingPresentation replacement = new CountingPresentation();
			window.setPresentations(9_000L, new Presentation[] { replacement }, null);
			assertEquals(1, queued.disposes.get());
			assertEquals(0, current.disposes.get());
			assertEquals(0, replacement.disposes.get());

			window.paintAt(8_500L);
			assertEquals(0, current.disposes.get());
			assertEquals(0, replacement.paints.get());
			window.paintAt(9_000L);
			assertEquals(1, current.disposes.get());
			assertEquals(1, queued.disposes.get());
			assertEquals(0, replacement.disposes.get());
			assertTrue(replacement.paints.get() > 0);
		} finally {
			window.dispose();
		}
	}

	@Test
	public void disposeWhileFadePaintIsInProgressWaitsUntilThatPaintReturns() throws Exception {
		ClockWindow window = new ClockWindow();
		try {
			window.now = 1_000L;
			BlockingPresentation current = new BlockingPresentation();
			window.setPresentations(1_000L, new Presentation[] { current }, null);
			window.paintAt(1_000L);
			current.block = true;

			CountingPresentation upcoming = new CountingPresentation();
			window.setPresentations(10_000L, new Presentation[] { upcoming }, null);

			Thread fading = new Thread(() -> window.paintAt(9_600L), "fade-paint");
			fading.start();
			assertTrue(current.entered.await(5, TimeUnit.SECONDS));
			window.paintAt(10_000L);
			assertEquals(0, current.disposes.get());
			assertTrue(upcoming.paints.get() > 0);

			current.release.countDown();
			fading.join(5_000L);
			assertEquals(1, current.disposes.get());
			assertEquals(0, upcoming.disposes.get());
		} finally {
			window.dispose();
		}
	}

	@Test
	public void planDisposeIsIdempotentAndClosingTheWindowDoesNotDisposeAgain() {
		ClockWindow window = new ClockWindow();
		try {
			window.now = 2_000L;
			CountingPresentation current = new CountingPresentation();
			window.setPresentations(2_000L, new Presentation[] { current }, null);
			window.paintAt(2_000L);
			assertEquals(0, current.disposes.get());

			window.currentPlan.dispose();
			window.currentPlan.dispose();
			assertEquals(1, current.disposes.get());
		} finally {
			window.dispose();
		}
		assertEquals(1, window.tracked.disposes.get());
	}

	private static class CountingPresentation extends Presentation {
		final AtomicInteger inits = new AtomicInteger();
		final AtomicInteger paints = new AtomicInteger();
		final AtomicInteger disposes = new AtomicInteger();

		@Override
		public void init() {
			inits.incrementAndGet();
		}

		@Override
		public void paint(Graphics2D g) {
			paints.incrementAndGet();
		}

		@Override
		public void dispose() {
			disposes.incrementAndGet();
		}
	}

	private static class BlockingPresentation extends CountingPresentation {
		final CountDownLatch entered = new CountDownLatch(1);
		final CountDownLatch release = new CountDownLatch(1);
		volatile boolean block;

		@Override
		public void paint(Graphics2D g) {
			super.paint(g);
			if (block) {
				entered.countDown();
				try {
					if (!release.await(5, TimeUnit.SECONDS)) {
						throw new AssertionError("fade paint was not released");
					}
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
					throw new AssertionError(e);
				}
			}
		}
	}

	private static class ClockWindow extends PresentationWindowImpl {
		volatile long now;
		CountingPresentation tracked;

		ClockWindow() {
			super("test", new Rectangle(0, 0, 64, 64), null);
		}

		@Override
		protected long getCurrentTimeMs() {
			return now;
		}

		void paintAt(long time) {
			now = time;
			BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB);
			Graphics2D g = image.createGraphics();
			try {
				paintImpl(g, false);
			} finally {
				g.dispose();
			}
		}

		@Override
		public void setPresentations(long timeMs, Presentation[] presentations, org.icpc.tools.presentation.core.Transition[] transitions) {
			super.setPresentations(timeMs, presentations, transitions);
			if (presentations != null && presentations.length == 1 && presentations[0] instanceof CountingPresentation) {
				tracked = (CountingPresentation) presentations[0];
			}
		}
	}
}
