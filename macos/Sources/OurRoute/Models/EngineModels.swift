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
        case .engineNotBundled: return NSLocalizedString("The VPN engine is not included in this app build. Rebuild OurRoute with its bundled engine.", comment: "App error")
        case .engineNotInstalled: return NSLocalizedString("Set up the VPN engine first.", comment: "App error")
        case .profileMissing: return NSLocalizedString("Import or select a WireGuard profile before connecting.", comment: "App error")
        case .appDidNotQuit: return NSLocalizedString("The app did not quit. Close it and try again.", comment: "App error")
        case .connectFirst: return NSLocalizedString("Connect the VPN first, then choose the apps to route.", comment: "App error")
        case .profileNameInvalid: return NSLocalizedString("Enter a profile name using letters, numbers, periods, underscores, or hyphens.", comment: "App error")
        case .profileNameTaken: return NSLocalizedString("A profile with that name already exists.", comment: "App error")
        case .cannotDeleteConnectedProfile: return NSLocalizedString("Disconnect the VPN before deleting its active profile.", comment: "App error")
        case .relaunchFailed(let message): return String.localizedStringWithFormat(NSLocalizedString("VPN connected, but some selected apps did not launch:\n%@", comment: "App launch error"), message)
        case .commandFailed(let message): return message
        case .invalidConfig(let message): return "BADCONFIG: \(message)"
        }
    }
}
