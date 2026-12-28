import SwiftUI
import UniformTypeIdentifiers
import AVFoundation
import VisionKit
import SesleCore

@MainActor
struct TransferView: View {
    @EnvironmentObject private var s: Studio
    @Environment(\.scenePhase) private var scene
    private enum Page { case home, select, code, unlock, review }
    @State private var page = Page.home
    @State private var picking = false
    @State private var scanning = false
    @State private var working = false
    @State private var errorText: String?
    @State private var parts = Set<SharePart>()
    @State private var includeSettings = false
    @State private var includeKeys = false
    @State private var replace = false
    @State private var incoming: LibraryShare?
    @State private var before = LibrarySnapshot()
    @State private var merged = LibrarySnapshot()
    @State private var saved = Set<String>()
    @State private var services: [String] = []
    @State private var code = ""
    @State private var codeSize = 4
    @State private var file: Data?
    @State private var recent = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                if working { ProgressView(s.t("Preparing…")) }
                if let errorText { Text(errorText).foregroundStyle(Color.ember) }
                switch page {
                case .home: home
                case .select: selection
                case .code: display
                case .unlock: unlock
                case .review: if let incoming { review(incoming) }
                }
                if page != .home {
                    Button(s.t(page == .code ? "Done" : "Cancel")) { reset() }
                        .buttonStyle(ActionStyle(prominent: false))
                }
            }.panel().padding().frame(maxWidth: 600).frame(maxWidth: .infinity)
        }
        .disabled(working || s.busy || s.blocked)
        .scrollDismissesKeyboard(.interactively)
        .background(Color.canvas)
        .navigationTitle(s.t("Device transfer"))
        .navigationBarTitleDisplayMode(.inline)
        .fileImporter(isPresented: $picking, allowedContentTypes: [.data]) { result in
            if case .success(let url) = result { read(url) }
        }
        .sheet(isPresented: $scanning) {
            NavigationStack {
                TransferScanner { value in
                    scanning = false
                    if let value { code = value; decode() }
                }.toolbar { Button(s.t("Cancel")) { scanning = false } }
            }
        }
        .onAppear {
            recent = RecentCode.read() != nil
            if let url = s.incomingCopy { s.incomingCopy = nil; read(url) }
        }
        .onChange(of: scene) { _, phase in
            if phase == .active { recent = RecentCode.read() != nil }
        }
    }

    private func reset() {
        page = .home
        file = nil
        code = ""
        incoming = nil
        errorText = nil
        parts.removeAll()
        includeSettings = false
        includeKeys = false
        replace = false
        recent = RecentCode.read() != nil
    }

    @ViewBuilder private var home: some View {
        Text(s.t("Send or receive a one-time copy of notes, dictionary entries, snippets, settings or API keys."))
        Button(s.t("Share a copy")) {
            do {
                let keys = try Vault.transferKeys(s.prefs)
                services = names(keys)
                page = .select
            } catch { failed() }
        }.buttonStyle(ActionStyle())
        Button(s.t("Import a shared copy")) { picking = true }.buttonStyle(ActionStyle(prominent: false))
        if recent {
            Button(s.t("Show last transfer code")) {
                if let last = RecentCode.read() { code = last; page = .code }
                else { recent = false }
            }.buttonStyle(ActionStyle(prominent: false))
        }
    }

    private func option(_ part: SharePart, _ label: String, _ count: Int) -> some View {
        Toggle(s.t(label) + " · " + String(count), isOn: Binding(get: { parts.contains(part) }, set: { on in
            if on { parts.insert(part) } else { parts.remove(part) }
        })).disabled(count == 0)
    }

    @ViewBuilder private var selection: some View {
        Text(s.t("Choose what to copy to another device. History stays here."))
        option(.notes, "Notes", s.data.library.notes.count)
        option(.dictionary, "Dictionary", s.data.library.phrases.filter { !$0.snippet }.count)
        option(.snippets, "Snippets", s.data.library.phrases.filter(\.snippet).count)
        Toggle(s.t("Models, language and writing styles"), isOn: $includeSettings)
        if !services.isEmpty {
            Toggle(s.t("All saved API keys"), isOn: $includeKeys)
            Text(services.joined(separator: " · ")).font(.footnote).foregroundStyle(.secondary)
        }
        Text(includeKeys ? s.t("Keys allow spending. A 20-character code protects this copy. Only send it to your own device.")
             : s.t("A 4-digit code offers limited protection. Use a trusted channel."))
            .font(.footnote).foregroundStyle(Color.ember)
        Button(s.t("Get transfer code")) { prepare() }.buttonStyle(ActionStyle())
            .disabled(parts.isEmpty && !includeSettings && !includeKeys)
    }

    private func prepare() {
        run {
            let copy = try LibraryShare(s.data.library, parts: parts,
                settings: includeSettings ? TransferSettings(s.prefs) : nil,
                credentials: includeKeys ? Vault.transferKeys(s.prefs) : [])
            let result = try await Task.detached(priority: .userInitiated) { try copy.seal() }.value
            try RecentCode.remember(result.1)
            file = result.0
            code = result.1
            page = .code
        }
    }

    @ViewBuilder private var display: some View {
        Text(s.t("Transfer code")).font(.headline)
        if scene == .active { TransferQR(code: code) }
        Text(s.t("Open the file in Sesle on your other device. Scan this QR or enter the code. Keep the code separate."))
        Text(s.t("Sesle can show this code again for 15 minutes or until you create another copy. The file does not expire."))
            .font(.footnote).foregroundStyle(.secondary)
        if let file {
            ShareLink(item: TransferFile(data: file), preview: SharePreview("Sesle.seslecopy")) {
                Label(s.t("Share a copy"), systemImage: "square.and.arrow.up")
            }.buttonStyle(ActionStyle())
        } else {
            Button(s.t("Forget code")) {
                do { try Vault.remove(RecentCode.account); reset() } catch { failed() }
            }.buttonStyle(ActionStyle(prominent: false))
        }
    }

    private func read(_ url: URL) {
        run {
            let data = try await Task.detached(priority: .userInitiated) { try SyncFiles.readCopy(url) }.value
            codeSize = try LibraryShare.codeLength(data)
            file = data
            code = ""
            page = .unlock
        }
    }

    @ViewBuilder private var unlock: some View {
        Text(s.t("Scan the QR on the sending device or enter the code below."))
        if DataScannerViewController.isSupported {
            Button(s.t("Scan QR code")) {
                Task {
                    if await AVCaptureDevice.requestAccess(for: .video), DataScannerViewController.isAvailable {
                        scanning = true
                    }
                }
            }.buttonStyle(ActionStyle())
        }
        SecureField(s.t("Transfer code"), text: $code)
            .keyboardType(codeSize == 4 ? .numberPad : .asciiCapable)
            .textInputAutocapitalization(.characters).autocorrectionDisabled().textContentType(.oneTimeCode).textFieldStyle(.roundedBorder)
            .onChange(of: code) { _, value in
                code = String(value.uppercased().filter { $0.isASCII && ($0.isNumber || (codeSize == 20 && $0.isLetter)) }.prefix(codeSize))
            }
        Button(s.t("Review copy")) { decode() }.buttonStyle(ActionStyle()).disabled(code.count != codeSize || !LibraryShare.validCode(code))
    }

    private func decode() {
        guard let data = file else { return }
        let pass = code
        code = ""
        run {
            let local = s.data.library
            let copy: LibraryShare
            do { copy = try await Task.detached(priority: .userInitiated) { try LibraryShare.open(data, code: pass) }.value }
            catch { errorText = s.t("Check the code and file, then try again."); return }
            merged = try copy.adding(to: local)
            saved = Set(try copy.credentials.filter { try Vault.hasTransferKey($0.account) }.map(\.account))
            before = local
            incoming = copy
            file = nil
            page = .review
        }
    }

    private func names(_ keys: [TransferKey]) -> [String] {
        Array(Set(keys.compactMap { $0.host ?? $0.service?.title })).sorted()
    }

    private func keyGroup(_ keys: [TransferKey], _ label: String, _ selection: Binding<Bool>) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Toggle(s.t(label), isOn: selection)
            Text(names(keys).joined(separator: " · ")).font(.footnote).foregroundStyle(.secondary)
        }
    }

    @ViewBuilder private func review(_ copy: LibraryShare) -> some View {
        let fresh = copy.credentials.filter { !saved.contains($0.account) }
        let existing = copy.credentials.filter { saved.contains($0.account) }
        let additions = merged.phrases.filter { !before.phrases.contains($0) }
        let count = merged.notes.count - before.notes.count
        let hasItems = count > 0 || !additions.isEmpty
        Text(s.t("Review copy")).font(.headline)
        Text(s.t("Import only trusted files. Notes and entries are added. Keys missing from this file stay on the device."))
        if hasItems {
            Text(s.t("Notes") + " · " + String(count))
            Text(s.t("Dictionary") + " · " + String(additions.filter { !$0.snippet }.count))
            Text(s.t("Snippets") + " · " + String(additions.filter(\.snippet).count))
        }
        if let settings = copy.settings, let next = try? settings.applying(to: s.prefs) {
            Toggle(s.t("Replace my model and writing settings"), isOn: $includeSettings)
            Text(next.model.title + " · " + (next.language.isEmpty ? s.t("Auto") : next.language.uppercased()))
            ForEach(WritingTask.allCases, id: \.self) { task in
                if !next.followsSpeech(task) {
                    Text(s.t(task.label) + " · " + next.route(task).title).font(.footnote)
                }
            }
        }
        if !fresh.isEmpty { keyGroup(fresh, "Add new keys", $includeKeys) }
        if !existing.isEmpty { keyGroup(existing, "Replace existing keys", $replace) }
        if copy.credentials.contains(where: { $0.host != nil }) {
            Text(s.t("Verify the Worker in API keys before use.")).font(.footnote)
        }
        if !hasItems && copy.settings == nil && copy.credentials.isEmpty {
            Text(s.t("All items are already on this device."))
        } else {
            Button(s.t("Import selection")) {
                do {
                    guard before == s.data.library else { throw LibraryError.changedFile }
                    let keys = (includeKeys ? fresh : []) + (replace ? existing : [])
                    try s.applyTransfer(library: merged, settings: includeSettings ? copy.settings : nil,
                                        keys: keys, replace: replace ? saved : [])
                    reset()
                    s.flash(s.t("Import complete"))
                } catch { failed() }
            }.buttonStyle(ActionStyle()).disabled(!hasItems && !includeSettings && !includeKeys && !replace)
        }
    }

    private func failed() {
        errorText = s.t("Could not transfer this copy. Check the format and look for conflicting entries.")
    }
    private func run(_ body: @escaping @MainActor () async throws -> Void) {
        guard !working else { return }
        working = true
        errorText = nil
        Task {
            defer { working = false }
            do { try await body() } catch { failed() }
        }
    }
}
