package org.icpc.tools.photoimporter;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import javax.imageio.ImageIO;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

@RunWith(JUnit4.class)
public class PhotoSyncTest {
	@Test
	public void onlyManagesFilesItCreated() throws Exception {
		File display = Files.createTempDirectory("photo-sync").toFile();
		File originals = Files.createTempDirectory("photo-originals").toFile();
		try {
			write(new File(display, "manual.jpg"), "manual");
			write(new File(display, "notes.txt"), "notes");
			write(new File(originals, "keep.jpg"), "keep");

			OriginalPhoto other = new OriginalPhoto("other-import", "9", "https://example.test/9.jpg",
					"other-source.jpg", 10L);
			write(new File(display, "other-source.jpg"), "other");
			OriginalPhoto.writeIndex(originals, Arrays.asList(other));

			String blocked = PhotoSync.imageFileName("flickr", "flickr://album/42", "1",
					"https://live.staticflickr.com/1/x.jpg");
			write(new File(display, blocked), "do-not-touch");
			write(new File(originals, blocked), "do-not-touch-original");

			MemorySource source = new MemorySource("flickr://album/42");
			source.add("1", "Say \"hi\"", "Lidia Example", "4", "https://live.staticflickr.com/1/x.jpg",
					png(10, 10));

			PhotoSync.Result result = publisher(display).sync(display, originals, source, source.getUri(), null, null,
					1700000000000L);
			assertEquals(1, result.downloaded());
			assertEquals(0, result.removed());
			assertEquals(1, source.fetches);
			assertEquals("manual", read(new File(display, "manual.jpg")));
			assertEquals("notes", read(new File(display, "notes.txt")));
			assertEquals("other", read(new File(display, "other-source.jpg")));
			assertEquals("do-not-touch", read(new File(display, blocked)));
			assertEquals("do-not-touch-original", read(new File(originals, blocked)));
			assertEquals("keep", read(new File(originals, "keep.jpg")));

			String created = "flickr-album_42-1-2.jpg";
			org.junit.Assert.assertArrayEquals(png(10, 10), Files.readAllBytes(new File(display, "published/" + blocked).toPath()));
			org.junit.Assert.assertArrayEquals(png(10, 10), Files.readAllBytes(new File(originals, created).toPath()));
			OriginalPhoto record = OriginalPhoto.readIndex(originals).get(1);
			assertEquals("1", record.photoId());
			assertEquals("https://live.staticflickr.com/1/x.jpg", record.originalUrl());
			assertEquals(1700000000000L, record.fetchTime());
			assertEquals(created, record.file());
			assertFalse(new File(display, created + ".json").exists());

			assertEquals(Arrays.asList("other-source.jpg", created), filenames(OriginalPhoto.readIndex(originals)));

			PhotoSync.Result again = publisher(display).sync(display, originals, source, source.getUri(), null, null,
					1700000000500L);
			assertEquals(0, again.downloaded());
			assertEquals(0, again.removed());
			assertEquals(1, source.fetches);
			assertEquals("do-not-touch", read(new File(display, blocked)));
			org.junit.Assert.assertArrayEquals(png(10, 10), Files.readAllBytes(new File(display, "published/" + blocked).toPath()));
			org.junit.Assert.assertArrayEquals(png(10, 10), Files.readAllBytes(new File(originals, created).toPath()));

			source.photos.clear();
			PhotoSync.Result removed = publisher(display).sync(display, originals, source, source.getUri(), null,
					null, 1700000001000L);
			assertTrue(OriginalPhoto.readIndex(originals).stream().noneMatch(photo -> "1".equals(photo.photoId())));
			assertFalse(new File(display, created).exists());
			assertFalse(new File(display, created + ".json").exists());
			assertFalse(new File(originals, created).exists());
			assertEquals("manual", read(new File(display, "manual.jpg")));
			assertEquals("notes", read(new File(display, "notes.txt")));
			assertEquals("other", read(new File(display, "other-source.jpg")));
			assertEquals("do-not-touch", read(new File(display, blocked)));
			assertEquals("do-not-touch-original", read(new File(originals, blocked)));
			assertEquals("keep", read(new File(originals, "keep.jpg")));
			assertEquals(Arrays.asList("other-source.jpg"), filenames(OriginalPhoto.readIndex(originals)));
		} finally {
			deleteTree(display);
			deleteTree(originals);
		}
	}

	@Test
	public void listingFailureLeavesExistingFiles() throws Exception {
		File display = Files.createTempDirectory("photo-sync-fail").toFile();
		File originals = Files.createTempDirectory("photo-originals-fail").toFile();
		try {
			write(new File(display, "manual.jpg"), "manual");
			MemorySource source = new MemorySource("flickr://album/42");
			source.add("7", "Kept", "Owner", "1", "https://live.staticflickr.com/7.jpg",
					png(10, 10));
			publisher(display).sync(display, originals, source, source.getUri(), null, null, 20L);
			String name = PhotoSync.imageFileName("flickr", "flickr://album/42", "7",
					"https://live.staticflickr.com/7.jpg");
			assertTrue(new File(display, "published/" + name).isFile());
			assertTrue(new File(originals, name).isFile());

			source.listFailure = new IOException("offline");
			try {
				publisher(display).sync(display, originals, source, source.getUri(), null, null, 30L);
				fail("Expected the source failure to abort the sync");
			} catch (IOException e) {
				assertEquals("offline", e.getMessage());
			}
			assertEquals("manual", read(new File(display, "manual.jpg")));
			org.junit.Assert.assertArrayEquals(png(10, 10), Files.readAllBytes(new File(display, "published/" + name).toPath()));
			org.junit.Assert.assertArrayEquals(png(10, 10), Files.readAllBytes(new File(originals, name).toPath()));
			assertEquals(1, OriginalPhoto.readIndex(originals).size());
		} finally {
			deleteTree(display);
			deleteTree(originals);
		}
	}

	@Test
	public void regeneratesDisplayCopyWhenLimitsChangeWithoutDownloading() throws Exception {
		File display = Files.createTempDirectory("photo-scale").toFile();
		File originals = Files.createTempDirectory("photo-scale-originals").toFile();
		try {
			byte[] png = png(40, 20);
			MemorySource source = new MemorySource("flickr://album/42");
			source.add("1", "Wide", "Owner", "4", "https://live.staticflickr.com/1.png", png);

			PhotoSync.Result first = publisher(display).sync(display, originals, source, source.getUri(),
					Integer.valueOf(20), Integer.valueOf(10), 50L);
			assertEquals(1, first.downloaded());
			assertEquals(1, source.fetches);
			String name = PhotoSync.imageFileName("flickr", "flickr://album/42", "1", "https://live.staticflickr.com/1.png");
			assertPng(new File(display, "published/" + name), 20, 10);
			assertTrue(java.util.Arrays.equals(png, Files.readAllBytes(new File(originals, name).toPath())));
			OriginalPhoto record = OriginalPhoto.readIndex(originals).get(0);
			assertEquals(name, record.file());

			PhotoSync.Result second = publisher(display).sync(display, originals, source, source.getUri(),
					Integer.valueOf(10), Integer.valueOf(10), 60L);
			assertEquals(0, second.downloaded());
			assertEquals(1, source.fetches);
			assertPng(new File(display, "published/" + name), 10, 5);
			assertTrue(java.util.Arrays.equals(png, Files.readAllBytes(new File(originals, name).toPath())));
			record = OriginalPhoto.readIndex(originals).get(0);
			assertEquals(50L, record.fetchTime());
		} finally {
			deleteTree(display);
			deleteTree(originals);
		}
	}

	@Test
	public void stableImportIdsOwnPhotosIndependentlyOfSourceUris() throws Exception {
		File display = Files.createTempDirectory("photo-import-ids").toFile();
		File originals = Files.createTempDirectory("photo-import-originals").toFile();
		try {
			MemorySource source = new MemorySource("flickr://album/42");
			source.add("1", "Shared", "Owner", "4", "https://example.test/1.jpg",
					png(10, 10));
			PhotoSync sync = publisher(display);
			sync.sync(display, originals, source, "first", null, null, 10L);
			sync.sync(display, originals, source, "second", null, null, 20L);
			List<OriginalPhoto> records = OriginalPhoto.readIndex(originals);
			assertEquals(2, records.size());
			String first = records.get(0).file();
			String second = records.get(1).file();
			assertFalse(first.equals(second));
			assertEquals("first", records.get(0).importId());
			assertEquals("second", records.get(1).importId());

			MemorySource retargeted = new MemorySource("flickr://album/other");
			sync.sync(display, originals, retargeted, "first", null, null, 30L);
			assertFalse(new File(originals, first).exists());
			assertTrue(new File(originals, second).isFile());
			assertEquals(1, OriginalPhoto.readIndex(originals).size());
			assertEquals("second", OriginalPhoto.readIndex(originals).get(0).importId());
			assertEquals(0, sync.sync(display, originals, source, "second", null, null, 40L).downloaded());
		} finally {
			deleteTree(display);
			deleteTree(originals);
		}
	}

	@Test
	public void aFailedDownloadKeepsCompletedAndPreviousPhotosInTheIndex() throws Exception {
		File display = Files.createTempDirectory("photo-partial").toFile();
		File originals = Files.createTempDirectory("photo-partial-originals").toFile();
		try {
			MemorySource source = new MemorySource("flickr://album/42");
			source.add("1", "First", "Owner", "4", "https://example.test/1.jpg",
					png(10, 10));
			PhotoSync sync = publisher(display);
			sync.sync(display, originals, source, "teams", null, null, 10L);
			source.photos.clear();
			source.add("1", "Updated", "Owner", "4", "https://example.test/changed.jpg", null);
			source.add("2", "Second", "Owner", "4", "https://example.test/2.jpg",
					png(20, 10));
			PhotoSync.Result result = sync.sync(display, originals, source, "teams", null, null, 20L);
			assertEquals(1, result.downloaded());
			assertEquals(0, result.removed());
			assertEquals(1, result.failed());
			List<OriginalPhoto> records = OriginalPhoto.readIndex(originals);
			assertEquals(2, records.size());
			org.junit.Assert.assertArrayEquals(png(10, 10), Files.readAllBytes(new File(originals, records.get(0).file()).toPath()));
			org.junit.Assert.assertArrayEquals(png(20, 10), Files.readAllBytes(new File(originals, records.get(1).file()).toPath()));
			assertEquals("teams", records.get(0).importId());
			assertEquals("teams", records.get(1).importId());
		} finally {
			deleteTree(display);
			deleteTree(originals);
		}
	}

	@Test
	public void publishesEachPhotoBeforeFetchingTheNextAndDoesNotPruneOnCancellation() throws Exception {
		File display = Files.createTempDirectory("photo-direct-publish").toFile();
		File originals = Files.createTempDirectory("photo-direct-originals").toFile();
		try {
			MemorySource source = new MemorySource("flickr://album/42");
			source.add("1", "First", null, null, "https://example/1.png", png(10, 10));
			source.add("2", "Second", null, null, "https://example/2.png", png(20, 10));
			List<String> published = new ArrayList<>();
			boolean[] pruned = { false };
			PhotoSync.Publisher publisher = new PhotoSync.Publisher() {
				public void publish(ImportedPhoto photo, File image) throws IOException {
					assertPng(image, 10, 10);
					published.add(photo.photoId());
				}
				public int prune(java.util.Set<String> present) {
					pruned[0] = true;
					return 0;
				}
			};
			source.beforeFetch = () -> {
				if (source.fetches == 2) {
					assertEquals(List.of("1"), published);
					Thread.currentThread().interrupt();
				}
			};
			try {
				new PhotoSync(publisher).sync(display, originals, source, "test", null, null, 10L);
				fail("Expected cancellation");
			} catch (java.io.InterruptedIOException expected) {
				assertTrue(Thread.currentThread().isInterrupted());
			} finally {
				Thread.interrupted();
			}
			assertFalse(pruned[0]);
			assertEquals(1, OriginalPhoto.readIndex(originals).size());
			assertEquals(0, display.listFiles((folder, name) -> name.startsWith("photo-")).length);
			assertEquals(0, originals.listFiles((folder, name) -> name.endsWith(".tmp")).length);
		} finally {
			deleteTree(display);
			deleteTree(originals);
		}
	}

	@Test
	public void failedUploadKeepsOriginalForRetryAndDoesNotPrune() throws Exception {
		File display = Files.createTempDirectory("photo-upload-retry").toFile();
		File originals = Files.createTempDirectory("photo-upload-originals").toFile();
		try {
			MemorySource source = new MemorySource("flickr://album/42");
			source.add("1", "First", null, null, "https://example/1.png", png(40, 20));
			publisher(display).sync(display, originals, source, "test", 20, null, 5L);
			source.photos.clear();
			source.add("1", "Replacement", null, null, "https://example/1-new.png", png(60, 30));
			PhotoSync.Publisher failing = new PhotoSync.Publisher() {
				public void publish(ImportedPhoto photo, File image) throws IOException {
					throw new IOException("Upload failed");
				}
				public int prune(java.util.Set<String> present) {
					fail("A failed pass must not prune");
					return 0;
				}
			};
			assertEquals(1, new PhotoSync(failing).sync(display, originals, source, "test", 20, null, 10L).failed());
			assertEquals(0, display.listFiles((folder, name) -> name.startsWith("photo-")).length);
			assertEquals("https://example/1-new.png", OriginalPhoto.readIndex(originals).get(0).originalUrl());
			assertEquals(10L, OriginalPhoto.readIndex(originals).get(0).fetchTime());
			PhotoSync retry = new PhotoSync((photo, image) -> assertPng(image, 20, 10));
			assertEquals(0, retry.sync(display, originals, source, "test", 20, null, 20L).failed());
			assertEquals(2, source.fetches);
		} finally {
			deleteTree(display);
			deleteTree(originals);
		}
	}

	private static PhotoSync publisher(File display) {
		return new PhotoSync((photo, image) -> {
			File published = new File(display, "published");
			Files.createDirectories(published.toPath());
			Files.copy(image.toPath(), new File(published, photo.file()).toPath(),
					java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		});
	}

	private static List<String> filenames(List<OriginalPhoto> metas) {
		List<String> names = new ArrayList<>();
		for (OriginalPhoto meta : metas) {
			names.add(meta.file());
		}
		return names;
	}

	private static byte[] png(int width, int height) throws IOException {
		BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = image.createGraphics();
		try {
			g.setColor(Color.RED);
			g.fillRect(0, 0, width, height);
		} finally {
			g.dispose();
		}
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		assertTrue(ImageIO.write(image, "png", out));
		return out.toByteArray();
	}

	private static void assertPng(File file, int width, int height) throws IOException {
		byte[] bytes = Files.readAllBytes(file.toPath());
		assertTrue(bytes.length > 8);
		assertEquals((byte) 0x89, bytes[0]);
		assertEquals((byte) 0x50, bytes[1]);
		assertEquals((byte) 0x4e, bytes[2]);
		assertEquals((byte) 0x47, bytes[3]);
		BufferedImage image = ImageIO.read(file);
		assertEquals(width, image.getWidth());
		assertEquals(height, image.getHeight());
	}

	private static void write(File file, String text) throws IOException {
		FileOutputStream out = new FileOutputStream(file);
		try {
			out.write(text.getBytes(StandardCharsets.UTF_8));
		} finally {
			out.close();
		}
	}

	private static String read(File file) throws IOException {
		return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
	}

	private static void deleteTree(File file) {
		File[] children = file.listFiles();
		if (children != null) {
			for (File child : children) {
				deleteTree(child);
			}
		}
		file.delete();
	}

	private static final class MemorySource extends DownloadedPhotoSource {
		private final String uri;
		private final List<Photo> photos = new ArrayList<>();
		private final Map<String, byte[]> bytes = new LinkedHashMap<>();
		private IOException listFailure;
		private int fetches;
		private Runnable beforeFetch;

		private MemorySource(String uri) {
			this.uri = uri;
		}

		private void add(String id, String title, String owner, String license, String url, byte[] body) {
			photos.add(new Photo(id, title, owner, license, url));
			bytes.put(id, body);
		}

		@Override
		public String getType() {
			return "flickr";
		}

		@Override
		public String getUri() {
			return uri;
		}

		@Override
		protected List<Photo> fetchPhotos() throws IOException {
			if (listFailure != null) {
				throw listFailure;
			}
			return new ArrayList<>(photos);
		}

		@Override
		public void fetchOriginal(Photo photo, File destination) throws IOException {
			fetches++;
			if (beforeFetch != null) {
				beforeFetch.run();
			}
			byte[] body = bytes.get(photo.id());
			if (body == null) {
				throw new IOException("missing " + photo.id());
			}
			FileOutputStream out = new FileOutputStream(destination);
			try {
				out.write(body);
			} finally {
				out.close();
			}
		}
	}
}
