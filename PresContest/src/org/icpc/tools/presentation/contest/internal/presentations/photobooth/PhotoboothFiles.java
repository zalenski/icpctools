package org.icpc.tools.presentation.contest.internal.presentations.photobooth;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import javax.imageio.ImageIO;

/**
 * Local capture files. The name is the only metadata:
 * {@code 20261202T215245.370Z_225245.370_007_client12.jpg}. UTC (basic ISO, with milliseconds)
 * comes first so a directory listing sorts by time, then local time without a date, the sequence
 * number, and the client id. {@link #FRACTION} is the only fractional-second pattern; UTC and
 * local time both use it.
 */
public final class PhotoboothFiles {
	/** Fractional seconds in a capture filename. UTC and local time both use this. */
	static final String FRACTION = "SSS";

	private PhotoboothFiles() {
	}

	public static Path defaultDirectory() {
		return Path.of(System.getProperty("user.home"), "icpc-photobooth");
	}

	public static String captureName(long epochMs, int sequence, String clientId, String extension) {
		return captureName(epochMs, sequence, clientId, extension, ZoneId.systemDefault());
	}

	public static String captureName(long epochMs, int sequence, String clientId, String extension, ZoneId zone) {
		Instant instant = Instant.ofEpochMilli(epochMs);
		String utc = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss." + FRACTION + "'Z'").withZone(ZoneOffset.UTC)
				.format(instant);
		String local = DateTimeFormatter.ofPattern("HHmmss." + FRACTION).withZone(zone).format(instant);
		String seq = String.format(Locale.ROOT, "%03d", sequence);
		String ext = extension.startsWith(".") ? extension.substring(1) : extension;
		return utc + "_" + local + "_" + seq + "_" + sanitizeClientId(clientId) + "." + ext;
	}

	/**
	 * A client id safe to put in a filename. The CDS knows the client by this name; characters
	 * outside the filename alphabet are replaced.
	 */
	public static String sanitizeClientId(String raw) {
		if (raw == null) {
			return "client";
		}
		String trimmed = raw.trim();
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < trimmed.length() && sb.length() < 64; i++) {
			char ch = trimmed.charAt(i);
			if (isSafe(ch)) {
				sb.append(ch);
			} else {
				sb.append('_');
			}
		}
		String name = sb.toString();
		while (name.contains("..")) {
			name = name.replace("..", "_");
		}
		int start = 0;
		int end = name.length();
		while (start < end && (name.charAt(start) == '.' || name.charAt(start) == '_')) {
			start++;
		}
		while (end > start && (name.charAt(end - 1) == '.' || name.charAt(end - 1) == '_')) {
			end--;
		}
		if (start >= end) {
			return "client";
		}
		return name.substring(start, end);
	}

	private static boolean isSafe(char ch) {
		if (ch >= 'a' && ch <= 'z') {
			return true;
		}
		if (ch >= 'A' && ch <= 'Z') {
			return true;
		}
		if (ch >= '0' && ch <= '9') {
			return true;
		}
		return ch == '.' || ch == '_' || ch == '-';
	}

	public static Path photo(Path directory, long epochMs, int sequence, String clientId) {
		return directory.resolve(captureName(epochMs, sequence, clientId, "jpg"));
	}

	public static Path clip(Path directory, long epochMs, int sequence, String clientId) {
		return directory.resolve(captureName(epochMs, sequence, clientId, "ts"));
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

	public static Path writeJpeg(Path file, BufferedImage image) throws IOException {
		if (image == null) {
			throw new IOException("No camera frame to save");
		}
		if (file.getParent() != null) {
			Files.createDirectories(file.getParent());
		}
		Path dest = unique(file);
		if (!ImageIO.write(image, "jpg", dest.toFile())) {
			throw new IOException("JPEG writer is not available");
		}
		return dest;
	}
}
