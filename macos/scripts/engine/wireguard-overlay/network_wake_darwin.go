//go:build darwin

package conn

import (
	"syscall"

	"golang.org/x/sys/unix"
)

// Ask macOS not to wake a sleeping machine for traffic on tunnel sockets.
// XNU defines this as a private socket option, so it may be unavailable on
// some macOS releases. The socket remains usable if setting it fails.
// https://github.com/apple-oss-distributions/xnu/blob/main/bsd/sys/socket.h
func configureTunnelWake(_, _ string, connection syscall.RawConn) error {
	return connection.Control(func(descriptor uintptr) {
		const noWakeFromSleep = 0x10000
		_ = unix.SetsockoptInt(int(descriptor), unix.SOL_SOCKET, noWakeFromSleep, 1)
	})
}

func init() { controlFns = append(controlFns, configureTunnelWake) }
