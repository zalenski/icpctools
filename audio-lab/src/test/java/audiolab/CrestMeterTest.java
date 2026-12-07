package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class CrestMeterTest {
    @Test
    public void aConstantIsZeroDecibelsAndASineIsThree() {
        AudioFormat format = new AudioFormat(48_000, 1);
        CrestMeter meter = new CrestMeter(format);
        assertEquals("Crest: —", CrestMeter.text(meter.crestDb()));
        float[] constant = new float[format.sampleRate()];
        for (int i = 0; i < constant.length; i++) {
            constant[i] = 0.5f;
        }
        meter.process(constant, constant.length);
        assertEquals(0.0, meter.crestDb(), 0.05);
        assertEquals("Crest: 0.0 dB", CrestMeter.text(meter.crestDb()));

        CrestMeter sineMeter = new CrestMeter(format);
        float[] sine = new float[format.sampleRate()];
        for (int i = 0; i < sine.length; i++) {
            sine[i] = (float) Math.sin((2.0 * Math.PI * 1_000.0 * i) / format.sampleRate());
        }
        sineMeter.process(sine, sine.length);
        assertEquals(20.0 * Math.log10(Math.sqrt(2.0)), sineMeter.crestDb(), 0.05);
        assertTrue(CrestMeter.text(sineMeter.crestDb()).startsWith("Crest: 3."));
    }

    @Test
    public void silenceIsZeroAndBadArgumentsFail() {
        AudioFormat format = new AudioFormat(8_000, 1);
        CrestMeter meter = new CrestMeter(format);
        float[] silence = new float[format.sampleRate()];
        meter.process(silence, silence.length);
        assertEquals(0.0, meter.crestDb(), 0.0);
        assertThrows(IllegalArgumentException.class, () -> {
            new CrestMeter(null);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            meter.process(null, 1);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            meter.process(new float[1], -1);
        });
    }
}
