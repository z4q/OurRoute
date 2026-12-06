import AppKit
import CryptoKit
import Darwin
import ServiceManagement
import SwiftUI
import UniformTypeIdentifiers

struct PrimaryTunnelButton: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label.font(.system(size: 11, weight: .bold))
            .foregroundStyle(.white).padding(.horizontal, 16).frame(height: 36)
            .background(LinearGradient(colors: [Color(red: 0.27, green: 0.49, blue: 1), Color(red: 0.18, green: 0.34, blue: 0.91)], startPoint: .topLeading, endPoint: .bottomTrailing), in: RoundedRectangle(cornerRadius: 10))
            .overlay(RoundedRectangle(cornerRadius: 10).stroke(.white.opacity(0.17)))
            .opacity(configuration.isPressed ? 0.82 : 1)
            .scaleEffect(configuration.isPressed ? 0.98 : 1)
    }
}

struct DisconnectTunnelButton: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label.font(.system(size: 11, weight: .semibold))
            .foregroundStyle(Color(red: 1, green: 0.76, blue: 0.76))
            .padding(.horizontal, 16).frame(height: 38)
            .background(Color(red: 0.31, green: 0.105, blue: 0.13), in: RoundedRectangle(cornerRadius: 11))
            .overlay(RoundedRectangle(cornerRadius: 11).stroke(Color.red.opacity(0.32), lineWidth: 1))
            .opacity(configuration.isPressed ? 0.78 : 1)
            .scaleEffect(configuration.isPressed ? 0.985 : 1)
    }
}

struct TunnelActionLabel: View {
    let title: String
    let icon: String
    let isWorking: Bool
    let workingTitle: String
    var fillsWidth = false

    var body: some View {
        HStack(spacing: 8) {
            if isWorking {
                ProgressView().controlSize(.small).tint(.white)
            } else {
                Image(systemName: icon)
            }
            Text(LocalizedStringKey(isWorking ? workingTitle : title))
                .lineLimit(1)
        }
        .frame(maxWidth: fillsWidth ? .infinity : nil)
        .contentTransition(.opacity)
    }
}

extension View {
    func tunnelPanel() -> some View {
        background(Color(red: 0.075, green: 0.09, blue: 0.135), in: RoundedRectangle(cornerRadius: 15))
            .overlay(RoundedRectangle(cornerRadius: 15).stroke(.white.opacity(0.075), lineWidth: 1))
    }
}
