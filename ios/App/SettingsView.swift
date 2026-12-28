import SwiftUI
import SesleCore

struct SettingsView: View {
    @EnvironmentObject var s: Studio
    @State private var clear = false
    @State private var optOut = false
    @State private var resetCounts = false
    private func link(_ text: String, _ symbol: String, _ route: Studio.Route, value: String = "") -> some View {
        Button { s.sheet = route } label: {
            HStack {
                Label(s.t(text), systemImage: symbol).foregroundStyle(Color.pen)
                Spacer()
                Text(value).foregroundStyle(.secondary)
                Image(systemName: "chevron.right").font(.caption.bold()).foregroundStyle(.tertiary)
            }.frame(minHeight: 34)
        }
    }
    var body: some View {
        NavigationStack {
            Form {
                Section {
                    link("Provider & key", "key", .provider, value: s.connected ? s.prefs.model.providerTitle : s.t("Set up"))
                    link("Use in other apps", "keyboard", .keyboard).accessibilityIdentifier("settings.keyboard")
                    link("Spoken language", "waveform", .language,
                         value: s.prefs.language.isEmpty ? s.t("Auto") : s.prefs.language.uppercased())
                    Toggle(s.t("Quiet speech"), isOn: s.setting(\.quiet))
                } footer: { Text(s.t("Quiet speech uses measurement mode for close, low-volume dictation. Results vary by microphone.")) }
                Section(s.t("Writing")) {
                    Toggle(s.t("Smart editing"), isOn: s.setting(\.smart))
                    link("Writing style", "textformat", .styles, value: s.t(s.prefs.style))
                    link("Dictionary", "character.book.closed", .dictionary)
                    link("Snippets", "text.quote", .snippets)
                }
                Section {
                    link("Notifications", "bell", .alerts)
                    link("Device transfer", "arrow.left.arrow.right", .transfer)
                    link("File sync", "arrow.triangle.2.circlepath", .sync)
                    Toggle(s.t("History"), isOn: Binding(get: { s.prefs.history }, set: { enabled in
                        if enabled { s.update { $0.preferences.history = true } }
                        else { optOut = true; clear = true }
                    }))
                    if !s.data.history.isEmpty {
                        Button(s.t("Clear history"), role: .destructive) { optOut = false; clear = true }
                    }
                } header: { Text(s.t("Your data")) }
                footer: { Text(s.t("Up to 30 dictations for 7 days. Compose and note recordings stay out of history.")) }
                DiagnosticOptions()
                UpdatesSection()
                Section(s.t("Dictation stats")) {
                    Toggle(s.t("Count words and time"), isOn: s.setting(\.statistics))
                    LabeledContent(s.t("Words"), value: s.data.words.formatted())
                    LabeledContent(s.t("Time"), value: Duration.seconds(s.data.seconds).formatted(.time(pattern: .hourMinuteSecond)))
                    if s.data.seconds > 0 {
                        LabeledContent(s.t("Words per minute"), value: (s.data.words * 60 / s.data.seconds).formatted())
                        Button(s.t("Reset counts"), role: .destructive) { resetCounts = true }
                    }
                }
                Section {
                    Picker(s.t("App language"), selection: s.setting(\.interface)) {
                        ForEach(["en","tr","es","de","fr","pt"], id: \.self) { code in
                            Text(Locale(identifier: code).localizedString(forLanguageCode: code)?.capitalized ?? code).tag(code)
                        }
                    }
                } footer: {
                    VStack(alignment: .leading, spacing: 12) {
                        Text(s.t("Keys stay in Keychain. Speech and writing requests go to your provider. No Sesle account is required."))
                        Text("Sesle · \(Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "") · MIT")
                    }
                }
            }.navigationTitle(s.t("Settings")).scrollContentBackground(.hidden).background(Color.canvas)
                .confirmationDialog(s.t("Delete saved history?"), isPresented: $clear) {
                    Button(s.t("Delete"), role: .destructive) {
                        s.update { state in state.history = []; if optOut { state.preferences.history = false } }
                    }
                    Button(s.t("Cancel"), role: .cancel) {}
                }
                .confirmationDialog(s.t("Reset counts?"), isPresented: $resetCounts) {
                    Button(s.t("Reset counts"), role: .destructive) { s.update { $0.words = 0; $0.seconds = 0; $0.weekly = nil } }
                    Button(s.t("Cancel"), role: .cancel) {}
                }
        }
    }
}

struct CloudflareAccountField: View {
    @EnvironmentObject var s: Studio
    @Binding var account: String

    var body: some View {
        Text(s.t("In Workers AI, choose Use REST API. Copy your Account ID and create a Workers AI API token with Read and Edit access for that account. No Worker deployment needed."))
            .font(.footnote).foregroundStyle(.secondary)
        TextField(s.t("Account ID"), text: $account)
            .textInputAutocapitalization(.never).autocorrectionDisabled().privacySensitive()
            .accessibilityIdentifier("cloudflare.account")
        Text(s.t("Workers AI API token")).font(.subheadline)
    }
}

struct ConnectionView: View {
    @EnvironmentObject var s: Studio
    @Environment(\.dismiss) private var dismiss
    @State private var options = Preferences()
    @State private var directID = ""
    @State private var key = ""
    @State private var validating = false
    @State private var confirm = false
    @State private var saved = false
    @State private var initialized = false
    @State private var job: Task<Void, Never>?
    @State private var problem: String?
    @State private var advanced = false
    @State private var reset = false
    private var blank: Bool { key.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
    private var hasOverrides: Bool { WritingTask.allCases.contains { !options.followsSpeech($0) } }

    private func refresh() {
        let existing = try? Vault.secret(options.account)
        saved = existing != nil
        directID = options.model == .cloudflare ? (try? CloudflareCredential(existing ?? "").accountID) ?? "" : ""
        key = ""
        problem = nil
    }
    private func verify() {
        validating = true
        problem = nil
        let chosen = options
        let token = key.trimmingCharacters(in: .whitespacesAndNewlines)
        let credential: String
        do {
            credential = chosen.model == .cloudflare ? try CloudflareCredential.entry(account: directID, token: token,
                saved: try? Vault.secret(chosen.account)) : token
        } catch {
            validating = false
            problem = s.t("Check the 32-character Account ID and the Workers AI token with Read and Edit access.")
            return
        }
        job = Task {
            defer { validating = false }
            do {
                let activeKey = credential.isEmpty ? try Vault.secret(chosen.account) : credential
                var verified = chosen
                try await verified.verifyConnection(key: activeKey)
                try Task.checkCancellation()
                guard s.saveConnection(verified, key: credential, account: chosen.account) else { return }
                key = ""
                if s.phase == .retry { s.checkAccess() } else { s.connectionChanged() }
                dismiss()
                s.flash(s.t("Connected"))
            } catch is CancellationError {
            } catch {
                if !Task.isCancelled { problem = (error as? SpeechError).map { s.t($0.localizedDescription) } ?? s.t("Check your key.") }
            }
        }
    }
    @ViewBuilder private var routerOptions: some View {
        Section {
            Picker(s.t("Speech routing"), selection: Binding(
                get: { options.routingPriority ?? .automatic }, set: { options.routingPriority = $0 }
            )) {
                Text(s.t("Auto")).tag(RoutingPriority.automatic)
                Text(s.t("Price priority")).tag(RoutingPriority.price)
                Text(s.t("Speed priority")).tag(RoutingPriority.speed)
            }.accessibilityIdentifier("provider.routing")
        } footer: {
            Text(s.t("Auto lets OpenRouter choose. Price priority tries DeepInfra first. Speed priority tries Groq first. OpenRouter may use another provider. Prices and response times vary."))
        }
        Section {
            let presets = WritingProvider.router.presets
            let choice = presets.contains(options.editorID) ? options.editorID : ""
            Picker(s.t("Writing model"), selection: Binding(
                get: { choice }, set: { id in
                    if id.isEmpty {
                        options.customRouterEditor = ""
                        options.routerEditor = .custom
                    } else if let preset = RouterEditor(rawValue: id) {
                        options.routerEditor = preset
                    } else {
                        options.customRouterEditor = id
                        options.routerEditor = .custom
                    }
                }
            )) {
                ForEach(presets, id: \.self) { id in Text(WritingProvider.name(id)).tag(id) }
                Text(s.t("Custom model")).tag("")
            }.accessibilityIdentifier("provider.editor")
            if choice.isEmpty {
                TextField(s.t("Model ID (provider/model)"), text: Binding(
                    get: { options.editorID }, set: { options.customRouterEditor = $0; options.routerEditor = .custom }
                )).textInputAutocapitalization(.never).autocorrectionDisabled()
                    .accessibilityIdentifier("provider.custom-editor")
            }
        } footer: {
            Text(s.t("Meetings and tasks set to default use this model."))
        }
    }

    private var simple: some View {
        Section {
            VStack(alignment: .leading, spacing: 8) {
                Label("Groq", systemImage: "waveform").font(.title2.bold()).foregroundStyle(Color.fern)
                Text(s.t("New to Groq? Open the link below, sign in and choose Create API Key. Copy the key and return to Sesle."))
                    .font(.body)
                Text(s.t("Audio") + " → Whisper Turbo\n" + s.t("Text") + " → GPT-OSS 20B")
                    .font(.subheadline).foregroundStyle(.secondary)
            }.padding(.vertical, 6)
            Link(destination: URL(string: "https://console.groq.com/keys")!) {
                Label(s.t("Sign up and create a Groq key"), systemImage: "arrow.up.right.square")
            }
            Text(s.t("Paste your new or existing Groq key below, then verify and save."))
                .font(.subheadline).foregroundStyle(.secondary)
            SecureField("gsk_…", text: $key).accessibilityLabel(s.t("API key or Worker token"))
                .textInputAutocapitalization(.never).autocorrectionDisabled().privacySensitive()
                .accessibilityIdentifier("provider.key")
            submit
        } footer: {
            Text(s.t("Verification checks model access without sending audio. Your provider may bill for transcription and writing."))
        }
    }

    @ViewBuilder private var submit: some View {
        if let problem { Text(problem).foregroundStyle(Color.ember) }
        Button(action: verify) {
            HStack {
                if validating { ProgressView() }
                Text(s.t("Verify and save")).fontWeight(.semibold)
            }.frame(maxWidth: .infinity, minHeight: 38)
        }.buttonStyle(.borderedProminent).disabled(blank && !saved)
    }

    private var speech: some View {
        Section {
            Picker(s.t("Model"), selection: $options.model) {
                ForEach(SpeechModel.allCases, id: \.self) { item in Text(item.title).tag(item) }
            }.pickerStyle(.navigationLink).accessibilityIdentifier("provider.model").disabled(s.phase == .retry)
            if options.model.isWorker {
                TextField("https://example.workers.dev", text: $options.workerURL)
                    .disabled(s.phase == .retry).keyboardType(.URL)
                    .textInputAutocapitalization(.never).autocorrectionDisabled()
            }
            if options.model == .cloudflare { CloudflareAccountField(account: $directID) }
            SecureField(s.t(saved ? "Saved · enter to replace" : "API key or Worker token"), text: $key)
                .textInputAutocapitalization(.never).autocorrectionDisabled().privacySensitive()
                .accessibilityIdentifier("provider.key")
            if let link = WritingProvider(rawValue: options.model.provider)?.keyURL {
                Link(destination: link) { Label(s.t("Get an API key"), systemImage: "arrow.up.right.square") }
            }
        } header: { Text(s.t("Audio")) }
        footer: {
            if options.model.isWorker {
                if s.prefs.requiresWorkerVerification && options.requiresWorkerVerification && saved {
                    Text(s.t("Update your Sesle Worker to version 2, then verify the connection again."))
                        .foregroundStyle(Color.ember)
                }
                Text(s.t("Worker audio goes to Workers AI or, for Scribe, ElevenLabs."))
            }
            if options.model == .live {
                Text(s.t("Live streams audio while you speak. Cancelling cannot recall it. Verification checks the Worker only."))
            }
            if options.model.isRouter {
                Text(s.t("Verification checks your OpenRouter key and speech model without sending audio or text. Usage may incur charges."))
            } else {
                Text(s.t("Verification checks model access without sending audio. Your provider may bill for transcription and writing."))
            }
        }
    }

    @ViewBuilder private var advancedOptions: some View {
        speech
        if options.model.isRouter {
            routerOptions.disabled(s.phase == .retry)
        } else if !options.model.isWorker && options.model != .cloudflare && s.phase != .retry {
            DisclosureGroup(s.t("Custom model IDs")) {
                TextField(options.model.transcriptionID, text: Binding(
                    get: { options.models[options.model.rawValue] ?? "" },
                    set: { options.models[options.model.rawValue] = $0 }
                )).accessibilityLabel(s.t("Audio"))
                TextField(options.model.editorID, text: Binding(
                    get: { options.editors[options.model.rawValue] ?? "" },
                    set: { options.editors[options.model.rawValue] = $0 }
                )).accessibilityLabel(s.t("Writing model"))
                Text(s.t("Use IDs from your provider. Leave blank for defaults.")).font(.footnote)
            }.textInputAutocapitalization(.never).autocorrectionDisabled()
        }
        Section {
            submit
            if saved && s.phase != .retry {
                Button(s.t("Remove connection"), role: .destructive) { confirm = true }
            }
        } footer: {
            Text(s.t("Default") + " · " + options.defaultWriter.title)
            Text(s.t("Meetings and tasks set to default use this model."))
        }
        if s.phase != .retry {
            Section {
                ForEach(WritingTask.allCases, id: \.self) { task in
                    NavigationLink {
                        WriterView(task: task, options: $options)
                    } label: {
                        VStack(alignment: .leading, spacing: 4) {
                            HStack {
                                Text(s.t(task.label)).fontWeight(.medium)
                                if task == .smart && !options.smart {
                                    Text(s.t("Off")).font(.caption).foregroundStyle(.secondary)
                                }
                            }
                            Text(options.route(task).title).foregroundStyle(.secondary).font(.subheadline)
                            if options.followsSpeech(task) {
                                Text(s.t("Default")).font(.caption).foregroundStyle(Color.fern)
                            }
                        }.padding(.vertical, 3)
                    }.accessibilityIdentifier("writer." + task.rawValue)
                }
                if hasOverrides {
                    Button(s.t("Reset writing models")) { reset = true }
                }
            } header: { Text(s.t("Writing")) }
            footer: { Text(s.t("Choose a different model for each task. Saving a writing model keeps your audio connection unchanged.")) }
        }
    }

    var body: some View {
        Form {
            if advanced { advancedOptions } else {
                simple
                Section {
                    Button { advanced = true } label: {
                        HStack {
                            Label(s.t("Advanced"), systemImage: "slider.horizontal.3")
                            Spacer()
                            Image(systemName: "chevron.right").font(.caption.bold())
                        }.frame(minHeight: 36)
                    }.accessibilityIdentifier("provider.advanced")
                } footer: { Text(s.t("Other providers and separate writing models")) }
            }
            if !s.connected { Section { SetupReminder() } }
            if s.phase != .retry { EstimateLink(options: options) }
        }
        .navigationTitle(s.t("Provider & key")).navigationBarTitleDisplayMode(.inline)
        .disabled(validating).scrollDismissesKeyboard(.interactively)
        .onAppear {
            if !initialized {
                options = s.prefs
                refresh()
                advanced = saved || s.phase == .retry || options.model != .turbo || hasOverrides ||
                    !options.transcriptionID.isEmpty || !options.editorID.isEmpty
                initialized = true
            }
        }
        .onChange(of: options.model) { old, new in if old.provider != new.provider { refresh() } }
        .onChange(of: options.workerURL) { _, _ in if options.model.isWorker { refresh() } }
        .onDisappear { job?.cancel() }
        .confirmationDialog(s.t("Remove this key from the device?"), isPresented: $confirm) {
            Button(s.t("Remove connection"), role: .destructive) {
                do { try Vault.remove(options.account); refresh(); s.connectionChanged() }
                catch { s.report(error) }
            }
            Button(s.t("Cancel"), role: .cancel) {}
        } message: { Text(s.t("This affects every task using this key.")) }
        .confirmationDialog(s.t("Reset writing models"), isPresented: $reset) {
            Button(s.t("Reset writing models"), role: .destructive) {
                guard s.update({ state in
                    for task in WritingTask.allCases { state.preferences.resetWriter(task) }
                }) else { return }
                options.copyWriting(from: s.prefs)
                s.connectionChanged()
            }
            Button(s.t("Cancel"), role: .cancel) {}
        } message: { Text(s.t("Default") + " · " + s.prefs.defaultWriter.title) }
    }
}

struct LanguageView: View {
    @EnvironmentObject var s: Studio
    @Environment(\.dismiss) private var dismiss
    @State private var query = ""
    private let languages = "en tr es de fr pt it nl ar ru hi ja ko zh pl sv no da fi el cs hu ro uk bg hr sr sk ca he id ms vi th ta ur".components(separatedBy: " ")
    private func name(_ code: String) -> String {
        if code.isEmpty { return s.t("Auto") }
        return Locale(identifier: s.prefs.interface).localizedString(forLanguageCode: code) ?? code
    }
    var body: some View {
        List {
            ForEach(([""] + languages).filter { query.isEmpty || name($0).localizedCaseInsensitiveContains(query) }, id: \.self) { code in
                Button {
                    if s.update({ $0.preferences.language = code }) { dismiss() }
                } label: {
                    HStack {
                        Text(name(code)).foregroundStyle(Color.pen)
                        Spacer()
                        if s.prefs.language == code { Image(systemName: "checkmark") }
                    }
                }
            }
        }
        .navigationTitle(s.t("Spoken language")).searchable(text: $query, prompt: s.t("Search"))
    }
}

struct StyleView: View {
    @EnvironmentObject var s: Studio
    var body: some View {
        Form {
            Section {
                Toggle(s.t("Smart editing"), isOn: s.setting(\.smart))
            } footer: { Text(s.t("Smart editing fixes punctuation and likely slips without changing your meaning.")) }
            Section {
                ForEach(Audience.allCases, id: \.self) { audience in
                    HStack {
                        Button {
                            s.update { $0.preferences.audience = audience }
                        } label: {
                            HStack {
                                Image(systemName: s.prefs.audience == audience ? "checkmark.circle.fill" : "circle")
                                Text(s.t(audience.rawValue)).foregroundStyle(Color.pen)
                            }.frame(minHeight: 44)
                        }.buttonStyle(.borderless)
                        Spacer()
                        Menu(s.t(s.prefs.tones[audience.rawValue] ?? "formal")) {
                            ForEach(audience.options, id: \.self) { option in
                                Button(s.t(option)) {
                                    s.update {
                                        $0.preferences.audience = audience
                                        $0.preferences.tones[audience.rawValue] = option
                                    }
                                }
                            }
                        }
                    }
                }
            } header: { Text(s.t("Active style")) }
            footer: { Text(s.t("Choose the context yourself. Sesle does not identify the app where you type.")) }
            .disabled(!s.prefs.smart)
        }.navigationTitle(s.t("Writing style"))
    }
}

struct KeyboardHelp: View {
    @EnvironmentObject var s: Studio
    var body: some View {
        Form {
            if #available(iOS 18.0, *) {
                Section {
                    DisclosureGroup(s.t("Keep the Apple keyboard")) {
                        Text(s.t("In Shortcuts, add Dictate with Sesle. If the result has a value, use Copy to Clipboard."))
                        Text(s.t("Enable Live Activities and allow the microphone in Sesle. Run the shortcut to start, run it again to finish, then paste. No Full Access needed."))
                        Text(s.t("Only use a shortcut you trust. It receives the finished text."))
                            .font(.footnote).foregroundStyle(.secondary)
                    }
                }
            }
            Section {
                Toggle(s.t("Share results with the keyboard"), isOn: Binding(
                    get: { s.prefs.keyboard }, set: { enabled in
                        if s.update({ $0.preferences.keyboard = enabled }) && !enabled { VoiceBridge.reset() }
                    }))
            } footer: {
                Text(s.t("Optional. Dictate and Compose results are encrypted for up to two minutes. Notes, meetings, keys and audio are never shared with the keyboard."))
            }
            Section(s.t("Set up once")) {
                Label(s.t("Add Sesle in Settings → General → Keyboard → Keyboards."), systemImage: "1.circle.fill")
                Label(s.t("Allow Full Access for voice transfer. Typing works without it."), systemImage: "2.circle.fill")
                Label(s.t("Make one recording here to grant microphone access."), systemImage: "3.circle.fill")
                Link(s.t("Open Settings"), destination: URL(string: UIApplication.openSettingsURLString)!)
            }
            Section(s.t("In another app")) {
                Text(s.t("Hold the globe and choose Sesle. Start with the Action button or Control Center on iOS 18+, or record in Sesle and return."))
                Text(s.t("Finish, check the preview and tap Insert. Tap the globe to switch keyboards. Secure fields and some apps require the Apple keyboard."))
                Text(s.t("For the Action button, choose Shortcut in Settings and assign Toggle Sesle. Turn on Live Activities first."))
            }
            Button(s.t("Clear pending result"), role: .destructive) { VoiceBridge.reset(); s.flash(s.t("Cleared")) }
        }.navigationTitle(s.t("Use in other apps")).navigationBarTitleDisplayMode(.inline)
    }
}
