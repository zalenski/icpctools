package org.icpc.tools.cds.photos;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Collectors;

import org.icpc.tools.contest.model.feed.JSONParser;
import org.icpc.tools.photoimporter.PhotoWebServer;
import org.junit.Test;

public class PhotoWebServerTest {
	@Test
	public void savesSettingsAndRequiresAReviewedSuccessfulRunForDeletion() throws Exception {
		Path work = Files.createTempDirectory("photos-ui");
		Path config = work.resolve("settings.properties");
		Path source = Files.createDirectory(work.resolve("source"));
		PhotoCliIntegrationTest.png(source.resolve("räv + one.png"), 40, 20);
		try (PhotoApiTestServer cds = new PhotoApiTestServer(work.resolve("cds").toFile());
				PhotoWebServer ui = new PhotoWebServer(config.toFile(), 0, Path.of("PhotoImporter/ui/build"))) {
			HttpClient http = HttpClient.newHttpClient();
			URI api = ui.uri().resolve("api/");
			var state = new JSONParser(http.send(HttpRequest.newBuilder(api.resolve("state")).GET().build(), BodyHandlers.ofString()).body()).readObject();
			String token = state.getString("csrfToken");
			assertEquals(403, http.send(HttpRequest.newBuilder(api.resolve("save")).POST(HttpRequest.BodyPublishers.ofString("")).build(), BodyHandlers.ofString()).statusCode());
			String settings = form(Map.of("cds", cds.uri().toString(), "user", "admin", "password", "password",
					"source", source.toString(), "catalog", "photos", "max-width", "20"));
			assertEquals(200, post(http, api.resolve("save"), token, settings).statusCode());
			String inspect = http.send(HttpRequest.newBuilder(api.resolve("state")).GET().build(), BodyHandlers.ofString()).body();
			assertFalse(inspect.contains("\"password\":\"password\""));
			assertTrue(Files.readString(config).contains("password=password"));
			cds.store.upload("photos", "manual.png", PhotoCatalogStoreTest.input("manual"), false);
			assertEquals(400, post(http, api.resolve("delete-other"), token, "confirmation=unreviewed").statusCode());
			var run = new JSONParser(post(http, api.resolve("run"), token, "").body()).readObject();
			assertEquals(0, run.getInt("failed"));
			assertEquals(1, run.getArray("otherFiles").length);
			assertEquals(2, cds.store.files("photos").size());
			var preview = http.send(HttpRequest.newBuilder(api.resolve("photo?" + form(Map.of("name", "räv + one.png"))))
					.GET().build(), BodyHandlers.ofByteArray());
			assertEquals(200, preview.statusCode());
			assertEquals("image/png", preview.headers().firstValue("Content-Type").orElseThrow());
			assertArrayEquals(Files.readAllBytes(work.resolve("cds/present/photos/räv + one.png")), preview.body());
			assertEquals(404, http.send(HttpRequest.newBuilder(api.resolve("photo?name=missing.png")).GET().build(), BodyHandlers.ofByteArray()).statusCode());
			assertEquals(400, http.send(HttpRequest.newBuilder(api.resolve("photo?name=..%2Fsecret")).GET().build(), BodyHandlers.ofByteArray()).statusCode());
			String confirmation = run.getString("confirmation");
			assertEquals(200, post(http, api.resolve("delete-other"), token, form(Map.of("confirmation", confirmation))).statusCode());
			assertEquals(1, cds.store.files("photos").size());
			assertEquals(400, post(http, api.resolve("delete-other"), token, form(Map.of("confirmation", confirmation))).statusCode());
			cds.store.upload("photos", "other.png", PhotoCatalogStoreTest.input("other"), false);
			run = new JSONParser(post(http, api.resolve("run"), token, "").body()).readObject();
			confirmation = run.getString("confirmation");
			post(http, api.resolve("save"), token, "catalog=changed");
			assertEquals(400, post(http, api.resolve("delete-other"), token, form(Map.of("confirmation", confirmation))).statusCode());
			assertEquals(2, cds.store.files("photos").size());
			assertEquals(200, http.send(HttpRequest.newBuilder(ui.uri()).GET().build(), BodyHandlers.ofString()).statusCode());
		} finally { PhotoCatalogStoreTest.delete(work); }
	}

	private static java.net.http.HttpResponse<String> post(HttpClient http, URI uri, String token, String body) throws Exception {
		return http.send(HttpRequest.newBuilder(uri).header("Content-Type", "application/x-www-form-urlencoded")
				.header("X-Photo-Token", token).POST(HttpRequest.BodyPublishers.ofString(body)).build(), BodyHandlers.ofString());
	}
	private static String form(Map<String, String> values) {
		return values.entrySet().stream().map(entry -> URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8) + "="
				+ URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8)).collect(Collectors.joining("&"));
	}
}
