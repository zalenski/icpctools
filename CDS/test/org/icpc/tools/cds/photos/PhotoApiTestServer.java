package org.icpc.tools.cds.photos;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.icpc.tools.contest.model.IAccount;

import com.sun.net.httpserver.HttpServer;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/** HTTP test fixture for the CDS photo servlet. */
final class PhotoApiTestServer implements AutoCloseable {
	final PhotoCatalogStore store;
	private final HttpServer server;
	Runnable beforeUpload = () -> { };

	PhotoApiTestServer(File config) throws IOException {
		store = new PhotoCatalogStore(new File(config, "present"));
		PhotoServlet servlet = new PhotoServlet() {
			@Override
			protected PhotoCatalogStore store() { return PhotoApiTestServer.this.store; }
		};
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/api/photos", exchange -> {
			byte[] body = exchange.getRequestBody().readAllBytes();
			String credentials = "Basic " + Base64.getEncoder().encodeToString("admin:password".getBytes(StandardCharsets.UTF_8));
			boolean authenticated = credentials.equals(exchange.getRequestHeaders().getFirst("Authorization"));
			IAccount account = proxy(IAccount.class, (object, method, args) -> method.getName().equals("getAccountType") ? IAccount.ADMIN : null);
			HttpSession session = proxy(HttpSession.class, (object, method, args) -> authenticated && method.getName().equals("getAttribute") ? account : null);
			HttpServletRequest request = proxy(HttpServletRequest.class, (object, method, args) -> {
				switch (method.getName()) {
					case "getMethod": return exchange.getRequestMethod();
					case "getPathInfo": return exchange.getRequestURI().getPath().substring("/api/photos".length());
					case "getSession": return session;
					case "getRemoteUser": return authenticated ? "admin" : null;
					case "getInputStream": return input(body);
					case "getParameter": {
						String query = exchange.getRequestURI().getRawQuery();
						if (query != null) {
							for (String pair : query.split("&")) {
								String[] parts = pair.split("=", 2);
								if (parts[0].equals(args[0])) {
									return parts.length == 2 ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : "";
								}
							}
						}
						return null;
					}
					default: return null;
				}
			});
			int[] status = { 200 };
			ByteArrayOutputStream bytes = new ByteArrayOutputStream();
			PrintWriter writer = new PrintWriter(new OutputStreamWriter(bytes, StandardCharsets.UTF_8));
			ServletOutputStream output = new ServletOutputStream() {
				public void write(int value) { bytes.write(value); }
				public boolean isReady() { return true; }
				public void setWriteListener(WriteListener listener) { }
			};
			HttpServletResponse response = proxy(HttpServletResponse.class, (object, method, args) -> {
				switch (method.getName()) {
					case "setStatus": case "sendError": status[0] = (int) args[0]; break;
					case "setHeader": exchange.getResponseHeaders().set((String) args[0], (String) args[1]); break;
					case "setContentLengthLong": exchange.getResponseHeaders().set("Content-Length", args[0].toString()); break;
					case "setContentType": exchange.getResponseHeaders().set("Content-Type", (String) args[0]); break;
					case "getWriter": return writer;
					case "getOutputStream": return output;
					default: break;
				}
				return null;
			});
			try {
				if (exchange.getRequestMethod().equals("PUT")) {
					beforeUpload.run();
				}
				servlet.service(request, response);
			} catch (Exception e) {
				status[0] = 500;
			}
			writer.flush();
			if (exchange.getRequestMethod().equals("HEAD") && bytes.size() != 0) {
				throw new AssertionError("HEAD wrote a response body");
			}
			boolean noBody = status[0] == 204 || exchange.getRequestMethod().equals("HEAD");
			exchange.sendResponseHeaders(status[0], noBody ? -1 : bytes.size());
			if (!noBody) {
				exchange.getResponseBody().write(bytes.toByteArray());
			}
			exchange.close();
		});
		server.start();
	}

	URI uri() { return URI.create("http://127.0.0.1:" + server.getAddress().getPort()); }
	public void close() { server.stop(0); }

	private static ServletInputStream input(byte[] bytes) {
		ByteArrayInputStream stream = new ByteArrayInputStream(bytes);
		return new ServletInputStream() {
			public int read() { return stream.read(); }
			public boolean isFinished() { return stream.available() == 0; }
			public boolean isReady() { return true; }
			public void setReadListener(ReadListener listener) { }
		};
	}

	@SuppressWarnings("unchecked")
	private static <T> T proxy(Class<T> type, java.lang.reflect.InvocationHandler handler) {
		return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type }, handler);
	}
}
