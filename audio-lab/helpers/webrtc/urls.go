package main

import (
	"fmt"
	"net"
)

// pageURLs is what to open. An unspecified bind address becomes loopback plus
// every other IPv4 address on this machine, so a phone on the same Wi-Fi has
// a concrete host. WebRTC is a secure context, so the scheme is https.
func pageURLs(bound string, ifaces []net.Addr) ([]string, error) {
	host, port, err := net.SplitHostPort(bound)
	if err != nil {
		return nil, err
	}
	ip := net.ParseIP(host)
	if ip != nil && !ip.IsUnspecified() {
		return []string{oneURL(ip, port)}, nil
	}
	urls := []string{fmt.Sprintf("https://127.0.0.1:%s/", port)}
	seen := map[string]bool{"127.0.0.1": true}
	for _, addr := range ifaces {
		ipnet, ok := addr.(*net.IPNet)
		if !ok || ipnet.IP == nil {
			continue
		}
		v4 := ipnet.IP.To4()
		if v4 == nil || v4.IsLoopback() || v4.IsLinkLocalUnicast() {
			continue
		}
		text := v4.String()
		if seen[text] {
			continue
		}
		seen[text] = true
		urls = append(urls, fmt.Sprintf("https://%s/", net.JoinHostPort(text, port)))
	}
	return urls, nil
}

func oneURL(ip net.IP, port string) string {
	if v4 := ip.To4(); v4 != nil {
		return fmt.Sprintf("https://%s/", net.JoinHostPort(v4.String(), port))
	}
	return fmt.Sprintf("https://%s/", net.JoinHostPort(ip.String(), port))
}

func localIPv4() []net.IP {
	ifaces, err := net.InterfaceAddrs()
	if err != nil {
		return nil
	}
	var ips []net.IP
	for _, addr := range ifaces {
		ipnet, ok := addr.(*net.IPNet)
		if !ok || ipnet.IP == nil {
			continue
		}
		v4 := ipnet.IP.To4()
		if v4 == nil || v4.IsLoopback() || v4.IsLinkLocalUnicast() {
			continue
		}
		ips = append(ips, v4)
	}
	return ips
}
