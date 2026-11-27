import AppKit
import CryptoKit
import Darwin
import ServiceManagement
import SwiftUI
import UniformTypeIdentifiers

struct ProcessRow: View {
    let process: RunningProcess
    let isBusy: Bool
    let isConnected: Bool
    let isEngineInstalled: Bool
    let action: () -> Void
    @State private var confirmsRelaunch = false

    var body: some View {
        HStack(spacing: 12) {
            Image(nsImage: NSWorkspace.shared.icon(forFile: process.appPath))
                .resizable().frame(width: 34, height: 34).clipShape(RoundedRectangle(cornerRadius: 9))
            VStack(alignment: .leading, spacing: 3) {
                Text(process.name).font(.system(size: 12, weight: .semibold))
                Text(process.routingUnavailableReason == nil
                     ? "PID \(process.id) · \(process.routed ? (isConnected ? "In VPN" : "Tunnel off") : (process.selected ? "Selected for VPN" : "Normal connection"))"
                     : "PID \(process.id) · Not routable")
                    .font(.system(size: 10)).foregroundStyle(process.routed && isConnected ? .green : (process.selected ? .orange : .white.opacity(0.48)))
            }
            Spacer()
            Button(process.routingUnavailableReason == nil ? (process.selected ? "Turn off" : "Route app") : "Unavailable") {
                confirmsRelaunch = true
            }
                .buttonStyle(.bordered).controlSize(.small)
                .help(process.routingUnavailableReason ?? "Changing routing restarts the parent app")
                .disabled(isBusy || !isEngineInstalled || process.routingUnavailableReason != nil || (!isConnected && !process.selected))
        }
        .padding(.vertical, 4)
        .confirmationDialog("Change routing and relaunch?", isPresented: $confirmsRelaunch, titleVisibility: .visible) {
            Button("Continue") { action() }
            Button("Cancel", role: .cancel) { confirmsRelaunch = false }
        } message: {
            Text("The parent app will quit and reopen. Save your work before changing its route.")
        }
    }
}
