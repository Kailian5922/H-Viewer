package main

import (
	"encoding/binary"
	"encoding/hex"
	"net/netip"
	"testing"

	"golang.zx2c4.com/wireguard/conn/bindtest"
	"golang.zx2c4.com/wireguard/device"
	"golang.zx2c4.com/wireguard/tun/netstack"
)

// The probe initiation packet must be accepted by a real wireguard-go
// device acting as responder (mac1 valid, static/timestamp decrypt,
// peer lookup hits). UDP loopback is blocked in some sandboxes, so this
// feeds the packet to ConsumeMessageInitiation directly.
func TestProbeInitiationAccepted(t *testing.T) {
	device.ReservedBytes = [3]byte{0x7a, 0x51, 0x38}
	srvPriv, srvPub := keypair(t)
	cliPriv, cliPub := keypair(t)

	srvTun, _, err := netstack.CreateNetTUN(
		[]netip.Addr{netip.MustParseAddr("10.0.0.1")},
		[]netip.Addr{netip.MustParseAddr("10.0.0.1")}, 1280)
	if err != nil {
		t.Fatal(err)
	}
	binds := bindtest.NewChannelBinds()
	srv := device.NewDevice(srvTun, binds[0], device.NewLogger(device.LogLevelError, "srv: "))
	if err := srv.IpcSet("private_key=" + srvPriv + "\nlisten_port=1\npublic_key=" + cliPub + "\nallowed_ip=10.0.0.2/32\n"); err != nil {
		t.Fatal(err)
	}
	if err := srv.Up(); err != nil {
		t.Fatal(err)
	}
	defer srv.Close()

	priv, _ := hex.DecodeString(cliPriv)
	peerPub, _ := hex.DecodeString(srvPub)
	packet, err := buildInitiation(priv, peerPub, []byte{0x7a, 0x51, 0x38})
	if err != nil {
		t.Fatal(err)
	}
	if len(packet) != 148 || packet[0] != 1 {
		t.Fatalf("bad packet len/type: %d %d", len(packet), packet[0])
	}
	if packet[1] != 0x7a || packet[2] != 0x51 || packet[3] != 0x38 {
		t.Fatal("reserved bytes missing")
	}

	// Cloudflare WARP strips/zeroes the 3 reserved bytes before validating
	// WireGuard MAC1. Verify MAC1 matches the zeroed-reserved packet.
	var checker device.CookieChecker
	var pk device.NoisePublicKey
	copy(pk[:], peerPub)
	checker.Init(pk)
	zeroed := append([]byte(nil), packet...)
	zeroed[1], zeroed[2], zeroed[3] = 0, 0, 0
	if !checker.CheckMAC1(zeroed) {
		t.Fatal("mac1 verification failed on zeroed-reserved packet")
	}

	var msg device.MessageInitiation
	msg.Type = 1
	msg.Sender = binary.LittleEndian.Uint32(packet[4:])
	copy(msg.Ephemeral[:], packet[8:40])
	copy(msg.Static[:], packet[40:88])
	copy(msg.Timestamp[:], packet[88:116])
	copy(msg.MAC1[:], packet[116:132])
	copy(msg.MAC2[:], packet[132:148])
	if peer := srv.ConsumeMessageInitiation(&msg); peer == nil {
		t.Fatal("responder rejected probe initiation")
	}
}
