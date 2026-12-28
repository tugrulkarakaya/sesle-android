import ActivityKit
import AppIntents
import Foundation

/// No note, transcript, app identity or credentials appear on the Lock Screen.
struct RecordingAttributes: ActivityAttributes {
    struct ContentState: Codable, Hashable {
        var end: Date
    }
    var token: String
    var start: Date
}

struct FinishSesle: LiveActivityIntent {
    static var title: LocalizedStringResource = "Stop recording"
    static var isDiscoverable: Bool = false
    @Parameter(title: "Recording") var token: String
    init() {}
    init(token: String) { self.token = token }

    @MainActor func perform() async throws -> some IntentResult {
        #if SESLE_APP
        Studio.shared.finishFromActivity(id: token)
        #endif
        return .result()
    }
}

@available(iOS 18.0, *)
struct ToggleSesle: AudioRecordingIntent, LiveActivityIntent {
    static var title: LocalizedStringResource = "Toggle Sesle"
    static var description = IntentDescription("Start or finish dictation using your Sesle keyboard.")
    static var authenticationPolicy: IntentAuthenticationPolicy { .requiresAuthentication }

    @MainActor func perform() async throws -> some IntentResult & ProvidesDialog {
        #if SESLE_APP
        do {
            try Studio.shared.toggleFromControl()
            if Studio.shared.recording { return .result(dialog: "Listening") }
            return .result(dialog: "Transcribing")
        } catch {}
        #endif
        return .result(dialog: "Set up the keyboard, microphone and Live Activities in Sesle first.")
    }
}
