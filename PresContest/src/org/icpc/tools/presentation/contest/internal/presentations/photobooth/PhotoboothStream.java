package org.icpc.tools.presentation.contest.internal.presentations.photobooth;

import java.nio.file.Path;

/**
 * The webcam stream published while this presentation owns the camera. It is the same kind of
 * stream the team machines already send for the CDS to pull: H.264 in an HTTP MPEG-TS on port
 * 8080. Audio is left off so a camera or test pattern without an audio device still plays.
 * The preview is the {@code display} duplicate, so the callback surface still receives full
 * frames. A clip adds a second x264 transcode, written to a file for the recorded interval.
 */
public final class PhotoboothStream {
	public static final int PORT = 8080;

	private PhotoboothStream() {
	}

	public static String sout(String clipPath) {
		String http = "transcode{venc=x264{keyint=15},vcodec=h264,vb=0,scale=0,fps=30}:http{mux=ts,dst=:" + PORT
				+ "}";
		if (clipPath == null || clipPath.isEmpty()) {
			return "#duplicate{dst=display,dst='" + http + "'}";
		}
		if (clipPath.indexOf('\'') >= 0 || clipPath.indexOf('{') >= 0 || clipPath.indexOf('}') >= 0) {
			throw new IllegalArgumentException("Clip path cannot contain quotes or braces");
		}
		// TODO consider single encoding (one encoder for the HTTP stream and the clip; the stream keyint would then decide where a clip can start)
		String file = "transcode{venc=x264{keyint=15},vcodec=h264,vb=0,scale=0,fps=30}:std{access=file,mux=ts,dst="
				+ clipPath + "}";
		return "#duplicate{dst=display,dst='" + http + "',dst='" + file + "'}";
	}

	public static String[] options(String clipPath) {
		return new String[] { ":sout=" + sout(clipPath), ":sout-keep", ":no-audio" };
	}

	/** A path VLC's stream-output parser can take literally. */
	public static boolean soutSafe(String path) {
		if (path == null || path.isEmpty()) {
			return false;
		}
		for (int i = 0; i < path.length(); i++) {
			char ch = path.charAt(i);
			if (ch <= ' ' || ch == '\'' || ch == '"' || ch == '{' || ch == '}' || ch == '\\' || ch == ',') {
				return false;
			}
		}
		return true;
	}

	/**
	 * Where VLC should write the clip. The caller's path is used when it is safe. Otherwise the
	 * file is written under the temp directory and moved into place after the recording stops.
	 */
	public static Path recordingPath(Path target, long epochMs) {
		if (target != null && soutSafe(target.toString())) {
			return target;
		}
		Path temp = Path.of(System.getProperty("java.io.tmpdir"), "photobooth-" + epochMs + ".ts");
		if (soutSafe(temp.toString())) {
			return temp;
		}
		return Path.of("/tmp", "photobooth-" + epochMs + ".ts");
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
