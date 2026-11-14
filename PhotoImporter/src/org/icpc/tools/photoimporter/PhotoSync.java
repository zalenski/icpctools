package org.icpc.tools.photoimporter;

import java.io.File;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import org.icpc.tools.contest.Trace;

/** Imports each changed photo directly; only a completed pass may prune missing photos. */
public final class PhotoSync {
	@FunctionalInterface
	interface Publisher {
		void publish(ImportedPhoto photo, File image) throws IOException;

		default boolean reuse(PhotoSource source, Photo photo, Integer maxWidth, Integer maxHeight) throws IOException {
			return false;
		}

		default int prune(Set<String> present) throws IOException {
			return 0;
		}

		default boolean hasPhoto(String photoId) {
			return false;
		}
	}

	private final Publisher publisher;
	private final Consumer<Progress> progress;
	private final BooleanSupplier cancelled;

	/** Immutable progress snapshot, independent of logs and suitable for a UI. */
	public record Progress(String phase, int processed, int total, int downloaded, int failed,
			String photoId, String error) {
		public Progress(String phase, int processed, int total, int downloaded, int failed) {
			this(phase, processed, total, downloaded, failed, null, null);
		}
	}

	static void checkCancelled() throws InterruptedIOException {
		if (Thread.currentThread().isInterrupted()) {
			throw new InterruptedIOException("Photo import stopped");
		}
	}

	private void checkStopped() throws InterruptedIOException {
		if (cancelled.getAsBoolean()) {
			Thread.currentThread().interrupt();
		}
		checkCancelled();
	}

	public PhotoSync() {
		this((photo, image) -> { });
	}

	PhotoSync(Publisher publisher) {
		this(publisher, update -> { }, () -> false);
	}

	PhotoSync(Publisher publisher, Consumer<Progress> progress, BooleanSupplier cancelled) {
		this.publisher = publisher;
		this.progress = progress;
		this.cancelled = cancelled;
	}

	public record Result(int remote, int downloaded, int removed, int failed) { }

	public Result sync(File workFolder, File originalsFolder, PhotoSource source, String importId,
			Integer maxWidth, Integer maxHeight, long now) throws IOException {
		if (workFolder == null || originalsFolder == null || source == null || importId == null || importId.isEmpty()) {
			throw new IOException("Missing photo folder or source");
		}

		checkStopped();
		progress.accept(new Progress("listing", 0, 0, 0, 0));
		String label = workFolder.getName() + "/" + importId;
		Trace.trace(Trace.INFO, "Photo sync " + label + " starting");
		// Fail before touching disk so an API or network error leaves the folders as they are.
		List<Photo> remote = source.listPhotos();
		if (remote == null) {
			throw new IOException("Photo source returned no list");
		}

		checkStopped();
		Trace.trace(Trace.INFO, "Photo sync " + label + " listed " + remote.size() + " photos");

		if (!workFolder.exists() && !workFolder.mkdirs()) {
			throw new IOException("Could not create photo folder");
		}
		Set<String> present = new HashSet<>();
		int downloaded = 0;
		int remoteCount = 0;
		int failed = 0;
		for (Photo photo : remote) {
			checkStopped();
			if (photo == null || photo.id() == null || photo.id().isEmpty()) {
				continue;
			}
			present.add(photo.id());
			remoteCount++;
			progress.accept(new Progress("preparing", remoteCount - 1, remote.size(), downloaded, failed, photo.id(), null));
			File image = null;
			try {
				if (photo.originalUrl() == null || photo.originalUrl().isEmpty()) {
					throw new IOException("Missing original URL");
				}
				if (!publisher.reuse(source, photo, maxWidth, maxHeight)) {
					image = File.createTempFile("photo-", "." + extension(photo.originalUrl()), workFolder);
					PhotoSource.Prepared prepared = source.prepare(photo, image, originalsFolder,
							importId, maxWidth, maxHeight, now);
					if (prepared.downloaded()) {
						downloaded++;
					}
					if (prepared.photo() == null) {
						if (publisher.hasPhoto(photo.id())) {
							throw new IOException("Could not decode replacement image");
						}
					} else {
						progress.accept(new Progress("uploading", remoteCount, remote.size(), downloaded, failed));
						checkStopped();
						publisher.publish(prepared.photo(), image);
					}
				}
			} catch (IOException e) {
				checkStopped();
				failed++;
				progress.accept(new Progress("preparing", remoteCount, remote.size(), downloaded, failed,
						photo.id(), PhotoHttp.redact(e.getMessage())));
				Trace.trace(Trace.WARNING, "Photo sync " + label + " failed for photo " + photo.id() + ": "
						+ PhotoHttp.redact(e.getMessage()));
			} finally {
				if (image != null) {
					Files.deleteIfExists(image.toPath());
				}
			}
			progress.accept(new Progress("preparing", remoteCount, remote.size(), downloaded, failed));
		}

		checkStopped();
		int removed = 0;
		if (failed == 0) {
			removed = publisher.prune(present);
			source.pruneOriginals(originalsFolder, importId, present);
		}
		Trace.trace(Trace.INFO, "Photo sync " + label + " finished: processed " + remoteCount + "/" + remote.size()
				+ ", downloaded " + downloaded + ", removed " + removed + ", failed " + failed);
		return new Result(remoteCount, downloaded, removed, failed);
	}

	/**
	 * File name the sync would use for a new photo. A file that already has this name and is not
	 * tracked is left in place; the download uses another name.
	 */
	public static String imageFileName(String sourceType, String sourceUri, String photoId, String originalUrl) {
		return sanitize(sourceType) + "-" + cacheKey(sourceUri) + "-" + sanitize(photoId) + "."
				+ extension(originalUrl);
	}

	static String cacheKey(String sourceUri) {
		String rest = sourceUri == null ? "" : sourceUri;
		int scheme = rest.indexOf("://");
		if (scheme >= 0) {
			rest = rest.substring(scheme + 3);
		}
		return sanitize(rest);
	}

	private static String extension(String url) {
		if (url == null) {
			return "jpg";
		}
		String path = url;
		int query = path.indexOf('?');
		if (query >= 0) {
			path = path.substring(0, query);
		}
		int slash = path.lastIndexOf('/');
		int dot = path.lastIndexOf('.');
		if (dot <= slash) {
			return "jpg";
		}
		String ext = path.substring(dot + 1).toLowerCase(Locale.ROOT);
		if ("jpeg".equals(ext)) {
			return "jpg";
		}
		if ("jpg".equals(ext) || "png".equals(ext) || "gif".equals(ext) || "webp".equals(ext)) {
			return ext;
		}
		return "jpg";
	}

	private static String sanitize(String value) {
		if (value == null || value.isEmpty()) {
			return "_";
		}
		StringBuilder sb = new StringBuilder(value.length());
		for (int i = 0; i < value.length(); i++) {
			char c = value.charAt(i);
			if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '.' || c == '_'
					|| c == '-') {
				sb.append(c);
			} else {
				sb.append('_');
			}
		}
		if (sb.length() == 0) {
			return "_";
		}
		return sb.toString();
	}
}
