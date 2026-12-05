package audiolab;

import java.util.Arrays;

final class AddProcessor implements Processor {
    private final int channels;
    private final float addend;

    AddProcessor(AudioFormat format, float addend) {
        this.channels = format.channels();
        this.addend = addend;
    }

    @Override
    public void process(float[] buffer, int frames) {
        int samples = frames * channels;
        for (int i = 0; i < samples; i++) {
            buffer[i] += addend;
        }
    }
}

final class ScaleProcessor implements Processor {
    private final int channels;
    private final float gain;

    ScaleProcessor(AudioFormat format, float gain) {
        this.channels = format.channels();
        this.gain = gain;
    }

    @Override
    public void process(float[] buffer, int frames) {
        int samples = frames * channels;
        for (int i = 0; i < samples; i++) {
            buffer[i] *= gain;
        }
    }
}

/** Records the frame count of each block and checks that the runner reuses its buffer. */
final class BlockLog implements Processor {
    private final float[] block;
    private final int[] frameCounts;
    private int calls;

    BlockLog(float[] block, int maxCalls) {
        this.block = block;
        this.frameCounts = new int[maxCalls];
    }

    @Override
    public void process(float[] buffer, int frames) {
        if (buffer != block) {
            throw new AssertionError("expected the runner block");
        }
        if (calls >= frameCounts.length) {
            throw new AssertionError("too many blocks");
        }
        frameCounts[calls] = frames;
        calls++;
    }

    int calls() {
        return calls;
    }

    int framesAt(int call) {
        return frameCounts[call];
    }
}

final class CapturingSink implements AudioSink {
    private final AudioFormat format;
    private final float[] captured;
    private int framesWritten;

    CapturingSink(AudioFormat format, int capacityFrames) {
        if (format == null || capacityFrames < 0) {
            throw new IllegalArgumentException("format and capacity are required");
        }
        this.format = format;
        this.captured = new float[format.sampleCount(capacityFrames)];
    }

    @Override
    public AudioFormat format() {
        return format;
    }

    @Override
    public void write(float[] buffer, int frames) {
        if (frames < 0) {
            throw new IllegalArgumentException("frames");
        }
        int samples = frames * format.channels();
        int offset = framesWritten * format.channels();
        if (offset + samples > captured.length) {
            throw new IllegalStateException("capture buffer is full");
        }
        System.arraycopy(buffer, 0, captured, offset, samples);
        framesWritten += frames;
    }

    int framesWritten() {
        return framesWritten;
    }

    float sample(int frame, int channel) {
        return captured[frame * format.channels() + channel];
    }
}

final class ScriptedSource implements AudioSource {
    private final AudioFormat format;
    private final float[] data;
    private int framePos;

    ScriptedSource(AudioFormat format, float[] interleaved) {
        if (format == null || interleaved == null) {
            throw new IllegalArgumentException("format and samples are required");
        }
        if ((interleaved.length % format.channels()) != 0) {
            throw new IllegalArgumentException("sample count must be a multiple of the channel count");
        }
        this.format = format;
        this.data = interleaved.clone();
    }

    static ScriptedSource constant(AudioFormat format, int frames, float value) {
        float[] data = new float[format.sampleCount(frames)];
        Arrays.fill(data, value);
        return new ScriptedSource(format, data);
    }

    @Override
    public AudioFormat format() {
        return format;
    }

    @Override
    public int read(float[] buffer) {
        int capacity = format.framesIn(buffer);
        int total = data.length / format.channels();
        if (framePos >= total) {
            return -1;
        }
        int frames = total - framePos;
        if (frames > capacity) {
            frames = capacity;
        }
        int channels = format.channels();
        System.arraycopy(data, framePos * channels, buffer, 0, frames * channels);
        framePos += frames;
        return frames;
    }
}
