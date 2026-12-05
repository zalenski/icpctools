package audiolab;

import javax.sound.sampled.Mixer;

/**
 * Picks a mixer by name without opening it.
 * A null or empty name means the platform default (a null {@link Mixer.Info}).
 * An exact name wins. Otherwise a single case-insensitive substring match is used.
 */
public final class MixerSelector {
    private MixerSelector() {
    }

    public static Mixer.Info find(Mixer.Info[] mixers, String name) {
        if (mixers == null) {
            throw new IllegalArgumentException("mixers");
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
            String mixerName = mixer.getName();
            if (mixerName.equalsIgnoreCase(name)) {
                if (exact != null) {
                    throw new IllegalArgumentException("more than one mixer named " + name);
                }
                exact = mixer;
            } else if (containsIgnoreCase(mixerName, name)) {
                partial = mixer;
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
