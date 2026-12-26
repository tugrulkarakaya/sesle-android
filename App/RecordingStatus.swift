import ActivityKit
import AppIntents
import Foundation

@MainActor enum RecordingStatus {
    private static var current: Activity<RecordingAttributes>?

    static func start(id: UUID, seconds: Int, required: Bool) throws {
        let now = Date()
        let end = now.addingTimeInterval(TimeInterval(seconds))
        do {
            guard ActivityAuthorizationInfo().areActivitiesEnabled else { throw Capture.Failure.failed }
            let attributes = RecordingAttributes(token: id.uuidString, start: now)
            current = try Activity.request(attributes: attributes,
                content: ActivityContent(state: .init(end: end), staleDate: end), pushType: nil)
        } catch {
            if required { throw error }
        }
    }
    static func end() {
        guard let old = current else { return }
        current = nil
        Task { await old.end(nil, dismissalPolicy: .immediate) }
    }
    static func clearOrphans() {
        for item in Activity<RecordingAttributes>.activities where item.id != current?.id {
            Task { await item.end(nil, dismissalPolicy: .immediate) }
        }
    }
}

struct QuickNoteIntent: AppIntent {
    static var title: LocalizedStringResource = "New voice note"
    static var openAppWhenRun = true

    @MainActor func perform() async throws -> some IntentResult {
        let s = Studio.shared
        if !s.busy && !s.blocked && !s.presenting {
            s.newNote = ""
            s.sheet = .note
        }
        return .result()
    }
}

struct SesleShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(intent: QuickNoteIntent(), phrases: ["Create a note with \(.applicationName)"],
                    shortTitle: "New voice note", systemImageName: "square.and.pencil")
        if #available(iOS 18.0, *) {
            AppShortcut(intent: ToggleSesle(), phrases: ["Toggle \(.applicationName) voice input"],
                        shortTitle: "Toggle Sesle", systemImageName: "waveform")
        }
    }
}

/// Only this containing-app action returns a value. It never reads or writes the clipboard.
@available(iOS 18.0, *)
struct DictateForShortcuts: AudioRecordingIntent, LiveActivityIntent {
    static var title: LocalizedStringResource = "Dictate with Sesle"
    static var description = IntentDescription("Run once to start. Run again to return the dictation to Shortcuts.")
    static var authenticationPolicy: IntentAuthenticationPolicy { .requiresAuthentication }

    @MainActor func perform() async throws -> some IntentResult & ReturnsValue<String> & ProvidesDialog {
        do {
            if let text = try await Studio.shared.dictateForShortcuts() {
                return .result(value: text, dialog: "Dictation ready")
            }
            return .result(value: "", dialog: "Listening")
        } catch is CancellationError {
            throw CancellationError()
        } catch {
            return .result(value: "", dialog: "Open Sesle to check your recording, provider and permissions.")
        }
    }
}
