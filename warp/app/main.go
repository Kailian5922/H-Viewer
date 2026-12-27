// warp-socks: userspace WireGuard (Cloudflare WARP) + netstack + local SOCKS5.
// Runs as a child process of the Android app (packaged as jniLibs/libwarp.so),
// so it never occupies the Android VpnService slot.
// Config: JSON file path in argv[1]. Prints "READY <port>" on stdout once the
// SOCKS5 listener is up and a handshake has completed (or "READY_NOHS <port>"
// if the listener is up but no handshake yet). Exits when stdin reaches EOF
// (parent process gone) or on SIGTERM/SIGINT.
package main

import (
	"context"
	"encoding/base64"
	"encoding/binary"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"io"
	"net"
	"net/netip"
	"os"
	"os/signal"
	"strconv"
	"strings"
	"sync"
	"syscall"
	"time"

	"golang.zx2c4.com/wireguard/conn"
	"golang.zx2c4.com/wireguard/device"
	"golang.zx2c4.com/wireguard/tun/netstack"
)

type Config struct {
	PrivateKeyHex string   `json:"private_key_hex"`
	PeerPublicHex string   `json:"peer_public_key_hex"`
	Endpoint      string   `json:"endpoint"` // ip:port (pre-resolved by parent)
	Addresses     []string `json:"addresses"`
	DNS           []string `json:"dns"`
	ReservedB64   string   `json:"reserved_b64"` // WARP client_id (first 3 bytes used)
	ListenPort    int      `json:"listen_port"`
	MTU           int      `json:"mtu"`
}

func fatal(format string, args ...interface{}) {
	fmt.Fprintf(os.Stderr, "warp-socks: "+format+"\n", args...)
	os.Exit(1)
}

func main() {
	if len(os.Args) >= 2 && os.Args[1] == "probe" {
		if len(os.Args) < 4 {
			fatal("usage: warp-socks probe <config.json> <endpoint1,endpoint2,...>")
		}
		runProbe(os.Args[2], os.Args[3])
		return
	}
	if len(os.Args) < 2 {
		fatal("usage: warp-socks <config.json>")
	}
	raw, err := os.ReadFile(os.Args[1])
	if err != nil {
		fatal("read config: %v", err)
	}
	var cfg Config
	if err := json.Unmarshal(raw, &cfg); err != nil {
		fatal("parse config: %v", err)
	}
	if cfg.MTU == 0 {
		cfg.MTU = 1280
	}
	if len(cfg.DNS) == 0 {
		cfg.DNS = []string{"1.1.1.1", "1.0.0.1"}
	}
	if cfg.ReservedB64 != "" {
		b, err := base64.StdEncoding.DecodeString(cfg.ReservedB64)
		if err == nil && len(b) >= 3 {
			copy(device.ReservedBytes[:], b[:3])
		}
	}

	var addrs, dns []netip.Addr
	for _, a := range cfg.Addresses {
		ip, err := netip.ParseAddr(a)
		if err != nil {
			fatal("bad address %q: %v", a, err)
		}
		addrs = append(addrs, ip)
	}
	for _, d := range cfg.DNS {
		ip, err := netip.ParseAddr(d)
		if err != nil {
			fatal("bad dns %q: %v", d, err)
		}
		dns = append(dns, ip)
	}
	if len(addrs) == 0 {
		fatal("no addresses")
	}

	tunDev, tnet, err := netstack.CreateNetTUN(addrs, dns, cfg.MTU)
	if err != nil {
		fatal("CreateNetTUN: %v", err)
	}
	logger := device.NewLogger(device.LogLevelError, "warp: ")
	dev := device.NewDevice(tunDev, conn.NewDefaultBind(), logger)

	privHex := cfg.PrivateKeyHex
	if _, err := hex.DecodeString(privHex); err != nil || len(privHex) != 64 {
		fatal("bad private key")
	}
	uapi := "private_key=" + privHex + "\n" +
		"public_key=" + cfg.PeerPublicHex + "\n" +
		"endpoint=" + cfg.Endpoint + "\n" +
		"allowed_ip=0.0.0.0/0\n" +
		"allowed_ip=::/0\n" +
		"persistent_keepalive_interval=25\n"
	if err := dev.IpcSet(uapi); err != nil {
		fatal("IpcSet: %v", err)
	}
	if err := dev.Up(); err != nil {
		fatal("Up: %v", err)
	}

	ln, err := net.Listen("tcp", "127.0.0.1:"+strconv.Itoa(cfg.ListenPort))
	if err != nil {
		fatal("listen: %v", err)
	}
	port := ln.Addr().(*net.TCPAddr).Port

	// Await the WireGuard handshake itself (last_handshake_time_sec via
	// IpcGet), separately from tunnel data flow. The old check conflated
	// "no handshake" with "handshake ok but tunnel DNS failed", which made
	// failures impossible to localize from the app status line.
	// A DNS lookup through the tunnel runs in the background to trigger
	// the handshake (keepalive alone also triggers it, but slower).
	go func() { tnet.LookupHost("cloudflare.com") }()
	hsOK := false
	deadline := time.Now().Add(9 * time.Second)
	for time.Now().Before(deadline) {
		if s, err := dev.IpcGet(); err == nil {
			for _, line := range strings.Split(s, "\n") {
				if strings.HasPrefix(line, "last_handshake_time_sec=") {
					if sec, _ := strconv.ParseInt(strings.TrimPrefix(line, "last_handshake_time_sec="), 10, 64); sec > 0 {
						hsOK = true
					}
				}
			}
		}
		if hsOK {
			break
		}
		time.Sleep(300 * time.Millisecond)
	}
	if !hsOK {
		fmt.Printf("READY_NOHS %d\n", port)
	} else {
		fmt.Println("HS_OK")
		// Handshake done: verify tunnel DNS/data actually flows.
		done := make(chan error, 1)
		go func() {
			_, err := tnet.LookupHost("cloudflare.com")
			done <- err
		}()
		select {
		case err := <-done:
			if err == nil {
				fmt.Printf("READY %d\n", port)
			} else {
				fmt.Printf("READY_NODNS %d\n", port)
			}
		case <-time.After(6 * time.Second):
			fmt.Printf("READY_NODNS %d\n", port)
		}
	}

	go func() {
		for {
			c, err := ln.Accept()
			if err != nil {
				return
			}
			go handleSocks(c, tnet)
		}
	}()

	// Exit when parent dies (stdin EOF) or on signal.
	go func() {
		io.Copy(io.Discard, os.Stdin)
		os.Exit(0)
	}()
	sig := make(chan os.Signal, 1)
	signal.Notify(sig, syscall.SIGTERM, syscall.SIGINT)
	<-sig
	dev.Close()
}

type dnsCacheEntry struct {
	ip     string
	expiry time.Time
}

type dnsInflight struct {
	done chan struct{}
	ip   string
	err  error
}

type dnsCache struct {
	mu       sync.Mutex
	entries  map[string]dnsCacheEntry
	inflight map[string]*dnsInflight
}

var (
	tunnelDNS = &dnsCache{
		entries:  make(map[string]dnsCacheEntry),
		inflight: make(map[string]*dnsInflight),
	}
	copyBufPool = sync.Pool{
		New: func() interface{} {
			b := make([]byte, 64*1024)
			return &b
		},
	}
)

func (d *dnsCache) resolve(tnet *netstack.Net, host string) (string, error) {
	now := time.Now()
	d.mu.Lock()
	if ent, ok := d.entries[host]; ok && now.Before(ent.expiry) {
		d.mu.Unlock()
		return ent.ip, nil
	}
	if call, ok := d.inflight[host]; ok {
		d.mu.Unlock()
		<-call.done
		return call.ip, call.err
	}
	call := &dnsInflight{done: make(chan struct{})}
	d.inflight[host] = call
	d.mu.Unlock()

	ctx, cancel := context.WithTimeout(context.Background(), 6*time.Second)
	addrs, err := tnet.LookupContextHost(ctx, host)
	cancel()
	if err == nil && len(addrs) > 0 {
		ipStr := addrs[0]
		// Prefer IPv4: many WARP exits route v4 more reliably.
		for _, a := range addrs {
			if ip := net.ParseIP(a); ip != nil && ip.To4() != nil {
				ipStr = a
				break
			}
		}
		call.ip = ipStr
	} else if err == nil {
		err = fmt.Errorf("no addresses for %s", host)
	}
	call.err = err

	d.mu.Lock()
	delete(d.inflight, host)
	if call.err == nil {
		if len(d.entries) > 512 {
			// Evict expired entries periodically to keep memory bounded.
			t := time.Now()
			for k, v := range d.entries {
				if t.After(v.expiry) {
					delete(d.entries, k)
				}
			}
		}
		d.entries[host] = dnsCacheEntry{ip: call.ip, expiry: time.Now().Add(5 * time.Minute)}
	}
	d.mu.Unlock()
	close(call.done)
	return call.ip, call.err
}

func handleSocks(c net.Conn, tnet *netstack.Net) {
	defer c.Close()
	c.SetDeadline(time.Now().Add(30 * time.Second))
	buf := make([]byte, 512)
	// greeting: VER NMETHODS METHODS...
	if _, err := io.ReadFull(c, buf[:2]); err != nil {
		return
	}
	if buf[0] != 5 {
		return
	}
	n := int(buf[1])
	if _, err := io.ReadFull(c, buf[:n]); err != nil {
		return
	}
	c.Write([]byte{5, 0}) // no auth
	// request: VER CMD RSV ATYP DST.ADDR DST.PORT
	if _, err := io.ReadFull(c, buf[:4]); err != nil {
		return
	}
	if buf[0] != 5 || buf[1] != 1 { // only CONNECT
		c.Write([]byte{5, 7, 0, 1, 0, 0, 0, 0, 0, 0})
		return
	}
	var host string
	switch buf[3] {
	case 1: // IPv4
		if _, err := io.ReadFull(c, buf[:4]); err != nil {
			return
		}
		host = net.IP(buf[:4]).String()
	case 3: // domain
		if _, err := io.ReadFull(c, buf[:1]); err != nil {
			return
		}
		l := int(buf[0])
		if _, err := io.ReadFull(c, buf[:l]); err != nil {
			return
		}
		host = string(buf[:l])
	case 4: // IPv6
		if _, err := io.ReadFull(c, buf[:16]); err != nil {
			return
		}
		host = net.IP(buf[:16]).String()
	default:
		c.Write([]byte{5, 8, 0, 1, 0, 0, 0, 0, 0, 0})
		return
	}
	if _, err := io.ReadFull(c, buf[:2]); err != nil {
		return
	}
	port := binary.BigEndian.Uint16(buf[:2])

	// Resolve inside the tunnel (remote DNS) with TTL cache & singleflight
	// so concurrent image connections to the same CDN don't repeat DNS RTTs.
	ipStr := host
	if net.ParseIP(host) == nil {
		resolved, err := tunnelDNS.resolve(tnet, host)
		if err != nil {
			c.Write([]byte{5, 4, 0, 1, 0, 0, 0, 0, 0, 0})
			return
		}
		ipStr = resolved
	}
	ip, err := netip.ParseAddr(ipStr)
	if err != nil {
		c.Write([]byte{5, 4, 0, 1, 0, 0, 0, 0, 0, 0})
		return
	}
	ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
	defer cancel()
	remote, err := tnet.DialContextTCPAddrPort(ctx, netip.AddrPortFrom(ip.Unmap(), port))
	if err != nil {
		c.Write([]byte{5, 5, 0, 1, 0, 0, 0, 0, 0, 0})
		return
	}
	defer remote.Close()
	c.Write([]byte{5, 0, 0, 1, 0, 0, 0, 0, 0, 0})
	c.SetDeadline(time.Time{})
	done := make(chan struct{}, 2)
	go func() {
		bp := copyBufPool.Get().(*[]byte)
		io.CopyBuffer(remote, c, *bp)
		copyBufPool.Put(bp)
		done <- struct{}{}
	}()
	go func() {
		bp := copyBufPool.Get().(*[]byte)
		io.CopyBuffer(c, remote, *bp)
		copyBufPool.Put(bp)
		done <- struct{}{}
	}()
	<-done
}
