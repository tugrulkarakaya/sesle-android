import SwiftUI
import SesleCore

extension WritingProvider {
    var keyURL: URL? {
        switch self {
        case .groq: return URL(string: "https://console.groq.com/keys")
        case .openAI: return URL(string: "https://platform.openai.com/api-keys")
        case .router: return URL(string: "https://openrouter.ai/settings/keys")
        case .gemini: return URL(string: "https://aistudio.google.com/apikey")
        case .anthropic: return URL(string: "https://platform.claude.com/settings/keys")
        case .cloudflare: return URL(string: "https://dash.cloudflare.com/?to=/:account/ai/workers-ai")
        case .worker: return nil
        }
    }
}

extension WritingTask {
    var label: String {
        switch self {
        case .smart: return "Smart editing"
        case .compose: return "Compose"
        case .revise: return "Revise by voice"
        }
    }
}

struct WriterView: View {
    @EnvironmentObject private var s: Studio
    @Environment(\.dismiss) private var dismiss
    let task: WritingTask
    @Binding var options: Preferences
    @State private var provider = WritingProvider.groq
    @State private var choice = ""
    @State private var custom = ""
    @State private var worker = ""
    @State private var directID = ""
    @State private var key = ""
    @State private var shared = false
    @State private var hasSpeechKey = false
    @State private var hasWritingKey = false
    @State private var models: [String] = []
    @State private var validating = false
    @State private var problem: String?
    @State private var confirmRemoval = false
    @State private var job: Task<Void, Never>?
    @State private var initialized = false

    private var route: WritingRoute {
        WritingRoute(provider, choice.isEmpty ? custom : choice, workerURL: worker, separateKey: !shared)
    }

    private var credential: String { key.trimmingCharacters(in: .whitespacesAndNewlines) }
    private var missing: Bool { !shared && !hasWritingKey && credential.isEmpty }

    private func select(_ path: WritingRoute) {
        provider = path.provider
        worker = path.provider == .worker ? path.workerURL : options.workerURL
        key = ""
        problem = nil
        let base = WritingRoute(provider, path.modelID, workerURL: worker)
        let text = WritingRoute(provider, path.modelID, workerURL: worker, separateKey: true)
        hasSpeechKey = (try? Vault.secret(base.account)) != nil
        let existing = try? Vault.secret(text.account)
        hasWritingKey = existing != nil
        directID = provider == .cloudflare ? (try? CloudflareCredential(existing ?? "").accountID) ?? "" : ""
        shared = hasSpeechKey && !path.separateKey
        models = provider == .worker ? s.prefs.workerEditors(route.account) : provider.presets
        if models.contains(path.modelID) {
            choice = path.modelID
            custom = ""
        } else if provider == .worker || provider == .cloudflare || provider == .anthropic {
            choice = models.first ?? ""
            custom = ""
        } else {
            choice = ""
            custom = path.modelID
        }
    }

    private func switchProvider(_ target: WritingProvider) {
        guard target != provider else { return }
        let saved = s.prefs.route(task)
        if target == saved.provider { select(saved); return }
        let existing = WritingTask.allCases.map { s.prefs.route($0) }.first { $0.provider == target }
        select(existing ?? WritingRoute(target, target.presets[0], workerURL: options.workerURL))
    }

    private func recheckWorker() {
        guard provider == .worker else { return }
        models = credential.isEmpty ? s.prefs.workerEditors(route.account) : [SpeechModel.workersAI.editorID]
        if !models.contains(choice) { choice = models[0] }
    }

    private func verify(checkOnly: Bool = false) {
        let chosen = route
        let entered: String
        do {
            if shared { entered = "" }
            else if provider == .cloudflare {
                entered = try CloudflareCredential.entry(account: directID, token: credential,
                    saved: try? Vault.secret(chosen.account))
            } else { entered = credential }
        } catch {
            problem = s.t("Check the 32-character Account ID and the Workers AI token with Read and Edit access.")
            return
        }
        validating = true
        problem = nil
        job = Task {
            defer { validating = false }
            do {
                let active = entered.isEmpty ? try Vault.secret(chosen.account) : entered
                if checkOnly {
                    let found = try await chosen.availableWorkerModels(key: active)
                    try Task.checkCancellation()
                    models = found
                    if !models.contains(choice) { choice = models[0] }
                    s.flash(found.map(WritingProvider.name).joined(separator: " · "))
                    return
                }
                var updated = s.prefs
                try await updated.verifyWriter(chosen, task: task, key: active)
                try Task.checkCancellation()
                guard s.saveConnection(updated, key: entered, account: chosen.account) else { return }
                finish()
            } catch is CancellationError {
            } catch {
                guard !Task.isCancelled else { return }
                problem = (error as? SpeechError).map { s.t($0.localizedDescription) } ?? s.t("Check your key.")
            }
        }
    }

    private func finish() {
        // Preserve unsaved speech edits in the parent. Only this task was committed.
        options.copyWriting(from: s.prefs)
        key = ""
        s.connectionChanged()
        dismiss()
        s.flash(s.t("Connected"))
    }

    @ViewBuilder private var details: some View {
        switch task {
        case .smart: Text(s.t("The transcript goes here when Smart editing is on."))
        case .compose: Text(s.t("Receives your spoken request as text, including translation instructions."))
        case .revise: Text(s.t("Receives the new instructions and the current draft in one or both languages."))
        }
    }

    private var modelSection: some View {
        Section {
            Picker(s.t("Provider"), selection: Binding(get: { provider }, set: switchProvider)) {
                ForEach(WritingProvider.allCases, id: \.self) { item in Text(item.title).tag(item) }
            }.accessibilityIdentifier("writer.provider")
            if provider == .worker {
                TextField("https://example.workers.dev", text: Binding(get: { worker }, set: { url in
                    select(WritingRoute(.worker, SpeechModel.workersAI.editorID, workerURL: url))
                })).keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
            }
            Picker(s.t("Writing model"), selection: $choice) {
                ForEach(models, id: \.self) { id in Text(WritingProvider.name(id)).tag(id) }
                if provider != .worker && provider != .cloudflare && provider != .anthropic {
                    Text(s.t("Custom model")).tag("")
                }
            }.accessibilityIdentifier("writer.model")
            if choice.isEmpty {
                TextField(s.t(provider == .router ? "Model ID (provider/model)" : "Model"), text: $custom)
                    .textInputAutocapitalization(.never).autocorrectionDisabled()
            } else {
                Text(verbatim: route.modelID).font(.footnote.monospaced()).foregroundStyle(.secondary)
            }
        } header: { Text(s.t("Text")) }
        footer: { details }
    }

    private var keySection: some View {
        Section {
            if hasSpeechKey {
                Toggle(s.t("Use saved key for this provider"), isOn: Binding(get: { shared }, set: {
                    shared = $0
                    key = ""
                    recheckWorker()
                }))
            }
            if !shared {
                if provider == .cloudflare { CloudflareAccountField(account: $directID) }
                SecureField(s.t(hasWritingKey ? "Saved · enter to replace" : "API key or Worker token"), text: $key)
                    .textInputAutocapitalization(.never).autocorrectionDisabled().privacySensitive()
                    .onChange(of: key) { _, _ in recheckWorker() }
                if let url = provider.keyURL {
                    Link(destination: url) { Label(s.t("Get an API key"), systemImage: "arrow.up.right.square") }
                }
            }
            if provider == .worker {
                Button(s.t("Check available models")) { verify(checkOnly: true) }.disabled(missing)
            }
            if let problem { Text(problem).foregroundStyle(Color.ember) }
            Button { verify() } label: {
                HStack {
                    if validating { ProgressView() }
                    Text(s.t("Verify and save")).fontWeight(.semibold)
                }.frame(maxWidth: .infinity, minHeight: 38)
            }.buttonStyle(.borderedProminent).disabled(missing || route.modelID.isEmpty)
            if !shared && hasWritingKey {
                Button(s.t("Remove connection"), role: .destructive) { confirmRemoval = true }
            }
        } header: { Text(provider.title) }
        footer: {
            if !shared { Text(s.t("One separate writing key per provider. Replacing it affects every task using it.")) }
            if provider == .router && choice.isEmpty {
                Text(s.t("Verification checks the OpenRouter key. Try a short sample to confirm a custom model works."))
            } else {
                Text(s.t("Verification checks model access without sending audio. Your provider may bill for transcription and writing."))
            }
        }
    }

    var body: some View {
        Form {
            modelSection
            keySection
            if !route.modelID.isEmpty { EstimateLink(options: options, preview: (task, route)) }
            if !s.prefs.followsSpeech(task) {
                Section {
                    Button(s.t("Use default")) {
                        if s.update({ $0.preferences.resetWriter(task) }) { finish() }
                    }
                } footer: { Text(s.prefs.defaultWriter.title) }
            }
        }
        .navigationTitle(s.t(task.label)).navigationBarTitleDisplayMode(.inline)
        .disabled(validating).scrollDismissesKeyboard(.interactively)
        .onAppear {
            guard !initialized else { return }
            select(options.route(task))
            initialized = true
        }
        .onChange(of: route) { _, _ in problem = nil }
        .onDisappear { job?.cancel() }
        .confirmationDialog(s.t("Remove this key from the device?"), isPresented: $confirmRemoval) {
            Button(s.t("Remove connection"), role: .destructive) {
                do {
                    try Vault.remove(route.account)
                    select(route)
                    s.connectionChanged()
                } catch { s.report(error) }
            }
            Button(s.t("Cancel"), role: .cancel) {}
        } message: { Text(s.t("This affects every task using this key.")) }
    }
}
