package audiolab;

/**
 * 4-point cubic Hermite (Catmull-Rom).
 * {@link VinylWowFlutter} and {@link SlewedDelay} both read fractional delays with this,
 * so a fractional speaker offset does not use a two-tap average.
 * At {@code t == 0} the result is {@code y1} itself.
 */
final class Hermite {
    private Hermite() {
    }

    static float interpolate(float y0, float y1, float y2, float y3, double t) {
        if (t == 0.0) {
            return y1;
        }
        double t2 = t * t;
        double t3 = t2 * t;
        double h00 = (2.0 * t3) - (3.0 * t2) + 1.0;
        double h10 = t3 - (2.0 * t2) + t;
        double h01 = (-2.0 * t3) + (3.0 * t2);
        double h11 = t3 - t2;
        double m1 = 0.5 * (y2 - y0);
        double m2 = 0.5 * (y3 - y1);
        return (float) ((h00 * y1) + (h10 * m1) + (h01 * y2) + (h11 * m2));
    }
}
