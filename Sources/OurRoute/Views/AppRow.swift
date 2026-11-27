import AppKit
import CryptoKit
import Darwin
import ServiceManagement
import SwiftUI
import UniformTypeIdentifiers

struct AppRow: View {
    let app: RoutedApp
    let isBusy: Bool
    let isConnected: Bool
    let isEngineInstalled: Bool
    let action: () -> Void
    let launchAction: () -> Void
    @State private var confirmation: RowConfirmation?

    private enum RowConfirmation: Equatable {
        case route, launch
        var title: String { self == .route ? "Change routing and relaunch?" : "Relaunch this app?" }
    }

    private var status: (String, Color) {
        if app.routingUnavailableReason != nil { return ("Unavailable · WebKit system traffic", .orange) }
        if app.isSelected && !isConnected { return ("Selected · tunnel disconnected", .orange) }
        if app.routedProcessCount > 0 && !app.isRouted { return ("\(app.routedProcessCount)/\(app.observedProcessCount) processes in VPN group · relaunch needed", .orange) }
        if app.isSelected && app.isRouted { return ("\(app.routedProcessCount)/\(app.observedProcessCount) observed processes in VPN group", .green) }
        if app.isSelected && app.isRunning { return ("Running outside VPN group · relaunch needed", .orange) }
        if app.isSelected { return ("Ready · launches in VPN group", .cyan) }
        return (app.isRunning ? "Running outside VPN" : "Not running", .white.opacity(0.48))
    }

    private var confirmationPresented: Binding<Bool> {
        Binding(get: { confirmation != nil }, set: { if !$0 { confirmation = nil } })
    }

    var body: some View {
        HStack(spacing: 12) {
            Image(nsImage: NSWorkspace.shared.icon(forFile: app.id))
                .resizable().frame(width: 34, height: 34).clipShape(RoundedRectangle(cornerRadius: 9))
            VStack(alignment: .leading, spacing: 3) {
                Text(app.name).font(.system(size: 12, weight: .semibold))
                Text(status.0).font(.system(size: 10)).foregroundStyle(status.1)
            }
            Spacer()
            Button(app.isRunning ? "Relaunch" : "Launch") { request(.launch) }
                .buttonStyle(.bordered).controlSize(.small)
                .help(app.isSelected ? "Launch this app in the VPN routing group" : "Launch this app outside the VPN")
                .disabled(isBusy || (app.isSelected && !isEngineInstalled) || app.routingUnavailableReason != nil || (app.isSelected && !isConnected))
            Toggle("VPN routing", isOn: Binding(get: { app.isSelected }, set: { _ in request(.route) }))
                .labelsHidden().toggleStyle(.switch).scaleEffect(0.82, anchor: .trailing)
                .help(app.routingUnavailableReason ?? (app.isRunning ? "Changing this setting will quit and reopen the app" : "Route this app through the VPN"))
                .disabled(isBusy || !isEngineInstalled || app.routingUnavailableReason != nil || (!isConnected && !app.isSelected))
        }
        .padding(.horizontal, 10).padding(.vertical, 9)
        .contentShape(Rectangle())
        .confirmationDialog(confirmation?.title ?? "Relaunch this app?", isPresented: confirmationPresented, titleVisibility: .visible) {
            Button("Continue") {
                switch confirmation {
                case .route: action()
                case .launch: launchAction()
                case nil: break
                }
                confirmation = nil
            }
            Button("Cancel", role: .cancel) { confirmation = nil }
        } message: {
            Text("\(app.name) will quit and reopen with its new network routing. Save your work first.")
        }
    }

    private func request(_ requested: RowConfirmation) {
        if app.isRunning { confirmation = requested }
        else if requested == .route { action() }
        else { launchAction() }
    }
}
