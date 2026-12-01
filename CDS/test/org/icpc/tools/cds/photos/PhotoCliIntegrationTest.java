package org.icpc.tools.cds.photos;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import org.icpc.tools.photoimporter.CDSPhotoClient;
import org.icpc.tools.photoimporter.Photo;
import org.icpc.tools.photoimporter.PhotoImporter;
import org.icpc.tools.photoimporter.PhotoSync;
import org.junit.Test;

public class PhotoCliIntegrationTest {
	@Test
	public void localCliPreservesNamesSkipsConflictsAndRequiresExplicitCleanup() throws Exception {
		Path work = Files.createTempDirectory("photos-cli");
		try (PhotoApiTestServer server = new PhotoApiTestServer(work.resolve("cds").toFile())) {
			Path source = Files.createDirectory(work.resolve("source"));
			Path image = source.resolve("räv + space.png");
			png(image, 40, 20);
			Path directory = Files.createDirectory(source.resolve("nested"));
			png(directory.resolve("ignored.png"), 40, 20);
			CDSPhotoClient cds = new CDSPhotoClient(server.uri().toString(), "admin", "password", false);
			var uploads = new java.util.concurrent.atomic.AtomicInteger();
			server.beforeUpload = uploads::incrementAndGet;
			cli(server, source, "--max-width", "20");
			assertEquals(1, cds.files("photos").size());
			assertEquals(image.getFileName().toString(), cds.files("photos").get(0).name());
			Path stored = work.resolve("cds/present/photos").resolve(image.getFileName());
			assertEquals(20, ImageIO.read(stored.toFile()).getWidth());
			assertEquals(1, uploads.get());
			assertTrue(cli(server, source, "--max-width", "20").contains("unchanged"));
			assertEquals(1, uploads.get());
			cli(server, source, "--max-width", "10");
			assertEquals(20, ImageIO.read(stored.toFile()).getWidth());
			assertEquals(1, uploads.get());
			cli(server, source, "--max-width", "10", "--overwrite");
			assertEquals(2, uploads.get());
			assertEquals(10, ImageIO.read(stored.toFile()).getWidth());
			assertTrue(cli(server, source, "--max-width", "10", "--overwrite").contains("unchanged"));
			assertEquals(2, uploads.get());
			server.store.upload("photos", "manual.png", PhotoCatalogStoreTest.input("manual"), false);
			cli(server, source, "--delete-other", "--force", "--dry-run");
			assertEquals(2, cds.files("photos").size());
			String output = cli(server, source, "--delete-other", "--force");
			assertTrue(output.contains("manual.png"));
			assertEquals(1, cds.files("photos").size());
			assertEquals(1, stored.getParent().toFile().list().length);
		} finally { PhotoCatalogStoreTest.delete(work); }
	}

	@Test
	public void failuresAndMissingSourcesNeverOfferDeletionAndDuplicateNamesFailBeforeUploading() throws Exception {
		Path work = Files.createTempDirectory("photos-failures");
		try (PhotoApiTestServer server = new PhotoApiTestServer(work.resolve("cds").toFile())) {
			Path image = work.resolve("good.png");
			png(image, 40, 20);
			server.store.upload("photos", "keep.png", PhotoCatalogStoreTest.input("keep"), false);
			CDSPhotoClient cds = new CDSPhotoClient(server.uri().toString(), "admin", "password", false);
			server.beforeUpload = () -> { throw new IllegalStateException("test upload failure"); };
			var result = PhotoSync.run(cds, "photos", List.of(new Photo("new.png", image.toUri())), null, null, false, false, line -> { });
			assertEquals(1, result.failed());
			assertTrue(result.otherFiles().isEmpty());
			try {
				cli(server, work.resolve("missing"), "--delete-other", "--force");
				fail("missing source");
			} catch (Exception expected) { }
			try {
				PhotoSync.run(cds, "photos", List.of(new Photo("x.png", image.toUri()), new Photo("x.png", image.toUri())), null, null, false, false, line -> { });
				fail("duplicate names");
			} catch (java.io.IOException expected) { }
			assertEquals("keep.png", cds.files("photos").get(0).name());
		} finally { PhotoCatalogStoreTest.delete(work); }
	}

	static void png(Path file, int width, int height) throws Exception {
		ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", file.toFile());
	}
	private static String cli(PhotoApiTestServer server, Path source, String... extras) throws Exception {
		var args = new java.util.ArrayList<>(List.of("--cds", server.uri().toString(), "--user", "admin", "--password", "password", "--source", source.toString()));
		args.addAll(List.of(extras));
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		PrintStream old = System.out;
		try (PrintStream output = new PrintStream(bytes, true, java.nio.charset.StandardCharsets.UTF_8)) {
			System.setOut(output);
			PhotoImporter.main(args.toArray(String[]::new));
		} finally { System.setOut(old); }
		return bytes.toString(java.nio.charset.StandardCharsets.UTF_8);
	}
}
