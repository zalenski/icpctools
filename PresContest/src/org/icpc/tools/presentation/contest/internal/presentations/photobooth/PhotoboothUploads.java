package org.icpc.tools.presentation.contest.internal.presentations.photobooth;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.function.BiPredicate;

import org.icpc.tools.contest.Trace;
import org.icpc.tools.contest.model.feed.ContestSource;
import org.icpc.tools.contest.model.feed.HTTPSSecurity;
import org.icpc.tools.contest.model.feed.RESTContestSource;

/**
 * Uploads captured files to {@code PUT /photobooth/<filename>} on the CDS. One thread walks the
 * queue so capture, countdown, and preview keep running. {@code upload_delay} holds a new file
 * before its first attempt. A failure goes to the back of the queue and is tried again after ten
 * seconds, one file at a time. New captures join the same queue.
 */
public final class PhotoboothUploads {
	static final long RETRY_MS = 10_000L;

	enum Result {
		OK, RETRY, DROP
	}

	private static final class Job {
		final Path file;
		final int generation;
		long notBefore;

		Job(Path file, long notBefore, int generation) {
			this.file = file;
			this.notBefore = notBefore;
			this.generation = generation;
		}
	}

	private static final Object LOCK = new Object();
	private static final ArrayDeque<Job> queue = new ArrayDeque<>();
	private static Thread worker;
	private static boolean busy;
	private static int generation;

	/** Tests shorten the gap between retries. */
	static volatile long retryMs = RETRY_MS;
	/** Tests replace the CDS call. The predicate is the filename and the file. */
	static volatile BiPredicate<String, Path> sender;

	private PhotoboothUploads() {
	}

	public static void submit(Path file, long delayMs) {
		if (file == null) {
			return;
		}
		long delay = Math.max(0L, delayMs);
		synchronized (LOCK) {
			queue.addLast(new Job(file, System.currentTimeMillis() + delay, generation));
			startWorker();
			LOCK.notifyAll();
		}
	}

	private static void startWorker() {
		if (worker != null && worker.isAlive()) {
			return;
		}
		worker = new Thread(PhotoboothUploads::loop, "Photobooth upload");
		worker.setDaemon(true);
		worker.start();
	}

	private static void loop() {
		while (!Thread.currentThread().isInterrupted()) {
			Job job;
			synchronized (LOCK) {
				long now = System.currentTimeMillis();
				job = pollReady(now);
				if (job == null) {
					try {
						LOCK.wait(millisUntilReady(now));
					} catch (InterruptedException e) {
						Thread.currentThread().interrupt();
						return;
					}
					continue;
				}
				busy = true;
			}
			Result result = Result.RETRY;
			try {
				result = send(job);
			} catch (RuntimeException e) {
				Trace.trace(Trace.WARNING, "Photobooth upload failed for " + job.file, e);
			}
			synchronized (LOCK) {
				busy = false;
				if (job.generation != generation) {
					// a test discarded this queue
				} else if (result == Result.OK) {
					Trace.trace(Trace.USER, "Photobooth uploaded " + job.file.toAbsolutePath());
				} else if (result == Result.RETRY) {
					job.notBefore = System.currentTimeMillis() + retryMs;
					queue.addLast(job);
				} else {
					Trace.trace(Trace.ERROR, "Photobooth gave up uploading " + job.file.toAbsolutePath());
				}
				LOCK.notifyAll();
			}
		}
	}

	/** The first file that may start now. Files that are still waiting keep their place. */
	private static Job pollReady(long now) {
		int size = queue.size();
		for (int i = 0; i < size; i++) {
			Job job = queue.removeFirst();
			if (job.notBefore <= now) {
				return job;
			}
			queue.addLast(job);
		}
		return null;
	}

	private static long millisUntilReady(long now) {
		if (queue.isEmpty()) {
			return 0L;
		}
		long soonest = Long.MAX_VALUE;
		for (Job job : queue) {
			soonest = Math.min(soonest, job.notBefore);
		}
		return Math.max(1L, soonest - now);
	}

	private static Result send(Job job) {
		if (!Files.isRegularFile(job.file)) {
			Trace.trace(Trace.WARNING, "Photobooth upload skipped missing " + job.file);
			return Result.DROP;
		}
		String name = job.file.getFileName().toString();
		BiPredicate<String, Path> hook = sender;
		if (hook != null) {
			if (hook.test(name, job.file)) {
				return Result.OK;
			}
			return Result.RETRY;
		}
		return sendToCds(job.file);
	}

	private static Result sendToCds(Path file) {
		ContestSource source = ContestSource.getInstance();
		if (!(source instanceof RESTContestSource)) {
			Trace.trace(Trace.WARNING, "Photobooth cannot upload " + file.getFileName() + " without a CDS connection");
			return Result.DROP;
		}
		RESTContestSource rest = (RESTContestSource) source;
		URL contest = rest.getURL();
		if (contest == null) {
			Trace.trace(Trace.WARNING, "Photobooth cannot upload " + file.getFileName() + " without a CDS connection");
			return Result.DROP;
		}
		try {
			URI target = new URI(contest.getProtocol(), null, contest.getHost(), contest.getPort(),
					"/photobooth/" + file.getFileName(), null, null);
			return put(target.toURL(), rest.getUser(), rest.getPassword(), file);
		} catch (Exception e) {
			Trace.trace(Trace.WARNING, "Photobooth upload of " + file.getFileName() + " failed", e);
			return Result.RETRY;
		}
	}

	static Result put(URL url, String user, String password, Path file) {
		HttpURLConnection conn = null;
		try {
			conn = HTTPSSecurity.createConnection(url, user, password);
			conn.setRequestMethod("PUT");
			conn.setDoOutput(true);
			conn.setInstanceFollowRedirects(false);
			conn.setFixedLengthStreamingMode(Files.size(file));
			try (OutputStream out = conn.getOutputStream()) {
				Files.copy(file, out);
			}
			int code = conn.getResponseCode();
			if (code >= 200 && code < 300) {
				return Result.OK;
			}
			Trace.trace(Trace.WARNING, "Photobooth upload of " + file.getFileName() + " returned " + code);
			if (code == HttpURLConnection.HTTP_BAD_REQUEST || (code >= 300 && code < 400)) {
				return Result.DROP;
			}
			return Result.RETRY;
		} catch (Exception e) {
			Trace.trace(Trace.WARNING, "Photobooth upload of " + file.getFileName() + " failed", e);
			return Result.RETRY;
		} finally {
			if (conn != null) {
				conn.disconnect();
			}
		}
	}

	static int pending() {
		synchronized (LOCK) {
			return queue.size() + (busy ? 1 : 0);
		}
	}

	static boolean awaitIdle(long timeoutMs) throws InterruptedException {
		long deadline = System.currentTimeMillis() + timeoutMs;
		synchronized (LOCK) {
			while (queue.size() + (busy ? 1 : 0) > 0) {
				long left = deadline - System.currentTimeMillis();
				if (left <= 0) {
					return false;
				}
				LOCK.wait(left);
			}
		}
		return true;
	}

	static void resetForTests() {
		synchronized (LOCK) {
			generation++;
			queue.clear();
			sender = null;
			retryMs = RETRY_MS;
			LOCK.notifyAll();
		}
	}
}
