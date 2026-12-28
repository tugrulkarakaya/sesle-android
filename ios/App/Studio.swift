import SwiftUI
import AVFoundation
import NaturalLanguage
import SesleCore
import SesleTelemetry

@MainActor final class Studio: ObservableObject {
    static let shared = Studio()
    enum Phase { case idle, preparing, recording, processing, retry }
    enum Tab: Hashable { case record, library, settings }
    enum Route: String, Identifiable { case provider, keyboard, note, language, styles, sync, transfer, dictionary, snippets, alerts
        var id: String { rawValue }
    }
    @Published private(set) var data = StudioData()
    @Published var tab = Tab.record
    @Published var sheet: Route?
    @Published var incomingCopy: URL?
    @Published var mode = Mode.dictate
    @Published private(set) var phase = Phase.idle
    @Published private(set) var level = 0.0
    @Published private(set) var elapsed = 0
    @Published var progress = ""
    @Published var draft: Draft?
    @Published var noteResult: Draft?
    @Published var newNote = ""
    @Published var message: String?
    @Published var notice: String?
    @Published var blocked = false
    @Published var connected = false
    @Published var syncing = false
    @Published var latestMeeting: UUID?
    @Published var permissionDenied = false
    var prefs: Preferences { data.preferences }
    var busy: Bool { phase != .idle || syncing }
    var recording: Bool { phase == .recording }
    @Published var librarySheet = false
    var presenting: Bool { sheet != nil || librarySheet }
    var canRefreshKey: Bool { previous.isEmpty && phase == .retry && partTranscript == nil }
    var inNote = false
    private var take = Mode.dictate
    private var input: URL?
    private var bridge: UUID?
    private var previous: [String] = []
    private var work: Task<Void, Never>?
    private var ticker: Task<Void, Never>?
    private var token = UUID()
    private var shortcutTake: ShortcutRecording?
    private var draftID: UUID?
    private var requestPrefs = Preferences()
    private let capture = Capture()
    private let streaming = StreamingCapture()
    private var connection: LiveConnection?
    private var background: UIBackgroundTaskIdentifier = .invalid
    private var partTranscript: String?
    private var recordedSeconds = 0

    private init() {
        Capture.clean()
        RecordingStatus.clearOrphans()
        load()
        capture.ended = { [weak self] success in
            guard let self, self.recording else { return }
            if success { self.finish() }
            else { self.pauseForRetry("Recording interrupted") }
        }
        streaming.ended = capture.ended
    }
    func load() {
        do {
            var saved = try Vault.load()
            let originalCount = saved.history.count
            saved.prune()
            if saved.history.count != originalCount { try Vault.save(saved) }
            data = saved
            blocked = false
            checkAccess()
        } catch { blocked = true }
    }
    func checkAccess() {
        connected = (try? prefs.client()) != nil
        permissionDenied = AVAudioApplication.shared.recordPermission == .denied
        VoiceBridge.purgeExpired()
        LocalAlerts.shared.refresh(self)
    }
    func foreground() {
        if blocked { load() } else {
            checkAccess()
            var state = data
            state.prune()
            if state.history.count != data.history.count { _ = save(state) }
        }
    }
    func t(_ source: String) -> String {
        guard let path = Bundle.main.path(forResource: prefs.interface, ofType: "lproj"),
              let bundle = Bundle(path: path) else { return source }
        return bundle.localizedString(forKey: source, value: source, table: nil)
    }
    func report(_ error: Error) {
        if let specific = error as? LibraryError { message = t(specific.localizedDescription) }
        else if let specific = error as? SpeechError { message = t(specific.localizedDescription) }
        else { message = t("Could not save changes. Unlock your device and try again.") }
    }
    @discardableResult func save(_ state: StudioData) -> Bool {
        guard !blocked else { return false }
        do {
            try Vault.save(state)
            let changed = data.weekly != state.weekly || data.preferences.statistics != state.preferences.statistics ||
                data.preferences.interface != state.preferences.interface
            data = state
            if changed { LocalAlerts.shared.refresh(self) }
            return true
        } catch { report(error); return false }
    }
    @discardableResult func update(_ change: (inout StudioData) throws -> Void) -> Bool {
        var state = data
        do {
            try change(&state)
            state.prune()
            return save(state)
        } catch { report(error); return false }
    }
    func setting<T>(_ keyPath: WritableKeyPath<Preferences,T>) -> Binding<T> {
        Binding(get: { self.prefs[keyPath: keyPath] }, set: { value in
            self.update { $0.preferences[keyPath: keyPath] = value }
        })
    }
    func copy(_ text: String) {
        UIPasteboard.general.setItems([["public.utf8-plain-text": text]],
                                      options: [.localOnly: true, .expirationDate: Date().addingTimeInterval(120)])
        UINotificationFeedbackGenerator().notificationOccurred(.success)
        flash(t("Copied"))
    }
    func flash(_ text: String) {
        notice = text
        Task {
            try? await Task.sleep(for: .seconds(2))
            if notice == text { notice = nil }
        }
    }
    func undoDraft() {
        guard draft?.previous != nil else { return }
        draft?.undo()
        VoiceBridge.reset()
    }
    func connectionChanged() {
        draft = nil
        noteResult = nil
        VoiceBridge.reset()
        checkAccess()
    }

    func begin(_ requested: Mode, inNote: Bool = false, revise: Bool = false) {
        guard !busy, !blocked else { return }
        guard connected else {
            if !inNote { sheet = .provider }
            else { message = t("Connect a provider first.") }
            return
        }
        if requested == .meeting && prefs.model == .live {
            message = t("Choose a file model to record a meeting.")
            return
        }
        if requested == .compose, (try? prefs.writer(revise ? .revise : .compose)) == nil {
            message = t("Check the writing key in Provider & key before recording.")
            return
        }
        previous = revise ? (inNote ? noteResult : draft)?.results ?? [] : []
        self.inNote = inNote
        take = requested
        if !inNote { mode = requested }
        requestPrefs = prefs
        elapsed = 0
        partTranscript = nil
        token = UUID()
        let current = token
        phase = .preparing
        work = Task {
            guard await AVAudioApplication.requestRecordPermission() else {
                guard token == current else { return }
                permissionDenied = true
                message = t("Enable microphone access in iOS Settings.")
                cancel()
                return
            }
            guard token == current, !Task.isCancelled else { return }
            do { try startCapture(requireActivity: false) }
            catch {
                cancel()
                message = t("Microphone unavailable. Check permissions and try again.")
            }
        }
    }

    /// A background recording shortcut may only use permissions already granted in the app.
    func toggleFromControl() throws {
        if recording && !inNote && take != .meeting { finish(); return }
        try startExternal(usingKeyboard: true)
    }

    /// Keeps the Apple keyboard in place. The user's shortcut decides what to do with the output.
    func dictateForShortcuts() async throws -> String? {
        if !recording {
            try startExternal(usingKeyboard: false)
            return nil
        }
        guard let request = shortcutTake, request.id == token, !inNote, take == .dictate else {
            throw Capture.Failure.failed
        }
        finish()
        guard phase == .processing, let processing = work else { throw Capture.Failure.failed }
        await processing.value
        try Task.checkCancellation()
        guard token == request.id, phase == .idle,
              let output = request.output(draft, completed: draftID,
                                          unlocked: UIApplication.shared.isProtectedDataAvailable) else {
            throw Capture.Failure.failed
        }
        return output
    }

    private func startExternal(usingKeyboard: Bool) throws {
        guard !busy, !blocked, !inNote, !presenting, connected, !usingKeyboard || prefs.keyboard,
              AVAudioApplication.shared.recordPermission == .granted,
              UIApplication.shared.isProtectedDataAvailable else { throw Capture.Failure.failed }
        _ = try prefs.client()
        tab = .record
        previous = []
        take = .dictate
        mode = .dictate
        requestPrefs = prefs
        elapsed = 0
        partTranscript = nil
        token = UUID()
        shortcutTake = usingKeyboard ? nil : ShortcutRecording(id: token)
        if !usingKeyboard && prefs.keyboard { VoiceBridge.reset() }
        phase = .preparing
        do { try startCapture(requireActivity: true) }
        catch { cancel(); throw error }
    }

    private func startCapture(requireActivity: Bool) throws {
        if !inNote && take != .meeting && requestPrefs.keyboard && shortcutTake == nil {
            bridge = VoiceBridge.start(compose: take == .compose)
            if bridge == nil {
                if requireActivity { throw Capture.Failure.failed }
                flash(t("Keyboard unavailable. Results will stay in Sesle."))
            }
        }
        try RecordingStatus.start(id: token, seconds: take.seconds, required: requireActivity)
        if requestPrefs.model == .live {
            guard !requestPrefs.requiresWorkerVerification else { throw SpeechError.workerUpgrade }
            let stream = try LiveConnection(workerURL: requestPrefs.workerURL, key: Vault.secret(requestPrefs.account),
                                            language: requestPrefs.language)
            connection = stream
            try streaming.start(quiet: requestPrefs.quiet) { bytes in stream.append(bytes) }
        } else {
            input = try capture.start(limit: take.seconds, quiet: requestPrefs.quiet)
        }
        phase = .recording
        let current = token
        ticker = Task { [weak self] in
            var tick = 0
            while !Task.isCancelled {
                guard let self, token == current, recording else { return }
                if let failure = connection?.failure {
                    cancel()
                    message = t(failure.localizedDescription)
                    return
                }
                (level, elapsed) = connection == nil ? capture.sample() : streaming.sample()
                tick += 1
                if tick % 3 == 0 && bridge != nil {
                    switch VoiceBridge.command(for: bridge) {
                    case .finish: finish()
                    case .cancel: cancel()
                    case .compose: switchToCompose()
                    case nil: break
                    }
                }
                try? await Task.sleep(for: .milliseconds(100))
            }
        }
    }
    func switchToCompose() {
        guard recording, take == .dictate else { return }
        take = .compose
        if !inNote { mode = .compose }
        VoiceBridge.didCompose(bridge)
    }
    func finishFromActivity(id: String) {
        if id == token.uuidString && recording { finish() }
    }
    private func endCapture() {
        ticker?.cancel()
        ticker = nil
        if connection != nil {
            recordedSeconds = max(elapsed, streaming.sample().1)
            streaming.stop()
        } else {
            recordedSeconds = max(elapsed, capture.sample().1)
            capture.stop()
        }
        RecordingStatus.end()
        level = 0
    }
    func cancel() {
        if recording || phase == .preparing { endCapture() }
        token = UUID()
        work?.cancel()
        VoiceBridge.clear(bridge)
        cleanTake()
    }
    private func cleanTake() {
        connection?.cancel()
        connection = nil
        if let input { try? FileManager.default.removeItem(at: input) }
        input = nil
        shortcutTake = nil
        partTranscript = nil
        work = nil
        bridge = nil
        previous = []
        progress = ""
        inNote = false
        phase = .idle
        endBackground()
    }
    private func pauseForRetry(_ reason: String) {
        if connection != nil && partTranscript == nil {
            cancel()
            message = t(reason)
            return
        }
        if recording { endCapture() }
        token = UUID()
        work?.cancel()
        VoiceBridge.clear(bridge)
        bridge = nil
        phase = .retry
        progress = t(reason)
        endBackground()
    }
    private func endBackground() {
        if background != .invalid { UIApplication.shared.endBackgroundTask(background); background = .invalid }
    }
    func finish() {
        guard recording || phase == .retry else { return }
        let stoppedAt = ProcessInfo.processInfo.systemUptime
        if recording {
            switch VoiceBridge.command(for: bridge) {
            case .cancel: cancel(); return
            case .compose: switchToCompose()
            default: break
            }
            endCapture()
            if bridge != nil && !VoiceBridge.processing(bridge) {
                // Never send an unacknowledged command as ordinary dictation. If the
                // device just locked, retain file audio for a manual, unlocked retry.
                phase = .processing
                if !UIApplication.shared.isProtectedDataAvailable && input != nil {
                    pauseForRetry("Unlock your device and retry.")
                } else {
                    cancel()
                    message = t("Recording interrupted")
                }
                return
            }
        }
        let current = token
        background = UIApplication.shared.beginBackgroundTask(withName: "Finish voice input") { [weak self] in
            Task { @MainActor in
                guard let self, self.token == current, self.phase == .processing else { return }
                self.pauseForRetry("Reopen Sesle and retry to finish.")
            }
        }
        phase = .processing
        progress = t("Transcribing")
        work = Task {
            var writingAt: TimeInterval?
            var outcome = Outcome.success
            @MainActor func reportVoice(_ result: Outcome, issue: Issue = .none) {
                let now = ProcessInfo.processInfo.systemUptime
                let action: SesleTelemetry.Action
                let writer: WritingProvider?
                switch take {
                case .meeting:
                    action = .meeting
                    writer = nil
                case .compose:
                    action = previous.isEmpty ? .compose : .revise
                    writer = requestPrefs.route(previous.isEmpty ? .compose : .revise).provider
                case .dictate:
                    action = requestPrefs.smart ? .edit : .dictate
                    writer = requestPrefs.smart ? requestPrefs.route(.smart).provider : nil
                }
                Telemetry.shared.record(.init(model: requestPrefs.model, action: action, writer: writer,
                    outcome: result, elapsedMS: Int((now - stoppedAt) * 1000),
                    writingMS: Int((now - (writingAt ?? now)) * 1000), issue: issue))
            }
            do {
                let client = try requestPrefs.client()
                if partTranscript == nil {
                    let result: String
                    if let connection {
                        result = try await connection.finish()
                    } else if let input {
                        result = try await AudioReader.transcribe(url: input, client: client, language: requestPrefs.language) { part in
                            guard self.token == current else { return }
                            if part > 1 { self.progress = self.t("Transcribing") + " · \(part)" }
                        }
                    } else { throw SpeechError.noSpeech }
                    try Task.checkCancellation()
                    guard token == current else { return }
                    partTranscript = result
                }
                guard let raw = partTranscript else { throw SpeechError.noSpeech }
                if take != .dictate || requestPrefs.smart { writingAt = ProcessInfo.processInfo.systemUptime }
                switch take {
                case .meeting:
                    progress = t("Preparing notes")
                    let summary = (try? await client.summarize(transcript: raw)) ?? ""
                    guard !Task.isCancelled, token == current else { return }
                    if summary.isEmpty { outcome = .fallback }
                    let meeting = Meeting(title: String(raw.prefix(60)), transcript: raw, summary: summary)
                    guard update({ $0.meetings.insert(meeting, at: 0) }) else {
                        reportVoice(.failure, issue: .unknown)
                        pauseForRetry("Unlock your device and retry.")
                        return
                    }
                    latestMeeting = meeting.id
                    tab = .library
                case .compose:
                    progress = t("Writing")
                    let writer = try requestPrefs.writer(previous.isEmpty ? .compose : .revise)
                    let variants = try await writer.compose(text: raw, previous: previous)
                    guard !Task.isCancelled, token == current else { return }
                    LocalAlerts.shared.composed()
                    present(Draft(mode: .compose, results: variants, previous: previous.isEmpty ? nil : previous))
                case .dictate:
                    var edited: String? = raw
                    if requestPrefs.smart {
                        progress = t("Polishing")
                        edited = try? await requestPrefs.writer(.smart).edit(text: raw, style: requestPrefs.style)
                    }
                    guard !Task.isCancelled, token == current else { return }
                    if edited == nil { outcome = .fallback }
                    let final = edited.map { data.library.expand($0, original: raw, turkish: requestPrefs.language == "tr") } ?? raw
                    _ = update { $0.count(final, seconds: recordedSeconds, privateNote: inNote) }
                    present(Draft(mode: .dictate, results: [final], original: final == raw ? nil : raw, warning: edited == nil))
                }
                reportVoice(outcome)
                cleanTake()
            } catch {
                guard !Task.isCancelled, token == current else { return }
                reportVoice(.failure, issue: Issue(error as? SpeechError))
                if let issue = error as? SpeechError { pauseForRetry(issue.localizedDescription) }
                else { pauseForRetry("Unlock your device and retry.") }
            }
        }
    }
    private func present(_ result: Draft) {
        if inNote { noteResult = result }
        else {
            draft = result
            draftID = token
        }
        if let bridge {
            let pair = result.results.map { text in
                KeyboardResult(language: NLLanguageRecognizer.dominantLanguage(for: text)?.rawValue ?? "", text: text)
            }
            if !VoiceBridge.publish(bridge, results: pair) { flash(t("Keyboard unavailable. Results will stay in Sesle.")) }
        }
    }
}
