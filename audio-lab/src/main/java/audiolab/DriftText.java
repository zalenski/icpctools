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
            double mainTargetMillis,
            long mainUnderruns,
            boolean right,
            double rightPpm,
            double rightFillMillis,
            double rightTargetMillis,
            long rightUnderruns,
            long captureFull,
            long captureGap) {
        String text = "Clock: " + side(mainPpm, mainFillMillis, mainTargetMillis, mainUnderruns);
        text = text + ", capture full " + captureFull + ", capture gap " + captureGap;
        if (right) {
            text = text + "   right: " + side(rightPpm, rightFillMillis, rightTargetMillis, rightUnderruns);
        }
        return text;
    }

    static String side(double ppm, double fillMillis, double targetMillis, long underruns) {
        if (!Double.isFinite(ppm) && !Double.isFinite(fillMillis)) {
            return "measuring";
        }
        String fill = "—";
        if (Double.isFinite(fillMillis)) {
            fill = Long.toString(Math.round(fillMillis)) + " ms";
        }
        String head;
        if (!Double.isFinite(ppm)) {
            head = "measuring, " + fill;
        } else {
            long rounded = Math.round(ppm);
            String number = Long.toString(rounded);
            if (rounded > 0L) {
                number = "+" + number;
            }
            head = number + " ppm, " + fill;
        }
        String target = "—";
        if (Double.isFinite(targetMillis)) {
            target = Long.toString(Math.round(targetMillis)) + " ms";
        }
        return head + ", target " + target + ", underruns " + underruns;
    }
}
