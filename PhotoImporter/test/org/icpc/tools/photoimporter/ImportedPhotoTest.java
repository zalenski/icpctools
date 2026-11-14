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
