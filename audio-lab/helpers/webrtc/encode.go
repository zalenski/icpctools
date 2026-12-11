package main

import (
	"fmt"
	"time"

	opus "gopkg.in/hraban/opus.v2"
)

const (
	sampleRate    = 48000
	frameSamples  = 960 // 20 ms at 48 kHz. Opus accepts this size.
	frameDuration = 20 * time.Millisecond
	opusBitrate   = 96000
)

// opusEncoder turns one PCM frame into one Opus packet.
// libopus is not safe to call from two goroutines on the same encoder.
type opusEncoder struct {
	channels int
	enc      *opus.Encoder
	packet   []byte
}

func newOpusEncoder(channels int) (*opusEncoder, error) {
	if channels != 1 && channels != 2 {
		return nil, fmt.Errorf("channels must be 1 or 2")
	}
	enc, err := opus.NewEncoder(sampleRate, channels, opus.AppAudio)
	if err != nil {
		return nil, err
	}
	if err := enc.SetBitrate(opusBitrate); err != nil {
		return nil, err
	}
	if err := enc.SetComplexity(5); err != nil {
		return nil, err
	}
	if err := enc.SetInBandFEC(true); err != nil {
		return nil, err
	}
	if err := enc.SetPacketLossPerc(5); err != nil {
		return nil, err
	}
	if err := enc.SetDTX(false); err != nil {
		return nil, err
	}
	return &opusEncoder{
		channels: channels,
		enc:      enc,
		packet:   make([]byte, 4000),
	}, nil
}

// Encode returns the Opus packet for this frame. The slice is valid until the next call.
func (e *opusEncoder) Encode(frame []int16) ([]byte, error) {
	if e == nil || e.enc == nil {
		return nil, fmt.Errorf("encoder is not initialized")
	}
	want := frameSamples * e.channels
	if len(frame) != want {
		return nil, fmt.Errorf("frame has %d samples, want %d", len(frame), want)
	}
	n, err := e.enc.Encode(frame, e.packet)
	if err != nil {
		return nil, err
	}
	if n <= 0 {
		return nil, fmt.Errorf("opus wrote no bytes")
	}
	return e.packet[:n], nil
}
