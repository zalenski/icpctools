package audiolab;

/**
 * In-place radix-2 FFT. Twiddles are allocated in the constructor.
 * {@link #forward(double[], double[])} does not allocate.
 */
final class Fft {
    private final int size;
    private final int[] reverse;
    private final double[] cos;
    private final double[] sin;

    Fft(int size) {
        if (size < 2 || (size & (size - 1)) != 0) {
            throw new IllegalArgumentException("size must be a power of two");
        }
        this.size = size;
        this.reverse = new int[size];
        int bits = Integer.numberOfTrailingZeros(size);
        for (int i = 0; i < size; i++) {
            reverse[i] = Integer.reverse(i) >>> (32 - bits);
        }
        this.cos = new double[size / 2];
        this.sin = new double[size / 2];
        for (int k = 0; k < size / 2; k++) {
            double angle = -2.0 * Math.PI * k / size;
            cos[k] = Math.cos(angle);
            sin[k] = Math.sin(angle);
        }
    }

    void forward(double[] real, double[] imag) {
        if (real == null || imag == null || real.length < size || imag.length < size) {
            throw new IllegalArgumentException("fft buffers");
        }
        for (int i = 0; i < size; i++) {
            int j = reverse[i];
            if (j > i) {
                double swap = real[i];
                real[i] = real[j];
                real[j] = swap;
                swap = imag[i];
                imag[i] = imag[j];
                imag[j] = swap;
            }
        }
        int len = 2;
        while (len <= size) {
            int half = len / 2;
            int step = size / len;
            for (int i = 0; i < size; i += len) {
                for (int j = 0; j < half; j++) {
                    double wr = cos[j * step];
                    double wi = sin[j * step];
                    int even = i + j;
                    int odd = even + half;
                    double tr = (wr * real[odd]) - (wi * imag[odd]);
                    double ti = (wr * imag[odd]) + (wi * real[odd]);
                    real[odd] = real[even] - tr;
                    imag[odd] = imag[even] - ti;
                    real[even] = real[even] + tr;
                    imag[even] = imag[even] + ti;
                }
            }
            len *= 2;
        }
    }
}
