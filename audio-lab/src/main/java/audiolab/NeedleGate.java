package audiolab;

/**
 * Tonearm in front of the vinyl chain.
 * With the needle up, the block is silence and the chain does not run, so hiss, crackle,
 * and the other effects stay quiet. Dropping the needle lets {@code chain} process the block.
 * {@link #setDown(boolean)} is safe to call while {@link #process(float[], int)} runs.
 * {@code process} does not allocate.
 */
public final class NeedleGate implements Processor {
    private final AudioFormat format;
    private final Processor chain;
    private volatile boolean down;

    public NeedleGate(AudioFormat format, Processor chain) {
        if (format == null) {
            throw new IllegalArgumentException("format");
        }
        if (chain == null) {
            throw new IllegalArgumentException("chain");
        }
        this.format = format;
        this.chain = chain;
    }

    public void setDown(boolean down) {
        this.down = down;
    }

    public boolean down() {
        return down;
    }

    @Override
    public void process(float[] buffer, int frames) {
        if (buffer == null) {
            throw new IllegalArgumentException("buffer");
        }
        if (frames < 0) {
            throw new IllegalArgumentException("frames");
        }
        int channels = format.channels();
        long samples = (long) frames * (long) channels;
        if (samples > buffer.length) {
            throw new IllegalArgumentException("frames do not fit in the buffer");
        }
        if (!down) {
            int count = (int) samples;
            for (int i = 0; i < count; i++) {
                buffer[i] = 0f;
            }
            return;
        }
        chain.process(buffer, frames);
    }
}
