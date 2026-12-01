package org.icpc.tools.cds.photos;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

import org.icpc.tools.contest.model.feed.JSONParser.JsonObject;

/** Stores photo files in CDS presentation catalogs. */
public final class PhotoCatalogStore {
	private static final int MAX_UPLOAD_MIB = 100;

	private final File catalogTopDir;

	public record PhotoFile(String name, long size, long modified, String href) {
		public JsonObject toJson() {
			JsonObject obj = new JsonObject();
			obj.put("name", name);
			obj.put("size", size);
			obj.put("modified", modified);
			obj.put("href", href);
			return obj;
		}
	}

	public PhotoCatalogStore(File catalogTopDir) {
		this.catalogTopDir = catalogTopDir;
	}

	public List<String> catalogs() {
		List<String> names = new ArrayList<>();
		File[] folders = catalogTopDir.listFiles();
		if (folders != null) {
			for (File folder : folders) {
				if (validCatalog(folder.getName()) && folder.isDirectory() && !Files.isSymbolicLink(folder.toPath())) {
					names.add(folder.getName());
				}
			}
		}
		names.sort(String::compareTo);
		return names;
	}

	public List<PhotoFile> files(String catalog) throws IOException {
		List<PhotoFile> result = new ArrayList<>();
		File[] files = folder(catalog).listFiles();
		if (files != null) {
			for (File file : files) {
				if (file.isFile() && !Files.isSymbolicLink(file.toPath())) {
					result.add(new PhotoFile(file.getName(), file.length(), file.lastModified(),
							"/api/photos/catalogs/" + encode(catalog) + "/files/" + encode(file.getName())));
				}
			}
		}
		result.sort(java.util.Comparator.comparing(PhotoFile::name));
		return result;
	}

	/** Uploads a file and returns created, replaced, unchanged, or exists. */
	public String upload(String catalog, String name, InputStream input, boolean overwrite) throws IOException {
		File destination = file(catalog, name);
		Path uploadDir = catalogTopDir.toPath().getParent();
		Files.createDirectories(uploadDir);
		Path temporary = Files.createTempFile(uploadDir, "photo-upload-", ".tmp");
		try {
			try (var output = Files.newOutputStream(temporary)) {
				byte[] buffer = new byte[8192];
				long size = 0;
				for (int count; (count = input.read(buffer)) != -1;) {
					size += count;
					if (size > MAX_UPLOAD_MIB * 1024L * 1024) {
						throw new IllegalArgumentException("Photo exceeds " + MAX_UPLOAD_MIB + " MiB");
					}
					output.write(buffer, 0, count);
				}
				if (size == 0) {
					throw new IllegalArgumentException("Empty photo upload");
				}
			}
			synchronized (this) {
				boolean exists = destination.exists();
				if (exists && Files.mismatch(destination.toPath(), temporary) == -1) {
					return "unchanged";
				}
				if (exists && !overwrite) {
					return "exists";
				}
				Files.createDirectories(destination.getParentFile().toPath());
				Files.move(temporary, destination.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
				return exists ? "replaced" : "created";
			}
		} finally {
			Files.deleteIfExists(temporary);
		}
	}

	public synchronized void delete(String catalog, String name) throws IOException {
		Files.deleteIfExists(file(catalog, name).toPath());
	}

	public File file(String catalog, String name) throws IOException {
		if (name == null || name.isEmpty() || name.equals(".") || name.equals("..")
				|| name.indexOf('/') >= 0 || name.indexOf('\\') >= 0 || name.chars().anyMatch(Character::isISOControl)) {
			throw new IllegalArgumentException("Invalid photo filename");
		}
		File file = inside(folder(catalog), name);
		if (Files.isSymbolicLink(file.toPath()) || file.isDirectory()) {
			throw new IllegalArgumentException("Expected a regular photo file");
		}
		return file;
	}

	private File folder(String catalog) throws IOException {
		if (!validCatalog(catalog)) {
			throw new IllegalArgumentException("Invalid photo catalog");
		}
		return inside(catalogTopDir, catalog);
	}

	private static boolean validCatalog(String name) {
		return name.equals("photos") || name.matches("photos-[A-Za-z0-9_-]+");
	}

	private static File inside(File parent, String name) throws IOException {
		File file = new File(parent, name);
		if (!file.getCanonicalFile().getParentFile().equals(parent.getCanonicalFile()) || Files.isSymbolicLink(file.toPath())) {
			throw new IllegalArgumentException("Photo path leaves its folder");
		}
		return file;
	}

	private static String encode(String value) {
		return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
	}
}
