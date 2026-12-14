package org.icpc.tools.photoimporter;

import java.io.File;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/** Prepares and uploads photos and identifies destination files absent from the import. */
public final class PhotoSync {
	public record Result(int uploaded, int unchanged, int skipped, int failed, List<CDSPhotoClient.PhotoFile> otherFiles) {
		public Result {
			otherFiles = List.copyOf(otherFiles);
		}
	}

	public static Result run(CDSPhotoClient cds, String catalog, List<Photo> photos, Integer maxWidth, Integer maxHeight,
			boolean overwrite, boolean dryRun, Consumer<String> output) throws IOException {
		Set<String> names = new HashSet<>();
		for (Photo photo : photos) {
			if (!names.add(photo.name())) {
				throw new IOException("More than one source image has destination name: " + photo.name());
			}
		}
		List<CDSPhotoClient.PhotoFile> before = cds.files(catalog);
		Set<String> imported = new HashSet<>();
		int uploaded = 0;
		int unchanged = 0;
		int skipped = 0;
		int failed = 0;
		for (Photo photo : photos) {
			checkCancelled();
			File original = null;
			File display = File.createTempFile("photo-display-", suffix(photo.name()));
			boolean downloaded = !photo.source().getScheme().equals("file");
			try {
				original = downloaded ? File.createTempFile("photo-original-", ".img") : new File(photo.source());
				if (downloaded) {
					PhotoHttp.download(photo.source().toString(), original);
				}
				try {
					PhotoScale.writeDisplay(original, display, maxWidth, maxHeight);
				} catch (PhotoScale.InvalidImageException e) {
					if (downloaded || before.stream().anyMatch(file -> file.name().equals(photo.name()))) {
						throw e;
					}
					output.accept(photo.name() + ": not an image, skipped");
					skipped++;
					continue;
				}
				imported.add(photo.name());
				checkCancelled();
				String status = dryRun ? "would upload" : cds.upload(catalog, photo.name(), display, overwrite);
				output.accept(photo.name() + ": " + status);
				if (status.equals("unchanged")) {
					unchanged++;
				} else if (status.equals("exists")) {
					skipped++;
				} else {
					uploaded++;
				}
			} catch (IOException e) {
				checkCancelled();
				failed++;
				output.accept(photo.name() + ": " + PhotoHttp.redact(e.getMessage()));
			} finally {
				Files.deleteIfExists(display.toPath());
				if (downloaded && original != null) {
					Files.deleteIfExists(original.toPath());
				}
			}
		}
		checkCancelled();
		List<CDSPhotoClient.PhotoFile> other = new ArrayList<>();
		if (failed == 0) {
			for (CDSPhotoClient.PhotoFile file : before) {
				if (!imported.contains(file.name())) {
					other.add(file);
				}
			}
		}
		return new Result(uploaded, unchanged, skipped, failed, other);
	}

	public static void delete(CDSPhotoClient cds, String catalog, List<CDSPhotoClient.PhotoFile> files) throws IOException {
		for (CDSPhotoClient.PhotoFile file : files) {
			checkCancelled();
			cds.delete(catalog, file.name());
		}
	}

	static void checkCancelled() throws InterruptedIOException {
		if (Thread.currentThread().isInterrupted()) {
			throw new InterruptedIOException("Photo import stopped");
		}
	}

	private static String suffix(String name) {
		int dot = name.lastIndexOf('.');
		return dot < 0 ? ".jpg" : name.substring(dot);
	}
}
