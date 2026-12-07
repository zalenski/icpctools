package audiolab;

import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Line;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.TargetDataLine;

/**
 * Picks a mixer by name without opening a line.
 * A null or empty name means the platform default (a null {@link Mixer.Info}).
 * Only mixers that support the requested direction are considered: playback is a
 * {@link SourceDataLine}, capture is a {@link TargetDataLine}. macOS lists AirPods
 * twice under one name, once for each direction.
 * An exact name wins. When several mixers of that direction still match, the first one is used.
 * Otherwise a single case-insensitive substring match is used.
 */
public final class MixerSelector {
    public enum Direction {
        PLAYBACK,
        CAPTURE
    }

    /**
     * Whether a mixer can play or capture. Tests supply this so they never open a device.
     */
    public interface LineSupport {
        boolean supports(Mixer.Info mixer, Direction direction);
    }

    private MixerSelector() {
    }

    /**
     * Java Sound's own line list. Playback counts {@link SourceDataLine}s from
     * {@link Mixer#getSourceLineInfo()}. Capture counts {@link TargetDataLine}s from
     * {@link Mixer#getTargetLineInfo()}.
     */
    public static LineSupport javaSound() {
        return (mixer, direction) -> {
            return lineCount(mixer, direction) > 0;
        };
    }

    public static int playbackLineCount(Mixer.Info mixer) {
        return lineCount(mixer, Direction.PLAYBACK);
    }

    public static Mixer.Info find(Mixer.Info[] mixers, String name, Direction direction, LineSupport support) {
        if (mixers == null) {
            throw new IllegalArgumentException("mixers");
        }
        if (direction == null || support == null) {
            throw new IllegalArgumentException("direction");
        }
        if (name == null || name.isEmpty()) {
            return null;
        }
        Mixer.Info exact = null;
        Mixer.Info partial = null;
        int partialCount = 0;
        for (int i = 0; i < mixers.length; i++) {
            Mixer.Info mixer = mixers[i];
            if (mixer == null || mixer.getName() == null) {
                continue;
            }
            if (!support.supports(mixer, direction)) {
                continue;
            }
            String mixerName = mixer.getName();
            if (mixerName.equalsIgnoreCase(name)) {
                if (exact == null) {
                    exact = mixer;
                }
            } else if (containsIgnoreCase(mixerName, name)) {
                if (partialCount == 0) {
                    partial = mixer;
                }
                partialCount++;
            }
        }
        if (exact != null) {
            return exact;
        }
        if (partialCount == 1) {
            return partial;
        }
        if (partialCount > 1) {
            throw new IllegalArgumentException("mixer name is ambiguous: " + name);
        }
        throw new IllegalArgumentException("no mixer named " + name);
    }

    private static int lineCount(Mixer.Info info, Direction direction) {
        if (info == null || direction == null) {
            return 0;
        }
        Mixer mixer = AudioSystem.getMixer(info);
        Line.Info[] lines;
        Class<?> wanted;
        if (direction == Direction.PLAYBACK) {
            lines = mixer.getSourceLineInfo();
            wanted = SourceDataLine.class;
        } else {
            lines = mixer.getTargetLineInfo();
            wanted = TargetDataLine.class;
        }
        if (lines == null) {
            return 0;
        }
        int count = 0;
        for (int i = 0; i < lines.length; i++) {
            if (lines[i] != null && lines[i].getLineClass() != null && wanted.isAssignableFrom(lines[i].getLineClass())) {
                count++;
            }
        }
        return count;
    }

    private static boolean containsIgnoreCase(String text, String query) {
        int limit = text.length() - query.length();
        if (limit < 0) {
            return false;
        }
        for (int i = 0; i <= limit; i++) {
            if (text.regionMatches(true, i, query, 0, query.length())) {
                return true;
            }
        }
        return false;
    }
}
