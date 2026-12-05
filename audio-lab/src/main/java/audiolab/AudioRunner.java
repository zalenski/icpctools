package audiolab;

/**
 * Pulls audio until the source ends: read a block, run the chain, write the block.
 * Pass a reusable buffer. {@link #run(float[])} does not allocate.
 * A read of zero frames is ignored so a source can yield nothing without ending.
 * Any negative read other than {@code -1} is a broken source.
 */
public final class AudioRunner {
    private final AudioSource source;
    private final Processor chain;
    private final AudioSink sink;

    public AudioRunner(AudioSource source, Processor chain, AudioSink sink) {
        if (source == null) {
            throw new IllegalArgumentException("source");
        }
        if (chain == null) {
            throw new IllegalArgumentException("chain");
        }
        if (sink == null) {
            throw new IllegalArgumentException("sink");
        }
        AudioFormat sourceFormat = source.format();
        AudioFormat sinkFormat = sink.format();
        if (sourceFormat == null || sinkFormat == null || !sourceFormat.equals(sinkFormat)) {
            throw new IllegalArgumentException("source and sink formats must match");
        }
        this.source = source;
        this.chain = chain;
        this.sink = sink;
    }

    /**
     * Runs until {@link AudioSource#read(float[])} returns {@code -1}.
     *
     * @return the number of frames written to the sink
     */
    public long run(float[] buffer) {
        int channels = source.format().channels();
        if (buffer == null || buffer.length == 0 || (buffer.length % channels) != 0) {
            throw new IllegalArgumentException("buffer length must be a positive multiple of the channel count");
        }
        int maxFrames = buffer.length / channels;
        long totalFrames = 0L;
        while (true) {
            int frames = source.read(buffer);
            if (frames == -1) {
                return totalFrames;
            }
            if (frames < 0 || frames > maxFrames) {
                throw new IllegalArgumentException("invalid frame count: " + frames);
            }
            if (frames > 0) {
                chain.process(buffer, frames);
                sink.write(buffer, frames);
                totalFrames += frames;
            }
        }
    }
}
