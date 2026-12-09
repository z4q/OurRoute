import AppKit
import CryptoKit
import Darwin
import ServiceManagement
import SwiftUI
import UniformTypeIdentifiers

struct DashboardView: View {
    @ObservedObject var model: VPNModel
    @State private var showingImporter = false
    @State private var profileToRename: ConfigProfile?
    @State private var profileToDelete: ConfigProfile?
    @State private var selectedTab = 0
    @State private var searchQuery = ""

    private var visibleApps: [RoutedApp] {
        let matching = searchQuery.isEmpty
            ? model.apps
            : model.apps.filter { $0.name.localizedCaseInsensitiveContains(searchQuery) }
        return model.rankedApps(matching)
    }

    private var visibleProcesses: [RunningProcess] {
        guard !searchQuery.isEmpty else { return model.processes }
        return model.processes.filter { $0.name.localizedCaseInsensitiveContains(searchQuery) }
    }

    private var appsNeedingRelaunch: [RoutedApp] {
        model.apps.filter { $0.isSelected && $0.isRunning && !$0.isRouted && $0.routingUnavailableReason == nil }
    }

    private func handleProfileImportRequest() {
        guard model.requestedProfileImport else { return }
        selectedTab = 3
        showingImporter = true
        model.requestedProfileImport = false
    }

    private func openProfileSetup() {
        selectedTab = 3
        showingImporter = true
    }

    var body: some View {
        HStack(spacing: 0) {
            sidebar
            Rectangle().fill(.white.opacity(0.07)).frame(width: 1)
            VStack(spacing: 0) {
                topBar
                ScrollView {
                    VStack(alignment: .leading, spacing: 22) {
                        if model.errorMessage != nil || model.unprotectedGroupProcessCount > 0 || model.groupProtectionUnknown {
                            VStack(spacing: 10) {
                                if let error = model.errorMessage { errorBanner(error) }
                                if model.unprotectedGroupProcessCount > 0 {
                                    protectionWarning(String.localizedStringWithFormat(
                                        NSLocalizedString("%1$d running process(es) have no verified firewall rule. Their traffic may use the normal network.", comment: "Protection warning"),
                                        model.unprotectedGroupProcessCount
                                    ))
                                } else if model.groupProtectionUnknown {
                                    protectionWarning(model.isEngineInstalled
                                        ? NSLocalizedString("Firewall protection for running VPN-group processes could not be checked.", comment: "Protection warning")
                                        : NSLocalizedString("The VPN engine is not set up, so protection for running VPN-group processes cannot be checked.", comment: "Protection warning"))
                                }
                            }
                        }
                        switch selectedTab {
                        case 0: overview
                        case 1: appsPage
                        case 2: processesPage
                        case 3: configPage
                        default: DiagnosticsView(model: model)
                        }
                    }
                    .padding(.horizontal, 30).padding(.top, 25).padding(.bottom, 28)
                    .frame(maxWidth: 920, alignment: .leading)
                    .frame(maxWidth: .infinity, alignment: .top)
                }
            }
        }
        .background(Color(red: 0.035, green: 0.047, blue: 0.075).ignoresSafeArea())
        .preferredColorScheme(.dark)
        .onAppear {
            model.refresh()
            handleProfileImportRequest()
        }
        .onChange(of: model.requestedProfileImport) { _ in handleProfileImportRequest() }
        .fileImporter(isPresented: $showingImporter,
                      allowedContentTypes: [UTType(filenameExtension: "conf") ?? .data],
                      allowsMultipleSelection: false) { result in
            switch result {
            case .success(let urls): if let url = urls.first { model.importConfig(from: url) }
            case .failure(let error): model.errorMessage = error.localizedDescription
            }
        }
    }

    private let accent = Color(red: 0.24, green: 0.43, blue: 1.0)
    private let panel = Color(red: 0.075, green: 0.09, blue: 0.135)

    private var sidebar: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 11) {
                Image(nsImage: NSWorkspace.shared.icon(forFile: Bundle.main.bundlePath))
                    .resizable().frame(width: 38, height: 38).clipShape(RoundedRectangle(cornerRadius: 10))
                VStack(alignment: .leading, spacing: 1) {
                    Text("OurRoute").font(.system(size: 14, weight: .bold))
                    Text("VPN for your apps").font(.system(size: 11)).foregroundStyle(.white.opacity(0.5))
                }
            }.padding(.horizontal, 17).padding(.top, 24).padding(.bottom, 34)

            Text("WORKSPACE").font(.system(size: 9, weight: .bold)).tracking(1.2).foregroundStyle(.white.opacity(0.35)).padding(.horizontal, 19).padding(.bottom, 10)
            sidebarItem("Overview", symbol: "square.grid.2x2.fill", tag: 0)
            sidebarItem("Applications", symbol: "rectangle.stack.fill", tag: 1,
                        count: model.apps.filter(\.isSelected).count)
            sidebarItem("Processes", symbol: "point.3.connected.trianglepath.dotted", tag: 2)
            sidebarItem("VPN profiles", symbol: "key.horizontal.fill", tag: 3)
            sidebarItem("Diagnostics", symbol: "stethoscope", tag: 4)

            Spacer()
            VStack(alignment: .leading, spacing: 10) {
                HStack(spacing: 8) {
                    Circle().fill(model.isConnected ? Color.green : Color.white.opacity(0.3)).frame(width: 7, height: 7)
                    Text(model.isConnected ? "Tunnel active" : "Tunnel offline").font(.system(size: 11, weight: .semibold))
                }
                Text(model.activeProfile ?? "No profile selected").font(.system(size: 10)).foregroundStyle(.white.opacity(0.5)).lineLimit(1)
            }
            .padding(13).frame(maxWidth: .infinity, alignment: .leading)
            .background(.white.opacity(0.045), in: RoundedRectangle(cornerRadius: 14))
            .overlay(RoundedRectangle(cornerRadius: 14).stroke(.white.opacity(0.07)))
            .padding(13).padding(.bottom, 8)
        }
        .frame(width: 208).frame(maxHeight: .infinity)
        .background(Color(red: 0.05, green: 0.063, blue: 0.098))
    }

    private func sidebarItem(_ title: String, symbol: String, tag: Int, count: Int? = nil) -> some View {
        Button { selectedTab = tag; searchQuery = "" } label: {
            HStack(spacing: 11) {
                Image(systemName: symbol).font(.system(size: 14, weight: .medium)).frame(width: 18)
                Text(title).font(.system(size: 12, weight: selectedTab == tag ? .semibold : .medium))
                Spacer(minLength: 0)
                if let count { Text("\(count)").font(.system(size: 10, weight: .medium)).foregroundStyle(.white.opacity(0.45)) }
            }
            .foregroundStyle(selectedTab == tag ? .white : .white.opacity(0.55))
            .padding(.horizontal, 12)
            .frame(maxWidth: .infinity, alignment: .leading)
            .frame(height: 46)
            .background(selectedTab == tag ? accent.opacity(0.23) : .clear, in: RoundedRectangle(cornerRadius: 10))
            .overlay(alignment: .leading) { if selectedTab == tag { RoundedRectangle(cornerRadius: 2).fill(Color.cyan).frame(width: 3, height: 18).offset(x: -1) } }
            .contentShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
        }
        .buttonStyle(.plain)
        .frame(maxWidth: .infinity)
        .padding(.horizontal, 8).padding(.vertical, 2)
        .contentShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
    }

    private var topBar: some View {
        HStack {
            VStack(alignment: .leading, spacing: 3) {
                let titles = [
                    NSLocalizedString("Overview", comment: "Dashboard section title"),
                    NSLocalizedString("Applications", comment: "Dashboard section title"),
                    NSLocalizedString("Processes", comment: "Dashboard section title"),
                    NSLocalizedString("VPN profiles", comment: "Dashboard section title"),
                    NSLocalizedString("Diagnostics", comment: "Dashboard section title")
                ]
                let subtitles = [
                    NSLocalizedString("Your connection at a glance.", comment: "Dashboard section subtitle"),
                    NSLocalizedString("Choose which apps use the VPN.", comment: "Dashboard section subtitle"),
                    NSLocalizedString("Review running app processes.", comment: "Dashboard section subtitle"),
                    NSLocalizedString("Manage your WireGuard configurations.", comment: "Dashboard section subtitle"),
                    NSLocalizedString("Check your connection and protection.", comment: "Dashboard section subtitle")
                ]
                Text(titles[selectedTab]).font(.system(size: 19, weight: .bold))
                Text(subtitles[selectedTab]).font(.system(size: 11)).foregroundStyle(.white.opacity(0.55))
            }
            Spacer()
            if selectedTab == 1 || selectedTab == 2 {
                HStack(spacing: 8) {
                    Image(systemName: "magnifyingglass").foregroundStyle(.white.opacity(0.4))
                    TextField(selectedTab == 1 ? "Find an app" : "Find a process", text: $searchQuery).textFieldStyle(.plain).font(.system(size: 12))
                    if !searchQuery.isEmpty { Button { searchQuery = "" } label: { Image(systemName: "xmark.circle.fill") }.buttonStyle(.plain).foregroundStyle(.white.opacity(0.4)) }
                }
                .padding(.horizontal, 12).frame(width: 230, height: 34)
                .background(.white.opacity(0.055), in: RoundedRectangle(cornerRadius: 10))
                .overlay(RoundedRectangle(cornerRadius: 10).stroke(.white.opacity(0.08)))
            }
            Button { model.refresh() } label: { Image(systemName: "arrow.clockwise").font(.system(size: 12, weight: .semibold)).frame(width: 34, height: 34) }
                .buttonStyle(.plain).background(.white.opacity(0.06), in: RoundedRectangle(cornerRadius: 10)).help("Refresh app list")
                .disabled(model.isWorking)
        }
        .padding(.horizontal, 30).padding(.vertical, 20)
        .background(.ultraThinMaterial.opacity(0.4))
        .overlay(alignment: .bottom) { Rectangle().fill(.white.opacity(0.07)).frame(height: 1) }
    }

    private func errorBanner(_ error: String) -> some View {
        TroubleshootingNotice(details: error, setupBlockers: model.setupBlockers, onDismiss: { model.errorMessage = nil })
    }

    private func protectionWarning(_ message: String) -> some View {
        HStack(alignment: .top, spacing: 12) {
            Image(systemName: "exclamationmark.shield.fill")
                .font(.system(size: 15, weight: .semibold)).foregroundStyle(.orange)
                .frame(width: 32, height: 32).background(Color.orange.opacity(0.12), in: RoundedRectangle(cornerRadius: 9))
            VStack(alignment: .leading, spacing: 4) {
                Text("Protection needs attention").font(.system(size: 12, weight: .semibold)).foregroundStyle(.white)
                Text(message).font(.system(size: 11)).foregroundStyle(.white.opacity(0.7))
                    .fixedSize(horizontal: false, vertical: true)
            }
            Spacer(minLength: 4)
            if model.unprotectedGroupProcessCount > 0 {
                Button("Fix protection") { model.fixProtection() }
                    .buttonStyle(.bordered).disabled(model.isWorking || !model.statusAvailable || model.isConnected)
                    .help("Block affected VPN-group processes while the tunnel is disconnected")
            } else if !model.isEngineInstalled {
                Button("Set up engine") { model.installEngine() }
                    .buttonStyle(.bordered).disabled(model.isWorking)
            }
        }.padding(14).frame(maxWidth: .infinity, alignment: .leading)
            .background(Color.orange.opacity(0.08), in: RoundedRectangle(cornerRadius: 13))
            .overlay(RoundedRectangle(cornerRadius: 13).stroke(Color.orange.opacity(0.2)))
    }

    private var overview: some View {
        VStack(alignment: .leading, spacing: 20) {
            if model.engineUpdateAvailable {
                HStack {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("Update the VPN engine").font(.system(size: 12, weight: .semibold))
                        Text(model.isConnected ? "Disconnect before updating the engine." : "Administrator access is required to update the engine.")
                            .font(.system(size: 10)).foregroundStyle(.white.opacity(0.6))
                    }
                    Spacer()
                    Button("Update engine") { model.installEngine() }
                        .buttonStyle(.bordered).disabled(model.isWorking || model.isConnected)
                }.padding(14).tunnelPanel()
            }
            ZStack(alignment: .leading) {
                RoundedRectangle(cornerRadius: 22).fill(LinearGradient(colors: [Color(red: 0.11, green: 0.19, blue: 0.45), Color(red: 0.10, green: 0.14, blue: 0.29), Color(red: 0.07, green: 0.10, blue: 0.18)], startPoint: .topLeading, endPoint: .bottomTrailing))
                HStack(spacing: 20) {
                    VStack(alignment: .leading, spacing: 15) {
                        HStack(spacing: 7) {
                            Circle().fill(model.isConnected ? Color.green : Color.orange).frame(width: 7, height: 7)
                            Text(model.isConnected ? "CONNECTED" : (!model.isEngineInstalled ? "SETUP REQUIRED" : (model.activeProfile == nil ? "VPN PROFILE NEEDED" : "READY TO CONNECT")))
                                .font(.system(size: 9, weight: .bold)).tracking(1.2).foregroundStyle(.white.opacity(0.7))
                        }
                        Text(model.isConnected ? "VPN connected" : (model.activeProfile == nil ? "Add a VPN profile" : "Ready when you are"))
                            .font(.system(size: 26, weight: .semibold))
                        Text(model.isConnected
                             ? "Selected apps use the VPN routing group. Other Mac traffic stays local."
                             : (model.activeProfile == nil ? "Import a WireGuard config to connect. You can save and switch between multiple profiles." : "Send only the apps you choose through your VPN."))
                            .font(.system(size: 12)).foregroundStyle(.white.opacity(0.68)).fixedSize(horizontal: false, vertical: true).frame(maxWidth: 430, alignment: .leading)
                        HStack(spacing: 10) {
                            if !model.isEngineInstalled {
                                Button { model.installEngine() } label: {
                                    TunnelActionLabel(title: "Set up engine", icon: "gearshape.2.fill",
                                                      isWorking: model.isWorking, workingTitle: model.operationTitle ?? "Working…")
                                }.buttonStyle(PrimaryTunnelButton()).disabled(model.isWorking)
                            } else if model.activeProfile == nil {
                                Button { openProfileSetup() } label: {
                                    TunnelActionLabel(title: "Add VPN profile", icon: "plus",
                                                      isWorking: model.isWorking, workingTitle: model.operationTitle ?? "Working…")
                                }.buttonStyle(PrimaryTunnelButton()).disabled(model.isWorking)
                            } else if model.isConnected {
                                Button { model.disconnect() } label: {
                                    TunnelActionLabel(title: "Disconnect", icon: "xmark.shield.fill",
                                                      isWorking: model.isWorking, workingTitle: model.operationTitle ?? "Working…")
                                }.buttonStyle(DisconnectTunnelButton()).disabled(model.isWorking)
                            } else {
                                Button { model.connect() } label: {
                                    TunnelActionLabel(title: "Connect VPN", icon: "bolt.fill",
                                                      isWorking: model.isWorking, workingTitle: model.operationTitle ?? "Working…")
                                }.buttonStyle(PrimaryTunnelButton()).disabled(model.isWorking)
                            }
                        }
                    }
                    Spacer(minLength: 0)
                    ZStack {
                        Circle().fill(.white.opacity(0.055)).frame(width: 138, height: 138)
                        Circle().stroke(.white.opacity(0.1), lineWidth: 1).frame(width: 116, height: 116)
                        Circle().fill(model.isConnected ? Color.green.opacity(0.14) : accent.opacity(0.20)).frame(width: 80, height: 80)
                        Image(systemName: model.isConnected ? "checkmark.shield.fill" : "arrow.triangle.branch")
                            .font(.system(size: 34, weight: .medium)).foregroundStyle(model.isConnected ? Color.green : Color.cyan)
                    }
                }.padding(26)
            }
            .frame(minHeight: 244).clipShape(RoundedRectangle(cornerRadius: 22)).overlay(RoundedRectangle(cornerRadius: 22).stroke(.white.opacity(0.1)))

            HStack(spacing: 12) {
                metricCard(title: NSLocalizedString("VPN PROFILE", comment: "Overview metric"), value: model.activeProfile ?? NSLocalizedString("Not selected", comment: "Profile selection status"), detail: NSLocalizedString("WireGuard configuration", comment: "Overview metric detail"), icon: "key.horizontal.fill")
                metricCard(title: NSLocalizedString("TUNNEL", comment: "Overview metric"), value: model.isConnected ? (model.interfaceName ?? NSLocalizedString("Connected", comment: "Tunnel status")) : NSLocalizedString("Offline", comment: "Tunnel status"), detail: model.isConnected ? NSLocalizedString("Interface is active", comment: "Tunnel status detail") : NSLocalizedString("Connect when ready", comment: "Tunnel status detail"), icon: "point.3.connected.trianglepath.dotted")
                metricCard(title: NSLocalizedString("IN VPN GROUP", comment: "Overview metric"), value: "\(model.apps.filter { $0.isSelected && $0.isRouted }.count)", detail: String.localizedStringWithFormat(NSLocalizedString("%d running app(s) need relaunch", comment: "Overview metric detail"), appsNeedingRelaunch.count), icon: "rectangle.stack.fill")
            }

            HStack(alignment: .firstTextBaseline) {
                VStack(alignment: .leading, spacing: 4) {
                    Text("Apps using the VPN").font(.system(size: 15, weight: .bold))
                    Text("Only selected apps enter the tunnel.").font(.system(size: 11)).foregroundStyle(.white.opacity(0.48))
                }
                Spacer()
                Button("Manage apps  ›") { selectedTab = 1 }.buttonStyle(.plain).font(.system(size: 11, weight: .semibold)).foregroundStyle(Color.cyan)
            }
            if model.apps.filter({ $0.isSelected }).isEmpty {
                HStack(spacing: 12) {
                    Image(systemName: "plus.app.fill").font(.system(size: 19)).foregroundStyle(Color.cyan)
                    VStack(alignment: .leading, spacing: 3) {
                        Text("Choose your first app").font(.system(size: 12, weight: .semibold))
                        Text("Browse Applications, switch routing on, then launch it through the VPN.").font(.system(size: 10)).foregroundStyle(.white.opacity(0.5))
                    }
                    Spacer()
                    Button("Browse apps") { selectedTab = 1 }.buttonStyle(.bordered).controlSize(.small)
                }.padding(15).tunnelPanel()
            } else {
                VStack(spacing: 0) {
                    ForEach(Array(model.rankedApps(model.apps.filter { $0.isSelected }).prefix(5))) { app in
                        AppRow(app: app, isBusy: model.isWorking, isConnected: model.isConnected,
                               isEngineInstalled: model.isEngineInstalled,
                               action: { model.toggle(app) }, launchAction: { model.launch(app) },
                               isPinned: model.pinnedApps.contains(app.id),
                               pinAction: { model.togglePin(app.id) })
                        if app.id != model.rankedApps(model.apps.filter { $0.isSelected }).prefix(5).last?.id { Divider().overlay(.white.opacity(0.07)).padding(.leading, 56) }
                    }
                }.padding(6).tunnelPanel()
            }

            VStack(alignment: .leading, spacing: 12) {
                Text("Connection settings").font(.system(size: 14, weight: .bold))
                Toggle(isOn: $model.autoReconnect) {
                    VStack(alignment: .leading, spacing: 3) {
                        Text("Reconnect after a connection loss").font(.system(size: 11, weight: .semibold))
                        Text("Retries the same profile when the kill switch can be verified.")
                            .font(.system(size: 10)).foregroundStyle(.white.opacity(0.5))
                    }
                }.toggleStyle(.switch)
                Toggle(isOn: Binding(get: { model.loginStatus == .enabled || model.loginStatus == .requiresApproval },
                                     set: { model.setLaunchAtLogin($0) })) {
                    VStack(alignment: .leading, spacing: 3) {
                        Text("Launch at login").font(.system(size: 11, weight: .semibold))
                        Text(model.loginStatus == .requiresApproval ? "Allow OurRoute in Login Items in System Settings." : "Keep the menu bar controls available after signing in.")
                            .font(.system(size: 10)).foregroundStyle(.white.opacity(0.5))
                    }
                }.toggleStyle(.switch)
                if let message = model.recoveryMessage {
                    Label(message, systemImage: "exclamationmark.triangle.fill")
                        .font(.system(size: 10)).foregroundStyle(.orange)
                }
            }.padding(15).tunnelPanel()

            VStack(alignment: .leading, spacing: 10) {
                Text("Connection history").font(.system(size: 14, weight: .bold))
                if model.connectionHistory.isEmpty {
                    Text("Connection events will appear here while OurRoute is open.")
                        .font(.system(size: 10)).foregroundStyle(.white.opacity(0.5))
                } else {
                    ForEach(model.connectionHistory) { event in
                        HStack(alignment: .firstTextBaseline) {
                            Text(event.message).font(.system(size: 10, weight: .medium)).lineLimit(2)
                            Spacer()
                            Text(event.date, format: .dateTime.month().day().hour().minute())
                                .font(.system(size: 9)).foregroundStyle(.white.opacity(0.5))
                        }
                    }
                }
            }.padding(15).tunnelPanel()
        }
    }

    private func metricCard(title: String, value: String, detail: String, icon: String) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Image(systemName: icon).foregroundStyle(Color.cyan).font(.system(size: 12, weight: .semibold))
                Spacer()
            Text(LocalizedStringKey(title)).font(.system(size: 8, weight: .bold)).tracking(1).foregroundStyle(.white.opacity(0.4))
            }
            VStack(alignment: .leading, spacing: 3) {
                Text(LocalizedStringKey(value)).font(.system(size: 14, weight: .bold)).lineLimit(1).minimumScaleFactor(0.8)
                Text(LocalizedStringKey(detail)).font(.system(size: 9)).foregroundStyle(.white.opacity(0.45)).lineLimit(1)
            }
        }.padding(14).frame(maxWidth: .infinity, alignment: .leading).tunnelPanel()
    }

    private var appsPage: some View {
        VStack(alignment: .leading, spacing: 15) {
            HStack {
                VStack(alignment: .leading, spacing: 4) {
                    Text("Per-app routing").font(.system(size: 15, weight: .bold))
                    Text(model.activeProfile == nil
                         ? "Add a WireGuard profile to connect before enabling app routing."
                         : (model.isConnected ? "Switch an app on to route it. It will be relaunched into the VPN group." : "Connect your VPN first, then choose which apps to route."))
                        .font(.system(size: 11)).foregroundStyle(.white.opacity(0.5))
                    Text("Pin apps to keep them first. Counts track when macOS brings apps to the foreground while OurRoute is open.")
                        .font(.system(size: 10)).foregroundStyle(.white.opacity(0.38))
                }
                Spacer()
                Text("\(visibleApps.count) APPS").font(.system(size: 9, weight: .bold)).tracking(0.8).foregroundStyle(.white.opacity(0.4))
            }
            if model.activeProfile == nil {
                HStack(spacing: 10) {
                    Image(systemName: "key.horizontal.fill").foregroundStyle(Color.cyan)
                    Text("No VPN profile is selected yet.").font(.system(size: 11, weight: .semibold))
                    Spacer()
                    Button("Import a profile") { openProfileSetup() }.buttonStyle(.bordered).controlSize(.small)
                }.padding(12).tunnelPanel()
            }
            if model.isConnected && !appsNeedingRelaunch.isEmpty {
                HStack(spacing: 10) {
                    Image(systemName: "arrow.triangle.2.circlepath").foregroundStyle(.orange)
                    VStack(alignment: .leading, spacing: 3) {
                        Text("\(appsNeedingRelaunch.count) selected app(s) are running outside their VPN group")
                        .font(.system(size: 11, weight: .semibold))
                        Text("Relaunch each app to move its new processes into the VPN group. Save work first.")
                            .font(.system(size: 10)).foregroundStyle(.white.opacity(0.52))
                    }
                    Spacer(minLength: 0)
                }.padding(12).background(Color.orange.opacity(0.09), in: RoundedRectangle(cornerRadius: 11))
                    .overlay(RoundedRectangle(cornerRadius: 11).stroke(Color.orange.opacity(0.2)))
            }
            if visibleApps.isEmpty {
                let emptyTitle = searchQuery.isEmpty
                    ? NSLocalizedString("No apps found", comment: "App list empty state")
                    : NSLocalizedString("No matching apps", comment: "App list empty state")
                emptyState(icon: "app.dashed", title: emptyTitle, detail: NSLocalizedString("Use Refresh to scan your Applications folders again.", comment: "App list empty state"))
            } else {
                VStack(spacing: 0) {
                    ForEach(visibleApps) { app in
                        AppRow(app: app, isBusy: model.isWorking, isConnected: model.isConnected,
                               isEngineInstalled: model.isEngineInstalled,
                               action: { model.toggle(app) }, launchAction: { model.launch(app) },
                               isPinned: model.pinnedApps.contains(app.id),
                               pinAction: { model.togglePin(app.id) },
                               foregroundActivationCount: model.foregroundOpenCount(for: app.id))
                        if app.id != visibleApps.last?.id { Divider().overlay(.white.opacity(0.07)).padding(.leading, 59) }
                    }
                }.padding(7).tunnelPanel()
            }
        }
    }

    private var processesPage: some View {
        VStack(alignment: .leading, spacing: 15) {
            Text("Live process routing").font(.system(size: 15, weight: .bold))
            Text(model.activeProfile == nil
                 ? "Import a WireGuard profile before connecting and routing processes."
                 : "macOS assigns a process to a network group when it starts. Routing a process restarts its parent app so the new copy enters the right tunnel.")
                .font(.system(size: 11)).foregroundStyle(.white.opacity(0.5))
            if visibleProcesses.isEmpty {
                emptyState(icon: "point.3.connected.trianglepath.dotted", title: NSLocalizedString("No matching processes", comment: "Process list empty state"), detail: NSLocalizedString("Open an app or refresh to see its processes here.", comment: "Process list empty state"))
            } else {
                VStack(spacing: 0) {
                    ForEach(visibleProcesses) { process in
                        ProcessRow(process: process, isBusy: model.isWorking, isConnected: model.isConnected,
                                   isEngineInstalled: model.isEngineInstalled) {
                            if let app = model.apps.first(where: { $0.id == process.appPath }) { model.toggle(app) }
                        }
                        .padding(.horizontal, 10)
                        if process.id != visibleProcesses.last?.id { Divider().overlay(.white.opacity(0.07)).padding(.leading, 59) }
                    }
                }.padding(7).tunnelPanel()
            }
        }
    }

    private var configPage: some View {
        VStack(alignment: .leading, spacing: 18) {
            HStack(spacing: 13) {
                Image(systemName: "key.horizontal.fill").font(.system(size: 20)).foregroundStyle(Color.cyan)
                    .frame(width: 48, height: 48).background(accent.opacity(0.14), in: RoundedRectangle(cornerRadius: 14))
                VStack(alignment: .leading, spacing: 4) {
                    Text("WireGuard profiles").font(.system(size: 15, weight: .bold))
                    Text("Choose which WireGuard config to use on your next connection.").font(.system(size: 11)).foregroundStyle(.white.opacity(0.5))
                }
                Spacer()
                Button { showingImporter = true } label: { Label("Import config", systemImage: "plus") }
                    .buttonStyle(PrimaryTunnelButton()).disabled(model.isWorking)
            }.padding(17).tunnelPanel()
            if model.profiles.isEmpty {
                emptyState(icon: "doc.badge.plus", title: NSLocalizedString("No profiles yet", comment: "Profile list empty state"), detail: NSLocalizedString("Import a WireGuard .conf file. Profiles are stored locally with restricted file permissions.", comment: "Profile list empty state"))
            } else {
                HStack(alignment: .firstTextBaseline) {
                    Text("Saved profiles").font(.system(size: 14, weight: .bold))
                    Spacer()
                    Text("\(model.profiles.count) CONFIG\(model.profiles.count == 1 ? "" : "S")")
                        .font(.system(size: 9, weight: .bold)).tracking(0.8).foregroundStyle(.white.opacity(0.4))
                }.padding(.horizontal, 3)
                VStack(spacing: 0) {
                    ForEach(model.profiles) { profile in
                        HStack(spacing: 12) {
                            Image(systemName: "doc.text.fill").font(.system(size: 14)).foregroundStyle(Color.cyan)
                                .frame(width: 36, height: 36).background(.white.opacity(0.05), in: RoundedRectangle(cornerRadius: 10))
                            VStack(alignment: .leading, spacing: 3) {
                                Text(profile.name).font(.system(size: 12, weight: .semibold))
                                Text(profile.endpoint.map { "Endpoint · \($0)" } ?? "WireGuard config")
                                    .font(.system(size: 10, design: .monospaced)).foregroundStyle(.white.opacity(0.42)).lineLimit(1)
                            }
                            Spacer()
                            if model.activeProfile == profile.name {
                                Label("Selected", systemImage: "checkmark.circle.fill").font(.system(size: 10, weight: .semibold)).foregroundStyle(Color.green)
                            } else {
                                Button { model.selectProfile(profile) } label: {
                                    Label("Use profile", systemImage: "arrow.uturn.forward.circle")
                                }.buttonStyle(.bordered).controlSize(.small).disabled(model.isWorking)
                            }
                            Button { profileToRename = profile } label: {
                                Image(systemName: "pencil").frame(width: 28, height: 28)
                            }.buttonStyle(.bordered).controlSize(.small).help("Rename profile").disabled(model.isWorking)
                            Button { profileToDelete = profile } label: {
                                Image(systemName: "trash").frame(width: 28, height: 28)
                            }.buttonStyle(.bordered).controlSize(.small).tint(.red)
                                .help("Remove saved VPN config")
                                .disabled(model.isWorking || (model.isConnected && model.activeProfile == profile.id))
                        }.padding(12)
                        if profile.id != model.profiles.last?.id { Divider().overlay(.white.opacity(0.07)).padding(.leading, 59) }
                    }
                }.padding(6).tunnelPanel()
            }
            HStack(alignment: .top, spacing: 9) {
                Image(systemName: "info.circle.fill").foregroundStyle(Color.cyan.opacity(0.8))
                Text(model.isConnected
                     ? "Your current tunnel stays connected. A newly selected config is used the next time you connect."
                     : "The selected config is used the next time you connect. Renaming or removing a profile does not change your other profiles.")
                    .font(.system(size: 10)).foregroundStyle(.white.opacity(0.52))
            }.padding(12).frame(maxWidth: .infinity, alignment: .leading).tunnelPanel()
            HStack(alignment: .top, spacing: 9) {
                Image(systemName: "network.badge.shield.half.filled").foregroundStyle(Color.orange.opacity(0.9))
                VStack(alignment: .leading, spacing: 3) {
                    Text("DNS uses your Mac’s settings").font(.system(size: 11, weight: .semibold))
                    Text("DNS servers in the VPN profile are not applied. Apps using macOS DNS may resolve names outside the VPN.")
                        .font(.system(size: 10)).foregroundStyle(.white.opacity(0.65))
                        .fixedSize(horizontal: false, vertical: true)
                }
            }.padding(12).frame(maxWidth: .infinity, alignment: .leading).tunnelPanel()
        }
        .sheet(item: $profileToRename) { profile in
            RenameProfileSheet(profileName: profile.name) { newName in
                model.renameProfile(profile, to: newName)
                profileToRename = nil
            } onCancel: {
                profileToRename = nil
            }
        }
        .confirmationDialog("Remove \(profileToDelete?.name ?? "VPN config")?", isPresented: Binding(
            get: { profileToDelete != nil }, set: { if !$0 { profileToDelete = nil } }
        ), titleVisibility: .visible) {
            Button("Remove VPN Config", role: .destructive) {
                if let profile = profileToDelete { model.deleteProfile(profile) }
                profileToDelete = nil
            }
            Button("Cancel", role: .cancel) { profileToDelete = nil }
        } message: {
            Text("This permanently removes the saved WireGuard config from this Mac. The active config can only be removed after disconnecting.")
        }
    }

    private func emptyState(icon: String, title: String, detail: String) -> some View {
        VStack(spacing: 9) {
            Image(systemName: icon).font(.system(size: 24)).foregroundStyle(Color.cyan.opacity(0.8))
            Text(LocalizedStringKey(title)).font(.system(size: 13, weight: .semibold))
            Text(LocalizedStringKey(detail)).font(.system(size: 10)).foregroundStyle(.white.opacity(0.48)).multilineTextAlignment(.center).frame(maxWidth: 380)
        }.frame(maxWidth: .infinity).padding(.vertical, 38).tunnelPanel()
    }
}
