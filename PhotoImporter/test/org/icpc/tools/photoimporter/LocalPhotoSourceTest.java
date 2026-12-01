package org.icpc.tools.photoimporter;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import javax.imageio.IIOException;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.spi.IIORegistry;
import javax.imageio.spi.ImageReaderSpi;
import javax.imageio.stream.ImageInputStream;

import org.junit.Test;

public class LocalPhotoSourceTest {
	@Test
	public void readsOriginalsDirectlyAndDoesNotPersistAnyIndexOrDisplayFiles() throws Exception {
		Path work = Files.createTempDirectory("local-photo-no-index");
		try {
			Path input = Files.createDirectory(work.resolve("input"));
			png(input.resolve("photo.png"), 40, 20);
			MemoryPublisher publisher = new MemoryPublisher();
			assertEquals(0, sync(work, input, publisher, 20).failed());
			assertEquals(20, publisher.photos.get("photo.png").width());
			assertEquals(40, ImageIO.read(input.resolve("photo.png").toFile()).getWidth());
			assertFalse(Files.exists(work.resolve("originals")));
			assertEquals(0, work.resolve("cache").toFile().list().length);
			assertEquals(0, sync(work, input, publisher, 10).failed());
			assertEquals(10, publisher.photos.get("photo.png").width());
		} finally {
			delete(work);
		}
	}

	@Test
	public void invalidFilesAreRetriedEveryPassAndSupportFilesAreSkipped() throws Exception {
		Path work = Files.createTempDirectory("local-photo-invalid");
		ProbeSpi probe = new ProbeSpi();
		IIORegistry.getDefaultInstance().registerServiceProvider(probe);
		try {
			Path input = Files.createDirectory(work.resolve("input"));
			Files.writeString(input.resolve("bad.png"), "ICPCtest!");
			Files.writeString(input.resolve("metadata.json"), "ignored");
			Files.writeString(input.resolve("upload.tmp"), "ignored");
			MemoryPublisher publisher = new MemoryPublisher();
			assertEquals(0, sync(work, input, publisher, 20).failed());
			assertEquals(0, sync(work, input, publisher, 20).failed());
			assertEquals(2, probe.reads.get());
			assertTrue(publisher.photos.isEmpty());
			Files.writeString(input.resolve("bad.png"), "ICPCtest+repaired");
			sync(work, input, publisher, 20);
			assertEquals(1, publisher.photos.size());
		} finally {
			IIORegistry.getDefaultInstance().deregisterServiceProvider(probe);
			delete(work);
		}
	}

	@Test
	public void fileChangingDuringSuccessfulReadIsPickedUpByTheNextScan() throws Exception {
		Path work = Files.createTempDirectory("local-photo-changing");
		ProbeSpi probe = new ProbeSpi();
		IIORegistry.getDefaultInstance().registerServiceProvider(probe);
		try {
			Path input = work.resolve("photo.png");
			Files.writeString(input, "ICPCtest+");
			MemoryPublisher publisher = new MemoryPublisher();
			sync(work, input, publisher, 20);
			Files.writeString(input, "ICPCtest+changed");
			probe.onRead = () -> {
				try {
					Files.writeString(input, "ICPCtest+changed while reading");
				} catch (IOException e) {
					throw new UncheckedIOException(e);
				}
			};
			assertEquals(0, sync(work, input, publisher, 10).failed());
			String listedVersion = publisher.photos.get("photo.png").originalUrl();
			probe.onRead = () -> { };
			assertEquals(0, sync(work, input, publisher, 10).failed());
			assertEquals(10, publisher.photos.get("photo.png").width());
			assertFalse(listedVersion.equals(publisher.photos.get("photo.png").originalUrl()));
		} finally {
			IIORegistry.getDefaultInstance().deregisterServiceProvider(probe);
			delete(work);
		}
	}

	@Test
	public void corruptReplacementAndMissingDirectoryPreservePublishedPhotos() throws Exception {
		Path work = Files.createTempDirectory("local-photo-errors");
		try {
			Path input = Files.createDirectory(work.resolve("input"));
			png(input.resolve("photo.png"), 40, 20);
			MemoryPublisher publisher = new MemoryPublisher();
			sync(work, input, publisher, 20);
			byte[] previous = publisher.images.get("photo.png");
			Files.writeString(input.resolve("photo.png"), "not an image");
			assertEquals(1, sync(work, input, publisher, 20).failed());
			assertArrayEquals(previous, publisher.images.get("photo.png"));
			Files.move(input, work.resolve("offline"));
			try {
				sync(work, input, publisher, 20);
				fail("Unavailable source must not prune");
			} catch (IOException expected) {
				assertArrayEquals(previous, publisher.images.get("photo.png"));
			}
		} finally {
			delete(work);
		}
	}

	@Test
	public void sourceDisappearingAfterListingDoesNotPruneMissingPhotos() throws Exception {
		Path work = Files.createTempDirectory("local-photo-disappears");
		try {
			Path input = Files.createDirectory(work.resolve("input"));
			png(input.resolve("a.png"), 40, 20);
			png(input.resolve("b.png"), 40, 20);
			MemoryPublisher publisher = new MemoryPublisher();
			sync(work, input, publisher, 20);
			Files.delete(input.resolve("a.png"));
			PhotoSync.Result result = new PhotoSync(publisher, progress -> {
					if ("preparing".equals(progress.phase()) && Files.exists(input)) {
						try {
							Files.move(input, work.resolve("offline"));
						} catch (IOException e) {
							throw new UncheckedIOException(e);
						}
					}
				}, () -> false).sync(work.resolve("cache").toFile(), work.resolve("originals").toFile(),
						new LocalPhotoSource(input.toUri()), "test", 20, null, 10L);
			assertEquals(1, result.failed());
			assertEquals(2, publisher.photos.size());
		} finally {
			delete(work);
		}
	}

	private static PhotoSync.Result sync(Path work, Path input, MemoryPublisher publisher, Integer width) throws IOException {
		return new PhotoSync(publisher).sync(work.resolve("cache").toFile(), work.resolve("originals").toFile(),
				new LocalPhotoSource(input.toUri()), "test", width, null, 10L);
	}

	private static final class MemoryPublisher implements PhotoSync.Publisher {
		final Map<String, ImportedPhoto> photos = new LinkedHashMap<>();
		final Map<String, byte[]> images = new LinkedHashMap<>();

		public boolean hasPhoto(String id) { return photos.containsKey(id); }

		public void publish(ImportedPhoto photo, File image) throws IOException {
			photos.put(photo.photoId(), photo);
			images.put(photo.photoId(), Files.readAllBytes(image.toPath()));
		}

		public int prune(Set<String> present) {
			int before = photos.size();
			photos.keySet().retainAll(present);
			images.keySet().retainAll(present);
			return before - photos.size();
		}
	}

	private static void png(Path path, int width, int height) throws IOException {
		assertTrue(ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", path.toFile()));
	}

	private static void delete(Path root) throws IOException {
		try (Stream<Path> files = Files.walk(root)) {
			for (Path path : (Iterable<Path>) files.sorted(Comparator.reverseOrder())::iterator) {
				Files.deleteIfExists(path);
			}
		}
	}

	private static final class ProbeSpi extends ImageReaderSpi {
		final AtomicInteger reads = new AtomicInteger();
		Runnable onRead = () -> { };

		ProbeSpi() {
			names = new String[] { "icpc-local-test" };
			inputTypes = new Class<?>[] { ImageInputStream.class };
		}

		@Override
		public boolean canDecodeInput(Object source) throws IOException {
			ImageInputStream input = (ImageInputStream) source;
			input.mark();
			try {
				byte[] magic = new byte[8];
				return input.read(magic) == 8 && "ICPCtest".equals(new String(magic, java.nio.charset.StandardCharsets.UTF_8));
			} finally {
				input.reset();
			}
		}

		@Override
		public ImageReader createReaderInstance(Object extension) {
			return new ImageReader(this) {
				@Override
				public int getNumImages(boolean search) { return 1; }
				@Override
				public int getWidth(int index) { return 40; }
				@Override
				public int getHeight(int index) { return 20; }
				@Override
				public Iterator<ImageTypeSpecifier> getImageTypes(int index) {
					return List.of(ImageTypeSpecifier.createFromBufferedImageType(BufferedImage.TYPE_INT_RGB)).iterator();
				}
				@Override
				public IIOMetadata getStreamMetadata() { return null; }
				@Override
				public IIOMetadata getImageMetadata(int index) { return null; }
				@Override
				public BufferedImage read(int index, ImageReadParam param) throws IOException {
					reads.incrementAndGet();
					ImageInputStream input = (ImageInputStream) getInput();
					input.seek(8);
					if (input.read() == '!') {
						throw new IIOException("Invalid test image");
					}
					onRead.run();
					return new BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB);
				}
			};
		}

		@Override
		public String getDescription(Locale locale) { return "Local photo test decoder"; }
	}
}
