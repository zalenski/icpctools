package org.icpc.tools.cds.photobooth;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import org.icpc.tools.cds.CDSAuth;
import org.icpc.tools.cds.photobooth.PhotoboothStore.StoredFile;
import org.icpc.tools.contest.Trace;
import org.icpc.tools.contest.model.feed.JSONEncoder;

import jakarta.servlet.ServletException;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * {@code /photobooth/*}. A presentation user {@code PUT}s a whole file and the CDS stores it in the
 * active session. Listing and download are admin or presAdmin only. {@code session} and {@code rate}
 * are the admin controls used until a web UI exists.
 */
@WebServlet(urlPatterns = { "/photobooth", "/photobooth/*" })
public class PhotoboothServlet extends HttpServlet {
	private static final long serialVersionUID = 1L;
	private static final int TEXT_LIMIT = 256;

	@Override
	protected void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
		if (!admin(request, response)) {
			return;
		}
		String rest = relative(request);
		if (rest == null) {
			response.sendError(HttpServletResponse.SC_BAD_REQUEST);
			return;
		}
		PhotoboothStore store = PhotoboothStore.get();
		if (rest.isEmpty()) {
			writeOverview(response, store);
			return;
		}
		if (rest.equals("session")) {
			writeText(response, store.session());
			return;
		}
		if (rest.equals("rate")) {
			writeText(response, Long.toString(store.getBytesPerSecond()));
			return;
		}
		int slash = rest.indexOf('/');
		if (slash < 0) {
			writeFiles(response, store, rest);
			return;
		}
		String session = rest.substring(0, slash);
		String name = rest.substring(slash + 1);
		if (name.indexOf('/') >= 0) {
			response.sendError(HttpServletResponse.SC_NOT_FOUND);
			return;
		}
		sendFile(response, store, session, name);
	}

	@Override
	protected void doPut(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
		String rest = relative(request);
		if (rest == null || rest.isEmpty()) {
			response.sendError(HttpServletResponse.SC_BAD_REQUEST);
			return;
		}
		PhotoboothStore store = PhotoboothStore.get();
		if (rest.equals("session") || rest.startsWith("session/")) {
			if (!admin(request, response)) {
				return;
			}
			String name;
			if (rest.startsWith("session/")) {
				name = rest.substring("session/".length());
				if (name.indexOf('/') >= 0) {
					response.sendError(HttpServletResponse.SC_BAD_REQUEST);
					return;
				}
			} else {
				name = readText(request);
			}
			if (name == null || !store.setSession(name)) {
				response.sendError(HttpServletResponse.SC_BAD_REQUEST);
				return;
			}
			PhotoboothClients.sendSession(store.session());
			writeText(response, store.session());
			return;
		}
		if (rest.equals("rate") || rest.startsWith("rate/")) {
			if (!admin(request, response)) {
				return;
			}
			String text;
			if (rest.startsWith("rate/")) {
				text = rest.substring("rate/".length());
				if (text.indexOf('/') >= 0) {
					response.sendError(HttpServletResponse.SC_BAD_REQUEST);
					return;
				}
			} else {
				text = readText(request);
			}
			Long rate = parseRate(text);
			if (rate == null) {
				response.sendError(HttpServletResponse.SC_BAD_REQUEST);
				return;
			}
			store.setBytesPerSecond(rate.longValue());
			writeText(response, Long.toString(store.getBytesPerSecond()));
			return;
		}
		if (rest.indexOf('/') >= 0) {
			response.sendError(HttpServletResponse.SC_BAD_REQUEST);
			return;
		}
		if (!CDSAuth.isPresUser(request)) {
			response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
			return;
		}
		try {
			if (!store.write(rest, request.getInputStream())) {
				response.sendError(HttpServletResponse.SC_BAD_REQUEST);
				return;
			}
		} catch (IOException e) {
			Trace.trace(Trace.ERROR, "Photobooth upload failed", e);
			response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
			return;
		}
		response.setStatus(HttpServletResponse.SC_NO_CONTENT);
	}

	private static boolean admin(HttpServletRequest request, HttpServletResponse response) throws IOException {
		if (!CDSAuth.isPresAdmin(request)) {
			response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
			return false;
		}
		return true;
	}

	/** The path after {@code /photobooth}, decoded, without a trailing slash. Null if the encoding is bad. */
	private static String relative(HttpServletRequest request) {
		String path = request.getPathInfo();
		if (path == null || path.equals("/")) {
			return "";
		}
		if (path.startsWith("/")) {
			path = path.substring(1);
		}
		if (path.endsWith("/")) {
			path = path.substring(0, path.length() - 1);
		}
		try {
			return java.net.URLDecoder.decode(path, StandardCharsets.UTF_8);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	private static String readText(HttpServletRequest request) throws IOException {
		ByteArrayOutputStream buf = new ByteArrayOutputStream();
		byte[] b = new byte[128];
		int n;
		InputStream in = request.getInputStream();
		while ((n = in.read(b)) != -1) {
			if (buf.size() + n > TEXT_LIMIT) {
				return null;
			}
			buf.write(b, 0, n);
		}
		return buf.toString(StandardCharsets.UTF_8).trim();
	}

	/** A non-negative byte rate. {@code 0} and {@code unlimited} mean no limit. */
	static Long parseRate(String text) {
		if (text == null) {
			return null;
		}
		String trimmed = text.trim();
		if (trimmed.equalsIgnoreCase("unlimited")) {
			return Long.valueOf(0L);
		}
		if (trimmed.isEmpty()) {
			return null;
		}
		for (int i = 0; i < trimmed.length(); i++) {
			char ch = trimmed.charAt(i);
			if (ch < '0' || ch > '9') {
				return null;
			}
		}
		try {
			return Long.valueOf(trimmed);
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private static void writeOverview(HttpServletResponse response, PhotoboothStore store) throws IOException {
		response.setCharacterEncoding("UTF-8");
		response.setHeader("Cache-Control", "no-cache");
		response.setContentType("application/json");
		PrintWriter pw = response.getWriter();
		JSONEncoder en = new JSONEncoder(pw);
		en.open();
		en.encode("session", store.session());
		en.encode("rate", store.getBytesPerSecond());
		en.openChildArray("sessions");
		for (String name : store.sessions()) {
			en.encodeValue(name);
		}
		en.closeArray();
		en.close();
		pw.flush();
	}

	private static void writeFiles(HttpServletResponse response, PhotoboothStore store, String session)
			throws IOException {
		List<StoredFile> files = store.files(session);
		if (files == null) {
			response.sendError(HttpServletResponse.SC_NOT_FOUND);
			return;
		}
		response.setCharacterEncoding("UTF-8");
		response.setHeader("Cache-Control", "no-cache");
		response.setContentType("application/json");
		PrintWriter pw = response.getWriter();
		JSONEncoder en = new JSONEncoder(pw);
		en.openArray();
		for (StoredFile file : files) {
			en.open();
			en.encode("name", file.name);
			en.encode("bytes", file.bytes);
			en.close();
		}
		en.closeArray();
		pw.flush();
	}

	private static void writeText(HttpServletResponse response, String text) throws IOException {
		response.setCharacterEncoding("UTF-8");
		response.setHeader("Cache-Control", "no-cache");
		response.setContentType("text/plain");
		response.getWriter().println(text);
	}

	private static void sendFile(HttpServletResponse response, PhotoboothStore store, String session, String name)
			throws IOException {
		Path file = store.file(session, name);
		if (file == null) {
			response.sendError(HttpServletResponse.SC_NOT_FOUND);
			return;
		}
		response.setContentType(contentType(name));
		response.setHeader("Content-Disposition", "attachment; filename=\"" + file.getFileName() + "\"");
		response.setContentLengthLong(Files.size(file));
		ServletOutputStream out = response.getOutputStream();
		try (InputStream in = new BufferedInputStream(new FileInputStream(file.toFile()))) {
			byte[] buf = new byte[8192];
			int n = in.read(buf);
			while (n != -1) {
				out.write(buf, 0, n);
				n = in.read(buf);
			}
		}
	}

	private static String contentType(String name) {
		String lower = name.toLowerCase(Locale.ROOT);
		if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
			return "image/jpeg";
		}
		if (lower.endsWith(".ts")) {
			return "video/mp2t";
		}
		return "application/octet-stream";
	}
}
