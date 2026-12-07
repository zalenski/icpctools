# Mac setup

Apple Silicon Mac, macOS Monterey or later. The LP chain runs in Java on the Mac. Music comes from an iPhone over AirPlay, or from an app on the Mac. Both land on BlackHole. Java reads that device and plays the processed audio on the real speakers.

[BlackHole](https://github.com/ExistentialAudio/BlackHole) is a virtual loopback driver. The install line and the behavior below are from its [README](https://github.com/ExistentialAudio/BlackHole/blob/master/README.md) and the [multi-output guide](https://github.com/ExistentialAudio/BlackHole/wiki/Getting-Started:-Creating-a-Multi-Output-Device). AirPlay Receiver follows Apple's [Continuity requirements](https://support.apple.com/en-us/108046) and the [AirDrop & Continuity settings](https://support.apple.com/guide/mac-help/change-airdrop-continuity-settings-mchl6a407f99/mac). This page was not run on a Mac, so the mixer name in the example is a placeholder. Copy the names `./gradlew run --args="--list"` prints.

## Install BlackHole

Close other audio apps, then:

```bash
brew install blackhole-2ch
```

Restart if the installer asks. The device name is `BlackHole 2ch`. Homebrew also has `blackhole-16ch` and `blackhole-64ch`. This setup uses the stereo build.

## AirPlay Receiver

The iPhone and the Mac need to be on the same Wi-Fi. Sign both into the same Apple Account if you want the "Current User" allow-list.

macOS Ventura or later: System Settings → General → AirDrop & Continuity. On some versions that pane is named AirDrop & Handoff. Turn on AirPlay Receiver. Set "Allow AirPlay for" to Current User, or to Anyone on the Same Network.

macOS Monterey: System Preferences → Sharing → AirPlay Receiver.

On the iPhone, open Control Center, tap the AirPlay button, and choose this Mac. The Mac plays that stream through its current system output, so set that output first.

Music that already plays on the Mac, from Music or a browser, uses the same system output. No AirPlay step is required for that.

## Send the dry signal into BlackHole

For the LP chain, the system output should be BlackHole alone. You then hear only what Java plays.

System Settings → Sound → Output → BlackHole 2ch.

Open Audio MIDI Setup (Spotlight: Audio MIDI Setup). Select BlackHole 2ch and set the format to 48000 Hz, 2 channels. Select the speakers, or the Bluetooth speaker, and set the same format. `audio-lab` does not resample. The Java default is 48000 Hz stereo, and the line open follows that rate.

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

## Microphone permission

BlackHole is an input. macOS treats recording from it like a microphone. The first capture run asks for permission. Allow the terminal, or `java`, under System Settings → Privacy & Security → Microphone. BlackHole's own FAQ points at that Microphone pane for the recording app. Playback alone does not ask.

## Switch back

Stop Java with Ctrl-C.

System Settings → Sound → Output → the speakers (or the Bluetooth speaker).

AirPlay Receiver can stay on. Turn it off in the same AirDrop & Continuity pane, or in Sharing on Monterey, when you do not want the Mac to show up as an AirPlay target.

## Troubleshooting

Silence. Confirm the system output is BlackHole 2ch, or a Multi-Output Device that includes it. In Audio MIDI Setup, put the BlackHole input and output levels all the way up. That check is in the BlackHole FAQ. Confirm Microphone permission for `java`. Confirm `--input-name` matches the capture name from `--list`, and that something is actually playing.

Wrong sample rate. Set BlackHole and the speakers to 48000 Hz in Audio MIDI Setup, and pass `--rate 48000`. A mismatch is a failed line open, or audio at the wrong speed. There is no resampler in this project.

Feedback. The program refuses a BlackHole `--output` and refuses identical input and output names. A howl after that means the system output is the speakers while Java is also writing to them, or a Multi-Output Device includes those speakers. For the LP chain, set the system output to BlackHole only and keep `--output` on the speakers.

Latency. BlackHole's README describes zero additional driver latency. Java still buffers. The line buffer is `--buffer-frames` (default 1024), about 21 ms at 48000 Hz, and the processing block is at most 256 frames, about 5 ms. A Bluetooth speaker adds its own link delay on top of that. Lower `--buffer-frames` if the line still opens cleanly. 256 is the processing block size, so that is the useful floor.

Multi-output glitches. Enable Drift Correction on every device except the clock, and keep the speakers as that clock. BlackHole documents this for aggregate and multi-output devices. The chain's Enter bypass is the A/B check: dry is the input unchanged, wet is the vinyl chain.
