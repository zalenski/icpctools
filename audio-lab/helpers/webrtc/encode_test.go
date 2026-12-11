package main

import (
	"math"
	"testing"

	opus "gopkg.in/hraban/opus.v2"
)

func TestOpusRoundTripKeepsATone(t *testing.T) {
	enc, err := newOpusEncoder(1)
	if err != nil {
		t.Fatal(err)
	}
	dec, err := opus.NewDecoder(sampleRate, 1)
	if err != nil {
		t.Fatal(err)
	}
	pcm := make([]int16, frameSamples)
	decoded := make([]int16, frameSamples)
	var heard bool
	for frame := 0; frame < 8; frame++ {
		for i := 0; i < frameSamples; i++ {
			t := float64(frame*frameSamples+i) / float64(sampleRate)
			pcm[i] = int16(0.4 * 32767 * math.Sin(2*math.Pi*440*t))
		}
		packet, err := enc.Encode(pcm)
		if err != nil {
			t.Fatal(err)
		}
		if len(packet) < 2 {
			t.Fatalf("short packet %d", len(packet))
		}
		n, err := dec.Decode(packet, decoded)
		if err != nil {
			t.Fatal(err)
		}
		if n <= 0 {
			t.Fatal("decoder wrote nothing")
		}
		if peak(decoded[:n]) > 2000 {
			heard = true
		}
	}
	if !heard {
		t.Fatal("decoded tone stayed quiet")
	}
	if _, err := enc.Encode([]int16{1}); err == nil {
		t.Fatal("expected a short frame to fail")
	}
}

func peak(samples []int16) int {
	max := 0
	for _, sample := range samples {
		v := int(sample)
		if v < 0 {
			v = -v
		}
		if v > max {
			max = v
		}
	}
	return max
}
