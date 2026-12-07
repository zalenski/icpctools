package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class VuMeterTest {
    @Test
    public void aReferenceSineReadsZeroVuAndChannelsStayApart() {
        AudioFormat format = new AudioFormat(48_000, 2);
        int frames = 4800;
        float[] block = new float[frames * 2];
        double leftAmp = VuMeter.REFERENCE_AMPLITUDE * Math.sqrt(2.0);
        double rightAmp = 0.1;
        for (int i = 0; i < frames; i++) {
            block[i * 2] = (float) (leftAmp * Math.sin((2.0 * Math.PI * 1_000.0 * i) / format.sampleRate()));
            block[(i * 2) + 1] = (float) rightAmp;
        }
        float[] copy = block.clone();
        VuMeter meter = new VuMeter(format);
        meter.process(block, frames);
        assertEquals(copy[0], block[0], 0f);
        assertEquals(copy[copy.length - 1], block[block.length - 1], 0f);
        double leftVu = (20.0 * Math.log10(meter.rms(0))) - VuNeedle.REFERENCE_DBFS;
        assertEquals(0.0, leftVu, 0.05);
        assertEquals(1.0, VuMeter.deflection(meter.rms(0)), 0.01);
        assertEquals(rightAmp, meter.rms(1), 1.0e-4);
        assertFalse(VuMeter.peakLed(meter.rms(0), meter.peak(0)));
        assertTrue(VuMeter.peakLed(meter.rms(0), VuMeter.CLIP_PEAK));
        float hot = (float) (VuMeter.REFERENCE_AMPLITUDE * Math.pow(10.0, VuMeter.PEAK_LED_VU / 20.0));
        assertTrue(VuMeter.peakLed(hot, 0.2f));
        assertFalse(VuMeter.peakLed(hot * 0.5f, 0.2f));
    }

    @Test
    public void twelveDecibelsOfVolumeMovesTheNeedleByAboutOne() {
        assertEquals(0.9, VuMeter.VU_VOLUME_COMPENSATION, 0.0);
        assertEquals(1.0, VuMeter.compensationGain(1.0), 1.0e-12);
        double volume = Math.pow(10.0, -12.0 / 20.0);
        double residualDb = 20.0 * Math.log10(volume * VuMeter.compensationGain(volume));
        assertEquals(-1.2, residualDb, 0.02);
        assertEquals(0.0, VuMeter.compensationGain(0.0), 0.0);
        assertEquals(0.0, VuMeter.compensationGain(VolumeCompensation.MIN_VOLUME / 2.0), 0.0);
        assertEquals(0.0, VuMeter.compensationGain(Double.NaN), 0.0);
        assertEquals(0.0, VuMeter.compensationGain(-0.1), 0.0);
        assertTrue(VuMeter.compensationGain(VolumeCompensation.MIN_VOLUME) > 1.0);

        AudioFormat format = new AudioFormat(8_000, 1);
        VolumeCompensation levels = new VolumeCompensation(format, new ProcessorChain(), volume, 0.0);
        levels.snapVolume(volume);
        VuMeter meter = new VuMeter(format, levels);
        float[] block = new float[format.sampleRate()];
        for (int i = 0; i < block.length; i++) {
            block[i] = 0.25f;
        }
        float[] copy = block.clone();
        meter.process(block, block.length);
        assertEquals(copy[0], block[0], 0f);
        double expected = 0.25 * VuMeter.compensationGain(volume);
        assertEquals(expected, meter.rms(0), 1.0e-4);
        assertEquals(expected, meter.peak(0), 1.0e-4);

        levels.snapVolume(0.0);
        meter.process(block, block.length);
        assertEquals(0.25f, block[0], 0f);
        assertEquals(0f, meter.rms(0), 0f);
        assertEquals(0f, meter.peak(0), 0f);
    }

    @Test
    public void monoFeedsBothNeedles() {
        AudioFormat format = new AudioFormat(8_000, 1);
        float[] block = new float[format.sampleRate()];
        for (int i = 0; i < block.length; i++) {
            block[i] = 0.25f;
        }
        VuMeter meter = new VuMeter(format);
        meter.process(block, block.length);
        assertEquals(0.25f, meter.rms(0), 1.0e-5f);
        assertEquals(0.25f, meter.rms(1), 1.0e-5f);
        assertEquals(0.25f, meter.peak(0), 0f);
    }

    @Test
    public void rejectsBadArguments() {
        assertThrows(IllegalArgumentException.class, () -> {
            new VuMeter(null);
        });
        VuMeter meter = new VuMeter(AudioFormat.DEFAULT);
        assertThrows(IllegalArgumentException.class, () -> {
            meter.process(null, 1);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            meter.process(new float[2], -1);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            meter.process(new float[2], 2);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            meter.rms(2);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            VuPanel.paintFace(null, 10, 10, 0.0, 0.0, false, false);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            VuPanel.heightForWidth(1);
        });
    }

    @Test
    public void thePanelGrowsWithWidthAndKeepsEachFace() {
        int narrow = VuPanel.heightForWidth(480);
        int wide = VuPanel.heightForWidth(800);
        int huge = VuPanel.heightForWidth(1600);
        assertTrue(wide > narrow);
        assertTrue(huge >= wide);
        assertTrue(huge <= 280);
        double narrowRatio = 480.0 / narrow;
        double wideRatio = 800.0 / wide;
        assertEquals(narrowRatio, wideRatio, 0.35);
        assertEquals(0.03, VuPanel.EDGE_INSET_FRACTION, 0.0);
        assertEquals((int) Math.round(960 * 0.03), VuPanel.edgeInset(960));
    }
}
