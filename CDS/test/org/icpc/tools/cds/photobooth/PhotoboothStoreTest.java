package org.icpc.tools.cds.photobooth;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Assume;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class PhotoboothStoreTest {
	@Test
	public void rootStaysOutOfPresent() {
		Path folder = Path.of("/tmp/cds-config");
		assertEquals(folder.resolve("photobooth"), PhotoboothStore.chooseRoot(folder, null));
		assertEquals(folder.resolve("photobooth"), PhotoboothStore.chooseRoot(folder, "  "));
		assertEquals(folder.resolve("elsewhere"), PhotoboothStore.chooseRoot(folder, "elsewhere"));
		assertEquals(Path.of("/var/photobooth"), PhotoboothStore.chooseRoot(folder, "/var/photobooth"));
		assertEquals(folder.resolve("photobooth"), PhotoboothStore.chooseRoot(folder, "present/photos"));
		assertEquals(folder.resolve("photobooth"), PhotoboothStore.chooseRoot(folder, folder.resolve("present").toString()));
	}

	@Test
	public void writesLandInTheActiveSessionAndReplaceAtomically() throws Exception {
		Path root = Files.createTempDirectory("photobooth-store");
		PhotoboothStore store = new PhotoboothStore(root);
		assertEquals("default", store.session());
		assertTrue(store.write("20261202T215245.370Z_225245.370_007_client12.jpg", bytes("one")));
		assertFalse(store.write("../escape.jpg", bytes("no")));
		assertFalse(store.write("session", bytes("no")));
		assertFalse(Files.exists(root.getParent().resolve("escape.jpg")));

		Path saved = root.resolve("default/20261202T215245.370Z_225245.370_007_client12.jpg");
		assertEquals("one", Files.readString(saved));
		assertTrue(store.write("20261202T215245.370Z_225245.370_007_client12.jpg", bytes("two")));
		assertEquals("two", Files.readString(saved));
		try (var stream = Files.list(root.resolve("default"))) {
			assertEquals(0L, stream.filter(path -> path.getFileName().toString().startsWith(".")).count());
		}

		assertFalse(store.setSession("session"));
		assertFalse(store.setSession("../x"));
		assertTrue(store.setSession("ceremony"));
		assertTrue(store.write("20261202T215245.370Z_225245.370_001_client12.ts", bytes("clip")));
		assertEquals("clip", Files.readString(root.resolve("ceremony/20261202T215245.370Z_225245.370_001_client12.ts")));
		assertEquals("ceremony", new PhotoboothStore(root).session());

		List<PhotoboothStore.StoredFile> files = store.files("ceremony");
		assertEquals(1, files.size());
		assertEquals("20261202T215245.370Z_225245.370_001_client12.ts", files.get(0).name);
		assertNull(store.files("missing"));
		assertNull(store.file("ceremony", "../default/20261202T215245.370Z_225245.370_007_client12.jpg"));
	}

	@Test
	public void storedFileIsMode640OnPosix() throws Exception {
		Assume.assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"));
		Path root = Files.createTempDirectory("photobooth-mode");
		PhotoboothStore store = new PhotoboothStore(root);
		assertTrue(store.write("20261202T215245.370Z_225245.370_007_client12.jpg", bytes("mode")));
		Path saved = root.resolve("default/20261202T215245.370Z_225245.370_007_client12.jpg");
		// umask 022 would turn a 666 create into 644. 640 has no other-write or group-write bit for it to remove.
		assertEquals(PosixFilePermissions.fromString("rw-r-----"), Files.getPosixFilePermissions(saved));
	}

	@Test
	public void parallelUploadsDoNotShareALock() throws Exception {
		Path root = Files.createTempDirectory("photobooth-parallel");
		PhotoboothStore store = new PhotoboothStore(root);
		int n = 8;
		CountDownLatch ready = new CountDownLatch(n);
		CountDownLatch go = new CountDownLatch(1);
		AtomicInteger failures = new AtomicInteger();
		List<Thread> threads = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			int id = i;
			Thread thread = new Thread(() -> {
				ready.countDown();
				try {
					go.await();
					String name = "20261202T215245.370Z_225245.370_" + String.format("%03d", id) + "_client.jpg";
					if (!store.write(name, bytes("body-" + id))) {
						failures.incrementAndGet();
					}
				} catch (Exception e) {
					failures.incrementAndGet();
				}
			});
			threads.add(thread);
			thread.start();
		}
		ready.await();
		go.countDown();
		for (Thread thread : threads) {
			thread.join();
		}
		assertEquals(0, failures.get());
		assertEquals(n, store.files("default").size());
	}

	@Test
	public void sharedRateIsUnlimitedByDefaultAndPacesReaders() throws Exception {
		PhotoboothRate rate = new PhotoboothRate();
		assertEquals(0L, rate.getBytesPerSecond());
		long fast = System.nanoTime();
		rate.consume(1_000_000);
		assertTrue(System.nanoTime() - fast < 200_000_000L);

		rate.setBytesPerSecond(200_000L);
		long start = System.nanoTime();
		rate.consume(100_000);
		long elapsedMs = (System.nanoTime() - start) / 1_000_000L;
		assertTrue(elapsedMs >= 400L);
	}

	@Test
	public void rateTextAcceptsZeroAndUnlimited() {
		assertEquals(Long.valueOf(0L), PhotoboothServlet.parseRate("0"));
		assertEquals(Long.valueOf(0L), PhotoboothServlet.parseRate("unlimited"));
		assertEquals(Long.valueOf(2000000L), PhotoboothServlet.parseRate(" 2000000 "));
		assertNull(PhotoboothServlet.parseRate("-1"));
		assertNull(PhotoboothServlet.parseRate("fast"));
		assertNull(PhotoboothServlet.parseRate(""));
	}

	private static ByteArrayInputStream bytes(String text) {
		return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
	}
}
