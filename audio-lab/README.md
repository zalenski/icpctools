# audio-lab

A separate experimental audio project that lives in this repository temporarily. It has standalone Ant and Gradle builds. Keep it separate from the root `build.xml`.

The long-term target is a Raspberry Pi that receives AirPlay (Shairport Sync), runs Java DSP, and sends the stream to Bluetooth speakers, plus an LP/vinyl emulator. Audio is real-time. This project does not read or write WAV files. The Pi setup is in [PI-SETUP.md](PI-SETUP.md). The Mac loopback setup, iPhone or local audio through BlackHole into the LP chain, is in [MAC-SETUP.md](MAC-SETUP.md). A plan for changing speed without changing pitch is in [TIME-STRETCH.md](TIME-STRETCH.md), a plan for a virtual hi-fi chain is in [VIRTUAL-HIFI.md](VIRTUAL-HIFI.md), and sending the processed mix to a phone browser is in [WEB-RTC.md](WEB-RTC.md). A plan for delaying the picture to match the speakers is in [AV-SYNC.md](AV-SYNC.md). Time stretch, the virtual hi-fi chain, and picture sync are plans. The phone page is a first slice. [MAC-SETUP.md](MAC-SETUP.md) lists the three Homebrew installs (`blackhole-2ch`, `switchaudio-osx`, `nowplaying-cli`) and JDK 17. macOS must be rebooted after installing BlackHole before the device appears.

I/O and effects meet only at float blocks, so a Java Sound line and a pipe or subprocess can be swapped without rewriting the chain.

## Layout

Package `audiolab`. Samples are 32-bit float, interleaved, full scale about `[-1, 1]`. `AudioFormat` holds the sample rate and the channel count. The default is stereo at 48 kHz: `L0, R0, L1, R1, ...`. Frame `n`, channel `c` is index `n * channels + c`.

| Type | Role |
| --- | --- |
| `AudioSource` | Fills a caller-owned `float[]` with the next frames. Returns the frame count, or `-1` at end. |
| `AudioSink` | Accepts one block (`float[]` plus the frame count). |
| `Processor` | Processes one block in place. |
| `ProcessorChain` | Runs processors in order on that same block. |
| `AudioRunner` | Loop: read, run the chain, write. Returns when the source returns `-1`. |

`ToneSource` is a sine (frequency and amplitude are configurable; both channels get the same sample). `NoiseSource` is deterministic white noise, one independent value per interleaved sample, for tests. Either source can be given a frame count so the runner stops, or left unbounded for a live stream.

The caller owns the block and reuses it. `read`, `process`, `write`, and `AudioRunner.run` do not allocate. Build the source, the chain, and the `float[]` before starting the loop.

```text
float[] block = new float[format.sampleCount(256)];
AudioRunner runner = new AudioRunner(source, chain, sink);
long frames = runner.run(block);
```

At 48 kHz, 256 frames is about 5.3 ms.

## Byte streams

`StreamSource` and `StreamSink` move those float blocks across an `InputStream` or `OutputStream` (stdin, stdout, or a subprocess pipe). The edge format is `AudioFormat` plus a `PcmEncoding`:

| Encoding | Bytes | Conversion |
| --- | --- | --- |
| `S16LE` | 2, little-endian signed | Clip to [-1, 1], then round onto [-32767, 32767]. +1 and -1 round-trip to full scale. |
| `S24LE` | 3, little-endian signed | Clip to [-1, 1], then round onto [-8388607, 8388607]. +1 and -1 round-trip to full scale. |
| `S32LE` | 4, little-endian signed | Clip to [-1, 1], then scale by 2^31. +1 becomes 2147483647 so it does not overflow; -1 becomes -2147483648. Both decode back to full scale in float32. |
| `F32LE` | 4, little-endian float | Bit copy. Values outside [-1, 1] are kept. |

Sample rate and channel count are set on the endpoint. Nothing here resamples. A read accumulates partial `InputStream` results until it has a whole frame or hits end of stream. A trailing partial frame is dropped. The next read then returns `-1`. Byte buffers are allocated once, with the block size passed to the constructor.

`AudioProcess` starts a `ProcessBuilder` command and exposes the child stdin as a sink and stdout as a source. Stderr is either inherited or drained on a daemon thread, and it is not mixed into the PCM. `close()` closes both pipes, waits, and destroys the process if it is still alive.

```text
AudioFormat format = AudioFormat.DEFAULT;
PcmEncoding encoding = PcmEncoding.S16LE;
int framesPerBlock = 256;

AudioProcess airplay = AudioProcess.start(
        AudioProcess.shairportStdout(), format, encoding, framesPerBlock, AudioProcess.StderrMode.DRAIN);
AudioProcess speakers = AudioProcess.start(
        AudioProcess.pwPlay(format, encoding), format, encoding, framesPerBlock, AudioProcess.StderrMode.INHERIT);

float[] block = new float[format.sampleCount(framesPerBlock)];
new AudioRunner(airplay.source(), new ProcessorChain(), speakers.sink()).run(block);
```

`shairportStdout()` is `shairport-sync -o stdout`. `pwPlay` is `pw-play --raw --format s16|s32|f32 --rate <rate> --channels <channels> -`. Closing the sink sends EOF to the child.

## Java Sound

`JavaSoundSource` reads a `TargetDataLine` and `JavaSoundSink` writes a `SourceDataLine`. Both convert to the float blocks with the same s16le, s24le, s32le, and f32le rules as the byte streams. s24le is packed 3-byte signed PCM. s32le is signed 32-bit PCM, not `PCM_FLOAT`. `bufferFrames` is the line buffer and the largest block `read` or `write` accepts. A null mixer name uses the platform default. A name match is case-insensitive: an exact name wins, otherwise one substring match. Several matches is an error.

s16le is the default. macOS Java Sound accepts signed 16-bit little-endian more reliably than `PCM_FLOAT`. The LP player asks the BlackHole capture line for 32-bit, then 24-bit, and opens 16-bit when neither wider format is supported.

`ListenDemo` plays a tone through the chain to the output, or, with `--input`, copies a capture line to the output. The processing block is at most 256 frames; the line buffer stays at `--buffer-frames` (default 1024). `--vinyl-eq`, `--vinyl-bass`, `--vinyl-sat`, `--vinyl-noise`, and `--vinyl-wow` insert those effects in that order. `--vinyl` turns all five on. While any of them are on, Enter bypasses the whole chain and Enter again brings it back. `--output` must name the speakers when the input is BlackHole. An output whose name is BlackHole, and the same name for input and output, are refused.

`SplitSpeakerSink` takes that stereo block and writes the left channel to one `AudioSink` and the right channel to another. Each output is mono, or a stereo duplicate of its channel. Each side has a delay, in samples or milliseconds, on a buffer allocated up front. Changing the delay while audio is running slews to the new offset. `--left-target` and `--right-target` start two `pw-play --target <node>` processes instead of a Java Sound line. The default layout duplicates each channel into stereo. `--split-mono` sends one channel. `--left-delay-ms` and `--right-delay-ms` set the starting delays, up to two seconds.

### Run on a Mac

JDK 17 or newer. From `audio-lab`:

```bash
./gradlew run --args="--list"
./gradlew run
./gradlew run --args="--seconds 5 --hz 440 --output Speakers"
./gradlew run --args="--vinyl-eq --seconds 5 --hz 440"
./gradlew run --args="--vinyl-bass --seconds 5"
./gradlew run --args="--vinyl-sat --seconds 5 --hz 440"
./gradlew run --args="--vinyl-noise --seconds 8"
./gradlew run --args="--vinyl-noise --vinyl-scratch --vinyl-crackle-rate 20"
./gradlew run --args="--vinyl-wow --seconds 8 --hz 440"
./gradlew run --args="--vinyl-wow --vinyl-wow-depth 0.4 --vinyl-flutter-depth 0.1"
./gradlew run --args="--vinyl-eq --vinyl-bass --vinyl-crossover 120 --vinyl-crosstalk=-20"
./gradlew run --args="--vinyl-eq --vinyl-low 40 --vinyl-high 8000 --input --seconds 10 --input-name Mic"
./gradlew run --args="--feedback --input --seconds 10 --input-name Mic"
./gradlew run --args="--webrtc --seconds 30 --output Speakers"
```

`./gradlew run` plays 440 Hz at amplitude 0.2 for 3 seconds on the default output. `--list` prints mixer names with `playback` and `capture` counts; pass one of those names to `--output` or `--input-name`. Quote a name that contains spaces, and prefer the `=` form so the whole name stays one argument.

The Mac window is a separate task. Leave the system output on the speakers. The window remembers that device, switches the system output to BlackHole 2ch, and restores it when the window closes or on Ctrl-C. Until Needle drop the window plays the input with the vinyl chain off, through the same delay as the rest of playback. Needle drop switches that chain on. Lift needle fades the groove out over 30 ms and plays a thump and click, and the vinyl chain switches off only after that lift has finished. A side end and an album change do the same, after their existing run-out, and only while LP is on. A side ends after about 20 minutes, or 4.5 minutes with Single (45), which also switches the scratch to 45 rpm. The chain delays the speakers by 0.2 seconds, or by 0.05 seconds when now-playing events are active. Checkboxes choose the vinyl effects, which start with the needle. Hiss, crackle, and scratch each have a checkbox and a dB slider. LP noise is the master trim. Needle trims the drop and the lift together from −∞ to +12 dB. The LP checkbox starts off. It checks when the vinyl chain is actually in the signal, and unchecks when that chain has faded out. The box can also be toggled by hand. Feedback: basic and Feedback: early start off; the suppressor is first, before the vinyl chain. De-ess starts off. It ducks only a loud 5–9 kHz band, by about 6 dB. Declip starts off and runs first, after the volume compensation. It rebuilds short full-scale runs and lowers the level by 3 dB, with 12 samples of lookahead. Transients starts off and can add up to 4 dB of punch on attacks. The window shows the output crest factor over about a second, whether or not that box is on. A cream stereo VU meter spans the top of the window, full width, with L and R side by side. 0 VU is -18 dBFS. Each needle reaches 99% in about 300 ms and overshoots by about 1.2%. A lamp lights above +3 VU, or when a sample is near full scale. It reads the final output, with most of the system volume taken back out, so a 12 dB volume change moves the needles about 1.2 dB. The window polls the system output volume about once a second (`output volume of (get volume settings)`) and shows the percent. Muted, or AppleScript's `missing value`, is 0. That level is smoothed, then undone in front of the effects and applied again at the end of the chain, so hiss and crackle follow the volume keys with the music. Below about 1% the chain is silent. The speaker device's own volume is left alone. Play/pause and now playing are in the window. Play time at the bottom counts down for up to 7 hours and holds off a side end or an album change until it reaches 0. The setup and the Homebrew installs are in [MAC-SETUP.md](MAC-SETUP.md).

```bash
./gradlew runPlayer
ant runPlayer
```

```bash
./gradlew run --args="--output=MacBook Pro Speakers"
```

Playback does not need a privacy prompt. The first `--input` run does: allow the `java` process under System Settings → Privacy & Security → Microphone. If capture fails, that permission is the usual reason.

## Vinyl frequency response

`VinylFrequencyResponse` is the first LP effect. It runs a second-order Butterworth high-pass (rumble / low cut) and a second-order Butterworth low-pass (high-frequency roll-off). The passband between the corners is flat. Defaults are 30 Hz and 12 kHz, which need a sample rate above 24 kHz; lower the high corner for a slower rate. There is no resampler.

`Biquad` and `SmoothedParameter` are the shared pieces later effects can reuse. The biquad is one channel of transposed direct form II, with cookbook low-pass and high-pass. The smoothed parameter is a one-pole slew: `setTarget` is safe to call while audio runs, and the audio thread advances it with `next` or `skip` without allocating. Cutoff changes glide over about 20 ms. `setBypassed(true)` makes the next block bit-exact and leaves the filter state alone, so each effect can be A/B'd on its own.

`--vinyl-eq` turns the effect on in `ListenDemo`. `--vinyl-low` and `--vinyl-high` set the corners in hertz.

## Mono bass

`VinylMonoBass` is the next LP effect, and it needs stereo. A 4th-order Linkwitz-Riley crossover (two cascaded Butterworth biquads on each band) splits the signal. The low band is summed to mono as `(left + right) / 2`, so a centered bass note keeps its level and a one-sided low tone comes out equally in both channels. The high band stays stereo. Crosstalk `k` (default -25 dB) is mixed as `(highL + k * highR) / (1 + k)`, which keeps a centered high tone at the same level and puts the other channel at `k` relative to the source channel.

The crossover defaults to 150 Hz and can sit anywhere in the musical range of about 100–200 Hz. `--vinyl-bass` inserts the effect. `--vinyl-crossover` sets the corner in hertz. `--vinyl-crosstalk=-20` sets the bleed in dB (zero or negative; the `=` form keeps the minus sign attached). Both parameters slew, and `setBypassed` is the same bit-exact bypass as the frequency response.

## Saturation

`VinylSaturation` is a soft clip with a small offset, so the curve is not symmetric and a sine grows a 2nd harmonic along with a weaker 3rd. The shape is an offset `tanh` divided by its slope at zero, then given a makeup gain chosen so a sine around quarter-scale keeps its fundamental. Quiet passages stay within a few percent of unity gain, and peaks are rounded off instead of getting louder. A high-pass biquad strips the DC the offset would leave.

There is no oversampling. The curve is smooth and the default drive is modest (0.45), so almost all of the added energy is the 2nd and 3rd harmonic. Those can alias only for content above Nyquist/3, and at this drive that folded energy is negligible beside the fundamental.

`--vinyl-sat` inserts the effect after the frequency response and the mono bass. `--vinyl-drive` is 0 to 4, `--vinyl-mix` is the wet amount from 0 to 1, and `--vinyl-side` is 0 at the outer groove and 1 at the inner groove. Side position adds drive (`+1` at the inner groove) so distortion increases as the record plays inward. The three parameters slew, and bypass is bit-exact.

## Surface noise

`VinylSurfaceNoise` adds filtered hiss and dust crackle on top of the signal. The hiss is white noise through a 2.5 kHz high-pass, scaled so its RMS matches the hiss level. Clicks are short decays. About one in fifteen is five times louder. Most of the energy is the same in both channels, with a smaller independent part, so a dust speck is heard in both walls of the groove. The generator is the seeded LCG from `NoiseSource`: the same seed repeats exactly, including across block sizes.

`--vinyl-noise` inserts the effect after saturation. `--vinyl-hiss` and `--vinyl-crackle` are levels from 0 to 1. `--vinyl-crackle-rate` is clicks per second. `--vinyl-scratch` adds a tick every 1.8 s, which is one turn at 33 1/3 rpm, and it is off unless you pass the flag. `--vinyl-seed` sets the generator. Levels and rate slew. Bypass is bit-exact and does not advance the generator. The player window gives hiss, crackle, and scratch their own checkbox and a slider from −∞ to +12 dB. 0 dB is the level above. Any combination can be on, including scratch by itself. The processor stays bypassed only when all three are off. LP noise is a master trim on top of those sliders. EQ, saturation, and wow are unchanged.

## Wow and flutter

`VinylWowFlutter` is a fractional delay. Wow is one sine at 33 1/3 rpm (5/9 Hz, about 0.55 Hz), the once-around speed error of an eccentric record. Flutter is centered at 6.5 Hz and wanders between about 4.5 Hz and 8.5 Hz, inside the 4–10 Hz band, so it is not a single tone. Both channels use that same delay. The read is a 4-point Hermite (Catmull-Rom) interpolator.

Depth is the peak pitch deviation in percent. Defaults are 0.08% wow and 0.05% flutter. The delay line is allocated in the constructor for 2% on both, which is the maximum, so a block never allocates and raising the depth does not resize the line. At zero depth the read position is an integer (`baseDelayFrames()`), and the output is the input delayed by that many frames exactly. Depth slews over about 20 ms, including down to zero, so enabling, disabling, or changing it does not click. Bypass copies the next block through unchanged and does not touch the delay line.

`--vinyl-wow` inserts the effect at the end of the chain, after surface noise, so the whole signal is time-warped. `--vinyl-wow-depth` and `--vinyl-flutter-depth` are percents from 0 to 2.

## Feedback suppression

`FeedbackSuppressor` is a general processor, not an LP effect. `--feedback` inserts it first, on the raw input, so a microphone and speakers can be tried with the command above. A short FFT watches for one strong narrow peak and deepens one of eight biquad notches. A tone that climbs by a steady number of decibels per frame is notched while it is still quiet. A flute-like tone, with harmonics and vibrato, is left alone. `--vinyl` does not turn this on.

## Build

JDK 17 or newer.

Apache Ant:

```bash
ant                         # Run tests and create build/ant/audio-lab.jar
ant run -Dargs="--list"     # List available audio devices
ant run -Dargs='--seconds 5 --output "MacBook Pro Speakers"'
ant runPlayer                # Open the LP player window
ant runPlayer -Dargs="--wait 2"
```

`ant test` downloads JUnit on first use. `ant jar` and `ant run` work offline with just the JDK and Ant. To launch the packaged demo, run `java -jar build/ant/audio-lab.jar`.

Gradle:

```bash
cd audio-lab
./gradlew test
```

The wrapper downloads Gradle 8.12.1 on first use. A JDK that already has Gradle can run `gradle test` from this directory instead.

## Planned steps

1. **Core** (done): format, source, sink, processor, chain, runner, tone, noise, and float-block tests.
2. **Byte streams** (done): `StreamSource` / `StreamSink` for s16le, s32le, and f32le, and `AudioProcess` for a subprocess such as `shairport-sync -o stdout` or `pw-play`.
3. **Java Sound** (done): `JavaSoundSource` / `JavaSoundSink` and `ListenDemo`. Device tests skip when no mixer or line is available.
4. LP emulator, one commit at a time:
   - **Frequency response** (done): `VinylFrequencyResponse`, plus shared `Biquad` and `SmoothedParameter`. `--vinyl-eq` in `ListenDemo`. Each processor has its own bypass.
   - **Mono bass** (done): `VinylMonoBass`. Lows sum to mono around a 150 Hz crossover; highs keep about -25 dB of crosstalk. `--vinyl-bass` in `ListenDemo`.
   - **Saturation** (done): `VinylSaturation`. Asymmetric soft clip, drive, mix, and an inner-groove side position. `--vinyl-sat` in `ListenDemo`.
   - **Surface noise** (done): `VinylSurfaceNoise`. Filtered hiss, correlated crackle, occasional pops, and an optional once-per-revolution scratch. The default is 33 1/3 rpm (1.8 s). `setRpm` selects 45 rpm (1.33 s) or another speed. `--vinyl-noise` in `ListenDemo`.
   - **Wow and flutter** (done): `VinylWowFlutter`. Modulated Hermite delay, wow at 33 1/3 rpm and flutter around 4–10 Hz. `--vinyl-wow` in `ListenDemo`.
   - **Chain bypass** (done): `ProcessorChain.setBypassed`. Enter in `ListenDemo` toggles it. `--vinyl` enables the whole chain.
   - **Mac player** (done): `LpPlayerUi` via `./gradlew runPlayer` or `ant runPlayer`. System output moves to BlackHole for the session and is restored on quit. Until the needle drops the input plays with the vinyl chain off, through the same delay. Needle drop switches that chain on. Lifting fades the groove out, plays a thump and click, and switches the chain off as the lift starts so the delay carries that change out under the lift. A side runs for 20 minutes (4.5 with Single (45), which also sets 45 rpm). After that the window polls about one round trip apart and, on the next track, clears the new snippet from the delay, runs out on silence, then waits and lifts. An album change uses that same run-out, and only while LP is on. Play time, up to 7 hours, holds those off until its countdown reaches 0. The side timer keeps running underneath. Right channel, empty until chosen, sends the right side to a second playback device. An L/R delay slider spans the window, from -500 ms to +500 ms, and lines the two speakers up. Dragging left delays the right side (`R +37 ms`) and dragging right delays the left (`L +120 ms`). Zero reads `0 ms`. The window shows each output's drift against the capture clock, in ppm, and that output's buffer level in milliseconds. Drift correction, on by default, resamples each output by at most ±500 ppm so the buffer stays near half full. A checkbox slews the ratio back to 1. Progress on the now-playing line advances from the tool's timestamp, or from the last track change when that timestamp is missing. Needle drop pauses, plays a soft thump and click, waits on the chain's own surface noise, then plays.
5. **Time stretch** (plan only): change speed, keep pitch, keep attacks. See [TIME-STRETCH.md](TIME-STRETCH.md).
6. **Virtual hi-fi** (plan only): a chain with a realistic level at every stage, from platter to room, then calibrated against the real speakers. See [VIRTUAL-HIFI.md](VIRTUAL-HIFI.md).
7. **Phone browser** (first slice): stream the processed mix to a page on the phone, so Bluetooth headphones stay paired there. `--webrtc` on ListenDemo and the LP window. See [WEB-RTC.md](WEB-RTC.md).
8. **Picture sync** (plan only): tell a video player how late the sound is after BlackHole. See [AV-SYNC.md](AV-SYNC.md).
