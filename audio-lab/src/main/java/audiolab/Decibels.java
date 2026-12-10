package audiolab;

import java.util.Locale;

/**
 * Decibel scale shared by every fader that is shown in dB.
 * Slider position {@code 0} is −∞. Its linear factor is exactly {@code 0}.
 * Positions {@code 1} through {@link #STEPS} use a mixing-desk taper up to the fader's
 * own maximum. {@code 0} dB sits on its own step, so a default of unity stays exact.
 * <p>
 * −∞ is stored as {@link Double#NEGATIVE_INFINITY}. {@link #format(double)} and
 * {@link #parse(String)} are the text form of a saved setting, so that value round-trips.
 * Parse also accepts {@code -inf}, {@code −∞}, and {@code off}.
 */
public final class Decibels {
    /** Slider ticks from the −∞ detent to the fader's maximum. */
    public static final int STEPS = 1000;
    /** Bottom of the finite scale, in dB. The next step down is −∞. */
    public static final double FLOOR_DB = -60.0;

    private static final String INFINITY_TEXT = "−∞ dB";

    private Decibels() {
    }

    /**
     * Decibels for a slider tick. {@code maximumDb} is the top of that fader, such as {@code 0} or {@code +12}.
     * Tick {@code 0} is −∞. Tick {@link #STEPS} is {@code maximumDb}.
     */
    public static double sliderToDb(int position, double maximumDb) {
        checkMaximum(maximumDb);
        if (position <= 0) {
            return Double.NEGATIVE_INFINITY;
        }
        if (position >= STEPS) {
            return maximumDb;
        }
        return finiteDb(position, maximumDb);
    }

    /** Slider tick whose level is nearest {@code db}. −∞ is tick {@code 0}. */
    public static int dbToSlider(double db, double maximumDb) {
        checkMaximum(maximumDb);
        if (Double.isNaN(db) || db == Double.POSITIVE_INFINITY) {
            throw new IllegalArgumentException("dB");
        }
        if (db == Double.NEGATIVE_INFINITY) {
            return 0;
        }
        int best = 0;
        double bestDistance = Double.POSITIVE_INFINITY;
        for (int position = 0; position <= STEPS; position++) {
            double candidate = sliderToDb(position, maximumDb);
            double distance = Math.abs(candidate - db);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = position;
            }
        }
        return best;
    }

    /** Linear amplitude. {@code 0} dB is {@code 1}. −∞ is exactly {@code 0}. */
    public static double toFactor(double db) {
        if (Double.isNaN(db) || db == Double.POSITIVE_INFINITY) {
            throw new IllegalArgumentException("dB");
        }
        if (db == Double.NEGATIVE_INFINITY) {
            return 0.0;
        }
        return Math.pow(10.0, db / 20.0);
    }

    /** Inverse of {@link #toFactor(double)}. A factor of {@code 0} is −∞. */
    public static double fromFactor(double factor) {
        if (Double.isNaN(factor) || factor < 0.0 || factor == Double.POSITIVE_INFINITY) {
            throw new IllegalArgumentException("factor");
        }
        if (factor == 0.0) {
            return Double.NEGATIVE_INFINITY;
        }
        return 20.0 * Math.log10(factor);
    }

    /** Readout. −∞ is {@code −∞ dB}. Other levels use one decimal place. */
    public static String format(double db) {
        if (Double.isNaN(db) || db == Double.POSITIVE_INFINITY) {
            throw new IllegalArgumentException("dB");
        }
        if (db == Double.NEGATIVE_INFINITY) {
            return INFINITY_TEXT;
        }
        double shown = Math.round(db * 10.0) / 10.0;
        if (shown == 0.0) {
            return "0.0 dB";
        }
        if (shown > 0.0) {
            return String.format(Locale.US, "+%.1f dB", Double.valueOf(shown));
        }
        return String.format(Locale.US, "%.1f dB", Double.valueOf(shown));
    }

    /**
     * Parses a readout or a typed level.
     * Accepts a number, an optional {@code dB} suffix, {@code -inf}, {@code −∞}, and {@code off}.
     */
    public static double parse(String text) {
        if (text == null) {
            throw new IllegalArgumentException("dB");
        }
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("dB");
        }
        String lower = trimmed.toLowerCase(Locale.US);
        if (lower.endsWith("db")) {
            lower = lower.substring(0, lower.length() - 2).trim();
        }
        if (isInfinity(lower)) {
            return Double.NEGATIVE_INFINITY;
        }
        String numeric = lower;
        if (numeric.startsWith("−")) {
            numeric = "-" + numeric.substring(1);
        }
        double value;
        try {
            value = Double.parseDouble(numeric);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("dB");
        }
        if (Double.isNaN(value) || value == Double.POSITIVE_INFINITY) {
            throw new IllegalArgumentException("dB");
        }
        return value;
    }

    /**
     * Mixing-desk taper above the −∞ detent. Position {@link #STEPS} is {@code maximumDb}.
     * Position {@code 1} is {@link #FLOOR_DB}. Measured from the top of the travel:
     * <ul>
     * <li>15% (1000→850): {@code maximumDb} down to 0, when the maximum is above 0.
     *     When the maximum is already 0, this piece has no length and 0 dB stays at the top.</li>
     * <li>25% (850→600, or 1000→750 when the maximum is 0): 0 to −10</li>
     * <li>25%: −10 to −20</li>
     * <li>20% (25% when the maximum is 0): −20 to −40</li>
     * <li>the rest, about 15%: −40 to −60</li>
     * </ul>
     * The next tick, position 0, is −∞. Fine steps sit around 0 to −20; the scale
     * compresses on the way down to about −60.
     */
    private static double finiteDb(int position, double maximumDb) {
        if (maximumDb <= 0.0) {
            if (position >= 750) {
                return along(position, 750, STEPS, -10.0, 0.0);
            }
            if (position >= 500) {
                return along(position, 500, 750, -20.0, -10.0);
            }
            if (position >= 250) {
                return along(position, 250, 500, -40.0, -20.0);
            }
            return along(position, 1, 250, FLOOR_DB, -40.0);
        }
        if (position >= 850) {
            return along(position, 850, STEPS, 0.0, maximumDb);
        }
        if (position >= 600) {
            return along(position, 600, 850, -10.0, 0.0);
        }
        if (position >= 350) {
            return along(position, 350, 600, -20.0, -10.0);
        }
        if (position >= 150) {
            return along(position, 150, 350, -40.0, -20.0);
        }
        return along(position, 1, 150, FLOOR_DB, -40.0);
    }

    private static double along(int position, int lowPosition, int highPosition, double lowDb, double highDb) {
        if (position <= lowPosition || highPosition == lowPosition) {
            return lowDb;
        }
        if (position >= highPosition) {
            return highDb;
        }
        double span = highPosition - lowPosition;
        double t = (position - lowPosition) / span;
        return lowDb + ((highDb - lowDb) * t);
    }

    private static boolean isInfinity(String text) {
        if (text.equals("off")) {
            return true;
        }
        if (text.equals("-inf") || text.equals("−inf")) {
            return true;
        }
        if (text.equals("-infinity") || text.equals("−infinity")) {
            return true;
        }
        if (text.equals("-∞") || text.equals("−∞")) {
            return true;
        }
        return false;
    }

    private static void checkMaximum(double maximumDb) {
        if (!Double.isFinite(maximumDb) || maximumDb < 0.0) {
            throw new IllegalArgumentException("maximum");
        }
    }
}
