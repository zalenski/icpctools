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

Report the measured output delay plus the latency the playback device itself reports. The L/R slider makes the two speakers different, and each stream has one latency, so report the midpoint. That is the smallest error on both sides. Write a new value when the slider moves or a buffer size changes.

Device latency in the current driver is 0, and the same constant is also the safety offset and the stream latency. The fork should publish the intended delay once. A client that adds all three would otherwise count a non-zero constant twice.

## Build and install

Ad hoc signing is enough on your own Apple Silicon Mac. `CODE_SIGN_IDENTITY="-"` needs no developer account. Developer ID and notarization are only for a build you hand to someone else. Install the plugin in `/Library/Audio/Plug-Ins/HAL`, then `sudo killall coreaudiod`.

BlackHole is GPL-3. That matters if the fork is shared.

## Open

Whether a player reads the latency again during playback, or only after a pause, a seek, or a route change. Change the property while a video is playing and watch the picture. Firefox is the other open question.
