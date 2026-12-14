package org.icpc.tools.presentation.contest.internal.presentations.photobooth;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpServer;

import org.junit.After;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class PhotoboothUploadsTest {
	@After
	public void resetQueue() {
		PhotoboothUploads.resetForTests();
	}

	@Test
	public void uploadDelayHoldsTheFirstAttempt() throws Exception {
		Path file = Files.createTempFile("photobooth-delay", ".jpg");
		Files.writeString(file, "photo");
		PhotoboothUploads.retryMs = 50L;
		long[] started = new long[1];
		PhotoboothUploads.sender = (name, path) -> {
			started[0] = System.currentTimeMillis();
			return true;
		};
		long submitted = System.currentTimeMillis();
		PhotoboothUploads.submit(file, 300L);
		assertTrue(PhotoboothUploads.awaitIdle(3_000L));
		assertTrue(started[0] - submitted >= 250L);
	}

	@Test
	public void failuresRetryOneAtATimeAndNewFilesJoinTheQueue() throws Exception {
		Path dir = Files.createTempDirectory("photobooth-queue");
		Path first = dir.resolve("a.jpg");
		Path second = dir.resolve("b.jpg");
		Files.writeString(first, "a");
		Files.writeString(second, "b");
		PhotoboothUploads.retryMs = 80L;
		List<String> seen = new ArrayList<>();
		AtomicInteger attempts = new AtomicInteger();
		PhotoboothUploads.sender = (name, path) -> {
			synchronized (seen) {
				seen.add(name);
			}
			if ("a.jpg".equals(name) && attempts.getAndIncrement() == 0) {
				return false;
			}
			return true;
		};
		PhotoboothUploads.submit(first, 0L);
		PhotoboothUploads.submit(second, 0L);
		assertTrue(PhotoboothUploads.awaitIdle(5_000L));
		List<String> copy;
		synchronized (seen) {
			copy = new ArrayList<>(seen);
		}
		assertEquals(2, copy.stream().filter("a.jpg"::equals).count());
		assertEquals(1, copy.stream().filter("b.jpg"::equals).count());
		assertTrue(copy.indexOf("b.jpg") < copy.lastIndexOf("a.jpg"));
	}

	@Test
	public void putUsesBasicAuthAndTheFileBody() throws Exception {
		Path file = Files.createTempFile("photobooth-put", ".jpg");
		byte[] body = "jpeg-bytes".getBytes(StandardCharsets.UTF_8);
		Files.write(file, body);
		String expectedAuth = "Basic " + Base64.getEncoder().encodeToString("pres:secret".getBytes(StandardCharsets.UTF_8));
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/photobooth/", exchange -> {
			byte[] got = exchange.getRequestBody().readAllBytes();
			boolean ok = "PUT".equals(exchange.getRequestMethod())
					&& expectedAuth.equals(exchange.getRequestHeaders().getFirst("Authorization"))
					&& java.util.Arrays.equals(body, got);
			byte[] msg = ok ? "ok".getBytes(StandardCharsets.UTF_8) : "no".getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(ok ? 204 : 400, msg.length);
			try (OutputStream out = exchange.getResponseBody()) {
				out.write(msg);
			}
		});
		server.start();
		try {
			int port = server.getAddress().getPort();
			URL url = URI.create("http://127.0.0.1:" + port + "/photobooth/" + file.getFileName()).toURL();
			assertEquals(PhotoboothUploads.Result.OK, PhotoboothUploads.put(url, "pres", "secret", file));
			URL denied = URI.create("http://127.0.0.1:" + port + "/photobooth/" + file.getFileName()).toURL();
			assertEquals(PhotoboothUploads.Result.DROP, PhotoboothUploads.put(denied, "pres", "wrong", file));
		} finally {
			server.stop(0);
		}
	}
}
