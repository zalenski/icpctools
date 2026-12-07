package audiolab;

import java.util.ArrayList;
import java.util.List;

import javax.sound.sampled.Mixer;

/**
 * Java Sound playback devices for the player window. BlackHole is left out so the
 * processed signal cannot be written back into the loopback.
 */
public final class PlaybackDevices {
    public static final String BLACKHOLE_2CH = "BlackHole 2ch";

    /**
     * How many playback lines a mixer advertises. The player passes Java Sound's source-line count.
     */
    public interface PlaybackLines {
        int playbackLineCount(Mixer.Info mixer);
    }

    private PlaybackDevices() {
    }

    /**
     * The current system output, which becomes the Java playback device.
     * BlackHole is rejected so the window is not opened into a feedback loop.
     */
    public static String requireSpeakers(String currentOutput) {
        if (currentOutput == null || currentOutput.isBlank()) {
            throw new IllegalStateException("no current system output");
        }
        String name = currentOutput.trim();
        if (ListenDemo.isBlackHole(name)) {
            throw new IllegalStateException(
                    "system output is BlackHole. Choose the speakers in System Settings, then start the player again.");
        }
        return name;
    }

    public static List<String> playbackNames(Mixer.Info[] mixers, PlaybackLines lines) {
        if (mixers == null || lines == null) {
            throw new IllegalArgumentException("mixers");
        }
        List<String> names = new ArrayList<>();
        for (int i = 0; i < mixers.length; i++) {
            Mixer.Info mixer = mixers[i];
            if (mixer == null || mixer.getName() == null || mixer.getName().isEmpty()) {
                continue;
            }
            if (ListenDemo.isBlackHole(mixer.getName())) {
                continue;
            }
            if (lines.playbackLineCount(mixer) <= 0) {
                continue;
            }
            if (names.contains(mixer.getName())) {
                continue;
            }
            names.add(mixer.getName());
        }
        return List.copyOf(names);
    }

    /**
     * Picks the Java playback device for the current system output.
     * An exact name wins. A repeated exact name uses the first. Otherwise one case-insensitive substring match is used.
     */
    public static String choose(String systemOutput, List<String> playback) {
        String wanted = requireSpeakers(systemOutput);
        if (playback == null) {
            throw new IllegalArgumentException("playback");
        }
        String exact = null;
        String partial = null;
        int partialCount = 0;
        for (int i = 0; i < playback.size(); i++) {
            String name = playback.get(i);
            if (name == null || name.isEmpty() || ListenDemo.isBlackHole(name)) {
                continue;
            }
            if (name.equalsIgnoreCase(wanted)) {
                if (exact == null) {
                    exact = name;
                }
            } else if (contains(name, wanted) || contains(wanted, name)) {
                partial = name;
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
            throw new IllegalArgumentException("playback device is ambiguous: " + wanted);
        }
        throw new IllegalArgumentException("no playback device matching " + wanted);
    }

    private static boolean contains(String text, String query) {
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
