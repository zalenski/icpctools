// WebRTC sender for the audio-lab mix.
//
// Java writes 48 kHz s16le PCM to stdin. This process encodes Opus, serves
// one page, and answers the browser's SDP offer on POST /session. No STUN
// and no TURN: both peers are on the same LAN, so host candidates are enough.
// When stdin closes, the process exits.
//
// Build, from audio-lab/helpers/webrtc, after `brew install go opus pkg-config`:
//
//	go build -tags nolibopusfile -o audiolab-webrtc .
//
// If pkg-config cannot see Opus: PKG_CONFIG_PATH="$(brew --prefix opus)/lib/pkgconfig"
package main

import (
	"context"
	"errors"
	"flag"
	"fmt"
	"io"
	"log"
	"net"
	"os"
	"os/signal"
	"strconv"
	"syscall"
)

func main() {
	cfg, err := parseArgs(os.Args[1:])
	if err != nil {
		if errors.Is(err, flag.ErrHelp) {
			os.Exit(0)
		}
		fmt.Fprintf(os.Stderr, "webrtc: %v\n", err)
		os.Exit(2)
	}
	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()
	cfg.Logger = log.New(os.Stderr, "webrtc: ", 0)
	running, err := Start(ctx, os.Stdin, cfg)
	if err != nil {
		fmt.Fprintf(os.Stderr, "webrtc: %v\n", err)
		os.Exit(1)
	}
	if err := running.Wait(); err != nil {
		fmt.Fprintf(os.Stderr, "webrtc: %v\n", err)
		os.Exit(1)
	}
}

func parseArgs(args []string) (Config, error) {
	fs := flag.NewFlagSet("audiolab-webrtc", flag.ContinueOnError)
	fs.SetOutput(io.Discard)
	addr := fs.String("addr", "0.0.0.0:8787", "page and signaling listen address")
	rate := fs.Int("rate", sampleRate, "PCM sample rate, must be 48000")
	channels := fs.Int("channels", 2, "PCM channel count, 1 or 2")
	if err := fs.Parse(args); err != nil {
		return Config{}, err
	}
	if *rate != sampleRate {
		return Config{}, fmt.Errorf("sample rate must be %d", sampleRate)
	}
	if *channels != 1 && *channels != 2 {
		return Config{}, fmt.Errorf("channels must be 1 or 2")
	}
	if err := checkAddr(*addr); err != nil {
		return Config{}, err
	}
	return Config{Addr: *addr, Channels: *channels}, nil
}

func checkAddr(addr string) error {
	if addr == "" {
		return errors.New("address is empty")
	}
	_, port, err := net.SplitHostPort(addr)
	if err != nil {
		return fmt.Errorf("address: %w", err)
	}
	n, err := strconv.Atoi(port)
	if err != nil || n < 1 || n > 65535 {
		return errors.New("port must be 1-65535")
	}
	return nil
}
