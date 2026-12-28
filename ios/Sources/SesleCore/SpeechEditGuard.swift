import Foundation

/// A conservative local check. Rejection keeps the original transcript available to the caller.
enum SpeechEditGuard {
    private static let figures = try! NSRegularExpression(
        pattern: #"[+−-]?\p{Nd}+(?:[.,:/-]\p{Nd}+)*|[\p{Sc}%‰]|(?<=\p{Nd})\h*[ap]\.?m\.?\b"#,
        options: .caseInsensitive)
    private static let literals = try! NSRegularExpression(
        pattern: #"(?:https?://|www\.)[^\s]+|(?<!\S)[^\s@]+@[^\s@]+"#, options: .caseInsensitive)
    private static let symbols = try! NSRegularExpression(pattern: #"[\p{Sm}\p{So}@#&]"#)
    private static let tokens = try! NSRegularExpression(
        pattern: #"[\p{L}\p{M}\p{N}]+(?:'[\p{L}\p{M}]+)*"#)
    private static let protected = try! NSRegularExpression(pattern: """
        ^(?:no|not|never|cannot|.*n't|maybe|perhaps|or|possibly|very|really|without|\
        nicht|kein(?:e|en|em|er|es)?|niemals|non|pas|jamais|nunca|não|sin|senza|niet|geen|nooit|\
        hay\u{131}r|de\u{11f}il.*|yok|asla|belki|.*m(?:[iu\u{131}ü]yor|[ae]y[ae]c[ae]|ad\u{131}|edi|[ae][zm]).*|\
        zero|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|thirteen|fourteen|\
        fifteen|sixteen|seventeen|eighteen|nineteen|twenty|thirty|forty|fifty|sixty|seventy|\
        eighty|ninety|hundred|thousand|million|am|pm)$
        """)
    private static let fillers: Set<String> = ["um", "umm", "uh", "uhh", "erm", "hmm", "eee", "\u{131}\u{131}\u{131}"]

    private static func matches(_ expression: NSRegularExpression, _ text: String) -> [String] {
        let input = text as NSString
        return expression.matches(in: text, range: NSRange(location: 0, length: input.length))
            .map { input.substring(with: $0.range) }
    }

    private static func words(_ text: String) -> [String] {
        let normalized = text.lowercased().replacingOccurrences(of: "’", with: "'")
            .replacingOccurrences(of: "i\u{0307}", with: "i")
        return matches(tokens, normalized).filter { !fillers.contains($0) }
    }

    private static func sensitive(_ word: String) -> Bool {
        word.contains(where: \.isNumber) || protected.firstMatch(
            in: word, range: NSRange(location: 0, length: word.utf16.count)) != nil
    }

    static func accepts(_ original: String, _ edited: String) -> Bool {
        let size = original.utf16.count
        guard size <= 32_768, edited.utf16.count <= size + max(4, size / 3),
              matches(figures, original.lowercased()) == matches(figures, edited.lowercased()),
              matches(symbols, original) == matches(symbols, edited),
              matches(literals, original) == matches(literals, edited) else { return false }
        let source = words(original)
        let result = words(edited)
        guard !result.isEmpty, source.count >= result.count else { return false }
        var index = 0
        var corrections = 0
        for i in source.indices {
            let word = source[i]
            if index < result.count, word == result[index] { index += 1; continue }
            if i > 0, word == source[i - 1], !sensitive(word), source.count - i > result.count - index {
                continue // Only remove an immediately repeated word.
            }
            guard index < result.count, corrections < min(12, source.count / 6 + 1),
                  !sensitive(word), !sensitive(result[index]), typo(word, result[index]) else { return false }
            corrections += 1
            index += 1
        }
        return index == result.count
    }

    /// Permit one internal typo in a longer word. Avoid a quadratic full-transcript distance calculation.
    private static func typo(_ first: String, _ second: String) -> Bool {
        let a = Array(first), b = Array(second)
        guard min(a.count, b.count) >= 5, a.first == b.first, a.last == b.last,
              abs(a.count - b.count) <= 1 else { return false }
        let start = zip(a, b).prefix(while: ==).count
        if a.count == b.count {
            if a.dropFirst(start + 1).elementsEqual(b.dropFirst(start + 1)) { return true }
            return start + 1 < a.count && a[start] == b[start + 1] && a[start + 1] == b[start] &&
                a.dropFirst(start + 2).elementsEqual(b.dropFirst(start + 2))
        }
        return a.dropFirst(start + (a.count > b.count ? 1 : 0))
            .elementsEqual(b.dropFirst(start + (b.count > a.count ? 1 : 0)))
    }
}
