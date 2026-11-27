package main

import (
	"encoding/binary"
	"os"
	"sync"
	"testing"
	"time"

	"golang.zx2c4.com/wireguard/tun"
)

type memoryTunnel struct{}

func (memoryTunnel) File() *os.File                               { return nil }
func (memoryTunnel) Read(_ [][]byte, _ []int, _ int) (int, error) { return 0, nil }
func (memoryTunnel) Write(buffers [][]byte, _ int) (int, error)   { return len(buffers), nil }
func (memoryTunnel) MTU() (int, error)                            { return 1420, nil }
func (memoryTunnel) Name() (string, error)                        { return "utun99", nil }
func (memoryTunnel) Events() <-chan tun.Event                     { return nil }
func (memoryTunnel) Close() error                                 { return nil }
func (memoryTunnel) BatchSize() int                               { return 1 }

func testTranslator() *packetTranslator {
	return &packetTranslator{Device: memoryTunnel{}, address: [4]byte{10, 8, 0, 2}, flows: make(map[packetFlow]flowRecord), fragments: make(map[packetFragment]fragmentRecord), outgoingFragments: make(map[packetFragment]fragmentRecord)}
}
func testChecksum(parts ...[]byte) uint16 {
	var sum uint32
	for _, part := range parts {
		for len(part) > 1 {
			sum += uint32(part[0])<<8 | uint32(part[1])
			part = part[2:]
		}
		if len(part) > 0 {
			sum += uint32(part[0]) << 8
		}
	}
	for sum>>16 > 0 {
		sum = (sum & 0xffff) + (sum >> 16)
	}
	return ^uint16(sum)
}
func testTCP(src, dst [4]byte, sport, dport uint16, syn bool) []byte {
	size := 40
	if syn {
		size = 44
	}
	p := make([]byte, size)
	p[0] = 0x45
	p[8] = 64
	p[9] = 6
	binary.BigEndian.PutUint16(p[2:4], uint16(size))
	copy(p[12:16], src[:])
	copy(p[16:20], dst[:])
	binary.BigEndian.PutUint16(p[20:22], sport)
	binary.BigEndian.PutUint16(p[22:24], dport)
	p[32] = 0x50
	if syn {
		p[32] = 0x60
		p[33] = 2
		copy(p[40:44], []byte{2, 4, 0x05, 0xb4})
	}
	binary.BigEndian.PutUint16(p[10:12], testChecksum(p[:20]))
	pseudo := []byte{0, 6, 0, byte(size - 20)}
	binary.BigEndian.PutUint16(p[36:38], testChecksum(src[:], dst[:], pseudo, p[20:]))
	return p
}
func verifyTCP(t *testing.T, p []byte) {
	t.Helper()
	if testChecksum(p[:20]) != 0 {
		t.Fatal("invalid IPv4 checksum")
	}
	pseudo := []byte{0, 6, 0, byte(len(p) - 20)}
	if testChecksum(p[12:16], p[16:20], pseudo, p[20:]) != 0 {
		t.Fatal("invalid TCP checksum")
	}
}
func TestTranslationRoundTrip(t *testing.T) {
	translator := testTranslator()
	local := [4]byte{192, 168, 1, 7}
	peer := [4]byte{203, 0, 113, 10}
	request := testTCP(local, peer, 40000, 443, true)
	translator.outbound(request)
	if readAddress(request[12:16]) != translator.address {
		t.Fatal("outbound source was not translated")
	}
	if binary.BigEndian.Uint16(request[42:44]) != 1380 {
		t.Fatal("outbound MSS not clamped")
	}
	verifyTCP(t, request)
	reply := testTCP(peer, translator.address, 443, 40000, true)
	translator.inbound(reply)
	if readAddress(reply[16:20]) != local {
		t.Fatal("reply destination was not restored")
	}
	if binary.BigEndian.Uint16(reply[42:44]) != 1380 {
		t.Fatal("inbound MSS not clamped")
	}
	verifyTCP(t, reply)
}
func TestUnknownReplyRemainsUnchanged(t *testing.T) {
	translator := testTranslator()
	peer := [4]byte{203, 0, 113, 10}
	reply := testTCP(peer, translator.address, 443, 40000, false)
	before := append([]byte(nil), reply...)
	translator.inbound(reply)
	if string(before) != string(reply) {
		t.Fatal("unmatched packet changed")
	}
}
func TestCollisionDoesNotReplaceLiveFlow(t *testing.T) {
	translator := testTranslator()
	peer := [4]byte{203, 0, 113, 10}
	first := [4]byte{192, 168, 1, 2}
	second := [4]byte{192, 168, 1, 3}
	translator.outbound(testTCP(first, peer, 12345, 443, false))
	other := testTCP(second, peer, 12345, 443, false)
	if translator.outbound(other) {
		t.Fatal("ambiguous flow must not be forwarded")
	}
	if readAddress(other[12:16]) != second {
		t.Fatal("ambiguous flow was translated")
	}
	reply := testTCP(peer, translator.address, 443, 12345, false)
	translator.inbound(reply)
	if readAddress(reply[16:20]) != first {
		t.Fatal("established flow was overwritten")
	}
}
func TestDirectAndTranslatedFlowsCannotShareReplyTuple(t *testing.T) {
	peer := [4]byte{203, 0, 113, 10}
	local := [4]byte{192, 168, 1, 7}
	for _, directFirst := range []bool{true, false} {
		translator := testTranslator()
		first, second := local, translator.address
		if directFirst {
			first, second = second, first
		}
		if !translator.outbound(testTCP(first, peer, 40000, 443, false)) {
			t.Fatal("first flow was rejected")
		}
		if translator.outbound(testTCP(second, peer, 40000, 443, false)) {
			t.Fatalf("conflicting flow accepted: directFirst=%v", directFirst)
		}
		reply := testTCP(peer, translator.address, 443, 40000, false)
		translator.inbound(reply)
		if got := readAddress(reply[16:20]); got != first {
			t.Fatalf("reply went to %v instead of %v", got, first)
		}
		verifyTCP(t, reply)
	}
}

func TestMalformedPacketIsUnchanged(t *testing.T) {
	translator := testTranslator()
	packet := []byte{0x45, 0, 0, 40, 0, 0, 0, 0, 64, 6}
	before := append([]byte(nil), packet...)
	translator.outbound(packet)
	translator.inbound(packet)
	if string(packet) != string(before) {
		t.Fatal("malformed packet changed")
	}
}

func testUDP(src, dst [4]byte, sport, dport uint16, flags uint16, id uint16) []byte {
	p := make([]byte, 28)
	p[0] = 0x45
	p[8] = 64
	p[9] = 17
	binary.BigEndian.PutUint16(p[2:4], uint16(len(p)))
	binary.BigEndian.PutUint16(p[4:6], id)
	binary.BigEndian.PutUint16(p[6:8], flags)
	copy(p[12:16], src[:])
	copy(p[16:20], dst[:])
	binary.BigEndian.PutUint16(p[20:22], sport)
	binary.BigEndian.PutUint16(p[22:24], dport)
	binary.BigEndian.PutUint16(p[24:26], 8)
	binary.BigEndian.PutUint16(p[10:12], testChecksum(p[:20]))
	return p
}
func TestUDPAndFragmentedReply(t *testing.T) {
	translator := testTranslator()
	local := [4]byte{192, 168, 1, 7}
	peer := [4]byte{203, 0, 113, 10}
	request := testUDP(local, peer, 45000, 53, 0, 1)
	translator.outbound(request)
	if readAddress(request[12:16]) != translator.address || binary.BigEndian.Uint16(request[26:28]) != 0 || testChecksum(request[:20]) != 0 {
		t.Fatal("UDP source or checksum incorrect")
	}
	first := testUDP(peer, translator.address, 53, 45000, 0x2000, 123)
	translator.inbound(first)
	if readAddress(first[16:20]) != local || testChecksum(first[:20]) != 0 {
		t.Fatal("first fragment not restored")
	}
	next := testUDP(peer, translator.address, 0, 0, 1, 123)
	translator.inbound(next)
	if readAddress(next[16:20]) != local || testChecksum(next[:20]) != 0 {
		t.Fatal("following fragment not restored")
	}
}
func TestICMPErrorRestoresQuotedSource(t *testing.T) {
	translator := testTranslator()
	local := [4]byte{192, 168, 1, 7}
	peer := [4]byte{203, 0, 113, 10}
	router := [4]byte{198, 51, 100, 1}
	request := testUDP(local, peer, 45000, 53, 0, 1)
	translator.outbound(request)
	packet := make([]byte, 20+8+len(request))
	packet[0] = 0x45
	packet[8] = 64
	packet[9] = 1
	binary.BigEndian.PutUint16(packet[2:4], uint16(len(packet)))
	copy(packet[12:16], router[:])
	copy(packet[16:20], translator.address[:])
	packet[20] = 3
	packet[21] = 4
	copy(packet[28:], request)
	binary.BigEndian.PutUint16(packet[22:24], testChecksum(packet[20:]))
	binary.BigEndian.PutUint16(packet[10:12], testChecksum(packet[:20]))
	translator.inbound(packet)
	if readAddress(packet[16:20]) != local || readAddress(packet[40:44]) != local {
		t.Fatal("ICMP destination or quoted source not restored")
	}
	if testChecksum(packet[:20]) != 0 || testChecksum(packet[20:]) != 0 || testChecksum(packet[28:48]) != 0 {
		t.Fatal("ICMP or IPv4 checksum invalid")
	}
}

func TestOddOffsetMSSChecksum(t *testing.T) {
	translator := testTranslator()
	local := [4]byte{192, 168, 1, 7}
	peer := [4]byte{203, 0, 113, 10}
	packet := testTCP(local, peer, 40000, 443, false)
	packet = append(packet, 1, 2, 4, 0x05, 0xb4, 1, 1, 0)
	packet[32] = 0x70
	packet[33] = 2
	binary.BigEndian.PutUint16(packet[2:4], uint16(len(packet)))
	binary.BigEndian.PutUint16(packet[10:12], 0)
	binary.BigEndian.PutUint16(packet[10:12], testChecksum(packet[:20]))
	binary.BigEndian.PutUint16(packet[36:38], 0)
	pseudo := []byte{0, 6, 0, byte(len(packet) - 20)}
	binary.BigEndian.PutUint16(packet[36:38], testChecksum(packet[12:16], packet[16:20], pseudo, packet[20:]))
	translator.outbound(packet)
	if binary.BigEndian.Uint16(packet[43:45]) != 1380 {
		t.Fatal("MSS at odd offset was not clamped")
	}
	verifyTCP(t, packet)
}
func TestMalformedICMPErrorUnchanged(t *testing.T) {
	translator := testTranslator()
	local := [4]byte{192, 168, 1, 7}
	peer := [4]byte{203, 0, 113, 10}
	request := testUDP(local, peer, 45000, 53, 0, 1)
	translator.outbound(request)
	packet := make([]byte, 20+8+len(request))
	packet[0] = 0x45
	packet[8] = 64
	packet[9] = 1
	binary.BigEndian.PutUint16(packet[2:4], uint16(len(packet)))
	copy(packet[12:16], peer[:])
	copy(packet[16:20], translator.address[:])
	packet[20] = 3
	copy(packet[28:], request)
	binary.BigEndian.PutUint16(packet[22:24], 0x1234)
	binary.BigEndian.PutUint16(packet[10:12], testChecksum(packet[:20]))
	before := append([]byte(nil), packet...)
	translator.inbound(packet)
	if string(before) != string(packet) {
		t.Fatal("invalid ICMP error was modified")
	}
}
func TestConcurrentFlows(t *testing.T) {
	translator := testTranslator()
	peer := [4]byte{203, 0, 113, 10}
	local := [4]byte{192, 168, 1, 7}
	var group sync.WaitGroup
	for worker := 0; worker < 20; worker++ {
		group.Add(1)
		go func(port uint16) {
			defer group.Done()
			for i := 0; i < 100; i++ {
				request := testUDP(local, peer, port, 53, 0, 1)
				translator.outbound(request)
				reply := testUDP(peer, translator.address, 53, port, 0, 2)
				translator.inbound(reply)
			}
		}(uint16(10000 + worker))
	}
	group.Wait()
}

func TestChecksummedUDPTranslation(t *testing.T) {
	translator := testTranslator()
	local := [4]byte{192, 168, 1, 7}
	peer := [4]byte{203, 0, 113, 10}
	packet := testUDP(local, peer, 45000, 53, 0, 1)
	pseudo := []byte{0, 17, 0, 8}
	checksum := testChecksum(local[:], peer[:], pseudo, packet[20:])
	if checksum == 0 {
		checksum = 0xffff
	}
	binary.BigEndian.PutUint16(packet[26:28], checksum)
	translator.outbound(packet)
	if testChecksum(packet[12:16], packet[16:20], pseudo, packet[20:]) != 0 {
		t.Fatal("translated UDP checksum is invalid")
	}
}
func TestOutOfOrderFragmentIsUnchanged(t *testing.T) {
	translator := testTranslator()
	peer := [4]byte{203, 0, 113, 10}
	packet := testUDP(peer, translator.address, 0, 0, 1, 42)
	before := append([]byte(nil), packet...)
	translator.inbound(packet)
	if string(before) != string(packet) {
		t.Fatal("unknown fragment was modified")
	}
}
func TestNonSYNMSSIsNotChanged(t *testing.T) {
	translator := testTranslator()
	local := [4]byte{192, 168, 1, 7}
	peer := [4]byte{203, 0, 113, 10}
	packet := testTCP(local, peer, 40000, 443, true)
	packet[33] = 0
	binary.BigEndian.PutUint16(packet[36:38], 0)
	pseudo := []byte{0, 6, 0, byte(len(packet) - 20)}
	binary.BigEndian.PutUint16(packet[36:38], testChecksum(packet[12:16], packet[16:20], pseudo, packet[20:]))
	translator.outbound(packet)
	if binary.BigEndian.Uint16(packet[42:44]) != 1460 {
		t.Fatal("non-SYN MSS was changed")
	}
	verifyTCP(t, packet)
}
func TestExpiredCollisionCanBeReplaced(t *testing.T) {
	translator := testTranslator()
	peer := [4]byte{203, 0, 113, 10}
	first := [4]byte{192, 168, 1, 2}
	second := [4]byte{192, 168, 1, 3}
	flow := packetFlow{protocol: 17, peer: peer, localPort: 12345, peerPort: 53}
	translator.flows[flow] = flowRecord{address: first, lastSeen: time.Now().Unix() - 601}
	packet := testUDP(second, peer, 12345, 53, 0, 1)
	translator.outbound(packet)
	if readAddress(packet[12:16]) != translator.address {
		t.Fatal("expired flow prevented translation")
	}
	reply := testUDP(peer, translator.address, 53, 12345, 0, 1)
	translator.inbound(reply)
	if readAddress(reply[16:20]) != second {
		t.Fatal("reply used stale source")
	}
}
func TestTruncatedPacketIsNotChanged(t *testing.T) {
	translator := testTranslator()
	local := [4]byte{192, 168, 1, 7}
	peer := [4]byte{203, 0, 113, 10}
	packet := testUDP(local, peer, 45000, 53, 0, 1)
	binary.BigEndian.PutUint16(packet[2:4], 100)
	before := append([]byte(nil), packet...)
	translator.outbound(packet)
	if string(before) != string(packet) {
		t.Fatal("truncated packet changed")
	}
}

func TestConflictingFragmentIdentityIsNotRouted(t *testing.T) {
	translator := testTranslator()
	key := packetFragment{peer: [4]byte{203, 0, 113, 10}, id: 44, protocol: 17}
	translator.rememberFragment(key, [4]byte{192, 168, 1, 2}, false)
	translator.rememberFragment(key, [4]byte{192, 168, 1, 3}, false)
	if _, ok := translator.fragmentAddress(key, false); ok {
		t.Fatal("ambiguous fragment identity was routed")
	}
}

func testEcho(src, dst [4]byte, kind byte, id uint16) []byte {
	p := make([]byte, 28)
	p[0] = 0x45
	p[8] = 64
	p[9] = 1
	binary.BigEndian.PutUint16(p[2:4], uint16(len(p)))
	copy(p[12:16], src[:])
	copy(p[16:20], dst[:])
	p[20] = kind
	binary.BigEndian.PutUint16(p[24:26], id)
	binary.BigEndian.PutUint16(p[22:24], testChecksum(p[20:]))
	binary.BigEndian.PutUint16(p[10:12], testChecksum(p[:20]))
	return p
}
func TestEchoRoundTrip(t *testing.T) {
	translator := testTranslator()
	local := [4]byte{192, 168, 1, 7}
	peer := [4]byte{203, 0, 113, 10}
	request := testEcho(local, peer, 8, 12)
	translator.outbound(request)
	if readAddress(request[12:16]) != translator.address || testChecksum(request[:20]) != 0 || testChecksum(request[20:]) != 0 {
		t.Fatal("echo request was not translated correctly")
	}
	reply := testEcho(peer, translator.address, 0, 12)
	translator.inbound(reply)
	if readAddress(reply[16:20]) != local || testChecksum(reply[:20]) != 0 || testChecksum(reply[20:]) != 0 {
		t.Fatal("echo reply was not restored correctly")
	}
}
func TestOutgoingFragmentOnlyChangesIPHeader(t *testing.T) {
	translator := testTranslator()
	local := [4]byte{192, 168, 1, 7}
	peer := [4]byte{203, 0, 113, 10}
	first := testUDP(local, peer, 4321, 53, 0x2000, 10)
	if !translator.outbound(first) {
		t.Fatal("first fragment was not accepted")
	}
	packet := testUDP(local, peer, 4321, 53, 1, 10)
	payload := append([]byte(nil), packet[20:]...)
	translator.outbound(packet)
	if readAddress(packet[12:16]) != translator.address || testChecksum(packet[:20]) != 0 || string(packet[20:]) != string(payload) {
		t.Fatal("fragment payload or header was incorrect")
	}
}
func TestOutgoingFragmentWithoutFirstIsDropped(t *testing.T) {
	translator := testTranslator()
	packet := testUDP([4]byte{192, 168, 1, 7}, [4]byte{203, 0, 113, 10}, 4321, 53, 1, 10)
	if translator.outbound(packet) {
		t.Fatal("unmatched outgoing fragment must not be forwarded")
	}
}

type packetSequence struct {
	memoryTunnel
	packets [][]byte
	reads   int
}

func (s *packetSequence) Read(buffers [][]byte, sizes []int, offset int) (int, error) {
	if s.reads >= len(s.packets) {
		return 0, nil
	}
	packet := s.packets[s.reads]
	s.reads++
	copy(buffers[0][offset:], packet)
	sizes[0] = len(packet)
	return 1, nil
}

func TestReadReordersOutgoingFragmentsWithinBoundedQueue(t *testing.T) {
	translator := testTranslator()
	local, peer := [4]byte{192, 168, 1, 7}, [4]byte{203, 0, 113, 10}
	first := testUDP(local, peer, 4321, 53, 0x2000, 10)
	later := testUDP(local, peer, 0, 0, 1, 10)
	device := &packetSequence{packets: [][]byte{later, first}}
	translator.Device = device
	buffers, sizes := [][]byte{make([]byte, 128)}, []int{0}
	if n, err := translator.Read(buffers, sizes, 8); err != nil || n != 1 || sizes[0] != 0 || len(translator.pendingFragments) != 1 {
		t.Fatalf("unexpected held fragment: n=%d size=%d error=%v", n, sizes[0], err)
	}
	if n, err := translator.Read(buffers, sizes, 8); err != nil || n != 1 || sizes[0] != len(first) {
		t.Fatalf("first fragment was not forwarded: n=%d size=%d error=%v", n, sizes[0], err)
	}
	if n, err := translator.Read(buffers, sizes, 8); err != nil || n != 1 || sizes[0] != len(later) || device.reads != 2 {
		t.Fatalf("held fragment was not released: n=%d size=%d error=%v", n, sizes[0], err)
	}
	if readAddress(buffers[0][20:24]) != translator.address || translator.queuedBytes != 0 {
		t.Fatal("released fragment was not translated or queue accounting is incorrect")
	}
}

func TestReadReordersDirectTunnelFragments(t *testing.T) {
	translator := testTranslator()
	peer := [4]byte{203, 0, 113, 10}
	first := testUDP(translator.address, peer, 4321, 53, 0x2000, 10)
	later := testUDP(translator.address, peer, 0, 0, 1, 10)
	device := &packetSequence{packets: [][]byte{later, first}}
	translator.Device = device
	buffers, sizes := [][]byte{make([]byte, 128)}, []int{0}
	if _, err := translator.Read(buffers, sizes, 8); err != nil || sizes[0] != 0 {
		t.Fatal("direct fragment was not held")
	}
	if _, err := translator.Read(buffers, sizes, 8); err != nil || sizes[0] != len(first) {
		t.Fatal("direct first fragment was not forwarded")
	}
	if _, err := translator.Read(buffers, sizes, 8); err != nil || sizes[0] != len(later) {
		t.Fatal("direct fragment was not released")
	}
}

func TestDirectFragmentCannotUseTranslatedIdentity(t *testing.T) {
	translator := testTranslator()
	local, peer := [4]byte{192, 168, 1, 7}, [4]byte{203, 0, 113, 10}
	if !translator.outbound(testUDP(local, peer, 4321, 53, 0x2000, 10)) {
		t.Fatal("translated first fragment rejected")
	}
	if translator.outbound(testUDP(translator.address, peer, 0, 0, 1, 10)) {
		t.Fatal("direct fragment used another source's identity")
	}
}

func TestPendingFragmentQueueExpiresAndIsBounded(t *testing.T) {
	translator := testTranslator()
	packet := testUDP([4]byte{192, 168, 1, 7}, [4]byte{203, 0, 113, 10}, 0, 0, 1, 10)
	header, ok := inspectPacket(packet, false)
	if !ok {
		t.Fatal("invalid fixture")
	}
	for i := 0; i < 140; i++ {
		translator.queueFragment(packet, header)
	}
	if len(translator.pendingFragments) != 128 {
		t.Fatalf("queue exceeded its limit: %d", len(translator.pendingFragments))
	}
	translator.expirePending(time.Now().Unix() + 31)
	if len(translator.pendingFragments) != 0 || translator.queuedBytes != 0 {
		t.Fatal("expired fragments were not removed")
	}
}

type captureTunnel struct {
	memoryTunnel
	packets [][]byte
}

func (c *captureTunnel) Write(buffers [][]byte, offset int) (int, error) {
	for _, buffer := range buffers {
		c.packets = append(c.packets, append([]byte(nil), buffer[offset:]...))
	}
	return len(buffers), nil
}

func framePacket(packet []byte, offset int) []byte {
	buffer := make([]byte, offset+len(packet))
	copy(buffer[offset:], packet)
	return buffer
}

func TestWriteReordersIncomingFragments(t *testing.T) {
	translator := testTranslator()
	local, peer := [4]byte{192, 168, 1, 7}, [4]byte{203, 0, 113, 10}
	translator.outbound(testUDP(local, peer, 45000, 53, 0, 1))
	device := &captureTunnel{}
	translator.Device = device
	later := testUDP(peer, translator.address, 0, 0, 1, 123)
	first := testUDP(peer, translator.address, 53, 45000, 0x2000, 123)
	if n, err := translator.Write([][]byte{framePacket(later, 8)}, 8); err != nil || n != 1 || len(device.packets) != 0 {
		t.Fatalf("fragment was not held: n=%d writes=%d error=%v", n, len(device.packets), err)
	}
	if n, err := translator.Write([][]byte{framePacket(first, 8)}, 8); err != nil || n != 1 || len(device.packets) != 2 {
		t.Fatalf("fragments were not released: n=%d writes=%d error=%v", n, len(device.packets), err)
	}
	for _, packet := range device.packets {
		if readAddress(packet[16:20]) != local || testChecksum(packet[:20]) != 0 {
			t.Fatal("incoming fragment was not restored correctly")
		}
	}
	if translator.incomingBytes != 0 {
		t.Fatal("incoming queue accounting is incorrect")
	}
}

func TestWritePreservesDirectTunnelFragments(t *testing.T) {
	translator := testTranslator()
	peer := [4]byte{203, 0, 113, 10}
	device := &captureTunnel{}
	translator.Device = device
	later := testUDP(peer, translator.address, 0, 0, 1, 99)
	first := testUDP(peer, translator.address, 53, 55555, 0x2000, 99)
	if _, err := translator.Write([][]byte{framePacket(later, 8)}, 8); err != nil {
		t.Fatal(err)
	}
	if _, err := translator.Write([][]byte{framePacket(first, 8)}, 8); err != nil {
		t.Fatal(err)
	}
	if len(device.packets) != 2 || readAddress(device.packets[1][16:20]) != translator.address {
		t.Fatal("direct tunnel fragments were not preserved")
	}
}

func TestIncomingFragmentQueueExpiresAndIsBounded(t *testing.T) {
	translator := testTranslator()
	packet := testUDP([4]byte{203, 0, 113, 10}, translator.address, 0, 0, 1, 10)
	key := packetFragment{peer: [4]byte{203, 0, 113, 10}, id: 10, protocol: 17}
	now := time.Now().Unix()
	for i := 0; i < 140; i++ {
		translator.holdIncoming(key, packet, now)
	}
	if len(translator.incomingPending) != 128 {
		t.Fatalf("incoming queue exceeded its limit: %d", len(translator.incomingPending))
	}
	translator.expireIncoming(now + 31)
	if len(translator.incomingPending) != 0 || translator.incomingBytes != 0 {
		t.Fatal("expired incoming fragments were not removed")
	}
}

func TestConcurrentIncomingFragmentWrites(t *testing.T) {
	translator := testTranslator()
	local, peer := [4]byte{192, 168, 1, 7}, [4]byte{203, 0, 113, 10}
	device := &captureTunnel{}
	translator.Device = device
	var workers sync.WaitGroup
	for i := 0; i < 80; i++ {
		port, id := uint16(40000+i), uint16(i+1)
		translator.outbound(testUDP(local, peer, port, 53, 0, id))
		workers.Add(1)
		go func() {
			defer workers.Done()
			later := testUDP(peer, translator.address, 0, 0, 1, id)
			first := testUDP(peer, translator.address, 53, port, 0x2000, id)
			if _, err := translator.Write([][]byte{framePacket(later, 8)}, 8); err != nil {
				t.Error(err)
			}
			if _, err := translator.Write([][]byte{framePacket(first, 8)}, 8); err != nil {
				t.Error(err)
			}
		}()
	}
	workers.Wait()
	if len(device.packets) != 160 {
		t.Fatalf("unexpected packet count: %d", len(device.packets))
	}
	for _, packet := range device.packets {
		if readAddress(packet[16:20]) != local {
			t.Fatal("packet was delivered to the wrong destination")
		}
	}
}

type packetBatch struct {
	memoryTunnel
	packets [][]byte
}

func (b packetBatch) Read(buffers [][]byte, sizes []int, offset int) (int, error) {
	for i, packet := range b.packets {
		copy(buffers[i][offset:], packet)
		sizes[i] = len(packet)
	}
	return len(b.packets), nil
}

func TestReadDropsAmbiguousPacketInBatch(t *testing.T) {
	translator := testTranslator()
	peer := [4]byte{203, 0, 113, 10}
	translator.outbound(testTCP([4]byte{192, 168, 1, 2}, peer, 12345, 443, false))
	translator.Device = packetBatch{packets: [][]byte{
		testTCP([4]byte{192, 168, 1, 3}, peer, 12345, 443, false),
		testUDP([4]byte{192, 168, 1, 3}, peer, 12346, 53, 0, 1),
	}}
	buffers := [][]byte{make([]byte, 100), make([]byte, 100)}
	sizes := make([]int, 2)
	count, err := translator.Read(buffers, sizes, 8)
	if err != nil || count != 2 || sizes[0] != 0 || sizes[1] != 28 {
		t.Fatalf("unexpected batch result: count=%d sizes=%v error=%v", count, sizes, err)
	}
	if readAddress(buffers[1][20:24]) != translator.address {
		t.Fatal("valid packet was not translated")
	}
}
func TestActiveReplyRefreshesFlow(t *testing.T) {
	translator := testTranslator()
	local := [4]byte{192, 168, 1, 7}
	peer := [4]byte{203, 0, 113, 10}
	key := packetFlow{protocol: 17, peer: peer, localPort: 45000, peerPort: 53}
	translator.flows[key] = flowRecord{address: local, lastSeen: time.Now().Unix() - 590}
	reply := testUDP(peer, translator.address, 53, 45000, 0, 1)
	translator.inbound(reply)
	if readAddress(reply[16:20]) != local || time.Now().Unix()-translator.flows[key].lastSeen > 2 {
		t.Fatal("active flow was not refreshed")
	}
}

func TestExpiredFlowDoesNotAcceptAReply(t *testing.T) {
	translator := testTranslator()
	flow := packetFlow{protocol: 17, peer: [4]byte{203, 0, 113, 7}, localPort: 5000, peerPort: 53}
	translator.flows[flow] = flowRecord{address: [4]byte{192, 168, 1, 2}, lastSeen: time.Now().Unix() - 601}
	if _, found := translator.lookup(flow); found {
		t.Fatal("an expired flow must not route a late reply")
	}
	if _, found := translator.flows[flow]; found {
		t.Fatal("expired flow was not removed")
	}
}
func TestUnmatchedQuotedFlowRemainsUnchanged(t *testing.T) {
	translator := testTranslator()
	local := [4]byte{10, 8, 0, 2}
	peer := [4]byte{203, 0, 113, 10}
	quote := testUDP(local, peer, 45000, 53, 0, 1)
	packet := make([]byte, 20+8+len(quote))
	packet[0] = 0x45
	packet[8] = 64
	packet[9] = 1
	binary.BigEndian.PutUint16(packet[2:4], uint16(len(packet)))
	copy(packet[12:16], peer[:])
	copy(packet[16:20], translator.address[:])
	packet[20] = 3
	copy(packet[28:], quote)
	binary.BigEndian.PutUint16(packet[22:24], testChecksum(packet[20:]))
	binary.BigEndian.PutUint16(packet[10:12], testChecksum(packet[:20]))
	before := append([]byte(nil), packet...)
	translator.inbound(packet)
	if string(before) != string(packet) {
		t.Fatal("unknown ICMP flow was modified")
	}
}

type mtuTunnel struct {
	memoryTunnel
	value int
}

func (t mtuTunnel) MTU() (int, error) { return t.value, nil }
func TestMSSUsesTunnelMTU(t *testing.T) {
	translator := testTranslator()
	translator.Device = mtuTunnel{value: 1280}
	local := [4]byte{192, 168, 1, 7}
	peer := [4]byte{203, 0, 113, 10}
	packet := testTCP(local, peer, 40000, 443, true)
	translator.outbound(packet)
	if binary.BigEndian.Uint16(packet[42:44]) != 1240 {
		t.Fatal("MSS did not reflect tunnel MTU")
	}
	verifyTCP(t, packet)
}
func TestMalformedTCPOptionsAreNotClamped(t *testing.T) {
	translator := testTranslator()
	local := [4]byte{192, 168, 1, 7}
	peer := [4]byte{203, 0, 113, 10}
	packet := testTCP(local, peer, 40000, 443, true)
	packet[41] = 9
	binary.BigEndian.PutUint16(packet[36:38], 0)
	pseudo := []byte{0, 6, 0, byte(len(packet) - 20)}
	binary.BigEndian.PutUint16(packet[36:38], testChecksum(packet[12:16], packet[16:20], pseudo, packet[20:]))
	translator.outbound(packet)
	if binary.BigEndian.Uint16(packet[42:44]) != 1460 {
		t.Fatal("malformed MSS option was modified")
	}
	verifyTCP(t, packet)
}
func TestTruncatedTransportHeaderIsUnchanged(t *testing.T) {
	translator := testTranslator()
	local := [4]byte{192, 168, 1, 7}
	peer := [4]byte{203, 0, 113, 10}
	packet := testTCP(local, peer, 40000, 443, false)[:28]
	binary.BigEndian.PutUint16(packet[2:4], uint16(len(packet)))
	binary.BigEndian.PutUint16(packet[10:12], 0)
	binary.BigEndian.PutUint16(packet[10:12], testChecksum(packet[:20]))
	before := append([]byte(nil), packet...)
	translator.outbound(packet)
	if string(before) != string(packet) {
		t.Fatal("incomplete TCP header was translated")
	}
}

func makeICMPError(src, dst [4]byte, kind byte, quote []byte, extended bool) []byte {
	length := 20 + 8 + len(quote)
	if extended {
		length += 8
	}
	p := make([]byte, length)
	p[0] = 0x45
	p[8] = 64
	p[9] = 1
	binary.BigEndian.PutUint16(p[2:4], uint16(length))
	copy(p[12:16], src[:])
	copy(p[16:20], dst[:])
	p[20] = kind
	copy(p[28:], quote)
	if extended {
		p[25] = byte(len(quote) / 4)
		copy(p[28+len(quote):], []byte{0x20, 0, 0, 4, 1, 2, 3, 4})
	}
	binary.BigEndian.PutUint16(p[22:24], testChecksum(p[20:]))
	binary.BigEndian.PutUint16(p[10:12], testChecksum(p[:20]))
	return p
}
func TestControlErrorVariantsAndExtension(t *testing.T) {
	local := [4]byte{192, 168, 1, 7}
	peer := [4]byte{203, 0, 113, 10}
	router := [4]byte{198, 51, 100, 1}
	for _, kind := range []byte{3, 11, 12} {
		translator := testTranslator()
		request := testUDP(local, peer, 45000, 53, 0, 1)
		translator.outbound(request)
		quote := make([]byte, 32)
		copy(quote[:20], request[:20])
		quote[0] = 0x46
		binary.BigEndian.PutUint16(quote[2:4], 32)
		copy(quote[24:], request[20:])
		binary.BigEndian.PutUint16(quote[10:12], 0)
		binary.BigEndian.PutUint16(quote[10:12], testChecksum(quote[:24]))
		packet := makeICMPError(router, translator.address, kind, quote, true)
		extension := append([]byte(nil), packet[len(packet)-8:]...)
		translator.inbound(packet)
		if readAddress(packet[16:20]) != local || readAddress(packet[40:44]) != local || string(packet[len(packet)-8:]) != string(extension) {
			t.Fatal("ICMP error fields or extension incorrect")
		}
		if testChecksum(packet[:20]) != 0 || testChecksum(packet[20:]) != 0 || testChecksum(packet[28:52]) != 0 {
			t.Fatal("ICMP error checksums invalid")
		}
	}
}
