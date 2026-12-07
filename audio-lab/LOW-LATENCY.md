# Low latency

Notes on where the delay is, and what to try next. Nothing in the later sections is built yet. The numbers are design targets, not a measurement from one machine.

The path today is capture, the LP chain, then one or two playback devices. At 48 kHz the capture line and each playback line are 1024 frames, about 21 ms. The processing block is 256 frames, about 5 ms.

## Where the time goes

Most of the wait is on purpose.

- **Capture buffer.** Java Sound's input line. About 21 ms at the current size.
- **Delay line.** `DelayLine` is 0.2 s. It exists so a track change seen on the next now-playing poll can be silenced before those samples reach the speakers. This is the largest piece by far.
- **Output buffer.** One line for the main device, and a second if Right channel is set. Each is about 21 ms. Drift correction aims at half of that, so the resampler has room to work.
- **BlackHole.** The driver has its own buffer. Audio MIDI Setup can change it.
- **After Java.** Bluetooth is often 150–250 ms. AirPlay is often 1–2 s. Those delays sit in the same stream as the needle drop and the side change, so they do not throw that sync off. They only move the whole mix later relative to the phone's screen.

## What a listener notices

Left against right is a different problem from "is the music late."

- A shift of tens of microseconds moves the stereo image.
- Under about 1 ms, the image pulls toward the earlier side.
- Around 30–40 ms, the late side becomes an echo.

Picture against sound is much looser. ITU-R BT.1359 puts the threshold of detectability near 45 ms of audio early and 125 ms of audio late. People still accept audio that is late by roughly 100–125 ms. A chain of 30–50 ms is fine even with video. For music alone, tens of milliseconds is essentially unnoticeable.

The Right delay slider is for the first case. The 0.2 s delay line is for the second, and it is larger than it needs to be once now-playing is no longer polled.

## Margin, once drift is corrected

Adaptive resampling keeps each output clock lined up with the capture clock. The playback buffer then only has to absorb scheduling jitter. It does not have to absorb an hour of crystal drift.

The way to see how close a given Mac can run:

- Count underruns.
- Keep a histogram of how long each write waited.
- Put the target fill on a slider in the window, and turn it down until the underruns start.

That measurement is not in the window yet.

## Java Sound on macOS

Java Sound adds a ring between the Java thread and the CoreAudio I/O thread. About 10–20 ms on each side is realistic and stable. About 5 ms starts to glitch.

Three things set that floor.

- Garbage collection. The audio loop does not allocate. A low-pause collector such as ZGC is the next lever if a pause ever shows up in the histogram.
- Thread priority. Java on macOS cannot set a real-time I/O priority.
- JIT warm-up. The first seconds are the uneven ones.

Java is fine for this player. The 0.2 s delay line, not the runtime, is what a listener would notice.

## Drop the poll

The delay line is sized for a now-playing round trip. Replace the poll with events and it can shrink.

First step: a small Swift helper. It writes one JSON object per line to stdout whenever the track or the play state changes. Java reads that pipe.

Two sources, in the helper:

- **Per app, no entitlement.** Distributed notifications `com.spotify.client.PlaybackStateChanged` and `com.apple.Music.playerInfo`. They carry the track and the position.
- **Any app.** MediaRemote now-playing notifications, the same private route `nowplaying-cli` uses. macOS 15.4 restricted that API for processes that are not Apple's. The helper should try it behind a flag and keep going if the call is refused.

With an event instead of a poll, the delay line only has to cover the time from the notification to the audio thread. That is much less than 0.2 s.

## Later, and not yet

If the Java Sound floor is still too high after the delay line shrinks:

- A Swift helper owns the CoreAudio callback and runs it at real-time priority. Java keeps the LP chain, and the helper does the I/O. Panama or JNA is the other way to reach that callback.
- Or the whole engine moves to Swift, which is the fastest route on a Mac.
- C++ is the route that also targets Linux, with PipeWire or ALSA behind the same chain.

Keep the hard low-latency experiments on one platform. Mac is that platform. Java stays the main engine until a measurement says it is the thing in the way.
