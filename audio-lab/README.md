# audio-lab

A separate experimental audio project that lives in this repository temporarily. It has its own Gradle build and is not part of the ICPC tools build. Do not wire it into the root `build.xml`.

The long-term target is a Raspberry Pi that receives AirPlay (Shairport Sync), runs Java DSP, and sends the stream to Bluetooth speakers, plus an LP/vinyl emulator. Audio is real-time. This project does not read or write WAV files.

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

## Build

JDK 17 or newer.

```bash
cd audio-lab
./gradlew test
```

The wrapper downloads Gradle 8.12.1 on first use. A JDK that already has Gradle can run `gradle test` from this directory instead.

## Planned steps

1. **Core** (this tree): format, source, sink, processor, chain, runner, tone, noise, and float-block tests.
2. Stream source and sink over `InputStream` / `OutputStream` (stdin, stdout, and subprocesses such as `shairport-sync -o stdout` and `pw-play`), with s16le and f32le conversion.
3. Java Sound source and sink (`TargetDataLine` / `SourceDataLine`) and a listen demo. Tests skip when no audio device is present.
4. LP emulator, one commit at a time: frequency response, mono bass with limited channel separation, saturation, noise and crackle (mostly correlated between the channels), wow and flutter, and a bypass for A/B listening.
