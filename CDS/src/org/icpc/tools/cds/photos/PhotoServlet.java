package org.icpc.tools.cds.photos;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

import org.icpc.tools.cds.CDSAuth;
import org.icpc.tools.cds.CDSConfig;
import org.icpc.tools.contest.model.feed.JSONParser.JsonObject;
import org.icpc.tools.contest.model.feed.JSONWriter;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@WebServlet(urlPatterns = "/api/photos/*")
public class PhotoServlet extends HttpServlet {
	private static final long serialVersionUID = 1L;
	private PhotoCatalogStore store;

	protected synchronized PhotoCatalogStore store() {
		if (store == null) {
			store = new PhotoCatalogStore(new File(CDSConfig.getFolder(), "present"));
		}
		return store;
	}

	@Override
	protected void service(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
		if (!CDSAuth.isPresAdmin(request)) {
			response.setHeader("WWW-Authenticate", "Basic realm=\"CDS photos\"");
			response.sendError(request.getRemoteUser() == null ? 401 : 403);
			return;
		}
		response.setHeader("Cache-Control", "no-store");
		String path = request.getPathInfo();
		String[] segments = path == null ? new String[0] : path.split("/");
		String method = request.getMethod();
		try {
			if (segments.length < 2) {
				response.sendError(404);
				return;
			}
			String resource = segments[1];
			if (!resource.equals("catalogs")) {
				response.sendError(404);
				return;
			}
			if (segments.length == 2 && method.equals("GET")) {
				JsonObject result = new JsonObject();
				result.put("catalogs", store().catalogs().toArray());
				json(response, result);
				return;
			}
			if (segments.length < 4) {
				response.sendError(404);
				return;
			}
			String catalog = segments[2];
			String catalogResource = segments[3];
			if (!catalogResource.equals("files")) {
				response.sendError(404);
				return;
			}
			if (segments.length == 4 && method.equals("GET")) {
				JsonObject result = new JsonObject();
				result.put("files", store().files(catalog).stream().map(PhotoCatalogStore.PhotoFile::toJson).toArray());
				json(response, result);
				return;
			}
			if (segments.length == 5) {
				String name = segments[4];
				if (method.equals("PUT")) {
					String status = store().upload(catalog, name, request.getInputStream(),
							Boolean.parseBoolean(request.getParameter("overwrite")));
					response.setStatus(status.equals("exists") ? 409 : 200);
					JsonObject result = new JsonObject();
					result.put("status", status);
					json(response, result);
					return;
				}
				if (method.equals("GET") || method.equals("HEAD")) {
					var file = store().file(catalog, name).toPath();
					if (!Files.isRegularFile(file)) {
						response.sendError(404);
						return;
					}
					String type = Files.probeContentType(file);
					response.setContentType(type == null ? "application/octet-stream" : type);
					response.setContentLengthLong(Files.size(file));
					if (method.equals("HEAD")) {
						response.setHeader("Repr-Digest", "sha-256=:" + checksum(file) + ":");
					} else {
						Files.copy(file, response.getOutputStream());
					}
					return;
				}
				if (method.equals("DELETE")) {
					store().delete(catalog, name);
					response.setStatus(204);
					return;
				}
			}
			response.sendError(404);
		} catch (IllegalArgumentException e) {
			response.sendError(400, "Invalid photo request");
		}
	}

	private static String checksum(Path file) throws IOException {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			try (var input = new DigestInputStream(Files.newInputStream(file), digest)) {
				input.transferTo(OutputStream.nullOutputStream());
			}
			return Base64.getEncoder().encodeToString(digest.digest());
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 is unavailable", e);
		}
	}

	private static void json(HttpServletResponse response, JsonObject result) throws IOException {
		response.setContentType("application/json;charset=UTF-8");
		new JSONWriter(response.getWriter()).writeObject(result);
	}
}
