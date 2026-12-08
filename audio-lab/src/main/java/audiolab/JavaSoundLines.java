package audiolab;

import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.TargetDataLine;

/**
 * Opens a Java Sound line. Called once when a source or sink is constructed, not per block.
 */
final class JavaSoundLines {
    private JavaSoundLines() {
    }

    static SourceDataLine openOutput(AudioFormat format, PcmEncoding encoding, int bufferFrames, String mixerName)
            throws LineUnavailableException {
        javax.sound.sampled.AudioFormat lineFormat = JavaSoundFormats.toLineFormat(format, encoding);
        int bufferBytes = JavaSoundFormats.bufferBytes(format, encoding, bufferFrames);
        Mixer.Info mixer = MixerSelector.find(
                AudioSystem.getMixerInfo(),
                mixerName,
                MixerSelector.Direction.PLAYBACK,
                MixerSelector.javaSound());
        SourceDataLine line;
        if (mixer == null) {
            line = AudioSystem.getSourceDataLine(lineFormat);
        } else {
            line = AudioSystem.getSourceDataLine(lineFormat, mixer);
        }
        try {
            line.open(lineFormat, bufferBytes);
            line.start();
        } catch (RuntimeException | LineUnavailableException ex) {
            if (line.isOpen()) {
                line.close();
            }
            throw ex;
        }
        return line;
    }

    static TargetDataLine openInput(AudioFormat format, PcmEncoding encoding, int bufferFrames, String mixerName)
            throws LineUnavailableException {
        javax.sound.sampled.AudioFormat lineFormat = JavaSoundFormats.toLineFormat(format, encoding);
        int bufferBytes = JavaSoundFormats.bufferBytes(format, encoding, bufferFrames);
        Mixer.Info mixer = MixerSelector.find(
                AudioSystem.getMixerInfo(),
                mixerName,
                MixerSelector.Direction.CAPTURE,
                MixerSelector.javaSound());
        TargetDataLine line;
        if (mixer == null) {
            line = AudioSystem.getTargetDataLine(lineFormat);
        } else {
            line = AudioSystem.getTargetDataLine(lineFormat, mixer);
        }
        try {
            // Stay stopped. The source flushes and starts on the first read.
            line.open(lineFormat, bufferBytes);
        } catch (RuntimeException | LineUnavailableException ex) {
            if (line.isOpen()) {
                line.close();
            }
            throw ex;
        }
        return line;
    }

    /**
     * Whether {@code mixer} can capture this format. A null mixer asks the platform default.
     * This does not open a line.
     */
    static boolean captureSupported(Mixer.Info mixer, AudioFormat format, PcmEncoding encoding, int bufferFrames) {
        if (format == null || encoding == null) {
            throw new IllegalArgumentException("format and encoding are required");
        }
        DataLine.Info info = JavaSoundFormats.inputInfo(format, encoding, bufferFrames);
        if (mixer == null) {
            return AudioSystem.isLineSupported(info);
        }
        return AudioSystem.getMixer(mixer).isLineSupported(info);
    }
}
