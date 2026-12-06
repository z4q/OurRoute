import Darwin
import Foundation

// Decode only the directory fields needed to select a WireGuard server.
private struct OptionalRecord<Value: Decodable>: Decodable {
    let value: Value?
    init(from decoder: Decoder) throws { value = try? Value(from: decoder) }
}

private struct Country: Decodable {
    let id: Int?
    let code: String?
}

private struct Metadata: Decodable {
    let value: String?
}

private struct Technology: Decodable {
    let identifier: String?
    let metadata: [OptionalRecord<Metadata>]?
}

private struct Server: Decodable {
    let hostname: String?
    let station: String?
    let technologies: [OptionalRecord<Technology>]?
}

private enum DirectoryError: Error {
    case invalidResponse, countryMissing, serverMissing, invalidCommand
    var message: String {
        switch self {
        case .invalidResponse: return "Invalid provider response"
        case .countryMissing: return "Country not found"
        case .serverMissing: return "No usable WireGuard servers found"
        case .invalidCommand: return "Invalid provider parser command"
        }
    }
}

private func validHostname(_ value: String) -> Bool {
    guard value.utf8.count <= 253 else { return false }
    let labels = value.split(separator: ".", omittingEmptySubsequences: false)
    for label in labels {
        guard !label.isEmpty, label.utf8.count <= 63, label.first != "-", label.last != "-" else { return false }
        for char in label.utf8 {
            switch char {
            case 45, 48...57, 65...90, 97...122: break
            default: return false
            }
        }
    }
    return true
}

private func validIPv4(_ value: String) -> Bool {
    var parsed = in_addr()
    return value.withCString { inet_pton(AF_INET, $0, &parsed) == 1 }
}

private func validKey(_ value: String) -> Bool {
    guard value.utf8.count == 44, let decoded = Data(base64Encoded: value) else { return false }
    return decoded.count == 32
}

private func decodeList<T: Decodable>(_ type: T.Type, from data: Data) throws -> [T] {
    guard let rows = try? JSONDecoder().decode([OptionalRecord<T>].self, from: data) else {
        throw DirectoryError.invalidResponse
    }
    return rows.compactMap(\.value)
}

private func output(for arguments: [String], input: Data) throws -> [String] {
    guard let command = arguments.first else { throw DirectoryError.invalidCommand }
    switch command {
    case "country-id":
        guard arguments.count == 2 else { throw DirectoryError.invalidCommand }
        let countries = try decodeList(Country.self, from: input)
        for country in countries {
            guard let code = country.code, let id = country.id, id > 0 else { continue }
            if code.caseInsensitiveCompare(arguments[1]) == .orderedSame { return [String(id)] }
        }
        throw DirectoryError.countryMissing
    case "nord-servers":
        guard arguments.count == 1 else { throw DirectoryError.invalidCommand }
        let servers = try decodeList(Server.self, from: input)
        var records: [String] = []
        for server in servers {
            guard let host = server.hostname, validHostname(host),
                  let address = server.station, validIPv4(address) else { continue }
            let technologies = (server.technologies ?? []).compactMap(\.value)
            guard let tunnel = technologies.first(where: { $0.identifier == "wireguard_udp" }) else { continue }
            let metadata = (tunnel.metadata ?? []).compactMap(\.value)
            guard let key = metadata.compactMap(\.value).first(where: validKey) else { continue }
            records.append("\(host) \(address) \(key)")
        }
        guard !records.isEmpty else { throw DirectoryError.serverMissing }
        return records
    default:
        throw DirectoryError.invalidCommand
    }
}

do {
    let lines = try output(for: Array(CommandLine.arguments.dropFirst()), input: FileHandle.standardInput.readDataToEndOfFile())
    for line in lines { print(line) }
} catch let error as DirectoryError {
    fputs(error.message + "\n", stderr)
    exit(1)
} catch {
    fputs("Invalid provider response\n", stderr)
    exit(1)
}
