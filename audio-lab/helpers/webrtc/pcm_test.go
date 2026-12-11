package main

import (
	"encoding/binary"
	"testing"
)

func TestFrameReaderSplitsAcrossPushes(t *testing.T) {
	// Stereo frames of 4 samples per channel: 8 int16 values, 16 bytes.
	reader, err := NewFrameReader(2, 4)
	if err != nil {
		t.Fatal(err)
	}
	first, err := reader.Push(leInts([]int16{1, 2, 3}))
	if err != nil {
		t.Fatal(err)
	}
	if len(first) != 0 {
		t.Fatalf("partial push produced %d frames", len(first))
	}
	if reader.Buffered() != 6 {
		t.Fatalf("buffered %d", reader.Buffered())
	}
	second, err := reader.Push(leInts([]int16{4, 5, 6, 7, 8, 9}))
	if err != nil {
		t.Fatal(err)
	}
	if len(second) != 1 {
		t.Fatalf("frames %d", len(second))
	}
	if !sameInts(second[0], []int16{1, 2, 3, 4, 5, 6, 7, 8}) {
		t.Fatalf("frame %v", second[0])
	}
	// Sample 9 is the first half of the next stereo pair, so two bytes remain.
	if reader.Buffered() != 2 {
		t.Fatalf("tail bytes %d", reader.Buffered())
	}
}

func TestFrameReaderExactAndEmpty(t *testing.T) {
	reader, err := NewFrameReader(1, 2)
	if err != nil {
		t.Fatal(err)
	}
	none, err := reader.Push(nil)
	if err != nil || len(none) != 0 || reader.Buffered() != 0 {
		t.Fatalf("empty %+v %d", none, reader.Buffered())
	}
	frames, err := reader.Push(leInts([]int16{9, -2, 4, 5}))
	if err != nil {
		t.Fatal(err)
	}
	if len(frames) != 2 || !sameInts(frames[0], []int16{9, -2}) || !sameInts(frames[1], []int16{4, 5}) {
		t.Fatalf("%#v", frames)
	}
	if reader.Buffered() != 0 {
		t.Fatal(reader.Buffered())
	}
	if _, err := NewFrameReader(3, 2); err == nil {
		t.Fatal("expected a channel error")
	}
	if _, err := NewFrameReader(1, 0); err == nil {
		t.Fatal("expected a frame size error")
	}
}

func leInts(samples []int16) []byte {
	out := make([]byte, len(samples)*2)
	for i, sample := range samples {
		binary.LittleEndian.PutUint16(out[i*2:], uint16(sample))
	}
	return out
}

func sameInts(got, want []int16) bool {
	if len(got) != len(want) {
		return false
	}
	for i := range got {
		if got[i] != want[i] {
			return false
		}
	}
	return true
}
