package org.icpc.tools.presentation.contest.internal.presentations.photobooth;

/**
 * The webcam stream published while this presentation owns the camera. It is the same kind of
 * stream the team machines already send for the CDS to pull: H.264 in an HTTP MPEG-TS on
 * {@link #PORT}. Audio is left off so a camera or test pattern without an audio device still plays.
 * The preview is the {@code display} duplicate, so the callback surface still receives full
 * frames. A clip adds a second x264 transcode, written to a file for the recorded interval.
 */
public final class PhotoboothStream {
	/**
	 * HTTP MPEG-TS preview stream. It is meant to interoperate with streaming done outside this
	 * presentation (for example the existing stream started from Ansible), so this port has to
	 * match the port that stream actually uses. Handing the camera and the port from one to the
	 * other (releasing the lock, stopping, and starting the other stream) is not implemented yet.
	 */
	public static final int PORT = 8554;

	private PhotoboothStream() {
	}

	public static String sout(String clipPath) {
		String http = "transcode{venc=x264{keyint=15},vcodec=h264,vb=0,scale=0,fps=30}:http{mux=ts,dst=:" + PORT
				+ "}";
		if (clipPath == null || clipPath.isEmpty()) {
			return "#duplicate{dst=display,dst='" + http + "'}";
		}
		// TODO consider single encoding (one encoder for the HTTP stream and the clip; the stream keyint would then decide where a clip can start)
		String file = "transcode{venc=x264{keyint=15},vcodec=h264,vb=0,scale=0,fps=30}:std{access=file,mux=ts,dst="
				+ quoteSout(clipPath) + "}";
		return "#duplicate{dst=display,dst='" + http + "',dst='" + file + "'}";
	}

	/**
	 * Quote a path for {@code dst=""}. The file chain is inside single quotes and VLC parses it
	 * again, so {@code \} and {@code "} are escaped for both passes and nothing else is.
	 */
	private static String quoteSout(String path) {
		StringBuilder quoted = new StringBuilder(path.length() + 2);
		quoted.append('"');
		for (int i = 0; i < path.length(); i++) {
			char ch = path.charAt(i);
			if (ch == '\\') {
				quoted.append("\\\\\\\\");
			} else if (ch == '"') {
				quoted.append("\\\\\"");
			} else {
				quoted.append(ch);
			}
		}
		quoted.append('"');
		return quoted.toString();
	}

	public static String[] options(String clipPath) {
		return new String[] { ":sout=" + sout(clipPath), ":sout-keep", ":no-audio" };
	}

	public static boolean repeats(String mrl) {
		if (mrl == null) {
			return false;
		}
		String lower = mrl.toLowerCase();
		if (lower.startsWith("file:")) {
			return true;
		}
		return lower.endsWith(".mp4") || lower.endsWith(".ts") || lower.endsWith(".mkv") || lower.endsWith(".mov");
	}

	public static String defaultMrl() {
		String os = System.getProperty("os.name", "").toLowerCase();
		if (os.contains("win")) {
			return "dshow://";
		}
		if (os.contains("mac")) {
			return "avcapture://";
		}
		return "v4l2:///dev/video0";
	}
}
