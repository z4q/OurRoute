import AppKit
import CryptoKit
import Darwin
import ServiceManagement
import SwiftUI
import UniformTypeIdentifiers

struct RoutedApp: Identifiable, Hashable {
    let id: String
    let name: String
    var routingUnavailableReason: String? = nil
    var isRouted = false
    var routedProcessCount = 0
    var observedProcessCount = 0
    var isRunning = false
    var isSelected = false
}

struct ConfigProfile: Identifiable, Hashable {
    let id: String
    let name: String
    let path: String
    let endpoint: String?
}

struct RunningProcess: Identifiable, Hashable {
    let id: Int32
    let name: String
    let appPath: String
    let routingUnavailableReason: String?
    let groupName: String
    let routed: Bool
    let selected: Bool
}

struct ConnectionEvent: Codable, Identifiable {
    var id = UUID()
    let date: Date
    let message: String
}

struct ProcessSnapshot {
    let pid: Int32
    let parentPID: Int32
    let userID: Int32
    let groupID: String
    let command: String
}

enum WrapperError: LocalizedError {
    case engineNotBundled, engineNotInstalled, profileMissing, appDidNotQuit, connectFirst
    case profileNameInvalid, profileNameTaken, cannotDeleteConnectedProfile
    case relaunchFailed(String), commandFailed(String), invalidConfig(String)
    var errorDescription: String? {
        switch self {
        case .engineNotBundled: return "The VPN engine is not included in this app build. Rebuild OurRoute with its bundled engine."
        case .engineNotInstalled: return "Set up the VPN engine first."
        case .profileMissing: return "Import or select a WireGuard profile before connecting."
        case .appDidNotQuit: return "The app did not quit. Close it and try again."
        case .connectFirst: return "Connect the VPN first, then choose the apps to route."
        case .profileNameInvalid: return "Enter a profile name using letters, numbers, periods, underscores, or hyphens."
        case .profileNameTaken: return "A profile with that name already exists."
        case .cannotDeleteConnectedProfile: return "Disconnect the VPN before deleting its active profile."
        case .relaunchFailed(let message): return "VPN connected, but some selected apps did not launch:\n\(message)"
        case .commandFailed(let message): return message
        case .invalidConfig(let message): return "BADCONFIG: \(message)"
        }
    }
}
