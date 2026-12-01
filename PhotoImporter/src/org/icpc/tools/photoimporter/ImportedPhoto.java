package org.icpc.tools.photoimporter;

import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import org.icpc.tools.contest.model.photos.PhotoMetadata;

/**
 * A prepared image and its client-owned publication metadata.
 */
public record ImportedPhoto(String sourceType, String sourceUri, String photoId, String title, String owner,
		String license, String originalUrl, long fetchTime, String file, int width, int height,
		Integer maxWidth, Integer maxHeight, String importId) {
	static ImportedPhoto prepare(PhotoSource source, Photo photo, File original, File image, String importId,
			Integer maxWidth, Integer maxHeight, long fetchTime) throws IOException {
		PhotoScale.Written size = PhotoScale.writeDisplay(original, image, maxWidth, maxHeight);
		PhotoSync.checkCancelled();
		return new ImportedPhoto(source.getType(), source.getUri(), photo.id(), photo.title(), photo.owner(),
				photo.license(), photo.originalUrl(), fetchTime,
				PhotoSync.imageFileName(source.getType(), source.getUri(), photo.id(), photo.originalUrl()),
				size.width(), size.height(), maxWidth, maxHeight, importId);
	}

	/** Whether the records describe the same prepared image, regardless of metadata and allocated filename. */
	public boolean sameImage(ImportedPhoto other) {
		return other != null && Objects.equals(importId(), other.importId())
				&& Objects.equals(sourceType, other.sourceType) && Objects.equals(sourceUri, other.sourceUri)
				&& Objects.equals(photoId, other.photoId) && Objects.equals(originalUrl, other.originalUrl)
				&& width == other.width && height == other.height;
	}

	/** Public CDS data excludes local original filenames. */
	PhotoMetadata published() {
		Map<String, String> metadata = new LinkedHashMap<>();
		metadata.put("sourceType", sourceType);
		metadata.put("sourceUri", sourceUri);
		metadata.put("originalUrl", originalUrl);
		metadata.put("title", title);
		metadata.put("owner", owner);
		metadata.put("license", license);
		metadata.put("maxSize", sizeLimits(maxWidth, maxHeight));
		metadata.values().removeIf(Objects::isNull);
		return new PhotoMetadata(importId(), photoId, file, width, height, fetchTime, metadata);
	}

	static ImportedPhoto published(PhotoMetadata photo) {
		Map<String, String> metadata = photo.metadata();
		if (metadata == null) {
			metadata = Map.of();
		}
		return new ImportedPhoto(metadata.get("sourceType"), metadata.get("sourceUri"), photo.photoId(),
				metadata.get("title"), metadata.get("owner"), metadata.get("license"), metadata.get("originalUrl"),
				photo.fetchTime(), photo.file(), photo.width(), photo.height(), null, null, photo.importId());
	}

	boolean samePublishedMetadata(PhotoMetadata photo) {
		return photo != null && sameImage(published(photo)) && published().metadata().equals(photo.metadata());
	}

	static String sizeLimits(Integer maxWidth, Integer maxHeight) {
		return (maxWidth == null || maxWidth <= 0 ? "" : maxWidth.toString()) + "x"
				+ (maxHeight == null || maxHeight <= 0 ? "" : maxHeight.toString());
	}
}
