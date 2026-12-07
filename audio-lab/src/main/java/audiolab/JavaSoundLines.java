package audiolab;

import javax.sound.sampled.AudioSystem;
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
}
