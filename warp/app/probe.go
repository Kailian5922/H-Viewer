package main

// Endpoint probing ("优选 IP"): send a real WireGuard handshake initiation
// (built with the account keys, WARP reserved bytes included) to each
// candidate endpoint over UDP and measure the handshake-response RTT.
// Usage: libwarp probe <config.json> <endpoint1,endpoint2,...>
// Prints one line per candidate: "PROBE <endpoint> <rtt_ms>" (rtt -1 = no reply).

import (
	"crypto/rand"
	"encoding/base64"
	"encoding/binary"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"net"
	"os"
	"sort"
	"strings"
	"sync"
	"time"

	"golang.org/x/crypto/blake2s"
	"golang.org/x/crypto/chacha20poly1305"
	"golang.org/x/crypto/curve25519"
	"golang.zx2c4.com/wireguard/tai64n"
)

func hmacBlake2s(key, data []byte) []byte {
	var k [blake2s.BlockSize]byte
	copy(k[:], key)
	for i := range k {
		k[i] ^= 0x36
	}
	inner, _ := blake2s.New256(nil)
	inner.Write(k[:])
	inner.Write(data)
	sum := inner.Sum(nil)
	for i := range k {
		k[i] ^= 0x36 ^ 0x5c
	}
	outer, _ := blake2s.New256(nil)
	outer.Write(k[:])
	outer.Write(sum)
	return outer.Sum(nil)
}

func kdf1(key, input []byte) []byte {
	t := hmacBlake2s(key, input)
	return hmacBlake2s(t, []byte{0x1})
}

func kdf2(key, input []byte) ([]byte, []byte) {
	prk := hmacBlake2s(key, input)
	t0 := hmacBlake2s(prk, []byte{0x1})
	t1 := hmacBlake2s(prk, append(append([]byte{}, t0...), 0x2))
	return t0, t1
}

func mixHash(h, data []byte) []byte {
	hash, _ := blake2s.New256(nil)
	hash.Write(h)
	hash.Write(data)
	return hash.Sum(nil)
}

// buildInitiation constructs a 148-byte WireGuard handshake initiation
// message for the given static keys and WARP reserved bytes.
func buildInitiation(priv, peerPub, reserved []byte) ([]byte, error) {
	chainKey := blake2s.Sum256([]byte("Noise_IKpsk2_25519_ChaChaPoly_BLAKE2s"))
	hash := mixHash(chainKey[:], []byte("WireGuard v1 zx2c4 Jason@zx2c4.com"))
	hash = mixHash(hash, peerPub)

	var ephPriv [32]byte
	if _, err := rand.Read(ephPriv[:]); err != nil {
		return nil, err
	}
	ephPub, err := curve25519.X25519(ephPriv[:], curve25519.Basepoint)
	if err != nil {
		return nil, err
	}
	staticPub, err := curve25519.X25519(priv, curve25519.Basepoint)
	if err != nil {
		return nil, err
	}

	msg := make([]byte, 148)
	msg[0] = 1 // initiation
	// Leave msg[1:4] zero while computing MAC1; Cloudflare WARP validates
	// MAC1 with zeroed reserved bytes and stamps client_id only on the wire.
	binary.LittleEndian.PutUint32(msg[4:8], 0x48565052) // sender index "HVPR"
	copy(msg[8:40], ephPub)

	ck := kdf1(chainKey[:], ephPub)
	hash = mixHash(hash, ephPub)

	ss, err := curve25519.X25519(ephPriv[:], peerPub)
	if err != nil {
		return nil, err
	}
	ck, key := kdf2(ck, ss)
	aead, _ := chacha20poly1305.New(key)
	nonce := make([]byte, chacha20poly1305.NonceSize)
	aead.Seal(msg[40:40], nonce, staticPub, hash)
	hash = mixHash(hash, msg[40:88])

	ss2, err := curve25519.X25519(priv, peerPub)
	if err != nil {
		return nil, err
	}
	_, key = kdf2(ck, ss2)
	aead, _ = chacha20poly1305.New(key)
	ts := tai64n.Now()
	aead.Seal(msg[88:88], nonce, ts[:], hash)

	// mac1 over msg[:116], key = HASH("mac1----" || peerPub)
	macKeyHash, _ := blake2s.New256(nil)
	macKeyHash.Write([]byte("mac1----"))
	macKeyHash.Write(peerPub)
	mac, _ := blake2s.New128(macKeyHash.Sum(nil))
	mac.Write(msg[:116])
	mac.Sum(msg[116:116])
	// mac2 left zero (no cookie)
	copy(msg[1:4], reserved)
	return msg, nil
}

type probeResult struct {
	endpoint string
	rttMs    int64 // -1 = no reply
}

func probeOne(endpoint string, build func() ([]byte, error), rounds int, timeout time.Duration) probeResult {
	addr, err := net.ResolveUDPAddr("udp", endpoint)
	if err != nil {
		return probeResult{endpoint, -1}
	}
	conn, err := net.DialUDP("udp", nil, addr)
	if err != nil {
		return probeResult{endpoint, -1}
	}
	defer conn.Close()
	var best int64 = -1
	buf := make([]byte, 256)
	for i := 0; i < rounds; i++ {
		// Fresh initiation per round: replay protection drops a resent
		// packet with the same timestamp.
		packet, err := build()
		if err != nil {
			break
		}
		start := time.Now()
		if _, err := conn.Write(packet); err != nil {
			break
		}
		conn.SetReadDeadline(start.Add(timeout))
		for {
			n, err := conn.Read(buf)
			if err != nil {
				break
			}
			// handshake response (type 2) or cookie reply (type 3) both
			// prove the endpoint is alive and reachable.
			if n >= 1 && (buf[0] == 2 || buf[0] == 3) {
				rtt := time.Since(start).Milliseconds()
				if best < 0 || rtt < best {
					best = rtt
				}
				break
			}
		}
		if best >= 0 && i >= 1 {
			break // two samples are enough once one replied
		}
	}
	return probeResult{endpoint, best}
}

// udpDnsTest sends a plain DNS query over UDP. It distinguishes "this
// network blocks outbound UDP" from "UDP works but the WARP handshake is
// rejected" (bad account/reserved), which look identical from the app.
func udpDnsTest(server string) bool {
	conn, err := net.DialTimeout("udp", server, 2*time.Second)
	if err != nil {
		return false
	}
	defer conn.Close()
	// Minimal DNS query: id=0x4856, RD, one A question for example.com.
	q := []byte{0x48, 0x56, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
		7, 'e', 'x', 'a', 'm', 'p', 'l', 'e', 3, 'c', 'o', 'm', 0x00, 0x00, 0x01, 0x00, 0x01}
	if _, err := conn.Write(q); err != nil {
		return false
	}
	conn.SetReadDeadline(time.Now().Add(2500 * time.Millisecond))
	buf := make([]byte, 512)
	n, err := conn.Read(buf)
	return err == nil && n >= 12 && buf[0] == 0x48 && buf[1] == 0x56
}

func runProbe(cfgPath, candidatesCSV string) {
	raw, err := os.ReadFile(cfgPath)
	if err != nil {
		fatal("read config: %v", err)
	}
	var cfg Config
	if err := json.Unmarshal(raw, &cfg); err != nil {
		fatal("parse config: %v", err)
	}
	priv, err := hex.DecodeString(cfg.PrivateKeyHex)
	if err != nil || len(priv) != 32 {
		fatal("bad private key")
	}
	peerPub, err := hex.DecodeString(cfg.PeerPublicHex)
	if err != nil || len(peerPub) != 32 {
		fatal("bad peer public key")
	}
	var reserved []byte
	if cfg.ReservedB64 != "" {
		if b, err := base64.StdEncoding.DecodeString(cfg.ReservedB64); err == nil && len(b) >= 3 {
			reserved = b[:3]
		}
	}
	build := func() ([]byte, error) { return buildInitiation(priv, peerPub, reserved) }
	if _, err := build(); err != nil {
		fatal("build initiation: %v", err)
	}

	var endpoints []string
	for _, e := range strings.Split(candidatesCSV, ",") {
		e = strings.TrimSpace(e)
		if e != "" {
			endpoints = append(endpoints, e)
		}
	}
	// Plain-UDP reachability, reported before probe results.
	var udpWg sync.WaitGroup
	for _, srv := range []string{"223.5.5.5:53", "1.1.1.1:53"} {
		udpWg.Add(1)
		go func(srv string) {
			defer udpWg.Done()
			ok := udpDnsTest(srv)
			status := "fail"
			if ok {
				status = "ok"
			}
			fmt.Printf("UDPTEST %s %s\n", srv, status)
		}(srv)
	}
	results := make([]probeResult, len(endpoints))
	var wg sync.WaitGroup
	for i, ep := range endpoints {
		wg.Add(1)
		go func(i int, ep string) {
			defer wg.Done()
			results[i] = probeOne(ep, build, 3, 1200*time.Millisecond)
		}(i, ep)
	}
	wg.Wait()
	udpWg.Wait()
	sort.Slice(results, func(i, j int) bool {
		a, b := results[i].rttMs, results[j].rttMs
		if a < 0 {
			return false
		}
		if b < 0 {
			return true
		}
		return a < b
	})
	for _, r := range results {
		fmt.Printf("PROBE %s %d\n", r.endpoint, r.rttMs)
	}
}
