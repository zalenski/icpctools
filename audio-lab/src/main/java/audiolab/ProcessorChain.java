package audiolab;

/**
 * Runs processors in constructor order on the same block.
 * The processor list is fixed at construction, so {@link #process(float[], int)} does not allocate.
 * An empty chain leaves the block unchanged.
 */
public final class ProcessorChain implements Processor {
    private final Processor[] processors;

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

    @Override
    public void process(float[] buffer, int frames) {
        if (buffer == null) {
            throw new IllegalArgumentException("buffer");
        }
        if (frames < 0) {
            throw new IllegalArgumentException("frames");
        }
        for (int i = 0; i < processors.length; i++) {
            processors[i].process(buffer, frames);
        }
    }
}
