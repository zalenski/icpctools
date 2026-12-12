package org.icpc.tools.photoimporter;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringWriter;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.icpc.tools.contest.model.feed.JSONParser.JsonObject;
import org.icpc.tools.contest.model.feed.JSONWriter;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/** Local web UI for configuring and running photo imports. */
public final class PhotoWebServer implements AutoCloseable {
	private static final String CONTEXT = "/photo-importer";
	private static final List<String> FIELDS = List.of("cds", "user", "password", "source", "catalog", "max-width",
			"max-height", "overwrite", "insecure-cds", "flickr-key", "tag");
	private final File config;
	private final Path assets;
	private final Properties settings = new Properties();
	private final HttpServer server;
	private final ExecutorService requests = Executors.newCachedThreadPool();
	private final String csrf = UUID.randomUUID().toString();
	private String confirmation;
	private PhotoImporter.Options lastOptions;
	private PhotoSync.Result lastResult;

	public PhotoWebServer(File config, int port, Path assets) throws IOException {
		this.config = config.getAbsoluteFile();
		this.assets = assets == null ? null : assets.toAbsolutePath().normalize();
		if (config.isFile()) {
			try (var reader = Files.newBufferedReader(config.toPath())) {
				settings.load(reader);
			}
		}
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
		server.createContext(CONTEXT, this::handle);
		server.setExecutor(requests);
		server.start();
	}

	public URI uri() {
		return URI.create("http://127.0.0.1:" + server.getAddress().getPort() + CONTEXT + "/");
	}

	private void handle(HttpExchange exchange) throws IOException {
		try {
			String host = exchange.getRequestHeaders().getFirst("Host");
			String port = ":" + server.getAddress().getPort();
			if (!("127.0.0.1" + port).equals(host) && !("localhost" + port).equals(host)) {
				exchange.sendResponseHeaders(403, -1);
				return;
			}
			String path = exchange.getRequestURI().getPath();
			if (path.equals(CONTEXT)) {
				exchange.getResponseHeaders().set("Location", CONTEXT + "/");
				exchange.sendResponseHeaders(302, -1);
				return;
			}
			if (!path.startsWith(CONTEXT + "/")) {
				exchange.sendResponseHeaders(404, -1);
				return;
			}
			String relative = path.substring(CONTEXT.length() + 1);
			if (!relative.startsWith("api/")) {
				asset(exchange, relative);
				return;
			}
			boolean get = exchange.getRequestMethod().equals("GET");
			if (!get) {
				String origin = exchange.getRequestHeaders().getFirst("Origin");
				if (!exchange.getRequestMethod().equals("POST") || !csrf.equals(exchange.getRequestHeaders().getFirst("X-Photo-Token"))
						|| (origin != null && !origin.equals("http://" + host))) {
					exchange.sendResponseHeaders(403, -1);
					return;
				}
			}
			try {
				if (relative.equals("api/photo") && get) {
					photo(exchange);
					return;
				}
				JsonObject result = api(relative.substring(4), get, get ? Map.of() : form(exchange.getRequestBody()));
				StringWriter writer = new StringWriter();
				new JSONWriter(writer).writeObject(result);
				reply(exchange, 200, "application/json;charset=UTF-8", writer.toString().getBytes(StandardCharsets.UTF_8));
			} catch (IllegalArgumentException | IOException e) {
				JsonObject error = new JsonObject();
				error.put("error", PhotoHttp.redact(e.getMessage()));
				StringWriter writer = new StringWriter();
				new JSONWriter(writer).writeObject(error);
				reply(exchange, 400, "application/json;charset=UTF-8", writer.toString().getBytes(StandardCharsets.UTF_8));
			}
		} finally {
			exchange.close();
		}
	}

	private void photo(HttpExchange exchange) throws IOException {
		String query = exchange.getRequestURI().getRawQuery();
		Map<String, String> parameters = form(query == null ? "" : query);
		String name = parameters.get("name");
		if (name == null || name.isEmpty() || name.contains("/") || name.contains("\\") || name.equals(".") || name.equals("..")) {
			throw new IllegalArgumentException("Expected a photo filename");
		}
		PhotoImporter.Options options;
		synchronized (this) {
			options = options();
		}
		var response = options.client().download(options.catalog(), name);
		try (InputStream input = response.body()) {
			if (response.statusCode() != 200) {
				exchange.sendResponseHeaders(response.statusCode(), -1);
				return;
			}
			exchange.getResponseHeaders().set("Content-Type", response.headers().firstValue("Content-Type").orElse("application/octet-stream"));
			exchange.getResponseHeaders().set("Cache-Control", "no-store");
			exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
			exchange.getResponseHeaders().set("Content-Security-Policy", "sandbox; default-src 'none'");
			exchange.sendResponseHeaders(200, 0);
			input.transferTo(exchange.getResponseBody());
		}
	}

	private synchronized JsonObject api(String path, boolean get, Map<String, String> input) throws IOException {
		JsonObject result = new JsonObject();
		if (path.equals("state") && get) {
			JsonObject values = new JsonObject();
			for (String key : FIELDS) {
				if (!key.equals("password") && !key.equals("flickr-key")) {
					values.put(key, settings.getProperty(key, ""));
				}
			}
			result.put("settings", values);
			result.put("hasPassword", !settings.getProperty("password", "").isEmpty());
			result.put("hasKey", !settings.getProperty("flickr-key", "").isEmpty());
			result.put("csrfToken", csrf);
			return result;
		}
		if (path.equals("save") && !get) {
			save(input);
			return result;
		}
		if (path.equals("files") && get) {
			PhotoImporter.Options options = options();
			result.put("files", fileJson(options.client().files(options.catalog())));
			return result;
		}
		if (path.equals("run") && !get) {
			save(input);
			lastOptions = options();
			List<String> log = new ArrayList<>();
			lastResult = PhotoImporter.execute(lastOptions, lastOptions.client(), log::add);
			confirmation = lastResult.failed() == 0 ? UUID.randomUUID().toString() : null;
			result.put("log", log.toArray());
			result.put("failed", lastResult.failed());
			result.put("otherFiles", fileJson(lastResult.otherFiles()));
			result.put("confirmation", confirmation);
			return result;
		}
		if (path.equals("delete-other") && !get) {
			if (confirmation == null || !confirmation.equals(input.get("confirmation"))) {
				throw new IllegalArgumentException("Run a successful import and review its deletion list first");
			}
			PhotoSync.delete(lastOptions.client(), lastOptions.catalog(), lastResult.otherFiles());
			confirmation = null;
			result.put("deleted", lastResult.otherFiles().size());
			return result;
		}
		throw new IllegalArgumentException("Unknown photo UI operation");
	}

	private PhotoImporter.Options options() {
		Map<String, String> values = new HashMap<>();
		for (String key : settings.stringPropertyNames()) {
			values.put(key, settings.getProperty(key));
		}
		return PhotoImporter.options(values);
	}

	private void save(Map<String, String> input) throws IOException {
		confirmation = null;
		for (String key : FIELDS) {
			String value = input.get(key);
			if (value != null && (!(key.equals("password") || key.equals("flickr-key")) || !value.isEmpty())) {
				settings.setProperty(key, value);
			}
		}
		Files.createDirectories(config.getParentFile().toPath());
		Path temporary = Files.createTempFile(config.getParentFile().toPath(), "photo-config-", ".tmp");
		try {
			try (var writer = Files.newBufferedWriter(temporary)) {
				settings.store(writer, "Photo importer UI settings (private; includes credentials)");
			}
			Files.move(temporary, config.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
		} finally {
			Files.deleteIfExists(temporary);
		}
	}

	private static Object[] fileJson(List<CDSPhotoClient.PhotoFile> files) {
		return files.stream().map(file -> {
			JsonObject obj = new JsonObject();
			obj.put("name", file.name());
			obj.put("size", file.size());
			obj.put("modified", file.modified());
			return obj;
		}).toArray();
	}

	private static Map<String, String> form(InputStream input) throws IOException {
		byte[] bytes = input.readNBytes(65537);
		if (bytes.length > 65536) {
			throw new IllegalArgumentException("Settings exceed 64 KiB");
		}
		return form(new String(bytes, StandardCharsets.UTF_8));
	}

	private static Map<String, String> form(String encoded) {
		Map<String, String> values = new HashMap<>();
		for (String pair : encoded.split("&")) {
			String[] parts = pair.split("=", 2);
			values.put(URLDecoder.decode(parts[0], StandardCharsets.UTF_8), parts.length == 1 ? "" : URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
		}
		return values;
	}

	private void asset(HttpExchange exchange, String relative) throws IOException {
		if (!exchange.getRequestMethod().equals("GET") || relative.contains("..") || relative.contains("\\")) {
			exchange.sendResponseHeaders(404, -1);
			return;
		}
		String name = relative.isEmpty() ? "index.html" : relative;
		byte[] bytes;
		if (assets != null) {
			Path file = assets.resolve(name).normalize();
			if (!file.startsWith(assets) || !Files.isRegularFile(file) || !file.toRealPath().startsWith(assets.toRealPath())) {
				exchange.sendResponseHeaders(404, -1);
				return;
			}
			bytes = Files.readAllBytes(file);
		} else {
			try (InputStream input = getClass().getResourceAsStream("/photo-ui/" + name)) {
				if (input == null) {
					exchange.sendResponseHeaders(404, -1);
					return;
				}
				bytes = input.readAllBytes();
			}
		}
		String type = name.endsWith(".html") ? "text/html" : name.endsWith(".js") ? "text/javascript" : name.endsWith(".css") ? "text/css" : "application/octet-stream";
		reply(exchange, 200, type + ";charset=UTF-8", bytes);
	}

	private static void reply(HttpExchange exchange, int status, String type, byte[] bytes) throws IOException {
		exchange.getResponseHeaders().set("Content-Type", type);
		exchange.getResponseHeaders().set("Cache-Control", "no-store");
		exchange.sendResponseHeaders(status, bytes.length);
		exchange.getResponseBody().write(bytes);
	}

	@Override
	public void close() {
		server.stop(0);
		requests.shutdownNow();
	}

	public static void main(String[] args) throws Exception {
		Map<String, String> values = new HashMap<>();
		for (int i = 0; i < args.length; i += 2) {
			if (i + 1 == args.length || !List.of("--config", "--port", "--ui").contains(args[i])) {
				throw new IllegalArgumentException("Use --config FILE, --port PORT or --ui DIRECTORY");
			}
			values.put(args[i], args[i + 1]);
		}
		PhotoWebServer server = new PhotoWebServer(new File(values.getOrDefault("--config", "photo-importer.properties")),
				Integer.parseInt(values.getOrDefault("--port", "8787")), values.containsKey("--ui") ? Path.of(values.get("--ui")) : null);
		Runtime.getRuntime().addShutdownHook(new Thread(server::close));
		System.out.println("Photo importer: " + server.uri());
		new java.util.concurrent.CountDownLatch(1).await();
	}
}
