import Foundation

/// The extension has its own lifecycle and does not read the containing app's preferences.
enum KeyboardCopy: String {
    case idle, limited, recording, compose, finish, cancel, processing, writing, result, insert, close
    case switchKeyboard, holdGlobe, hide, shift, lock, delete, space, glide, left, right
    case letters, numbers, symbols, enter, send, done, search, next, unavailable

    static var locale: Locale {
        Locale(identifier: Bundle.main.preferredLocalizations.first ?? "en")
    }

    var text: String {
        Bundle.main.localizedString(forKey: rawValue, value: fallback, table: "Keyboard")
    }

    private var fallback: String {
        switch self {
        case .idle: return "Start in Sesle or use your Action button."
        case .limited: return "Typing works. Enable Full Access for voice results."
        case .recording: return "Recording"
        case .compose: return "Compose"
        case .finish: return "Finish"
        case .cancel: return "Cancel recording"
        case .processing: return "Transcribing…"
        case .writing: return "Writing…"
        case .result: return "Result"
        case .insert: return "Insert"
        case .close: return "Discard result"
        case .switchKeyboard: return "Next keyboard"
        case .holdGlobe: return "Hold for all keyboards"
        case .hide: return "Hide keyboard"
        case .shift: return "Shift"
        case .lock: return "Caps Lock"
        case .delete: return "Delete"
        case .space: return "space"
        case .glide: return "Hold and slide to move the cursor"
        case .left: return "Move left"
        case .right: return "Move right"
        case .letters: return "Letters"
        case .numbers: return "Numbers"
        case .symbols: return "Symbols"
        case .enter: return "Return"
        case .send: return "Send"
        case .done: return "Done"
        case .search: return "Search"
        case .next: return "Next"
        case .unavailable: return "Result unavailable. Check Sesle."
        }
    }
}
