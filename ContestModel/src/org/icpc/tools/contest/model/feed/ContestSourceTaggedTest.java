package org.icpc.tools.contest.model.feed;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;

import org.icpc.tools.contest.model.feed.ContestSource.Tagged;
import org.junit.Test;

import com.sun.net.httpserver.HttpServer;

public class ContestSourceTaggedTest {
	@Test
	public void fileResultsCarryTagsAndExistingCallsStillReturnFiles() throws Exception {
		try (Fixture fixture = new Fixture()) {
			Tagged<File> first = fixture.source.getFile("/files/file.txt", null).orElseThrow();
			assertEquals("W/\"one\"", first.etag());
			assertEquals("first", Files.readString(first.value().toPath()));
			assertEquals(1, fixture.requests.get());
			assertTrue(fixture.source.getFile("/files/file.txt", first.etag()).isEmpty());
			assertEquals(first.etag(), fixture.lastCondition);
			assertEquals(2, fixture.requests.get());
			assertEquals("first", Files.readString(fixture.source.getFile("/files/file.txt").toPath()));
			assertEquals(3, fixture.requests.get());
		}
	}

	@Test
	public void unchangedDirectorySkipsParsingAndMakesOneRequest() throws Exception {
		try (Fixture fixture = new Fixture()) {
			Tagged<String[]> first = fixture.source.getDirectory("/listing", null).orElseThrow();
			assertArrayEquals(new String[] { "first.jpg" }, first.value());
			assertEquals(1, fixture.requests.get());
			File cached = fixture.source.getFile("/listing/");
			Files.writeString(cached.toPath(), "not valid listing XML");
			int before = fixture.requests.get();
			assertTrue(fixture.source.getDirectory("/listing", first.etag()).isEmpty());
			assertEquals(before + 1, fixture.requests.get());
			Files.writeString(cached.toPath(), Fixture.listing("first.jpg"));
			assertArrayEquals(first.value(), fixture.source.getDirectory("/listing"));
		}
	}

	@Test
	public void anotherCallersCacheUpdateIsStillReturnedForTheOlderTag() throws Exception {
		try (Fixture fixture = new Fixture()) {
			Tagged<String[]> first = fixture.source.getDirectory("/listing", null).orElseThrow();
			fixture.etag = "\"two\"";
			fixture.name = "second.jpg";
			assertArrayEquals(new String[] { "second.jpg" }, fixture.source.getDirectory("/listing"));
			Tagged<String[]> updated = fixture.source.getDirectory("/listing", first.etag()).orElseThrow();
			assertEquals("\"two\"", updated.etag());
			assertArrayEquals(new String[] { "second.jpg" }, updated.value());
			assertEquals(3, fixture.requests.get());
			assertEquals(1, fixture.notModified.get());
			assertTrue(fixture.source.getDirectory("/listing", updated.etag()).isEmpty());
		}
	}

	@Test
	public void changedTagReplacesBytesEvenWithTheSameLastModifiedDate() throws Exception {
		try (Fixture fixture = new Fixture()) {
			fixture.lastModified = "Mon, 14 Dec 2026 10:00:00 GMT";
			Tagged<File> first = fixture.source.getFile("/files/file.txt", null).orElseThrow();
			fixture.etag = "\"two\"";
			fixture.contents = "second";
			Tagged<File> updated = fixture.source.getFile("/files/file.txt", first.etag()).orElseThrow();
			assertEquals("\"two\"", updated.etag());
			assertEquals("second", Files.readString(updated.value().toPath()));
		}
	}

	@Test
	public void sourcesWithoutTagsAlwaysReturnValues() throws Exception {
		try (Fixture fixture = new Fixture()) {
			fixture.etag = null;
			for (int i = 0; i < 2; i++) {
				Tagged<File> file = fixture.source.getFile("/files/file.txt", "old-tag").orElseThrow();
				assertNull(file.etag());
				Tagged<String[]> directory = fixture.source.getDirectory("/listing", "old-tag").orElseThrow();
				assertNull(directory.etag());
				assertArrayEquals(new String[] { "first.jpg" }, directory.value());
			}
			assertEquals(4, fixture.requests.get());
		}
		Path folder = Files.createTempDirectory("tagged-disk");
		ContestSource previous = ContestSource.getInstance();
		try {
			Files.writeString(folder.resolve("photo.jpg"), "image");
			DiskContestSource disk = new DiskContestSource(folder.toFile());
			assertNull(disk.getFile("photo.jpg", "old-tag").orElseThrow().etag());
			assertTrue(Arrays.asList(disk.getDirectory("", "old-tag").orElseThrow().value()).contains("photo.jpg"));
		} finally {
			ContestSource.instance = previous;
			DiskContestSource.deleteDirectory(folder.toFile());
		}
	}

	@Test
	public void missingFilesAndParseFailuresAreNotReportedAsUnchanged() throws Exception {
		try (Fixture fixture = new Fixture()) {
			try {
				fixture.source.getFile("/missing", "old-tag");
				fail("missing file");
			} catch (FileNotFoundException expected) {
				assertFalse(fixture.source.getFile("/missing").exists());
			}
			fixture.invalidListing = true;
			try {
				fixture.source.getDirectory("/listing", "old-tag");
				fail("invalid listing");
			} catch (IOException expected) {
				assertNull(fixture.source.getDirectory("/listing"));
			}
		}
	}

	private static final class Fixture implements AutoCloseable {
		final HttpServer server;
		final RESTContestSource source;
		final ContestSource previous = ContestSource.getInstance();
		final AtomicInteger requests = new AtomicInteger();
		final AtomicInteger notModified = new AtomicInteger();
		volatile String etag = "W/\"one\"";
		volatile String lastCondition;
		volatile String lastModified;
		volatile String contents = "first";
		volatile String name = "first.jpg";
		volatile boolean invalidListing;

		Fixture() throws Exception {
			server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
			server.createContext("/", exchange -> {
				requests.incrementAndGet();
				lastCondition = exchange.getRequestHeaders().getFirst("If-None-Match");
				try {
					if (exchange.getRequestURI().getPath().equals("/missing")) {
						exchange.sendResponseHeaders(404, -1);
						return;
					}
					if (etag != null) {
						exchange.getResponseHeaders().set("ETag", etag);
						if (etag.equals(lastCondition)) {
							notModified.incrementAndGet();
							exchange.sendResponseHeaders(304, -1);
							return;
						}
					}
					if (lastModified != null) {
						exchange.getResponseHeaders().set("Last-Modified", lastModified);
					}
					String body = exchange.getRequestURI().getPath().equals("/listing/")
							? (invalidListing ? "bad XML" : listing(name)) : contents;
					byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
					exchange.sendResponseHeaders(200, bytes.length);
					exchange.getResponseBody().write(bytes);
				} finally {
					exchange.close();
				}
			});
			server.start();
			source = new RESTContestSource("http://127.0.0.1:" + server.getAddress().getPort() + "/contests/test", null, null) {
				@Override
				protected void cacheSpecVersion() { }
			};
		}

		static String listing(String name) {
			return "<html><table><tr><td><a href=\"" + name + "\">photo</a></td></tr></table></html>";
		}

		@Override
		public void close() {
			server.stop(0);
			ContestSource.instance = previous;
			DiskContestSource.deleteDirectory(source.getRootFolder());
		}
	}
}
