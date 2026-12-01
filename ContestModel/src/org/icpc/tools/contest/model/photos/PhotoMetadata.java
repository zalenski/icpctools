package org.icpc.tools.contest.model.photos;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.icpc.tools.contest.model.feed.JSONParser;
import org.icpc.tools.contest.model.feed.JSONParser.JsonObject;
import org.icpc.tools.contest.model.feed.JSONWriter;

/** CDS-owned image identity and dimensions, with optional uninterpreted client metadata. */
public record PhotoMetadata(String importId, String photoId, String file, int width, int height, long fetchTime,
		Map<String, String> metadata) {
	public static final String INDEX_NAME = "photos-index.json";

	public PhotoMetadata {
		if (width < 0 || height < 0) {
			throw new IllegalArgumentException("Image dimensions must be non-negative");
		}
		metadata = metadata == null ? null : Collections.unmodifiableMap(new LinkedHashMap<>(metadata));
	}

	public PhotoMetadata withFile(String name) {
		return new PhotoMetadata(importId, photoId, name, width, height, fetchTime, metadata);
	}

	public PhotoMetadata withMetadata(Map<String, String> value) {
		return new PhotoMetadata(importId, photoId, file, width, height, fetchTime, value);
	}

	public JsonObject toJson() {
		JsonObject result = new JsonObject();
		result.put("importId", importId);
		result.put("photoId", photoId);
		result.put("file", file);
		result.put("width", width);
		result.put("height", height);
		result.put("fetchTime", fetchTime);
		if (metadata != null) {
			JsonObject values = new JsonObject();
			metadata.forEach(values::put);
			result.put("metadata", values);
		}
		return result;
	}

	public static PhotoMetadata fromJson(JsonObject obj) {
		if (obj == null) {
			return null;
		}
		Map<String, String> metadata = null;
		JsonObject values = obj.getJsonObject("metadata");
		if (values != null) {
			metadata = new LinkedHashMap<>();
			for (String key : values.props.keySet()) {
				Object value = values.get(key);
				if (!(value instanceof String)) {
					throw new IllegalArgumentException("Photo metadata values must be strings");
				}
				metadata.put(key, (String) value);
			}
		}
		Object time = obj.get("fetchTime");
		long fetchTime = time == null ? 0 : new java.math.BigDecimal(time.toString()).longValueExact();
		return new PhotoMetadata(obj.getString("importId"), obj.getString("photoId"), obj.getString("file"),
				dimension(obj, "width"), dimension(obj, "height"), fetchTime, metadata);
	}

	private static int dimension(JsonObject obj, String name) {
		Object value = obj.get(name);
		return value == null ? 0 : new java.math.BigDecimal(value.toString()).intValueExact();
	}

	public static void writeIndex(File folder, List<PhotoMetadata> photos) throws IOException {
		JsonObject root = new JsonObject();
		Object[] arr = new Object[photos.size()];
		for (int i = 0; i < photos.size(); i++) {
			arr[i] = photos.get(i).toJson();
		}
		root.put("photos", arr);
		writeObject(new File(folder, INDEX_NAME), root);
	}

	public static List<PhotoMetadata> readIndex(File folder) throws IOException {
		File index = new File(folder, INDEX_NAME);
		if (!index.isFile()) {
			return new ArrayList<>();
		}

		JsonObject root = readObject(index);
		List<PhotoMetadata> list = new ArrayList<>();
		Object[] arr = root.getArray("photos");
		if (arr == null) {
			throw new IOException("Missing photos array in " + INDEX_NAME);
		}
		for (Object item : arr) {
			if (!(item instanceof JsonObject)) {
				throw new IOException("Invalid photo record in " + INDEX_NAME);
			}
			PhotoMetadata meta = fromJson((JsonObject) item);
			if (meta.photoId() == null || meta.importId() == null || meta.file() == null) {
				throw new IOException("Incomplete photo record in " + INDEX_NAME);
			}
			list.add(meta);
		}
		return list;
	}

	public static JsonObject readObject(File file) throws IOException {
		try (InputStream in = new FileInputStream(file)) {
			return new JSONParser(in).readObject();
		} catch (RuntimeException e) {
			throw new IOException("Could not parse " + file.getName());
		}
	}

	public static void writeObject(File dest, JsonObject obj) throws IOException {
		File folder = dest.getParentFile();
		if (folder != null && !folder.exists() && !folder.mkdirs()) {
			throw new IOException("Could not create " + folder);
		}

		File tmp = File.createTempFile("photometa-", ".tmp", folder);
		try {
			try (Writer writer = new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8)) {
				new JSONWriter(writer).writeObject(obj);
			}
			Files.move(tmp.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING,
					StandardCopyOption.ATOMIC_MOVE);
		} finally {
			if (tmp.exists()) {
				tmp.delete();
			}
		}
	}

}
