import AppKit
import CryptoKit
import Darwin
import ServiceManagement
import SwiftUI
import UniformTypeIdentifiers

@main
struct OurRouteApp: App {
    @StateObject private var model = VPNModel()

    var body: some Scene {
        Window("OurRoute", id: "dashboard") {
            DashboardView(model: model)
                .frame(minWidth: 860, minHeight: 620)
        }
        .defaultSize(width: 1040, height: 720)

        MenuBarExtra {
            MenuBarView(model: model)
        } label: {
            Image(systemName: model.isConnected ? "shield.lefthalf.filled" : "shield")
                .symbolRenderingMode(.palette)
                .foregroundStyle(model.isConnected ? .green : .secondary)
        }
        .menuBarExtraStyle(.window)
    }
}
