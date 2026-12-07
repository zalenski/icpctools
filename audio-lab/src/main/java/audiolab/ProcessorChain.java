package audiolab;

/**
 * Runs processors in constructor order on the same block.
 * The processor list is fixed at construction, so {@link #process(float[], int)} does not allocate.
 * An empty chain leaves the block unchanged.
 * {@link #setBypassed(boolean)} skips every processor, so the block stays as it arrived.
 * That flag is safe to change while {@link #process(float[], int)} runs.
 */
public final class ProcessorChain implements Processor {
    private final Processor[] processors;
    private volatile boolean bypassed;

    public ProcessorChain(Processor... processors) {
        if (processors == null) {
            throw new IllegalArgumentException("processors");
        }
        for (int i = 0; i < processors.length; i++) {
            if (processors[i] == null) {
                throw new IllegalArgumentException("processor " + i + " is null");
            }
        }
        this.processors = processors.clone();
    }

    public void setBypassed(boolean bypassed) {
        this.bypassed = bypassed;
    }

    public boolean bypassed() {
        return bypassed;
    }

    @Override
    public void process(float[] buffer, int frames) {
        if (buffer == null) {
            throw new IllegalArgumentException("buffer");
        }
        if (frames < 0) {
            throw new IllegalArgumentException("frames");
        }
        if (bypassed) {
            return;
        }
        for (int i = 0; i < processors.length; i++) {
            processors[i].process(buffer, frames);
        }
    }
}
