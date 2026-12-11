package main

import (
	"context"
	"crypto/tls"
	"embed"
	"encoding/json"
	"errors"
	"io"
	"log"
	"net"
	"net/http"
	"sync"
	"time"

	"github.com/pion/ice/v4"
	"github.com/pion/interceptor"
	"github.com/pion/webrtc/v4"
	"github.com/pion/webrtc/v4/pkg/media"
)

//go:embed page.html
var pageFS embed.FS

const (
	maxPeers       = 4
	gatherTimeout  = 3 * time.Second
	subscriberRoom = 3
)

// Config is the helper's listen address and the PCM layout on stdin.
// LoopbackOnly forces the host candidate to 127.0.0.1 so a test can connect
// without a LAN address. Leave it false for a phone.
type Config struct {
	Addr         string
	Channels     int
	Logger       *log.Logger
	LoopbackOnly bool
}

// Running is a started helper. Wait returns when stdin ends or the context is cancelled.
type Running struct {
	URL  string
	URLs []string

	ctx    context.Context
	cancel context.CancelFunc
	srv    *http.Server
	hub    *hub
	done   chan error
	once   sync.Once
}

// Start listens, serves the page, and reads s16le PCM from pcm until EOF.
func Start(ctx context.Context, pcm io.Reader, cfg Config) (*Running, error) {
	if pcm == nil {
		return nil, errors.New("pcm reader is required")
	}
	if cfg.Channels != 1 && cfg.Channels != 2 {
		return nil, errors.New("channels must be 1 or 2")
	}
	if cfg.Addr == "" {
		return nil, errors.New("address is required")
	}
	logger := cfg.Logger
	if logger == nil {
		logger = log.New(io.Discard, "", 0)
	}
	ln, err := net.Listen("tcp", cfg.Addr)
	if err != nil {
		return nil, err
	}
	bound := ln.Addr().String()
	ifaces, _ := net.InterfaceAddrs()
	urls, err := pageURLs(bound, ifaces)
	if err != nil {
		_ = ln.Close()
		return nil, err
	}
	certIPs := []net.IP{net.ParseIP("127.0.0.1")}
	host, _, splitErr := net.SplitHostPort(bound)
	if splitErr == nil {
		if ip := net.ParseIP(host); ip != nil && ip.To4() != nil && !ip.IsUnspecified() && !ip.IsLoopback() {
			certIPs = append(certIPs, ip.To4())
		}
	}
	if !cfg.LoopbackOnly {
		certIPs = append(certIPs, localIPv4()...)
	}
	cert, err := newCertificate(certIPs)
	if err != nil {
		_ = ln.Close()
		return nil, err
	}
	api, err := newPeerAPI(cfg.LoopbackOnly)
	if err != nil {
		_ = ln.Close()
		return nil, err
	}
	enc, err := newOpusEncoder(cfg.Channels)
	if err != nil {
		_ = ln.Close()
		return nil, err
	}
	ctx, cancel := context.WithCancel(ctx)
	h := newHub()
	session := &session{
		api:      api,
		hub:      h,
		log:      logger,
		channels: cfg.Channels,
	}
	mux := http.NewServeMux()
	mux.HandleFunc("GET /", func(w http.ResponseWriter, r *http.Request) {
		body, readErr := pageFS.ReadFile("page.html")
		if readErr != nil {
			http.Error(w, "page missing", http.StatusInternalServerError)
			return
		}
		w.Header().Set("Content-Type", "text/html; charset=utf-8")
		w.Header().Set("Cache-Control", "no-store")
		_, _ = w.Write(body)
	})
	mux.HandleFunc("POST /session", session.offer)
	tlsLn := tls.NewListener(ln, &tls.Config{
		Certificates: []tls.Certificate{cert},
		MinVersion:   tls.VersionTLS12,
	})
	srv := &http.Server{
		Handler:           mux,
		ReadHeaderTimeout: 5 * time.Second,
	}
	running := &Running{
		URL:    urls[0],
		URLs:   urls,
		ctx:    ctx,
		cancel: cancel,
		srv:    srv,
		hub:    h,
		done:   make(chan error, 1),
	}
	go func() {
		serveErr := srv.Serve(tlsLn)
		if serveErr != nil && !errors.Is(serveErr, http.ErrServerClosed) {
			logger.Printf("http: %v", serveErr)
		}
	}()
	go func() {
		pumpErr := pump(pcm, enc, h)
		if pumpErr == nil || errors.Is(pumpErr, io.EOF) {
			logger.Printf("stdin closed")
		}
		running.shutdown()
		if errors.Is(pumpErr, io.EOF) || pumpErr == nil {
			running.done <- nil
			return
		}
		running.done <- pumpErr
	}()
	logger.Printf("accept the certificate warning once, then tap Listen")
	for _, page := range urls {
		logger.Printf("open %s", page)
	}
	return running, nil
}

// Wait blocks until stdin ends, or until the context is cancelled.
func (r *Running) Wait() error {
	if r == nil {
		return errors.New("not running")
	}
	select {
	case err := <-r.done:
		return err
	case <-r.ctx.Done():
		r.shutdown()
		select {
		case err := <-r.done:
			return err
		case <-time.After(2 * time.Second):
			return nil
		}
	}
}

func (r *Running) shutdown() {
	r.once.Do(func() {
		r.cancel()
		ctx, cancel := context.WithTimeout(context.Background(), 2*time.Second)
		defer cancel()
		_ = r.srv.Shutdown(ctx)
		r.hub.close()
	})
}

func pump(pcm io.Reader, enc *opusEncoder, h *hub) error {
	reader, err := NewFrameReader(enc.channels, frameSamples)
	if err != nil {
		return err
	}
	buf := make([]byte, 16*1024)
	for {
		n, readErr := pcm.Read(buf)
		if n > 0 {
			frames, frameErr := reader.Push(buf[:n])
			if frameErr != nil {
				return frameErr
			}
			for _, frame := range frames {
				packet, encErr := enc.Encode(frame)
				if encErr != nil {
					return encErr
				}
				h.write(packet)
			}
		}
		if readErr != nil {
			return readErr
		}
	}
}

type sdpMessage struct {
	Type string `json:"type"`
	SDP  string `json:"sdp"`
}

type session struct {
	api      *webrtc.API
	hub      *hub
	log      *log.Logger
	channels int
}

func (s *session) offer(w http.ResponseWriter, r *http.Request) {
	var msg sdpMessage
	decoder := json.NewDecoder(http.MaxBytesReader(w, r.Body, 1<<20))
	if err := decoder.Decode(&msg); err != nil {
		http.Error(w, "bad offer", http.StatusBadRequest)
		return
	}
	if msg.Type != "offer" || msg.SDP == "" {
		http.Error(w, "expected an offer", http.StatusBadRequest)
		return
	}
	if s.hub.count() >= maxPeers {
		http.Error(w, "too many listeners", http.StatusServiceUnavailable)
		return
	}
	answer, sub, err := s.accept(msg)
	if err != nil {
		s.log.Printf("answer: %v", err)
		http.Error(w, "could not answer", http.StatusBadGateway)
		return
	}
	if !s.hub.add(sub) {
		sub.stop()
		_ = sub.pc.Close()
		http.Error(w, "too many listeners", http.StatusServiceUnavailable)
		return
	}
	go sub.run(s.hub)
	s.log.Printf("listener connected (%d)", s.hub.count())
	w.Header().Set("Content-Type", "application/json")
	w.Header().Set("Cache-Control", "no-store")
	if err := json.NewEncoder(w).Encode(sdpMessage{Type: "answer", SDP: answer}); err != nil {
		s.log.Printf("write answer: %v", err)
	}
}

func (s *session) accept(msg sdpMessage) (string, *subscriber, error) {
	pc, err := s.api.NewPeerConnection(webrtc.Configuration{})
	if err != nil {
		return "", nil, err
	}
	fmtp := "minptime=10;useinbandfec=1"
	if s.channels == 2 {
		fmtp = "minptime=10;useinbandfec=1;stereo=1;sprop-stereo=1"
	}
	track, err := webrtc.NewTrackLocalStaticSample(webrtc.RTPCodecCapability{
		MimeType:    webrtc.MimeTypeOpus,
		ClockRate:   sampleRate,
		Channels:    2,
		SDPFmtpLine: fmtp,
	}, "audio", "audio-lab")
	if err != nil {
		_ = pc.Close()
		return "", nil, err
	}
	if _, err = pc.AddTrack(track); err != nil {
		_ = pc.Close()
		return "", nil, err
	}
	sub := &subscriber{
		track: track,
		pc:    pc,
		queue: make(chan []byte, subscriberRoom),
	}
	pc.OnConnectionStateChange(func(state webrtc.PeerConnectionState) {
		s.log.Printf("peer %s", state.String())
		if state == webrtc.PeerConnectionStateFailed {
			s.hub.remove(sub)
			// Close off this callback. Pion may deliver Closed from inside Close.
			go func() {
				_ = pc.Close()
			}()
			return
		}
		if state == webrtc.PeerConnectionStateClosed {
			s.hub.remove(sub)
		}
	})
	if err = pc.SetRemoteDescription(webrtc.SessionDescription{
		Type: webrtc.SDPTypeOffer,
		SDP:  msg.SDP,
	}); err != nil {
		_ = pc.Close()
		return "", nil, err
	}
	answer, err := pc.CreateAnswer(nil)
	if err != nil {
		_ = pc.Close()
		return "", nil, err
	}
	gathered := webrtc.GatheringCompletePromise(pc)
	if err = pc.SetLocalDescription(answer); err != nil {
		_ = pc.Close()
		return "", nil, err
	}
	select {
	case <-gathered:
	case <-time.After(gatherTimeout):
	}
	local := pc.LocalDescription()
	if local == nil || local.SDP == "" {
		_ = pc.Close()
		return "", nil, errors.New("no answer")
	}
	return local.SDP, sub, nil
}

func newPeerAPI(loopbackOnly bool) (*webrtc.API, error) {
	var settings webrtc.SettingEngine
	settings.SetICEMulticastDNSMode(ice.MulticastDNSModeDisabled)
	settings.SetIncludeLoopbackCandidate(true)
	settings.SetHostAcceptanceMinWait(0)
	settings.SetSrflxAcceptanceMinWait(0)
	if loopbackOnly {
		settings.SetNetworkTypes([]webrtc.NetworkType{webrtc.NetworkTypeUDP4})
		settings.SetNAT1To1IPs([]string{"127.0.0.1"}, webrtc.ICECandidateTypeHost)
	} else {
		settings.SetNetworkTypes([]webrtc.NetworkType{
			webrtc.NetworkTypeUDP4,
			webrtc.NetworkTypeUDP6,
		})
	}
	engine := &webrtc.MediaEngine{}
	if err := engine.RegisterDefaultCodecs(); err != nil {
		return nil, err
	}
	registry := &interceptor.Registry{}
	if err := webrtc.RegisterDefaultInterceptors(engine, registry); err != nil {
		return nil, err
	}
	return webrtc.NewAPI(
		webrtc.WithMediaEngine(engine),
		webrtc.WithSettingEngine(settings),
		webrtc.WithInterceptorRegistry(registry),
	), nil
}

type subscriber struct {
	track *webrtc.TrackLocalStaticSample
	pc    *webrtc.PeerConnection
	queue chan []byte
	once  sync.Once
}

func (s *subscriber) run(h *hub) {
	defer h.remove(s)
	for packet := range s.queue {
		err := s.track.WriteSample(media.Sample{
			Data:     packet,
			Duration: frameDuration,
		})
		if err != nil {
			return
		}
	}
}

func (s *subscriber) stop() {
	s.once.Do(func() {
		close(s.queue)
	})
}

type hub struct {
	mu   sync.Mutex
	subs []*subscriber
}

func newHub() *hub {
	return &hub{}
}

func (h *hub) count() int {
	h.mu.Lock()
	defer h.mu.Unlock()
	return len(h.subs)
}

func (h *hub) add(sub *subscriber) bool {
	h.mu.Lock()
	defer h.mu.Unlock()
	if len(h.subs) >= maxPeers {
		return false
	}
	h.subs = append(h.subs, sub)
	return true
}

func (h *hub) remove(sub *subscriber) {
	h.mu.Lock()
	defer h.mu.Unlock()
	for i, cur := range h.subs {
		if cur == sub {
			h.subs = append(h.subs[:i], h.subs[i+1:]...)
			sub.stop()
			return
		}
	}
}

func (h *hub) write(packet []byte) {
	h.mu.Lock()
	defer h.mu.Unlock()
	for _, sub := range h.subs {
		clone := append([]byte(nil), packet...)
		select {
		case sub.queue <- clone:
		default:
		}
	}
}

func (h *hub) close() {
	h.mu.Lock()
	subs := append([]*subscriber(nil), h.subs...)
	for _, sub := range subs {
		sub.stop()
	}
	h.subs = nil
	h.mu.Unlock()
	for _, sub := range subs {
		if sub.pc != nil {
			_ = sub.pc.Close()
		}
	}
}
