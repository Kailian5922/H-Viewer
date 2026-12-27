// Local WireGuard peer for loopback testing warp-socks: HTTP on 10.0.0.1:8080,
// DNS on 10.0.0.1:53 answering A=10.0.0.1 for everything.
package main

import (
	"encoding/binary"
	"fmt"
	"io"
	"net/netip"
	"os"

	"golang.zx2c4.com/wireguard/conn"
	"golang.zx2c4.com/wireguard/device"
	"golang.zx2c4.com/wireguard/tun/netstack"
)

func main() {
	priv, peerPub := os.Args[1], os.Args[2]
	tunDev, tnet, err := netstack.CreateNetTUN(
		[]netip.Addr{netip.MustParseAddr("10.0.0.1")},
		[]netip.Addr{netip.MustParseAddr("10.0.0.1")}, 1280)
	if err != nil {
		panic(err)
	}
	dev := device.NewDevice(tunDev, conn.NewDefaultBind(), device.NewLogger(device.LogLevelError, "srv: "))
	uapi := "private_key=" + priv + "\nlisten_port=51820\n" +
		"public_key=" + peerPub + "\nallowed_ip=10.0.0.2/32\n"
	if err := dev.IpcSet(uapi); err != nil {
		panic(err)
	}
	if err := dev.Up(); err != nil {
		panic(err)
	}
	ln, err := tnet.ListenTCPAddrPort(netip.MustParseAddrPort("10.0.0.1:8080"))
	if err != nil {
		panic(err)
	}
	go func() {
		for {
			c, err := ln.Accept()
			if err != nil {
				return
			}
			go func() {
				defer c.Close()
				io.ReadAll(c)
			}()
			// respond immediately; curl sends request then reads
			go func() {}()
			c.Write([]byte("HTTP/1.1 200 OK\r\nContent-Length: 13\r\n\r\nhello-warp-ok"))
			c.Close()
		}
	}()
	udp, err := tnet.ListenUDPAddrPort(netip.MustParseAddrPort("10.0.0.1:53"))
	if err != nil {
		panic(err)
	}
	fmt.Println("SERVER READY")
	buf := make([]byte, 1500)
	for {
		n, addr, err := udp.ReadFrom(buf)
		if err != nil {
			return
		}
		q := buf[:n]
		if n < 12 {
			continue
		}
		// find end of qname
		i := 12
		for i < n && q[i] != 0 {
			i += int(q[i]) + 1
		}
		i += 5 // null + qtype + qclass
		if i > n {
			continue
		}
		resp := make([]byte, 0, i+16)
		resp = append(resp, q[:2]...)             // id
		resp = append(resp, 0x81, 0x80)           // flags
		resp = append(resp, 0, 1, 0, 1, 0, 0, 0, 0)
		resp = append(resp, q[12:i]...)           // question
		resp = append(resp, 0xc0, 0x0c, 0, 1, 0, 1)
		resp = append(resp, 0, 0, 0, 60)          // ttl
		resp = append(resp, 0, 4, 10, 0, 0, 1)    // A 10.0.0.1
		_ = binary.BigEndian
		udp.WriteTo(resp, addr)
	}
}
