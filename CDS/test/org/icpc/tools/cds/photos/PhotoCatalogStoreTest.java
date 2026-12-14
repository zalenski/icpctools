package org.icpc.tools.cds.photos;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.ByteArrayInputStream;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

import org.junit.Test;

public class PhotoCatalogStoreTest {
	@Test
	public void uploadOnlyReplacesDifferentContentsWhenExplicitlyRequested() throws Exception {
		Path work = Files.createTempDirectory("photos");
		try {
			PhotoCatalogStore store = new PhotoCatalogStore(work.resolve("present").toFile());
			assertEquals("created", store.upload("photos-test", "team.png", input("first"), false));
			Path image = work.resolve("present/photos-test/team.png");
			var time = java.nio.file.attribute.FileTime.fromMillis(1000);
			Files.setLastModifiedTime(image, time);
			assertEquals("unchanged", store.upload("photos-test", "team.png", input("first"), false));
			assertEquals(time, Files.getLastModifiedTime(image));
			assertEquals("exists", store.upload("photos-test", "team.png", input("second"), false));
			assertEquals("first", Files.readString(image));
			assertEquals("replaced", store.upload("photos-test", "team.png", input("second"), true));
			assertEquals("second", Files.readString(image));
			assertEquals(1, store.files("photos-test").size());
			assertEquals(1, image.getParent().toFile().list().length);
			store.delete("photos-test", "team.png");
			assertTrue(store.files("photos-test").isEmpty());
		} finally { delete(work); }
	}

	@Test
	public void rejectsTraversalAndSymlinksAndLeavesManualFilesAlone() throws Exception {
		Path work = Files.createTempDirectory("photos-paths");
		try {
			PhotoCatalogStore store = new PhotoCatalogStore(work.resolve("present").toFile());
			for (String name : new String[] { "../secret", "..", "a/b", "a\\b", "" }) {
				try {
					store.upload("photos", name, input("test"), true);
					fail(name);
				} catch (IllegalArgumentException expected) { }
			}
			store.upload("photos", "manual.jpg", input("manual"), false);
			Path outside = work.resolve("outside");
			Files.writeString(outside, "keep");
			Files.createSymbolicLink(work.resolve("present/photos/link.jpg"), outside);
			try {
				store.delete("photos", "link.jpg");
				fail("symlink");
			} catch (IllegalArgumentException expected) { }
			assertEquals("keep", Files.readString(outside));
			assertEquals(1, store.files("photos").size());
			try {
				store.upload("photos", "manual.jpg", input(""), true);
				fail("empty upload");
			} catch (IllegalArgumentException expected) { }
			assertEquals("manual", Files.readString(work.resolve("present/photos/manual.jpg")));
		} finally { delete(work); }
	}

	@Test
	public void servletRequiresAuthenticationAndCanDownloadAnUploadedFile() throws Exception {
		Path work = Files.createTempDirectory("photos-http");
		try (PhotoApiTestServer server = new PhotoApiTestServer(work.toFile())) {
			HttpClient http = HttpClient.newHttpClient();
			var url = server.uri().resolve("/api/photos/catalogs/photos/files/test.png");
			assertEquals(401, http.send(HttpRequest.newBuilder(url).GET().build(), BodyHandlers.ofByteArray()).statusCode());
			String auth = "Basic YWRtaW46cGFzc3dvcmQ=";
			assertEquals(200, http.send(HttpRequest.newBuilder(url).header("Authorization", auth)
					.PUT(HttpRequest.BodyPublishers.ofString("image bytes")).build(), BodyHandlers.ofString()).statusCode());
			var result = http.send(HttpRequest.newBuilder(url).header("Authorization", auth).GET().build(), BodyHandlers.ofByteArray());
			assertArrayEquals("image bytes".getBytes(java.nio.charset.StandardCharsets.UTF_8), result.body());
			assertFalse(Files.exists(work.resolve("present/photos/photos-index.json")));
		} finally { delete(work); }
	}

	@Test
	public void headReturnsFileChecksumWithoutABodyAndReflectsChanges() throws Exception {
		Path work = Files.createTempDirectory("photos-head");
		try (PhotoApiTestServer server = new PhotoApiTestServer(work.toFile())) {
			HttpClient http = HttpClient.newHttpClient();
			var url = server.uri().resolve("/api/photos/catalogs/photos/files/test.png");
			String auth = "Basic YWRtaW46cGFzc3dvcmQ=";
			assertEquals(401, http.send(HttpRequest.newBuilder(url)
					.method("HEAD", HttpRequest.BodyPublishers.noBody()).build(), BodyHandlers.ofByteArray()).statusCode());
			HttpRequest head = HttpRequest.newBuilder(url).header("Authorization", auth)
					.method("HEAD", HttpRequest.BodyPublishers.noBody()).build();
			assertEquals(404, http.send(head, BodyHandlers.ofByteArray()).statusCode());
			server.store.upload("photos", "test.png", input("abc"), false);
			var result = http.send(head, BodyHandlers.ofByteArray());
			assertEquals(200, result.statusCode());
			assertEquals("sha-256=:ungWv48Bz+pBQUDeXa4iI7ADYaOWF3qctBD/YfIAFa0=:",
					result.headers().firstValue("Repr-Digest").orElseThrow());
			assertEquals("3", result.headers().firstValue("Content-Length").orElseThrow());
			assertEquals(0, result.body().length);
			Files.writeString(work.resolve("present/photos/test.png"), "");
			result = http.send(head, BodyHandlers.ofByteArray());
			assertEquals(200, result.statusCode());
			assertEquals("sha-256=:47DEQpj8HBSa+/TImW+5JCeuQeRkm5NMpJWZG3hSuFU=:",
					result.headers().firstValue("Repr-Digest").orElseThrow());
			assertEquals("0", result.headers().firstValue("Content-Length").orElseThrow());
			assertEquals(0, result.body().length);
		} finally {
			delete(work);
		}
	}

	@Test
	public void servletRoutesOnlyTheExpectedPathLevels() throws Exception {
		Path work = Files.createTempDirectory("photos-routes");
		try (PhotoApiTestServer server = new PhotoApiTestServer(work.toFile())) {
			HttpClient http = HttpClient.newHttpClient();
			for (String path : new String[] { "", "/other", "/catalogs/photos", "/catalogs/photos/other",
					"/catalogs/photos/files/test.png/extra" }) {
				var request = HttpRequest.newBuilder(server.uri().resolve("/api/photos" + path))
						.header("Authorization", "Basic YWRtaW46cGFzc3dvcmQ=").GET().build();
				assertEquals(path, 404, http.send(request, BodyHandlers.ofString()).statusCode());
			}
			for (String path : new String[] { "/catalogs", "/catalogs/photos/files" }) {
				var request = HttpRequest.newBuilder(server.uri().resolve("/api/photos" + path))
						.header("Authorization", "Basic YWRtaW46cGFzc3dvcmQ=").GET().build();
				assertEquals(path, 200, http.send(request, BodyHandlers.ofString()).statusCode());
			}
		} finally {
			delete(work);
		}
	}

	static ByteArrayInputStream input(String value) { return new ByteArrayInputStream(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)); }
	static void delete(Path work) throws Exception {
		try (var files = Files.walk(work)) {
			for (Path file : (Iterable<Path>) files.sorted(Comparator.reverseOrder())::iterator) { Files.deleteIfExists(file); }
		}
	}
}
