package audiolab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(5)
public class ListenDemoTest {
    @Test
    public void defaultsPlayAShortTone() {
        ListenDemo.Options options = ListenDemo.parse(new String[0]);
        assertFalse(options.list);
        assertFalse(options.input);
        assertEquals(3.0, options.seconds, 0.0);
        assertEquals(440.0, options.hz, 0.0);
        assertEquals(0.2f, options.amplitude, 0f);
        assertEquals(48_000, options.sampleRate);
        assertEquals(2, options.channels);
        assertEquals(1024, options.bufferFrames);
        assertEquals(PcmEncoding.S16LE, options.encoding);
        assertNull(options.outputName);
        assertNull(options.inputName);
        assertFalse(options.vinylEq);
        assertEquals(VinylFrequencyResponse.DEFAULT_LOW_CUT_HZ, options.vinylLowHz, 0.0);
        assertEquals(VinylFrequencyResponse.DEFAULT_HIGH_CUT_HZ, options.vinylHighHz, 0.0);
        assertFalse(options.vinylBass);
        assertEquals(VinylMonoBass.DEFAULT_CROSSOVER_HZ, options.vinylCrossoverHz, 0.0);
        assertEquals(VinylMonoBass.DEFAULT_CROSSTALK_DB, options.vinylCrosstalkDb, 0.0);
        assertFalse(options.vinylSat);
        assertEquals(VinylSaturation.DEFAULT_DRIVE, options.vinylDrive, 0.0);
        assertEquals(VinylSaturation.DEFAULT_MIX, options.vinylMix, 0.0);
        assertEquals(VinylSaturation.DEFAULT_SIDE, options.vinylSide, 0.0);
        assertFalse(options.vinylNoise);
        assertFalse(options.vinylScratch);
        assertEquals(VinylSurfaceNoise.DEFAULT_HISS, options.vinylHiss, 0.0);
        assertEquals(VinylSurfaceNoise.DEFAULT_CRACKLE, options.vinylCrackle, 0.0);
        assertEquals(VinylSurfaceNoise.DEFAULT_CRACKLE_RATE, options.vinylCrackleRate, 0.0);
        assertEquals(VinylSurfaceNoise.DEFAULT_SEED, options.vinylSeed);
        assertFalse(options.vinylWow);
        assertEquals(VinylWowFlutter.DEFAULT_WOW_PERCENT, options.vinylWowDepth, 0.0);
        assertEquals(VinylWowFlutter.DEFAULT_FLUTTER_PERCENT, options.vinylFlutterDepth, 0.0);
        assertFalse(options.feedback);
        assertNull(options.leftTarget);
        assertNull(options.rightTarget);
        assertEquals(0.0, options.leftDelayMs, 0.0);
        assertEquals(0.0, options.rightDelayMs, 0.0);
        assertFalse(options.splitMono);
        assertFalse(options.webRtc);
        assertEquals(WebRtcHelper.DEFAULT_ADDR, options.webRtcAddr);
    }

    @Test
    public void webRtcIsOffUnlessAsked() {
        ListenDemo.Options options = ListenDemo.parse(new String[] {"--webrtc", "--webrtc-addr", "127.0.0.1:9000"});
        assertTrue(options.webRtc);
        assertEquals("127.0.0.1:9000", options.webRtcAddr);
        assertThrows(IllegalArgumentException.class, () -> {
            ListenDemo.parse(new String[] {"--webrtc", "--rate", "44100"});
        });
        assertThrows(IllegalArgumentException.class, () -> {
            ListenDemo.parse(new String[] {"--webrtc-addr=127.0.0.1:9"});
        });
        assertThrows(IllegalArgumentException.class, () -> {
            ListenDemo.parse(new String[] {"--webrtc", "--channels", "6"});
        });
    }

    @Test
    public void flagsOverrideTheDefaults() {
        ListenDemo.Options options = ListenDemo.parse(new String[] {
                "--input",
                "--seconds", "5",
                "--hz=880",
                "--amplitude", "0.1",
                "--rate", "44100",
                "--channels=1",
                "--buffer-frames", "512",
                "--encoding", "s32le",
                "--output=MacBook Pro Speakers",
                "--input-name", "Mic",
                "--vinyl-eq",
                "--vinyl-low", "40",
                "--vinyl-high=9000",
                "--vinyl-bass",
                "--vinyl-crossover", "120",
                "--vinyl-crosstalk=-18",
                "--vinyl-sat",
                "--vinyl-drive", "1.2",
                "--vinyl-mix=0.5",
                "--vinyl-side", "0.7",
                "--vinyl-noise",
                "--vinyl-hiss", "0.02",
                "--vinyl-crackle=0.2",
                "--vinyl-crackle-rate", "18",
                "--vinyl-scratch",
                "--vinyl-seed", "-5",
                "--vinyl-wow",
                "--vinyl-wow-depth", "0.3",
                "--vinyl-flutter-depth=0.12",
                "--feedback"
        });
        assertTrue(options.input);
        assertEquals(5.0, options.seconds, 0.0);
        assertEquals(880.0, options.hz, 0.0);
        assertEquals(0.1f, options.amplitude, 0f);
        assertEquals(44_100, options.sampleRate);
        assertEquals(1, options.channels);
        assertEquals(512, options.bufferFrames);
        assertEquals(PcmEncoding.S32LE, options.encoding);
        assertEquals("MacBook Pro Speakers", options.outputName);
        assertEquals("Mic", options.inputName);
        assertTrue(options.vinylEq);
        assertEquals(40.0, options.vinylLowHz, 0.0);
        assertEquals(9_000.0, options.vinylHighHz, 0.0);
        assertTrue(options.vinylBass);
        assertEquals(120.0, options.vinylCrossoverHz, 0.0);
        assertEquals(-18.0, options.vinylCrosstalkDb, 0.0);
        assertTrue(options.vinylSat);
        assertEquals(1.2, options.vinylDrive, 0.0);
        assertEquals(0.5, options.vinylMix, 0.0);
        assertEquals(0.7, options.vinylSide, 0.0);
        assertTrue(options.vinylNoise);
        assertTrue(options.vinylScratch);
        assertEquals(0.02, options.vinylHiss, 0.0);
        assertEquals(0.2, options.vinylCrackle, 0.0);
        assertEquals(18.0, options.vinylCrackleRate, 0.0);
        assertEquals(-5L, options.vinylSeed);
        assertTrue(options.vinylWow);
        assertEquals(0.3, options.vinylWowDepth, 0.0);
        assertEquals(0.12, options.vinylFlutterDepth, 0.0);
        assertTrue(options.feedback);
    }

    @Test
    public void listDoesNotRequireADevice() {
        ListenDemo.Options options = ListenDemo.parse(new String[] {"--list"});
        assertTrue(options.list);
    }

    @Test
    public void rejectsUnknownFlagsAndMissingValues() {
        assertThrows(IllegalArgumentException.class, () -> {
            ListenDemo.parse(new String[] {"--nope"});
        });
        assertThrows(IllegalArgumentException.class, () -> {
            ListenDemo.parse(new String[] {"--seconds"});
        });
        assertThrows(IllegalArgumentException.class, () -> {
            ListenDemo.parse(new String[] {"--encoding", "wav"});
        });
        assertThrows(IllegalArgumentException.class, () -> {
            ListenDemo.parse(new String[] {"--buffer-frames", "0"});
        });
        assertThrows(IllegalArgumentException.class, () -> {
            ListenDemo.parse(new String[] {"--vinyl-low"});
        });
        assertThrows(IllegalArgumentException.class, () -> {
            ListenDemo.parse(new String[] {"--vinyl-high=0"});
        });
        assertThrows(IllegalArgumentException.class, () -> {
            ListenDemo.parse(new String[] {"--vinyl-crossover"});
        });
        assertThrows(IllegalArgumentException.class, () -> {
            ListenDemo.parse(new String[] {"--vinyl-crosstalk=3"});
        });
        assertThrows(IllegalArgumentException.class, () -> {
            ListenDemo.parse(new String[] {"--vinyl-drive", "-1"});
        });
        assertThrows(IllegalArgumentException.class, () -> {
            ListenDemo.parse(new String[] {"--vinyl-mix=2"});
        });
        assertThrows(IllegalArgumentException.class, () -> {
            ListenDemo.parse(new String[] {"--vinyl-side"});
        });
        assertThrows(IllegalArgumentException.class, () -> {
            ListenDemo.parse(new String[] {"--vinyl-hiss", "2"});
        });
        assertThrows(IllegalArgumentException.class, () -> {
            ListenDemo.parse(new String[] {"--vinyl-seed", "nope"});
        });
        assertThrows(IllegalArgumentException.class, () -> {
            ListenDemo.parse(new String[] {"--vinyl-wow-depth", "3"});
        });
        assertThrows(IllegalArgumentException.class, () -> {
            ListenDemo.parse(new String[] {"--vinyl-flutter-depth", "nope"});
        });
        assertThrows(IllegalArgumentException.class, () -> {
            ListenDemo.parse(new String[] {"--left-target", "only-left"});
        });
        assertThrows(IllegalArgumentException.class, () -> {
            ListenDemo.parse(new String[] {"--left-target", "L", "--right-target", "R", "--channels", "1"});
        });
        assertThrows(IllegalArgumentException.class, () -> {
            ListenDemo.parse(new String[] {"--input", "--input-name", "BlackHole 2ch", "--output", "BlackHole 2ch"});
        });
        assertThrows(IllegalArgumentException.class, () -> {
            ListenDemo.parse(new String[] {"--input", "--input-name", "Speakers", "--output", "speakers"});
        });
        assertThrows(IllegalArgumentException.class, () -> {
            ListenDemo.parse(new String[] {"--output", "BlackHole 2ch"});
        });
        assertThrows(IllegalArgumentException.class, () -> {
            ListenDemo.parse(new String[] {"--input", "--input-name=BlackHole 2ch"});
        });
    }

    @Test
    public void vinylEnablesEveryEffectAndNamesBothDevices() {
        ListenDemo.Options options = ListenDemo.parse(new String[] {
                "--input",
                "--input-name=BlackHole 2ch",
                "--output=MacBook Pro Speakers",
                "--vinyl",
                "--vinyl-drive", "1.2"
        });
        assertTrue(options.input);
        assertEquals("BlackHole 2ch", options.inputName);
        assertEquals("MacBook Pro Speakers", options.outputName);
        assertTrue(options.vinylEq);
        assertTrue(options.vinylBass);
        assertTrue(options.vinylSat);
        assertTrue(options.vinylNoise);
        assertFalse(options.vinylScratch);
        assertTrue(options.vinylWow);
        assertFalse(options.feedback);
        assertEquals(1.2, options.vinylDrive, 0.0);
    }

    @Test
    public void resolvedBlackHoleOutputIsRefused() {
        javax.sound.sampled.Mixer.Info blackHole = mixer("BlackHole 2ch");
        javax.sound.sampled.Mixer.Info speakers = mixer("MacBook Pro Speakers");
        javax.sound.sampled.Mixer.Info[] mixers = new javax.sound.sampled.Mixer.Info[] {speakers, blackHole};
        assertThrows(IllegalArgumentException.class, () -> {
            ListenDemo.checkResolved("BlackHole", "2ch", mixers, (info, direction) -> {
                return true;
            });
        });
        ListenDemo.checkResolved("BlackHole 2ch", "MacBook Pro Speakers", mixers, (info, direction) -> {
            return true;
        });
        assertThrows(IllegalArgumentException.class, () -> {
            ListenDemo.checkResolved(null, "2ch", mixers, (info, direction) -> {
                return true;
            });
        });
    }

    private static javax.sound.sampled.Mixer.Info mixer(String name) {
        return new javax.sound.sampled.Mixer.Info(name, "test", "test", "1") {
        };
    }

    @Test
    public void splitTargetsBuildTwoPwPlayCommands() {
        ListenDemo.Options options = ListenDemo.parse(new String[] {
                "--left-target", "bluez_output.AA_BB_CC_DD_EE_01.1",
                "--right-target=bluez_output.AA_BB_CC_DD_EE_02.1",
                "--left-delay-ms", "12",
                "--right-delay-ms=0",
                "--split-mono",
                "--encoding", "s32le"
        });
        assertEquals("bluez_output.AA_BB_CC_DD_EE_01.1", options.leftTarget);
        assertEquals("bluez_output.AA_BB_CC_DD_EE_02.1", options.rightTarget);
        assertEquals(12.0, options.leftDelayMs, 0.0);
        assertEquals(0.0, options.rightDelayMs, 0.0);
        assertTrue(options.splitMono);
        assertEquals(PcmEncoding.S32LE, options.encoding);
        AudioFormat mono = new AudioFormat(options.sampleRate, 1);
        assertEquals(
                java.util.List.of(
                        "pw-play", "--raw", "--format", "s32", "--rate", "48000", "--channels", "1",
                        "--target", options.leftTarget, "-"),
                AudioProcess.pwPlay(mono, options.encoding, options.leftTarget));
        assertEquals(
                java.util.List.of(
                        "pw-play", "--raw", "--format", "s32", "--rate", "48000", "--channels", "1",
                        "--target", options.rightTarget, "-"),
                AudioProcess.pwPlay(mono, options.encoding, options.rightTarget));
    }
}
