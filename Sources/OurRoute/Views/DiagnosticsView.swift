import AppKit
import CryptoKit
import Darwin
import ServiceManagement
import SwiftUI
import UniformTypeIdentifiers

struct DiagnosticsView: View {
    @ObservedObject var model: VPNModel
    @State private var reportCopied = false

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            VStack(alignment: .leading, spacing: 6) {
                Text("Connection diagnostics").font(.system(size: 17, weight: .bold))
                Text("Review the latest local status. A tunnel and VPN group do not by themselves prove internet traffic is working.")
                    .font(.system(size: 11)).foregroundStyle(.white.opacity(0.55))
            }
            VStack(spacing: 0) {
                diagnosticRow("Engine", model.isEngineInstalled ? "Installed" : "Not installed")
                diagnosticRow("Tunnel", model.statusAvailable ? (model.isConnected ? "Running" : "Disconnected") : "Unavailable")
                diagnosticRow("Interface", model.statusAvailable ? (model.interfaceName ?? "None") : "Unavailable")
                diagnosticRow("Latest handshake", model.statusAvailable && model.isConnected ? (model.latestHandshake.map { $0.formatted(date: .abbreviated, time: .shortened) } ?? "None reported") : "Not available")
                diagnosticRow("Firewall (PF)", model.firewallStatus.capitalized)
                diagnosticRow("Firewall app groups", model.firewallGroupCount.map(String.init) ?? "Unavailable")
                diagnosticRow("Group process protection", model.groupProtectionUnknown ? "Unavailable" : "\(model.unprotectedGroupProcessCount) without verified rule")
                diagnosticRow("App routing", "\(model.apps.filter(\.isRouted).count) fully in group · \(model.apps.filter { $0.routedProcessCount > 0 && !$0.isRouted }.count) partial · \(model.blockedAppIDs.count) blocked")
                diagnosticRow("Last checked", model.lastStatusCheck.map { $0.formatted(date: .omitted, time: .standard) } ?? "Not checked")
            }.padding(14).tunnelPanel()

            HStack {
                Button {
                    model.refresh()
                    reportCopied = false
                } label: { Label("Refresh diagnostics", systemImage: "arrow.clockwise") }
                .buttonStyle(.bordered).disabled(model.isWorking)
                Button {
                    model.refresh()
                    NSPasteboard.general.clearContents()
                    NSPasteboard.general.setString(diagnosticReport, forType: .string)
                    reportCopied = true
                } label: { Label(reportCopied ? "Copied" : "Copy redacted report", systemImage: reportCopied ? "checkmark" : "doc.on.doc") }
                .buttonStyle(.bordered).disabled(model.isWorking)
            }
            Text("The report includes status and aggregate counts. It excludes profile and app names, addresses, keys, file paths and error messages.")
                .font(.system(size: 10)).foregroundStyle(.white.opacity(0.5))

            VStack(alignment: .leading, spacing: 10) {
                Text("Running apps").font(.system(size: 14, weight: .bold))
                let running = model.apps.filter(\.isRunning)
                if running.isEmpty {
                    Text("No running apps found.").font(.system(size: 11)).foregroundStyle(.white.opacity(0.5))
                } else {
                    ForEach(running) { app in
                        HStack {
                            Text(app.name).lineLimit(1)
                            Spacer()
                            Text("\(app.routedProcessCount)/\(app.observedProcessCount) observed processes in VPN group")
                                .foregroundStyle(app.isRouted ? Color.green : .white.opacity(0.5))
                        }.font(.system(size: 10))
                    }
                }
                Text("macOS may use separate system processes for some apps.")
                    .font(.system(size: 10)).foregroundStyle(.white.opacity(0.45))
            }.padding(15).tunnelPanel()
        }
    }

    private func diagnosticRow(_ title: String, _ value: String) -> some View {
        HStack(alignment: .top) {
            Text(title).foregroundStyle(.white.opacity(0.55))
            Spacer(minLength: 15)
            Text(value).multilineTextAlignment(.trailing).foregroundStyle(.white.opacity(0.9))
        }.font(.system(size: 11)).padding(.vertical, 6)
    }

    private var diagnosticReport: String {
        let interface: String
        if let value = model.interfaceName, value.hasPrefix("utun"), !value.dropFirst(4).isEmpty,
           value.dropFirst(4).allSatisfy(\.isNumber) { interface = value }
        else { interface = "unavailable" }
        let handshake = model.latestHandshake.map { ISO8601DateFormatter().string(from: $0) } ?? "unavailable"
        let version = ProcessInfo.processInfo.operatingSystemVersion
        return [
            "OurRoute diagnostics (redacted)",
            "macOS: \(version.majorVersion).\(version.minorVersion).\(version.patchVersion)",
            "Engine: \(model.isEngineInstalled ? "installed" : "not installed")",
            "Tunnel: \(model.statusAvailable ? (model.isConnected ? "running" : "disconnected") : "unavailable")",
            "Interface: \(interface)",
            "Latest handshake: \(handshake)",
            "Firewall: \(model.firewallStatus)",
            "Firewall groups: \(model.firewallGroupCount.map(String.init) ?? "unavailable")",
            "Selected apps: \(model.apps.filter(\.isSelected).count)",
            "Fully grouped apps: \(model.apps.filter(\.isRouted).count)",
            "Partially grouped apps: \(model.apps.filter { $0.routedProcessCount > 0 && !$0.isRouted }.count)",
            "Blocked apps: \(model.blockedAppIDs.count)",
            "Group process protection: \(model.groupProtectionUnknown ? "unavailable" : "\(model.unprotectedGroupProcessCount) without verified rule")",
            "Auto reconnect: \(model.autoReconnect ? "enabled" : "disabled")"
        ].joined(separator: "\n")
    }

}
