package org.icpc.tools.cds.photos;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Comparator;
import java.util.Map;

import org.icpc.tools.contest.model.photos.PhotoMetadata;
import org.icpc.tools.contest.model.feed.JSONParser;
import org.icpc.tools.contest.model.feed.JSONParser.JsonObject;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class PhotoCatalogStoreTest {
	@Test
	public void preservesManualFilesAndOtherImportsAndReusesAllocatedNames() throws Exception {
		File config = Files.createTempDirectory("photo-store").toFile();
		try {
			PhotoCatalogStore store = new PhotoCatalogStore(config);
			File folder = new File(config, "present/photos");
			assertTrue(folder.mkdirs());
			Files.writeString(new File(folder, "photo.jpg").toPath(), "manual");
			PhotoMetadata first = store.upload("photos", "first", metadata("first"), bytes("first"));
			PhotoMetadata second = store.upload("photos", "second", metadata("second"), bytes("second"));
			assertFalse(first.file().equals(second.file()));
			assertFalse(first.file().equals("photo.jpg"));
			assertEquals(first.file(), store.upload("photos", "first", metadata("first"), bytes("updated")).file());
			store.delete("photos", "first", "1");
			assertEquals(1, store.index("photos").size());
			assertEquals("second", store.index("photos").get(0).importId());
			assertEquals("second", Files.readString(new File(folder, second.file()).toPath()));
			assertEquals("manual", Files.readString(new File(folder, "photo.jpg").toPath()));
		} finally {
			deleteTree(config);
		}
	}

	@Test
	public void rejectsPathsAndOwnershipMismatchAndKeepsIndexOnInterruptedUpload() throws Exception {
		File config = Files.createTempDirectory("photo-store-invalid").toFile();
		try {
			PhotoCatalogStore store = new PhotoCatalogStore(config);
			PhotoMetadata first = store.upload("photos", "first", metadata("first"), bytes("original"));
			try {
				store.upload("photos", "second", metadata("first"), bytes("overwrite"));
				fail("Expected ownership rejection");
			} catch (IllegalArgumentException expected) {
				assertEquals(1, store.index("photos").size());
			}
			try {
				store.upload("photos", "first", metadata("first").withFile("../outside.jpg"), bytes("bad"));
				fail("Expected path rejection");
			} catch (IllegalArgumentException expected) {
				assertFalse(new File(config, "outside.jpg").exists());
			}
			try {
				store.upload("photos", "first", metadata("first"), new InputStream() {
					@Override
					public int read() throws IOException {
						throw new IOException("connection lost");
					}
				});
				fail("Expected interrupted upload");
			} catch (IOException expected) {
				assertEquals("connection lost", expected.getMessage());
			}
			File folder = new File(config, "present/photos");
			assertEquals("original", Files.readString(new File(folder, first.file()).toPath()));
			assertEquals(1, store.index("photos").size());
			for (String name : folder.list()) {
				assertFalse(name.endsWith(".tmp"));
			}
		} finally {
			deleteTree(config);
		}
	}

	@Test
	public void metadataUpdatesPreserveImageAndCannotClaimAnotherImportsPhoto() throws Exception {
		File config = Files.createTempDirectory("photo-store-metadata").toFile();
		try {
			PhotoCatalogStore store = new PhotoCatalogStore(config);
			PhotoMetadata first = store.upload("photos", "first", metadata("first"), bytes("image"));
			File image = new File(config, "present/photos/" + first.file());
			java.nio.file.attribute.FileTime timestamp = Files.getLastModifiedTime(image.toPath());
			PhotoMetadata updated = store.updateMetadata("photos", "first",
					first.withMetadata(Map.of("title", "New title", "custom", "42")).withFile("ignored.jpg"));
			assertEquals(first.file(), updated.file());
			assertEquals("New title", store.index("photos").get(0).metadata().get("title"));
			assertEquals(timestamp, Files.getLastModifiedTime(image.toPath()));
			assertEquals("image", Files.readString(image.toPath()));
			try {
				store.updateMetadata("photos", "second", first);
				fail("Ownership mismatch must be rejected");
			} catch (IllegalArgumentException expected) {
				assertEquals("first", store.index("photos").get(0).importId());
			}
			Map<String, String> arbitrary = Map.of("originalUrl", "different", "anything", "client-owned");
			PhotoMetadata changed = new PhotoMetadata("first", "1", "ignored.jpg", 80, 40, first.fetchTime(), arbitrary);
			PhotoMetadata stored = store.updateMetadata("photos", "first", changed);
			assertEquals(80, stored.width());
			assertEquals("different", stored.metadata().get("originalUrl"));
			assertEquals("image", Files.readString(image.toPath()));
			assertEquals(timestamp, Files.getLastModifiedTime(image.toPath()));
			org.junit.Assert.assertNull(store.updateMetadata("photos", "other", metadata("other")));
		} finally {
			deleteTree(config);
		}
	}

	private static PhotoMetadata metadata(String importId) {
		return new PhotoMetadata(importId, "1", "photo.jpg", 40, 20, 1700000000000L, Map.of("title", "Title"));
	}

	@Test
	public void stringMetadataAndFetchTimeSurviveIndexRewrites() throws Exception {
		File config = Files.createTempDirectory("photo-free-metadata").toFile();
		try {
			PhotoCatalogStore store = new PhotoCatalogStore(config);
			Map<String, String> free = Map.of("a\"b", "literal\\n and \"quotes\" åäö 😀", "rating", "1.23456789");
			PhotoMetadata supplied = new PhotoMetadata("first", "1", "photo.jpg", 40, 20, 9007199254740993L, free);
			PhotoMetadata uploaded = store.upload("photos", "first", supplied, bytes("image"));
			// Another upload rewrites the whole index, including the first client's metadata.
			store.upload("photos", "other", metadata("other").withMetadata(null), bytes("other"));
			PhotoMetadata saved = store.index("photos").get(0);
			assertEquals(uploaded.file(), saved.file());
			assertEquals(40, saved.width());
			assertEquals(20, saved.height());
			assertEquals(9007199254740993L, saved.fetchTime());
			assertEquals(free, saved.metadata());
			assertEquals(7, saved.toJson().props.size());
			for (String key : new String[] { "importId", "photoId", "file", "width", "height", "fetchTime", "metadata" }) {
				assertTrue(saved.toJson().containsKey(key));
			}
			assertFalse(saved.metadata().containsKey("fetchTime"));
			assertFalse(store.index("photos").get(1).toJson().containsKey("metadata"));
		} finally {
			deleteTree(config);
		}
	}

	@Test
	public void httpMetadataUpdatesPreserveStringsAndRejectInvalidFields() throws Exception {
		File config = Files.createTempDirectory("photo-api-free-metadata").toFile();
		try (PhotoApiTestServer api = new PhotoApiTestServer(config)) {
			api.store.upload("photos", "first", metadata("first"), bytes("image"));
			java.net.http.HttpClient client = java.net.http.HttpClient.newHttpClient();
			java.net.URI uri = api.uri().resolve("/api/photos/catalogs/photos/imports/first/photos");
			String auth = "Basic " + java.util.Base64.getEncoder().encodeToString("admin:password".getBytes(StandardCharsets.UTF_8));
			JsonObject request = metadata("first").withMetadata(Map.of("a\"b", "text\\n", "title", "åäö 😀")).toJson();
			java.io.StringWriter output = new java.io.StringWriter();
			new org.icpc.tools.contest.model.feed.JSONWriter(output).writeObject(request);
			var response = client.send(java.net.http.HttpRequest.newBuilder(uri).header("Authorization", auth)
					.header("Content-Type", "application/json").PUT(java.net.http.HttpRequest.BodyPublishers.ofString(output.toString())).build(),
					java.net.http.HttpResponse.BodyHandlers.ofString());
			assertEquals(response.body(), 200, response.statusCode());
			PhotoMetadata saved = PhotoMetadata.fromJson(new JSONParser(response.body()).readObject());
			assertEquals("text\\n", saved.metadata().get("a\"b"));
			assertEquals("åäö 😀", saved.metadata().get("title"));
			assertEquals(1700000000000L, saved.fetchTime());
			for (String invalid : new String[] { "\"width\":-1", "\"width\":1.5", "\"fetchTime\":1.5",
					"\"fetchTime\":9223372036854775808", "\"metadata\":[]", "\"metadata\":{\"nested\":{}}",
					"\"metadata\":{\"flag\":true}", "\"metadata\":{\"value\":null}" }) {
				String bad = "{\"importId\":\"first\",\"photoId\":\"1\"," + invalid + "}";
				response = client.send(java.net.http.HttpRequest.newBuilder(uri).header("Authorization", auth)
						.header("Content-Type", "application/json").PUT(java.net.http.HttpRequest.BodyPublishers.ofString(bad)).build(),
						java.net.http.HttpResponse.BodyHandlers.ofString());
				assertEquals(response.body(), 400, response.statusCode());
			}
		} finally {
			deleteTree(config);
		}
	}

	private static InputStream bytes(String value) {
		return new ByteArrayInputStream(value.getBytes(StandardCharsets.UTF_8));
	}

	private static void deleteTree(File file) throws IOException {
		try (java.util.stream.Stream<java.nio.file.Path> paths = Files.walk(file.toPath())) {
			for (java.nio.file.Path path : (Iterable<java.nio.file.Path>) paths.sorted(Comparator.reverseOrder())::iterator) {
				Files.deleteIfExists(path);
			}
		}
	}
}
