package org.icpc.tools.cds.photos;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

import javax.imageio.ImageIO;

import org.icpc.tools.contest.model.feed.JSONParser;
import org.icpc.tools.contest.model.feed.JSONParser.JsonObject;
import org.icpc.tools.contest.model.photos.PhotoMetadata;
import org.icpc.tools.photoimporter.CDSPhotoClient;
import org.icpc.tools.photoimporter.PhotoSyncService;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class PhotoImportIntegrationTest {
	@Test
	public void localImportUsesHttpReadsOriginalsDirectlyAndSkipsPublishedPhotos() throws Exception {
		File work = Files.createTempDirectory("photo-http-integration").toFile();
		File config = new File(work, "cds");
		File data = new File(work, "importer");
		File source = new File(work, "input");
		assertTrue(source.mkdirs());
		File first = new File(source, "first.png");
		File second = new File(source, "second.png");
		assertTrue(ImageIO.write(new BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB), "png", first));
		Files.copy(first.toPath(), second.toPath());
		try (PhotoApiTestServer server = new PhotoApiTestServer(config)) {
			CDSPhotoClient client = new CDSPhotoClient(server.uri(), "admin", "password", false);
			JsonObject definition = definition(source);
			client.sources("photos-test", definition);
			File display = new File(config, "present/photos-test");
			File manual = new File(display, "manual.jpg");
			Files.writeString(manual.toPath(), "manual");
			try (PhotoSyncService service = new PhotoSyncService(client, data)) {
				service.tick();
			}
			List<PhotoMetadata> records = client.index("photos-test");
			assertEquals(2, records.size());
			for (PhotoMetadata metadata : records) {
				assertEquals("local-import", metadata.importId());
				assertEquals(20, ImageIO.read(new File(display, metadata.file())).getWidth());
				assertFalse(metadata.toJson().containsKey("originalFile"));
				assertFalse(metadata.metadata().containsKey("originalFile"));
			}
			assertFalse(new File(config, "present/original-photos").exists());
			assertFalse(new File(config, "originals").exists());
			byte[] index = Files.readAllBytes(new File(display, PhotoMetadata.INDEX_NAME).toPath());
			try (PhotoSyncService service = new PhotoSyncService(client, data)) {
				service.tick();
			}
			assertTrue(Arrays.equals(index, Files.readAllBytes(new File(display, PhotoMetadata.INDEX_NAME).toPath())));
			assertEquals(5, display.list().length); // Two photos, definitions, index and an untouched manual photo.
		} finally {
			deleteTree(work);
		}
	}

	@Test
	public void catalogIsolationDeletionMissingSourceAndChangedSizeLimits() throws Exception {
		File work = Files.createTempDirectory("photo-http-updates").toFile();
		File config = new File(work, "cds");
		File data = new File(work, "importer");
		File source = new File(work, "input");
		assertTrue(source.mkdirs());
		assertTrue(ImageIO.write(new BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB), "png", new File(source, "first.png")));
		try (PhotoApiTestServer server = new PhotoApiTestServer(config)) {
			CDSPhotoClient client = new CDSPhotoClient(server.uri(), "admin", "password", false);
			client.sources("photos-one", definition(source));
			client.sources("photos-two", definition(source));
			try (PhotoSyncService service = new PhotoSyncService(client, data)) {
				service.tick();
			}
			assertEquals(1, client.index("photos-one").size());
			assertEquals(1, client.index("photos-two").size());
			assertFalse(new File(data, "originals/photos-one").exists());
			assertFalse(new File(data, "originals/photos-two").exists());

			JsonObject updated = definition(source, 10);
			client.sources("photos-one", updated);
			try (PhotoSyncService service = new PhotoSyncService(client, data)) {
				service.tick();
			}
			assertEquals(10, client.index("photos-one").get(0).width());
			assertEquals(20, client.index("photos-two").get(0).width());

			File moved = new File(work, "moved");
			assertTrue(source.renameTo(moved));
			try (PhotoSyncService service = new PhotoSyncService(client, data)) {
				service.tick();
			}
			assertEquals(1, client.index("photos-one").size());
			assertTrue(source.mkdirs());
			try (PhotoSyncService service = new PhotoSyncService(client, data)) {
				service.tick();
			}
			assertTrue(client.index("photos-one").isEmpty());
			assertTrue(client.index("photos-two").isEmpty());
		} finally {
			deleteTree(work);
		}
	}

	@Test
	public void apiRejectsUnauthenticatedRequestsAndInvalidCatalogPaths() throws Exception {
		File work = Files.createTempDirectory("photo-http-security").toFile();
		try (PhotoApiTestServer server = new PhotoApiTestServer(work)) {
			try {
				new CDSPhotoClient(server.uri(), null, null, false).catalogs();
				fail("Expected authentication failure");
			} catch (IOException e) {
				assertTrue(e.getMessage().contains("401"));
			}
			CDSPhotoClient client = new CDSPhotoClient(server.uri(), "admin", "password", false);
			try {
				client.sources("not-a-photo-catalog", new JSONParser("{\"sources\":[]}").readObject());
				fail("Expected invalid catalog rejection");
			} catch (IOException e) {
				assertTrue(e.getMessage().contains("400"));
			}
		} finally {
			deleteTree(work);
		}
	}

	@Test
	public void standaloneMainInstallsDefinitionsAndImportsOverHttp() throws Exception {
		File work = Files.createTempDirectory("photo-cli").toFile();
		File config = new File(work, "cds");
		File data = new File(work, "importer");
		File input = new File(work, "input.png");
		assertTrue(ImageIO.write(new BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB), "png", input));
		File definitions = new File(work, "sources.json");
		PhotoMetadata.writeObject(definitions, definition(input));
		try (PhotoApiTestServer server = new PhotoApiTestServer(config)) {
			File output = new File(work, "cli-output.txt");
			ProcessBuilder builder = new ProcessBuilder(new File(System.getProperty("java.home"), "bin/java").toString(),
					"-Djava.awt.headless=true", "-Djava.io.tmpdir=" + work,
					"-cp", System.getProperty("java.class.path"), "org.icpc.tools.photoimporter.PhotoImporter",
					server.uri().toString(), "admin", "password", "--data", data.toString(),
					"--run", "all", "--catalog", "photos-cli", "--sources", definitions.toString());
			builder.redirectErrorStream(true).redirectOutput(output);
			Process process = builder.start();
			if (!process.waitFor(20, java.util.concurrent.TimeUnit.SECONDS)) {
				process.destroyForcibly();
				fail("Importer CLI did not finish");
			}
			assertEquals(Files.readString(output.toPath()), 0, process.exitValue());
			assertEquals(1, server.store.index("photos-cli").size());
			assertFalse(new File(data, "originals/photos-cli").exists());
		} finally {
			deleteTree(work);
		}
	}

	@Test
	public void unchangedOutputSkipsUploadsAndMissingServerFileIsReuploadedOnMetadataChange() throws Exception {
		File work = Files.createTempDirectory("photo-http-metadata-only").toFile();
		File config = new File(work, "cds");
		File data = new File(work, "importer");
		File input = new File(work, "input.png");
		assertTrue(ImageIO.write(new BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB), "png", input));
		try (PhotoApiTestServer server = new PhotoApiTestServer(config)) {
			CDSPhotoClient client = new CDSPhotoClient(server.uri(), "admin", "password", false);
			client.sources("photos-test", definition(input, 100));
			try (PhotoSyncService service = new PhotoSyncService(client, data)) {
				assertTrue(service.tick());
			}
			PhotoMetadata original = client.index("photos-test").get(0);
			File display = new File(config, "present/photos-test/" + original.file());
			File cached = new File(data, "cache/photos-test/" + original.file());
			java.nio.file.attribute.FileTime sentinel = java.nio.file.attribute.FileTime.fromMillis(1000);
			Files.setLastModifiedTime(display.toPath(), sentinel);
			assertFalse(cached.exists());
			java.util.concurrent.atomic.AtomicInteger uploads = new java.util.concurrent.atomic.AtomicInteger();
			server.beforeUpload = uploads::incrementAndGet;
			client.sources("photos-test", definition(input, 200));
			try (PhotoSyncService service = new PhotoSyncService(client, data)) {
				assertTrue(service.tick());
				assertEquals(0, service.status().get(0).uploaded());
			}
			PhotoMetadata updated = client.index("photos-test").get(0);
			assertFalse(updated.toJson().containsKey("maxWidth"));
			assertEquals("200x", updated.metadata().get("maxSize"));
			assertFalse(new File(cached.getParentFile(), PhotoMetadata.INDEX_NAME).exists());
			assertTrue(updated.fetchTime() >= original.fetchTime());
			assertEquals(sentinel, Files.getLastModifiedTime(display.toPath()));
			assertFalse(cached.exists());
			assertEquals(0, uploads.get());
			// A changed output really is reprocessed and uploaded.
			client.sources("photos-test", definition(input, 20));
			try (PhotoSyncService service = new PhotoSyncService(client, data)) {
				assertTrue(service.tick());
			}
			assertEquals(1, uploads.get());
			assertEquals(20, ImageIO.read(display).getWidth());
			// A missing server file must not turn a metadata update into a phantom success.
			java.util.Map<String, String> different = new java.util.LinkedHashMap<>(client.index("photos-test").get(0).metadata());
			different.put("title", "Changed on CDS");
			server.store.updateMetadata("photos-test", "local-import", client.index("photos-test").get(0).withMetadata(different));
			Files.delete(display.toPath());
			JsonObject heightLimited = definition(input, 30);
			((JsonObject) heightLimited.getArray("sources")[0]).put("maxHeight", 10);
			client.sources("photos-test", heightLimited);
			try (PhotoSyncService service = new PhotoSyncService(client, data)) {
				assertTrue(service.tick());
			}
			assertEquals(2, uploads.get());
			assertEquals(20, ImageIO.read(display).getWidth());
		} finally {
			deleteTree(work);
		}
	}

	private static JsonObject definition(File source) {
		return definition(source, 20);
	}

	private static JsonObject definition(File source, int maxWidth) {
		JsonObject entry = new JsonObject();
		entry.put("id", "local-import");
		entry.put("source", source.toURI().toString());
		entry.put("enabled", Boolean.TRUE);
		entry.put("maxWidth", Integer.valueOf(maxWidth));
		JsonObject definition = new JsonObject();
		definition.put("sources", new Object[] { entry });
		return definition;
	}

	private static void deleteTree(File file) throws IOException {
		try (java.util.stream.Stream<java.nio.file.Path> paths = Files.walk(file.toPath())) {
			for (java.nio.file.Path path : (Iterable<java.nio.file.Path>) paths.sorted(Comparator.reverseOrder())::iterator) {
				Files.deleteIfExists(path);
			}
		}
	}
}
