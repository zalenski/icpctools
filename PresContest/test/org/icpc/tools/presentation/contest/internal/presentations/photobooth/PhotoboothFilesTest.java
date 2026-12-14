package org.icpc.tools.presentation.contest.internal.presentations.photobooth;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

import javax.imageio.ImageIO;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class PhotoboothFilesTest {
	@Test
	public void defaultDirectoryIsUnderTheHomeFolder() {
		assertEquals(Path.of(System.getProperty("user.home"), "icpc-photobooth"), PhotoboothFiles.defaultDirectory());
	}

	@Test
	public void namesUseUtcMillisecondsLocalTimeSequenceAndClient() {
		long millis = Instant.parse("2026-12-02T21:52:45.370Z").toEpochMilli();
		assertEquals("20261202T215245.370Z_225245.370_007_client12.jpg",
				PhotoboothFiles.captureName(millis, 7, "client12", "jpg", ZoneOffset.ofHours(1)));
		assertEquals("20261202T215245.370Z_225245.370_007_client_12.ts",
				PhotoboothFiles.captureName(millis, 7, "client 12", "ts", ZoneOffset.ofHours(1)));
		assertEquals("SSS", PhotoboothFiles.FRACTION);

		long earlier = 1_700_000_000_000L;
		long later = earlier + 60_000L;
		String a = PhotoboothFiles.captureName(earlier, 1, "a/b", "jpg");
		String b = PhotoboothFiles.captureName(later, 1, "..", "jpg");
		assertTrue(a.startsWith("20231114T221320.000Z_"));
		assertTrue(a.endsWith("_001_a_b.jpg"));
		assertTrue(a.compareTo(b) < 0);
		assertTrue(b.endsWith("_001_client.jpg"));
		String local = DateTimeFormatter.ofPattern("HHmmss." + PhotoboothFiles.FRACTION).withZone(ZoneId.systemDefault())
				.format(Instant.ofEpochMilli(earlier));
		assertTrue(a.contains("Z_" + local + "_"));
	}

	@Test
	public void namesDoNotCollide() throws Exception {
		Path dir = Files.createTempDirectory("photobooth-files");
		long epoch = 1_700_000_000_000L;
		assertTrue(PhotoboothFiles.clip(dir, epoch, 7, "client12").toString().endsWith(".ts"));

		BufferedImage image = new BufferedImage(4, 3, BufferedImage.TYPE_INT_RGB);
		image.setRGB(0, 0, Color.WHITE.getRGB());
		Path target = PhotoboothFiles.photo(dir, epoch, 7, "client12");
		Path first = PhotoboothFiles.writeJpeg(target, image);
		Path second = PhotoboothFiles.writeJpeg(target, image);
		assertEquals(target.getFileName().toString(), first.getFileName().toString());
		assertTrue(Files.size(first) > 0L);
		assertTrue(second.getFileName().toString().endsWith("-2.jpg"));
		BufferedImage read = ImageIO.read(first.toFile());
		assertEquals(4, read.getWidth());
		assertEquals(3, read.getHeight());
	}

	@Test
	public void missingAndEmptyClipsAreDropped() throws Exception {
		Path dir = Files.createTempDirectory("photobooth-empty");
		Path missing = dir.resolve("missing.ts");
		assertNull(PhotoboothFiles.finishedClip(missing));
		assertTrue(!Files.exists(missing));

		Path empty = dir.resolve("empty.ts");
		Files.write(empty, new byte[0]);
		assertNull(PhotoboothFiles.finishedClip(empty));
		assertTrue(!Files.exists(empty));

		Path clip = dir.resolve("clip.ts");
		Files.write(clip, new byte[] { 1, 2, 3 });
		assertEquals(clip, PhotoboothFiles.finishedClip(clip));
		assertEquals(3L, Files.size(clip));
		assertNull(PhotoboothFiles.finishedClip(null));
	}

	@Test
	public void clockFollowsTheClientDelta() {
		long base = System.currentTimeMillis() * 1_000_000L - System.nanoTime();
		try {
			PhotoboothClock.noteDelta(base + 5_000_000_000L);
			long shifted = PhotoboothClock.nowMs() - System.currentTimeMillis();
			assertTrue(shifted > 3_000L);
			assertTrue(shifted < 7_000L);
		} finally {
			PhotoboothClock.noteDelta(base);
		}
	}
}
