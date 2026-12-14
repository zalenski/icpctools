package org.icpc.tools.presentation.contest.internal.presentations.photobooth;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

import javax.imageio.ImageIO;

/** Local capture files. Upload to the CDS is left for a later iteration. */
public final class PhotoboothFiles {
	private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS")
			.withZone(ZoneOffset.UTC);

	private PhotoboothFiles() {
	}

	public static Path defaultDirectory() {
		return Path.of(System.getProperty("user.home"), "icpc-photobooth");
	}

	public static String stamp(long epochMs) {
		return STAMP.format(Instant.ofEpochMilli(epochMs));
	}

	public static Path photo(Path directory, long epochMs) {
		return directory.resolve(stamp(epochMs) + ".jpg");
	}

	public static Path clip(Path directory, long epochMs) {
		return directory.resolve(stamp(epochMs) + ".ts");
	}

	public static Path unique(Path file) throws IOException {
		if (!Files.exists(file)) {
			return file;
		}
		String name = file.getFileName().toString();
		int dot = name.lastIndexOf('.');
		String stem = dot < 0 ? name : name.substring(0, dot);
		String ext = dot < 0 ? "" : name.substring(dot);
		for (int i = 2; i < 1000; i++) {
			Path next = file.resolveSibling(stem + "-" + i + ext);
			if (!Files.exists(next)) {
				return next;
			}
		}
		throw new IOException("Too many captures named " + file.getFileName());
	}

	/**
	 * The clip to keep. A missing or empty file is removed and not returned, so it is not reported
	 * as saved.
	 */
	public static Path finishedClip(Path file) throws IOException {
		if (file != null && Files.isRegularFile(file) && Files.size(file) > 0L) {
			return file;
		}
		if (file != null) {
			Files.deleteIfExists(file);
		}
		return null;
	}

	public static Path writeJpeg(Path directory, BufferedImage image, long epochMs) throws IOException {
		if (image == null) {
			throw new IOException("No camera frame to save");
		}
		Files.createDirectories(directory);
		Path file = unique(photo(directory, epochMs));
		if (!ImageIO.write(image, "jpg", file.toFile())) {
			throw new IOException("JPEG writer is not available");
		}
		return file;
	}
}
