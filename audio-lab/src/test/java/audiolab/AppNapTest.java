package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.jna.Pointer;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class AppNapTest {
    @Test
    public void theOptionsAreUserInitiatedAndLatencyCritical() {
        assertEquals(0x00FFFFFFL, AppNap.USER_INITIATED);
        assertEquals(0xFF00000000L, AppNap.LATENCY_CRITICAL);
        assertEquals(AppNap.USER_INITIATED | AppNap.LATENCY_CRITICAL, AppNap.OPTIONS);
    }

    @Test
    public void otherSystemsLogOnceAndDoNothing() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        AppNap nap = AppNap.begin(new PrintStream(bytes, true, StandardCharsets.UTF_8));
        if (AppNap.macOs()) {
            assertTrue(bytes.toString(StandardCharsets.UTF_8).contains("App Nap"));
        } else {
            assertEquals("App Nap disable skipped: not macOS\n", bytes.toString(StandardCharsets.UTF_8));
        }
        nap.end();
        nap.end();
    }

    @Test
    public void aFailureIsLoggedOnceAndEndIsHarmless() {
        PrintStream log = log();
        AppNap nap = AppNap.begin(log, () -> {
            throw new IllegalStateException("missing objc");
        });
        assertEquals("App Nap disable failed: missing objc\n", text());
        nap.end();
        nap.end();
        AppNap missing = AppNap.begin(log, () -> {
            return null;
        });
        assertTrue(text().contains("App Nap disable failed: no activity token"));
        missing.end();
    }

    @Test
    public void theTokenIsEndedOnce() {
        AtomicInteger ends = new AtomicInteger();
        AppNap nap = AppNap.begin(log(), () -> {
            return () -> {
                ends.incrementAndGet();
            };
        });
        assertEquals("App Nap disabled\n", text());
        nap.end();
        nap.end();
        assertEquals(1, ends.get());
    }

    @Test
    public void aNullJnaPointerIsNotDereferenced() {
        assertNull(MacActivities.pointer(null));
        assertNull(MacActivities.pointer(Pointer.NULL));
        assertNull(MacActivities.pointer("text"));
        Pointer live = new Pointer(1L);
        assertSame(live, MacActivities.pointer(live));
    }

    @Test
    public void rejectsAMissingLog() {
        assertThrows(IllegalArgumentException.class, () -> {
            AppNap.begin(null);
        });
        assertThrows(IllegalArgumentException.class, () -> {
            AppNap.begin(null, () -> null);
        });
    }

    private PrintStream log() {
        return new PrintStream(buffer, true, StandardCharsets.UTF_8);
    }

    private String text() {
        return buffer.toString(StandardCharsets.UTF_8);
    }

    private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
}
