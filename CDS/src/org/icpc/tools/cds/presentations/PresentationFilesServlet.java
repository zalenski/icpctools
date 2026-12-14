package org.icpc.tools.cds.presentations;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Base64;
import java.util.Comparator;
import java.util.Enumeration;

import jakarta.servlet.ServletException;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@WebServlet(urlPatterns = "/presentation/*")
public class PresentationFilesServlet extends HttpServlet {
	private static final long serialVersionUID = 1L;

	@Override
	protected void doHead(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
		File folder = PresentationFilesHelper.getFile(request.getPathInfo());
		if (folder != null && folder.isDirectory()) {
			sendDirectory(folder, request, response);
		} else {
			super.doHead(request, response);
		}
	}

	@Override
	protected void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
		String path = request.getPathInfo();
		if (path == null || !path.startsWith("/")) {
			response.sendError(HttpServletResponse.SC_NOT_FOUND);
			return;
		}

		File f = PresentationFilesHelper.getFile(path);
		if (f == null || !f.exists()) {
			response.sendError(HttpServletResponse.SC_NOT_FOUND);
			return;
		}

		if (f.isDirectory()) {
			sendDirectory(f, request, response);
			return;
		}

		sendFile(f, request, response);
	}

	static void sendDirectory(File folder, HttpServletRequest request, HttpServletResponse response)
			throws ServletException, IOException {
		File[] files = folder.listFiles();
		if (files == null) {
			response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
			return;
		}
		Arrays.sort(files, Comparator.comparing(File::getName));
		String etag = directoryETag(files);
		response.setHeader("ETag", etag);
		response.setHeader("Cache-Control", "private, no-cache");
		response.setHeader("Vary", "Authorization, Cookie");
		if (matchesETag(request, etag)) {
			response.setStatus(HttpServletResponse.SC_NOT_MODIFIED);
			return;
		}
		if ("HEAD".equals(request.getMethod())) {
			return;
		}
		request.setAttribute("folder", folder.getName());
		request.setAttribute("files", files);
		request.getRequestDispatcher("/WEB-INF/jsps/directory.jsp").forward(request, response);
	}

	private static String directoryETag(File[] files) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			for (File file : files) {
				digest.update(file.getName().getBytes(StandardCharsets.UTF_8));
				digest.update((byte) 0);
			}
			// The weak tag tracks entry names in the listing.
			return "W/\"" + Base64.getUrlEncoder().withoutPadding().encodeToString(digest.digest()) + "\"";
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 is unavailable", e);
		}
	}

	private static boolean matchesETag(HttpServletRequest request, String etag) {
		Enumeration<String> headers = request.getHeaders("If-None-Match");
		while (headers != null && headers.hasMoreElements()) {
			for (String tag : headers.nextElement().split(",")) {
				tag = tag.trim();
				if (tag.startsWith("W/")) {
					tag = tag.substring(2);
				}
				if (tag.equals("*") || tag.equals(etag.substring(2))) {
					return true;
				}
			}
		}
		return false;
	}

	public static void sendFile(File f, HttpServletRequest request, HttpServletResponse response) throws IOException {
		long lastModified = f.lastModified() / 1000 * 1000;
		try {
			long ifModifiedSince = request.getDateHeader("If-Modified-Since");
			if (ifModifiedSince != -1 && ifModifiedSince >= lastModified) {
				response.setStatus(HttpServletResponse.SC_NOT_MODIFIED);
				return;
			}
		} catch (Exception e) {
			// ignore, send anyway
		}

		response.setContentType("text/plain");
		response.setContentLength((int) f.length());
		response.setDateHeader("Last-Modified", lastModified);

		ServletOutputStream out = response.getOutputStream();
		BufferedInputStream bin = new BufferedInputStream(new FileInputStream(f));
		byte[] b = new byte[1024 * 8];
		int n = bin.read(b);
		while (n != -1) {
			out.write(b, 0, n);
			n = bin.read(b);
		}

		bin.close();
	}
}
