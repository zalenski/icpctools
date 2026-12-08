# Picture sync

Plan only. Nothing here is implemented.

A video player lines up the picture by asking Core Audio how late the output device is, then holding the frames by that much. The number it adds up is the device latency, the safety offset, and the stream latency. A Bluetooth speaker also reports its A2DP delay. Chrome and Safari do this for YouTube. AVFoundation players do it too.

## What BlackHole tells them

[BlackHole](https://github.com/ExistentialAudio/BlackHole) is the system output, so that is the device the player asks. In `BlackHole.c` the device latency is written as 0. The safety offset and the stream latency each return `kLatency_Frame_Size`. That constant defaults to 0 (`#ifndef kLatency_Frame_Size`). The [README](https://github.com/ExistentialAudio/BlackHole/blob/master/README.md) says a build can set it, up to 65536 frames, with `GCC_PREPROCESSOR_DEFINITIONS`.

Everything after the driver is missing from that number: the capture buffer, the playback buffer, the delay line, and the speaker. Players are thought to read the latency when the stream starts or the route changes, and possibly again after a pause or a seek. That has not been checked.

## A variable instead of the constant

Fork BlackHole so the latency is a variable. audio-lab writes it with `AudioObjectSetPropertyData` through JNA. The property is a custom one (`kAudioObjectPropertyCustomPropertyInfoList`). A custom value has to be a `CFString` or a property list, so the payload is a frame count, or a small dictionary. When the value changes, the driver calls the host's `PropertiesChanged` for the device latency and the stream latency. BlackHole already does that call when a set reports changed addresses.

A custom property is the way in. `coreaudiod` sandboxes a HAL plugin, so a file or a socket is awkward. The change is on the order of a hundred lines of C.

A rebuild that only sets `kLatency_Frame_Size` to a fixed count is enough to see whether a player holds the picture.

## What to report

Report the measured output delay plus the latency the playback device itself reports. The L/R slider makes the two speakers different, and each stream has one latency, so report the midpoint. That is the smallest error on both sides. Write a new value when the slider moves or a buffer size changes. The fork's reported latency must include its own buffering, so players stay in sync whatever buffer sizes are chosen. Those sizes, and the latency-versus-glitches tradeoff, are in [I/O buffers](LOW-LATENCY.md#io-buffers).

Device latency in the current driver is 0, and the same constant is also the safety offset and the stream latency. The fork should publish the intended delay once. A client that adds all three would otherwise count a non-zero constant twice.

## Measuring latency

A built-in Mac mic, or a USB mic, is fast in itself. In Core Audio that is a few milliseconds: the converter plus a 64–256 frame buffer, about 1.5–5 ms at 48 kHz, and USB adds about 1 ms. Through Java Sound the JDK buffer and the capture buffer add more, probably 10–30 ms depending on fill. Those are typical figures, not measured here.

Relative delay: play a sweep or a click on the left, then on the right, record both, and cross-correlate. The difference is exact regardless of the mic latency, because that delay is in both recordings. That difference could set the L/R slider.

Absolute delay: the same measurement, minus the mic's input latency and the air path (about 2.9 ms per meter). Calibrate with the Mac's built-in speaker and mic, or use the input latency Core Audio reports.

Compare a speaker's A2DP delay report with the measured value. Write the measured value to the latency property instead of a guess.

Three modes, one selected at a time. The cross-correlation uses the existing `Fft` class.

Passive. Correlate the samples that were sent with the mic signal, continuously, during normal music. Use generalized cross-correlation with phase transform weighting (GCC-PHAT), so transients count and bass and room reverb count less. Left and right often carry the same content, so a peak is hard to assign to one speaker. This gives the common delay well and the L/R difference poorly.

LP. Use the LP crackle and clicks as markers. A click is a short broadband impulse, close to an ideal test signal. Optionally pan some extra clicks hard left or hard right at random, so the source speaker is known. They sound like the record, and they give the L/R difference.

Active. Play an explicit sweep or click, one speaker at a time, when making other sounds is fine. This is the most precise mode, and the fallback.

The window shows how good the measurements are: how many were accepted, the spread or standard deviation of the delay, how sharp the correlation peak is (the peak over the next peak), and the age of the last good value. Weak peaks are rejected. The latency property and the L/R slider are updated only once the estimate is stable enough.

## Two microphones

One mic close to each speaker, through one USB audio interface with two inputs, so both share one clock. Two separate USB mics would drift apart and need an aggregate device with drift correction, which adds its own uncertainty.

Each mic mainly hears its own speaker, and the air path is near zero. Passive mode then gives both the per-speaker absolute delay and the L/R difference on plain music, with no test sounds.

At start, measure each speaker, then set the L/R slider and the reported latency.

Each Bluetooth speaker runs on its own clock and drifts relative to the Mac. Track each speaker's delay continuously and correct it slowly, per channel, by nudging that channel's delay or with a tiny resampling ratio, so the pair stays aligned over hours. Correct smoothly. No audible jumps.

## Build and install

Ad hoc signing is enough on your own Apple Silicon Mac. `CODE_SIGN_IDENTITY="-"` needs no developer account. Developer ID and notarization are only for a build you hand to someone else. Install the plugin in `/Library/Audio/Plug-Ins/HAL`, then `sudo killall coreaudiod`.

BlackHole is GPL-3. That matters if the fork is shared.

## Open

Whether a player reads the latency again during playback, or only after a pause, a seek, or a route change. Change the property while a video is playing and watch the picture. Firefox is the other open question.
