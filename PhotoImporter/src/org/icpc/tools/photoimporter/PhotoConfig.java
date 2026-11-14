package org.icpc.tools.photoimporter;

import java.io.File;
import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

import org.icpc.tools.contest.model.feed.JSONParser.JsonObject;
import org.icpc.tools.contest.model.feed.JSONWriter;
import org.icpc.tools.contest.model.photos.PhotoMetadata;

/** Private connection settings for the standalone importer. */
final class PhotoConfig {
	private PhotoConfig() { }

	static JsonObject connection(File data) throws IOException {
		File file = new File(data, "connection.json");
		return file.isFile() ? PhotoSources.copyExcept(PhotoMetadata.readObject(file)) : new JsonObject();
	}

	static File targetData(File data, CDSPhotoClient cds) throws IOException {
		File state = new File(data, "state.json");
		if (state.isFile() && cds.target().toString().equals(PhotoMetadata.readObject(state).getString("target"))) {
			return data;
		}
		return new File(data, "targets/" + UUID.nameUUIDFromBytes(cds.target().toString().getBytes(StandardCharsets.UTF_8)));
	}

	static void writePrivate(File file, JsonObject object) throws IOException {
		Files.createDirectories(file.getParentFile().toPath());
		Path temporary = Files.createTempFile(file.getParentFile().toPath(), "photo-private-", ".tmp");
		try {
			try (Writer writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
				new JSONWriter(writer).writeObject(object);
			}
			Files.move(temporary, file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
		} finally {
			Files.deleteIfExists(temporary);
		}
	}
}
