package org.icpc.tools.presentation.contest.internal.presentations.photobooth;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import org.icpc.tools.presentation.contest.internal.presentations.photobooth.PhotoboothCountdown.Kind;

/**
 * Property strings sent from Presentation Admin. One string is one command.
 * <p>
 * {@code photo} and {@code clip} take an optional timestamp. With no timestamp the countdown
 * starts immediately. A timestamp is the capture instant (epoch milliseconds, epoch seconds, or
 * an ISO-8601 time). {@code preview:on} and {@code preview:off} control idle preview drawing.
 * {@code source:} replaces the capture MRL. {@code dir:} is the local save directory.
 * {@code lock:} is the camera lock file.
 */
public final class PhotoboothProperties {
	public enum Action {
		IGNORED, CAPTURE, PREVIEW, SOURCE, DIRECTORY, LOCK
	}

	public static final class Parsed {
		public final Action action;
		public final Kind kind;
		public final Long captureAtMs;
		public final Boolean preview;
		public final String text;

		private Parsed(Action action, Kind kind, Long captureAtMs, Boolean preview, String text) {
			this.action = action;
			this.kind = kind;
			this.captureAtMs = captureAtMs;
			this.preview = preview;
			this.text = text;
		}

		static Parsed ignored() {
			return new Parsed(Action.IGNORED, null, null, null, null);
		}

		static Parsed capture(Kind kind, Long captureAtMs) {
			return new Parsed(Action.CAPTURE, kind, captureAtMs, null, null);
		}

		static Parsed preview(boolean on) {
			return new Parsed(Action.PREVIEW, null, null, Boolean.valueOf(on), null);
		}

		static Parsed text(Action action, String text) {
			return new Parsed(action, null, null, null, text);
		}
	}

	private PhotoboothProperties() {
	}

	public static Parsed parse(String value) {
		if (value == null) {
			return Parsed.ignored();
		}
		String text = value.trim();
		if (text.isEmpty()) {
			return Parsed.ignored();
		}
		String lower = text.toLowerCase();
		if (lower.equals("photo") || lower.equals("clip")) {
			Kind kind = lower.equals("photo") ? Kind.PHOTO : Kind.CLIP;
			return Parsed.capture(kind, null);
		}
		if (lower.startsWith("photo:") || lower.startsWith("clip:")) {
			Kind kind = lower.startsWith("photo:") ? Kind.PHOTO : Kind.CLIP;
			String rest = text.substring(text.indexOf(':') + 1).trim();
			if (rest.isEmpty()) {
				return Parsed.capture(kind, null);
			}
			Long stamp = timestamp(rest);
			if (stamp == null) {
				return Parsed.ignored();
			}
			return Parsed.capture(kind, stamp);
		}
		if (lower.startsWith("preview:")) {
			String rest = lower.substring("preview:".length()).trim();
			if (rest.equals("on") || rest.equals("true")) {
				return Parsed.preview(true);
			}
			if (rest.equals("off") || rest.equals("false")) {
				return Parsed.preview(false);
			}
			return Parsed.ignored();
		}
		if (lower.startsWith("source:")) {
			String rest = text.substring("source:".length()).trim();
			if (rest.isEmpty()) {
				return Parsed.ignored();
			}
			return Parsed.text(Action.SOURCE, rest);
		}
		if (lower.startsWith("dir:")) {
			String rest = text.substring("dir:".length()).trim();
			if (rest.isEmpty()) {
				return Parsed.ignored();
			}
			return Parsed.text(Action.DIRECTORY, rest);
		}
		if (lower.startsWith("lock:")) {
			String rest = text.substring("lock:".length()).trim();
			if (rest.isEmpty()) {
				return Parsed.ignored();
			}
			return Parsed.text(Action.LOCK, rest);
		}
		return Parsed.ignored();
	}

	/**
	 * Epoch milliseconds, epoch seconds (fewer than 11 digits), or an ISO-8601 instant. A local
	 * date-time with no zone is read as UTC.
	 */
	static Long timestamp(String text) {
		boolean numeric = true;
		boolean digit = false;
		for (int i = 0; i < text.length(); i++) {
			char ch = text.charAt(i);
			if (ch == '-' && i == 0) {
				continue;
			}
			if (ch < '0' || ch > '9') {
				numeric = false;
				break;
			}
			digit = true;
		}
		if (numeric && digit) {
			try {
				long value = Long.parseLong(text);
				if (Math.abs(value) < 10_000_000_000L) {
					return Long.valueOf(value * 1000L);
				}
				return Long.valueOf(value);
			} catch (NumberFormatException e) {
				return null;
			}
		}
		try {
			return Long.valueOf(Instant.parse(text).toEpochMilli());
		} catch (DateTimeException e) {
			try {
				return Long.valueOf(LocalDateTime.parse(text).toInstant(ZoneOffset.UTC).toEpochMilli());
			} catch (DateTimeException e2) {
				return null;
			}
		}
	}
}
