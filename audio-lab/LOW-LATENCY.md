# Low latency

Notes on where the delay is, and what to try next. The live now-playing sources and the shorter delay line are in place. The buffer measurement and the native I/O path are not. The numbers are design targets, not a measurement from one machine.

The path today is capture, the LP chain, then one or two playback devices. At 48 kHz the capture line and each playback line are 4096 frames, about 85 ms. The processing block is 256 frames, about 5 ms. A capture read still takes one block, so the larger ring adds no wait when reads are on time.

## Where the time goes

Most of the wait is on purpose.

- **Capture buffer.** Java Sound's input line. About 85 ms at the current size. A read still takes one processing block, so the extra room only absorbs a late read. If that buffer is at least 95% full just before a read and the capture position has not jumped, the window counts one capture full and prints the time and the input fill. Samples may have been dropped with no position gap. If the position jumps more than 64 frames past what has been read, it counts one capture gap and prints the time, the frames lost, and the fill. A read that is both is a gap. Each count stays on its own spell. A full spell ends once the buffer drops below half. A gap spell ends once the position settles.
- **Delay line.** `DelayLine` is 0.2 s while now-playing is polled, and 0.05 s when `media-control` or the Swift helper is already running at startup. It exists so a track change can be silenced before those samples reach the speakers. With polling, this is the largest piece by far.
- **Output buffer.** One line for the main device, and a second if Right channel is set. Each is about 85 ms. Drift correction aims at half of that, about 43 ms, so the resampler has room to work. Bluetooth already sits at 150–250 ms, so the extra line is there to ride out a late write. If the raw fill hits about 1 ms, or the line is empty, that output counts an underrun, logs it, and raises its fill target by 10 ms. The target stops one block short of the buffer. The window shows the count and the target next to the fill.
- **BlackHole.** Audio MIDI Setup only shows the format: sample rate, bit depth, and channels. In Core Audio each client sets its own I/O buffer size on a device (`kAudioDevicePropertyBufferFrameSize`). The app writing into BlackHole sets its own, and the JDK sets ours when it reads. The driver's ring is `kRing_Buffer_Frame_Size`, a compile-time constant (`65536 + kLatency_Frame_Size` frames). Reporting the delay after that driver back to a video player is sketched in [AV-SYNC.md](AV-SYNC.md).
- **After Java.** Bluetooth is often 150–250 ms. AirPlay is often 1–2 s. Those delays sit in the same stream as the needle drop and the side change, so they do not throw that sync off. They only move the whole mix later relative to the phone's screen. Sending that mix to a page on the phone, for headphones already paired there, is in [WEB-RTC.md](WEB-RTC.md). It is meant to land well under AirPlay. The first slice is `--webrtc` and the Pion helper.

## What a listener notices

Left against right is a different problem from "is the music late."

- A shift of tens of microseconds moves the stereo image.
- Under about 1 ms, the image pulls toward the earlier side.
- Around 30–40 ms, the late side becomes an echo.

Picture against sound is much looser. ITU-R BT.1359 puts the threshold of detectability near 45 ms of audio early and 125 ms of audio late. People still accept audio that is late by roughly 100–125 ms. A chain of 30–50 ms is fine even with video. For music alone, tens of milliseconds is essentially unnoticeable.

The L/R delay slider is for the first case. The delay line is for the second. At 0.05 s it sits where a listener does not hear it as a delay. At 0.2 s it is still the piece that stands out.

## Margin, once drift is corrected

Adaptive resampling keeps each output clock lined up with the capture clock. The playback buffer then only has to absorb scheduling jitter. It does not have to absorb an hour of crystal drift.

The way to see how close a given Mac can run:

- Count underruns.
- Keep a histogram of how long each write waited.
- Put the target fill on a slider in the window, and turn it down until the underruns start.

That measurement is not in the window yet.

## I/O buffers

For when audio-lab is a pro tool with its own BlackHole fork. The fork itself, including its ring buffer and the latency and safety offset it reports, is in [AV-SYNC.md](AV-SYNC.md). This section is latency against glitches.

On one run with realtime on, there were 2 capture gaps of exactly 512 frames in over 30 minutes. The capture ring was only about 16 ms full. The loss happened before Java: an I/O cycle that Core Audio, BlackHole, or the source never delivered.

The knobs on our side are the I/O buffer frame size on the input device and the output device, set through JNA with `kAudioDevicePropertyBufferFrameSize`, and our Java line buffers. Each bigger buffer adds roughly its size in latency, but only while that buffer is actually filled. A larger ring that we read promptly costs little.

The goal is a measured tradeoff, not a guess: latency versus glitches per full working day with perfect sound. Log gaps per hour together with the buffer settings and the timestamps. Run long sessions. Push both numbers toward zero. Two profiles: generous for Bluetooth and TV, minimal for live effects.

## Java Sound on macOS

Java Sound adds a ring between the Java thread and the CoreAudio I/O thread. About 10–20 ms on each side is realistic and stable. About 5 ms starts to glitch.

Three things set that floor.

- Garbage collection. The audio loop does not allocate. A low-pause collector such as ZGC is the next lever if a pause ever shows up in the histogram.
- App Nap. While the player window is open, macOS is asked to keep the process user-initiated and latency-critical. The result is logged once. Other systems skip that call.
- Thread priority. Realtime starts off. Checking it, or `--realtime`, asks macOS for a time-constraint policy on the audio thread: the period and the constraint are one block, the computation budget is half of that, and the thread stays preemptible. The call runs on that thread. A failure leaves playback as it was. Other systems skip it.
- JIT warm-up. The first seconds are the uneven ones.

Java is fine for this player. The delay line, not the runtime, is what a listener would notice, and with a live source it is 0.05 s.

## Drop the poll

The delay line is sized for a now-playing round trip. A live source replaces the poll, and the line shrinks to 0.05 s.

The player tries three sources, and stays on the first one that works:

1. **`media-control stream`.** Every app. This is [ungive/media-control](https://github.com/ungive/media-control), which drives [mediaremote-adapter](https://github.com/ungive/mediaremote-adapter) through Apple-signed `/usr/bin/perl`. `media-control test` must exit 0 before the stream starts. Each line is JSON. Java passes `--no-artwork --micros` and folds a `diff` line into the current track.
2. **Swift helper.** Spotify and Music only, via the distributed notifications `com.spotify.client.PlaybackStateChanged` and `com.apple.Music.playerInfo`. No entitlements. Build steps are in `MAC-SETUP.md`.
3. **`nowplaying-cli` polling.** The previous path.

Opening MediaRemote with `dlopen` from our own binary does not work on macOS 15.4 or later. Those reads are entitlement-gated, and only a process whose bundle id starts with `com.apple.` is allowed. The adapter is an undocumented workaround. Apple may close it. It is reported working from macOS 15.4 through macOS 26 and macOS 27.

The 0.05 s delay is chosen once, when the window opens. If the live source dies after that, the player falls back and the delay stays 0.05 s. The window shows `media-control`, `events`, or `polling`, and the milliseconds from the event timestamp to when Java handled the line.

## Later, and not yet

If the Java Sound floor is still too high after the delay line shrinks:

- A Swift helper owns the CoreAudio callback and runs it at real-time priority. Java keeps the LP chain, and the helper does the I/O. Panama or JNA is the other way to reach that callback.
- Or the whole engine moves to Swift, which is the fastest route on a Mac.
- C++ is the route that also targets Linux, with PipeWire or ALSA behind the same chain.

Keep the hard low-latency experiments on one platform. Mac is that platform. Java stays the main engine until a measurement says it is the thing in the way.
