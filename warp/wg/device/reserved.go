package device

// ReservedBytes holds the 3 reserved header bytes (Cloudflare WARP client_id
// prefix). Zero value = standard WireGuard behaviour.
var ReservedBytes [3]byte

func ReservedWord() uint32 {
	return uint32(ReservedBytes[0])<<8 | uint32(ReservedBytes[1])<<16 | uint32(ReservedBytes[2])<<24
}
