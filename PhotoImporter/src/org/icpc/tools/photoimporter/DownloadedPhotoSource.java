package org.icpc.tools.photoimporter;

import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.icpc.tools.contest.Trace;

/** A remote source with cached originals; image preparation is shared with local sources. */
public abstract class DownloadedPhotoSource implements PhotoSource {
	private File folder;
	private String importId;
	private final List<OriginalPhoto> others = new ArrayList<>();
	private final Map<String, OriginalPhoto> originals = new LinkedHashMap<>();

	@Override
	public final List<Photo> listPhotos() throws IOException {
		folder = null;
		return fetchPhotos();
	}

	protected abstract List<Photo> fetchPhotos() throws IOException;

	protected abstract void fetchOriginal(Photo photo, File destination) throws IOException;

	private void load(File originalsFolder, String id) throws IOException {
		if (originalsFolder.equals(folder) && id.equals(importId)) {
			return;
		}
		if (!originalsFolder.exists() && !originalsFolder.mkdirs()) {
			throw new IOException("Could not create photo originals folder");
		}
		others.clear();
		originals.clear();
		for (OriginalPhoto photo : OriginalPhoto.readIndex(originalsFolder)) {
			if (id.equals(photo.importId())) {
				originals.put(photo.photoId(), photo);
			} else {
				others.add(photo);
			}
		}
		folder = originalsFolder;
		importId = id;
	}

	private void save() throws IOException {
		List<OriginalPhoto> index = new ArrayList<>(others);
		index.addAll(originals.values());
		OriginalPhoto.writeIndex(folder, index);
	}

	@Override
	public Prepared prepare(Photo photo, File image, File originalsFolder, String id,
			Integer maxWidth, Integer maxHeight, long now) throws IOException {
		load(originalsFolder, id);
		OriginalPhoto existing = originals.get(photo.id());
		File original = existing != null && photo.originalUrl().equals(existing.originalUrl())
				? ownedFile(folder, existing.file()) : null;
		if (original != null && original.isFile()) {
			return new Prepared(ImportedPhoto.prepare(this, photo, original, image,
					id, maxWidth, maxHeight, existing.fetchTime()), false);
		}

		String preferred = PhotoSync.imageFileName(getType(), getUri(), photo.id(), photo.originalUrl());
		String name = chooseName(folder, preferred, existing == null ? null : existing.file());
		if (name == null) {
			throw new IOException("No free file name for photo " + photo.id());
		}
		File temporary = File.createTempFile("photosync-", ".tmp", folder);
		try {
			fetchOriginal(photo, temporary);
			PhotoSync.checkCancelled();
			if (temporary.length() == 0) {
				throw new IOException("Empty image for photo " + photo.id());
			}
			ImportedPhoto prepared = ImportedPhoto.prepare(this, photo, temporary, image,
					id, maxWidth, maxHeight, now);
			move(temporary, new File(folder, name));
			originals.put(photo.id(), new OriginalPhoto(id, photo.id(), photo.originalUrl(), name, now));
			save();
			return new Prepared(prepared, true);
		} finally {
			Files.deleteIfExists(temporary.toPath());
		}
	}

	@Override
	public void pruneOriginals(File originalsFolder, String id, Set<String> present) throws IOException {
		load(originalsFolder, id);
		int before = originals.size();
		for (OriginalPhoto old : new ArrayList<>(originals.values())) {
			PhotoSync.checkCancelled();
			if (!present.contains(old.photoId())) {
				deleteOwned(folder, old.file());
				originals.remove(old.photoId());
			}
		}
		if (before != originals.size()) {
			save();
		}
	}

	private static String chooseName(File folder, String preferred, String existingName) {
		if (isSafeName(existingName)) {
			return existingName;
		}
		if (!new File(folder, preferred).exists()) {
			return preferred;
		}
		int dot = preferred.lastIndexOf('.');
		String stem = dot > 0 ? preferred.substring(0, dot) : preferred;
		String ext = dot > 0 ? preferred.substring(dot) : "";
		for (int n = 2; n <= 20; n++) {
			String candidate = stem + "-" + n + ext;
			if (!new File(folder, candidate).exists()) {
				return candidate;
			}
		}
		return null;
	}

	private static void deleteOwned(File folder, String name) {
		if (!isSafeName(name) || OriginalPhoto.INDEX_NAME.equals(name)) {
			return;
		}
		File image = new File(folder, name);
		try {
			if (!isInside(folder, image)) {
				return;
			}
		} catch (IOException e) {
			return;
		}
		if (image.exists() && !image.delete()) {
			Trace.trace(Trace.WARNING, "Could not delete synced photo " + image.getName());
		}
	}

	private static File ownedFile(File folder, String name) {
		if (!isSafeName(name)) {
			return null;
		}
		File file = new File(folder, name);
		try {
			if (!isInside(folder, file)) {
				return null;
			}
		} catch (IOException e) {
			return null;
		}
		return file;
	}

	private static boolean isInside(File folder, File file) throws IOException {
		String root = folder.getCanonicalPath() + File.separator;
		return file.getCanonicalPath().startsWith(root);
	}

	private static boolean isSafeName(String name) {
		if (name == null || name.isEmpty() || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0 || "..".equals(name)
				|| ".".equals(name) || name.indexOf('\0') >= 0 || OriginalPhoto.INDEX_NAME.equals(name)
				|| PhotoSources.FILE_NAME.equals(name)) {
			return false;
		}
		return true;
	}

	private static void move(File tmp, File dest) throws IOException {
		try {
			Files.move(tmp.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING,
					StandardCopyOption.ATOMIC_MOVE);
		} catch (AtomicMoveNotSupportedException e) {
			Files.move(tmp.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
		}
	}

}
