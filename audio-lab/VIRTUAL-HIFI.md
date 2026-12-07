# Virtual hi-fi

Plan only. Nothing here is implemented.

The LP chain today is a handful of effects that already sound like a record. This is the longer version: a playback system with a realistic level at every stage, saved as presets, then checked against the sound that actually leaves the speakers. `VinylFrequencyResponse`, `VinylSaturation`, and the other vinyl processors are the first pieces, not a separate project.

The order is the order of the gear. Each stage is a `Processor`, or a short chain of them:

turntable → tonearm and cartridge → phono preamp → amplifier → speakers → room → calibration

A preset is a combination of those stages and the numbers on them. "1974 bookshelf" and "modern moving-coil, correction on" are two settings of the same chain. A preset named 1974 does not require a wooden sideboard, though the sideboard is still allowed.

## Turntable

Model the platter, not the groove noise. Rotational speed (33⅓, 45, and the odd 78), wow and flutter, and rumble.

`VinylWowFlutter` is already the speed instability. `VinylSurfaceNoise.setRpm` already knows 33⅓ and 45. Rumble is the mechanical low-frequency noise: partly the high-pass already in `VinylFrequencyResponse` (default 30 Hz), partly a small noise source under that corner. The stage gain is how hard the groove is cut, relative to the reference chosen in calibration, not a free-floating trim.

## Tonearm and cartridge

Model the thing that touches the record. Moving-magnet versus moving-coil is mostly output level, plus a slightly different top end. The arm and cartridge resonate somewhere around 8–12 Hz. Mistracking and inner-groove distortion grow as the stylus runs out of room. Stylus wear is that, plus a duller top, so an old needle can sound old without anyone sacrificing a real one.

The resonance is a narrow low-frequency bump, a biquad of the same family as `VinylFrequencyResponse`. Inner-groove distortion is already the side-position control on `VinylSaturation`. Wear turns that up and rolls the top off. Moving-coil output at the pins is much quieter than moving-magnet, so the difference is a gain, with a mild response tilt on top.

## Phono preamp

Model the first amplifier the cartridge sees. The RIAA playback curve, a small mismatch so it is not a perfect inverse of the cutter, a moving-coil step-up (transformer or head amp) in front of a moving-magnet stage, and the preamp's own noise floor.

This is a fixed EQ processor, not the gentle 30 Hz / 12 kHz vinyl filter. The mismatch is a fraction of a decibel or a slightly wrong time constant: audible, and not a graphic equalizer. The step-up is gain plus a little noise, bringing a moving-coil up to the level the RIAA stage expects. The noise floor sits under the music the way `VinylSurfaceNoise` does, but it is amplifier hiss. Specify it in dB relative to that stage's nominal output, so "realistic" is a number.

## Amplifier

Model the power amp, and let it notice the speaker. A tube stage soft-clips and favors even harmonics. A solid-state stage stays cleaner, then clips harder, with more odd harmonics. Output impedance interacts with the speaker's impedance curve, so a high output impedance makes the speaker's bumps show up in the frequency response. A low one mostly does not.

`VinylSaturation` is the first soft clip. It is already asymmetric, so a sine grows a 2nd harmonic. A tube preset uses that, lightly. A solid-state preset uses less of it, and a harder clip only when the level actually runs out. The impedance interaction is an EQ whose shape follows the speaker impedance, scaled by the amp's output impedance. That EQ belongs to the amp and reads the speaker preset, so changing the speaker changes the amp. This is the one place the stages are allowed to know about each other.

## Speakers

Model an era, not a particular driver. A 1970s bookshelf is the example: a lumpy frequency response, a cabinet resonance in the bass, and a top end that gives up early. Keep the model simple.

A few biquads. One for the overall tilt, one for the bass hump, one for the falling top. Not a long convolution of one pair of speakers someone measured in 1978. The preset names the era. The processor stays boring.

## Room

Optional. Early reflections and a short reverb, so the speakers are in a room and not in a textbook. Bypass it when the gear itself is the thing you want to hear.

This is the first stage that is not a tiny filter: a short FIR, or a few delays. Allocate it in the constructor. The audio thread does not get to build a new room per block.

## Calibration

The chain above is a story about gear. Calibration asks whether the real speakers agree.

Measure with a measurement microphone. A log sweep, the way Room EQ Wizard does it, gives the response of everything after the software: the DAC, the amplifier you actually own, the speakers, and the room.

Room correction in the style of Dirac is the last `Processor`. It flattens that measured response, or flattens it only partly if the virtual speakers should remain audible. It runs after the modeled room, because it is correcting the real room, not role-playing one.

Level calibration is what makes "realistic level" mean something. Pick a reference, a line level or an SPL at the mic for a known signal, and set each stage's nominal gain so a full-scale digital sine lands on that reference when the preset's gains are at their marked positions. After that, a phono stage at its normal gain really is at that gain, and a cartridge preset that is quieter really is quieter.

Until that measurement exists, the presets are still useful. They are uncalibrated opinions, which is also how a lot of real hi-fi starts.

## What is already there

- `VinylFrequencyResponse`: rumble high-pass and high-frequency roll-off.
- `VinylMonoBass`: low end summed to mono, with a little high-frequency crosstalk.
- `VinylSaturation`: soft clip and inner-groove distortion.
- `VinylSurfaceNoise`: hiss, crackle, scratch, and rpm.
- `VinylWowFlutter`: wow and flutter.

New stages should be the same kind of object: a `Processor`, constructed with its buffers, and no allocation in `process`. A preset is data, applied through the setters those processors already have.
