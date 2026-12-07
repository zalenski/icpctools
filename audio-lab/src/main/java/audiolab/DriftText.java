package audiolab;

/**
 * One line of clock drift and buffer fill for the player window.
 */
public final class DriftText {
    private DriftText() {
    }

    public static String line(
            double mainPpm,
            double mainFillMillis,
            boolean right,
            double rightPpm,
            double rightFillMillis) {
        String text = "Clock: " + side(mainPpm, mainFillMillis);
        if (right) {
            text = text + "   right: " + side(rightPpm, rightFillMillis);
        }
        return text;
    }

    static String side(double ppm, double fillMillis) {
        if (!Double.isFinite(ppm) && !Double.isFinite(fillMillis)) {
            return "measuring";
        }
        String fill = "—";
        if (Double.isFinite(fillMillis)) {
            fill = Long.toString(Math.round(fillMillis)) + " ms";
        }
        if (!Double.isFinite(ppm)) {
            return "measuring, " + fill;
        }
        long rounded = Math.round(ppm);
        String number = Long.toString(rounded);
        if (rounded > 0L) {
            number = "+" + number;
        }
        return number + " ppm, " + fill;
    }
}
