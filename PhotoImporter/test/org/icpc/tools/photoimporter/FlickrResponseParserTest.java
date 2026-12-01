package org.icpc.tools.photoimporter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;
import org.junit.Test;

public class FlickrResponseParserTest {
	@Test
	public void choosesOriginalsAndKeepsStableNamesAndTagFiltering() throws Exception {
		String json = "{\"stat\":\"ok\",\"photoset\":{\"pages\":2,\"photo\":["
				+ "{\"id\":\"12\",\"url_o\":\"https://example/a.png\",\"url_l\":\"https://example/b.jpg\",\"tags\":\"teamphotos other\"},"
				+ "{\"id\":\"13\",\"url_l\":\"https://example/c.jpg\",\"tags\":\"other\"}]}}";
		var page = FlickrResponseParser.parse(json, "teamphotos");
		assertEquals(2, page.pages());
		assertEquals(1, page.photos().size());
		assertEquals("flickr-12.png", page.photos().get(0).name());
		assertEquals("https://example/a.png", page.photos().get(0).source().toString());
		assertEquals("123", FlickrPhotoSource.albumId("flickr://album/123"));
		assertEquals("123", FlickrPhotoSource.albumId("https://www.flickr.com/photos/user/albums/123/"));
	}

	@Test
	public void incompleteOrFailedListingsAreErrors() throws Exception {
		for (String json : new String[] { "{}", "{\"stat\":\"fail\"}", "{\"stat\":\"ok\",\"photoset\":{\"photo\":[]}}" }) {
			try { FlickrResponseParser.parse(json, null); fail(json); } catch (java.io.IOException expected) { }
		}
	}
}
