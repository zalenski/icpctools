package org.icpc.tools.photoimporter;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Picks a {@link PhotoSource} from the URI scheme. Further schemes can register a factory here.
 */
public final class PhotoSourceRegistry {
	public interface Factory {
		/**
		 * @param tag only list photos with this tag, or {@code null} for all of them
		 */
		PhotoSource create(String canonicalUri, String apiKey, String tag);
	}

	private static final Map<String, Factory> FACTORIES = new HashMap<>();

	private PhotoSourceRegistry() {
		// utility
	}

	public static void register(String scheme, Factory factory) {
		if (scheme == null || factory == null) {
			throw new IllegalArgumentException("Missing photo source factory");
		}
		FACTORIES.put(scheme.toLowerCase(Locale.ROOT), factory);
	}

	public static PhotoSource create(String uri, String apiKey) {
		return create(uri, apiKey, null);
	}

	public static PhotoSource create(String uri, String apiKey, String tag) {
		if (uri != null && uri.startsWith("file:")) {
			return new LocalPhotoSource(java.net.URI.create(uri));
		}
		java.net.URI parsed = java.net.URI.create(uri);
		Factory factory = FACTORIES.get(parsed.getScheme());
		if (factory == null) {
			throw new IllegalArgumentException("No photo source for scheme: " + parsed.getScheme());
		}
		return factory.create(parsed.toString(), apiKey, tag);
	}
}
