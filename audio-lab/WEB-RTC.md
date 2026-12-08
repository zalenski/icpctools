# Phone browser

Plan only. Nothing here is implemented.

The processed mix can go to a page on the phone, and from there into Bluetooth headphones that are already paired with that phone. No re-pairing, and no native app. The aim is the same job as Airfoil, with much less delay.

## Why this came up

An Airfoil test buffered for about 2 seconds, and the stream dropped out from time to time. Airfoil is also not a Core Audio device, so macOS cannot ask it how late it is. Picture and sound cannot be lined up from that number, because the number does not exist.

## What has to move

WebRTC media is SRTP over UDP. TCP is only the ICE and TURN fallback, for a network that will not pass UDP. Data channels are a different stack: SCTP over DTLS over UDP. This path is media, so it is the SRTP one.

On a phone that is on the same Wi-Fi, the pieces are:

- **ICE**, with host candidates for the LAN addresses. STUN and TURN are for talking across the public internet. They are not needed here.
- **DTLS-SRTP**, which keys the media.
- **SDP offer/answer**, carried by a small HTTP endpoint of our own. No external signaling server.
- **Opus** encode of the processed PCM.
- **RTP** packetization of those Opus frames.

The browser side is one page that creates an `RTCPeerConnection`, posts the offer, and plays the remote track.

## Codecs a browser already accepts

Audio, mandatory: Opus and G.711. Opus is the one to send. It is built for this delay, and it hides a lost packet.

Video, if a picture is ever added: VP8 and H.264 are mandatory, VP9 and AV1 are common, and Safari also plays H.265. This plan is audio only.

## Four ways to build it

**Pion, the main track.** A small Go helper, the same shape as the Swift now-playing helper, pointed the other way. Java writes the processed PCM to the helper on stdin, or on a local socket. The helper encodes Opus, serves the page, answers the SDP exchange, and sends the stream. When stdin closes, the helper exits. [Pion](https://github.com/pion/webrtc) is a pure Go WebRTC stack, so the helper is one binary and the browser is the only other peer.

**webrtc-java.** A JNI wrapper around Google's libwebrtc. macOS arm64 is a supported build, so the stack can stay inside the Java process. The cost is that library: it is large, and it brings its own threads and its own build.

**WebSocket, as a first experiment.** Send Opus, or raw PCM, over a WebSocket. An `AudioWorklet` plays it through a jitter buffer we write ourselves. This is the smallest thing that makes a sound. The socket is TCP, so one lost packet stalls every packet behind it. Those stalls show up as spikes.

**WebTransport.** HTTP/3 over QUIC, using datagrams, with Opus decoded in the browser by WebCodecs. Same shape as the WebSocket experiment, and a lost datagram does not block the next one. Safari and iOS support needs a check before this is the path. Further out, the IETF work on RTP over QUIC and on Media over QUIC is the same idea in a standard. Both are early.

## Where it sits in the player

A new output sink, next to the Java Sound outputs (the main device, and Right channel when that is set). It is fed after the DSP chain, from the same block the speakers get.

The phone's playback clock is the clock that matters. The browser jitter buffer, NetEQ in a normal WebRTC stack, time-stretches to stay full. Drift is absorbed there. The adaptive resampling on the Java Sound outputs does not apply to this sink, and this sink does not report a buffer level back into that correction.

## How late it would be

On a good 5 GHz Wi-Fi, a jitter buffer of about 30–50 ms is a reasonable target. Opus framing adds a slice on top of that, and Bluetooth headphones add their own. End to end, 100–200 ms is the range to expect. That is late for a picture, and ordinary for music in headphones.

The spikes come from the radio, not from the codec:

- A phone's Wi-Fi power save wakes on the beacon. DTIM intervals of 100–300 ms are common, and a packet that arrives while the radio is asleep waits for the next wake.
- Apple devices hop off the network for AWDL, the radio time AirDrop and some Continuity features use. Each hop is a gap.
- Background scans and rate adaptation do the same thing, briefly, while the radio looks for a better channel or a lower rate.

WMM can mark the stream as voice or video, which raises its priority in the access point. The airtime is still shared. Wi-Fi 6 adds target wake time and OFDMA, which schedule who transmits. Wi-Fi 7 adds multi-link operation and restricted target wake time, which can reserve a slice of that schedule. Wi-Fi 8 (802.11bn) aims at reliability, including fewer of these gaps. The wired version of a reserved clock is AVB/TSN with PTP, which is what Dante and AES67 run on. None of that is required to try the page. It is the ceiling on how steady a wireless hop can be.

## Still open

Two questions are unanswered, and both matter before this is worth building.

Does iOS Safari keep a WebRTC audio track running while the screen is locked, or while the page is in the background? If the phone sleeps the page, the headphones go quiet and the experiment is over.

The browser will not tell macOS how long its buffer is. The same gap that made Airfoil useless for picture sync is still there. Headphones on the phone are the use. Lining a video up with this sink is not.
