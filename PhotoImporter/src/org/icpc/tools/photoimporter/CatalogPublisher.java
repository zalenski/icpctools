package org.icpc.tools.photoimporter;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

import org.icpc.tools.contest.model.photos.PhotoMetadata;

/** Publishes completed local photos; only a completed listing may remove this import's old photos. */
final class CatalogPublisher implements PhotoSync.Publisher {
	private final CDSPhotoClient cds;
	private final String catalog;
	private final String importId;
	record Progress(int uploaded, int removed, int available) { }

	private final Consumer<Progress> progress;
	private int uploaded;
	private int removed;
	private final Map<String, PhotoMetadata> remote = new HashMap<>();

	CatalogPublisher(CDSPhotoClient cds, String catalog, String importId) throws IOException {
		this(cds, catalog, importId, progress -> { });
	}

	CatalogPublisher(CDSPhotoClient cds, String catalog, String importId,
			Consumer<Progress> progress) throws IOException {
		this.progress = progress;
		this.cds = cds;
		this.catalog = catalog;
		this.importId = importId;
		for (PhotoMetadata metadata : cds.index(catalog)) {
			if (importId.equals(metadata.importId())) {
				remote.put(metadata.photoId(), metadata);
			}
		}
	}

	@Override
	public boolean reuse(PhotoSource source, Photo photo, Integer maxWidth, Integer maxHeight) throws IOException {
		PhotoMetadata previous = remote.get(photo.id());
		if (previous == null || previous.metadata() == null) {
			return false;
		}
		Map<String, String> metadata = new LinkedHashMap<>(previous.metadata());
		if (!Objects.equals(source.getType(), metadata.get("sourceType"))
				|| !Objects.equals(source.getUri(), metadata.get("sourceUri"))
				|| !Objects.equals(photo.originalUrl(), metadata.get("originalUrl"))
				|| !Objects.equals(ImportedPhoto.sizeLimits(maxWidth, maxHeight), metadata.get("maxSize"))) {
			return false;
		}
		metadata.put("title", photo.title());
		metadata.put("owner", photo.owner());
		metadata.put("license", photo.license());
		metadata.values().removeIf(Objects::isNull);
		if (!metadata.equals(previous.metadata())) {
			PhotoMetadata stored = cds.updateMetadata(catalog, importId, previous.withMetadata(metadata));
			if (stored == null) {
				return false;
			}
			remote.put(photo.id(), stored);
		}
		return true;
	}

	@Override
	public void publish(ImportedPhoto photo, File image) throws IOException {
		PhotoSync.checkCancelled();
		PhotoMetadata previous = remote.get(photo.photoId());
		PhotoMetadata expected = photo.published();
		if (photo.samePublishedMetadata(previous)) {
			return;
		}
		// Metadata-only changes preserve the CDS filename, including collision suffixes.
		if (previous != null && photo.sameImage(ImportedPhoto.published(previous))) {
			PhotoMetadata stored = cds.updateMetadata(catalog, importId, expected);
			if (stored != null) {
				remote.put(photo.photoId(), stored);
				return;
			}
		}
		remote.put(photo.photoId(), cds.upload(catalog, importId, expected, image));
		progress.accept(new Progress(++uploaded, removed, remote.size()));
	}

	@Override
	public int prune(Set<String> present) throws IOException {
		int before = removed;
		for (String id : new HashSet<>(remote.keySet())) {
			PhotoSync.checkCancelled();
			if (!present.contains(id)) {
				cds.delete(catalog, importId, id);
				remote.remove(id);
				progress.accept(new Progress(uploaded, ++removed, remote.size()));
			}
		}
		return removed - before;
	}

	@Override
	public boolean hasPhoto(String photoId) {
		return remote.containsKey(photoId);
	}
}
