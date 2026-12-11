package audiolab;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.GraphicsEnvironment;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Mixer;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSlider;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.BorderFactory;

/**
 * Mac listening window. On start it remembers the system output, plays to that device,
 * and switches the system output to BlackHole. Closing the window, or Ctrl-C, restores it.
 * Run with {@code ./gradlew runPlayer} or {@code ant runPlayer} from {@code audio-lab}.
 */
public final class LpPlayerUi {
    /**
     * Playback line. About 85 ms at 48 kHz.
     * Bluetooth already adds its own delay, so the extra room is for underruns.
     */
    static final int OUTPUT_BUFFER_FRAMES = 4096;
    /**
     * Capture line, the same 4096 frames as playback. About 85 ms at 48 kHz.
     * A read still takes one processing block, so the extra room only holds samples when a read is late.
     */
    static final int BUFFER_FRAMES = OUTPUT_BUFFER_FRAMES;
    static final int BLOCK_FRAMES = 256;

    private LpPlayerUi() {
    }

    public static void main(String[] args) {
        if (GraphicsEnvironment.isHeadless()) {
            System.err.println("LpPlayerUi needs a display");
            System.exit(1);
            return;
        }
        Options options;
        try {
            options = parse(args);
        } catch (IllegalArgumentException ex) {
            System.err.println(ex.getMessage());
            System.err.println(usage());
            System.exit(1);
            return;
        }
        try {
            start(options);
        } catch (IllegalStateException | IllegalArgumentException ex) {
            System.err.println(ex.getMessage());
            System.exit(1);
        }
    }

    static Options parse(String[] args) {
        if (args == null) {
            throw new IllegalArgumentException("args");
        }
        String blackHole = PlaybackDevices.BLACKHOLE_2CH;
        double waitSeconds = NeedleDropSequence.DEFAULT_WAIT_SECONDS;
        int sampleRate = AudioFormat.DEFAULT_SAMPLE_RATE;
        boolean realtime = false;
        boolean webRtc = false;
        String webRtcAddr = WebRtcHelper.DEFAULT_ADDR;
        boolean webRtcAddrSet = false;
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (arg.equals("--help")) {
                throw new IllegalArgumentException("LpPlayerUi");
            } else if (arg.equals("--blackhole") || arg.startsWith("--blackhole=")) {
                blackHole = value(args, i, "--blackhole");
                if (!arg.startsWith("--blackhole=")) {
                    i++;
                }
            } else if (arg.equals("--wait") || arg.startsWith("--wait=")) {
                waitSeconds = wait(value(args, i, "--wait"));
                if (!arg.startsWith("--wait=")) {
                    i++;
                }
            } else if (arg.equals("--rate") || arg.startsWith("--rate=")) {
                sampleRate = positiveInt(value(args, i, "--rate"), "--rate");
                if (!arg.startsWith("--rate=")) {
                    i++;
                }
            } else if (arg.equals("--realtime")) {
                realtime = true;
            } else if (arg.equals("--webrtc")) {
                webRtc = true;
            } else if (arg.equals("--webrtc-addr") || arg.startsWith("--webrtc-addr=")) {
                webRtcAddr = WebRtcHelper.checkAddr(value(args, i, "--webrtc-addr"));
                webRtcAddrSet = true;
                if (!arg.startsWith("--webrtc-addr=")) {
                    i++;
                }
            } else {
                throw new IllegalArgumentException("unknown argument: " + arg);
            }
        }
        if (blackHole.isEmpty()) {
            throw new IllegalArgumentException("--blackhole needs a value");
        }
        if (webRtcAddrSet && !webRtc) {
            throw new IllegalArgumentException("pass --webrtc with --webrtc-addr");
        }
        if (webRtc && sampleRate != WebRtcHelper.OPUS_RATE) {
            throw new IllegalArgumentException("--webrtc needs 48000 Hz");
        }
        return new Options(blackHole, waitSeconds, sampleRate, realtime, webRtc, webRtcAddr);
    }

    static void start(Options options) {
        SystemAudioDevices devices = new SystemAudioDevices();
        String original = PlaybackDevices.requireSpeakers(devices.currentOutput());
        List<String> playback = PlaybackDevices.playbackNames(AudioSystem.getMixerInfo(), MixerSelector::playbackLineCount);
        if (playback.isEmpty()) {
            throw new IllegalStateException("no playback device other than BlackHole");
        }
        String selected = PlaybackDevices.choose(original, playback);
        AudioFormat format = new AudioFormat(options.sampleRate, AudioFormat.DEFAULT_CHANNELS);
        WebRtcOutput phone = null;
        if (options.webRtc) {
            phone = WebRtcOutput.open(format, BLOCK_FRAMES, options.webRtcAddr);
            System.out.println("WebRTC is on. The helper prints the page address.");
        }
        JavaSoundSource source;
        try {
            source = openBlackHole(format, options.blackHole);
        } catch (RuntimeException ex) {
            closePhone(phone);
            throw ex;
        }
        NowPlayingCliControl nowPlaying = new NowPlayingCliControl();
        NowPlayingWatch watch = NowPlayingWatch.open(nowPlaying);
        double delaySeconds = DelayLine.secondsFor(watch.eventsActive());
        try {
            startEngine(options, devices, original, playback, selected, format, source, nowPlaying, watch, delaySeconds, phone);
        } catch (RuntimeException ex) {
            watch.close();
            closePhone(phone);
            throw ex;
        }
    }

    private static void closePhone(WebRtcOutput phone) {
        if (phone != null) {
            phone.close();
        }
    }

    private static void startEngine(
            Options options,
            SystemAudioDevices devices,
            String original,
            List<String> playback,
            String selected,
            AudioFormat format,
            JavaSoundSource source,
            NowPlayingCliControl nowPlaying,
            NowPlayingWatch watch,
            double delaySeconds,
            WebRtcOutput phone) {
        AppNap nap = AppNap.begin(System.err);
        Effects effects = effects(format, delaySeconds);
        LpEngine engine = new LpEngine(
                source,
                new ProcessorChain(effects.gate, effects.vu),
                deviceName -> new JavaSoundSink(format, PcmEncoding.S16LE, OUTPUT_BUFFER_FRAMES, deviceName),
                selected,
                NeedleDrop.render(format),
                BLOCK_FRAMES);
        if (phone != null) {
            engine.setWebRtc(phone);
        }
        effects.gate.follow(engine.needleLevel());
        if (options.realtime) {
            engine.setRealtime(true);
        }
        Thread audio = new Thread(engine, "audio-lab-player");
        audio.start();
        boolean ready;
        try {
            ready = engine.awaitReady(5_000L);
        } catch (InterruptedException ex) {
            engine.requestStop();
            nap.end();
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while opening the output", ex);
        }
        if (!ready) {
            engine.requestStop();
            nap.end();
            Throwable failure = engine.failure();
            if (failure instanceof RuntimeException) {
                throw (RuntimeException) failure;
            }
            throw new IllegalStateException(engine.status());
        }
        OutputRestore restore = new OutputRestore(devices, original);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            restore.restore();
            nap.end();
        }, "audio-lab-restore"));
        try {
            devices.setOutput(options.blackHole);
        } catch (RuntimeException ex) {
            engine.requestStop();
            nap.end();
            throw ex;
        }
        SystemOutputVolume levels = new SystemOutputVolume();
        String volumeError = null;
        try {
            effects.volume.snapVolume(levels.read());
        } catch (RuntimeException ex) {
            volumeError = ex.getMessage();
        }
        MediaControl media;
        try {
            media = MediaControls.select(new ProcessCommandRunner());
        } catch (RuntimeException ex) {
            engine.requestStop();
            nap.end();
            throw ex;
        }
        String shownError = volumeError;
        SwingUtilities.invokeLater(() -> {
            show(
                    options,
                    engine,
                    effects,
                    media,
                    playback,
                    selected,
                    restore,
                    audio,
                    levels,
                    shownError,
                    nowPlaying,
                    watch,
                    delaySeconds,
                    nap);
        });
    }

    /**
     * Opens BlackHole at the widest PCM the capture line reports, and falls back to 16-bit.
     */
    private static JavaSoundSource openBlackHole(AudioFormat format, String name) {
        Mixer.Info mixer = MixerSelector.find(
                AudioSystem.getMixerInfo(),
                name,
                MixerSelector.Direction.CAPTURE,
                MixerSelector.javaSound());
        PcmEncoding encoding = CaptureEncoding.choose(candidate -> {
            try {
                return JavaSoundLines.captureSupported(mixer, format, candidate, BUFFER_FRAMES);
            } catch (RuntimeException ex) {
                return false;
            }
        });
        try {
            return new JavaSoundSource(format, encoding, BUFFER_FRAMES, name);
        } catch (IllegalArgumentException | IllegalStateException ex) {
            if (encoding == PcmEncoding.S16LE) {
                throw ex;
            }
            return new JavaSoundSource(format, PcmEncoding.S16LE, BUFFER_FRAMES, name);
        }
    }

    private static void show(
            Options options,
            LpEngine engine,
            Effects effects,
            MediaControl media,
            List<String> playback,
            String selected,
            OutputRestore restore,
            Thread audio,
            SystemOutputVolume levels,
            String volumeError,
            NowPlayingCliControl nowPlaying,
            NowPlayingWatch watch,
            double delaySeconds,
            AppNap nap) {
        NanoClock clock = new SystemNanoClock();
        SideTimer sideTimer = new SideTimer(clock);
        PlayTime playTime = new PlayTime(clock);
        SideProgram program = new SideProgram();
        SidePerformer performer = new SidePerformer();
        AtomicInteger sideGeneration = new AtomicInteger();
        JFrame frame = new JFrame("LP Player");
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        VuPanel meters = new VuPanel(effects.vu);
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        JLabel now = new JLabel("Nothing playing");
        now.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(now);
        JLabel roundTrip = new JLabel(watch.sourceText());
        roundTrip.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(roundTrip);

        JPanel transport = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        transport.setAlignmentX(Component.LEFT_ALIGNMENT);
        JButton play = new JButton("Play/Pause");
        JButton needle = new JButton("Needle drop");
        JButton lift = new JButton("Lift needle");
        JSpinner wait = new JSpinner(new SpinnerNumberModel(
                Double.valueOf(options.waitSeconds),
                Double.valueOf(0.0),
                Double.valueOf(NeedleDropSequence.MAX_WAIT_SECONDS),
                Double.valueOf(0.1)));
        AtomicReference<Double> needleWait = new AtomicReference<>(Double.valueOf(options.waitSeconds));
        wait.addChangeListener(event -> {
            needleWait.set(((Number) wait.getValue()).doubleValue());
        });
        transport.add(play);
        transport.add(needle);
        transport.add(lift);
        transport.add(new JLabel("Wait (s)"));
        transport.add(wait);
        panel.add(transport);

        JCheckBox lp = checkBox("LP", false);
        AtomicBoolean lpFromAudio = new AtomicBoolean(false);
        effects.lp.onEngaged(() -> {
            boolean on = effects.lp.engaged();
            SwingUtilities.invokeLater(() -> {
                lpFromAudio.set(true);
                lp.setSelected(on);
                lpFromAudio.set(false);
            });
        });
        lp.addActionListener(event -> {
            if (lpFromAudio.get()) {
                return;
            }
            effects.lp.fadeWanted(lp.isSelected());
            lpFromAudio.set(true);
            lp.setSelected(effects.lp.engaged());
            lpFromAudio.set(false);
        });
        JCheckBox feedbackBasic = checkBox("Feedback: basic", false);
        JCheckBox feedbackEarly = checkBox("Feedback: early", false);
        feedbackBasic.addActionListener(event -> {
            if (!feedbackBasic.isSelected()) {
                feedbackEarly.setSelected(false);
                effects.feedback.setEarlyDetection(false);
            }
            effects.feedback.setBypassed(!feedbackBasic.isSelected());
        });
        feedbackEarly.addActionListener(event -> {
            if (feedbackEarly.isSelected()) {
                feedbackBasic.setSelected(true);
                effects.feedback.setBypassed(false);
                effects.feedback.setEarlyDetection(true);
            } else {
                effects.feedback.setEarlyDetection(false);
            }
        });
        JPanel mastering = effectColumn("Mastering");
        pack(mastering, effectBox("Declip", false, effects.declipper::setBypassed));
        pack(mastering, feedbackBasic);
        pack(mastering, feedbackEarly);
        pack(mastering, effectBox("De-ess", false, effects.deesser::setBypassed));
        pack(mastering, effectBox("Transients", false, effects.transients::setBypassed));
        mastering.add(Box.createVerticalGlue());

        double maxDb = VinylSurfaceNoise.MAX_OUTPUT_DB;
        JCheckBox single = checkBox("Single (45)", false);
        single.addActionListener(event -> {
            if (single.isSelected()) {
                sideTimer.setSideSeconds(SideTimer.SINGLE_SIDE_SECONDS);
                effects.noise.setRpm(VinylSurfaceNoise.RPM_45);
            } else {
                sideTimer.setSideSeconds(SideTimer.LP_SIDE_SECONDS);
                effects.noise.setRpm(VinylSurfaceNoise.RPM_33);
            }
        });
        JPanel vinyl = effectColumn("LP");
        pack(vinyl, lp);
        pack(vinyl, dbSlider("Needle", NeedleDrop.MAX_DB, db -> {
            engine.setNeedleDb(db);
        }));
        pack(vinyl, dbSlider("LP noise", maxDb, db -> {
            effects.noise.setOutputDb(db);
        }));
        pack(vinyl, noisePart("Hiss", true, maxDb, on -> {
            effects.noise.setHissEnabled(on);
        }, db -> {
            effects.noise.setHissDb(db);
        }));
        pack(vinyl, noisePart("Crackle", true, maxDb, on -> {
            effects.noise.setCrackleEnabled(on);
        }, db -> {
            effects.noise.setCrackleDb(db);
        }));
        pack(vinyl, noisePart("Scratch", false, maxDb, on -> {
            effects.noise.setScratch(on);
        }, db -> {
            effects.noise.setScratchDb(db);
        }));
        pack(vinyl, effectBox("Frequency response", true, effects.eq::setBypassed));
        pack(vinyl, effectBox("Mono bass", true, effects.bass::setBypassed));
        pack(vinyl, effectBox("Saturation", true, effects.sat::setBypassed));
        pack(vinyl, effectBox("Wow and flutter", true, effects.wow::setBypassed));
        pack(vinyl, single);
        vinyl.add(Box.createVerticalGlue());

        JPanel effectsRow = new JPanel(new GridLayout(1, 2, 24, 0));
        effectsRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        effectsRow.add(mastering);
        effectsRow.add(vinyl);
        Dimension effectsSize = effectsRow.getPreferredSize();
        effectsRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, effectsSize.height));
        panel.add(effectsRow);

        JLabel outputLabel = new JLabel("Playback device");
        outputLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(outputLabel);
        JComboBox<String> output = new JComboBox<>(playback.toArray(new String[0]));
        output.setSelectedItem(selected);
        output.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(output);
        JLabel rightLabel = new JLabel("Right channel");
        rightLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(rightLabel);
        String[] rightNames = new String[playback.size() + 1];
        rightNames[0] = "";
        for (int i = 0; i < playback.size(); i++) {
            rightNames[i + 1] = playback.get(i);
        }
        JComboBox<String> rightOutput = new JComboBox<>(rightNames);
        rightOutput.setSelectedIndex(0);
        rightOutput.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(rightOutput);
        int delayLimit = (int) LpEngine.MAX_RIGHT_DELAY_MILLIS;
        JLabel delayText = new JLabel(lrDelayText(-delayLimit));
        Dimension labelSize = delayText.getPreferredSize();
        delayText.setPreferredSize(labelSize);
        delayText.setMinimumSize(labelSize);
        delayText.setHorizontalAlignment(SwingConstants.RIGHT);
        delayText.setText(lrDelayText(0));
        JSlider delay = new JSlider(-delayLimit, delayLimit, 0);
        JPanel delayRow = new JPanel(new BorderLayout(12, 0));
        delayRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        delayRow.add(new JLabel("L/R delay"), BorderLayout.WEST);
        delayRow.add(delay, BorderLayout.CENTER);
        delayRow.add(delayText, BorderLayout.EAST);
        int rowHeight = delayRow.getPreferredSize().height;
        delayRow.setPreferredSize(new Dimension(720, rowHeight));
        delayRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, rowHeight));
        panel.add(delayRow);
        int fineSteps = LpEngine.FINE_DELAY_STEPS;
        JLabel fineText = new JLabel(lrFineText(-LpEngine.MAX_FINE_DELAY_MILLIS, -LpEngine.maxTotalDelayMillis()));
        Dimension fineSize = fineText.getPreferredSize();
        fineText.setPreferredSize(fineSize);
        fineText.setMinimumSize(fineSize);
        fineText.setHorizontalAlignment(SwingConstants.RIGHT);
        JSlider fine = new JSlider(-fineSteps, fineSteps, 0);
        Runnable publishDelay = () -> {
            double fineMillis = LpEngine.fineMillis(fine.getValue());
            double total = LpEngine.combinedRightDelayMillis(delay.getValue(), fineMillis);
            delayText.setText(lrDelayText(delay.getValue()));
            fineText.setText(lrFineText(fineMillis, total));
            engine.setRightDelayMillis(total);
        };
        delay.addChangeListener(event -> {
            publishDelay.run();
        });
        fine.addChangeListener(event -> {
            publishDelay.run();
        });
        publishDelay.run();
        JPanel fineRow = new JPanel(new BorderLayout(12, 0));
        fineRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        fineRow.add(new JLabel("Fine delay"), BorderLayout.WEST);
        fineRow.add(fine, BorderLayout.CENTER);
        fineRow.add(fineText, BorderLayout.EAST);
        int fineHeight = fineRow.getPreferredSize().height;
        fineRow.setPreferredSize(new Dimension(720, fineHeight));
        fineRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, fineHeight));
        panel.add(fineRow);

        JLabel status = new JLabel(engine.status());
        status.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(status);
        JCheckBox realtime = new JCheckBox("Realtime", options.realtime);
        realtime.setAlignmentX(Component.LEFT_ALIGNMENT);
        if (options.realtime) {
            realtime.setEnabled(false);
        }
        realtime.addActionListener(event -> {
            if (realtime.isSelected()) {
                engine.setRealtime(true);
                realtime.setEnabled(false);
            }
        });
        panel.add(realtime);
        JCheckBox driftBox = new JCheckBox("Drift correction", true);
        driftBox.setAlignmentX(Component.LEFT_ALIGNMENT);
        driftBox.addActionListener(event -> {
            engine.setDriftCorrection(driftBox.isSelected());
        });
        panel.add(driftBox);
        JLabel driftLabel = new JLabel(DriftText.line(
                Double.NaN, Double.NaN, Double.NaN, 0L, false, Double.NaN, Double.NaN, Double.NaN, 0L, 0L, 0L));
        driftLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(driftLabel);
        JLabel volumeLabel = new JLabel(SystemOutputVolume.text(effects.volume.volume()));
        volumeLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(volumeLabel);
        JLabel crestLabel = new JLabel(CrestMeter.text(effects.crest.crestDb()));
        crestLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(crestLabel);
        JLabel message = new JLabel(" ");
        message.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(message);

        JLabel hint = new JLabel("<html>System output is BlackHole. Close the window, or press Ctrl-C, to restore "
                + escape(restore.original()) + ".</html>");
        hint.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(hint);
        JLabel playTimeText = new JLabel(PlayTime.text(0));
        JSlider playTimeSlider = new JSlider(0, PlayTime.MAX_MINUTES, 0);
        playTimeSlider.setPreferredSize(new Dimension(220, playTimeSlider.getPreferredSize().height));
        AtomicBoolean playTimeFromClock = new AtomicBoolean(false);
        playTimeSlider.addChangeListener(event -> {
            if (playTimeFromClock.get()) {
                return;
            }
            int minutes = playTimeSlider.getValue();
            playTimeText.setText(PlayTime.text(minutes));
            if (playTimeSlider.getValueIsAdjusting()) {
                return;
            }
            playTime.setMinutes(minutes);
        });
        JPanel playTimeRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        playTimeRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        playTimeRow.add(new JLabel("Play time"));
        playTimeRow.add(playTimeSlider);
        playTimeRow.add(playTimeText);
        panel.add(playTimeRow);

        play.addActionListener(event -> {
            Thread worker = new Thread(() -> {
                try {
                    media.toggle();
                } catch (RuntimeException ex) {
                    SwingUtilities.invokeLater(() -> {
                        message.setText(ex.getMessage());
                    });
                }
            }, "audio-lab-transport");
            worker.setDaemon(true);
            worker.start();
        });
        AtomicBoolean dropCancelled = new AtomicBoolean(false);
        AtomicReference<Thread> dropThread = new AtomicReference<>();
        Runnable raise = () -> {
            synchronized (effects.gate) {
                dropCancelled.set(true);
                effects.gate.setDown(false);
            }
            Thread running = dropThread.get();
            if (running != null) {
                running.interrupt();
            }
        };
        needle.addActionListener(event -> {
            double seconds = ((Number) wait.getValue()).doubleValue();
            synchronized (effects.gate) {
                dropCancelled.set(false);
            }
            needle.setEnabled(false);
            Thread worker = new Thread(() -> {
                try {
                    new NeedleDropSequence(media, () -> {
                        synchronized (effects.gate) {
                            if (dropCancelled.get()) {
                                return;
                            }
                            sideTimer.reset();
                            program.reset();
                            sideGeneration.incrementAndGet();
                            engine.setInputSilent(false);
                            effects.lp.setWanted(true);
                            effects.gate.setDown(true);
                            engine.armNeedle();
                            SwingUtilities.invokeLater(() -> {
                                message.setText(clearedOnResume(message.getText()));
                            });
                        }
                    }, new SystemClock(), seconds).run();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    SwingUtilities.invokeLater(() -> {
                        message.setText("needle up");
                    });
                } catch (RuntimeException ex) {
                    SwingUtilities.invokeLater(() -> {
                        message.setText(ex.getMessage());
                    });
                } finally {
                    SwingUtilities.invokeLater(() -> {
                        needle.setEnabled(true);
                    });
                }
            }, "audio-lab-needle");
            dropThread.set(worker);
            worker.setDaemon(true);
            worker.start();
        });
        lift.addActionListener(event -> {
            raise.run();
            Thread worker = new Thread(() -> {
                try {
                    media.pause();
                } catch (RuntimeException ex) {
                    SwingUtilities.invokeLater(() -> {
                        message.setText(ex.getMessage());
                    });
                }
            }, "audio-lab-lift");
            worker.setDaemon(true);
            worker.start();
        });
        output.addActionListener(event -> {
            Object item = output.getSelectedItem();
            if (item instanceof String) {
                try {
                    engine.setOutput((String) item);
                } catch (RuntimeException ex) {
                    message.setText(ex.getMessage());
                }
            }
        });
        rightOutput.addActionListener(event -> {
            Object item = rightOutput.getSelectedItem();
            String name = "";
            if (item instanceof String) {
                name = (String) item;
            }
            try {
                engine.setRightOutput(name);
            } catch (RuntimeException ex) {
                message.setText(ex.getMessage());
            }
        });

        Thread poller = new Thread(() -> {
            TrackClock trackClock = new TrackClock();
            long eventWait = 0L;
            while (!Thread.currentThread().isInterrupted()) {
                long started = clock.nanoTime();
                NowPlayingUpdate update;
                try {
                    update = watch.await(eventWait);
                } catch (InterruptedException ex) {
                    return;
                }
                long finished = clock.nanoTime();
                PlaybackSnapshot snapshot = update.snapshot();
                long sincePoll = update.sincePreviousNanos();
                long spent = finished - started;
                if (spent < 0L) {
                    spent = 0L;
                }
                boolean lpOn = effects.lp.engaged();
                boolean playing;
                if (snapshot.playbackRate() != null) {
                    playing = lpOn && snapshot.playbackRate() > 0.0;
                } else {
                    playing = lpOn;
                }
                sideTimer.setRunning(playing);
                boolean expired = sideTimer.expired();
                boolean holding = playTime.holding();
                NowPlaying shown = snapshot.playing();
                Double local = trackClock.seconds(shown, finished);
                Double live = PlaybackProgress.position(
                        shown.positionSeconds(),
                        snapshot.timestampEpochSeconds(),
                        snapshot.playbackRate(),
                        System.currentTimeMillis() / 1000.0,
                        local);
                if (live != null) {
                    shown = shown.withPosition(live);
                }
                String timing = update.sourceText();
                String labelText = shown.text();
                SwingUtilities.invokeLater(() -> {
                    now.setText(labelText);
                    roundTrip.setText(timing);
                });
                SideProgram.Action action = SideProgram.Action.NONE;
                if (holding) {
                    program.follow(shown);
                } else {
                    action = program.decide(lpOn, shown, expired);
                }
                int generation = sideGeneration.get();
                if (action == SideProgram.Action.CUT) {
                    String label;
                    if (expired) {
                        label = "Side ended";
                    } else {
                        label = "Album changed";
                    }
                    SwingUtilities.invokeLater(() -> {
                        message.setText(label);
                    });
                    Double elapsed = shown.positionSeconds();
                    long trip = update.observationNanos();
                    int clear = SidePerformer.albumFrames(
                            new AudioFormat(options.sampleRate, AudioFormat.DEFAULT_CHANNELS),
                            elapsed,
                            trip,
                            sincePoll,
                            delaySeconds);
                    try {
                        performer.changeAlbum(
                                media,
                                new SystemClock(),
                                needleWait.get().doubleValue(),
                                nowPlaying,
                                () -> {
                                    if (sideGeneration.get() != generation) {
                                        return;
                                    }
                                    effects.delay.silenceNewest(clear);
                                    engine.setInputSilent(true);
                                },
                                () -> {
                                    if (sideGeneration.get() == generation) {
                                        raise.run();
                                    }
                                },
                                delaySeconds);
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
                long target = SideProgram.pollNanos(lpOn, expired && !holding, update.roundTripNanos());
                if (watch.eventsActive()) {
                    eventWait = target;
                } else {
                    eventWait = 0L;
                    long pause = SideProgram.waitNanos(target, spent);
                    try {
                        Thread.sleep(pause / 1_000_000L, (int) (pause % 1_000_000L));
                    } catch (InterruptedException ex) {
                        return;
                    }
                }
            }
        }, "audio-lab-now-playing");
        poller.setDaemon(true);
        poller.start();

        javax.swing.Timer timer = new javax.swing.Timer(250, event -> {
            String text = engine.status();
            if (text != null) {
                status.setText(text);
            }
            crestLabel.setText(CrestMeter.text(effects.crest.crestDb()));
            engine.drainUnderruns(System.err);
            engine.drainOverflows(System.err);
            driftLabel.setText(DriftText.line(
                    engine.mainDriftPpm(),
                    engine.mainFillMillis(),
                    engine.mainTargetMillis(),
                    engine.mainUnderruns(),
                    engine.rightClockActive(),
                    engine.rightDriftPpm(),
                    engine.rightFillMillis(),
                    engine.rightTargetMillis(),
                    engine.rightUnderruns(),
                    engine.inputFullOverflows(),
                    engine.inputGapOverflows()));
        });
        timer.start();
        javax.swing.Timer playTimeTimer = new javax.swing.Timer(PlayTime.REFRESH_MILLIS, event -> {
            if (playTimeSlider.getValueIsAdjusting()) {
                return;
            }
            int minutes = playTime.remainingMinutes();
            playTimeFromClock.set(true);
            playTimeSlider.setValue(minutes);
            playTimeFromClock.set(false);
            playTimeText.setText(PlayTime.text(minutes));
        });
        playTimeTimer.start();
        if (volumeError != null) {
            message.setText(volumeError);
        }

        Thread volumePoller = new Thread(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    Thread.sleep(SystemOutputVolume.POLL_MILLIS);
                } catch (InterruptedException ex) {
                    return;
                }
                double next;
                try {
                    next = levels.read();
                } catch (RuntimeException ex) {
                    SwingUtilities.invokeLater(() -> {
                        message.setText(ex.getMessage());
                    });
                    continue;
                }
                effects.volume.setVolume(next);
                String label = SystemOutputVolume.text(next);
                SwingUtilities.invokeLater(() -> {
                    volumeLabel.setText(label);
                });
            }
        }, "audio-lab-volume");
        volumePoller.setDaemon(true);
        volumePoller.start();

        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                poller.interrupt();
                watch.close();
                volumePoller.interrupt();
                timer.stop();
                playTimeTimer.stop();
                meters.stop();
                engine.requestStop();
                try {
                    audio.join(2_000L);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
                try {
                    restore.restore();
                } catch (RuntimeException ex) {
                    System.err.println(ex.getMessage());
                }
                nap.end();
                frame.dispose();
            }
        });

        JPanel root = new JPanel(new BorderLayout());
        root.add(meters, BorderLayout.NORTH);
        root.add(panel, BorderLayout.CENTER);
        frame.setContentPane(root);
        frame.pack();
        frame.setLocationByPlatform(true);
        frame.setVisible(true);
    }

    private static JPanel effectColumn(String title) {
        JPanel column = new JPanel();
        column.setLayout(new BoxLayout(column, BoxLayout.Y_AXIS));
        column.setAlignmentX(Component.LEFT_ALIGNMENT);
        column.setAlignmentY(Component.TOP_ALIGNMENT);
        column.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder(title),
                BorderFactory.createEmptyBorder(0, 8, 8, 8)));
        return column;
    }

    /** Keeps a row at its preferred height so later controls can sit under it. */
    private static void pack(JPanel column, Component child) {
        Dimension preferred = child.getPreferredSize();
        child.setMaximumSize(new Dimension(Integer.MAX_VALUE, preferred.height));
        column.add(child);
    }

    private static JCheckBox effectBox(String label, boolean on, Bypass bypass) {
        JCheckBox box = checkBox(label, on);
        box.addActionListener(event -> {
            bypass.setBypassed(!box.isSelected());
        });
        return box;
    }

    private static JPanel noisePart(String name, boolean on, double maximumDb, Flag flag, DbLevel level) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        JCheckBox box = new JCheckBox(name, on);
        box.addActionListener(event -> {
            flag.setEnabled(box.isSelected());
        });
        int position = Decibels.dbToSlider(0.0, maximumDb);
        JLabel value = dbReadout("", maximumDb);
        JSlider slider = new JSlider(0, Decibels.STEPS, position);
        slider.setPreferredSize(new Dimension(160, slider.getPreferredSize().height));
        slider.addChangeListener(event -> {
            double db = Decibels.sliderToDb(slider.getValue(), maximumDb);
            level.setDb(db);
            value.setText(Decibels.format(db));
        });
        row.add(box);
        row.add(slider);
        row.add(value);
        return row;
    }

    private static JPanel dbSlider(String name, double maximumDb, DbLevel level) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        int position = Decibels.dbToSlider(0.0, maximumDb);
        JLabel value = dbReadout(name + ": ", maximumDb);
        JSlider slider = new JSlider(0, Decibels.STEPS, position);
        slider.setPreferredSize(new Dimension(180, slider.getPreferredSize().height));
        slider.addChangeListener(event -> {
            double db = Decibels.sliderToDb(slider.getValue(), maximumDb);
            level.setDb(db);
            value.setText(dbText(name, db));
        });
        row.add(slider);
        row.add(value);
        return row;
    }

    /**
     * Readout for the L/R delay slider.
     * Positive is the slider to the right and delays the left speaker.
     * Negative is the slider to the left and delays the right speaker.
     * Zero names neither side.
     */
    static String lrDelayText(int millis) {
        if (millis > 0) {
            return "L +" + millis + " ms";
        }
        if (millis < 0) {
            return "R +" + (-millis) + " ms";
        }
        return "0 ms";
    }

    /**
     * Fine slider plus the coarse-plus-fine total.
     * Two decimal places is one 10 µs step. The side names match {@link #lrDelayText(int)}.
     */
    static String lrFineText(double fineMillis, double totalMillis) {
        return lrDelayMillisText(fineMillis) + ", total " + lrDelayMillisText(totalMillis);
    }

    private static String lrDelayMillisText(double millis) {
        double rounded = Math.round(millis * 100.0) / 100.0;
        if (rounded == 0.0) {
            return "0.00 ms";
        }
        String number = String.format(Locale.US, "%.2f", Double.valueOf(Math.abs(rounded)));
        if (rounded > 0.0) {
            return "L +" + number + " ms";
        }
        return "R +" + number + " ms";
    }

    private static String dbText(String name, double db) {
        return name + ": " + Decibels.format(db);
    }

    /** Wide enough for −∞, the floor, and the fader's maximum, so the row does not jump. */
    private static JLabel dbReadout(String prefix, double maximumDb) {
        String[] samples = new String[] {
            prefix + Decibels.format(Double.NEGATIVE_INFINITY),
            prefix + Decibels.format(Decibels.FLOOR_DB),
            prefix + Decibels.format(maximumDb)
        };
        JLabel value = new JLabel(samples[0]);
        int width = value.getPreferredSize().width;
        for (int i = 1; i < samples.length; i++) {
            value.setText(samples[i]);
            int next = value.getPreferredSize().width;
            if (next > width) {
                width = next;
            }
        }
        Dimension size = new Dimension(width, value.getPreferredSize().height);
        value.setPreferredSize(size);
        value.setMinimumSize(size);
        value.setText(prefix + Decibels.format(0.0));
        return value;
    }

    private static JCheckBox checkBox(String label, boolean on) {
        JCheckBox box = new JCheckBox(label, on);
        box.setAlignmentX(Component.LEFT_ALIGNMENT);
        return box;
    }

    static Effects effects(AudioFormat format, double delaySeconds) {
        VinylFrequencyResponse eq = new VinylFrequencyResponse(format);
        VinylMonoBass bass = new VinylMonoBass(format);
        VinylSaturation saturation = new VinylSaturation(format);
        VinylSurfaceNoise noise = new VinylSurfaceNoise(format);
        VinylWowFlutter wow = new VinylWowFlutter(format);
        FeedbackSuppressor feedback = new FeedbackSuppressor(format);
        feedback.setBypassed(true);
        feedback.setEarlyDetection(false);
        Declipper declipper = new Declipper(format);
        DeEsser deesser = new DeEsser(format);
        TransientShaper transients = new TransientShaper(format);
        CrestMeter crest = new CrestMeter(format);
        ProcessorChain chain = new ProcessorChain(eq, bass, saturation, noise, wow);
        LpEngage lp = new LpEngage(format, chain, BLOCK_FRAMES, wow.baseDelayFrames());
        DelayLine delay = new DelayLine(format, delaySeconds);
        VolumeCompensation volume = new VolumeCompensation(
                format,
                new ProcessorChain(declipper, feedback, deesser, transients, lp, delay, crest));
        NeedleGate gate = new NeedleGate(format, volume);
        gate.onLift(() -> {
            lp.setWanted(false);
        });
        gate.onStandby(() -> {
            lp.setWanted(false);
        });
        VuMeter vu = new VuMeter(format, volume);
        return new Effects(
                eq, bass, saturation, noise, wow, feedback, declipper, deesser, transients, crest, vu, lp, gate, delay, volume);
    }

    private static String escape(String text) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '&') {
                out.append("&amp;");
            } else if (c == '<') {
                out.append("&lt;");
            } else if (c == '>') {
                out.append("&gt;");
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    private static String value(String[] args, int index, String flag) {
        String arg = args[index];
        String prefix = flag + "=";
        if (arg.startsWith(prefix)) {
            String found = arg.substring(prefix.length());
            if (found.isEmpty()) {
                throw new IllegalArgumentException(flag + " needs a value");
            }
            return found;
        }
        if (index + 1 >= args.length) {
            throw new IllegalArgumentException(flag + " needs a value");
        }
        return args[index + 1];
    }

    private static double wait(String text) {
        double value;
        try {
            value = Double.parseDouble(text);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("--wait must be a number");
        }
        if (!Double.isFinite(value) || value < 0.0 || value > NeedleDropSequence.MAX_WAIT_SECONDS) {
            throw new IllegalArgumentException("--wait must be in [0, " + NeedleDropSequence.MAX_WAIT_SECONDS + "]");
        }
        return value;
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

    /**
     * Side and album notices stay up while the needle is lifted.
     * The next drop, when playback starts again, clears only those two.
     */
    static String clearedOnResume(String current) {
        if ("Side ended".equals(current) || "Album changed".equals(current)) {
            return " ";
        }
        if (current == null) {
            return " ";
        }
        return current;
    }

    private static String usage() {
        return "Usage: LpPlayerUi [--blackhole NAME] [--wait SECONDS] [--rate R] [--realtime] [--webrtc] [--webrtc-addr HOST:PORT]";
    }

    private interface Bypass {
        void setBypassed(boolean bypassed);
    }

    private interface DbLevel {
        void setDb(double db);
    }

    private interface Flag {
        void setEnabled(boolean enabled);
    }

    static final class Effects {
        final VinylFrequencyResponse eq;
        final VinylMonoBass bass;
        final VinylSaturation sat;
        final VinylSurfaceNoise noise;
        final VinylWowFlutter wow;
        final FeedbackSuppressor feedback;
        final Declipper declipper;
        final DeEsser deesser;
        final TransientShaper transients;
        final CrestMeter crest;
        final VuMeter vu;
        final LpEngage lp;
        final NeedleGate gate;
        final DelayLine delay;
        final VolumeCompensation volume;

        private Effects(
                VinylFrequencyResponse eq,
                VinylMonoBass bass,
                VinylSaturation sat,
                VinylSurfaceNoise noise,
                VinylWowFlutter wow,
                FeedbackSuppressor feedback,
                Declipper declipper,
                DeEsser deesser,
                TransientShaper transients,
                CrestMeter crest,
                VuMeter vu,
                LpEngage lp,
                NeedleGate gate,
                DelayLine delay,
                VolumeCompensation volume) {
            this.eq = eq;
            this.bass = bass;
            this.sat = sat;
            this.noise = noise;
            this.wow = wow;
            this.feedback = feedback;
            this.declipper = declipper;
            this.deesser = deesser;
            this.transients = transients;
            this.crest = crest;
            this.vu = vu;
            this.lp = lp;
            this.gate = gate;
            this.delay = delay;
            this.volume = volume;
        }
    }

    static final class Options {
        final String blackHole;
        final double waitSeconds;
        final int sampleRate;
        final boolean realtime;
        final boolean webRtc;
        final String webRtcAddr;

        private Options(String blackHole, double waitSeconds, int sampleRate, boolean realtime, boolean webRtc, String webRtcAddr) {
            this.blackHole = blackHole;
            this.waitSeconds = waitSeconds;
            this.sampleRate = sampleRate;
            this.realtime = realtime;
            this.webRtc = webRtc;
            this.webRtcAddr = webRtcAddr;
        }
    }
}
