# Mac setup

Apple Silicon Mac, macOS Monterey or later. The LP chain runs in Java on the Mac. Music comes from an iPhone over AirPlay, or from an app on the Mac. Both land on BlackHole. Java reads that device and plays the processed audio on the real speakers.

[BlackHole](https://github.com/ExistentialAudio/BlackHole) is a virtual loopback driver. The install line and the behavior below are from its [README](https://github.com/ExistentialAudio/BlackHole/blob/master/README.md) and the [multi-output guide](https://github.com/ExistentialAudio/BlackHole/wiki/Getting-Started:-Creating-a-Multi-Output-Device). AirPlay Receiver follows Apple's [Continuity requirements](https://support.apple.com/en-us/108046) and the [AirDrop & Continuity settings](https://support.apple.com/guide/mac-help/change-airdrop-continuity-settings-mchl6a407f99/mac). `SwitchAudioSource` is the command from [switchaudio-osx](https://github.com/deweller/switchaudio-osx). `nowplaying-cli` is [kirtan-shah/nowplaying-cli](https://github.com/kirtan-shah/nowplaying-cli). This page was not run on a Mac, so the mixer name in the example is a placeholder. Copy the names `./gradlew run --args="--list"` prints.

## Requirements

JDK 17 or newer.

```bash
brew install blackhole-2ch
brew install switchaudio-osx
brew install nowplaying-cli
```

`blackhole-2ch` is the virtual loopback the system output is switched to. macOS must be rebooted after installing BlackHole before the device appears. The installer says so.

`switchaudio-osx` provides `SwitchAudioSource`, which the player uses to remember, switch, and restore the system output.

`nowplaying-cli` reads Now Playing and sends play and pause for the app that is playing. Newer macOS versions may restrict it. The player then uses AppleScript for Spotify or Music. Play, pause, and seek still use this tool. Track changes prefer the live sources below.

```bash
brew tap ungive/media-control
brew install media-control
```

## Now-playing events

The window tries three sources, and stays on the first that works.

1. `media-control stream`, for every app.
2. The Swift helper, for Spotify and Music.
3. `nowplaying-cli`, polled.

`media-control` is [ungive/media-control](https://github.com/ungive/media-control). It runs [mediaremote-adapter](https://github.com/ungive/mediaremote-adapter) through Apple-signed `/usr/bin/perl`. At startup the player runs `media-control test`. Exit 0 means the adapter can read Now Playing, and the player then starts `media-control stream --no-artwork --micros`. Each line is JSON. A `diff` line updates the previous track. The label reads `media-control: N ms`, the time from that line's timestamp to when Java handled it.

This adapter is an undocumented workaround. Apple may close it. It is reported working on macOS 15.4 through macOS 26 and macOS 27. Calling MediaRemote with `dlopen` from our own binary does not work on 15.4 or later: the reads are entitlement-gated, and only a `com.apple.*` bundle id is allowed. `media-control test` can briefly show a fake Now Playing item when nothing else is playing. That probe runs once, before the stream.

If the test fails, or the stream exits, the player starts the Swift helper when it has been built:

```bash
cd audio-lab/helpers/nowplaying-events
swift build -c release
```

`swiftc -O -o NowPlayingEvents Sources/NowPlayingEvents/main.swift` from that directory also works. The binary is `helpers/nowplaying-events/.build/release/NowPlayingEvents`. The player finds it from `audio-lab` or from the repo root. `AUDIOLAB_NOWPLAYING_EVENTS` can point at another path. `AUDIOLAB_MEDIA_CONTROL` can point at another `media-control` binary.

The helper listens for `com.spotify.client.PlaybackStateChanged` and `com.apple.Music.playerInfo`. No entitlements. It prints one JSON line per change and exits when its stdin closes, which is when the player quits. There is no initial line until Spotify or Music changes. The label then reads `events: N ms`.

If that binary is missing or it exits, the label reads `polling: N ms` and the window uses `nowplaying-cli` for the rest of the session.

When `media-control` or the helper is running at startup, the delay line is 50 ms instead of 200 ms. The length is fixed when the window opens. If the live source dies later, polling resumes and the delay stays at 50 ms.

## Install BlackHole

The command is in Requirements. Close other audio apps, install, then reboot. The installer says the device appears only after a restart, and it does not show up until then. The device name is `BlackHole 2ch`. Homebrew also has `blackhole-16ch` and `blackhole-64ch`. This setup uses the stereo build.

## AirPlay Receiver

The iPhone and the Mac need to be on the same Wi-Fi. Sign both into the same Apple Account if you want the "Current User" allow-list.

macOS Ventura or later: System Settings → General → AirDrop & Continuity. On some versions that pane is named AirDrop & Handoff. Turn on AirPlay Receiver. Set "Allow AirPlay for" to Current User, or to Anyone on the Same Network.

macOS Monterey: System Preferences → Sharing → AirPlay Receiver.

On the iPhone, open Control Center, tap the AirPlay button, and choose this Mac. The Mac plays that stream through its current system output, so set that output first.

Music that already plays on the Mac, from Music or a browser, uses the same system output. No AirPlay step is required for that.

## Send the dry signal into BlackHole

The player window does this switch itself. Leave the system output on the speakers, then run `./gradlew runPlayer` or `ant runPlayer`. The steps below are for the command-line chain, which does not move the system output.

For that command-line chain, the system output should be BlackHole alone. You then hear only what Java plays.

System Settings → Sound → Output → BlackHole 2ch.

Open Audio MIDI Setup (Spotlight: Audio MIDI Setup). Select BlackHole 2ch and set the format to 48000 Hz, 2 channels. Select the speakers, or the Bluetooth speaker, and set the same format. The player does not convert 44100 Hz to 48000 Hz. The Java default is 48000 Hz stereo, and the line open follows that rate.

### Hearing the dry signal as well

A Multi-Output Device plays the system output on the speakers and into BlackHole at the same time. You hear the untreated music from the speakers, and Java also writes the treated music to those speakers, so the two mix. Use it when you want that dry copy in the room. For listening to the LP chain by itself, leave the system output on BlackHole only.

In Audio MIDI Setup, click `+` and choose Create Multi-Output Device. Tick the speakers first, then BlackHole 2ch. The speakers stay the clock. Enable Drift Correction on BlackHole. Right-click the Multi-Output Device and choose Use This Device For Sound Output. macOS does not offer one volume slider for a Multi-Output Device. Set each device's level in Audio MIDI Setup.

BlackHole's guide asks for the built-in output (or another stereo device) as the top device in the list. If BlackHole is first, untick it and tick it again so the speakers move up.

## Run the chain

From `audio-lab`:

```bash
./gradlew run --args="--list"
```

`--list` prints each mixer with `playback` and `capture` counts. BlackHole 2ch appears as a capture device. The speakers appear as a playback device. Use those names. A name with spaces needs the `=` form so it stays one argument.

```bash
./gradlew run --args="--input --input-name=BlackHole 2ch --output=MacBook Pro Speakers --vinyl --rate 48000 --seconds 7200"
```

Replace `MacBook Pro Speakers` with the playback name from `--list`. A Bluetooth speaker is the same kind of name, whatever `--list` shows for it.

`--vinyl` turns on frequency response, mono bass, saturation, surface noise, and wow. `--vinyl-scratch` adds the scratch tick. The separate `--vinyl-eq`, `--vinyl-bass`, `--vinyl-sat`, `--vinyl-noise`, and `--vinyl-wow` flags still enable one effect at a time.

`--seconds 7200` is two hours. Stop earlier with Ctrl-C.

While it runs, the process prints `Press Enter to bypass the vinyl chain. Press Enter again to hear it.` Enter switches the whole chain off (the block passes through unchanged) and the next Enter switches it back. If Enter does nothing under Gradle, the installed launcher owns the terminal:

```bash
./gradlew installDist
./build/install/audio-lab/bin/audio-lab --input --input-name="BlackHole 2ch" --output="MacBook Pro Speakers" --vinyl --rate 48000 --seconds 7200
```

`--output` must be the speakers. The program refuses an output whose name is BlackHole, and it refuses the same name for input and output. With the system output set to BlackHole, a missing `--output` would play back into BlackHole. That is refused when the input is BlackHole.

## Player window

From `audio-lab`, after the reboot in Requirements:

```bash
./gradlew runPlayer
ant runPlayer
```

On start the window reads the current system output and uses that device for Java playback. That device must not be BlackHole. It then switches the system output to `BlackHole 2ch`. While the window is open, macOS is asked to disable App Nap for this process (user-initiated and latency-critical). The result is logged once. Other systems skip that call. Realtime starts off. Checking it, or passing `--realtime`, asks macOS to put the audio thread on the time-constraint policy for one block. That call runs on the audio thread, and a failure leaves playback running. Other systems skip it. AirPlay or an app on the Mac plays into BlackHole, the LP chain processes it, and Java writes to the speakers.

The dropdown lists Java Sound playback devices except BlackHole. Picking one switches the Java output while audio is running. Set BlackHole and the speakers to 48000 Hz in Audio MIDI Setup first. The window does not convert one sample rate to another.

Right channel starts empty. Empty sends both channels to the playback device. Choosing a device sends the left channel there and the right channel to the chosen device, using the same playback-device list. The L/R delay slider spans the window, from -500 ms to +500 ms, with 0 in the middle. Dragging left delays the right speaker and reads `R +37 ms`, so the image moves left. Dragging right delays the left speaker and reads `L +120 ms`. Zero reads `0 ms`. Dragging updates the offset while audio is playing, and the delay line slews so the move does not click. Two Bluetooth speakers can be lined up that way. Java cannot see the buffer inside a Bluetooth speaker, so that slider stays the fixed offset. The resampler only stops the slow drift on top of it.

The window shows each playback device against the capture clock. The number is parts per million, from a regression over several seconds of frames read from the input and `getLongFramePosition` on that output, with the wall clock as a sanity check. Next to it is how full that output's buffer is, in milliseconds, the fill it is steering toward, and how many times that line ran dry. The same line shows capture full and capture gap, counted apart. Each underrun is also printed, with the time, the output name, and the fill, and the target steps up by 10 ms until it is one block short of the buffer. A capture full is printed with the time and the input fill, when the buffer was full and the position did not jump. A capture gap is printed with the time, the frames lost, and the fill, when the position did jump. The right-channel figures appear only while a second device is selected. Drift correction is on by default. Each output is resampled on its own, by at most ±500 ppm, so its buffer stays near half full and the two clocks do not walk apart. The ratio slews, so the correction does not click. Uncheck Drift correction and the ratio eases back to 1 for comparison. This is not a 44100-to-48000 converter. An Aggregate Device in Audio MIDI Setup, with drift correction on, is still a good main output when macOS should do the correction instead.

Mastering effects (declip, feedback, de-ess, transients) sit in the left column. The LP chain, including the needle level, sits in the right column. Transport, the device lists, the delay slider, and the meters stay full width. Each vinyl effect has a checkbox. They start on, except Scratch. LP starts unchecked, which leaves that vinyl chain out. The delay line stays in the path either way, and the chain's own fixed delay is matched while LP is off, so switching does not repeat or skip. The box moves on the block where the chain actually switches, including after a needle drop or a finished lift, and it can still be toggled by hand. The other boxes stay as they are. Feedback: basic and Feedback: early start off. Early also turns the base rule on. The suppressor runs on the input before the vinyl effects. De-ess starts off. It reduces a loud 5–9 kHz band by about 6 dB and leaves a low tone alone. Declip starts off. It is first in the chain, after the volume compensation restores the level. Short runs at full scale are rebuilt with a cubic, the signal is lowered by 3 dB so the new peaks fit, and the lookahead is 12 samples. Transients starts off. It boosts attacks by up to 4 dB and leaves a steady tone alone. The crest factor of the output, peak against RMS over about a second, is shown whether or not that box is on. A cream stereo VU meter spans the top of the window, full width, L and R side by side. 0 VU is -18 dBFS. The needles reach 99% in about 300 ms, with about 1.2% overshoot, and a lamp lights above +3 VU or near full scale. It reads the final output, with most of the system volume taken back out, so a 12 dB volume change moves the needles about 1.2 dB. The needle and the side timer are unchanged.

Before the needle is dropped the window plays the input with no vinyl effects, through the same delay as when the chain is on. Needle drop lowers it, pauses the player, turns the LP chain on, and plays a soft low thump plus a short muffled click. That thump and click replace the chain output, so the delay and the LP filters do not lower them. There is no separate crackle burst. The wait (the spinner, default 1.5 seconds) is the lead-in groove: the chain's own surface noise on silence, then the track plays. The Needle slider trims that thump and click, and the lift, from −∞ to +12 dB. 0 dB is the default. Lift needle fades the music and surface noise out over 30 ms and plays a low-passed click and a thump. The LP chain switches off as that lift starts, and the delay brings the clean input out while the lift is playing. A side end and an album change keep the same run-out, including the delay clear and the lift. They run only while LP is on. With LP off, the side timer does not advance and an album change leaves playback running. Play/Pause toggles the player.

A side is 20 minutes, about one side of a 12-inch LP. Single (45) shortens that to 4.5 minutes and sets the platter to 45 rpm, so the scratch comes around every 1.33 seconds instead of 1.8. When the side time has passed, the window does not guess the end of the track. It polls back to back, about one `nowplaying-cli` round trip apart, and the next track runs out the same way as an album change. That run-out estimates how much of the new track is already in the delay. A known elapsed time uses that time, plus half the measured round trip, plus a short margin. If the elapsed time is missing or zero, the estimate is the time since the previous successful poll, plus the whole round trip, plus the margin, and it is never longer than the delay in use (0.2 s, or 0.05 s when a live source was active at startup). It clears that newest part of the delay, so the old album plays out and the new snippet is silence. Capture then stays silent while the needle is still down, and surface noise keeps running like a run-out groove. The window pauses, seeks the new track to 0 when `nowplaying-cli` can, waits the needle delay, and lifts. The chain delays the speakers by 0.2 seconds, or by 0.05 seconds when media-control or the Swift helper is running at startup. Play time, at the bottom, counts down from the value set when the slider is released, up to 7 hours, and the knob eases back toward 0. While it is above zero, a side end or an album change does not pause or lift the needle. At zero the usual rules apply again. The side timer is not reset, so a side that already ran out ends on the next track. The now-playing line prefers `media-control stream`, then the Swift helper, then `nowplaying-cli`. Polling is about once a second until the side has run out. A live source waits for the next JSON line instead. Progress is `elapsedTime` plus the time since that reading's timestamp, times the playback rate. If the timestamp or the rate is missing, the window counts from the last track change it saw.

The first capture still needs the Microphone permission below, because BlackHole is an input.

Closing the window restores the original system output. Ctrl-C does the same, through a shutdown hook. If the process is killed another way, set the output back by hand under System Settings → Sound → Output.

`./gradlew runPlayer --args="--webrtc"` passes flags to the window. Ant passes them the same way as `ant run`: `ant runPlayer -Dargs="--wait 2"`. The class flags are `--blackhole NAME`, `--wait SECONDS` (0 to 30), `--rate R`, `--realtime`, and `--webrtc`.

## Phone browser

`--webrtc` also sends the processed mix to a page on a phone that is on the same Wi-Fi. Build the helper, accept the certificate warning, and tap Listen, as described in [WEB-RTC.md](WEB-RTC.md). Headphones already paired with the phone stay paired there. Without the flag, playback is unchanged.

## Microphone permission

BlackHole is an input. macOS treats recording from it like a microphone. The first capture run asks for permission. Allow the terminal, or `java`, under System Settings → Privacy & Security → Microphone. BlackHole's own FAQ points at that Microphone pane for the recording app. Playback alone does not ask.

## Switch back

Close the player window, or stop Java with Ctrl-C. Both restore the system output that was current when the window opened.

If that restore did not run, set it by hand: System Settings → Sound → Output → the speakers (or the Bluetooth speaker).

AirPlay Receiver can stay on. Turn it off in the same AirDrop & Continuity pane, or in Sharing on Monterey, when you do not want the Mac to show up as an AirPlay target.

## Troubleshooting

Silence. Confirm the system output is BlackHole 2ch, or a Multi-Output Device that includes it. In Audio MIDI Setup, put the BlackHole input and output levels all the way up. That check is in the BlackHole FAQ. Confirm Microphone permission for `java`. Confirm `--input-name` matches the capture name from `--list`, and that something is actually playing.

Wrong sample rate. Set BlackHole and the speakers to 48000 Hz in Audio MIDI Setup, and pass `--rate 48000`. A mismatch is a failed line open, or audio at the wrong speed. Drift correction only trims a few hundred parts per million around the rate the line opened at.

Feedback. The program refuses a BlackHole `--output` and refuses identical input and output names. A howl after that means the system output is the speakers while Java is also writing to them, or a Multi-Output Device includes those speakers. For the LP chain, set the system output to BlackHole only and keep `--output` on the speakers.

Latency. BlackHole's README describes zero additional driver latency. A sketch for telling video players about the delay after BlackHole is in [AV-SYNC.md](AV-SYNC.md). Java still buffers. The line buffer is `--buffer-frames` (default 1024), about 21 ms at 48000 Hz, and the processing block is at most 256 frames, about 5 ms. A Bluetooth speaker adds its own link delay on top of that. Lower `--buffer-frames` if the line still opens cleanly. 256 is the processing block size, so that is the useful floor.

Multi-output glitches. Enable Drift Correction on every device except the clock, and keep the speakers as that clock. BlackHole documents this for aggregate and multi-output devices. The chain's Enter bypass is the A/B check: dry is the input unchanged, wet is the vinyl chain.
