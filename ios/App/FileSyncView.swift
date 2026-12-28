import SwiftUI
import UniformTypeIdentifiers
import SesleCore

private struct SyncExport: FileDocument {
    static let readableContentTypes: [UTType] = [.data]
    let data: Data

    init(data: Data) { self.data = data }
    init(configuration: ReadConfiguration) throws {
        guard let data = configuration.file.regularFileContents else { throw LibraryError.invalidData }
        self.data = data
    }
    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper {
        FileWrapper(regularFileWithContents: data)
    }
}

private let syncAccount = "library.sync"

@MainActor
struct FileSyncView: View {
    @EnvironmentObject var s: Studio
    @State private var creating = false
    @State private var password = ""
    @State private var confirmation = ""
    @State private var exporting = false
    @State private var importing = false
    @State private var disconnecting = false
    @State private var export: SyncExport?
    @State private var exportBase = LibrarySnapshot()
    @State private var problem: String?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                Label(s.t("Encrypted library"), systemImage: "lock.doc.fill")
                    .font(.title2.bold()).foregroundStyle(Color.fern)
                Text(s.t("Sync saved notes, dictionary entries and snippets through one file in Files. Recordings, history, meetings and API keys stay out of this file."))
                    .foregroundStyle(.secondary)
                if let link = s.data.link { linked(link) } else { setup }
                if s.syncing {
                    ProgressView(s.t("Syncing…")).frame(maxWidth: .infinity)
                }
                if let problem {
                    Label(problem, systemImage: "exclamationmark.triangle.fill")
                        .foregroundStyle(Color.ember).accessibilityElement(children: .combine)
                }
                Text(s.t("Sync one device at a time. Wait for the file to upload before syncing on the next device. Keep a separate backup."))
                    .font(.footnote).foregroundStyle(.secondary)
            }
            .disabled(s.busy || s.blocked)
            .foregroundStyle(Color.pen).padding(20)
            .frame(maxWidth: 640).frame(maxWidth: .infinity)
        }
        .scrollDismissesKeyboard(.interactively)
        .background(Color.canvas.ignoresSafeArea())
        .navigationTitle(s.t("File sync"))
        .navigationBarTitleDisplayMode(.inline)
        .fileImporter(isPresented: $importing, allowedContentTypes: [.data]) { result in
            chosen(result, isExport: false)
        }
        .fileExporter(isPresented: $exporting, document: export, contentType: .data,
                      defaultFilename: "Sesle.sesle") { result in
            chosen(result, isExport: true)
        }
        .confirmationDialog(s.t("Disconnect this file?"), isPresented: $disconnecting, titleVisibility: .visible) {
            Button(s.t("Disconnect"), role: .destructive) { disconnect() }
            Button(s.t("Cancel"), role: .cancel) {}
        } message: {
            Text(s.t("This removes the saved passphrase and sync history from this device. Your library and the file are kept."))
        }
    }

    private var setup: some View {
        VStack(alignment: .leading, spacing: 14) {
            Picker(s.t("File action"), selection: $creating) {
                Text(s.t("Open existing")).tag(false)
                Text(s.t("Create new")).tag(true)
            }
            .pickerStyle(.segmented)
            .onChange(of: creating) { _, _ in
                password = ""
                confirmation = ""
                problem = nil
                export = nil
            }
            Text(creating
                ? s.t("Choose a new filename. Save your passphrase somewhere safe. Sesle cannot recover it.")
                : s.t("Choose the same file used on your other device. Opening it merges both libraries and saves changes to the file."))
                .font(.subheadline).foregroundStyle(.secondary)
            SecureField(s.t("Passphrase"), text: $password)
                .textContentType(creating ? .newPassword : .password).textFieldStyle(.roundedBorder)
            if creating {
                SecureField(s.t("Repeat passphrase"), text: $confirmation)
                    .textContentType(.newPassword).textFieldStyle(.roundedBorder)
                if !confirmation.isEmpty && !matches {
                    Text(s.t("The passphrases differ.")).font(.footnote).foregroundStyle(Color.ember)
                }
            }
            Text(s.t("Use at least 12 characters. The passphrase is saved in this device’s Keychain."))
                .font(.footnote).foregroundStyle(.secondary)
            Button {
                problem = nil
                if creating { prepareExport() } else { importing = true }
            } label: {
                Label(creating ? s.t("Save encrypted file") : s.t("Choose file and sync"),
                      systemImage: creating ? "square.and.arrow.up" : "folder")
            }
            .buttonStyle(ActionStyle())
            .disabled(password.trimmingCharacters(in: .whitespacesAndNewlines).utf16.count < 12 ||
                      (creating && !matches))
        }.panel()
    }

    private var matches: Bool { password.utf8.elementsEqual(confirmation.utf8) }

    private func linked(_ link: LinkedFile) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            Label(s.t("Connected"), systemImage: "checkmark.circle.fill").font(.headline)
            LabeledContent(s.t("Last sync")) { Text(link.date, format: .dateTime.month().day().hour().minute()) }
            LabeledContent(s.t("Notes"), value: link.base.notes.count, format: .number)
            LabeledContent(s.t("Dictionary"), value: link.base.phrases.filter { !$0.snippet }.count, format: .number)
            LabeledContent(s.t("Snippets"), value: link.base.phrases.filter(\.snippet).count, format: .number)
            if link.pending != nil {
                Text(s.t("The last sync did not finish. Retry before editing on another device."))
                    .font(.footnote).foregroundStyle(Color.ember)
            }
            Button { transfer(existing: link) } label: {
                Label(s.t("Sync now"), systemImage: "arrow.triangle.2.circlepath")
            }.buttonStyle(ActionStyle())
            Button(s.t("Disconnect"), role: .destructive) { disconnecting = true }
                .frame(maxWidth: .infinity, minHeight: 44)
        }.panel()
    }

    private func run(_ operation: @escaping @MainActor () async throws -> Void) {
        guard !s.busy, !s.blocked else { return }
        s.syncing = true
        problem = nil
        Task {
            defer { s.syncing = false }
            do { try await operation() }
            catch let error as LibraryError { problem = s.t(error.localizedDescription) }
            catch { problem = s.t("Could not sync. Unlock your device and check file access in Files.") }
        }
    }

    private func prepareExport() {
        let local = s.data.library, secret = password
        run {
            let result = try await Task.detached(priority: .userInitiated) {
                try SyncFiles.create(local: local, password: secret)
            }.value
            guard s.data.library == local, s.data.link == nil else { throw LibraryError.changedFile }
            export = SyncExport(data: result.data)
            exportBase = result.base
            exporting = true
        }
    }

    private func chosen(_ result: Result<URL, Error>, isExport: Bool) {
        switch result {
        case .success(let url):
            if isExport {
                guard let export else { problem = s.t(LibraryError.access.localizedDescription); return }
                transfer(url: url, saved: (export.data, exportBase))
                self.export = nil
            } else {
                transfer(url: url)
            }
        case .failure(let error):
            if (error as? CocoaError)?.code != .userCancelled { problem = s.t(LibraryError.access.localizedDescription) }
        }
    }

    private func transfer(url: URL? = nil, existing: LinkedFile? = nil,
                          saved: (Data, LibrarySnapshot)? = nil) {
        let studio = s, local = s.data.library, entered = password
        run {
            guard s.data.link?.bookmark == existing?.bookmark else { throw LibraryError.changedFile }
            let link = try await Task.detached(priority: .userInitiated) {
                let target: URL
                if let existing { target = try SyncFiles.resolve(existing.bookmark) }
                else if let url { target = url }
                else { throw LibraryError.access }

                let base: LibrarySnapshot
                if let (bytes, exported) = saved {
                    guard local.sameData(as: exported) else { throw LibraryError.changedFile }
                    try SyncFiles.verifyExport(url: target, data: bytes)
                    base = exported
                } else {
                    let secret = existing == nil ? entered : try Vault.secret(syncAccount)
                    base = try SyncFiles.sync(url: target, password: secret, local: local,
                                              base: existing?.base ?? .init(), pending: existing?.pending) { digest in
                        guard let existing else { return }
                        // The coordinator must wait for the pending fingerprint to be durable.
                        // Its worker is detached. Only the local Vault commit runs on the main actor.
                        try DispatchQueue.main.sync {
                            guard studio.data.library == local, studio.data.link?.bookmark == existing.bookmark,
                                  studio.data.link?.base == existing.base else { throw LibraryError.changedFile }
                            var state = studio.data
                            state.link?.pending = digest
                            guard studio.save(state) else { throw LibraryError.access }
                        }
                    }
                }
                let bookmark = try SyncFiles.bookmark(target)
                if existing == nil { try Vault.saveSecret(entered, name: syncAccount) }
                return LinkedFile(bookmark: bookmark, base: base)
            }.value
            do {
                guard s.data.library == local, s.data.link?.bookmark == existing?.bookmark,
                      s.data.link?.base == existing?.base else { throw LibraryError.changedFile }
                var state = s.data
                state.library = LibrarySnapshot(notes: link.base.notes, phrases: link.base.phrases)
                state.link = link
                guard s.save(state) else { throw LibraryError.access }
            } catch {
                if existing == nil { await Task.detached { try? Vault.remove(syncAccount) }.value }
                throw error
            }
            password = ""
            confirmation = ""
            exportBase = .init()
            s.flash(s.t("Library synced"))
        }
    }

    private func disconnect() {
        run {
            var state = s.data
            state.link = nil
            guard s.save(state) else { throw LibraryError.access }
            try await Task.detached { try Vault.remove(syncAccount) }.value
        }
    }
}
