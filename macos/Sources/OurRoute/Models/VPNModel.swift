import AppKit
import CryptoKit
import Darwin
import ServiceManagement
import SwiftUI
import UniformTypeIdentifiers

@MainActor
final class VPNModel: ObservableObject {
    @Published private(set) var apps: [RoutedApp] = []
    @Published private(set) var isConnected = false
    @Published private(set) var isEngineInstalled = false
    @Published private(set) var interfaceName: String?
    @Published private(set) var isWorking = false
    @Published private(set) var operationTitle: String?
    @Published private(set) var profiles: [ConfigProfile] = []
    @Published private(set) var activeProfile: String?
    @Published private(set) var processes: [RunningProcess] = []
    @Published private(set) var desiredApps: Set<String> = []
    @Published private(set) var launchCounts: [String: Int] = [:]
    @Published private(set) var lastUsedApps: [String: Date] = [:]
    @Published private(set) var pinnedApps: Set<String> = []
    @Published private(set) var connectionObservedAt: Date?
    @Published private(set) var connectedProfile: String?
    @Published private(set) var latestHandshake: Date?
    @Published private(set) var statusAvailable = false
    @Published private(set) var blockedAppIDs: Set<String> = []
    @Published private(set) var unprotectedGroupProcessCount = 0
    @Published private(set) var groupProtectionUnknown = false
    @Published private(set) var setupBlockers: [String] = []
    @Published private(set) var firewallStatus = "unknown"
    @Published private(set) var firewallGroupCount: Int?
    @Published private(set) var lastStatusCheck: Date?
    @Published private(set) var connectionHistory: [ConnectionEvent] = []
    @Published var autoReconnect = UserDefaults.standard.bool(forKey: "autoReconnect") {
        didSet { UserDefaults.standard.set(autoReconnect, forKey: "autoReconnect"); if !autoReconnect { recoveryProfile = nil } }
    }
    @Published private(set) var loginStatus = SMAppService.mainApp.status
    @Published private(set) var recoveryMessage: String?
    private var recoveryProfile: String?
    private var lastRecoveryAttempt = Date.distantPast
    private var intentionalDisconnect = false
    private var hasObservedStatus = false
    @Published var requestedProfileImport = false
    @Published var errorMessage: String?
    private var launchObserver: NSObjectProtocol?
    private var activationObserver: NSObjectProtocol?

    private let home = NSHomeDirectory()
    private var bundledEngineDirectory: URL {
        if let resource = Bundle.main.resourceURL {
            let bundled = resource.appendingPathComponent("engine", isDirectory: true)
            if FileManager.default.fileExists(atPath: bundled.appendingPathComponent("mat-setup.sh").path) {
                return bundled
            }
        }
        return URL(fileURLWithPath: #filePath).deletingLastPathComponent()
            .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
            .appendingPathComponent("scripts/engine", isDirectory: true)
    }
    private var installedEngineDirectory: String {
        "/Library/Application Support/OurRoute/engine"
    }
    private func installedEngineScript(_ name: String) -> String {
        URL(fileURLWithPath: installedEngineDirectory).appendingPathComponent(name).path
    }
    nonisolated static func parseEngineStatus(_ status: String) -> [String: String] {
        status.split(whereSeparator: \.isWhitespace).reduce(into: [:]) { result, field in
            let parts = field.split(separator: "=", maxSplits: 1)
            if parts.count == 2 { result[String(parts[0])] = String(parts[1]) }
        }
    }
    private func engineNumber(_ name: String, in directory: URL) -> Int? {
        let file = directory.appendingPathComponent(name)
        return Int((try? String(contentsOf: file, encoding: .utf8))?.trimmingCharacters(in: .whitespacesAndNewlines) ?? "")
    }
    nonisolated static func isEngineUpdateNeeded(installedVersion: Int?, installedGeneration: Int?, bundledVersion: Int?, bundledGeneration: Int?) -> Bool {
        guard let bundledVersion, let bundledGeneration, bundledVersion >= 0, bundledGeneration > 0 else { return false }
        guard let installedVersion, installedVersion >= 0 else { return true }
        let generation = installedGeneration ?? 1
        guard generation > 0 else { return true }
        return generation < bundledGeneration || (generation == bundledGeneration && installedVersion < bundledVersion)
    }
    var engineUpdateAvailable: Bool {
        let installed = URL(fileURLWithPath: installedEngineDirectory)
        return isEngineInstalled && Self.isEngineUpdateNeeded(
            installedVersion: engineNumber("VERSION", in: installed), installedGeneration: engineNumber("GENERATION", in: installed),
            bundledVersion: engineNumber("VERSION", in: bundledEngineDirectory), bundledGeneration: engineNumber("GENERATION", in: bundledEngineDirectory))
    }
    private var configDirectory: URL {
        URL(fileURLWithPath: home).appendingPathComponent(".config/ourroute")
    }
    private var profilesDirectory: URL { configDirectory.appendingPathComponent("profiles", isDirectory: true) }

    init() {
        loadLaunchCounts()
        loadRecentApps()
        if let data = UserDefaults.standard.data(forKey: "connectionHistory"),
           let history = try? JSONDecoder().decode([ConnectionEvent].self, from: data) { connectionHistory = history }
        pinnedApps = Set(UserDefaults.standard.stringArray(forKey: "quickRoutingPinnedApps") ?? [])
        launchObserver = NSWorkspace.shared.notificationCenter.addObserver(
            forName: NSWorkspace.didLaunchApplicationNotification,
            object: nil,
            queue: .main
        ) { [weak self] notification in
            guard let application = notification.userInfo?[NSWorkspace.applicationUserInfoKey] as? NSRunningApplication,
                  application.bundleIdentifier != Bundle.main.bundleIdentifier,
                  let path = application.bundleURL?.standardizedFileURL.path else { return }
            Task { @MainActor [weak self] in
                self?.recordLaunch(at: path)
            }
        }
        activationObserver = NSWorkspace.shared.notificationCenter.addObserver(
            forName: NSWorkspace.didActivateApplicationNotification, object: nil, queue: .main
        ) { [weak self] notification in
            guard let application = notification.userInfo?[NSWorkspace.applicationUserInfoKey] as? NSRunningApplication,
                  application.bundleIdentifier != Bundle.main.bundleIdentifier,
                  let path = application.bundleURL?.standardizedFileURL.path else { return }
            Task { @MainActor [weak self] in self?.recordRecentApp(at: path) }
        }
        for app in NSWorkspace.shared.runningApplications {
            if let path = app.bundleURL?.standardizedFileURL.path, let date = app.launchDate,
               lastUsedApps[path] == nil { lastUsedApps[path] = date }
        }
        refresh()
        Timer.scheduledTimer(withTimeInterval: 4, repeats: true) { [weak self] _ in
            Task { @MainActor in self?.refresh() }
        }
    }

    func launchCount(for appID: String) -> Int {
        launchCounts[appID, default: 0]
    }

    func rankedApps(_ apps: [RoutedApp]) -> [RoutedApp] {
        apps.sorted { lhs, rhs in
            if pinnedApps.contains(lhs.id) != pinnedApps.contains(rhs.id) {
                return pinnedApps.contains(lhs.id)
            }
            let leftRecent = lastUsedApps[lhs.id] ?? .distantPast
            let rightRecent = lastUsedApps[rhs.id] ?? .distantPast
            if leftRecent != rightRecent { return leftRecent > rightRecent }
            // A recently used app stays near the top after it exits. Running
            // state only breaks ties so unrelated open apps cannot push it down.
            if lhs.isRunning != rhs.isRunning { return lhs.isRunning }
            let leftCount = launchCount(for: lhs.id)
            let rightCount = launchCount(for: rhs.id)
            if leftCount != rightCount { return leftCount > rightCount }
            let leftPriority = (lhs.isSelected ? 2 : 0) + (lhs.isRunning ? 1 : 0)
            let rightPriority = (rhs.isSelected ? 2 : 0) + (rhs.isRunning ? 1 : 0)
            if leftPriority != rightPriority { return leftPriority > rightPriority }
            return lhs.name.localizedCaseInsensitiveCompare(rhs.name) == .orderedAscending
        }
    }

    func togglePin(_ appID: String) {
        if pinnedApps.contains(appID) { pinnedApps.remove(appID) }
        else { pinnedApps.insert(appID) }
        UserDefaults.standard.set(Array(pinnedApps).sorted(), forKey: "quickRoutingPinnedApps")
    }

    func setLaunchAtLogin(_ enabled: Bool) {
        do {
            if enabled { try SMAppService.mainApp.register() }
            else { try SMAppService.mainApp.unregister() }
            loginStatus = SMAppService.mainApp.status
            if loginStatus == .requiresApproval { errorMessage = "Allow OurRoute in System Settings → General → Login Items to finish setup." }
        } catch {
            loginStatus = SMAppService.mainApp.status
            errorMessage = "Could not change launch at login: \(error.localizedDescription)"
        }
    }

    private func recordConnectionEvent(_ message: String) {
        connectionHistory.insert(ConnectionEvent(date: Date(), message: message), at: 0)
        connectionHistory = Array(connectionHistory.prefix(30))
        if let data = try? JSONEncoder().encode(connectionHistory) { UserDefaults.standard.set(data, forKey: "connectionHistory") }
    }

    private func tunnelProcessFingerprint() -> String? {
        let executable = installedEngineDirectory + "/bin/wireguard-go -f utun"
        guard let output = command("/bin/ps", ["-ww", "-axo", "pid=,lstart=,command="]) else { return nil }
        let matches = output.split(whereSeparator: \.isNewline).map(String.init).filter {
            $0.trimmingCharacters(in: .whitespaces).hasSuffix(executable)
        }
        guard matches.count == 1 else { return nil }
        return matches[0].trimmingCharacters(in: .whitespaces)
    }

    private func rememberConnectedProfile(_ profile: String) {
        guard let fingerprint = tunnelProcessFingerprint() else {
            UserDefaults.standard.removeObject(forKey: "connectedTunnelSession")
            connectedProfile = nil
            return
        }
        UserDefaults.standard.set(["process": fingerprint, "profile": profile], forKey: "connectedTunnelSession")
        connectedProfile = profile
    }

    private func loadLaunchCounts() {
        let file = configDirectory.appendingPathComponent("app-launch-counts.json")
        guard let data = try? Data(contentsOf: file),
              let counts = try? JSONDecoder().decode([String: Int].self, from: data) else { return }
        launchCounts = counts.filter { $0.value > 0 }
    }

    private func loadRecentApps() {
        let file = configDirectory.appendingPathComponent("app-last-used.json")
        guard let data = try? Data(contentsOf: file),
              let dates = try? JSONDecoder().decode([String: Date].self, from: data) else { return }
        lastUsedApps = dates
    }

    private func recordRecentApp(at path: String) {
        lastUsedApps[path] = Date()
        let file = configDirectory.appendingPathComponent("app-last-used.json")
        do {
            try FileManager.default.createDirectory(at: configDirectory, withIntermediateDirectories: true,
                                                    attributes: [.posixPermissions: 0o700])
            try JSONEncoder().encode(lastUsedApps).write(to: file, options: .atomic)
            try FileManager.default.setAttributes([.posixPermissions: 0o600], ofItemAtPath: file.path)
        } catch { }
    }

    private func recordLaunch(at path: String) {
        launchCounts[path, default: 0] += 1
        recordRecentApp(at: path)
        let file = configDirectory.appendingPathComponent("app-launch-counts.json")
        do {
            try FileManager.default.createDirectory(at: configDirectory, withIntermediateDirectories: true,
                                                    attributes: [.posixPermissions: 0o700])
            try JSONEncoder().encode(launchCounts).write(to: file, options: .atomic)
            try FileManager.default.setAttributes([.posixPermissions: 0o600], ofItemAtPath: file.path)
        } catch {
            // The in-memory ranking still works if the local history file cannot be written.
        }
    }

    func refresh() {
        let paths = ["/Applications", home + "/Applications", "/Applications/Utilities",
                     "/System/Applications", "/System/Applications/Utilities"]
        var found: [String: RoutedApp] = [:]
        for directory in paths {
            guard let items = try? FileManager.default.contentsOfDirectory(atPath: directory) else { continue }
            for item in items where item.hasSuffix(".app") {
                let path = URL(fileURLWithPath: directory).appendingPathComponent(item).path
                let bundle = Bundle(url: URL(fileURLWithPath: path))
                var name = (bundle?.object(forInfoDictionaryKey: "CFBundleDisplayName") as? String)
                    ?? (bundle?.object(forInfoDictionaryKey: "CFBundleName") as? String)
                    ?? URL(fileURLWithPath: item).deletingPathExtension().lastPathComponent
                if let encoded = Data(base64Encoded: name),
                   let decoded = String(data: encoded, encoding: .utf8),
                   let scheme = URL(string: decoded)?.scheme, decoded.contains("://") {
                    name = scheme.lowercased() == "nexonplug" ? "NexonPlug" : scheme.capitalized
                }
                if name.contains("://") || name.isEmpty {
                    name = URL(fileURLWithPath: item).deletingPathExtension().lastPathComponent
                }
                let routingUnavailableReason = bundle?.bundleIdentifier == "com.apple.Safari"
                    ? NSLocalizedString("Safari can't be routed because WebKit sends its connections through system processes.", comment: "Unsupported app routing reason")
                    : nil
                found[path] = RoutedApp(id: path, name: name, routingUnavailableReason: routingUnavailableReason)
            }
        }

        let processRows = command("/bin/ps", ["-ww", "-axo", "pid=,ppid=,uid=,rgid=,command="])?.components(separatedBy: .newlines) ?? []
        let processRecords = processRows.compactMap { row -> ProcessSnapshot? in
            let fields = row.split(maxSplits: 4, omittingEmptySubsequences: true, whereSeparator: \.isWhitespace)
            guard fields.count == 5, let pid = Int32(fields[0]), let ppid = Int32(fields[1]),
                  let uid = Int32(fields[2]) else { return nil }
            return ProcessSnapshot(pid: pid, parentPID: ppid, userID: uid,
                                   groupID: String(fields[3]), command: String(fields[4]))
        }
        let runningBundlePaths = NSWorkspace.shared.runningApplications.compactMap { application -> String? in
            guard let path = application.bundleURL?.standardizedFileURL.path else { return nil }
            return path
        }
        let groupIDs = vpnGroupIDs()
        for path in found.keys {
            let group = groupName(for: path)
            let gid = groupIDs[group]
            let matching = processRecords.filter { $0.userID == getuid() && $0.command.contains(path + "/Contents/") }
            found[path]?.isRunning = !matching.isEmpty || runningBundlePaths.contains(path)
            let routedCount = gid.map { wanted in matching.filter { $0.groupID == wanted }.count } ?? 0
            found[path]?.observedProcessCount = matching.count
            found[path]?.routedProcessCount = routedCount
            found[path]?.isRouted = !matching.isEmpty && routedCount == matching.count
        }
        let routeFile = configDirectory.appendingPathComponent("wrapper-routes")
        let hadSavedRoutes = FileManager.default.fileExists(atPath: routeFile.path)
        let savedPaths = loadDesiredApps()
        var selectedPaths = savedPaths
        if !hadSavedRoutes {
            for app in found.values where app.isRouted { selectedPaths.insert(app.id) }
        }
        for app in found.values where app.routingUnavailableReason != nil {
            selectedPaths.remove(app.id)
        }
        desiredApps = selectedPaths
        for path in found.keys {
            found[path]?.isSelected = selectedPaths.contains(path)
        }
        if !hadSavedRoutes || selectedPaths != savedPaths { try? persistDesiredApps() }
        apps = found.values.sorted { $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending }
        refreshProcesses(from: found, records: processRecords, groupIDs: groupIDs)
        refreshProfiles()
        isEngineInstalled = FileManager.default.fileExists(atPath: installedEngineScript("mat-inspect.sh"))
        let status = isEngineInstalled
            ? command("/usr/bin/sudo", ["-n", installedEngineScript("mat-inspect.sh")]) ?? ""
            : ""
        let fields = Self.parseEngineStatus(status)
        statusAvailable = fields["tunnel"] == "0" || fields["tunnel"] == "1"
        lastStatusCheck = Date()
        firewallStatus = ["enabled", "disabled"].contains(fields["pf"] ?? "") ? fields["pf"]! : "unknown"
        if let anchor = fields["anchor"], anchor == "none" { firewallGroupCount = 0 }
        else if let anchor = fields["anchor"], anchor != "unknown" {
            let groups = anchor.split(separator: ",")
            firewallGroupCount = groups.allSatisfy { !$0.isEmpty && $0.allSatisfy(\.isNumber) } ? groups.count : nil
        } else { firewallGroupCount = nil }
        let wasConnected = isConnected
        let previousProfile = connectedProfile
        if statusAvailable { isConnected = fields["tunnel"] == "1" }
        if statusAvailable && isConnected && (!wasConnected || connectionObservedAt == nil) {
            connectionObservedAt = Date()
            if let saved = UserDefaults.standard.dictionary(forKey: "connectedTunnelSession") as? [String: String],
               let fingerprint = tunnelProcessFingerprint(), saved["process"] == fingerprint {
                connectedProfile = saved["profile"]
            } else {
                connectedProfile = nil
            }
        } else if statusAvailable && !isConnected {
            connectionObservedAt = nil
            connectedProfile = nil
            UserDefaults.standard.removeObject(forKey: "connectedTunnelSession")
        }
        if statusAvailable, isConnected, let timestamp = fields["latest_handshake"].flatMap(TimeInterval.init), timestamp > 0 {
            latestHandshake = Date(timeIntervalSince1970: timestamp)
        } else { latestHandshake = nil }
        let anchorGroups = Set((fields["anchor"] ?? "").split(separator: ",").map(String.init))
        let groupProcesses = processRecords.filter { $0.userID == getuid() && groupIDs.values.contains($0.groupID) }
        setupBlockers = groupProcesses.prefix(5).map { process in
            let appName = found.values.first { process.command.contains($0.id + "/Contents/") }?.name
            let executable = process.command.split(separator: " ", maxSplits: 1).first.map(String.init) ?? "Process"
            let name = appName ?? executable.replacingOccurrences(of: "\\", with: "/").split(separator: "/").last.map(String.init) ?? "Process"
            return "\(name) (PID \(process.pid))"
        }
        groupProtectionUnknown = !groupProcesses.isEmpty && (fields["pf"] == nil || fields["pf"] == "unknown" || fields["anchor"] == nil || fields["anchor"] == "unknown")
        if fields["pf"] == "disabled" {
            unprotectedGroupProcessCount = groupProcesses.count
        } else if fields["pf"] == "enabled", !groupProtectionUnknown {
            unprotectedGroupProcessCount = groupProcesses.filter { !anchorGroups.contains($0.groupID) }.count
        } else {
            unprotectedGroupProcessCount = 0
        }
        if statusAvailable && hasObservedStatus && wasConnected && !isConnected {
            let eventTitle = intentionalDisconnect
                ? NSLocalizedString("Disconnected", comment: "Connection history event")
                : NSLocalizedString("Connection lost", comment: "Connection history event")
            let profileName = previousProfile ?? NSLocalizedString("Unknown profile", comment: "Missing profile placeholder")
            recordConnectionEvent(String.localizedStringWithFormat(NSLocalizedString("%1$@ · %2$@", comment: "Connection history event"), eventTitle, profileName))
            if !intentionalDisconnect && autoReconnect { recoveryProfile = previousProfile }
            if !intentionalDisconnect && autoReconnect && previousProfile == nil {
                recoveryMessage = NSLocalizedString("Connection lost. Reconnect manually because the active profile is unknown.", comment: "VPN recovery status")
            }
        }
        if statusAvailable && hasObservedStatus && !wasConnected && isConnected && !isWorking {
            let profileName = connectedProfile ?? NSLocalizedString("Unknown profile", comment: "Missing profile placeholder")
            recordConnectionEvent(String.localizedStringWithFormat(NSLocalizedString("Connected · %@", comment: "Connection history event"), profileName))
        }
        if statusAvailable { hasObservedStatus = true }
        if statusAvailable && !isConnected && fields["pf"] == "enabled" {
            blockedAppIDs = Set(found.values.filter { app in
                guard app.routedProcessCount > 0, let gid = groupIDs[groupName(for: app.id)] else { return false }
                return anchorGroups.contains(gid)
            }.map(\.id))
        } else {
            blockedAppIDs = []
        }
        interfaceName = fields["interface"].flatMap { $0 == "none" ? nil : $0 }
        if statusAvailable && !isConnected && !isWorking, let profile = recoveryProfile {
            let affected = found.values.filter { $0.isSelected || $0.routedProcessCount > 0 }
            let protected = fields["pf"] == "enabled" && fields["anchor"] != "unknown" && !groupIDs.isEmpty && affected.allSatisfy { app in
                guard let gid = groupIDs[groupName(for: app.id)] else { return !app.isRouted }
                return anchorGroups.contains(gid)
            } && processRecords.filter { $0.userID == getuid() && groupIDs.values.contains($0.groupID) }
                .allSatisfy { anchorGroups.contains($0.groupID) }
            if !protected {
                recoveryMessage = NSLocalizedString("Reconnect paused: the kill switch could not be verified. Check the VPN and firewall.", comment: "VPN recovery status")
            } else if Date().timeIntervalSince(lastRecoveryAttempt) >= 30 {
                lastRecoveryAttempt = Date()
                recoveryMessage = NSLocalizedString("Connection lost. Attempting to reconnect…", comment: "VPN recovery status")
                DispatchQueue.main.async { [weak self] in self?.connect(profileOverride: profile, automatic: true) }
            }
        }
    }

    func toggle(_ app: RoutedApp) {
        guard !isWorking else { return }
        guard app.routingUnavailableReason == nil else {
            errorMessage = app.routingUnavailableReason
            return
        }
        guard app.isSelected || isConnected else {
            errorMessage = WrapperError.connectFirst.localizedDescription
            return
        }
        isWorking = true
        operationTitle = NSLocalizedString("Updating routes…", comment: "Progress label")
        errorMessage = nil
        Task.detached { [weak self] in
            do {
                guard let self else { return }
                if app.isSelected {
                    await self.setSelected(app.id, selected: false)
                    if app.isRunning { try await self.moveOutOfVPN(app) }
                    try await self.updateRoutePolicy()
                } else {
                    await self.setSelected(app.id, selected: true)
                    try await self.ensureGroup(for: app)
                    try await self.updateRoutePolicy()
                    try await self.moveIntoVPN(app)
                }
                await self.finishOperation()
            } catch {
                await self?.finishOperation(error: error)
            }
        }
    }

    func launch(_ app: RoutedApp) {
        guard !isWorking else { return }
        guard app.routingUnavailableReason == nil else {
            errorMessage = app.routingUnavailableReason
            return
        }
        guard !app.isSelected || isConnected else {
            errorMessage = WrapperError.connectFirst.localizedDescription
            return
        }
        isWorking = true
        operationTitle = NSLocalizedString("Opening app…", comment: "Progress label")
        errorMessage = nil
        Task.detached { [weak self] in
            do {
                guard let self else { return }
                if app.isSelected {
                    try await self.ensureGroup(for: app)
                    try await self.updateRoutePolicy()
                    try await self.moveIntoVPN(app)
                }
                else {
                    if app.isRunning { try await self.terminateApp(at: app.id) }
                    try await self.openNormally(at: app.id)
                }
                await self.finishOperation()
            } catch {
                await self?.finishOperation(error: error)
            }
        }
    }

    func installEngine() {
        guard !isWorking else { return }
        if isEngineInstalled && (isConnected || (!statusAvailable && !engineUpdateAvailable)) {
            errorMessage = "Disconnect the VPN and check its status before updating the engine."
            return
        }
        let installer = bundledEngineDirectory.appendingPathComponent("mat-setup.sh").path
        guard FileManager.default.isExecutableFile(atPath: installer) else {
            errorMessage = WrapperError.engineNotBundled.localizedDescription
            return
        }
        isWorking = true
        operationTitle = NSLocalizedString("Setting up…", comment: "Progress label")
        errorMessage = nil
        Task.detached { [weak self] in
            do {
                try Self.runPrivileged(installer, args: [NSUserName()])
                await self?.finishOperation()
            } catch {
                await self?.finishOperation(error: error)
            }
        }
    }

    func connect(profileOverride: String? = nil, automatic: Bool = false) {
        guard !isWorking, !isConnected else { return }
        guard isEngineInstalled else {
            errorMessage = WrapperError.engineNotInstalled.localizedDescription
            return
        }
        guard let profile = profileOverride ?? activeProfile,
              profiles.contains(where: { $0.id == profile }),
              FileManager.default.fileExists(atPath: profilesDirectory.appendingPathComponent(profile + ".conf").path) else {
            if automatic { recoveryProfile = nil; recoveryMessage = NSLocalizedString("Reconnect stopped: the previous VPN profile is missing.", comment: "VPN recovery status") }
            else { errorMessage = nil; requestedProfileImport = true }
            return
        }
        isWorking = true
        operationTitle = NSLocalizedString("Connecting…", comment: "Progress label")
        errorMessage = nil
        let previousTunnel = tunnelProcessFingerprint()
        Task.detached { [weak self] in
            do {
                guard let self else { return }
                try await self.runEngine("mat-connect.sh", args: [NSUserName(), "profile", profile])
                await self.refresh()
                await MainActor.run {
                    if previousTunnel == nil { self.rememberConnectedProfile(profile) }
                    self.recoveryProfile = nil
                    self.recoveryMessage = nil
                    self.recordConnectionEvent(String.localizedStringWithFormat(NSLocalizedString("Connected · %@", comment: "Connection history event"), profile))
                }
                let selected = await MainActor.run {
                    self.apps.filter { self.desiredApps.contains($0.id) }
                }
                for app in selected { try await self.ensureGroup(for: app) }
                try await self.updateRoutePolicy()
                var failed: [String] = []
                for app in selected {
                    do { try await self.moveIntoVPN(app) }
                    catch { failed.append("\(app.name): \(error.localizedDescription)") }
                }
                let error = failed.isEmpty ? nil : WrapperError.relaunchFailed(failed.joined(separator: "\n"))
                await self.finishOperation(error: error)
            } catch {
                await self?.finishOperation(error: error)
            }
        }
    }

    func disconnect() {
        guard !isWorking, isEngineInstalled else { return }
        isWorking = true
        intentionalDisconnect = true
        recoveryProfile = nil
        recoveryMessage = nil
        operationTitle = NSLocalizedString("Disconnecting…", comment: "Progress label")
        errorMessage = nil
        let routedApps = apps.filter { $0.routedProcessCount > 0 }
        Task.detached { [weak self] in
            do {
                for app in routedApps {
                    try await self?.moveOutOfVPN(app)
                }
                try await self?.runEngine("mat-disconnect.sh", args: [NSUserName()])
                await self?.finishOperation()
            } catch {
                await self?.finishOperation(error: error)
            }
        }
    }

    private func moveIntoVPN(_ app: RoutedApp) async throws {
        guard isConnected else { throw WrapperError.connectFirst }
        guard isEngineInstalled else { throw WrapperError.engineNotInstalled }
        let wasOpen = app.isRunning || isAppOpen(at: app.id)
        if wasOpen { try await terminateApp(at: app.id) }
        do {
            try await ensureGroup(for: app)
            try await runEngine("mat-launch.sh", args: [NSUserName(), groupName(for: app.id), app.id])
        } catch {
            throw WrapperError.commandFailed("\(app.name) could not be launched through the VPN. \(error.localizedDescription)")
        }
    }

    private func setSelected(_ path: String, selected: Bool) {
        if selected { desiredApps.insert(path) } else { desiredApps.remove(path) }
        try? persistDesiredApps()
        refresh()
    }

    private func loadDesiredApps() -> Set<String> {
        guard let contents = try? String(contentsOf: configDirectory.appendingPathComponent("wrapper-routes"), encoding: .utf8) else {
            return []
        }
        return Set(contents.split(whereSeparator: \.isNewline).map(String.init))
    }

    private func persistDesiredApps() throws {
        try FileManager.default.createDirectory(at: configDirectory, withIntermediateDirectories: true,
                                                attributes: [.posixPermissions: 0o700])
        let contents = desiredApps.sorted().joined(separator: "\n")
        try (contents.isEmpty ? "" : contents + "\n").write(
            to: configDirectory.appendingPathComponent("wrapper-routes"), atomically: true, encoding: .utf8)
        try FileManager.default.setAttributes([.posixPermissions: 0o600],
                                              ofItemAtPath: configDirectory.appendingPathComponent("wrapper-routes").path)
    }

    private func moveOutOfVPN(_ app: RoutedApp) async throws {
        if isAppOpen(at: app.id) { try await terminateApp(at: app.id) }
        try await openNormally(at: app.id)
    }

    private func ensureGroup(for app: RoutedApp) async throws {
        try await runEngine("mat-identity.sh", args: [NSUserName(), groupName(for: app.id)])
    }

    private func updateRoutePolicy() async throws {
        let selected = await MainActor.run { self.apps.filter { self.desiredApps.contains($0.id) } }
        for app in selected { try await ensureGroup(for: app) }
        let groups = try await MainActor.run { () throws -> [String] in
            guard let rows = self.command("/bin/ps", ["-axo", "uid=,rgid="]) else {
                throw WrapperError.commandFailed("Could not inspect running VPN-group processes; routing was not changed.")
            }
            guard let groupIDs = self.readVPNGroupIDs() else {
                throw WrapperError.commandFailed("Could not inspect VPN groups; routing was not changed.")
            }
            let runningIDs = Set(rows.split(whereSeparator: \.isNewline).compactMap { row -> String? in
                let parts = row.split(whereSeparator: \.isWhitespace)
                guard parts.count == 2, parts[0] == String(getuid()) else { return nil }
                return String(parts[1])
            })
            let runningGroups = groupIDs.filter { runningIDs.contains($0.value) }.map(\.key)
            return Array(Set(selected.map { self.groupName(for: $0.id) } + runningGroups)).sorted()
        }
        try await runEngine("mat-policy.sh", args: [NSUserName()] + groups)
    }

    func fixProtection() {
        guard !isWorking else { return }
        guard isEngineInstalled, let status = command("/usr/bin/sudo", ["-n", installedEngineScript("mat-inspect.sh")]) else {
            errorMessage = "Unable to check the VPN engine. Set up the engine and try again."
            return
        }
        let fields = Self.parseEngineStatus(status)
        guard fields["tunnel"] == "0", let anchor = fields["anchor"], anchor != "unknown" else {
            errorMessage = "Protection can be repaired while the tunnel is disconnected and its firewall state is available."
            return
        }
        guard let rows = command("/bin/ps", ["-axo", "uid=,rgid="]) else {
            errorMessage = "Could not inspect running processes. Try again."
            return
        }
        let groupIDs = vpnGroupIDs()
        guard !groupIDs.isEmpty, Set(groupIDs.values).count == groupIDs.count else {
            errorMessage = "Could not safely identify the VPN groups. Check Diagnostics and try again."
            return
        }
        let runningIDs = Set(rows.split(whereSeparator: \.isNewline).compactMap { row -> String? in
            let parts = row.split(whereSeparator: \.isWhitespace)
            guard parts.count == 2, parts[0] == String(getuid()), groupIDs.values.contains(String(parts[1])) else { return nil }
            return String(parts[1])
        })
        let existingIDs = anchor == "none" ? Set<String>() : Set(anchor.split(separator: ",").map(String.init))
        let requiredIDs = runningIDs.union(existingIDs)
        let groups = groupIDs.filter { requiredIDs.contains($0.value) }.map(\.key).sorted()
        guard !requiredIDs.isEmpty, Set(groups.compactMap { groupIDs[$0] }) == requiredIDs else {
            errorMessage = "Could not safely identify every firewall group. Check Diagnostics and try again."
            return
        }
        isWorking = true
        operationTitle = NSLocalizedString("Repairing protection…", comment: "Progress label")
        errorMessage = nil
        Task.detached { [weak self] in
            do {
                guard let self else { return }
                try await self.runEngine("mat-policy.sh", args: [NSUserName(), "--blocks-only"] + groups)
                let verified = await MainActor.run { () -> Bool in
                    self.refresh()
                    return self.statusAvailable && !self.isConnected && self.firewallStatus == "enabled" &&
                        !self.groupProtectionUnknown && self.unprotectedGroupProcessCount == 0
                }
                if !verified { throw WrapperError.commandFailed("The firewall update could not be verified. Check Diagnostics before continuing.") }
                await self.finishOperation()
            } catch {
                await self?.finishOperation(error: error)
            }
        }
    }

    private func runEngine(_ name: String, args: [String]) async throws {
        guard isEngineInstalled else { throw WrapperError.engineNotInstalled }
        let script = installedEngineScript(name)
        try await Task.detached {
            try Self.runUser("/usr/bin/sudo", args: ["-n", script] + args)
        }.value
    }

    private func openNormally(at path: String) async throws {
        let configuration = NSWorkspace.OpenConfiguration()
        configuration.activates = false
        try await NSWorkspace.shared.openApplication(at: URL(fileURLWithPath: path), configuration: configuration)
    }

    private func isAppOpen(at path: String) -> Bool {
        let url = URL(fileURLWithPath: path).standardizedFileURL
        let bundleID = Bundle(url: url)?.bundleIdentifier
        return NSWorkspace.shared.runningApplications.contains {
            $0.bundleURL?.standardizedFileURL == url || (bundleID != nil && $0.bundleIdentifier == bundleID)
        } || !appProcessIDs(at: path).isEmpty
    }

    private func terminateApp(at path: String) async throws {
        let url = URL(fileURLWithPath: path)
        let bundleID = Bundle(url: url)?.bundleIdentifier
        let running = NSWorkspace.shared.runningApplications.filter {
            $0.bundleURL?.standardizedFileURL == url.standardizedFileURL || ($0.bundleIdentifier != nil && $0.bundleIdentifier == bundleID)
        }
        for application in running { application.terminate() }
        for _ in 0..<20 {
            if running.allSatisfy({ $0.isTerminated }) && appProcessIDs(at: path).isEmpty { return }
            try await Task.sleep(for: .milliseconds(200))
        }

        // Some game launchers detach Wine/helper processes from their app window.
        // Close only same-user processes whose executable path is inside this
        // exact bundle, plus their children, so a relaunch cannot reuse an old
        // normal-network Wine server.
        let processIDs = appProcessIDs(at: path)
        for pid in processIDs { _ = Darwin.kill(pid, SIGTERM) }
        for _ in 0..<30 {
            if appProcessIDs(at: path).isEmpty { return }
            try await Task.sleep(for: .milliseconds(200))
        }
        throw WrapperError.appDidNotQuit
    }

    private func appProcessIDs(at path: String) -> [pid_t] {
        let rows = command("/bin/ps", ["-ww", "-axo", "pid=,ppid=,uid=,command="])?.components(separatedBy: .newlines) ?? []
        let snapshots = rows.compactMap { row -> (pid: pid_t, parent: pid_t, uid: uid_t, command: String)? in
            let fields = row.split(maxSplits: 3, omittingEmptySubsequences: true, whereSeparator: \.isWhitespace)
            guard fields.count == 4, let pid = pid_t(fields[0]), let parent = pid_t(fields[1]),
                  let uid = uid_t(fields[2]) else { return nil }
            return (pid, parent, uid, String(fields[3]))
        }.filter { $0.uid == getuid() }
        var matched = Set<pid_t>(snapshots.filter { $0.command.contains(path + "/Contents/") }.map(\.pid))
        var changed = true
        while changed {
            changed = false
            for process in snapshots where matched.contains(process.parent) && !matched.contains(process.pid) {
                matched.insert(process.pid)
                changed = true
            }
        }
        return matched.sorted()
    }

    private func groupName(for appPath: String) -> String {
        let identity = Bundle(url: URL(fileURLWithPath: appPath))?.bundleIdentifier ?? appPath
        let digest = SHA256.hash(data: Data(identity.utf8))
        return "vpn_" + digest.prefix(6).map { String(format: "%02x", $0) }.joined()
    }

    private func vpnGroupIDs() -> [String: String] {
        readVPNGroupIDs() ?? [:]
    }

    private func readVPNGroupIDs() -> [String: String]? {
        guard let result = command("/usr/bin/dscl", [".", "-list", "/Groups", "PrimaryGroupID"]) else { return nil }
        var groupIDs: [String: String] = [:]
        for row in result.split(whereSeparator: \.isNewline) {
            let fields = row.split(whereSeparator: \.isWhitespace)
            guard fields.count == 2, fields[0].hasPrefix("vpn_") else { continue }
            groupIDs[String(fields[0])] = String(fields[1])
        }
        return groupIDs
    }

    private func finishOperation(error: Error? = nil) {
        isWorking = false
        operationTitle = nil
        errorMessage = error?.localizedDescription
        refresh()
        intentionalDisconnect = false
    }

    func importConfig(from source: URL) {
        guard !isWorking else { return }
        isWorking = true
        operationTitle = NSLocalizedString("Importing config…", comment: "Progress label")
        errorMessage = nil
        Task.detached { [weak self] in
            do {
                guard let self else { return }
                let hasAccess = source.startAccessingSecurityScopedResource()
                defer { if hasAccess { source.stopAccessingSecurityScopedResource() } }
                let parser = await MainActor.run { self.bundledEngineDirectory.appendingPathComponent("bin/profile-parse").path }
                guard FileManager.default.isExecutableFile(atPath: parser) else { throw WrapperError.engineNotBundled }
                let temp = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
                try FileManager.default.createDirectory(at: temp, withIntermediateDirectories: false, attributes: [.posixPermissions: 0o700])
                defer { try? FileManager.default.removeItem(at: temp) }
                let input = temp.appendingPathComponent("input.conf")
                try FileManager.default.copyItem(at: source, to: input)
                try FileManager.default.setAttributes([.posixPermissions: 0o600], ofItemAtPath: input.path)
                do { try Self.runUser(parser, args: [input.path, temp.appendingPathComponent("parsed.conf").path]) }
                catch { throw WrapperError.invalidConfig(error.localizedDescription) }
                let folder = await MainActor.run { self.profilesDirectory }
                try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true,
                                                        attributes: [.posixPermissions: 0o700])
                let base = source.deletingPathExtension().lastPathComponent
                let rawName = base.isEmpty ? "WireGuard-profile" : base
                let name = String(rawName.unicodeScalars.map { scalar -> Character in
                    let value = scalar.value
                    return (value >= 48 && value <= 57) || (value >= 65 && value <= 90) ||
                        (value >= 97 && value <= 122) || value == 45 || value == 95 || value == 46
                        ? Character(scalar) : "-"
                }.prefix(64))
                var target = folder.appendingPathComponent(name + ".conf")
                var suffix = 2
                while FileManager.default.fileExists(atPath: target.path) {
                    let uniqueName = "\(name)-\(suffix)"
                    target = folder.appendingPathComponent(uniqueName + ".conf")
                    suffix += 1
                }
                let finalName = target.deletingPathExtension().lastPathComponent
                try FileManager.default.copyItem(at: input, to: target)
                try FileManager.default.setAttributes([.posixPermissions: 0o600], ofItemAtPath: target.path)
                let marker = await MainActor.run { self.configDirectory.appendingPathComponent("selected-profile") }
                try finalName.write(to: marker, atomically: true, encoding: .utf8)
                await self.finishOperation()
            } catch {
                await self?.finishOperation(error: error)
            }
        }
    }

    func selectProfile(_ profile: ConfigProfile) {
        guard !isWorking else { return }
        isWorking = true
        operationTitle = NSLocalizedString("Switching profile…", comment: "Progress label")
        errorMessage = nil
        Task.detached { [weak self] in
            do {
                guard let self else { return }
                let marker = await MainActor.run { self.configDirectory.appendingPathComponent("selected-profile") }
                try profile.id.write(to: marker, atomically: true, encoding: .utf8)
                await self.finishOperation()
            } catch {
                await self?.finishOperation(error: error)
            }
        }
    }

    func renameProfile(_ profile: ConfigProfile, to requestedName: String) {
        guard !isWorking else { return }
        let trimmed = requestedName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { errorMessage = WrapperError.profileNameInvalid.localizedDescription; return }
        let newID = Self.safeProfileIdentifier(trimmed)
        let destination = profilesDirectory.appendingPathComponent(newID + ".conf")
        guard newID == profile.id || !FileManager.default.fileExists(atPath: destination.path) else {
            errorMessage = WrapperError.profileNameTaken.localizedDescription
            return
        }
        do {
            if newID != profile.id {
                try FileManager.default.moveItem(at: URL(fileURLWithPath: profile.path), to: destination)
                try FileManager.default.setAttributes([.posixPermissions: 0o600], ofItemAtPath: destination.path)
                if activeProfile == profile.id {
                    try newID.write(to: configDirectory.appendingPathComponent("selected-profile"), atomically: true, encoding: .utf8)
                }
            }
            errorMessage = nil
            refresh()
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    func deleteProfile(_ profile: ConfigProfile) {
        guard !isWorking else { return }
        guard !(isConnected && activeProfile == profile.id) else {
            errorMessage = WrapperError.cannotDeleteConnectedProfile.localizedDescription
            return
        }
        do {
            try FileManager.default.removeItem(at: URL(fileURLWithPath: profile.path))
            if activeProfile == profile.id {
                let replacement = profiles.filter { $0.id != profile.id }
                    .sorted { $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending }.first
                let marker = configDirectory.appendingPathComponent("selected-profile")
                if let replacement {
                    try replacement.id.write(to: marker, atomically: true, encoding: .utf8)
                } else if FileManager.default.fileExists(atPath: marker.path) {
                    try FileManager.default.removeItem(at: marker)
                }
            }
            errorMessage = nil
            refresh()
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    private func refreshProfiles() {
        try? FileManager.default.createDirectory(at: profilesDirectory, withIntermediateDirectories: true,
                                                attributes: [.posixPermissions: 0o700])
        profiles = ((try? FileManager.default.contentsOfDirectory(at: profilesDirectory,
                                                                  includingPropertiesForKeys: nil)) ?? [])
            .filter { $0.pathExtension == "conf" }
            .map { ConfigProfile(id: $0.deletingPathExtension().lastPathComponent,
                                 name: $0.deletingPathExtension().lastPathComponent, path: $0.path,
                                 endpoint: Self.wireGuardEndpoint(at: $0)) }
            .sorted { $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending }
        let marker = configDirectory.appendingPathComponent("selected-profile")
        let saved = (try? String(contentsOf: marker, encoding: .utf8))?.trimmingCharacters(in: .whitespacesAndNewlines)
        if let saved, profiles.contains(where: { $0.id == saved }) {
            activeProfile = saved
        } else {
            activeProfile = profiles.first?.id
            if let activeProfile {
                try? activeProfile.write(to: marker, atomically: true, encoding: .utf8)
            } else if FileManager.default.fileExists(atPath: marker.path) {
                try? FileManager.default.removeItem(at: marker)
            }
        }
    }

    nonisolated static func wireGuardEndpoint(at url: URL) -> String? {
        guard let contents = try? String(contentsOf: url, encoding: .utf8) else { return nil }
        for line in contents.components(separatedBy: .newlines) {
            let parts = line.split(separator: "=", maxSplits: 1).map { $0.trimmingCharacters(in: .whitespaces) }
            if parts.count == 2, parts[0].caseInsensitiveCompare("Endpoint") == .orderedSame {
                return parts[1].isEmpty ? nil : parts[1]
            }
        }
        return nil
    }

    nonisolated static func safeProfileIdentifier(_ name: String) -> String {
        let value = String(name.unicodeScalars.map { scalar -> Character in
            let code = scalar.value
            return (code >= 48 && code <= 57) || (code >= 65 && code <= 90) ||
                (code >= 97 && code <= 122) || code == 45 || code == 95 || code == 46
                ? Character(scalar) : "-"
        }.prefix(64)).trimmingCharacters(in: CharacterSet(charactersIn: "-._"))
        return value.isEmpty ? "WireGuard-profile" : value
    }

    private func refreshProcesses(from apps: [String: RoutedApp], records: [ProcessSnapshot], groupIDs: [String: String]) {
        processes = records.compactMap { process in
            guard process.userID == getuid(),
                  let appPath = apps.keys.first(where: { process.command.contains($0 + "/Contents/") }),
                  let app = apps[appPath] else { return nil }
            let group = groupName(for: appPath)
            let gid = groupIDs[group]
            return RunningProcess(id: process.pid, name: app.name, appPath: appPath,
                                  routingUnavailableReason: app.routingUnavailableReason,
                                  groupName: group, routed: gid == process.groupID, selected: app.isSelected)
        }.sorted { $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending }
    }

    private func command(_ executable: String, _ arguments: [String]) -> String? {
        let process = Process()
        process.executableURL = URL(fileURLWithPath: executable)
        process.arguments = arguments
        let output = Pipe()
        process.standardOutput = output
        process.standardError = FileHandle.nullDevice
        do {
            try process.run()
            let data = output.fileHandleForReading.readDataToEndOfFile()
            process.waitUntilExit()
            guard process.terminationStatus == 0 else { return nil }
            return String(data: data, encoding: .utf8)
        } catch { return nil }
    }

    nonisolated private static func runPrivileged(_ executable: String, args: [String]) throws {
        let command = ([executable] + args).map(shellQuote).joined(separator: " ")
        let appleScript = "on run argv\n do shell script (item 1 of argv) with administrator privileges\nend run"
        let process = Process()
        process.executableURL = URL(fileURLWithPath: "/usr/bin/osascript")
        process.arguments = ["-e", appleScript, "SUDO_USER=\(shellQuote(NSUserName())) \(command)"]
        let output = Pipe()
        process.standardOutput = output
        process.standardError = output
        try process.run()
        let data = output.fileHandleForReading.readDataToEndOfFile()
        process.waitUntilExit()
        guard process.terminationStatus == 0 else {
            let message = String(data: data, encoding: .utf8)?.trimmingCharacters(in: .whitespacesAndNewlines)
            throw WrapperError.commandFailed(message?.isEmpty == false ? message! : "The routing engine command failed.")
        }
    }

    nonisolated private static func runUser(_ executable: String, args: [String]) throws {
        let process = Process()
        process.executableURL = URL(fileURLWithPath: executable)
        process.arguments = args
        let output = Pipe()
        process.standardOutput = output
        process.standardError = output
        try process.run()
        let data = output.fileHandleForReading.readDataToEndOfFile()
        process.waitUntilExit()
        guard process.terminationStatus == 0 else {
            let message = String(data: data, encoding: .utf8)?.trimmingCharacters(in: .whitespacesAndNewlines)
            throw WrapperError.commandFailed(message?.isEmpty == false ? message! : "The VPN engine command failed.")
        }
    }

    nonisolated static func shellQuote(_ value: String) -> String {
        "'" + value.replacingOccurrences(of: "'", with: "'\\''") + "'"
    }
}
