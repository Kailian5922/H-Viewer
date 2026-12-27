package main

import (
	"crypto/rand"
	"encoding/hex"
	"io"
	"net"
	"net/netip"
	"strings"
	"testing"
	"time"

	"golang.org/x/crypto/curve25519"
	"golang.zx2c4.com/wireguard/conn/bindtest"
	"golang.zx2c4.com/wireguard/device"
	"golang.zx2c4.com/wireguard/tun/netstack"
)

func keypair(t *testing.T) (privHex, pubHex string) {
	t.Helper()
	var priv [32]byte
	if _, err := rand.Read(priv[:]); err != nil {
		t.Fatal(err)
	}
	pub, err := curve25519.X25519(priv[:], curve25519.Basepoint)
	if err != nil {
		t.Fatal(err)
	}
	return hex.EncodeToString(priv[:]), hex.EncodeToString(pub)
}

func TestSocksThroughTunnel(t *testing.T) {
	device.ReservedBytes = [3]byte{0x7a, 0x51, 0x38} // WARP-style reserved
	binds := bindtest.NewChannelBinds()
	srvPriv, srvPub := keypair(t)
	cliPriv, cliPub := keypair(t)

	// server peer: 10.0.0.1, HTTP :8080, DNS :53 -> A 10.0.0.1
	srvTun, srvNet, err := netstack.CreateNetTUN(
		[]netip.Addr{netip.MustParseAddr("10.0.0.1")},
		[]netip.Addr{netip.MustParseAddr("10.0.0.1")}, 1280)
	if err != nil {
		t.Fatal(err)
	}
	srv := device.NewDevice(srvTun, binds[0], device.NewLogger(device.LogLevelError, "srv: "))
	if err := srv.IpcSet("private_key=" + srvPriv + "\nlisten_port=1\npublic_key=" + cliPub + "\nallowed_ip=10.0.0.2/32\n"); err != nil {
		t.Fatal(err)
	}
	if err := srv.Up(); err != nil {
		t.Fatal(err)
	}
	defer srv.Close()
	ln, err := srvNet.ListenTCPAddrPort(netip.MustParseAddrPort("10.0.0.1:8080"))
	if err != nil {
		t.Fatal(err)
	}
	go func() {
		for {
			c, err := ln.Accept()
			if err != nil {
				return
			}
			go func(c net.Conn) {
				defer c.Close()
				buf := make([]byte, 4096)
				c.SetReadDeadline(time.Now().Add(5 * time.Second))
				c.Read(buf)
				c.Write([]byte("HTTP/1.1 200 OK\r\nContent-Length: 13\r\n\r\nhello-warp-ok"))
			}(c)
		}
	}()
	udp, err := srvNet.ListenUDPAddrPort(netip.MustParseAddrPort("10.0.0.1:53"))
	if err != nil {
		t.Fatal(err)
	}
	go func() {
		buf := make([]byte, 1500)
		for {
			n, addr, err := udp.ReadFrom(buf)
			if err != nil {
				return
			}
			q := buf[:n]
			i := 12
			for i < n && q[i] != 0 {
				i += int(q[i]) + 1
			}
			i += 5
			if i > n {
				continue
			}
			resp := []byte{q[0], q[1], 0x81, 0x80, 0, 1, 0, 1, 0, 0, 0, 0}
			resp = append(resp, q[12:i]...)
			resp = append(resp, 0xc0, 0x0c, 0, 1, 0, 1, 0, 0, 0, 60, 0, 4, 10, 0, 0, 1)
			udp.WriteTo(resp, addr)
		}
	}()

	// client peer: 10.0.0.2 (same shape as main())
	cliTun, cliNet, err := netstack.CreateNetTUN(
		[]netip.Addr{netip.MustParseAddr("10.0.0.2")},
		[]netip.Addr{netip.MustParseAddr("10.0.0.1")}, 1280)
	if err != nil {
		t.Fatal(err)
	}
	srvCfg, err := srv.IpcGet()
	if err != nil {
		t.Fatal(err)
	}
	srvPort := ""
	for _, line := range strings.Split(srvCfg, "\n") {
		if strings.HasPrefix(line, "listen_port=") {
			srvPort = strings.TrimPrefix(line, "listen_port=")
		}
	}
	cli := device.NewDevice(cliTun, binds[1], device.NewLogger(device.LogLevelError, "cli: "))
	if err := cli.IpcSet("private_key=" + cliPriv + "\npublic_key=" + srvPub +
		"\nendpoint=127.0.0.1:" + srvPort + "\nallowed_ip=0.0.0.0/0\nallowed_ip=::/0\npersistent_keepalive_interval=25\n"); err != nil {
		t.Fatal(err)
	}
	if err := cli.Up(); err != nil {
		t.Fatal(err)
	}
	defer cli.Close()

	socksLn, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	defer socksLn.Close()
	go func() {
		for {
			c, err := socksLn.Accept()
			if err != nil {
				return
			}
			go handleSocks(c, cliNet)
		}
	}()

	fetch := func(req []byte) string {
		c, err := net.DialTimeout("tcp", socksLn.Addr().String(), 5*time.Second)
		if err != nil {
			t.Fatal(err)
		}
		defer c.Close()
		c.SetDeadline(time.Now().Add(15 * time.Second))
		c.Write([]byte{5, 1, 0})
		resp := make([]byte, 2)
		if _, err := io.ReadFull(c, resp); err != nil {
			t.Fatal(err)
		}
		c.Write(req)
		head := make([]byte, 10)
		if _, err := io.ReadFull(c, head); err != nil {
			t.Fatal(err)
		}
		if head[1] != 0 {
			t.Fatalf("socks reply code %d", head[1])
		}
		c.Write([]byte("GET / HTTP/1.0\r\nHost: x\r\n\r\n"))
		body, _ := io.ReadAll(c)
		return string(body)
	}

	// domain form (remote DNS through tunnel)
	dom := append([]byte{5, 1, 0, 3, 12}, []byte("example.test")...)
	dom = append(dom, 0x1f, 0x90) // 8080
	if got := fetch(dom); !strings.Contains(got, "hello-warp-ok") {
		t.Fatalf("domain fetch: %q", got)
	}
	// IPv4 form
	if got := fetch([]byte{5, 1, 0, 1, 10, 0, 0, 1, 0x1f, 0x90}); !strings.Contains(got, "hello-warp-ok") {
		t.Fatalf("ip fetch: %q", got)
	}
}
