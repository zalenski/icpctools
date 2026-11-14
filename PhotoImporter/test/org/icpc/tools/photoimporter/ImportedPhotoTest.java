package org.icpc.tools.photoimporter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.util.List;

import org.icpc.tools.contest.model.photos.PhotoMetadata;
import org.junit.Test;

public class ImportedPhotoTest {
	@Test
	public void originalIndexOnlyStoresTheDownloadedVersionAndItsLocalFile() throws Exception {
		File folder = Files.createTempDirectory("photo-original-index").toFile();
		try {
			OriginalPhoto original = new OriginalPhoto("teams", "1", "https://example/photo.png", "original.png", 42L);
			OriginalPhoto.writeIndex(folder, List.of(original));
			assertEquals(List.of(original), OriginalPhoto.readIndex(folder));
			var root = PhotoMetadata.readObject(new File(folder, OriginalPhoto.INDEX_NAME));
			var entry = (org.icpc.tools.contest.model.feed.JSONParser.JsonObject) root.getArray("originals")[0];
			assertEquals(5, entry.props.size());
			assertFalse(entry.containsKey("width"));
			assertFalse(entry.containsKey("title"));
			assertTrue(OriginalPhoto.readIndex(new File(folder, "missing")).isEmpty());
		} finally {
			Files.deleteIfExists(new File(folder, OriginalPhoto.INDEX_NAME).toPath());
			Files.delete(folder.toPath());
		}
	}

	@Test
	public void publicationKeepsDescriptiveMetadataAndSizeLimits() {
		ImportedPhoto photo = new ImportedPhoto("flickr", "flickr://album/42", "1", "Say \"hi\" åäö",
				"Photographer", "4", "https://example/photo.png", 42L, "display.png", 800, 400, 800, 600, "teams");
		PhotoMetadata published = photo.published();
		assertEquals("800x600", published.metadata().get("maxSize"));
		assertEquals(photo.title(), published.metadata().get("title"));
		assertEquals(800, published.width());
		assertTrue(photo.samePublishedMetadata(published.withFile("server-allocated.png")));
	}
}
