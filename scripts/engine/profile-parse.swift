import Foundation
import Darwin

// Converts a single-peer WireGuard profile into input for wg setconf.
// The input and output paths are supplied by the caller, which owns their lifecycle.
private func fail(_ message: String) -> Never {
    FileHandle.standardError.write(Data((message + "\n").utf8))
    exit(1)
}

private func ipv4(_ value: String) -> Bool {
    var address = in_addr()
    return value.withCString { inet_pton(AF_INET, $0, &address) == 1 }
}

private func ipv6(_ value: String) -> Bool {
    var address = in6_addr()
    return value.withCString { inet_pton(AF_INET6, $0, &address) == 1 }
}

private func key(_ value: String) -> Bool {
    value.utf8.count == 44 && Data(base64Encoded: value)?.count == 32
}

private func endpointIsValid(_ endpoint: String) -> Bool {
    guard let colon = endpoint.lastIndex(of: ":"), let port = Int(endpoint[endpoint.index(after: colon)...]),
          (1...65535).contains(port) else { return false }
    let host = String(endpoint[..<colon])
    if host.hasPrefix("[") && host.hasSuffix("]") {
        var address = in6_addr()
        return String(host.dropFirst().dropLast()).withCString { inet_pton(AF_INET6, $0, &address) == 1 }
    }
    guard !host.isEmpty, host.utf8.count <= 253 else { return false }
    return host.split(separator: ".", omittingEmptySubsequences: false).allSatisfy { label in
        !label.isEmpty && label.utf8.count <= 63 && label.first != "-" && label.last != "-" &&
        label.utf8.allSatisfy { (48...57).contains($0) || (65...90).contains($0) || (97...122).contains($0) || $0 == 45 }
    }
}

private enum OutputError: Error { case inaccessible }

private func writeSecurely(_ text: String, path: String) throws {
    var existing = stat()
    let result = lstat(path, &existing)
    if result == 0 {
        guard existing.st_mode & S_IFMT == S_IFREG else { throw OutputError.inaccessible }
    } else if errno != ENOENT {
        throw OutputError.inaccessible
    }

    let directory = URL(fileURLWithPath: path).deletingLastPathComponent().path
    var template = Array((directory + "/.ourroute-config.XXXXXX").utf8CString)
    let fd = mkstemp(&template)
    guard fd >= 0 else { throw OutputError.inaccessible }
    let temporary = String(cString: template)
    defer {
        close(fd)
        unlink(temporary)
    }
    guard fchmod(fd, S_IRUSR | S_IWUSR) == 0 else { throw OutputError.inaccessible }
    let bytes = Array(text.utf8)
    var offset = 0
    while offset < bytes.count {
        let n = bytes.withUnsafeBytes { raw in Darwin.write(fd, raw.baseAddress!.advanced(by: offset), bytes.count - offset) }
        if n < 0 && errno == EINTR { continue }
        guard n > 0 else { throw OutputError.inaccessible }
        offset += n
    }
    guard fsync(fd) == 0, rename(temporary, path) == 0 else { throw OutputError.inaccessible }
}

let args = CommandLine.arguments
guard args.count == 3 else { fail("usage: profile-parse <input> <output>") }
guard var text = try? String(contentsOfFile: args[1], encoding: .utf8) else { fail("cannot read config") }
if text.hasPrefix("\u{feff}") { text.removeFirst() }
var section = ""
var interface: [String: String] = [:]
var peer: [String: String] = [:]
var seenInterface = false
var seenPeer = false
for raw in text.components(separatedBy: .newlines) {
    let line = raw.trimmingCharacters(in: .whitespacesAndNewlines)
    if line.isEmpty || line.hasPrefix("#") || line.hasPrefix(";") { continue }
    if line.hasPrefix("[") && line.hasSuffix("]") {
        section = String(line.dropFirst().dropLast()).trimmingCharacters(in: .whitespaces).lowercased()
        if section == "interface" {
            guard !seenInterface else { fail("config contains more than one Interface section") }
            seenInterface = true
        } else if section == "peer" {
            guard !seenPeer else { fail("multiple Peer sections are not supported") }
            seenPeer = true
        }
        continue
    }
    guard let equal = line.firstIndex(of: "="), section == "interface" || section == "peer" else { continue }
    let name = line[..<equal].trimmingCharacters(in: .whitespaces).lowercased()
    var value = line[line.index(after: equal)...].trimmingCharacters(in: .whitespaces)
    if let hash = value.firstIndex(of: "#") {
        value = value[..<hash].trimmingCharacters(in: .whitespaces)
    }
    if section == "interface" {
        if ["address", "dns"].contains(name), let previous = interface[name] {
            interface[name] = previous + "," + value
            continue
        }
        guard interface[name] == nil else { fail("config repeats Interface setting \(name)") }
        interface[name] = value
    } else {
        if name == "allowedips", let previous = peer[name] {
            peer[name] = previous + "," + value
            continue
        }
        guard peer[name] == nil else { fail("config repeats Peer setting \(name)") }
        peer[name] = value
    }
}
guard let privateKey = interface["privatekey"], key(privateKey) else { fail("config is missing a valid PrivateKey") }
guard let address = interface["address"] else { fail("config is missing Address") }
guard let publicKey = peer["publickey"], key(publicKey) else { fail("config is missing a valid PublicKey") }
guard let endpoint = peer["endpoint"], endpointIsValid(endpoint) else { fail("config has an invalid Endpoint") }
if let psk = peer["presharedkey"], !key(psk) { fail("config has an invalid PresharedKey") }
let mtuText = interface["mtu"] ?? "1420"
guard !mtuText.isEmpty, mtuText.utf8.allSatisfy({ (48...57).contains($0) }),
      let mtu = Int(mtuText), (576...65535).contains(mtu) else { fail("config has an invalid MTU (expected 576–65535)") }
let keepalive = peer["persistentkeepalive"] ?? "0"
guard !keepalive.isEmpty, keepalive.utf8.allSatisfy({ (48...57).contains($0) }),
      let keepaliveValue = UInt16(keepalive) else { fail("config has an invalid PersistentKeepalive") }
let addresses = address.replacingOccurrences(of: ";", with: ",").split(separator: ",")
var localAddress: String?
for item in addresses {
    let candidate = item.trimmingCharacters(in: .whitespaces)
    if candidate.contains(":") { continue }
    let parts = candidate.split(separator: "/", omittingEmptySubsequences: false)
    guard (1...2).contains(parts.count), ipv4(String(parts[0])) else { fail("config has an invalid IPv4 Address") }
    if parts.count == 2 {
        let prefix = parts[1]
        guard !prefix.isEmpty, prefix.utf8.allSatisfy({ (48...57).contains($0) }),
              let bits = Int(prefix), (0...32).contains(bits) else { fail("config has an invalid IPv4 Address prefix") }
    }
    if localAddress == nil { localAddress = String(parts[0]) }
}
guard let localAddress else { fail("config has no IPv4 Address — IPv6-only tunnels aren't supported yet") }
guard let allowedIPs = peer["allowedips"] else { fail("config is missing AllowedIPs") }
var allowed: [String] = []
for item in allowedIPs.split(separator: ",", omittingEmptySubsequences: false) {
    let candidate = item.trimmingCharacters(in: .whitespaces)
    let parts = candidate.split(separator: "/", omittingEmptySubsequences: false)
    guard parts.count == 2, !parts[1].isEmpty,
          parts[1].utf8.allSatisfy({ (48...57).contains($0) }), let prefix = Int(parts[1]) else {
        fail("config has an invalid AllowedIPs entry")
    }
    if ipv4(String(parts[0])), (0...32).contains(prefix) {
        allowed.append(candidate)
    } else if !(ipv6(String(parts[0])) && (0...128).contains(prefix)) {
        fail("config has an invalid AllowedIPs entry")
    }
}
guard !allowed.isEmpty else { fail("config has no valid IPv4 AllowedIPs") }
var result = "[Interface]\nPrivateKey = \(privateKey)\n\n[Peer]\nPublicKey = \(publicKey)\n"
if let psk = peer["presharedkey"] { result += "PresharedKey = \(psk)\n" }
result += "Endpoint = \(endpoint)\nAllowedIPs = \(allowed.joined(separator: ","))\nPersistentKeepalive = \(keepaliveValue)\n"
do { try writeSecurely(result, path: args[2]) }
catch { fail("cannot securely write parsed config") }
print("\(localAddress) \(endpoint) \(mtu)")
