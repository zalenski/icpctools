package org.icpc.tools.photoimporter;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;

import org.icpc.tools.contest.model.feed.HTTPSSecurity.ContestTrustManager;
import org.icpc.tools.contest.model.feed.JSONParser;
import org.icpc.tools.contest.model.feed.JSONParser.JsonObject;

/** HTTP client for the CDS photo files API. */
public final class CDSPhotoClient {
	public record PhotoFile(String name, long size, long modified) { }
	private final String root;
	private final String authorization;
	private final HttpClient client;

	public CDSPhotoClient(String url, String user, String password, boolean insecure) throws IOException {
		URI uri = URI.create(url);
		if (!("http".equals(uri.getScheme()) || "https".equals(uri.getScheme())) || uri.getHost() == null
				|| uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null) {
			throw new IllegalArgumentException("Expected a CDS HTTP(S) URL");
		}
		root = url.replaceAll("/+$", "") + "/api/photos/catalogs/";
		authorization = "Basic " + Base64.getEncoder().encodeToString((user + ":" + password).getBytes(StandardCharsets.UTF_8));
		try {
			var builder = HttpClient.newBuilder().connectTimeout(PhotoHttp.CONNECT_TIMEOUT);
			if (insecure) {
				SSLContext context = SSLContext.getInstance("TLS");
				context.init(null, new TrustManager[] { new ContestTrustManager() }, null);
				builder.sslContext(context);
			}
			client = builder.build();
		} catch (Exception e) {
			throw new IOException("Could not initialize CDS TLS", e);
		}
	}

	public List<PhotoFile> files(String catalog) throws IOException {
		var response = send(request(catalog, null).GET().build());
		check(response.statusCode());
		List<PhotoFile> result = new ArrayList<>();
		for (Object value : new JSONParser(response.body()).readObject().getArray("files")) {
			JsonObject file = (JsonObject) value;
			String href = file.getString("href");
			String name = URLDecoder.decode(href.substring(href.lastIndexOf('/') + 1), StandardCharsets.UTF_8);
			result.add(new PhotoFile(name, file.getLong("size"), file.getLong("modified")));
		}
		return result;
	}

	public String upload(String catalog, String name, File image, boolean overwrite) throws IOException {
		var head = send(request(catalog, name).method("HEAD", BodyPublishers.noBody()).build());
		if (head.statusCode() != 404) {
			check(head.statusCode());
			if (head.headers().firstValue("Repr-Digest").orElse("").equals(checksum(image))) {
				return "unchanged";
			}
			if (!overwrite) {
				return "exists";
			}
		}
		HttpRequest request = request(catalog, name, overwrite ? "?overwrite=true" : "")
				.header("Content-Type", "application/octet-stream").PUT(BodyPublishers.ofFile(image.toPath())).build();
		var response = send(request);
		if (response.statusCode() == 409) {
			return "exists";
		}
		check(response.statusCode());
		return new JSONParser(response.body()).readObject().getString("status");
	}

	HttpResponse<InputStream> download(String catalog, String name) throws IOException {
		return PhotoHttp.send(client, request(catalog, name).GET().build(), BodyHandlers.ofInputStream());
	}

	private static String checksum(File image) throws IOException {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			try (var input = new DigestInputStream(Files.newInputStream(image.toPath()), digest)) {
				input.transferTo(OutputStream.nullOutputStream());
			}
			return "sha-256=:" + Base64.getEncoder().encodeToString(digest.digest()) + ":";
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 is unavailable", e);
		}
	}

	public void delete(String catalog, String name) throws IOException {
		check(send(request(catalog, name).DELETE().build()).statusCode());
	}

	private HttpRequest.Builder request(String catalog, String name) {
		return request(catalog, name, "");
	}

	private HttpRequest.Builder request(String catalog, String name, String query) {
		return HttpRequest.newBuilder(URI.create(root + encode(catalog) + "/files" + (name == null ? "" : "/" + encode(name)) + query))
				.timeout(PhotoHttp.REQUEST_TIMEOUT).header("Authorization", authorization);
	}

	private java.net.http.HttpResponse<String> send(HttpRequest request) throws IOException {
		return PhotoHttp.send(client, request, BodyHandlers.ofString(StandardCharsets.UTF_8));
	}

	private static void check(int status) throws IOException {
		if (status < 200 || status >= 300) {
			throw new IOException("CDS photo API returned HTTP " + status);
		}
	}

	private static String encode(String text) {
		return URLEncoder.encode(text, StandardCharsets.UTF_8).replace("+", "%20");
	}
}
