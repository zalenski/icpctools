package main

import (
	"errors"
	"flag"
	"testing"
)

func TestParseArgs(t *testing.T) {
	cfg, err := parseArgs(nil)
	if err != nil {
		t.Fatal(err)
	}
	if cfg.Addr != "0.0.0.0:8787" || cfg.Channels != 2 {
		t.Fatalf("%+v", cfg)
	}
	cfg, err = parseArgs([]string{"--addr", "127.0.0.1:9", "--channels", "1", "--rate", "48000"})
	if err != nil {
		t.Fatal(err)
	}
	if cfg.Addr != "127.0.0.1:9" || cfg.Channels != 1 {
		t.Fatalf("%+v", cfg)
	}
	if _, err := parseArgs([]string{"--rate", "44100"}); err == nil {
		t.Fatal("expected a rate error")
	}
	if _, err := parseArgs([]string{"--channels", "6"}); err == nil {
		t.Fatal("expected a channel error")
	}
	if _, err := parseArgs([]string{"--addr", "8787"}); err == nil {
		t.Fatal("expected an address error")
	}
	_, err = parseArgs([]string{"--help"})
	if !errors.Is(err, flag.ErrHelp) {
		t.Fatalf("help: %v", err)
	}
}
