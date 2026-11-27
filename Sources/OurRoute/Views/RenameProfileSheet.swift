import AppKit
import CryptoKit
import Darwin
import ServiceManagement
import SwiftUI
import UniformTypeIdentifiers

struct RenameProfileSheet: View {
    let onSave: (String) -> Void
    let onCancel: () -> Void
    @State private var name: String
    @FocusState private var nameFocused: Bool

    init(profileName: String, onSave: @escaping (String) -> Void, onCancel: @escaping () -> Void) {
        self.onSave = onSave
        self.onCancel = onCancel
        _name = State(initialValue: profileName)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            VStack(alignment: .leading, spacing: 5) {
                Text("Rename profile").font(.system(size: 16, weight: .bold))
                Text("This changes the profile’s display name and local filename.")
                    .font(.system(size: 11)).foregroundStyle(.secondary)
            }
            TextField("Profile name", text: $name)
                .textFieldStyle(.roundedBorder).focused($nameFocused)
                .onSubmit(save)
            HStack {
                Spacer()
                Button("Cancel", action: onCancel).keyboardShortcut(.cancelAction)
                Button("Save", action: save).keyboardShortcut(.defaultAction).disabled(name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }
        }
        .padding(22).frame(width: 360)
        .onAppear { nameFocused = true }
    }

    private func save() { onSave(name) }
}
