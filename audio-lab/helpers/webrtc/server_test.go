package main

import (
	"bytes"
	"context"
	"crypto/tls"
	"encoding/binary"
	"encoding/json"
	"io"
	"log"
	"math"
	"net/http"
	"testing"
	"time"

	"github.com/pion/webrtc/v4"
	opus "gopkg.in/hraban/opus.v2"
)

func TestPageAndABadOffer(t *testing.T) {
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()
	reader, writer := io.Pipe()
	running, err := Start(ctx, reader, Config{
		Addr:         "127.0.0.1:0",
		Channels:     1,
		Logger:       log.New(io.Discard, "", 0),
		LoopbackOnly: true,
	})
	if err != nil {
		t.Fatal(err)
	}
	defer func() {
		_ = writer.Close()
		_ = running.Wait()
	}()
	client := insecureClient()
	page, err := client.Get(running.URL)
	if err != nil {
		t.Fatal(err)
	}
	body, err := io.ReadAll(page.Body)
	_ = page.Body.Close()
	if err != nil {
		t.Fatal(err)
	}
	if page.StatusCode != 200 {
		t.Fatalf("page status %d", page.StatusCode)
	}
	text := string(body)
	for _, needle := range []string{"RTCPeerConnection", "/session", "Listen", "iceServers"} {
		if !bytes.Contains(body, []byte(needle)) {
			t.Fatalf("page missing %s\n%s", needle, text)
		}
	}
	bad, err := client.Post(running.URL+"session", "application/json", bytes.NewReader([]byte(`{"type":"answer","sdp":"nope"}`)))
	if err != nil {
		t.Fatal(err)
	}
	_ = bad.Body.Close()
	if bad.StatusCode != http.StatusBadRequest {
		t.Fatalf("status %d", bad.StatusCode)
	}
	junk, err := client.Post(running.URL+"session", "application/json", bytes.NewReader([]byte("{")))
	if err != nil {
		t.Fatal(err)
	}
	_ = junk.Body.Close()
	if junk.StatusCode != http.StatusBadRequest {
		t.Fatalf("junk status %d", junk.StatusCode)
	}
}

func TestBrowserHearsTheMix(t *testing.T) {
	ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
	defer cancel()
	reader, writer := io.Pipe()
	running, err := Start(ctx, reader, Config{
		Addr:         "127.0.0.1:0",
		Channels:     2,
		Logger:       log.New(io.Discard, "", 0),
		LoopbackOnly: true,
	})
	if err != nil {
		t.Fatal(err)
	}
	defer func() {
		_ = writer.Close()
		_ = running.Wait()
	}()

	stop := make(chan struct{})
	defer close(stop)
	go writeSine(writer, stop)

	api, err := newPeerAPI(true)
	if err != nil {
		t.Fatal(err)
	}
	pc, err := api.NewPeerConnection(webrtc.Configuration{})
	if err != nil {
		t.Fatal(err)
	}
	defer pc.Close()
	packets := make(chan []byte, 16)
	pc.OnTrack(func(track *webrtc.TrackRemote, receiver *webrtc.RTPReceiver) {
		go func() {
			buf := make([]byte, 1500)
			for {
				if _, _, readErr := receiver.Read(buf); readErr != nil {
					return
				}
			}
		}()
		for {
			pkt, _, readErr := track.ReadRTP()
			if readErr != nil {
				return
			}
			if len(pkt.Payload) == 0 {
				continue
			}
			clone := append([]byte(nil), pkt.Payload...)
			select {
			case packets <- clone:
			default:
			}
		}
	})
	if _, err = pc.AddTransceiverFromKind(webrtc.RTPCodecTypeAudio, webrtc.RTPTransceiverInit{
		Direction: webrtc.RTPTransceiverDirectionRecvonly,
	}); err != nil {
		t.Fatal(err)
	}
	offer, err := pc.CreateOffer(nil)
	if err != nil {
		t.Fatal(err)
	}
	gathered := webrtc.GatheringCompletePromise(pc)
	if err = pc.SetLocalDescription(offer); err != nil {
		t.Fatal(err)
	}
	select {
	case <-gathered:
	case <-time.After(gatherTimeout):
		t.Fatal("offer gathering timed out")
	}
	local := pc.LocalDescription()
	payload, err := json.Marshal(sdpMessage{Type: local.Type.String(), SDP: local.SDP})
	if err != nil {
		t.Fatal(err)
	}
	resp, err := insecureClient().Post(running.URL+"session", "application/json", bytes.NewReader(payload))
	if err != nil {
		t.Fatal(err)
	}
	var answer sdpMessage
	decodeErr := json.NewDecoder(resp.Body).Decode(&answer)
	_ = resp.Body.Close()
	if decodeErr != nil {
		t.Fatal(decodeErr)
	}
	if resp.StatusCode != http.StatusOK {
		t.Fatalf("session status %d", resp.StatusCode)
	}
	if answer.Type != "answer" || answer.SDP == "" {
		t.Fatalf("answer %+v", answer)
	}
	if err = pc.SetRemoteDescription(webrtc.SessionDescription{
		Type: webrtc.SDPTypeAnswer,
		SDP:  answer.SDP,
	}); err != nil {
		t.Fatal(err)
	}

	dec, err := opus.NewDecoder(sampleRate, 2)
	if err != nil {
		t.Fatal(err)
	}
	decoded := make([]int16, frameSamples*2)
	deadline := time.After(12 * time.Second)
	var heard bool
	for !heard {
		select {
		case packet := <-packets:
			n, decErr := dec.Decode(packet, decoded)
			if decErr != nil {
				continue
			}
			if peak(decoded[:n*2]) > 2000 {
				heard = true
			}
		case <-deadline:
			t.Fatal("no audio packet arrived")
		}
	}
}

func writeSine(w io.Writer, stop <-chan struct{}) {
	frame := make([]byte, frameSamples*2*2)
	samples := make([]int16, frameSamples*2)
	n := 0
	for {
		for i := 0; i < frameSamples; i++ {
			t := float64(n) / float64(sampleRate)
			n++
			sample := int16(0.4 * 32767 * math.Sin(2*math.Pi*440*t))
			samples[i*2] = sample
			samples[i*2+1] = sample
		}
		for i, sample := range samples {
			binary.LittleEndian.PutUint16(frame[i*2:], uint16(sample))
		}
		if _, err := w.Write(frame); err != nil {
			return
		}
		select {
		case <-stop:
			return
		case <-time.After(frameDuration):
		}
	}
}

func insecureClient() *http.Client {
	return &http.Client{
		Timeout: 8 * time.Second,
		Transport: &http.Transport{
			TLSClientConfig: &tls.Config{InsecureSkipVerify: true}, //nolint:gosec // the helper's certificate is generated for this run
		},
	}
}
