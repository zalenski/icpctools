package org.icpc.tools.photoimporter;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Set;

/**
 * A source the importer can list and prepare for publication. Implementations are chosen from the source URI
 * scheme by {@link PhotoSourceRegistry}.
 */
public interface PhotoSource {
	/**
	 * Stable type name, for example {@code flickr}.
	 */
	String getType();

	/**
	 * Canonical source URI, for example {@code flickr://album/123}.
	 */
	String getUri();

	/**
	 * Photos currently in the album, in source order.
	 */
	List<Photo> listPhotos() throws IOException;

	/** A prepared display image; a null photo denotes an unsupported local file. */
	record Prepared(ImportedPhoto photo, boolean downloaded) { }

	/** Prepares one image, using a local original or a source-owned download cache. */
	Prepared prepare(Photo photo, File image, File originalsFolder, String importId,
			Integer maxWidth, Integer maxHeight, long now) throws IOException;

	/** Removes cached originals only after the complete pass succeeded. */
	default void pruneOriginals(File originalsFolder, String importId, Set<String> present) throws IOException { }
}
