package org.icpc.tools.photoimporter;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.icpc.tools.contest.model.feed.JSONParser.JsonObject;
import org.icpc.tools.contest.model.photos.PhotoMetadata;

/** A downloaded original, independent of the version successfully published to CDS. */
record OriginalPhoto(String importId, String photoId, String originalUrl, String file, long fetchTime) {
	static final String INDEX_NAME = "originals-index.json";

	JsonObject toJson() {
		JsonObject obj = new JsonObject();
		obj.put("importId", importId);
		obj.put("photoId", photoId);
		obj.put("originalUrl", originalUrl);
		obj.put("file", file);
		obj.put("fetchTime", fetchTime);
		return obj;
	}

	static List<OriginalPhoto> readIndex(File folder) throws IOException {
		File index = new File(folder, INDEX_NAME);
		List<OriginalPhoto> photos = new ArrayList<>();
		if (!index.isFile()) {
			return photos;
		}
		Object[] entries = PhotoMetadata.readObject(index).getArray("originals");
		if (entries == null) {
			throw new IOException("Missing originals array in " + INDEX_NAME);
		}
		for (Object entry : entries) {
			if (!(entry instanceof JsonObject obj) || obj.getString("importId") == null
					|| obj.getString("photoId") == null || obj.getString("originalUrl") == null
					|| obj.getString("file") == null) {
				throw new IOException("Invalid original in " + INDEX_NAME);
			}
			photos.add(new OriginalPhoto(obj.getString("importId"), obj.getString("photoId"),
					obj.getString("originalUrl"), obj.getString("file"), obj.getLong("fetchTime")));
		}
		return photos;
	}

	static void writeIndex(File folder, List<OriginalPhoto> photos) throws IOException {
		JsonObject root = new JsonObject();
		root.put("originals", photos.stream().map(OriginalPhoto::toJson).toArray());
		PhotoMetadata.writeObject(new File(folder, INDEX_NAME), root);
	}
}
