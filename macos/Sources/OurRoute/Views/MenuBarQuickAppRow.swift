import AppKit
import CryptoKit
import Darwin
import ServiceManagement
import SwiftUI
import UniformTypeIdentifiers

struct MenuBarQuickAppRow: View {
    let app: RoutedApp
    let rank: Int
    @ObservedObject var model: VPNModel
    @State private var confirmsRelaunch = false
    @State private var confirmsLaunch = false
    @State private var showsStatusHelp = false

    private var routeStatus: (String, Color) {
        if app.routingUnavailableReason != nil { return (NSLocalizedString("Unavailable", comment: "Quick routing status"), .orange) }
        if model.blockedAppIDs.contains(app.id) { return (NSLocalizedString("Blocked by kill switch", comment: "Quick routing status"), .orange) }
        if app.isSelected && !model.isConnected { return (NSLocalizedString("Tunnel off", comment: "Quick routing status"), .orange) }
        if app.routedProcessCount > 0 && !app.isRouted { return (NSLocalizedString("Partly in VPN group", comment: "Quick routing status"), .orange) }
        if app.isSelected && app.isRouted { return (NSLocalizedString("In VPN", comment: "Quick routing status"), .green) }
        if app.isSelected && app.isRunning { return (NSLocalizedString("Relaunch needed", comment: "Quick routing status"), .orange) }
        if app.isSelected { return (NSLocalizedString("Selected", comment: "Quick routing status"), .cyan) }
        return (NSLocalizedString("Normal", comment: "Quick routing status"), .white.opacity(0.42))
    }

    var body: some View {
        HStack(spacing: 9) {
            Text("\(rank)")
                .font(.system(size: 9, weight: .bold, design: .rounded))
                .foregroundStyle(.white.opacity(0.4)).frame(width: 15, alignment: .trailing)
            Image(nsImage: NSWorkspace.shared.icon(forFile: app.id))
                .resizable().frame(width: 25, height: 25).clipShape(RoundedRectangle(cornerRadius: 6))
            VStack(alignment: .leading, spacing: 2) {
                Text(app.name).font(.system(size: 10, weight: .semibold)).lineLimit(1)
                Text("\(app.isRunning ? "Running · " : "")\(model.foregroundOpenCount(for: app.id)) foreground activations")
                    .font(.system(size: 9, weight: .medium)).foregroundStyle(.white.opacity(0.48))
                if model.blockedAppIDs.contains(app.id) || (app.isSelected && app.isRunning && !app.isRouted && model.isConnected) {
                    Button { showsStatusHelp = true } label: {
                        HStack(spacing: 3) {
                            Text(routeStatus.0)
                            Image(systemName: "info.circle")
                        }.font(.system(size: 9, weight: .medium)).foregroundStyle(routeStatus.1)
                    }.buttonStyle(.plain)
                } else {
                    Text(routeStatus.0).font(.system(size: 9, weight: .medium)).foregroundStyle(routeStatus.1)
                }
            }
            Spacer(minLength: 4)
            if app.isSelected {
                Button {
                    if app.isRunning { confirmsLaunch = true }
                    else { model.launch(app) }
                } label: {
                    Image(systemName: app.isRunning ? "arrow.clockwise.circle" : "play.circle")
                        .font(.system(size: 14)).foregroundStyle(.white.opacity(0.7))
                        .frame(width: 25, height: 28).contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .disabled(model.isWorking || !model.isEngineInstalled || !model.isConnected || !model.statusAvailable || app.routingUnavailableReason != nil)
                .help(app.isRunning ? "Relaunch \(app.name) through the VPN" : "Launch \(app.name) through the VPN")
                .accessibilityLabel(app.isRunning ? "Relaunch \(app.name)" : "Launch \(app.name)")
            }
            Button { model.togglePin(app.id) } label: {
                Image(systemName: model.pinnedApps.contains(app.id) ? "pin.fill" : "pin")
                    .font(.system(size: 11))
                    .foregroundStyle(model.pinnedApps.contains(app.id) ? Color.cyan : .white.opacity(0.4))
                    .frame(width: 25, height: 28).contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .help(model.pinnedApps.contains(app.id) ? "Unpin \(app.name)" : "Pin \(app.name)")
            .accessibilityLabel(model.pinnedApps.contains(app.id) ? "Unpin \(app.name)" : "Pin \(app.name)")
            Toggle("Route \(app.name) through VPN", isOn: Binding(
                get: { app.isSelected },
                set: { _ in
                    if app.isRunning { confirmsRelaunch = true }
                    else { model.toggle(app) }
                }
            ))
            .labelsHidden().toggleStyle(.switch).scaleEffect(0.72, anchor: .trailing)
            .help(app.routingUnavailableReason ?? (app.isRunning ? "Changing this will quit and reopen the app" : "Route this app through the VPN"))
            .disabled(model.isWorking || !model.isEngineInstalled || app.routingUnavailableReason != nil || (!model.isConnected && !app.isSelected))
        }
        .padding(.horizontal, 8).padding(.vertical, 6)
        .contentShape(Rectangle())
        .confirmationDialog("Change routing and relaunch?", isPresented: $confirmsRelaunch, titleVisibility: .visible) {
            Button("Continue") { model.toggle(app) }
            Button("Cancel", role: .cancel) { confirmsRelaunch = false }
        } message: {
            Text("\(app.name) will quit and reopen with its new network routing. Save your work first.")
        }
        .confirmationDialog("Relaunch \(app.name)?", isPresented: $confirmsLaunch, titleVisibility: .visible) {
            Button("Relaunch") { model.launch(app) }
            Button("Cancel", role: .cancel) { }
        } message: {
            Text("The app will quit and reopen through the VPN. Save your work first.")
        }
        .alert(model.blockedAppIDs.contains(app.id) ? "Blocked by kill switch" : "Relaunch needed", isPresented: $showsStatusHelp) {
            if model.blockedAppIDs.contains(app.id) {
                Button("Connect VPN") { model.connect() }
                    .disabled(model.isWorking || model.activeProfile == nil)
            } else {
                Button("Relaunch app") { confirmsLaunch = true }
                    .disabled(model.isWorking || !model.isConnected)
            }
            Button("Close", role: .cancel) { }
        } message: {
            if model.blockedAppIDs.contains(app.id) {
                Text("This running app is in a protected routing group while the VPN is off. Connect the VPN, or turn off routing and relaunch the app to use your normal connection.")
            } else {
                Text("This app was already open when routing was selected. Save your work, then relaunch it to apply VPN routing.")
            }
        }
    }
}
