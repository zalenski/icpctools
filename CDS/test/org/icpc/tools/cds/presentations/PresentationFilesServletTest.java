package org.icpc.tools.cds.presentations;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

public class PresentationFilesServletTest {
	@Test
	public void getRendersASortedListingWithAnETag() throws Exception {
		Path folder = Files.createTempDirectory("directory-etag");
		try {
			Files.writeString(folder.resolve("z.jpg"), "z");
			Files.writeString(folder.resolve("a + räven.jpg"), "a");
			Exchange response = listing(folder, "GET");
			assertEquals(200, response.status);
			assertTrue(response.forwarded);
			assertEquals(folder.getFileName().toString(), response.attributes.get("folder"));
			File[] files = (File[]) response.attributes.get("files");
			assertArrayEquals(new String[] { "a + räven.jpg", "z.jpg" },
					Arrays.stream(files).map(File::getName).toArray(String[]::new));
			assertTrue(response.etag().startsWith("W/\""));
			assertEquals(response.etag(), listing(folder, "GET").etag());
		} finally {
			delete(folder);
		}
	}

	@Test
	public void matchingConditionsReturn304WithoutRendering() throws Exception {
		Path folder = Files.createTempDirectory("directory-conditional");
		try {
			String etag = listing(folder, "GET").etag();
			for (String method : List.of("GET", "HEAD")) {
				for (String condition : List.of(etag, etag.substring(2), "*", "\"other\", " + etag)) {
					Exchange response = listing(folder, method, condition);
					assertEquals(304, response.status);
					assertEquals(etag, response.etag());
					assertFalse(response.forwarded);
				}
			}
			assertEquals(304, listing(folder, "GET", "\"other\"", etag).status);
			Exchange changed = listing(folder, "GET", "W/\"other\"");
			assertEquals(200, changed.status);
			assertTrue(changed.forwarded);
		} finally {
			delete(folder);
		}
	}

	@Test
	public void tagTracksAddedRemovedAndRenamedEntriesButNotImageContents() throws Exception {
		Path folder = Files.createTempDirectory("directory-changes");
		try {
			String empty = listing(folder, "GET").etag();
			Path file = folder.resolve("photo.jpg");
			Files.writeString(file, "first");
			String original = listing(folder, "GET").etag();
			assertNotEquals(empty, original);
			Files.writeString(file, "different image bytes");
			assertEquals(original, listing(folder, "GET").etag());
			Path renamed = Files.move(file, folder.resolve("renamed.jpg"));
			assertNotEquals(original, listing(folder, "GET").etag());
			Files.delete(renamed);
			assertEquals(empty, listing(folder, "GET").etag());
			Files.createDirectory(folder.resolve("nested"));
			assertNotEquals(empty, listing(folder, "GET").etag());
		} finally {
			delete(folder);
		}
	}

	@Test
	public void headReturnsTheSameTagWithoutForwardingOrAnEmptyContentLength() throws Exception {
		Path folder = Files.createTempDirectory("directory-head");
		try {
			Files.writeString(folder.resolve("photo.jpg"), "image");
			Exchange response = listing(folder, "HEAD");
			assertEquals(200, response.status);
			assertEquals(listing(folder, "GET").etag(), response.etag());
			assertFalse(response.forwarded);
			assertFalse(response.headers.containsKey("Content-Length"));
		} finally {
			delete(folder);
		}
	}

	private static Exchange listing(Path folder, String method, String... conditions) throws Exception {
		Exchange exchange = new Exchange();
		HttpServletRequest request = proxy(HttpServletRequest.class, (object, call, args) -> {
			switch (call.getName()) {
				case "getMethod": return method;
				case "getHeaders": return Collections.enumeration(List.of(conditions));
				case "setAttribute": exchange.attributes.put((String) args[0], args[1]); return null;
				case "getRequestDispatcher":
					assertEquals("/WEB-INF/jsps/directory.jsp", args[0]);
					return proxy(RequestDispatcher.class, (dispatcher, operation, parameters) -> {
						exchange.forwarded = true;
						return null;
					});
				default: return null;
			}
		});
		HttpServletResponse response = proxy(HttpServletResponse.class, (object, call, args) -> {
			switch (call.getName()) {
				case "setHeader": exchange.headers.put((String) args[0], (String) args[1]); break;
				case "setStatus": case "sendError": exchange.status = (int) args[0]; break;
				case "getWriter": case "getOutputStream": throw new AssertionError("Unexpected response body");
				default: break;
			}
			return null;
		});
		PresentationFilesServlet.sendDirectory(folder.toFile(), request, response);
		return exchange;
	}

	private static class Exchange {
		int status = 200;
		boolean forwarded;
		final Map<String, String> headers = new HashMap<>();
		final Map<String, Object> attributes = new HashMap<>();

		String etag() {
			return headers.get("ETag");
		}
	}

	@SuppressWarnings("unchecked")
	private static <T> T proxy(Class<T> type, java.lang.reflect.InvocationHandler handler) {
		return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type }, handler);
	}

	private static void delete(Path folder) throws Exception {
		try (var files = Files.walk(folder)) {
			for (Path file : (Iterable<Path>) files.sorted(Comparator.reverseOrder())::iterator) {
				Files.delete(file);
			}
		}
	}
}
