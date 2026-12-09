import AppKit
import CryptoKit
import Darwin
import ServiceManagement
import SwiftUI
import UniformTypeIdentifiers

struct MenuBarView: View {
    @ObservedObject var model: VPNModel
    @Environment(\.openWindow) private var openWindow
    @State private var appSearch = ""

    private func showDashboard() {
        openWindow(id: "dashboard")
        NSApp.activate(ignoringOtherApps: true)
        DispatchQueue.main.async {
            NSApp.activate(ignoringOtherApps: true)
        }
    }

    private var quickApps: [RoutedApp] {
        let query = appSearch.trimmingCharacters(in: .whitespacesAndNewlines)
        let matches = model.apps.filter { app in
            query.isEmpty || app.name.localizedStandardContains(query) || app.id.localizedCaseInsensitiveContains(query)
        }
        let ranked = model.rankedApps(matches)
        let priorityCount = ranked.filter { model.pinnedApps.contains($0.id) || $0.isRunning }.count
        return Array(ranked.prefix(query.isEmpty ? max(7, priorityCount) : ranked.count))
    }

    private var relaunchCount: Int {
        model.apps.filter { $0.isSelected && $0.isRunning && !$0.isRouted && $0.routingUnavailableReason == nil }.count
    }

    private var connectionStatusLabel: String {
        if !model.isEngineInstalled { return NSLocalizedString("Setup needed", comment: "Connection status") }
        if !model.statusAvailable { return NSLocalizedString("Status unavailable", comment: "Connection status") }
        if model.isConnected { return NSLocalizedString("Connected", comment: "Connection status") }
        if model.activeProfile == nil { return NSLocalizedString("Add profile", comment: "Connection status") }
        return NSLocalizedString("Disconnected", comment: "Connection status")
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 13) {
            HStack(spacing: 11) {
                Image(nsImage: NSWorkspace.shared.icon(forFile: Bundle.main.bundlePath))
                    .resizable().frame(width: 34, height: 34).clipShape(RoundedRectangle(cornerRadius: 9))
                VStack(alignment: .leading, spacing: 2) {
                    Text("OurRoute").font(.system(size: 13, weight: .bold))
                    Text("PRIVATE APP ROUTING").font(.system(size: 8, weight: .bold)).tracking(1).foregroundStyle(.white.opacity(0.4))
                }
                Spacer(minLength: 8)
                HStack(spacing: 6) {
                    Circle().fill(model.statusAvailable && model.isConnected ? Color.green : Color.white.opacity(0.35)).frame(width: 7, height: 7)
                    Text(connectionStatusLabel)
                        .font(.system(size: 10, weight: .semibold)).foregroundStyle(model.statusAvailable && model.isConnected ? Color.green : .white.opacity(0.65))
                }.padding(.horizontal, 9).padding(.vertical, 7)
                    .background((model.isConnected ? Color.green : Color.white).opacity(0.08), in: Capsule())
            }

            if model.isEngineInstalled {
                VStack(alignment: .leading, spacing: 6) {
                    if model.statusAvailable && model.isConnected {
                        let profile = model.connectedProfile ?? NSLocalizedString("unavailable", comment: "Missing value placeholder")
                        Label(String.localizedStringWithFormat(NSLocalizedString("Connected profile: %@", comment: "Connected profile label"), profile),
                              systemImage: "key.horizontal.fill")
                            .lineLimit(1).font(.system(size: 10, weight: .semibold)).foregroundStyle(.white.opacity(0.85))
                    }
                    HStack {
                        Label(String.localizedStringWithFormat(NSLocalizedString("%d apps in VPN group", comment: "Routed app count"), model.apps.filter(\.isRouted).count), systemImage: "shield.lefthalf.filled")
                        Spacer(minLength: 4)
                        if model.statusAvailable && model.isConnected, let since = model.connectionObservedAt {
                            HStack(spacing: 3) {
                                Text("Observed")
                                Text(since, style: .timer).monospacedDigit()
                            }.help("Time since this app observed the connection")
                        }
                    }
                    .font(.system(size: 10, weight: .medium)).foregroundStyle(.white.opacity(0.7))
                    if model.statusAvailable && model.isConnected {
                        if let handshake = model.latestHandshake {
                            let stale = Date().timeIntervalSince(handshake) > 180
                            let handshakeLabel = stale
                                ? NSLocalizedString("No recent handshake ·", comment: "Handshake status label")
                                : NSLocalizedString("Last handshake ·", comment: "Handshake status label")
                            HStack(spacing: 4) {
                                Image(systemName: stale ? "exclamationmark.circle.fill" : "checkmark.circle.fill")
                                Text(handshakeLabel)
                                Text(handshake, style: .relative)
                                Text("ago")
                            }
                            .foregroundStyle(stale ? Color.orange : Color.green)
                            .help("A quiet connection may not need a recent handshake. Check your VPN provider if traffic fails.")
                        } else {
                            Label("No handshake reported yet", systemImage: "exclamationmark.circle.fill")
                                .foregroundStyle(.orange)
                                .help("The tunnel is up, but the VPN server has not reported a handshake.")
                        }
                    }
                    if model.unprotectedGroupProcessCount > 0 {
                        Label("\(model.unprotectedGroupProcessCount) VPN-group process(es) lack a verified firewall rule; traffic may use the normal network.", systemImage: "exclamationmark.shield.fill")
                            .foregroundStyle(.orange)
                        Button("Fix protection") { model.fixProtection() }
                            .buttonStyle(.bordered).controlSize(.small)
                            .disabled(model.isWorking || !model.statusAvailable || model.isConnected)
                            .help("Block affected VPN-group processes while the tunnel is disconnected")
                    } else if model.groupProtectionUnknown {
                        Label("Could not verify firewall protection for VPN-group processes.", systemImage: "exclamationmark.triangle.fill")
                            .foregroundStyle(.orange)
                    } else if !model.statusAvailable {
                        Label("VPN status is unavailable. Check the dashboard.", systemImage: "exclamationmark.triangle.fill")
                            .foregroundStyle(.orange)
                    } else if !model.blockedAppIDs.isEmpty {
                        Label("\(model.blockedAppIDs.count) app(s) blocked by the kill switch while VPN is off.", systemImage: "hand.raised.fill")
                            .foregroundStyle(.orange)
                    } else if model.isConnected && relaunchCount > 0 {
                        Label("\(relaunchCount) running app(s) need relaunch to use the VPN.", systemImage: "exclamationmark.triangle.fill")
                            .foregroundStyle(.orange)
                    }
                }
                .font(.system(size: 9, weight: .medium))
                .padding(10).frame(maxWidth: .infinity, alignment: .leading).tunnelPanel()
            }

            HStack(alignment: .firstTextBaseline) {
                Text("Quick routing").font(.system(size: 12, weight: .bold))
                Spacer()
                Text(appSearch.isEmpty
                     ? NSLocalizedString("Pinned · Recent · Running", comment: "Quick routing sort summary")
                     : String.localizedStringWithFormat(NSLocalizedString("%d found · Ranked", comment: "Quick routing search result summary"), quickApps.count))
                    .font(.system(size: 9, weight: .medium)).foregroundStyle(.white.opacity(0.42))
            }.padding(.top, 1)

            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass")
                    .font(.system(size: 11, weight: .medium)).foregroundStyle(.white.opacity(0.45))
                TextField("Search all apps", text: $appSearch)
                    .textFieldStyle(.plain)
                    .font(.system(size: 11))
                    .accessibilityLabel("Search all apps for quick routing")
                if !appSearch.isEmpty {
                    Button { appSearch = "" } label: {
                        Image(systemName: "xmark.circle.fill")
                            .font(.system(size: 11)).foregroundStyle(.white.opacity(0.42))
                    }
                    .buttonStyle(.plain)
                    .help("Clear search")
                }
                Button { model.refresh() } label: {
                    Image(systemName: "arrow.clockwise")
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundStyle(.white.opacity(0.65)).frame(width: 24, height: 26)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .disabled(model.isWorking)
                .help("Refresh app list")
                .accessibilityLabel("Refresh app list")
            }
            .padding(.horizontal, 10).frame(height: 34).tunnelPanel()

            if quickApps.isEmpty {
                HStack(spacing: 10) {
                    Image(systemName: appSearch.isEmpty ? "app.dashed" : "magnifyingglass")
                        .font(.system(size: 17)).foregroundStyle(Color.cyan)
                    VStack(alignment: .leading, spacing: 2) {
                        let emptyTitle = appSearch.isEmpty
                            ? NSLocalizedString("No apps to show yet", comment: "Quick routing empty state")
                            : NSLocalizedString("No matching apps", comment: "Quick routing empty state")
                        let emptyDetail = appSearch.isEmpty
                            ? NSLocalizedString("Open an app or search to find one.", comment: "Quick routing empty state")
                            : NSLocalizedString("Try another app name.", comment: "Quick routing empty state")
                        Text(emptyTitle)
                            .font(.system(size: 11, weight: .semibold))
                        Text(emptyDetail)
                            .font(.system(size: 9)).foregroundStyle(.white.opacity(0.45))
                    }
                }.padding(12).frame(maxWidth: .infinity, alignment: .leading).tunnelPanel()
            } else {
                ScrollView {
                    VStack(spacing: 1) {
                        ForEach(Array(quickApps.enumerated()), id: \.element.id) { index, app in
                            MenuBarQuickAppRow(app: app, rank: index + 1, model: model)
                        }
                    }.padding(5)
                }
                .frame(maxHeight: 250)
                .tunnelPanel()
            }

            if !model.profiles.isEmpty {
                Menu {
                    ForEach(model.profiles) { profile in
                        Button {
                            model.selectProfile(profile)
                        } label: {
                            if profile.id == model.activeProfile { Label(profile.name, systemImage: "checkmark") }
                            else { Text(profile.name) }
                        }.disabled(model.isWorking)
                    }
                } label: {
                    HStack(spacing: 9) {
                        Image(systemName: "key.horizontal.fill").foregroundStyle(Color.cyan)
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Selected VPN profile").font(.system(size: 9)).foregroundStyle(.white.opacity(0.43))
                            Text(model.activeProfile ?? "Choose a profile").font(.system(size: 11, weight: .semibold)).lineLimit(1)
                        }
                        Spacer()
                        Image(systemName: "chevron.up.chevron.down").font(.system(size: 9, weight: .bold)).foregroundStyle(.white.opacity(0.45))
                    }.padding(10).frame(maxWidth: .infinity, alignment: .leading).tunnelPanel()
                }
                .menuStyle(.borderlessButton)
                .buttonStyle(.plain)
                .disabled(model.isWorking)
            }

            VStack(spacing: 8) {
                Button { showDashboard() } label: {
                    HStack {
                        Label("Open dashboard", systemImage: "rectangle.inset.filled")
                        Spacer()
                        Image(systemName: "arrow.up.right").font(.system(size: 9, weight: .semibold)).foregroundStyle(.white.opacity(0.4))
                    }.font(.system(size: 10, weight: .semibold)).foregroundStyle(.white.opacity(0.78))
                        .padding(.horizontal, 10).frame(height: 32).tunnelPanel()
                }.buttonStyle(.plain)

                if !model.isEngineInstalled {
                    Button { model.installEngine() } label: {
                        TunnelActionLabel(title: "Set up VPN engine", icon: "gearshape.2.fill",
                                          isWorking: model.isWorking, workingTitle: model.operationTitle ?? "Working…", fillsWidth: true)
                    }.buttonStyle(PrimaryTunnelButton()).disabled(model.isWorking)
                } else if model.isConnected {
                    Button { model.disconnect() } label: {
                        TunnelActionLabel(title: "Disconnect & relaunch apps", icon: "xmark.shield.fill",
                                          isWorking: model.isWorking, workingTitle: model.operationTitle ?? "Working…", fillsWidth: true)
                    }.buttonStyle(DisconnectTunnelButton()).disabled(model.isWorking)
                } else if model.activeProfile == nil {
                    Button {
                        model.requestedProfileImport = true
                        showDashboard()
                    } label: {
                        TunnelActionLabel(title: "Add VPN profile", icon: "plus",
                                          isWorking: model.isWorking, workingTitle: model.operationTitle ?? "Working…", fillsWidth: true)
                    }.buttonStyle(PrimaryTunnelButton()).disabled(model.isWorking)
                } else {
                    Button { model.connect() } label: {
                        TunnelActionLabel(title: "Connect VPN", icon: "bolt.fill",
                                          isWorking: model.isWorking, workingTitle: model.operationTitle ?? "Working…", fillsWidth: true)
                    }.buttonStyle(PrimaryTunnelButton()).disabled(model.isWorking)
                }
            }
            if let error = model.errorMessage {
                TroubleshootingNotice(details: error, setupBlockers: model.setupBlockers)
            }
            if let message = model.recoveryMessage {
                Label(message, systemImage: "arrow.triangle.2.circlepath")
                    .font(.system(size: 10, weight: .medium)).foregroundStyle(.orange)
                    .padding(10).frame(maxWidth: .infinity, alignment: .leading)
                    .background(Color.orange.opacity(0.09), in: RoundedRectangle(cornerRadius: 10))
            }
        }
        .padding(14).frame(width: 350)
        .background(Color(red: 0.035, green: 0.047, blue: 0.075))
        .preferredColorScheme(.dark)
        .onAppear { model.refresh() }
    }
}

