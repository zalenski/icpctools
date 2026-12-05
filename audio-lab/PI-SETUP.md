# Raspberry Pi setup

Raspberry Pi 5, Raspberry Pi OS 64-bit (Bookworm), administered over SSH. Four stages: Bluetooth speakers, AirPlay into PipeWire with no Java, stop that service, then Java. A later section pairs a second speaker and splits the stereo block across the two. Build Shairport Sync and NQPTP from source only when you want AirPlay 2; that is the addendum.

Commands assume the SSH user is the one that owns the PipeWire session. A `#` prompt means root (`sudo`).

Checked against Shairport Sync `master` at `7ce90d89` (5.6.3) and NQPTP `main` at `ab8fb674` (1.2.9). The multiple-speaker commands were checked against BlueZ `doc/bluetoothctl.rst`, PipeWire's `pw-cat`, `pw-cli`, `pw-dump`, and combine-stream manuals, and the Raspberry Pi 5 announcement. Re-read those files if upstream has moved.

## 1. Bluetooth speaker

The Bookworm desktop image already runs PipeWire and WirePlumber in the user session. The Lite image does not. On Lite:

```bash
sudo apt install pipewire wireplumber pipewire-pulse
sudo apt install pipewire-alsa
```

`pipewire-pulse` is the PulseAudio-compatible socket. `pipewire-alsa` makes the default ALSA device PipeWire, which `speaker-test` uses.

BlueZ is the controller. Pair once:

```bash
bluetoothctl
```

```text
power on
agent on
default-agent
scan on
pair AA:BB:CC:DD:EE:FF
trust AA:BB:CC:DD:EE:FF
connect AA:BB:CC:DD:EE:FF
scan off
quit
```

Replace the address with the one `scan on` printed.

```bash
wpctl status
```

The speaker should appear under Sinks. Note its id.

```bash
speaker-test -c 2 -t wav
```

```bash
pw-play /usr/share/sounds/alsa/Front_Center.wav
```

`speaker-test` is in `alsa-utils`. The WAV is installed with that package. `pw-play` plays to the default PipeWire sink.

After a reboot the speaker comes back only if it was trusted and a user session is running WirePlumber. `trust` is the BlueZ part. WirePlumber's normal policy then connects a trusted A2DP device. On a headless Pi the session is not running until you log in, unless linger is on (stage 4).

Check after reboot:

```bash
bluetoothctl info AA:BB:CC:DD:EE:FF
wpctl status
```

`Trusted: yes` and `Connected: yes` is the healthy pair. If it is trusted but idle:

```bash
bluetoothctl connect AA:BB:CC:DD:EE:FF
```

Codec: take the sink id from `wpctl status` and inspect that node.

```bash
wpctl inspect <id>
```

`<id>` is the sink number from `wpctl status`. Look for `api.bluez5.codec`. Typical values are `sbc`, `sbc_xq`, `aac`, `aptx`, or `ldac`. The same block lists the rest of the BlueZ properties if the name differs on your WirePlumber.

## 2. AirPlay, no Java

This stage proves Mac or iPhone to Shairport Sync to PipeWire to the Bluetooth speaker. Use the source build in the addendum, or a distro package if you only need a quick classic-AirPlay check.

Shairport Sync must be a user service when PipeWire or PulseAudio is the sound server. The official installer, from the build directory, is:

```bash
sh user-service-install.sh --dry-run
sh user-service-install.sh
```

The config file for a build with `--sysconfdir=/etc` is `/etc/shairport-sync.conf`. The sample next to it is `shairport-sync.conf.sample`. Set the name, and send audio to PipeWire:

```text
general =
{
  name = "Listening Room";
  output_backend = "pipewire";
};
```

`output_backend = "pipewire"` needs a build with `--with-pipewire`. If that flag was not used, leave the backend on `alsa`. On this OS the default ALSA device is PipeWire, which is the path the upstream flags document describes.

Restart the user service after editing the file:

```bash
systemctl --user restart shairport-sync
```

The AirPlay name should show on a Mac or iPhone. Play something. `wpctl status` should show a Shairport stream, and the speaker should play it. `shairport-sync -V` prints the feature string (`AirPlay2` means NQPTP and AirPlay 2 are in the binary).

## 3. Stop Shairport, keep NQPTP

Java will start its own `shairport-sync`. Two copies use the same AirPlay name and port (5000 for classic AirPlay, 7000 for AirPlay 2) and one of them fails.

```bash
systemctl --user disable --now shairport-sync
```

Leave NQPTP running. It is a system service, and the Java copy still needs it for AirPlay 2 timing.

```bash
systemctl status nqptp
```

Do not `stop` or `disable` `nqptp`.

## 4. Java

`audio-lab` has no separate AirPlay main yet. The pieces are already in the library:

- `AudioProcess.shairportStdout()` is `shairport-sync -o stdout`.
- `StreamSource` reads that raw PCM.
- The vinyl `Processor`s run in a `ProcessorChain`.
- `StreamSink` writes PCM to a `pw-play` child.
- `AudioProcess.pwPlay(format, encoding)` builds that command.
- `AudioRunner` loops read, chain, write. The `float[]` block is allocated once.

`-o stdout` selects the stdout backend for that process. The `stdout` group in `/etc/shairport-sync.conf` still supplies the rate and format. The binary must be built with `--with-stdout`, or that backend is missing. `shairport-sync -h` lists the backends that were compiled in.

### Formats

Current `scripts/shairport-sync.conf` on the commit above, stdout section:

| Build | Default rate | Default format | Channels |
| --- | --- | --- | --- |
| Classic AirPlay | 44100 | `S16_LE` | 2 |
| AirPlay 2 | 48000 | `S32_LE` | 2 |

Stdout and the pipe backend are static by default: nothing in the byte stream says the format changed. If `output_rate` or `output_format` is `"auto"` or a list, Shairport Sync may switch to follow the input and not tell the reader. Pin one rate, one format, and one channel count.

`audio-lab` reads `s16le`, `s32le`, and `f32le`. For AirPlay 2, pin `S32_LE`. That is the stdout default, and Shairport Sync's own format selection uses the deepest format while volume control is active (`scripts/shairport-sync.conf`, "Format Selection"). Stdout has no mixer, so that volume is applied in software. A 32-bit sample keeps more of the source after the attenuation. `S16_LE` stays the fallback: it is the classic AirPlay default, and it is what to use when a later stage cannot take 32-bit PCM.

There is no resampler, so the Java `AudioFormat` must use the same rate and two channels. The library default is 48000 Hz stereo, which matches an AirPlay 2 build pinned to `S32_LE`. A classic build defaults to 44100 Hz `S16_LE`, so pass 44100 and `s16le` on that path.

```text
stdout =
{
  output_rate = 48000;
  output_format = "S32_LE";
  output_channels = 2;
};
```

Use `44100` and `"S16_LE"` in both places if you pin classic AirPlay instead.

`pw-play` for the AirPlay 2 pin, which is what `AudioProcess.pwPlay` emits for `S32LE` at 48000 Hz stereo:

```bash
pw-play --raw --format s32 --rate 48000 --channels 2 -
```

The Java side is `PcmEncoding.S32LE` with `new AudioFormat(48000, 2)`. `ListenDemo` takes `--encoding s32le`. The `S16_LE` fallback is `--format s16` with `PcmEncoding.S16LE`. `f32` is for `F32LE` only. Do not point it at Shairport's integer stdout.

### Install and run

The Gradle `application` plugin is applied, so `installDist` exists. From `audio-lab`:

```bash
./gradlew installDist
```

That writes `build/install/audio-lab/bin/audio-lab`. The script's main class is `audiolab.ListenDemo` (the Java Sound demo), not an AirPlay pipeline. `./gradlew run` starts the same class:

```bash
./gradlew run --args="--list"
```

The Ant jar is the same main class: `java -jar build/ant/audio-lab.jar`.

### User service

PipeWire is per user, so this is a user unit, not a system unit. Linger starts that user session at boot without a login. That is also what makes the Bluetooth speaker reconnect on a headless Pi.

```bash
sudo loginctl enable-linger "$USER"
mkdir -p ~/.config/systemd/user
```

`~/.config/systemd/user/audio-lab.service`:

```ini
[Unit]
Description=audio-lab
After=pipewire.service wireplumber.service
Wants=pipewire.service wireplumber.service

[Service]
ExecStart=%h/audio-lab/build/install/audio-lab/bin/audio-lab
Restart=on-failure

[Install]
WantedBy=default.target
```

`%h` is the user's home. This `ExecStart` is ListenDemo. Point it at the AirPlay main when one exists, and stop the Shairport user service first so the name and port are free. NQPTP stays up.

```bash
systemctl --user daemon-reload
systemctl --user enable --now audio-lab.service
systemctl --user status audio-lab.service
```

## Multiple speakers

Pair the second speaker the same way as stage 1: `power on`, `agent on`, `default-agent`, `scan on`, then `pair`, `trust`, and `connect`. Do one speaker at a time. Two speakers of the same model share a product name. The MAC is what tells them apart. `devices` lists every address, and `info` prints one device:

```text
devices
info AA:BB:CC:DD:EE:01
```

`set-alias` writes the BlueZ device `Alias`. It applies to the current device, which `connect` sets, and only inside that same `bluetoothctl` session. A later process that only runs `set-alias` has no current device. `system-alias` names the controller.

```text
connect AA:BB:CC:DD:EE:01
set-alias Left-Speaker
connect AA:BB:CC:DD:EE:02
set-alias Right-Speaker
quit
```

That sequence is what current BlueZ `client/main.c` does: a successful `connect` becomes the default device, and `set-alias` fails with "No device connected" when there is none. The command names are in `doc/bluetoothctl.rst`.

PipeWire's node name is the string `pw-play --target` accepts, along with the object serial. The `pw-cat` manual says `--target` is `auto`, `0`, or a node name or object serial. `wpctl status` shows descriptions. `-n` shows names. `inspect` prints `node.name` and `object.serial` for one id.

```bash
wpctl status -n
wpctl inspect <id>
```

`pw-cli` and `pw-dump` see the same graph. `list-objects` and `info` are the documented `pw-cli` commands. `pw-dump` prints JSON.

```bash
pw-cli list-objects Node
pw-cli info <id>
pw-dump
```

WirePlumber's Bluetooth sinks are commonly named `bluez_output.AA_BB_CC_DD_EE_01.1`, with the MAC in the name and the alias in the description. Read the name from `wpctl status -n` on the machine. The suffix above is the usual pattern, and it was not observed on a Pi for this page.

`SplitSpeakerSink` takes the stereo block, writes the left channel to one sink, and writes the right channel to another. Each output is mono, or a stereo duplicate of that channel. Each side has a delay on a buffer allocated up front, in samples or milliseconds, and the delay can move while audio is running. `ListenDemo` starts the two players:

```bash
./gradlew run --args="--encoding s32le --left-target bluez_output.AA_BB_CC_DD_EE_01.1 --right-target bluez_output.AA_BB_CC_DD_EE_02.1 --left-delay-ms 0 --right-delay-ms 20"
```

`--split-mono` sends one channel to each `pw-play`. The default duplicates the channel into a stereo stream. `--left-delay-ms` and `--right-delay-ms` are the starting delays, up to two seconds.

A fixed delay removes a fixed offset between the speakers. The two Bluetooth links still have their own clocks, so the offset can walk. PipeWire's alternative is one sink that fans out to both devices: `libpipewire-module-combine-stream` with `combine.mode = sink`. `combine.latency-compensate` inserts delay buffers so the streams match the latency PipeWire reports. That is the upstream description of the option. This page did not measure whether those buffers hold Bluetooth clocks together over a long track. The PulseAudio name for this idea is combine-sink. On PipeWire the module above is the one the manual describes. `pipewire-pulse` may still accept the old module name; that was not tried here.

Two A2DP streams are two continuous transfers on 2.4 GHz. The Raspberry Pi 5 announcement says the board keeps the Pi 4's Infineon CYW43455, which provides dual-band 802.11ac Wi-Fi and Bluetooth 5.0. The CYW43455 datasheet describes a single antenna shared by Bluetooth and WLAN, and coexistence hardware so the two can run together. The Pi 5 product brief lists the same Wi-Fi and Bluetooth versions and does not repeat the chip name.

A USB Bluetooth dongle is a second controller, so the second stream can leave the onboard radio. `list` shows the controllers. `select` makes one of them the default. Pair the second speaker only after that `select`, with the same scan, pair, trust, and connect steps.

```bash
bluetoothctl list
```

```text
select AA:BB:CC:DD:EE:D0
show
```

`show` with no address prints the controller you selected.

This page did not measure how many A2DP streams the onboard controller can carry, what bitrate those streams use, or which dongle chipsets work. Community notes often put one stream on each controller. That is a report, and it is not a Raspberry Pi specification. The onboard radio still shares its antenna with Wi-Fi. A Pi joined to a 2.4 GHz network is the coexistence case the CYW43455 is built for. 5 GHz Wi-Fi, or Ethernet, leaves 2.4 GHz to Bluetooth. That arrangement was not measured here either.

## Addendum: AirPlay 2 from source

Follow upstream rather than this page if they disagree. The pages are [BUILD.md](https://github.com/mikebrady/shairport-sync/blob/master/BUILD.md) and the [NQPTP README](https://github.com/mikebrady/nqptp/blob/main/README.md). Flags below are from [CONFIGURATION FLAGS.md](https://github.com/mikebrady/shairport-sync/blob/master/CONFIGURATION%20FLAGS.md) at the same Shairport commit. `--with-systemd` in older notes is now `--with-systemd-startup`.

Bookworm is Debian 12. Upstream's extra `systemd-dev` package is for Debian 13 (Trixie) and Ubuntu 24.10 or later. Do not install it here unless you have moved off Bookworm, and then only after the dry run upstream asks for.

### Remove a distro copy

A packaged `shairport-sync` holds the same name and ports.

```bash
which shairport-sync
sudo systemctl disable --now shairport-sync
sudo apt remove shairport-sync
```

Also delete leftover units if a previous source install left them (`/etc/systemd/system/shairport-sync.service`, `/lib/systemd/system/shairport-sync.service`, and the user units listed in BUILD.md), then:

```bash
sudo systemctl daemon-reload
```

Reboot if you actually removed an old install. Upstream asks for that before building.

### Dependencies

AirPlay 2 list from BUILD.md for Debian / Raspberry Pi OS / Ubuntu:

```bash
sudo apt update
sudo apt install --no-install-recommends \
  build-essential git autoconf automake libtool \
  libpopt-dev libconfig-dev libasound2-dev \
  avahi-daemon libavahi-client-dev libssl-dev \
  libsoxr-dev libplist-dev libsodium-dev \
  uuid-dev libgcrypt-dev xxd libplist-utils \
  libavutil-dev libavcodec-dev libavformat-dev
```

`--with-pipewire` also needs the development package configure.ac asks for:

```bash
sudo apt install --no-install-recommends libpipewire-0.3-dev
```

That flag requires `libpipewire-0.3` 1.0.5 or newer, and the symbol `pw_stream_queue_buffer`. If `./configure` stops there, drop `--with-pipewire` and keep `--with-alsa`. PipeWire still provides the default ALSA device.

### NQPTP

System service. It owns UDP ports 319 and 320. Raspberry Pi OS does not enable a firewall by default; if you add one, those ports must be open both ways. Nothing else may bind them.

```bash
git clone https://github.com/mikebrady/nqptp.git
cd nqptp
autoreconf -fi
./configure --with-systemd-startup
make
sudo make install
sudo systemctl enable nqptp
sudo systemctl start nqptp
```

Updating an existing install is `sudo systemctl restart nqptp`, then restart Shairport Sync if it is already running. First install of NQPTP on a machine that already runs Shairport Sync is the same restart, after `start`.

### Shairport Sync

```bash
git clone https://github.com/mikebrady/shairport-sync.git
cd shairport-sync
autoreconf -fi
```

`--with-airplay-2`, `--with-stdout`, and `--with-systemd-startup` are the ones this setup needs. `--with-pipewire` is optional, as above. `--with-alsa` stays so the pre-Java test still has a backend if PipeWire's library is too old. `--sysconfdir=/etc` puts the config in `/etc`.

```bash
./configure --sysconfdir=/etc --with-alsa \
  --with-soxr --with-avahi --with-ssl=openssl \
  --with-systemd-startup --with-airplay-2 \
  --with-stdout --with-pipewire
make
sudo make install
```

`--with-ssl=openssl` and `--with-avahi` are required for AirPlay 2. Omit `--with-pipewire` if configure rejected the library. `make clean` before `make` only when you are rebuilding an old tree.

Check the binary, then install the user service:

```bash
shairport-sync -V
shairport-sync -h
sh user-service-install.sh
```

`-h` must list `stdout`. `-V` should include `AirPlay2`.

In `/etc/shairport-sync.conf` set `general.name`, `general.output_backend` for the pre-Java test, and the pinned `stdout` group from stage 4. `make install` writes a config only if one is not already there, and always writes `shairport-sync.conf.sample`.

Wi-Fi power save drops AirPlay connections. Upstream's example, if the interface is `wlan0`:

```bash
sudo iw dev wlan0 set power_save off
```

`iw dev` prints the real name.

## Links

- [Shairport Sync](https://github.com/mikebrady/shairport-sync)
- [BUILD.md](https://github.com/mikebrady/shairport-sync/blob/master/BUILD.md)
- [CONFIGURATION FLAGS.md](https://github.com/mikebrady/shairport-sync/blob/master/CONFIGURATION%20FLAGS.md)
- [NQPTP](https://github.com/mikebrady/nqptp)
- [PipeWire](https://pipewire.org/)
- [pw-cat](https://docs.pipewire.org/page_man_pw-cat_1.html) (`pw-play --target`)
- [pw-cli](https://docs.pipewire.org/page_man_pw-cli_1.html)
- [pw-dump](https://docs.pipewire.org/page_man_pw-dump_1.html)
- [combine-stream](https://docs.pipewire.org/page_module_combine_stream.html)
- [wpctl](https://pipewire.pages.freedesktop.org/wireplumber/man/wpctl.html)
- [WirePlumber](https://pipewire.pages.freedesktop.org/wireplumber/)
- [BlueZ](https://github.com/bluez/bluez)
- [bluetoothctl](https://github.com/bluez/bluez/blob/master/doc/bluetoothctl.rst)
- [Raspberry Pi 5 announcement](https://www.raspberrypi.com/news/introducing-raspberry-pi-5/)
- [Raspberry Pi 5 product brief](https://pip.raspberrypi.com/categories/892-raspberry-pi-5)
- [CYW43455 datasheet](https://www.infineon.com/assets/row/public/documents/30/49/infineon-cyw43455-datasheet-en.pdf)
- [Raspberry Pi OS](https://www.raspberrypi.com/documentation/computers/os.html)

`https://www.bluez.org/` returned HTTP 500 from the network this was checked on, so the BlueZ link is the project repository.
