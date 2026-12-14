package org.icpc.tools.presentation.contest.internal.presentations.photobooth;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.atomic.AtomicInteger;

import org.icpc.tools.contest.Trace;
import org.icpc.tools.presentation.contest.internal.ClientLauncher;
import org.icpc.tools.presentation.contest.internal.ICPCFont;
import org.icpc.tools.presentation.contest.internal.PresentationClient;
import org.icpc.tools.presentation.core.Presentation;
import org.icpc.tools.presentation.contest.internal.presentations.photobooth.PhotoboothController.Event;
import org.icpc.tools.presentation.contest.internal.presentations.photobooth.PhotoboothCountdown.Request;
import org.icpc.tools.presentation.contest.internal.presentations.photobooth.PhotoboothProperties.Action;
import org.icpc.tools.presentation.contest.internal.presentations.photobooth.PhotoboothProperties.Parsed;

import uk.co.caprica.vlcj.factory.MediaPlayerFactory;
import uk.co.caprica.vlcj.player.base.MediaPlayer;
import uk.co.caprica.vlcj.player.embedded.EmbeddedMediaPlayer;
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.BufferFormat;
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.BufferFormatCallbackAdapter;
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.RenderCallback;
import uk.co.caprica.vlcj.player.embedded.videosurface.callback.format.RV32BufferFormat;

/**
 * Team-machine photobooth. Opening it locks and opens the camera, shows a preview, and keeps
 * publishing the HTTP MPEG-TS stream the CDS already pulls. A {@code photo} or {@code clip}
 * property schedules one capture. The countdown is drawn on the preview. A still turns the screen
 * white at the shutter. Photos and clips are saved under {@code ~/icpc-photobooth} unless
 * {@code dir:} says otherwise, then uploaded to the CDS. The saved path is logged. Uploading runs
 * on its own thread.
 */
public class PhotoboothPresentation extends Presentation {
	private final PhotoboothController controller = new PhotoboothController();
	private final Object frameLock = new Object();
	private final Object wake = new Object();

	private volatile boolean preview = true;
	private volatile String source = PhotoboothStream.defaultMrl();
	private volatile boolean sourceChanged;
	private volatile Path directory = PhotoboothFiles.defaultDirectory();
	private volatile long uploadDelayMs;
	private volatile String clientName;
	private final AtomicInteger sequence = new AtomicInteger(1);
	private final Path lockPath = CameraLock.defaultPath();
	private volatile String status;
	private volatile boolean running;
	private volatile boolean closed;

	private MediaPlayerFactory mediaPlayerFactory;
	private EmbeddedMediaPlayer mediaPlayer;
	private CameraLock lock;
	private BufferedImage frame;
	private int[] rgbBuffer;
	private Path clipTarget;
	private Path clipRecording;
	/** Sequence already used in {@link #clipRecording}, so a rename keeps that number. */
	private int clipSequence;
	private Thread worker;
	private long nextCameraAttempt;
	private boolean loggedWait;

	@Override
	public void init() {
		running = true;
		Trace.trace(Trace.INFO, "Photobooth saving captures to " + directory);
		worker = new Thread(this::loop, "Photobooth");
		worker.setDaemon(true);
		worker.start();
	}

	@Override
	public void aboutToShow() {
		resetSequence();
	}

	@Override
	public void dispose() {
		running = false;
		if (worker != null) {
			worker.interrupt();
			wake();
			try {
				worker.join(5000L);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}
		releaseCamera();
	}

	@Override
	public long getDelayTimeMs() {
		return 40L;
	}

	@Override
	public void setProperty(String value) {
		super.setProperty(value);
		Parsed parsed = PhotoboothProperties.parse(value);
		if (parsed.action == Action.IGNORED) {
			return;
		}
		if (parsed.action == Action.PREVIEW) {
			preview = parsed.preview.booleanValue();
			return;
		}
		if (parsed.action == Action.SOURCE) {
			source = parsed.text;
			sourceChanged = true;
			Trace.trace(Trace.INFO, "Photobooth source " + source);
			wake();
			return;
		}
		if (parsed.action == Action.DIRECTORY) {
			directory = Path.of(parsed.text);
			Trace.trace(Trace.INFO, "Photobooth saving captures to " + directory);
			return;
		}
		if (parsed.action == Action.NAME) {
			clientName = parsed.text;
			return;
		}
		if (parsed.action == Action.SESSION) {
			resetSequence();
			Trace.trace(Trace.INFO, "Photobooth sequence reset");
			return;
		}
		if (parsed.action == Action.UPLOAD_DELAY) {
			uploadDelayMs = Long.parseLong(parsed.text);
			Trace.trace(Trace.INFO, "Photobooth upload delay " + uploadDelayMs + " ms");
			return;
		}
		if (parsed.action == Action.CAPTURE) {
			long now = PhotoboothClock.nowMs();
			Request request = PhotoboothCountdown.schedule(parsed.kind, parsed.captureAtMs, now);
			if (request == null) {
				return;
			}
			if (parsed.captureAtMs != null && request.fileAtMs == null) {
				Trace.trace(Trace.INFO, "Photobooth shutter is too soon for a full countdown, counting down from now");
			}
			if (!controller.offer(request, now)) {
				Trace.trace(Trace.WARNING, "Photobooth is busy with a capture");
				return;
			}
			Trace.trace(Trace.INFO, "Photobooth scheduled " + request.kind + " at " + request.captureAtMs);
			wake();
		}
	}

	@Override
	public void paint(Graphics2D g) {
		long now = PhotoboothClock.nowMs();
		if (controller.flash(now)) {
			g.setColor(Color.WHITE);
			g.fillRect(0, 0, width, height);
			return;
		}
		boolean show = controller.showPreview(preview, now);
		if (!show) {
			g.setColor(Color.BLACK);
			g.fillRect(0, 0, width, height);
		} else {
			BufferedImage image = frame;
			if (image == null) {
				g.setColor(Color.BLACK);
				g.fillRect(0, 0, width, height);
				if (status != null) {
					paintHelp(g, new String[] { status });
				}
			} else {
				int iw = image.getWidth();
				int ih = image.getHeight();
				if (iw > 0 && ih > 0 && width > 0 && height > 0) {
					double scale = Math.min(width / (double) iw, height / (double) ih);
					int dw = Math.max(1, (int) (iw * scale));
					int dh = Math.max(1, (int) (ih * scale));
					synchronized (frameLock) {
						g.drawImage(image, (width - dw) / 2, (height - dh) / 2, dw, dh, null);
					}
				}
			}
		}
		Integer number = controller.overlayNumber(now);
		if (number != null) {
			paintCountdown(g, number.intValue());
		}
	}

	private void paintCountdown(Graphics2D g, int number) {
		String text = Integer.toString(number);
		float size = Math.max(48f, height * 0.45f);
		g.setFont(ICPCFont.deriveFont(Font.BOLD, size));
		FontMetrics fm = g.getFontMetrics();
		int x = (width - fm.stringWidth(text)) / 2;
		int y = (height + fm.getAscent() - fm.getDescent()) / 2;
		g.setColor(Color.BLACK);
		for (int dx = -4; dx <= 4; dx += 4) {
			for (int dy = -4; dy <= 4; dy += 4) {
				if (dx != 0 || dy != 0) {
					g.drawString(text, x + dx, y + dy);
				}
			}
		}
		g.setColor(Color.WHITE);
		g.drawString(text, x, y);
	}

	private void loop() {
		try {
			while (running) {
				ensureCamera();
				applySource();
				long now = PhotoboothClock.nowMs();
				Event event = controller.poll(now);
				if (event == Event.TAKE_PHOTO) {
					savePhoto(controller.fileEpochMs(now));
				} else if (event == Event.START_CLIP) {
					startClip(now);
				} else if (event == Event.STOP_CLIP) {
					stopClip();
				}
				long wait = controller.millisUntilNext(now);
				if (mediaPlayer == null) {
					wait = Math.min(wait, 1000L);
				}
				synchronized (wake) {
					if (!running) {
						return;
					}
					try {
						wake.wait(Math.max(1L, wait));
					} catch (InterruptedException e) {
						if (!running) {
							return;
						}
					}
				}
			}
		} finally {
			releaseCamera();
		}
	}

	private void ensureCamera() {
		if (mediaPlayer != null) {
			return;
		}
		long now = System.currentTimeMillis();
		if (now < nextCameraAttempt) {
			return;
		}
		nextCameraAttempt = now + 1000L;
		if (lock == null) {
			try {
				lock = CameraLock.tryAcquire(lockPath);
			} catch (IOException e) {
				status = "Could not lock the camera";
				Trace.trace(Trace.ERROR, "Photobooth could not create the camera lock", e);
				return;
			}
			if (lock == null) {
				status = "Camera is in use";
				if (!loggedWait) {
					Trace.trace(Trace.INFO, "Photobooth waiting for " + lockPath);
					loggedWait = true;
				}
				return;
			}
			loggedWait = false;
			Trace.trace(Trace.INFO, "Photobooth locked " + lockPath);
		}
		openPlayer();
	}

	private void openPlayer() {
		try {
			mediaPlayerFactory = new MediaPlayerFactory();
			mediaPlayer = mediaPlayerFactory.mediaPlayers().newEmbeddedMediaPlayer();
			attachSurface();
			sourceChanged = false;
			if (!play(null)) {
				Trace.trace(Trace.WARNING,
						"Photobooth could not publish the webcam stream on port " + PhotoboothStream.PORT);
				if (!mediaPlayer.media().play(source, ":no-audio")) {
					Trace.trace(Trace.ERROR, "Photobooth could not open " + source);
					status = "Could not open the camera";
					releasePlayer();
					return;
				}
			} else {
				Trace.trace(Trace.INFO, "Photobooth streaming MPEG-TS on port " + PhotoboothStream.PORT);
			}
			if (PhotoboothStream.repeats(source)) {
				mediaPlayer.controls().setRepeat(true);
			}
			status = null;
		} catch (Throwable t) {
			Trace.trace(Trace.ERROR, "Photobooth could not start VLC", t);
			status = "VLC is not available";
			releasePlayer();
		}
	}

	private void attachSurface() {
		BufferFormatCallbackAdapter callbackAdapter = new BufferFormatCallbackAdapter() {
			@Override
			public BufferFormat getBufferFormat(int sourceWidth, int sourceHeight) {
				int w = sourceWidth;
				int h = sourceHeight;
				if (w <= 0 || h <= 0) {
					w = 1;
					h = 1;
				}
				synchronized (frameLock) {
					frame = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
					rgbBuffer = new int[w * h];
				}
				return new RV32BufferFormat(w, h);
			}
		};
		RenderCallback renderCallback = new RenderCallback() {
			@Override
			public void display(MediaPlayer player, ByteBuffer[] nativeBuffers, BufferFormat bufferFormat,
					int displayWidth, int displayHeight) {
				if (nativeBuffers == null || nativeBuffers.length == 0 || nativeBuffers[0] == null) {
					return;
				}
				synchronized (frameLock) {
					if (frame == null || rgbBuffer == null) {
						return;
					}
					IntBuffer ib = nativeBuffers[0].asIntBuffer();
					int count = Math.min(ib.remaining(), rgbBuffer.length);
					if (count <= 0) {
						return;
					}
					ib.get(rgbBuffer, 0, count);
					frame.setRGB(0, 0, frame.getWidth(), frame.getHeight(), rgbBuffer, 0, frame.getWidth());
				}
			}

			@Override
			public void lock(MediaPlayer player) {
			}

			@Override
			public void unlock(MediaPlayer player) {
			}
		};
		mediaPlayer.videoSurface()
				.set(mediaPlayerFactory.videoSurfaces().newVideoSurface(callbackAdapter, renderCallback, true));
	}

	private void applySource() {
		if (!sourceChanged || mediaPlayer == null || controller.isRecording()) {
			return;
		}
		sourceChanged = false;
		if (!play(null)) {
			Trace.trace(Trace.ERROR, "Photobooth could not open " + source);
			status = "Could not open the camera";
		} else {
			status = null;
			if (PhotoboothStream.repeats(source)) {
				mediaPlayer.controls().setRepeat(true);
			}
		}
	}

	private boolean play(String clipPath) {
		String[] options = PhotoboothStream.options(clipPath);
		return mediaPlayer.media().play(source, options);
	}

	private void savePhoto(long now) {
		BufferedImage copy = copyFrame();
		if (copy == null) {
			Trace.trace(Trace.ERROR, "Photobooth had no frame to save");
			return;
		}
		try {
			Path file = PhotoboothFiles.writeJpeg(directory.resolve(captureFileName(now, "jpg")), copy);
			noteSaved(file);
		} catch (IOException e) {
			Trace.trace(Trace.ERROR, "Photobooth could not save a photo", e);
		}
	}

	private void startClip(long now) {
		if (mediaPlayer == null) {
			Trace.trace(Trace.ERROR, "Photobooth had no camera to record");
			return;
		}
		try {
			Files.createDirectories(directory);
			if (controller.hasPlannedFileTime()) {
				clipTarget = PhotoboothFiles.unique(clipFile(controller.fileEpochMs(now), true));
				clipRecording = clipTarget;
			} else {
				clipTarget = null;
				clipRecording = PhotoboothFiles.unique(clipFile(now, true));
			}
		} catch (IOException e) {
			Trace.trace(Trace.ERROR, "Photobooth could not prepare a clip file", e);
			clipTarget = null;
			clipRecording = null;
			return;
		}
		if (!play(clipRecording.toString())) {
			Trace.trace(Trace.ERROR, "Photobooth could not record " + clipRecording);
			clipTarget = null;
			clipRecording = null;
			play(null);
			return;
		}
		Trace.trace(Trace.INFO, "Photobooth recording " + clipRecording.toAbsolutePath());
	}

	private void stopClip() {
		if (mediaPlayer != null) {
			mediaPlayer.controls().stop();
		}
		if (clipTarget == null && clipRecording != null) {
			long taken = controller.fileEpochMs(PhotoboothClock.nowMs());
			try {
				Path desired = clipFile(taken, false);
				if (desired.equals(clipRecording)) {
					clipTarget = clipRecording;
				} else {
					clipTarget = PhotoboothFiles.unique(desired);
				}
			} catch (IOException e) {
				Trace.trace(Trace.ERROR, "Photobooth could not name the clip", e);
			}
		}
		Path saved = finishClip();
		if (mediaPlayer != null) {
			if (!play(null)) {
				Trace.trace(Trace.WARNING, "Photobooth preview did not resume after the clip");
			} else if (PhotoboothStream.repeats(source)) {
				mediaPlayer.controls().setRepeat(true);
			}
		}
		if (saved != null) {
			noteSaved(saved);
		}
		applySource();
	}

	private Path finishClip() {
		Path target = clipTarget;
		Path recording = clipRecording;
		clipTarget = null;
		clipRecording = null;
		if (recording == null && target == null) {
			return null;
		}
		Path written = recording != null ? recording : target;
		Path kept;
		try {
			kept = PhotoboothFiles.finishedClip(written);
		} catch (IOException e) {
			Trace.trace(Trace.ERROR, "Photobooth could not finish the clip " + written, e);
			return null;
		}
		if (kept == null) {
			Trace.trace(Trace.WARNING, "Photobooth clip was missing or empty, not saved");
			return null;
		}
		if (target == null || kept.equals(target)) {
			if (target == null) {
				return null;
			}
			return kept;
		}
		try {
			if (target.getParent() != null) {
				Files.createDirectories(target.getParent());
			}
			Files.move(kept, target, StandardCopyOption.REPLACE_EXISTING);
			return target;
		} catch (IOException e) {
			Trace.trace(Trace.ERROR, "Photobooth could not move the clip into " + target, e);
			return kept;
		}
	}

	private BufferedImage copyFrame() {
		synchronized (frameLock) {
			if (frame == null) {
				return null;
			}
			BufferedImage copy = new BufferedImage(frame.getWidth(), frame.getHeight(), BufferedImage.TYPE_INT_RGB);
			Graphics2D g = copy.createGraphics();
			try {
				g.drawImage(frame, 0, 0, null);
			} finally {
				g.dispose();
			}
			return copy;
		}
	}

	private void releaseCamera() {
		synchronized (wake) {
			if (closed) {
				return;
			}
			closed = true;
		}
		releasePlayer();
		Path saved = finishClip();
		CameraLock held = lock;
		lock = null;
		if (held != null) {
			try {
				held.close();
				Trace.trace(Trace.INFO, "Photobooth released " + held.path());
			} catch (IOException e) {
				Trace.trace(Trace.ERROR, "Photobooth could not release the camera lock", e);
			}
		}
		if (saved != null) {
			noteSaved(saved);
		}
	}

	private void releasePlayer() {
		EmbeddedMediaPlayer player = mediaPlayer;
		MediaPlayerFactory factory = mediaPlayerFactory;
		mediaPlayer = null;
		mediaPlayerFactory = null;
		if (player != null) {
			try {
				player.controls().stop();
			} catch (Throwable t) {
				// the player may already be gone
			}
			try {
				player.release();
			} catch (Throwable t) {
				Trace.trace(Trace.ERROR, "Photobooth could not release VLC", t);
			}
		}
		if (factory != null) {
			try {
				factory.release();
			} catch (Throwable t) {
				Trace.trace(Trace.ERROR, "Photobooth could not release VLC", t);
			}
		}
		synchronized (frameLock) {
			frame = null;
			rgbBuffer = null;
		}
	}

	private void wake() {
		synchronized (wake) {
			wake.notifyAll();
		}
	}

	boolean previewOn() {
		return preview;
	}

	String source() {
		return source;
	}

	Path directory() {
		return directory;
	}

	Path cameraLockPath() {
		return lockPath;
	}

	long uploadDelayMs() {
		return uploadDelayMs;
	}

	int nextSequence() {
		return sequence.getAndIncrement();
	}

	void resetSequence() {
		sequence.set(1);
	}

	String captureFileName(long epochMs, String extension) {
		return PhotoboothFiles.captureName(epochMs, sequence.getAndIncrement(), clientId(), extension);
	}

	/** A clip path. {@code allocate} takes the next sequence; a later call reuses it. */
	private Path clipFile(long epochMs, boolean allocate) {
		if (allocate) {
			clipSequence = nextSequence();
		}
		return directory.resolve(PhotoboothFiles.captureName(epochMs, clipSequence, clientId(), "ts"));
	}

	private String clientId() {
		PresentationClient client = ClientLauncher.getInstance();
		if (client != null) {
			String id = client.getClientId();
			if (id != null && !id.trim().isEmpty()) {
				return id;
			}
		}
		if (clientName != null && !clientName.isEmpty()) {
			return clientName;
		}
		return "client";
	}

	private void noteSaved(Path file) {
		if (file == null) {
			return;
		}
		Trace.trace(Trace.USER, "Photobooth saved " + file.toAbsolutePath());
		PhotoboothUploads.submit(file, uploadDelayMs);
	}
}
