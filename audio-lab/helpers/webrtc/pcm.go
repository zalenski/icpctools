package main

import (
	"encoding/binary"
	"fmt"
)

// FrameReader splits a little-endian s16le stream into fixed Opus frames.
// A frame is frameSamples per channel, interleaved. A trailing partial frame
// stays buffered until the rest arrives. The caller owns each returned slice.
type FrameReader struct {
	channels     int
	frameSamples int
	frameBytes   int
	pending      []byte
}

func NewFrameReader(channels, frameSamples int) (*FrameReader, error) {
	if channels != 1 && channels != 2 {
		return nil, fmt.Errorf("channels must be 1 or 2")
	}
	if frameSamples <= 0 {
		return nil, fmt.Errorf("frameSamples must be positive")
	}
	return &FrameReader{
		channels:     channels,
		frameSamples: frameSamples,
		frameBytes:   frameSamples * channels * 2,
	}, nil
}

// Push appends pcm and returns every complete frame it finished.
func (r *FrameReader) Push(pcm []byte) ([][]int16, error) {
	if r == nil || r.frameBytes <= 0 {
		return nil, fmt.Errorf("frame reader is not initialized")
	}
	if len(pcm) == 0 {
		return nil, nil
	}
	r.pending = append(r.pending, pcm...)
	var frames [][]int16
	for len(r.pending) >= r.frameBytes {
		frame := make([]int16, r.frameSamples*r.channels)
		chunk := r.pending[:r.frameBytes]
		for i := 0; i < len(frame); i++ {
			frame[i] = int16(binary.LittleEndian.Uint16(chunk[i*2:]))
		}
		frames = append(frames, frame)
		// Copy the tail off the accumulated buffer so a long stream does not
		// keep every byte read so far.
		rest := make([]byte, len(r.pending)-r.frameBytes)
		copy(rest, r.pending[r.frameBytes:])
		r.pending = rest
	}
	return frames, nil
}

// Buffered is the number of leftover bytes, not yet a whole frame.
func (r *FrameReader) Buffered() int {
	if r == nil {
		return 0
	}
	return len(r.pending)
}
