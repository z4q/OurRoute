import Darwin
import Foundation

// Render only validated, scoped rules. The caller owns the PF transaction.
private func reject() -> Never {
    FileHandle.standardError.write(Data("Invalid firewall policy input\n".utf8))
    exit(1)
}

private func isIPv4(_ value: String) -> Bool {
    var address = in_addr()
    return value.withCString { inet_pton(AF_INET, $0, &address) == 1 }
}

private func isNetwork(_ value: String) -> Bool {
    let parts = value.split(separator: "/", omittingEmptySubsequences: false)
    return parts.count == 2 && isIPv4(String(parts[0])) && Int(parts[1]).map { (16...32).contains($0) } == true
}

let arguments = Array(CommandLine.arguments.dropFirst())
guard arguments.count >= 4, ["0", "1"].contains(arguments[0]), ["0", "1"].contains(arguments[3]) else { reject() }
let routed = arguments[0] == "1"
let interface = arguments[1]
let address = arguments[2]
let local = arguments[3] == "1"
if routed {
    guard interface.hasPrefix("utun"), !interface.dropFirst(4).isEmpty,
          interface.dropFirst(4).allSatisfy({ $0.isASCII && $0.isNumber }), isIPv4(address) else { reject() }
}
var groups: [String] = []
var routers: [(String, String)] = []
var gateways: [String] = []
var networks: [String] = []
var localPairs: [(String, String)] = []
var i = 4
while i < arguments.count {
    let flag = arguments[i]
    i += 1
    guard i < arguments.count else { reject() }
    let first = arguments[i]
    i += 1
    switch flag {
    case "--group":
        let suffix = first.dropFirst(4)
        guard first.hasPrefix("vpn_"), suffix.count == 12,
              suffix.utf8.allSatisfy({ (48...57).contains($0) || (97...102).contains($0) }) else { reject() }
        groups.append(first)
    case "--gateway":
        guard local && isIPv4(first) else { reject() }
        gateways.append(first)
    case "--network":
        guard local && isNetwork(first) else { reject() }
        networks.append(first)
    case "--router", "--local":
        guard local && isIPv4(first) && i < arguments.count else { reject() }
        let second = arguments[i]
        i += 1
        if flag == "--router" {
            guard isIPv4(second) else { reject() }
            routers.append((first, second))
        } else {
            guard isNetwork(second) else { reject() }
            localPairs.append((first, second))
        }
    default: reject()
    }
}

for group in groups {
    if local {
        for (source, gateway) in routers {
            print("pass out quick on ! lo0 inet proto { tcp udp } from \(source) to \(gateway) port { 53 80 443 } group \(group) keep state")
        }
        for gateway in gateways {
            print("block return out quick on ! lo0 inet from any to \(gateway) group \(group)")
        }
        for network in networks + ["169.254.0.0/16", "224.0.0.0/24"] {
            print("block return out quick on ! lo0 inet proto { tcp udp } from any to \(network) port { 1900 5351 } group \(group)")
        }
        for (source, network) in localPairs {
            print("pass out quick on ! lo0 inet proto { tcp udp } from \(source) to \(network) group \(group) keep state")
        }
        print("pass out quick on ! lo0 inet proto { tcp udp } from 169.254.0.0/16 to 169.254.0.0/16 group \(group) keep state")
        print("pass out quick on ! lo0 inet proto { tcp udp } from any to 224.0.0.0/24 group \(group) keep state")
    }
    if routed {
        print("pass out quick on ! lo0 route-to (\(interface) \(address)) inet proto { tcp udp } from any to any group \(group) keep state")
    }
    print("block return out quick on ! lo0 from any to any group \(group)")
}
