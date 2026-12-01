package org.icpc.tools.photoimporter;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import org.icpc.tools.contest.model.feed.JSONParser;
import org.icpc.tools.contest.model.feed.JSONParser.JsonObject;

/** Parses Flickr album listings into filenames and image URLs. */
public final class FlickrResponseParser {
	public record Page(int pages, List<Photo> photos) { }

	public static Page parse(String json, String tag) throws IOException {
		try {
			JsonObject root = new JSONParser(json).readObject();
			if (!"ok".equals(root.getString("stat"))) {
				throw new IOException("Flickr API request failed");
			}
			JsonObject set = root.getJsonObject("photoset");
			List<Photo> photos = new ArrayList<>();
			for (Object value : set.getArray("photo")) {
				JsonObject item = (JsonObject) value;
				String id = item.getString("id");
				if (id == null || !id.matches("[0-9]+") || (tag != null && !hasTag(item.getString("tags"), tag))) {
					continue;
				}
				for (String key : List.of("url_o", "url_k", "url_l")) {
					String url = item.getString(key);
					if (url != null && !url.isEmpty()) {
						URI uri = URI.create(url);
						if (!"https".equals(uri.getScheme()) && !"http".equals(uri.getScheme())) {
							throw new IOException("Invalid Flickr image URL");
						}
						String path = uri.getPath();
						String suffix = path.lastIndexOf('.') > path.lastIndexOf('/') ? path.substring(path.lastIndexOf('.')) : ".jpg";
						photos.add(new Photo("flickr-" + id + suffix, uri));
						break;
					}
				}
			}
			int pages = set.getInt("pages");
			if (pages < 1) {
				throw new IOException("Flickr response has no page count");
			}
			return new Page(pages, photos);
		} catch (RuntimeException e) {
			throw new IOException("Could not parse Flickr response", e);
		}
	}

	private static boolean hasTag(String tags, String tag) {
		return tags != null && List.of(tags.split(" +")).contains(tag);
	}
}
