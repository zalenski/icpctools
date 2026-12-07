package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class ProcessorChainTest {
    @Test
    public void processorsRunInConstructorOrder() {
        AudioFormat format = AudioFormat.DEFAULT;
        float[] block = new float[] {1f, 3f};
        ProcessorChain addThenScale = new ProcessorChain(
                new AddProcessor(format, 1f),
                new ScaleProcessor(format, 2f));
        addThenScale.process(block, 1);
        assertEquals(4f, block[0], 0f);
        assertEquals(8f, block[1], 0f);

        float[] other = new float[] {1f, 3f};
        ProcessorChain scaleThenAdd = new ProcessorChain(
                new ScaleProcessor(format, 2f),
                new AddProcessor(format, 1f));
        scaleThenAdd.process(other, 1);
        assertEquals(3f, other[0], 0f);
        assertEquals(7f, other[1], 0f);
    }

    @Test
    public void processingIsInPlaceAndStopsAtFrameCount() {
        AudioFormat format = AudioFormat.DEFAULT;
        float[] block = new float[] {1f, 2f, 9f, 9f};
        Processor marker = (buffer, frames) -> {
            assertSame(block, buffer);
            assertEquals(1, frames);
        };
        ProcessorChain chain = new ProcessorChain(marker, new AddProcessor(format, 1f));
        chain.process(block, 1);
        assertEquals(2f, block[0], 0f);
        assertEquals(3f, block[1], 0f);
        assertEquals(9f, block[2], 0f);
        assertEquals(9f, block[3], 0f);
    }

    @Test
    public void emptyChainLeavesSamplesUntouched() {
        float[] block = new float[] {1f, 2f};
        new ProcessorChain().process(block, 1);
        assertEquals(1f, block[0], 0f);
        assertEquals(2f, block[1], 0f);
    }

    @Test
    public void bypassSkipsEveryProcessor() {
        AudioFormat format = AudioFormat.DEFAULT;
        float[] block = new float[] {1f, 2f};
        ProcessorChain chain = new ProcessorChain(new AddProcessor(format, 1f));
        assertFalse(chain.bypassed());
        chain.setBypassed(true);
        chain.process(block, 1);
        assertEquals(1f, block[0], 0f);
        assertEquals(2f, block[1], 0f);
        chain.setBypassed(false);
        assertFalse(chain.bypassed());
        chain.process(block, 1);
        assertEquals(2f, block[0], 0f);
        assertEquals(3f, block[1], 0f);
        assertFalse(new ProcessorChain().bypassed());
    }

    @Test
    public void rejectsNullProcessors() {
        assertThrows(IllegalArgumentException.class, () -> {
            new ProcessorChain((Processor[]) null);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            new ProcessorChain((Processor) null);
        });
    }
}
