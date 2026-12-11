package main

import (
	"net"
	"testing"
)

func TestPageURLs(t *testing.T) {
	specific, err := pageURLs("127.0.0.1:8787", nil)
	if err != nil {
		t.Fatal(err)
	}
	if len(specific) != 1 || specific[0] != "https://127.0.0.1:8787/" {
		t.Fatalf("%v", specific)
	}
	lan := []net.Addr{
		&net.IPNet{IP: net.ParseIP("127.0.0.1"), Mask: net.CIDRMask(8, 32)},
		&net.IPNet{IP: net.ParseIP("169.254.1.1"), Mask: net.CIDRMask(16, 32)},
		&net.IPNet{IP: net.ParseIP("192.168.1.20"), Mask: net.CIDRMask(24, 32)},
		&net.IPNet{IP: net.ParseIP("192.168.1.20"), Mask: net.CIDRMask(24, 32)},
		&net.IPNet{IP: net.ParseIP("10.0.0.5"), Mask: net.CIDRMask(8, 32)},
	}
	all, err := pageURLs("0.0.0.0:8787", lan)
	if err != nil {
		t.Fatal(err)
	}
	want := []string{
		"https://127.0.0.1:8787/",
		"https://192.168.1.20:8787/",
		"https://10.0.0.5:8787/",
	}
	if len(all) != len(want) {
		t.Fatalf("%v", all)
	}
	for i := range want {
		if all[i] != want[i] {
			t.Fatalf("%v", all)
		}
	}
	if _, err := pageURLs("not-an-address", nil); err == nil {
		t.Fatal("expected a bad address to fail")
	}
}
