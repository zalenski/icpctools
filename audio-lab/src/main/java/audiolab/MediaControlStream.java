package audiolab;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Folds {@code media-control stream} lines into one {@link NowPlayingEvent}.
 * A {@code diff:false} payload replaces the current item.
 * A {@code diff:true} payload updates it, and a null value removes a key.
 * Times prefer the microsecond keys ({@code --micros}); those timestamps are unix time.
 * The plain {@code timestamp} key is not unix time, so it is not used.
 */
final class MediaControlStream {
    private final Map<String, Object> payload = new LinkedHashMap<>();

    NowPlayingEvent apply(String line) {
        Map<String, Object> object = JsonLine.parse(line);
        Object type = object.get("type");
        if (type != null && !"data".equals(type)) {
            return null;
        }
        Object body = object.get("payload");
        if (!(body instanceof Map)) {
            return null;
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> update = (Map<String, Object>) body;
        boolean diff = Boolean.TRUE.equals(object.get("diff"));
        if (!diff) {
            payload.clear();
        }
        for (Map.Entry<String, Object> entry : update.entrySet()) {
            String key = entry.getKey();
            if (ignored(key)) {
                continue;
            }
            if (entry.getValue() == null) {
                payload.remove(key);
            } else {
                payload.put(key, entry.getValue());
            }
        }
        return event();
    }

    private NowPlayingEvent event() {
        String bundle = text(payload, "bundleIdentifier");
        String source = bundle;
        if (source == null) {
            source = "media-control";
        }
        Double rate = number(payload, "playbackRate");
        Boolean playing = flag(payload, "playing");
        String state = "paused";
        if (playing != null) {
            if (playing.booleanValue()) {
                state = "playing";
            }
        } else if (rate != null && rate.doubleValue() > 0.0) {
            state = "playing";
        }
        return NowPlayingEvent.fromFields(
                source,
                state,
                text(payload, "title"),
                text(payload, "artist"),
                text(payload, "album"),
                seconds(payload, "durationMicros", "duration"),
                seconds(payload, "elapsedTimeMicros", "elapsedTime"),
                epochSeconds(payload),
                rate);
    }

    private static boolean ignored(String key) {
        if (key.equals("artworkData")) {
            return true;
        }
        if (key.equals("artworkDataBase64")) {
            return true;
        }
        return key.equals("artworkMimeType");
    }

    private static Double epochSeconds(Map<String, Object> payload) {
        Double micros = number(payload, "timestampEpochMicros");
        if (micros == null) {
            return null;
        }
        return Double.valueOf(micros.doubleValue() / 1_000_000.0);
    }

    private static Double seconds(Map<String, Object> payload, String microsKey, String secondsKey) {
        Double micros = number(payload, microsKey);
        if (micros != null) {
            return Double.valueOf(micros.doubleValue() / 1_000_000.0);
        }
        return number(payload, secondsKey);
    }

    private static String text(Map<String, Object> payload, String key) {
        Object value = payload.get(key);
        if (!(value instanceof String)) {
            return null;
        }
        String text = (String) value;
        if (text.isEmpty()) {
            return null;
        }
        return text;
    }

    private static Double number(Map<String, Object> payload, String key) {
        Object value = payload.get(key);
        if (!(value instanceof Double)) {
            return null;
        }
        double number = ((Double) value).doubleValue();
        if (!Double.isFinite(number)) {
            return null;
        }
        return (Double) value;
    }

    private static Boolean flag(Map<String, Object> payload, String key) {
        Object value = payload.get(key);
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        return null;
    }
}
