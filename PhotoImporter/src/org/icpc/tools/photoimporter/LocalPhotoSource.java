package org.icpc.tools.photoimporter;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/** Reads local originals directly; scan fingerprints are kept only for the current pass. */
final class LocalPhotoSource implements PhotoSource {
	private final Path root;
	private final Map<String, Path> files = new LinkedHashMap<>();

	LocalPhotoSource(URI uri) {
		root = Path.of(uri).toAbsolutePath().normalize();
	}

	@Override
	public String getType() {
		return "local";
	}

	@Override
	public String getUri() {
		return root.toUri().toString();
	}

	@Override
	public List<Photo> listPhotos() throws IOException {
		List<Photo> photos = new ArrayList<>();
		files.clear();
		try (Stream<Path> paths = Files.isDirectory(root) ? Files.walk(root) : Stream.of(root)) {
			for (Path path : (Iterable<Path>) paths.sorted()::iterator) {
				PhotoSync.checkCancelled();
				BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class);
				if (!attributes.isRegularFile()) {
					continue;
				}
				String name = path.getFileName().toString();
				String lower = name.toLowerCase(Locale.ROOT);
				if (lower.endsWith(".json") || lower.endsWith(".tmp")) {
					continue;
				}
				String id = root.equals(path) ? name : root.relativize(path).toString().replace(File.separatorChar, '/');
				files.put(id, path);
				photos.add(new Photo(id, name, null, null,
						path.toUri() + "?modified=" + attributes.lastModifiedTime() + "&size=" + attributes.size()));
			}
		}
		return photos;
	}

	@Override
	public Prepared prepare(Photo photo, File image, File originalsFolder, String importId,
			Integer maxWidth, Integer maxHeight, long now) throws IOException {
		Path original = files.get(photo.id());
		if (original == null) {
			throw new IOException("Local photo is no longer listed");
		}
		if (!Files.isReadable(original)) {
			throw new IOException("Local file cannot be read; retry next scan");
		}
		try {
			return new Prepared(ImportedPhoto.prepare(this, photo, original.toFile(), image,
					importId, maxWidth, maxHeight, now), false);
		} catch (PhotoScale.InvalidImageException e) {
			return new Prepared(null, false);
		}
	}
}
