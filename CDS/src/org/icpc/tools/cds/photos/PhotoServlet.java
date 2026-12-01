package org.icpc.tools.cds.photos;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.icpc.tools.cds.CDSAuth;
import org.icpc.tools.cds.CDSConfig;
import org.icpc.tools.contest.model.feed.JSONParser;
import org.icpc.tools.contest.model.feed.JSONParser.JsonObject;
import org.icpc.tools.contest.model.feed.JSONWriter;
import org.icpc.tools.contest.model.photos.PhotoMetadata;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.MultipartConfig;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.Part;

@WebServlet(urlPatterns = "/api/photos/*")
@MultipartConfig(maxFileSize = 104857600, maxRequestSize = 105906176, fileSizeThreshold = 0)
public class PhotoServlet extends HttpServlet {
	private static final long serialVersionUID = 1L;
	private PhotoCatalogStore store;

	protected synchronized PhotoCatalogStore store() {
		if (store == null) {
			store = new PhotoCatalogStore(CDSConfig.getFolder());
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
		try {
			String path = request.getPathInfo();
			String[] pathSegments = path == null ? new String[0] : path.split("/");
			if (pathSegments.length < 2) {
				response.sendError(404);
				return;
			}
			String rootResource = pathSegments[1];
			if (!"catalogs".equals(rootResource)) {
				response.sendError(404);
				return;
			}
			String method = request.getMethod();
			if (pathSegments.length == 2 && "GET".equals(method)) {
				JsonObject result = new JsonObject();
				result.put("catalogs", store().catalogs().toArray());
				writeJson(response, result);
				return;
			}
			if (pathSegments.length < 4) {
				response.sendError(404);
				return;
			}
			String catalog = pathSegments[2];
			String catalogResource = pathSegments[3];
			if (pathSegments.length == 4) {
				if ("sources".equals(catalogResource) && "GET".equals(method)) {
					writeJson(response, store().sources(catalog));
					return;
				}
				if ("sources".equals(catalogResource) && "PUT".equals(method)) {
					store().sources(catalog, readJson(request.getInputStream()));
					response.setStatus(204);
					return;
				}
				if ("index".equals(catalogResource) && "GET".equals(method)) {
					List<PhotoMetadata> photos = store().index(catalog);
					JsonObject result = new JsonObject();
					result.put("photos", photos.stream().map(PhotoMetadata::toJson).toArray());
					writeJson(response, result);
					return;
				}
				response.sendError(404);
				return;
			}
			if (pathSegments.length == 6 && "imports".equals(catalogResource)) {
				String importId = pathSegments[4];
				String importResource = pathSegments[5];
				if (!"photos".equals(importResource)) {
					response.sendError(404);
					return;
				}
				if ("POST".equals(method)) {
					Part metadataPart = request.getPart("metadata");
					Part photoPart = request.getPart("photo");
					if (metadataPart == null || photoPart == null) {
						throw new IllegalArgumentException("Missing photo or metadata part");
					}
					try (InputStream metadataInput = metadataPart.getInputStream(); InputStream photoInput = photoPart.getInputStream()) {
						PhotoMetadata metadata = PhotoMetadata.fromJson(readJson(metadataInput));
						PhotoMetadata uploadedPhoto = store().upload(catalog, importId, metadata, photoInput);
						writeJson(response, uploadedPhoto.toJson());
					}
					return;
				}
				if ("PUT".equals(method)) {
					PhotoMetadata metadata = PhotoMetadata.fromJson(readJson(request.getInputStream()));
					PhotoMetadata updatedPhoto = store().updateMetadata(catalog, importId, metadata);
					if (updatedPhoto == null) {
						response.sendError(404);
						return;
					}
					writeJson(response, updatedPhoto.toJson());
					return;
				}
				if ("DELETE".equals(method)) {
					String photoId = request.getParameter("photoId");
					if (photoId == null || photoId.isEmpty()) {
						throw new IllegalArgumentException("Missing photoId");
					}
					store().delete(catalog, importId, photoId);
					response.setStatus(204);
					return;
				}
			}
			response.sendError(404);
		} catch (IllegalArgumentException | ClassCastException | ArithmeticException e) {
			response.sendError(400, "Invalid photo request");
		}
	}

	private static JsonObject readJson(InputStream input) throws IOException {
		byte[] bytes = input.readNBytes(65537);
		if (bytes.length > 65536) {
			throw new IllegalArgumentException("Photo JSON exceeds 64 KiB");
		}
		return new JSONParser(new String(bytes, StandardCharsets.UTF_8)).readObject();
	}

	private static void writeJson(HttpServletResponse response, JsonObject object) throws IOException {
		response.setContentType("application/json;charset=UTF-8");
		new JSONWriter(response.getWriter()).writeObject(object);
	}
}
