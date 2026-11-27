// IPv4 address translation for packets redirected into a WireGuard tunnel.
package main

import (
	"encoding/binary"
	"io"
	"net"
	"os"
	"sync"
	"time"

	"golang.zx2c4.com/wireguard/device"
	"golang.zx2c4.com/wireguard/tun"
)

type packetFlow struct {
	protocol            byte
	peer                [4]byte
	localPort, peerPort uint16
}
type packetFragment struct {
	peer     [4]byte
	id       uint16
	protocol byte
}
type flowRecord struct {
	address  [4]byte
	lastSeen int64
}
type fragmentRecord struct {
	address   [4]byte
	lastSeen  int64
	ambiguous bool
}
type queuedFragment struct {
	key    packetFragment
	source [4]byte
	packet []byte
	added  int64
}
type queuedIncomingFragment struct {
	key    packetFragment
	packet []byte
	added  int64
}
type packetTranslator struct {
	tun.Device
	address           [4]byte
	mutex             sync.Mutex
	flows             map[packetFlow]flowRecord
	fragments         map[packetFragment]fragmentRecord
	outgoingFragments map[packetFragment]fragmentRecord
	inserts           uint64
	// The WireGuard device has one TUN reader. These queues are used only by
	// that reader; translation maps shared with Write remain mutex-protected.
	pendingFragments []queuedFragment
	readyFragments   [][]byte
	queuedBytes      int
	writeMutex       sync.Mutex
	incomingPending  []queuedIncomingFragment
	incomingBytes    int
}

func wrapTunnelDevice(device tun.Device, logger *device.Logger) tun.Device {
	configured := os.Getenv("WG_NAT_SOURCE")
	if configured == "" {
		return device
	}
	address := net.ParseIP(configured).To4()
	if address == nil {
		logger.Errorf("Invalid tunnel source address; translation is disabled")
		return device
	}
	var ip [4]byte
	copy(ip[:], address)
	return &packetTranslator{Device: device, address: ip, flows: make(map[packetFlow]flowRecord), fragments: make(map[packetFragment]fragmentRecord), outgoingFragments: make(map[packetFragment]fragmentRecord)}
}

// Read is from the host to WireGuard; Write is from WireGuard to the host.
func (t *packetTranslator) Read(buffers [][]byte, sizes []int, offset int) (int, error) {
	if offset >= 0 && len(t.readyFragments) > 0 {
		count := 0
		for len(t.readyFragments) > 0 && count < len(buffers) && count < len(sizes) {
			packet := t.readyFragments[0]
			t.readyFragments[0] = nil
			t.readyFragments = t.readyFragments[1:]
			t.queuedBytes -= len(packet)
			if offset > len(buffers[count]) || len(packet) > len(buffers[count])-offset {
				continue
			}
			copy(buffers[count][offset:], packet)
			sizes[count] = len(packet)
			count++
		}
		if count > 0 {
			return count, nil
		}
	}
	n, err := t.Device.Read(buffers, sizes, offset)
	if offset < 0 {
		return n, err
	}
	t.expirePending(time.Now().Unix())
	for i := 0; i < n && i < len(buffers) && i < len(sizes); i++ {
		if sizes[i] > 0 && offset <= len(buffers[i]) && sizes[i] <= len(buffers[i])-offset {
			packet := buffers[i][offset : offset+sizes[i]]
			header, valid := inspectPacket(packet, false)
			if !t.outbound(packet) {
				if valid && header.offset != 0 {
					t.queueFragment(packet[:header.total], header)
				}
				sizes[i] = 0
			} else if valid && header.offset == 0 && header.more {
				t.releasePending(packet, header)
			}
		}
	}
	return n, err
}

// Hold a small number of out-of-order fragments until their first fragment
// identifies the flow. Ambiguous IDs and overflowing queues fail closed.
func (t *packetTranslator) queueFragment(packet []byte, header packetHeader) {
	key := packetFragment{peer: readAddress(packet[16:20]), id: binary.BigEndian.Uint16(packet[4:6]), protocol: header.protocol}
	t.mutex.Lock()
	record, exists := t.outgoingFragments[key]
	if exists && time.Now().Unix()-record.lastSeen > 30 {
		delete(t.outgoingFragments, key)
		exists = false
	}
	t.mutex.Unlock()
	if exists || len(t.pendingFragments)+len(t.readyFragments) >= 128 || t.queuedBytes+len(packet) > 1024*1024 {
		return
	}
	copyOfPacket := append([]byte(nil), packet...)
	t.pendingFragments = append(t.pendingFragments, queuedFragment{key: key, source: readAddress(packet[12:16]), packet: copyOfPacket, added: time.Now().Unix()})
	t.queuedBytes += len(copyOfPacket)
}

func (t *packetTranslator) expirePending(now int64) {
	remaining := t.pendingFragments[:0]
	for _, fragment := range t.pendingFragments {
		if now-fragment.added > 30 {
			t.queuedBytes -= len(fragment.packet)
			continue
		}
		remaining = append(remaining, fragment)
	}
	for i := len(remaining); i < len(t.pendingFragments); i++ {
		t.pendingFragments[i] = queuedFragment{}
	}
	t.pendingFragments = remaining
}

func (t *packetTranslator) releasePending(first []byte, header packetHeader) {
	key := packetFragment{peer: readAddress(first[16:20]), id: binary.BigEndian.Uint16(first[4:6]), protocol: header.protocol}
	source, found := t.fragmentAddress(key, true)
	if !found {
		return
	}
	remaining := t.pendingFragments[:0]
	for _, fragment := range t.pendingFragments {
		if fragment.key == key && fragment.source == source {
			if t.outbound(fragment.packet) {
				t.readyFragments = append(t.readyFragments, fragment.packet)
			} else {
				t.queuedBytes -= len(fragment.packet)
			}
			continue
		}
		remaining = append(remaining, fragment)
	}
	for i := len(remaining); i < len(t.pendingFragments); i++ {
		t.pendingFragments[i] = queuedFragment{}
	}
	t.pendingFragments = remaining
}
func (t *packetTranslator) Write(buffers [][]byte, offset int) (int, error) {
	if offset < 0 {
		return t.Device.Write(buffers, offset)
	}
	// WireGuard may write from multiple peer goroutines. Serialize translation,
	// queue management and device writes so a first fragment always precedes
	// fragments released for the same datagram.
	t.writeMutex.Lock()
	defer t.writeMutex.Unlock()
	now := time.Now().Unix()
	t.expireIncoming(now)
	packets := make([][]byte, 0, len(buffers))
	for _, buffer := range buffers {
		if offset > len(buffer) {
			return 0, io.ErrShortBuffer
		}
		packet := buffer[offset:]
		header, valid := inspectPacket(packet, false)
		if !valid || readAddress(packet[16:20]) != t.address {
			t.inbound(packet)
			packets = append(packets, buffer)
			continue
		}
		key := packetFragment{peer: readAddress(packet[12:16]), id: binary.BigEndian.Uint16(packet[4:6]), protocol: header.protocol}
		if header.offset != 0 {
			exists, ambiguous := t.incomingFragmentState(key, now)
			if !exists {
				t.holdIncoming(key, packet[:header.total], now)
				continue
			}
			if ambiguous {
				continue
			}
			t.inbound(packet)
			packets = append(packets, buffer)
			continue
		}
		t.inbound(packet)
		packets = append(packets, buffer)
		if header.more {
			exists, _ := t.incomingFragmentState(key, now)
			if !exists {
				// No translated flow means this is a direct tunnel-address flow.
				t.rememberFragment(key, t.address, false)
			}
			if _, valid := t.fragmentAddress(key, false); valid {
				packets = append(packets, t.releaseIncoming(key, offset)...)
			}
		}
	}
	batch := t.Device.BatchSize()
	if batch < 1 {
		batch = 1
	}
	for start := 0; start < len(packets); start += batch {
		end := start + batch
		if end > len(packets) {
			end = len(packets)
		}
		written, err := t.Device.Write(packets[start:end], offset)
		if err != nil {
			return 0, err
		}
		if written != end-start {
			return 0, io.ErrShortWrite
		}
	}
	return len(buffers), nil
}

func (t *packetTranslator) incomingFragmentState(key packetFragment, now int64) (bool, bool) {
	t.mutex.Lock()
	defer t.mutex.Unlock()
	record, exists := t.fragments[key]
	if exists && now-record.lastSeen > 30 {
		delete(t.fragments, key)
		return false, false
	}
	return exists, exists && record.ambiguous
}

func (t *packetTranslator) holdIncoming(key packetFragment, packet []byte, now int64) {
	if len(t.incomingPending) >= 128 || t.incomingBytes+len(packet) > 1024*1024 {
		return
	}
	copyOfPacket := append([]byte(nil), packet...)
	t.incomingPending = append(t.incomingPending, queuedIncomingFragment{key: key, packet: copyOfPacket, added: now})
	t.incomingBytes += len(copyOfPacket)
}

func (t *packetTranslator) expireIncoming(now int64) {
	remaining := t.incomingPending[:0]
	for _, fragment := range t.incomingPending {
		if now-fragment.added > 30 {
			t.incomingBytes -= len(fragment.packet)
			continue
		}
		remaining = append(remaining, fragment)
	}
	for i := len(remaining); i < len(t.incomingPending); i++ {
		t.incomingPending[i] = queuedIncomingFragment{}
	}
	t.incomingPending = remaining
}

func (t *packetTranslator) releaseIncoming(key packetFragment, offset int) [][]byte {
	var released [][]byte
	remaining := t.incomingPending[:0]
	for _, fragment := range t.incomingPending {
		if fragment.key == key {
			t.inbound(fragment.packet)
			buffer := make([]byte, offset+len(fragment.packet))
			copy(buffer[offset:], fragment.packet)
			released = append(released, buffer)
			t.incomingBytes -= len(fragment.packet)
			continue
		}
		remaining = append(remaining, fragment)
	}
	for i := len(remaining); i < len(t.incomingPending); i++ {
		t.incomingPending[i] = queuedIncomingFragment{}
	}
	t.incomingPending = remaining
	return released
}

type packetHeader struct {
	length   int
	total    int
	protocol byte
	offset   uint16
	more     bool
}

func inspectPacket(p []byte, quoted bool) (packetHeader, bool) {
	if len(p) < 20 || p[0]>>4 != 4 {
		return packetHeader{}, false
	}
	header := int(p[0]&15) * 4
	total := int(binary.BigEndian.Uint16(p[2:4]))
	if header < 20 || header > len(p) || total < header || (!quoted && total > len(p)) {
		return packetHeader{}, false
	}
	if quoted && total > len(p) {
		total = len(p)
	}
	flags := binary.BigEndian.Uint16(p[6:8])
	return packetHeader{length: header, total: total, protocol: p[9], offset: flags & 0x1fff, more: flags&0x2000 != 0}, true
}
func readAddress(p []byte) (value [4]byte) { copy(value[:], p); return }

// Update a one's-complement checksum as 16-bit words are changed (RFC 1624).
func adjustWord(sum uint16, before uint16, after uint16) uint16 {
	result := uint32(^sum) + uint32(^before) + uint32(after)
	for result>>16 != 0 {
		result = (result & 0xffff) + (result >> 16)
	}
	return ^uint16(result)
}
func changeAddress(p []byte, h packetHeader, index int, replacement [4]byte) {
	previous := readAddress(p[index : index+4])
	if previous == replacement {
		return
	}
	ipSum := binary.BigEndian.Uint16(p[10:12])
	for i := 0; i < 4; i += 2 {
		ipSum = adjustWord(ipSum, binary.BigEndian.Uint16(previous[i:i+2]), binary.BigEndian.Uint16(replacement[i:i+2]))
	}
	binary.BigEndian.PutUint16(p[10:12], ipSum)
	if h.offset == 0 && (h.protocol == 6 || h.protocol == 17) {
		position := h.length + 16
		if h.protocol == 17 {
			position = h.length + 6
		}
		if position+2 <= len(p) && position+2 <= h.total {
			checksum := binary.BigEndian.Uint16(p[position : position+2])
			if h.protocol != 17 || checksum != 0 {
				for i := 0; i < 4; i += 2 {
					checksum = adjustWord(checksum, binary.BigEndian.Uint16(previous[i:i+2]), binary.BigEndian.Uint16(replacement[i:i+2]))
				}
				if h.protocol == 17 && checksum == 0 {
					checksum = 0xffff
				}
				binary.BigEndian.PutUint16(p[position:position+2], checksum)
			}
		}
	}
	copy(p[index:index+4], replacement[:])
}
func checksum(data []byte) uint16 {
	var sum uint32
	for len(data) >= 2 {
		sum += uint32(binary.BigEndian.Uint16(data[:2]))
		data = data[2:]
	}
	if len(data) == 1 {
		sum += uint32(data[0]) << 8
	}
	for sum>>16 != 0 {
		sum = (sum & 0xffff) + (sum >> 16)
	}
	return ^uint16(sum)
}

func flowFor(p []byte, h packetHeader, outgoing bool) (packetFlow, bool) {
	flow := packetFlow{protocol: h.protocol}
	if outgoing {
		flow.peer = readAddress(p[16:20])
	} else {
		flow.peer = readAddress(p[12:16])
	}
	start := h.length
	if h.offset != 0 {
		return flow, false
	}
	switch h.protocol {
	case 6, 17:
		if start+4 > h.total {
			return flow, false
		}
		first := binary.BigEndian.Uint16(p[start : start+2])
		second := binary.BigEndian.Uint16(p[start+2 : start+4])
		if outgoing {
			flow.localPort, flow.peerPort = first, second
		} else {
			flow.localPort, flow.peerPort = second, first
		}
	case 1:
		if start+8 > h.total || (outgoing && p[start] != 8) || (!outgoing && p[start] != 0) {
			return flow, false
		}
		flow.localPort = binary.BigEndian.Uint16(p[start+4 : start+6])
	default:
		return flow, false
	}
	return flow, true
}
func (t *packetTranslator) remember(flow packetFlow, address [4]byte) bool {
	t.mutex.Lock()
	defer t.mutex.Unlock()
	now := time.Now().Unix()
	if old, exists := t.flows[flow]; exists && old.address != address && now-old.lastSeen <= 600 {
		// A reverse packet cannot distinguish two original sources sharing the
		// same tuple. Keep the established mapping instead of misdelivering it.
		return false
	}
	if _, exists := t.flows[flow]; !exists {
		t.inserts++
		if t.inserts%4096 == 0 || len(t.flows) >= 65536 {
			for key, value := range t.flows {
				if now-value.lastSeen > 600 {
					delete(t.flows, key)
				}
			}
		}
		if len(t.flows) >= 65536 {
			return false
		}
	}
	t.flows[flow] = flowRecord{address: address, lastSeen: now}
	return true
}
func (t *packetTranslator) lookup(flow packetFlow) ([4]byte, bool) {
	t.mutex.Lock()
	defer t.mutex.Unlock()
	record, ok := t.flows[flow]
	if ok {
		now := time.Now().Unix()
		if now-record.lastSeen > 600 {
			delete(t.flows, flow)
			return [4]byte{}, false
		}
		record.lastSeen = now
		t.flows[flow] = record
	}
	return record.address, ok
}
func (t *packetTranslator) rememberFragment(key packetFragment, address [4]byte, outbound bool) {
	t.mutex.Lock()
	defer t.mutex.Unlock()
	fragments := t.fragments
	if outbound {
		fragments = t.outgoingFragments
	}
	now := time.Now().Unix()
	if previous, exists := fragments[key]; exists && now-previous.lastSeen <= 30 {
		if previous.ambiguous || previous.address != address {
			previous.ambiguous = true
		}
		previous.lastSeen = now
		fragments[key] = previous
		return
	}
	delete(fragments, key)
	if len(fragments) >= 4096 {
		for k, v := range fragments {
			if now-v.lastSeen > 30 {
				delete(fragments, k)
			}
		}
	}
	if len(fragments) < 4096 {
		fragments[key] = fragmentRecord{address: address, lastSeen: now}
	}
}
func (t *packetTranslator) fragmentAddress(key packetFragment, outbound bool) ([4]byte, bool) {
	t.mutex.Lock()
	defer t.mutex.Unlock()
	fragments := t.fragments
	if outbound {
		fragments = t.outgoingFragments
	}
	record, ok := fragments[key]
	if ok && time.Now().Unix()-record.lastSeen > 30 {
		delete(fragments, key)
		ok = false
	}
	if record.ambiguous {
		ok = false
	}
	return record.address, ok
}

func (t *packetTranslator) outbound(packet []byte) bool {
	if len(packet) > 0 && packet[0]>>4 == 6 {
		return true
	}
	h, ok := inspectPacket(packet, false)
	if !ok {
		return false
	}
	packet = packet[:h.total]
	if h.offset == 0 && ((h.protocol == 6 && h.total < h.length+20) || (h.protocol == 17 && h.total < h.length+8)) {
		return false
	}
	if h.protocol == 6 && h.offset == 0 {
		t.clampTCP(packet, h)
	}
	original := readAddress(packet[12:16])
	fragment := packetFragment{peer: readAddress(packet[16:20]), id: binary.BigEndian.Uint16(packet[4:6]), protocol: h.protocol}
	if original == t.address {
		// Direct tunnel traffic can share reverse tuples and fragment IDs with
		// translated traffic. Reserve their identities before forwarding.
		if h.offset == 0 {
			if flow, valid := flowFor(packet, h, true); valid && !t.remember(flow, original) {
				return false
			}
			if h.more {
				t.rememberFragment(fragment, original, true)
				if source, found := t.fragmentAddress(fragment, true); !found || source != original {
					return false
				}
			}
		} else if source, found := t.fragmentAddress(fragment, true); !found || source != original {
			return false
		}
		return true
	}
	if h.offset == 0 {
		flow, valid := flowFor(packet, h, true)
		if !valid || !t.remember(flow, original) {
			return false
		}
		if h.more {
			t.rememberFragment(fragment, original, true)
			if source, found := t.fragmentAddress(fragment, true); !found || source != original {
				return false
			}
		}
	} else if source, found := t.fragmentAddress(fragment, true); !found || source != original {
		return false
	}
	changeAddress(packet, h, 12, t.address)
	return true
}

func (t *packetTranslator) inbound(packet []byte) {
	h, ok := inspectPacket(packet, false)
	if !ok {
		return
	}
	packet = packet[:h.total]
	if h.offset == 0 && ((h.protocol == 6 && h.total < h.length+20) || (h.protocol == 17 && h.total < h.length+8)) {
		return
	}
	if h.protocol == 6 && h.offset == 0 {
		t.clampTCP(packet, h)
	}
	if readAddress(packet[16:20]) != t.address {
		return
	}
	fragment := packetFragment{peer: readAddress(packet[12:16]), id: binary.BigEndian.Uint16(packet[4:6]), protocol: h.protocol}
	if h.offset != 0 {
		if original, found := t.fragmentAddress(fragment, false); found {
			changeAddress(packet, h, 16, original)
		}
		return
	}
	if h.protocol == 1 && h.length+8 <= h.total {
		switch packet[h.length] {
		case 3, 11, 12:
			t.translateControlError(packet, h)
			return
		}
	}
	flow, valid := flowFor(packet, h, false)
	if !valid {
		return
	}
	original, found := t.lookup(flow)
	if !found {
		return
	}
	if h.more {
		t.rememberFragment(fragment, original, false)
	}
	changeAddress(packet, h, 16, original)
}

func (t *packetTranslator) translateControlError(packet []byte, outer packetHeader) {
	if outer.more || outer.offset != 0 || outer.total < outer.length+8+20+8 || checksum(packet[:outer.length]) != 0 {
		return
	}
	message := packet[outer.length:outer.total]
	if checksum(message) != 0 {
		return
	}
	quoted := message[8:]
	if length := int(message[5]) * 4; length != 0 {
		if length > len(quoted) {
			return
		}
		quoted = quoted[:length]
	}
	inner, valid := inspectPacket(quoted, true)
	if !valid || inner.offset != 0 || inner.total < inner.length+8 || checksum(quoted[:inner.length]) != 0 ||
		(inner.protocol != 6 && inner.protocol != 17) || readAddress(quoted[12:16]) != t.address {
		return
	}
	flow, valid := flowFor(quoted, inner, true)
	if !valid {
		return
	}
	original, found := t.lookup(flow)
	if !found {
		return
	}
	changeAddress(quoted, inner, 12, original)
	changeAddress(packet, outer, 16, original)
	binary.BigEndian.PutUint16(message[2:4], 0)
	binary.BigEndian.PutUint16(message[2:4], checksum(message))
}

func (t *packetTranslator) clampTCP(packet []byte, h packetHeader) {
	start := h.length
	if start+20 > h.total || packet[start+13]&2 == 0 {
		return
	}
	headerLength := int(packet[start+12]>>4) * 4
	if headerLength < 20 || start+headerLength > h.total {
		return
	}
	mtu, err := t.Device.MTU()
	if err != nil || mtu < 576 || mtu > 65535 {
		mtu = 1420
	}
	ceiling := uint16(mtu - 40)
	options := packet[start : start+headerLength]
	for i := 20; i < headerLength; {
		kind := options[i]
		if kind == 0 {
			return
		}
		if kind == 1 {
			i++
			continue
		}
		if i+1 >= headerLength {
			return
		}
		length := int(options[i+1])
		if length < 2 || i+length > headerLength {
			return
		}
		if kind == 2 && length == 4 {
			old := binary.BigEndian.Uint16(options[i+2 : i+4])
			if old <= ceiling {
				return
			}
			binary.BigEndian.PutUint16(options[i+2:i+4], ceiling)
			updated := ceiling
			if i%2 != 0 {
				old = old>>8 | old<<8
				updated = updated>>8 | updated<<8
			}
			current := binary.BigEndian.Uint16(options[16:18])
			binary.BigEndian.PutUint16(options[16:18], adjustWord(current, old, updated))
			return
		}
		i += length
	}
}
