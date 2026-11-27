//go:build darwin

package conn

import (
	"errors"
	"golang.org/x/sys/unix"
	"testing"
)

type wakeTestConnection struct{ fd int }

func (c wakeTestConnection) Control(f func(uintptr)) error { f(uintptr(c.fd)); return nil }
func (wakeTestConnection) Read(func(uintptr) bool) error   { return errors.New("unexpected read") }
func (wakeTestConnection) Write(func(uintptr) bool) error  { return errors.New("unexpected write") }

func TestTunnelSocketWakeSetting(t *testing.T) {
	fd, err := unix.Socket(unix.AF_INET, unix.SOCK_DGRAM, 0)
	if err != nil {
		t.Fatal(err)
	}
	defer unix.Close(fd)
	// This private option is optional on macOS. Only check the integration if
	// the current system accepts it on a datagram socket.
	if err := unix.SetsockoptInt(fd, unix.SOL_SOCKET, 0x10000, 1); err != nil {
		t.Skipf("wake option unavailable: %v", err)
	}
	if value, err := unix.GetsockoptInt(fd, unix.SOL_SOCKET, 0x10000); err != nil || (value != 1 && value&0x10000 == 0) {
		t.Skipf("wake option cannot be verified on this system: value=%d error=%v", value, err)
	}
	if err := unix.SetsockoptInt(fd, unix.SOL_SOCKET, 0x10000, 0); err != nil {
		t.Skipf("wake option cannot be reset: %v", err)
	}
	if err := configureTunnelWake("udp4", "", wakeTestConnection{fd: fd}); err != nil {
		t.Fatal(err)
	}
	value, err := unix.GetsockoptInt(fd, unix.SOL_SOCKET, 0x10000)
	if err != nil {
		t.Skipf("wake option unavailable: %v", err)
	}
	if value != 1 && value&0x10000 == 0 {
		t.Fatal("tunnel socket did not opt out of wake")
	}
}
