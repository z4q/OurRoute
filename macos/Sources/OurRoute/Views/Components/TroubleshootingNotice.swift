import AppKit
import CryptoKit
import Darwin
import ServiceManagement
import SwiftUI
import UniformTypeIdentifiers

struct TroubleshootingNotice: View {
    let details: String
    var setupBlockers: [String] = []
    var onDismiss: (() -> Void)? = nil
    @State private var expanded = false

    private var guidance: String {
        let text = details.lowercased()
        if text.contains("quit all apps using vpn routing") {
            return NSLocalizedString("Close apps still using VPN routing, including their background processes, then try setup again.", comment: "Setup troubleshooting guidance")
        }
        if text.contains("user canceled") || text.contains("user cancelled") || text.contains("(-128)") {
            return NSLocalizedString("Administrator approval was cancelled. Try setup again when you’re ready.", comment: "Setup troubleshooting guidance")
        }
        if text.contains("nohandshake") || text.contains("did not answer") {
            return NSLocalizedString("The VPN server didn’t respond. Check your internet connection and profile, then try again.", comment: "VPN troubleshooting guidance")
        }
        if text.contains("noprofile") || text.contains("badprofile") {
            return NSLocalizedString("The selected VPN profile is missing or unreadable. Import it again and reconnect.", comment: "VPN troubleshooting guidance")
        }
        if text.contains("badconfig") {
            return NSLocalizedString("The VPN configuration couldn’t be read. Check the config with your VPN provider and import it again.", comment: "VPN troubleshooting guidance")
        }
        if text.contains("busy:") {
            return NSLocalizedString("Another VPN operation is still running. Wait a moment and try again.", comment: "VPN troubleshooting guidance")
        }
        if text.contains("password") || text.contains("not allowed to execute") || text.contains("sudo:") {
            return NSLocalizedString("The VPN engine needs permission. Open the dashboard and set up the engine again.", comment: "Setup troubleshooting guidance")
        }
        if text.contains("some selected apps did not launch") {
            return NSLocalizedString("The VPN connected, but some apps couldn’t be relaunched. Check Details and try launching them again.", comment: "App launch troubleshooting guidance")
        }
        if !details.contains("\n") && details.count < 140 && !details.contains(":") { return details }
        return NSLocalizedString("The action couldn’t be completed. Try again, then check Details for the reason.", comment: "Generic troubleshooting guidance")
    }

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            Image(systemName: "exclamationmark.triangle.fill")
                .font(.system(size: 14, weight: .semibold)).foregroundStyle(.orange)
                .frame(width: 32, height: 32).background(Color.orange.opacity(0.12), in: RoundedRectangle(cornerRadius: 9))
            VStack(alignment: .leading, spacing: 5) {
                Text("Action needs attention").font(.system(size: 12, weight: .semibold)).foregroundStyle(.white)
                Text(guidance).font(.system(size: 11)).foregroundStyle(.white.opacity(0.72))
                    .fixedSize(horizontal: false, vertical: true)
                if details.lowercased().contains("quit all apps using vpn routing"), !setupBlockers.isEmpty {
                    Text("Still running: " + setupBlockers.joined(separator: ", "))
                        .font(.system(size: 11, weight: .medium)).foregroundStyle(.white.opacity(0.85))
                        .textSelection(.enabled).fixedSize(horizontal: false, vertical: true)
                    Text("Quit these in Activity Monitor, then try setup again.")
                        .font(.system(size: 11)).foregroundStyle(.white.opacity(0.72))
                        .fixedSize(horizontal: false, vertical: true)
                }
                DisclosureGroup("Technical details", isExpanded: $expanded) {
                    Text(details).font(.system(size: 10, design: .monospaced))
                        .foregroundStyle(.white.opacity(0.75)).textSelection(.enabled)
                        .frame(maxWidth: .infinity, alignment: .leading).padding(.top, 5)
                }
                .font(.system(size: 10, weight: .semibold)).foregroundStyle(.white.opacity(0.65))
            }
            Spacer(minLength: 0)
            if let onDismiss {
                Button(action: onDismiss) { Image(systemName: "xmark").font(.system(size: 10, weight: .semibold)).frame(width: 24, height: 24).contentShape(Rectangle()) }
                    .buttonStyle(.plain).foregroundStyle(.white.opacity(0.55)).help("Dismiss error")
            }
        }
        .padding(14).frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.orange.opacity(0.08), in: RoundedRectangle(cornerRadius: 13))
        .overlay(RoundedRectangle(cornerRadius: 13).stroke(Color.orange.opacity(0.2)))
    }
}
