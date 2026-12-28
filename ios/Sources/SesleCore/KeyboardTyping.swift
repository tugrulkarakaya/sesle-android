import Foundation

/// Local key state only. Nothing here needs the host field's surrounding text.
public struct KeyboardTyping: Sendable {
    public enum Language: String, Sendable { case english = "en", turkish = "tr" }
    public enum Page: Sendable { case letters, numbers, symbols }
    public enum Shift: Sendable { case off, once, locked }

    public private(set) var language: Language
    public private(set) var page: Page = .letters
    public private(set) var shift: Shift = .off
    private var lastShift: TimeInterval?
    private var sentenceEnd = false
    private var capitalize = true
    private var numericField = false

    public init(language: Language) {
        self.language = language
    }

    public var rows: [[String]] {
        let lines: [String]
        switch page {
        case .letters:
            lines = language == .turkish ? ["qwertyu\u{0131}op\u{011F}\u{00FC}", "asdfghjkl\u{015F}i", "zxcvbnm\u{00F6}\u{00E7}"] :
                ["qwertyuiop", "asdfghjkl", "zxcvbnm"]
        case .numbers:
            lines = ["1234567890", "-/:;()$&@\"", ".,?!'"]
        case .symbols:
            lines = ["[]{}#%^*+=", "_\\|~<>\u{20AC}\u{00A3}\u{00A5}\u{20BA}", ".,?!\""]
        }
        let locale = Locale(identifier: language.rawValue)
        return lines.map { line in line.map { character in
            let key = String(character)
            return page == .letters && shift != .off ? key.uppercased(with: locale) : key
        } }
    }

    public mutating func begin(capitalize: Bool, numeric: Bool) {
        self.capitalize = capitalize
        numericField = numeric
        page = numeric ? .numbers : .letters
        shift = capitalize && !numeric ? .once : .off
        invalidateCursor()
    }

    public mutating func invalidateCursor() {
        lastShift = nil
        sentenceEnd = false
    }

    public mutating func switchLanguage() {
        language = language == .english ? .turkish : .english
        page = .letters
        invalidateCursor()
    }

    public mutating func togglePage() {
        page = page == .letters ? .numbers : .letters
        lastShift = nil
    }

    public mutating func tapShift(at time: TimeInterval) {
        guard page == .letters else {
            page = page == .numbers ? .symbols : .numbers
            return
        }
        if let previous = lastShift, (0...0.35).contains(time - previous), shift != .locked {
            shift = .locked
            lastShift = nil
        } else {
            shift = shift == .off ? .once : .off
            lastShift = time
        }
    }

    /// Called only for this keyboard's own keys. A dictated result bypasses this method.
    public mutating func typed(_ key: String) {
        lastShift = nil
        if shift == .once && key.first?.isLetter == true { shift = .off }
        if key == " " || key == "\n" {
            if !numericField { page = .letters }
            if capitalize && (sentenceEnd || key == "\n") && shift != .locked { shift = .once }
        }
        sentenceEnd = [".", "!", "?"].contains(key)
    }

    /// Carry sub-character motion forward so small movements do not jump the cursor.
    public static func cursorOffset(distance: Double) -> Int {
        guard distance.isFinite else { return 0 }
        return Int(max(-16, min(16, distance / 9)))
    }
}
