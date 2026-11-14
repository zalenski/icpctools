package org.icpc.tools.cds.photos;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import javax.imageio.ImageIO;

import org.icpc.tools.contest.model.feed.JSONParser.JsonObject;
import org.icpc.tools.contest.model.photos.PhotoMetadata;
import org.icpc.tools.photoimporter.FlickrPhotoSource;
import org.icpc.tools.photoimporter.Photo;
import org.icpc.tools.photoimporter.PhotoImporter;
import org.icpc.tools.photoimporter.DownloadedPhotoSource;
import org.icpc.tools.photoimporter.PhotoSourceRegistry;
import org.junit.Test;

public class FlickrPublishIntegrationTest {
	@Test
	public void titleChangesOnlyUpdateMetadataAndOriginalFilenamesStayLocal() throws Exception {
		Path work = Files.createTempDirectory("photo-publish-metadata");
		AtomicReference<String> title = new AtomicReference<>("First title");
		AtomicInteger downloads = new AtomicInteger();
		PhotoSourceRegistry.register("flickr", (uri, key, tag) -> new DownloadedPhotoSource() {
			public String getType() { return "flickr"; }
			public String getUri() { return uri; }
			protected List<Photo> fetchPhotos() {
				return List.of(new Photo("1", title.get(), "Photographer", "4", "https://example.test/photo.png"));
			}
			public void fetchOriginal(Photo photo, File destination) throws java.io.IOException {
				downloads.incrementAndGet();
				ImageIO.write(new BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB), "png", destination);
			}
		});
		try (PhotoApiTestServer cds = new PhotoApiTestServer(work.resolve("cds").toFile())) {
			Path data = work.resolve("data");
			PhotoImporter.main(new String[] { "--data", data.toString(), "--cds", cds.uri().toString(),
					"--user", "admin", "--password", "password", "--flickr-key", "test-key",
					"--id", "album", "--source", "flickr://album/42", "--max-width", "20", "--run" });
			AtomicInteger uploads = new AtomicInteger();
			cds.beforeUpload = uploads::incrementAndGet;
			title.set("New \"title\" with literal \\n");
			PhotoImporter.main(new String[] { "--data", data.toString(), "--run", "album" });
			PhotoMetadata stored = cds.store.index("photos").get(0);
			assertEquals(title.get(), stored.metadata().get("title"));
			assertTrue(stored.fetchTime() > 0);
			assertFalse(stored.metadata().containsKey("fetchTime"));
			assertEquals(20, stored.width());
			assertEquals(10, stored.height());
			assertFalse(stored.metadata().containsKey("originalFile"));
			assertEquals("20x", stored.metadata().get("maxSize"));
			assertFalse(stored.toJson().containsKey("sourceType"));
			assertEquals(0, uploads.get());
			assertEquals(1, downloads.get());
			try (var files = Files.walk(data)) {
				Path local = files.filter(path -> path.getFileName().toString().equals("originals-index.json")).findFirst().orElseThrow();
				JsonObject entry = (JsonObject) PhotoMetadata.readObject(local.toFile()).getArray("originals")[0];
				assertNotNull(entry.getString("file"));
				assertEquals(5, entry.props.size());
			}
			// The CDS index is sufficient even on an importer without any local cache.
			Path fresh = work.resolve("fresh-importer");
			PhotoImporter.main(new String[] { "--data", fresh.toString(), "--cds", cds.uri().toString(),
					"--user", "admin", "--password", "password", "--flickr-key", "test-key", "--run", "album" });
			assertEquals(1, downloads.get());
			assertEquals(0, uploads.get());
			// Changed limits reuse the saved original and do not leave a scaled image behind.
			PhotoImporter.main(new String[] { "--data", data.toString(), "--id", "album", "--max-width", "10", "--run" });
			assertEquals(1, downloads.get());
			assertEquals(1, uploads.get());
			assertEquals(10, cds.store.index("photos").get(0).width());
			try (var files = Files.walk(data)) {
				assertFalse(files.anyMatch(path -> path.toString().contains(File.separator + "cache" + File.separator)
						&& path.toString().endsWith(".png")));
			}
		} finally {
			PhotoSourceRegistry.register("flickr", FlickrPhotoSource::new);
			try (var files = Files.walk(work)) {
				for (Path path : (Iterable<Path>) files.sorted(Comparator.reverseOrder())::iterator) {
					Files.deleteIfExists(path);
				}
			}
		}
	}
}
