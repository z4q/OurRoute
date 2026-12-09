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
    var isPinned = false
    var pinAction: (() -> Void)? = nil
    var foregroundActivationCount: Int? = nil
    @State private var confirmation: RowConfirmation?

    private enum RowConfirmation: Equatable {
        case route, launch
        var title: String {
            switch self {
            case .route: NSLocalizedString("Change routing and relaunch?", comment: "Confirmation dialog title")
            case .launch: NSLocalizedString("Relaunch this app?", comment: "Confirmation dialog title")
            }
        }
    }

    private var status: (String, Color) {
        if app.routingUnavailableReason != nil { return (NSLocalizedString("Unavailable · WebKit system traffic", comment: "App routing status"), .orange) }
        if app.isSelected && !isConnected { return (NSLocalizedString("Selected · tunnel disconnected", comment: "App routing status"), .orange) }
        if app.routedProcessCount > 0 && !app.isRouted {
            return (String.localizedStringWithFormat(NSLocalizedString("%1$d/%2$d processes in VPN group · relaunch needed", comment: "App routing status"), app.routedProcessCount, app.observedProcessCount), .orange)
        }
        if app.isSelected && app.isRouted {
            return (String.localizedStringWithFormat(NSLocalizedString("%1$d/%2$d observed processes in VPN group", comment: "App routing status"), app.routedProcessCount, app.observedProcessCount), .green)
        }
        if app.isSelected && app.isRunning { return (NSLocalizedString("Running outside VPN group · relaunch needed", comment: "App routing status"), .orange) }
        if app.isSelected { return (NSLocalizedString("Ready · launches in VPN group", comment: "App routing status"), .cyan) }
        if app.isRunning { return (NSLocalizedString("Running outside VPN", comment: "App routing status"), .white.opacity(0.48)) }
        return (NSLocalizedString("Not running", comment: "App routing status"), .white.opacity(0.48))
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
                Text(foregroundActivationCount.map { "\(status.0) · \(String.localizedStringWithFormat(NSLocalizedString("Foreground activations: %d", comment: "App foreground activation count"), $0))" } ?? status.0)
                    .font(.system(size: 10)).foregroundStyle(status.1)
            }
            Spacer()
            if let pinAction {
                Button(action: pinAction) {
                    Image(systemName: isPinned ? "pin.fill" : "pin")
                        .font(.system(size: 11))
                        .foregroundStyle(isPinned ? Color.cyan : .white.opacity(0.45))
                        .frame(width: 24, height: 24).contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .help(isPinned ? "Unpin \(app.name)" : "Pin \(app.name) to the top")
                .accessibilityLabel(isPinned ? "Unpin \(app.name)" : "Pin \(app.name) to the top")
            }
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
