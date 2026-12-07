# Time stretch

Plan only. Nothing here is implemented. The goal is to change playback speed and keep the pitch, with attacks that still sound like attacks. Both methods below should be built far enough to compare. Pick one after listening, not before.

Speed is a multiplier on playback rate. `0.5×` lasts twice as long, `2×` lasts half as long. Pitch stays where it was.

## The problem

Two classic tools already keep pitch while changing speed, and both damage transients.

**WSOLA** (waveform similarity overlap-add) repeats or skips short grains and crossfades them where the waveform already matches. On a steady note that works. On a hit, the same attack sits in two overlapping grains, so the listener hears it twice: a doubled kick, a doubled consonant, a piano hammer that flutters. The crossfade is what makes the second copy audible.

A **plain phase vocoder** takes a short-time Fourier transform, moves the frames closer together or farther apart, and resynthesizes. Bin frequencies stay put, so pitch stays put. An attack is shorter than the analysis window, so its energy is spread across that window and comes back as a soft smear. Between frames the vocoder predicts phase as if the sound were a steady partial. A click does not follow that prediction, and the residual sounds hollow and phasy, especially on voice and on anything bright.

Sustained strings and flutes expose the other failure: a method that only watches for hits can still warble a long note if the phase estimate drifts.

## Approach A: separate, then stretch

Harmonic–percussive separation, then a different stretch for each part. Fitzgerald (2010) splits a magnitude spectrogram with two median filters. A median along time keeps the horizontal ridges (harmonics) and rejects short bursts. A median along frequency keeps the vertical stripes (hits) and rejects ridges. The two filtered spectrograms become masks. Driedger, Müller, and Ewert (2014), "Improving time-scale modification of music signals using harmonic-percussive separation", use that split for time scaling.

- Stretch the harmonic part with a phase vocoder that locks phase across the bins of each partial (phase locking), so a held note stays one tone instead of a chorus.
- Leave the percussive part at its original length. Find each onset, move that onset to the scaled time, and drop the original hit there. Join it with WSOLA or a short overlap-add so the splice does not click. The hit itself is not stretched, so it cannot smear, and it is placed once, so it cannot double.

This is the method to try when the mix really does separate into tones plus hits (drums, piano, a lot of pop). It costs a non-causal median over several frames, and a sound that is both (a distorted guitar, a sung consonant) can be torn in half.

## Approach B: reset phase at the attack

Stay in one phase vocoder, and fix the frames that contain an onset. Röbel (2003) detects those frames and resets the phase there.

- Spectral flux: frame-to-frame increase in magnitude, summed across bins. A hit lights up many bins at once.
- High-frequency content: the same flux, weighted toward high bins, because attacks carry more highs than the note that follows.
- At a detected onset, drop the predicted phase and use the analysis phase of that frame. Lock the nearby bins to it so the impulse reconstructs as a short click. Between onsets, run the ordinary vocoder, with the same phase locking as in approach A, so sustains stay clean.

This keeps one stream and one resynthesis. It lives or dies on the detector: a missed onset smears, a false one resets a steady tone and adds a tick. Speech plosives and quiet ghost notes are the hard cases.

## Evaluation

Run both approaches on the same clips, at `0.5×`, `0.8×`, `1.25×`, and `2×`. Include `1×` as a sanity check: the output should be the input, delayed only by the algorithm.

Test material, a few short takes of each:

- Speech with the plosives `p`, `t`, and `k` in stressed position.
- Drums: kick, snare, and a short groove with hi-hats.
- Piano: single notes, then a chordal phrase.
- Sustained strings and flute, including vibrato and a slow attack. These should not gain clicks or pitch drift.

Listen A/B, same clip and same speed, among approach A, approach B, and [Rubber Band](https://breakfastquay.com/rubberband/) in its crisp transient setting (`rubberband --crisp` at a high level). Rubber Band is the reference, not the implementation. Notes to write down: doubled attacks, smear at the start of the note, phasiness on the sustain, pitch wobble, and whether a flute still sounds like a flute.

Two cheap measurements, on onsets marked by hand:

- **Sharpness.** Rise time of the energy envelope from 10% to 90% of the peak. Compare with the same onset in the original. A preserved attack stays close to that original width. A smeared one grows.
- **Spread.** Fraction of the onset's high-frequency energy that falls outside a short gate (about 10 ms) around the marked time. A doubled attack shows a second peak inside the analysis window; count those.

No need for a trained model. The numbers are there to stop a method that sounds fine on one guitar from winning on drums.

## Real time

Slowing a live stream down is possible. AirPlay and BlackHole deliver one second of audio per wall-clock second, and the speakers take one second per wall-clock second. At `0.5×` the stretcher only needs half of what arrived, so the rest sits in a buffer. That buffer grows for as long as the stream runs, and the sound falls further behind "now". Stopping the stretch, or catching up by briefly playing faster, is a product decision, not something the algorithm does by itself.

Speeding a live stream up is not possible from a real-time source. At `2×` every second of output needs two seconds of input, and AirPlay or the system device will not produce them early. The source has to run faster than real time: a file, or anything else that can be read ahead or seeked.

Latency is separate from that growing buffer, and it is fixed:

- The analysis window (on the order of 2048–4096 samples at 48 kHz, about 40–85 ms) plus the synthesis overlap.
- Lookahead of a few hops so a flux peak can be confirmed before the phase reset is applied.
- For approach A, half the median-filter length, because the harmonic and percussive masks look both ways in time.

A `Processor` in this project rewrites one block in place and returns the same number of frames. Time stretch changes how many output frames come from each input frame, so it does not fit there. The fit is an `AudioSource` that wraps another source. The runner still asks for a fixed output block. The wrapper pulls however many input frames the speed requires, stretches, and fills that block. For anything faster than `1×`, the wrapped source has to be a file or another seekable source. A live source is only wrapped for speeds at or below `1×`, and the caller has to accept the growing delay.

The vinyl chain stays downstream, on the already stretched blocks, and still does not allocate on the audio thread. The stretcher may allocate its FFT and its input queue in the constructor. The read path should reuse those buffers.
