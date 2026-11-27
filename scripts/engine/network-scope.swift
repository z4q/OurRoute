import Darwin
import Foundation

// Only directly connected private IPv4 subnets are eligible for local access.
func address(_ text: String) -> UInt32? {
    var value = in_addr()
    guard text.withCString({ inet_pton(AF_INET, $0, &value) }) == 1 else { return nil }
    return UInt32(bigEndian: value.s_addr)
}

func scope(_ ip: String, _ maskText: String) -> (UInt32, UInt32, Int)? {
    guard maskText.utf8.count == 10, maskText.hasPrefix("0x"),
          maskText.dropFirst(2).utf8.allSatisfy({ (48...57).contains($0) || (97...102).contains($0) }),
          let mask = UInt32(maskText.dropFirst(2), radix: 16), let ip = address(ip) else { return nil }
    let inverse = ~mask
    let prefix = inverse.leadingZeroBitCount
    guard prefix >= 16, inverse & (inverse &+ 1) == 0 else { return nil }
    let network = ip & mask
    let first = network >> 24
    let second = (network >> 16) & 255
    guard first == 10 || (first == 172 && (16...31).contains(second)) || (first == 192 && second == 168) else { return nil }
    return (network, mask, prefix)
}

let args = CommandLine.arguments
if args.count >= 4, let (network, mask, prefix) = scope(args[2], args[3]) {
    if args[1] == "network" && args.count == 4 {
        print("\(network >> 24).\((network >> 16) & 255).\((network >> 8) & 255).\(network & 255)/\(prefix)")
        exit(0)
    }
    if args[1] == "contains" && args.count == 5, let candidate = address(args[4]), candidate & mask == network {
        exit(0)
    }
}
exit(1)
