package audiolab;

import java.io.IOException;
import java.util.List;

import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Mixer;

/**
 * Plays a tone on the default output, or copies an input line through to an output.
 * Run from {@code audio-lab} with {@code ./gradlew run}. See the README for macOS.
 */
public final class ListenDemo {
    private ListenDemo() {
    }

    public static void main(String[] args) {
        Options options;
        try {
            options = parse(args);
        } catch (IllegalArgumentException ex) {
            System.err.println(ex.getMessage());
            System.err.println(usage());
            System.exit(1);
            return;
        }
        if (options.list) {
            listMixers();
            return;
        }
        try {
            run(options);
        } catch (IllegalStateException | IllegalArgumentException ex) {
            System.err.println(ex.getMessage());
            if (options.input) {
                System.err.println("On macOS, allow Microphone for the java process under System Settings > Privacy & Security > Microphone.");
            }
            System.exit(1);
        }
    }

    static Options parse(String[] args) {
        if (args == null) {
            throw new IllegalArgumentException("args");
        }
        boolean list = false;
        boolean input = false;
        boolean vinylEq = false;
        boolean vinylBass = false;
        boolean vinylSat = false;
        boolean vinylNoise = false;
        boolean vinylScratch = false;
        boolean vinylWow = false;
        boolean vinylAll = false;
        boolean feedback = false;
        double seconds = 3.0;
        double hz = 440.0;
        float amplitude = 0.2f;
        int sampleRate = AudioFormat.DEFAULT_SAMPLE_RATE;
        int channels = AudioFormat.DEFAULT_CHANNELS;
        int bufferFrames = 1024;
        PcmEncoding encoding = PcmEncoding.S16LE;
        String outputName = null;
        String inputName = null;
        double vinylLowHz = VinylFrequencyResponse.DEFAULT_LOW_CUT_HZ;
        double vinylHighHz = VinylFrequencyResponse.DEFAULT_HIGH_CUT_HZ;
        double vinylCrossoverHz = VinylMonoBass.DEFAULT_CROSSOVER_HZ;
        double vinylCrosstalkDb = VinylMonoBass.DEFAULT_CROSSTALK_DB;
        double vinylDrive = VinylSaturation.DEFAULT_DRIVE;
        double vinylMix = VinylSaturation.DEFAULT_MIX;
        double vinylSide = VinylSaturation.DEFAULT_SIDE;
        double vinylHiss = VinylSurfaceNoise.DEFAULT_HISS;
        double vinylCrackle = VinylSurfaceNoise.DEFAULT_CRACKLE;
        double vinylCrackleRate = VinylSurfaceNoise.DEFAULT_CRACKLE_RATE;
        long vinylSeed = VinylSurfaceNoise.DEFAULT_SEED;
        double vinylWowDepth = VinylWowFlutter.DEFAULT_WOW_PERCENT;
        double vinylFlutterDepth = VinylWowFlutter.DEFAULT_FLUTTER_PERCENT;
        String leftTarget = null;
        String rightTarget = null;
        double leftDelayMs = 0.0;
        double rightDelayMs = 0.0;
        boolean splitMono = false;
        boolean webRtc = false;
        String webRtcAddr = WebRtcHelper.DEFAULT_ADDR;
        boolean webRtcAddrSet = false;
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (arg.equals("--list")) {
                list = true;
            } else if (arg.equals("--input")) {
                input = true;
            } else if (arg.equals("--vinyl")) {
                vinylAll = true;
            } else if (arg.equals("--vinyl-eq")) {
                vinylEq = true;
            } else if (arg.equals("--vinyl-bass")) {
                vinylBass = true;
            } else if (arg.equals("--vinyl-sat")) {
                vinylSat = true;
            } else if (arg.equals("--vinyl-noise")) {
                vinylNoise = true;
            } else if (arg.equals("--vinyl-scratch")) {
                vinylScratch = true;
            } else if (arg.equals("--vinyl-wow")) {
                vinylWow = true;
            } else if (arg.equals("--feedback")) {
                feedback = true;
            } else if (arg.equals("--help")) {
                throw new IllegalArgumentException("ListenDemo");
            } else if (arg.equals("--seconds") || arg.startsWith("--seconds=")) {
                seconds = positiveDouble(valueOf(args, i, "--seconds"), "--seconds");
                if (!arg.startsWith("--seconds=")) {
                    i++;
                }
            } else if (arg.equals("--hz") || arg.startsWith("--hz=")) {
                hz = positiveDouble(valueOf(args, i, "--hz"), "--hz");
                if (!arg.startsWith("--hz=")) {
                    i++;
                }
            } else if (arg.equals("--amplitude") || arg.startsWith("--amplitude=")) {
                amplitude = parseFloat(valueOf(args, i, "--amplitude"), "--amplitude");
                if (amplitude < 0.0f) {
                    throw new IllegalArgumentException("--amplitude must be >= 0");
                }
                if (!arg.startsWith("--amplitude=")) {
                    i++;
                }
            } else if (arg.equals("--rate") || arg.startsWith("--rate=")) {
                sampleRate = positiveInt(valueOf(args, i, "--rate"), "--rate");
                if (!arg.startsWith("--rate=")) {
                    i++;
                }
            } else if (arg.equals("--channels") || arg.startsWith("--channels=")) {
                channels = positiveInt(valueOf(args, i, "--channels"), "--channels");
                if (!arg.startsWith("--channels=")) {
                    i++;
                }
            } else if (arg.equals("--buffer-frames") || arg.startsWith("--buffer-frames=")) {
                bufferFrames = positiveInt(valueOf(args, i, "--buffer-frames"), "--buffer-frames");
                if (!arg.startsWith("--buffer-frames=")) {
                    i++;
                }
            } else if (arg.equals("--encoding") || arg.startsWith("--encoding=")) {
                encoding = encoding(valueOf(args, i, "--encoding"));
                if (!arg.startsWith("--encoding=")) {
                    i++;
                }
            } else if (arg.equals("--output") || arg.startsWith("--output=")) {
                outputName = valueOf(args, i, "--output");
                if (!arg.startsWith("--output=")) {
                    i++;
                }
            } else if (arg.equals("--input-name") || arg.startsWith("--input-name=")) {
                inputName = valueOf(args, i, "--input-name");
                if (!arg.startsWith("--input-name=")) {
                    i++;
                }
            } else if (arg.equals("--vinyl-low") || arg.startsWith("--vinyl-low=")) {
                vinylLowHz = positiveDouble(valueOf(args, i, "--vinyl-low"), "--vinyl-low");
                if (!arg.startsWith("--vinyl-low=")) {
                    i++;
                }
            } else if (arg.equals("--vinyl-high") || arg.startsWith("--vinyl-high=")) {
                vinylHighHz = positiveDouble(valueOf(args, i, "--vinyl-high"), "--vinyl-high");
                if (!arg.startsWith("--vinyl-high=")) {
                    i++;
                }
            } else if (arg.equals("--vinyl-crossover") || arg.startsWith("--vinyl-crossover=")) {
                vinylCrossoverHz = positiveDouble(valueOf(args, i, "--vinyl-crossover"), "--vinyl-crossover");
                if (!arg.startsWith("--vinyl-crossover=")) {
                    i++;
                }
            } else if (arg.equals("--vinyl-crosstalk") || arg.startsWith("--vinyl-crosstalk=")) {
                vinylCrosstalkDb = decibelsAtMostZero(valueOf(args, i, "--vinyl-crosstalk"), "--vinyl-crosstalk");
                if (!arg.startsWith("--vinyl-crosstalk=")) {
                    i++;
                }
            } else if (arg.equals("--vinyl-drive") || arg.startsWith("--vinyl-drive=")) {
                vinylDrive = unitRange(valueOf(args, i, "--vinyl-drive"), "--vinyl-drive", VinylSaturation.MAX_DRIVE);
                if (!arg.startsWith("--vinyl-drive=")) {
                    i++;
                }
            } else if (arg.equals("--vinyl-mix") || arg.startsWith("--vinyl-mix=")) {
                vinylMix = unitRange(valueOf(args, i, "--vinyl-mix"), "--vinyl-mix", 1.0);
                if (!arg.startsWith("--vinyl-mix=")) {
                    i++;
                }
            } else if (arg.equals("--vinyl-side") || arg.startsWith("--vinyl-side=")) {
                vinylSide = unitRange(valueOf(args, i, "--vinyl-side"), "--vinyl-side", 1.0);
                if (!arg.startsWith("--vinyl-side=")) {
                    i++;
                }
            } else if (arg.equals("--vinyl-hiss") || arg.startsWith("--vinyl-hiss=")) {
                vinylHiss = unitRange(valueOf(args, i, "--vinyl-hiss"), "--vinyl-hiss", VinylSurfaceNoise.MAX_LEVEL);
                if (!arg.startsWith("--vinyl-hiss=")) {
                    i++;
                }
            } else if (arg.equals("--vinyl-crackle") || arg.startsWith("--vinyl-crackle=")) {
                vinylCrackle = unitRange(valueOf(args, i, "--vinyl-crackle"), "--vinyl-crackle", VinylSurfaceNoise.MAX_LEVEL);
                if (!arg.startsWith("--vinyl-crackle=")) {
                    i++;
                }
            } else if (arg.equals("--vinyl-crackle-rate") || arg.startsWith("--vinyl-crackle-rate=")) {
                vinylCrackleRate = unitRange(valueOf(args, i, "--vinyl-crackle-rate"), "--vinyl-crackle-rate", VinylSurfaceNoise.MAX_CRACKLE_RATE);
                if (!arg.startsWith("--vinyl-crackle-rate=")) {
                    i++;
                }
            } else if (arg.equals("--vinyl-seed") || arg.startsWith("--vinyl-seed=")) {
                vinylSeed = parseLong(valueOf(args, i, "--vinyl-seed"), "--vinyl-seed");
                if (!arg.startsWith("--vinyl-seed=")) {
                    i++;
                }
            } else if (arg.equals("--vinyl-wow-depth") || arg.startsWith("--vinyl-wow-depth=")) {
                vinylWowDepth = unitRange(valueOf(args, i, "--vinyl-wow-depth"), "--vinyl-wow-depth", VinylWowFlutter.MAX_PERCENT);
                if (!arg.startsWith("--vinyl-wow-depth=")) {
                    i++;
                }
            } else if (arg.equals("--vinyl-flutter-depth") || arg.startsWith("--vinyl-flutter-depth=")) {
                vinylFlutterDepth = unitRange(valueOf(args, i, "--vinyl-flutter-depth"), "--vinyl-flutter-depth", VinylWowFlutter.MAX_PERCENT);
                if (!arg.startsWith("--vinyl-flutter-depth=")) {
                    i++;
                }
            } else if (arg.equals("--left-target") || arg.startsWith("--left-target=")) {
                leftTarget = valueOf(args, i, "--left-target");
                if (!arg.startsWith("--left-target=")) {
                    i++;
                }
            } else if (arg.equals("--right-target") || arg.startsWith("--right-target=")) {
                rightTarget = valueOf(args, i, "--right-target");
                if (!arg.startsWith("--right-target=")) {
                    i++;
                }
            } else if (arg.equals("--left-delay-ms") || arg.startsWith("--left-delay-ms=")) {
                leftDelayMs = nonNegativeDouble(valueOf(args, i, "--left-delay-ms"), "--left-delay-ms");
                if (!arg.startsWith("--left-delay-ms=")) {
                    i++;
                }
            } else if (arg.equals("--right-delay-ms") || arg.startsWith("--right-delay-ms=")) {
                rightDelayMs = nonNegativeDouble(valueOf(args, i, "--right-delay-ms"), "--right-delay-ms");
                if (!arg.startsWith("--right-delay-ms=")) {
                    i++;
                }
            } else if (arg.equals("--split-mono")) {
                splitMono = true;
            } else if (arg.equals("--webrtc")) {
                webRtc = true;
            } else if (arg.equals("--webrtc-addr") || arg.startsWith("--webrtc-addr=")) {
                webRtcAddr = WebRtcHelper.checkAddr(valueOf(args, i, "--webrtc-addr"));
                webRtcAddrSet = true;
                if (!arg.startsWith("--webrtc-addr=")) {
                    i++;
                }
            } else {
                throw new IllegalArgumentException("unknown argument: " + arg);
            }
        }
        if (vinylAll) {
            vinylEq = true;
            vinylBass = true;
            vinylSat = true;
            vinylNoise = true;
            vinylWow = true;
        }
        boolean split = leftTarget != null || rightTarget != null || splitMono || leftDelayMs != 0.0 || rightDelayMs != 0.0;
        if (split) {
            if (leftTarget == null || rightTarget == null) {
                throw new IllegalArgumentException("--left-target and --right-target are both required");
            }
            if (channels != 2) {
                throw new IllegalArgumentException("speaker split needs two channels");
            }
            if (outputName != null) {
                throw new IllegalArgumentException("--output cannot be combined with --left-target");
            }
            int maxDelay = delayBudget(sampleRate);
            if (delaySamples(leftDelayMs, sampleRate) > maxDelay) {
                throw new IllegalArgumentException("--left-delay-ms is longer than 2 seconds");
            }
            if (delaySamples(rightDelayMs, sampleRate) > maxDelay) {
                throw new IllegalArgumentException("--right-delay-ms is longer than 2 seconds");
            }
        }
        if (leftTarget == null) {
            checkDevices(inputName, outputName);
        }
        if (webRtcAddrSet && !webRtc) {
            throw new IllegalArgumentException("pass --webrtc with --webrtc-addr");
        }
        if (webRtc) {
            WebRtcHelper.checkFormat(new AudioFormat(sampleRate, channels));
        }
        return new Options(
                list,
                input,
                seconds,
                hz,
                amplitude,
                sampleRate,
                channels,
                bufferFrames,
                encoding,
                outputName,
                inputName,
                vinylEq,
                vinylLowHz,
                vinylHighHz,
                vinylBass,
                vinylCrossoverHz,
                vinylCrosstalkDb,
                vinylSat,
                vinylDrive,
                vinylMix,
                vinylSide,
                vinylNoise,
                vinylHiss,
                vinylCrackle,
                vinylCrackleRate,
                vinylScratch,
                vinylSeed,
                vinylWow,
                vinylWowDepth,
                vinylFlutterDepth,
                feedback,
                leftTarget,
                rightTarget,
                leftDelayMs,
                rightDelayMs,
                splitMono,
                webRtc,
                webRtcAddr);
    }

    private static void run(Options options) {
        AudioFormat format = new AudioFormat(options.sampleRate, options.channels);
        long totalFrames = frameCount(options.seconds, options.sampleRate);
        int blockFrames = options.bufferFrames;
        if (blockFrames > 256) {
            blockFrames = 256;
        }
        float[] block = new float[format.sampleCount(blockFrames)];
        if (options.leftTarget != null) {
            runSplit(options, format, totalFrames, blockFrames, block);
            return;
        }
        guardResolvedDevices(options);
        WebRtcOutput phone = openPhone(options, format, blockFrames);
        try {
            JavaSoundSink sink = new JavaSoundSink(format, options.encoding, options.bufferFrames, options.outputName);
            try {
                AudioSource source;
                if (options.input) {
                    JavaSoundSource microphone = new JavaSoundSource(format, options.encoding, options.bufferFrames, options.inputName);
                    source = new LimitedSource(microphone, totalFrames);
                    System.out.println("Copying input to output for " + options.seconds + " s");
                } else {
                    source = new ToneSource(format, options.hz, options.amplitude, totalFrames);
                    System.out.println("Playing " + options.hz + " Hz for " + options.seconds + " s");
                }
                try {
                    ProcessorChain chain = chain(format, options);
                    watchBypass(options, chain);
                    new AudioRunner(source, chain, played(sink, phone)).run(block);
                } finally {
                    if (source instanceof LimitedSource) {
                        ((LimitedSource) source).close();
                    }
                }
            } finally {
                sink.close();
            }
        } finally {
            closePhone(phone);
        }
    }

    private static void runSplit(Options options, AudioFormat format, long totalFrames, int blockFrames, float[] block) {
        SplitSpeakerSink.ChannelMode mode = SplitSpeakerSink.ChannelMode.DUPLICATE;
        int outputChannels = 2;
        if (options.splitMono) {
            mode = SplitSpeakerSink.ChannelMode.MONO;
            outputChannels = 1;
        }
        AudioFormat outputFormat = new AudioFormat(options.sampleRate, outputChannels);
        int maxDelay = delayBudget(options.sampleRate);
        int leftDelay = delaySamples(options.leftDelayMs, options.sampleRate);
        int rightDelay = delaySamples(options.rightDelayMs, options.sampleRate);
        List<String> leftCommand = AudioProcess.pwPlay(outputFormat, options.encoding, options.leftTarget);
        List<String> rightCommand = AudioProcess.pwPlay(outputFormat, options.encoding, options.rightTarget);
        System.out.println(String.join(" ", leftCommand));
        System.out.println(String.join(" ", rightCommand));
        WebRtcOutput phone = openPhone(options, format, blockFrames);
        AudioProcess left;
        try {
            left = AudioProcess.start(leftCommand, outputFormat, options.encoding, blockFrames, AudioProcess.StderrMode.INHERIT);
        } catch (RuntimeException ex) {
            closePhone(phone);
            throw ex;
        }
        AudioProcess right;
        try {
            right = AudioProcess.start(rightCommand, outputFormat, options.encoding, blockFrames, AudioProcess.StderrMode.INHERIT);
        } catch (RuntimeException ex) {
            left.close();
            closePhone(phone);
            throw ex;
        }
        try {
            SplitSpeakerSink sink = new SplitSpeakerSink(
                    format,
                    left.sink(),
                    right.sink(),
                    mode,
                    mode,
                    leftDelay,
                    rightDelay,
                    maxDelay,
                    blockFrames,
                    SplitSpeakerSink.DEFAULT_SMOOTHING_SECONDS);
            AudioSource source;
            if (options.input) {
                JavaSoundSource microphone = new JavaSoundSource(format, options.encoding, options.bufferFrames, options.inputName);
                source = new LimitedSource(microphone, totalFrames);
                System.out.println("Copying input to " + options.leftTarget + " and " + options.rightTarget + " for " + options.seconds + " s");
            } else {
                source = new ToneSource(format, options.hz, options.amplitude, totalFrames);
                System.out.println("Playing " + options.hz + " Hz to " + options.leftTarget + " and " + options.rightTarget + " for " + options.seconds + " s");
            }
            try {
                ProcessorChain chain = chain(format, options);
                watchBypass(options, chain);
                new AudioRunner(source, chain, played(sink, phone)).run(block);
            } finally {
                if (source instanceof LimitedSource) {
                    ((LimitedSource) source).close();
                }
            }
        } finally {
            left.close();
            right.close();
            closePhone(phone);
        }
    }

    /**
     * Starts the helper before any speaker is opened. Null when {@code --webrtc} is off,
     * so the playback path is the speaker sink alone.
     */
    private static WebRtcOutput openPhone(Options options, AudioFormat format, int blockFrames) {
        if (!options.webRtc) {
            return null;
        }
        WebRtcOutput phone = WebRtcOutput.open(format, blockFrames, options.webRtcAddr);
        System.out.println("WebRTC is on. The helper prints the page address.");
        return phone;
    }

    private static AudioSink played(AudioSink speakers, WebRtcOutput phone) {
        if (phone == null) {
            return speakers;
        }
        return new WebRtcTee(speakers, phone);
    }

    private static void closePhone(WebRtcOutput phone) {
        if (phone != null) {
            phone.close();
        }
    }

    /**
     * Refuses a BlackHole output, and refuses an input that is BlackHole when no output was named.
     * The system output is BlackHole in the Mac loopback setup, so the default Java output would feed itself.
     * Also refuses the same name on both sides.
     */
    static void checkDevices(String inputName, String outputName) {
        if (inputName != null && outputName != null && inputName.equalsIgnoreCase(outputName)) {
            throw new IllegalArgumentException("input and output are the same device");
        }
        if (isBlackHole(outputName)) {
            throw new IllegalArgumentException("output must not be BlackHole");
        }
        if ((outputName == null || outputName.isEmpty()) && isBlackHole(inputName)) {
            throw new IllegalArgumentException("pass --output with the speakers; the default output must not be BlackHole");
        }
    }

    /**
     * Same rules after substring matching. A short name can still land on BlackHole.
     */
    static void checkResolved(String inputName, String outputName, Mixer.Info[] mixers, MixerSelector.LineSupport support) {
        if (mixers == null) {
            throw new IllegalArgumentException("mixers");
        }
        if (support == null) {
            throw new IllegalArgumentException("direction");
        }
        Mixer.Info in = MixerSelector.find(mixers, inputName, MixerSelector.Direction.CAPTURE, support);
        Mixer.Info out = MixerSelector.find(mixers, outputName, MixerSelector.Direction.PLAYBACK, support);
        if (out != null && isBlackHole(out.getName())) {
            throw new IllegalArgumentException("output must not be BlackHole");
        }
        if (in != null && out != null && in.getName().equalsIgnoreCase(out.getName())) {
            throw new IllegalArgumentException("input and output are the same device");
        }
    }

    static boolean isBlackHole(String name) {
        if (name == null) {
            return false;
        }
        String needle = "blackhole";
        int limit = name.length() - needle.length();
        if (limit < 0) {
            return false;
        }
        for (int i = 0; i <= limit; i++) {
            if (name.regionMatches(true, i, needle, 0, needle.length())) {
                return true;
            }
        }
        return false;
    }

    private static void guardResolvedDevices(Options options) {
        Mixer.Info[] mixers = AudioSystem.getMixerInfo();
        if (mixers.length == 0) {
            return;
        }
        if (options.outputName == null && blackHolePresent(mixers)) {
            System.err.println("BlackHole is installed. Pass --output with the speakers so playback does not follow a BlackHole system output.");
        }
        checkResolved(options.inputName, options.outputName, mixers, MixerSelector.javaSound());
    }

    private static boolean blackHolePresent(Mixer.Info[] mixers) {
        for (int i = 0; i < mixers.length; i++) {
            Mixer.Info mixer = mixers[i];
            if (mixer != null && isBlackHole(mixer.getName())) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasVinyl(Options options) {
        if (options.vinylEq) {
            return true;
        }
        if (options.vinylBass) {
            return true;
        }
        if (options.vinylSat) {
            return true;
        }
        if (options.vinylNoise) {
            return true;
        }
        return options.vinylWow;
    }

    private static void watchBypass(Options options, ProcessorChain chain) {
        if (!hasVinyl(options)) {
            return;
        }
        System.out.println("Press Enter to bypass the vinyl chain. Press Enter again to hear it.");
        Thread keys = new Thread(() -> {
            byte[] one = new byte[1];
            try {
                while (true) {
                    int n = System.in.read(one);
                    if (n < 0) {
                        return;
                    }
                    if (one[0] == '\n' || one[0] == '\r') {
                        boolean bypassed = !chain.bypassed();
                        chain.setBypassed(bypassed);
                        if (bypassed) {
                            System.out.println("bypass on");
                        } else {
                            System.out.println("bypass off");
                        }
                    }
                }
            } catch (IOException ex) {
                // The runner is finished, or the terminal closed stdin.
            }
        }, "audio-lab-bypass");
        keys.setDaemon(true);
        keys.start();
    }

    private static int delayBudget(int sampleRate) {
        long samples = (long) sampleRate * 2L;
        if (samples > SplitSpeakerSink.MAX_DELAY_SAMPLES) {
            throw new IllegalArgumentException("sample rate is too high for the delay buffer");
        }
        return (int) samples;
    }

    private static int delaySamples(double millis, int sampleRate) {
        double samples = millis * sampleRate / 1000.0;
        if (samples > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("delay is too long");
        }
        return (int) Math.round(samples);
    }

    private static ProcessorChain chain(AudioFormat format, Options options) {
        Processor[] stages = new Processor[6];
        int count = 0;
        if (options.feedback) {
            stages[count] = new FeedbackSuppressor(format);
            count++;
            System.out.println("Feedback suppressor");
        }
        if (options.vinylEq) {
            stages[count] = new VinylFrequencyResponse(format, options.vinylLowHz, options.vinylHighHz);
            count++;
            System.out.println("Vinyl frequency response " + options.vinylLowHz + " Hz to " + options.vinylHighHz + " Hz");
        }
        if (options.vinylBass) {
            stages[count] = new VinylMonoBass(format, options.vinylCrossoverHz, options.vinylCrosstalkDb);
            count++;
            System.out.println("Vinyl mono bass at " + options.vinylCrossoverHz + " Hz, crosstalk " + options.vinylCrosstalkDb + " dB");
        }
        if (options.vinylSat) {
            stages[count] = new VinylSaturation(format, options.vinylDrive, options.vinylMix, options.vinylSide);
            count++;
            System.out.println("Vinyl saturation drive " + options.vinylDrive + ", mix " + options.vinylMix + ", side " + options.vinylSide);
        }
        if (options.vinylNoise) {
            stages[count] = new VinylSurfaceNoise(
                    format,
                    options.vinylSeed,
                    options.vinylHiss,
                    options.vinylCrackle,
                    options.vinylCrackleRate,
                    options.vinylScratch,
                    VinylFrequencyResponse.DEFAULT_SMOOTHING_SECONDS);
            count++;
            String scratchNote = "";
            if (options.vinylScratch) {
                scratchNote = ", scratch on";
            }
            System.out.println("Vinyl surface noise hiss " + options.vinylHiss
                    + ", crackle " + options.vinylCrackle + " at " + options.vinylCrackleRate + " Hz"
                    + scratchNote);
        }
        if (options.vinylWow) {
            stages[count] = new VinylWowFlutter(format, options.vinylWowDepth, options.vinylFlutterDepth);
            count++;
            System.out.println("Vinyl wow " + options.vinylWowDepth + "% and flutter " + options.vinylFlutterDepth + "%");
        }
        if (count == 0) {
            return new ProcessorChain();
        }
        if (count == 1) {
            return new ProcessorChain(stages[0]);
        }
        if (count == 2) {
            return new ProcessorChain(stages[0], stages[1]);
        }
        if (count == 3) {
            return new ProcessorChain(stages[0], stages[1], stages[2]);
        }
        if (count == 4) {
            return new ProcessorChain(stages[0], stages[1], stages[2], stages[3]);
        }
        if (count == 5) {
            return new ProcessorChain(stages[0], stages[1], stages[2], stages[3], stages[4]);
        }
        return new ProcessorChain(stages[0], stages[1], stages[2], stages[3], stages[4], stages[5]);
    }

    private static void listMixers() {
        Mixer.Info[] infos = AudioSystem.getMixerInfo();
        if (infos.length == 0) {
            System.out.println("no mixers");
            return;
        }
        for (int i = 0; i < infos.length; i++) {
            Mixer.Info info = infos[i];
            Mixer mixer = AudioSystem.getMixer(info);
            int playback = mixer.getSourceLineInfo().length;
            int capture = mixer.getTargetLineInfo().length;
            System.out.println(info.getName() + "  playback=" + playback + "  capture=" + capture);
        }
    }

    private static long frameCount(double seconds, int sampleRate) {
        double frames = seconds * sampleRate;
        if (frames > Long.MAX_VALUE) {
            throw new IllegalArgumentException("duration is too long");
        }
        long total = (long) frames;
        if (total <= 0L) {
            throw new IllegalArgumentException("duration is too short");
        }
        return total;
    }

    private static String valueOf(String[] args, int index, String flag) {
        String arg = args[index];
        String prefix = flag + "=";
        if (arg.startsWith(prefix)) {
            String value = arg.substring(prefix.length());
            if (value.isEmpty()) {
                throw new IllegalArgumentException(flag + " needs a value");
            }
            return value;
        }
        if (index + 1 >= args.length) {
            throw new IllegalArgumentException(flag + " needs a value");
        }
        return args[index + 1];
    }

    private static double nonNegativeDouble(String text, String flag) {
        double value;
        try {
            value = Double.parseDouble(text);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(flag + " must be a number");
        }
        if (!Double.isFinite(value) || value < 0.0) {
            throw new IllegalArgumentException(flag + " must be >= 0");
        }
        return value;
    }

    private static double positiveDouble(String text, String flag) {
        double value;
        try {
            value = Double.parseDouble(text);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(flag + " must be a number");
        }
        if (!Double.isFinite(value) || value <= 0.0) {
            throw new IllegalArgumentException(flag + " must be positive");
        }
        return value;
    }

    private static float parseFloat(String text, String flag) {
        float value;
        try {
            value = Float.parseFloat(text);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(flag + " must be a number");
        }
        if (!Float.isFinite(value)) {
            throw new IllegalArgumentException(flag + " must be finite");
        }
        return value;
    }

    private static double decibelsAtMostZero(String text, String flag) {
        double value;
        try {
            value = Double.parseDouble(text);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(flag + " must be a number");
        }
        if (!Double.isFinite(value) || value > 0.0) {
            throw new IllegalArgumentException(flag + " must be <= 0");
        }
        return value;
    }

    private static double unitRange(String text, String flag, double max) {
        double value;
        try {
            value = Double.parseDouble(text);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(flag + " must be a number");
        }
        if (!Double.isFinite(value) || value < 0.0 || value > max) {
            throw new IllegalArgumentException(flag + " must be in [0, " + max + "]");
        }
        return value;
    }

    private static long parseLong(String text, String flag) {
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(flag + " must be an integer");
        }
    }

    private static int positiveInt(String text, String flag) {
        int value;
        try {
            value = Integer.parseInt(text);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(flag + " must be an integer");
        }
        if (value <= 0) {
            throw new IllegalArgumentException(flag + " must be positive");
        }
        return value;
    }

    private static PcmEncoding encoding(String text) {
        if (text.equalsIgnoreCase("s16le")) {
            return PcmEncoding.S16LE;
        }
        if (text.equalsIgnoreCase("s32le")) {
            return PcmEncoding.S32LE;
        }
        if (text.equalsIgnoreCase("f32le")) {
            return PcmEncoding.F32LE;
        }
        throw new IllegalArgumentException("encoding must be s16le, s32le, or f32le");
    }

    private static String usage() {
        return "Usage: ListenDemo [--list] [--input] [--seconds N] [--hz F] [--amplitude A]"
                + " [--rate R] [--channels C] [--buffer-frames N] [--encoding s16le|s32le|f32le]"
                + " [--output NAME] [--input-name NAME]"
                + " [--vinyl] [--vinyl-eq] [--vinyl-low HZ] [--vinyl-high HZ]"
                + " [--vinyl-bass] [--vinyl-crossover HZ] [--vinyl-crosstalk DB]"
                + " [--vinyl-sat] [--vinyl-drive D] [--vinyl-mix M] [--vinyl-side S]"
                + " [--vinyl-noise] [--vinyl-hiss L] [--vinyl-crackle L] [--vinyl-crackle-rate HZ]"
                + " [--vinyl-scratch] [--vinyl-seed N]"
                + " [--vinyl-wow] [--vinyl-wow-depth P] [--vinyl-flutter-depth P]"
                + " [--feedback]"
                + " [--left-target NODE] [--right-target NODE] [--left-delay-ms MS] [--right-delay-ms MS]"
                + " [--split-mono] [--webrtc] [--webrtc-addr HOST:PORT]";
    }

    static final class Options {
        final boolean list;
        final boolean input;
        final double seconds;
        final double hz;
        final float amplitude;
        final int sampleRate;
        final int channels;
        final int bufferFrames;
        final PcmEncoding encoding;
        final String outputName;
        final String inputName;
        final boolean vinylEq;
        final double vinylLowHz;
        final double vinylHighHz;
        final boolean vinylBass;
        final double vinylCrossoverHz;
        final double vinylCrosstalkDb;
        final boolean vinylSat;
        final double vinylDrive;
        final double vinylMix;
        final double vinylSide;
        final boolean vinylNoise;
        final double vinylHiss;
        final double vinylCrackle;
        final double vinylCrackleRate;
        final boolean vinylScratch;
        final long vinylSeed;
        final boolean vinylWow;
        final double vinylWowDepth;
        final double vinylFlutterDepth;
        final boolean feedback;
        final String leftTarget;
        final String rightTarget;
        final double leftDelayMs;
        final double rightDelayMs;
        final boolean splitMono;
        final boolean webRtc;
        final String webRtcAddr;

        Options(
                boolean list,
                boolean input,
                double seconds,
                double hz,
                float amplitude,
                int sampleRate,
                int channels,
                int bufferFrames,
                PcmEncoding encoding,
                String outputName,
                String inputName,
                boolean vinylEq,
                double vinylLowHz,
                double vinylHighHz,
                boolean vinylBass,
                double vinylCrossoverHz,
                double vinylCrosstalkDb,
                boolean vinylSat,
                double vinylDrive,
                double vinylMix,
                double vinylSide,
                boolean vinylNoise,
                double vinylHiss,
                double vinylCrackle,
                double vinylCrackleRate,
                boolean vinylScratch,
                long vinylSeed,
                boolean vinylWow,
                double vinylWowDepth,
                double vinylFlutterDepth,
                boolean feedback,
                String leftTarget,
                String rightTarget,
                double leftDelayMs,
                double rightDelayMs,
                boolean splitMono,
                boolean webRtc,
                String webRtcAddr) {
            this.list = list;
            this.input = input;
            this.seconds = seconds;
            this.hz = hz;
            this.amplitude = amplitude;
            this.sampleRate = sampleRate;
            this.channels = channels;
            this.bufferFrames = bufferFrames;
            this.encoding = encoding;
            this.outputName = outputName;
            this.inputName = inputName;
            this.vinylEq = vinylEq;
            this.vinylLowHz = vinylLowHz;
            this.vinylHighHz = vinylHighHz;
            this.vinylBass = vinylBass;
            this.vinylCrossoverHz = vinylCrossoverHz;
            this.vinylCrosstalkDb = vinylCrosstalkDb;
            this.vinylSat = vinylSat;
            this.vinylDrive = vinylDrive;
            this.vinylMix = vinylMix;
            this.vinylSide = vinylSide;
            this.vinylNoise = vinylNoise;
            this.vinylHiss = vinylHiss;
            this.vinylCrackle = vinylCrackle;
            this.vinylCrackleRate = vinylCrackleRate;
            this.vinylScratch = vinylScratch;
            this.vinylSeed = vinylSeed;
            this.vinylWow = vinylWow;
            this.vinylWowDepth = vinylWowDepth;
            this.vinylFlutterDepth = vinylFlutterDepth;
            this.feedback = feedback;
            this.leftTarget = leftTarget;
            this.rightTarget = rightTarget;
            this.leftDelayMs = leftDelayMs;
            this.rightDelayMs = rightDelayMs;
            this.splitMono = splitMono;
            this.webRtc = webRtc;
            this.webRtcAddr = webRtcAddr;
        }
    }

    /**
     * Stops a live source after a fixed number of frames. {@link #read} does not allocate.
     */
    private static final class LimitedSource implements AudioSource, AutoCloseable {
        private final AudioSource source;
        private long framesLeft;

        private LimitedSource(AudioSource source, long frames) {
            this.source = source;
            this.framesLeft = frames;
        }

        @Override
        public AudioFormat format() {
            return source.format();
        }

        @Override
        public int read(float[] buffer) {
            if (framesLeft <= 0L) {
                return -1;
            }
            int frames = source.read(buffer);
            if (frames < 0) {
                framesLeft = 0L;
                return -1;
            }
            if ((long) frames > framesLeft) {
                frames = (int) framesLeft;
            }
            framesLeft -= frames;
            return frames;
        }

        @Override
        public void close() {
            if (source instanceof AutoCloseable) {
                try {
                    ((AutoCloseable) source).close();
                } catch (Exception ex) {
                    throw new IllegalStateException("could not close input", ex);
                }
            }
        }
    }
}
