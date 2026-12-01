package org.icpc.tools.photoimporter;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Lists images in a Flickr album, optionally filtered by tag. */
public final class FlickrPhotoSource {
	private static final Pattern ALBUM_URL = Pattern.compile("/photos/[^/]+/(?:albums|sets)/([0-9]+)/?");

	public static List<Photo> list(String source, String key, String tag) throws IOException {
		if (key == null || key.isBlank()) {
			throw new IllegalArgumentException("Use --flickr-key KEY for a Flickr source");
		}
		String id = albumId(source);
		String filter = normalizeTag(tag);
		List<Photo> photos = new ArrayList<>();
		int pages = 1;
		for (int page = 1; page <= pages; page++) {
			PhotoSync.checkCancelled();
			String url = "https://api.flickr.com/services/rest/?method=flickr.photosets.getPhotos&api_key="
					+ URLEncoder.encode(key, StandardCharsets.UTF_8) + "&photoset_id=" + id
					+ "&extras=url_o,url_k,url_l,tags&format=json&nojsoncallback=1&per_page=500&page=" + page;
			FlickrResponseParser.Page result = FlickrResponseParser.parse(PhotoHttp.get(url), filter);
			pages = result.pages();
			if (pages > 40) {
				throw new IOException("Album exceeds 40 pages; refusing an incomplete import");
			}
			photos.addAll(result.photos());
		}
		return photos;
	}

	static String albumId(String source) {
		URI uri = URI.create(source);
		if (source.startsWith("flickr://album/") && uri.getPath().substring(1).matches("[0-9]+")) {
			return uri.getPath().substring(1);
		}
		String host = uri.getHost();
		if (host != null && (host.equals("flickr.com") || host.equals("www.flickr.com"))
				&& (uri.getScheme().equals("http") || uri.getScheme().equals("https"))) {
			var matcher = ALBUM_URL.matcher(uri.getPath());
			if (matcher.matches()) {
				return matcher.group(1);
			}
		}
		throw new IllegalArgumentException("Expected flickr://album/ID or a Flickr album URL");
	}

	static String normalizeTag(String tag) {
		if (tag == null || tag.isBlank()) {
			return null;
		}
		StringBuilder normalized = new StringBuilder();
		for (char c : tag.toLowerCase(java.util.Locale.ROOT).toCharArray()) {
			if (Character.isLetterOrDigit(c)) {
				normalized.append(c);
			}
		}
		return normalized.length() == 0 ? null : normalized.toString();
	}
}
