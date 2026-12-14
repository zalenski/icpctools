package org.icpc.tools.presentation.contest.internal.presentations.photobooth;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;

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
	public void namesUseUtcAndDoNotCollide() throws Exception {
		Path dir = Files.createTempDirectory("photobooth-files");
		assertEquals("20231114-221320-000.jpg", PhotoboothFiles.photo(dir, 1_700_000_000_000L).getFileName().toString());
		assertTrue(PhotoboothFiles.clip(dir, 1_700_000_000_000L).toString().endsWith(".ts"));

		BufferedImage image = new BufferedImage(4, 3, BufferedImage.TYPE_INT_RGB);
		image.setRGB(0, 0, Color.WHITE.getRGB());
		Path first = PhotoboothFiles.writeJpeg(dir, image, 1_700_000_000_000L);
		Path second = PhotoboothFiles.writeJpeg(dir, image, 1_700_000_000_000L);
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
