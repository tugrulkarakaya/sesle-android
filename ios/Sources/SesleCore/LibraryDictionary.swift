import Foundation

/// Normalized matching uses UTF-16 offsets into the untouched transcript, just like Android.
enum LibraryDictionary {
    private static let protected = try! NSRegularExpression(pattern: #"(?:https?://|www\.)[^ ]+|(?<![^ ])[^ ]+@[^ ]+"#)
    private static let punctuation = CharacterSet(charactersIn: ".!?。！？")
    private static let dotless: Unicode.Scalar = "\u{131}"

    private struct Folded {
        var text = ""
        var offsets = [0]

        init(_ source: String, turkish: Bool = false) {
            var iterator = source.unicodeScalars.makeIterator()
            var current = iterator.next()
            var position = 0
            while let scalar = current {
                current = iterator.next()
                position += scalar.utf16.count
                let unit: Unicode.Scalar
                if scalar.properties.isWhitespace || (0x1c...0x1f).contains(scalar.value) {
                    if text.unicodeScalars.last == " " {
                        offsets[offsets.count - 1] = position
                        continue
                    }
                    unit = " "
                } else if scalar == "i" || scalar == "I" || scalar == "\u{130}" {
                    if current == "\u{307}" {
                        unit = "i"
                        position += 1
                        current = iterator.next()
                    } else {
                        unit = scalar == "I" ? (turkish ? dotless : "I") : "i"
                    }
                } else if scalar == dotless || scalar.value > 0xffff {
                    unit = scalar
                } else {
                    let upper = scalar.properties.uppercaseMapping.unicodeScalars
                    let normalized = upper.count == 1 ? upper.first! : scalar
                    let lower = normalized.properties.lowercaseMapping.unicodeScalars
                    unit = lower.count == 1 ? lower.first! : normalized
                }
                text.unicodeScalars.append(unit)
                if unit.utf16.count == 2 { offsets.append(position - 1) }
                offsets.append(position)
            }
        }
    }

    private struct Key {
        let text: String
        let bucket: [UInt16]

        init(_ raw: String) {
            text = Folded(raw).text.trimmingCharacters(in: .whitespaces)
            bucket = text.utf16.map { $0 == 0x49 || $0 == 0x131 ? 0x69 : $0 }
        }

        func matches(_ other: Self) -> Bool {
            guard bucket == other.bucket else { return false }
            for (left, right) in zip(text.utf16, other.text.utf16) {
                if left != right && left != 0x49 && right != 0x49 { return false }
            }
            return true
        }

        var pattern: String {
            var result = ""
            for ch in text.unicodeScalars {
                switch ch {
                case "i": result += "[iI]"
                case dotless: result += "[I\u{131}]"
                case "I": result += "[iI\u{131}]"
                default: result += NSRegularExpression.escapedPattern(for: String(ch))
                }
            }
            return result
        }
    }

    private static func forms(_ item: LibraryPhrase) -> [Key] {
        let first = Key(item.trigger)
        guard !item.snippet else { return [first] }
        let second = Key(item.value)
        if first.text.utf8.elementsEqual(second.text.utf8) { return [first] }
        if first.matches(second) {
            if !first.text.utf8.contains(0x49) { return [first] }
            if !second.text.utf8.contains(0x49) { return [second] }
        }
        return [first, second]
    }

    private static func validKey(_ key: String) -> Bool {
        var letterOrDigit = false
        for scalar in key.unicodeScalars {
            switch scalar.properties.generalCategory {
            case .control, .format: return false
            case .uppercaseLetter, .lowercaseLetter, .titlecaseLetter, .modifierLetter, .otherLetter, .decimalNumber:
                if scalar.value <= 0xffff { letterOrDigit = true }
            default: break
            }
        }
        return letterOrDigit && key == key.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    static func validate(_ items: [LibraryPhrase]) throws {
        let snippets = items.filter(\.snippet).count
        guard snippets <= 200, items.count - snippets <= 200 else { throw LibraryError.limitExceeded }
        var used = [[UInt16]: [Key]]()
        for item in items {
            guard item.trigger.utf16.count <= 60, item.value.utf16.count <= (item.snippet ? 4000 : 60) else {
                throw LibraryError.limitExceeded
            }
            guard validKey(item.trigger), !item.value.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
                  item.snippet || validKey(item.value) else { throw LibraryError.invalidData }
            let keys = forms(item)
            for key in keys where used[key.bucket]?.contains(where: key.matches) == true {
                throw LibraryError.phraseConflict
            }
            for key in keys { used[key.bucket, default: []].append(key) }
        }
    }

    static func additions(local: [LibraryPhrase], incoming: [LibraryPhrase]) -> [LibraryPhrase] {
        var used = [[UInt16]: [Key]]()
        for item in local {
            for key in forms(item) { used[key.bucket, default: []].append(key) }
        }
        var counts = Dictionary(grouping: local, by: \.snippet).mapValues(\.count)
        return incoming.filter { item in
            guard counts[item.snippet, default: 0] < 200 else { return false }
            for key in forms(item) where used[key.bucket]?.contains(where: key.matches) == true { return false }
            counts[item.snippet, default: 0] += 1
            return true
        }
    }

    static func search(_ items: [LibraryPhrase], query: String) -> [LibraryPhrase] {
        let key = Key(query)
        guard !key.text.isEmpty else { return items }
        guard let regex = try? NSRegularExpression(pattern: key.pattern) else { return [] }
        return items.filter { item in
            let fields = forms(item).map(\.text) + (item.snippet ? [Folded(item.value).text] : [])
            return fields.contains { regex.firstMatch(in: $0, range: NSRange(location: 0, length: $0.utf16.count)) != nil }
        }
    }

    static func expand(_ items: [LibraryPhrase], in input: String, turkish: Bool, original: String? = nil) -> String {
        guard !items.isEmpty, !input.isEmpty else { return input }
        let folded = Folded(input, turkish: turkish)
        let alternatives = items.flatMap { item in forms(item).map { ($0, item) } }
            .sorted { $0.0.bucket.count > $1.0.bucket.count }
        let groups = Dictionary(grouping: alternatives, by: { $0.0.bucket })
        func resolve(_ text: String) -> LibraryPhrase? {
            let key = Key(text)
            guard let group = groups[key.bucket] else { return nil }
            var match: LibraryPhrase?
            for (form, item) in group where form.matches(key) {
                if let match, match != item { return nil }
                match = item
            }
            return match
        }

        func wholeSnippet(_ text: String) -> String? {
            var whole = text.trimmingCharacters(in: .whitespaces)
            while let last = whole.unicodeScalars.last, punctuation.contains(last) {
                whole.unicodeScalars.removeLast()
            }
            whole = whole.trimmingCharacters(in: .whitespaces)
            guard whole.utf16.count <= 60, let item = resolve(whole), item.snippet,
                  protected.firstMatch(in: whole, range: NSRange(location: 0, length: whole.utf16.count)) == nil else {
                return nil
            }
            return item.value
        }
        if let original, let snippet = wholeSnippet(Folded(original, turkish: turkish).text) { return snippet }
        if let snippet = wholeSnippet(folded.text) { return snippet }

        let searchable = NSMutableString(string: folded.text)
        let range = NSRange(location: 0, length: searchable.length)
        for span in protected.matches(in: folded.text, range: range) {
            searchable.replaceCharacters(in: span.range, with: String(repeating: "\0", count: span.range.length))
        }
        let word = #"[\p{L}\p{M}\p{N}_]"#
        let keys = alternatives.map { $0.0.pattern }.joined(separator: "|")
        let pattern = "(?<!\(word))(?:\(keys))(?!\(word)|['’]t(?!\(word)))"
        guard let regex = try? NSRegularExpression(pattern: pattern) else { return input }
        let source = input as NSString
        let output = NSMutableString(capacity: source.length)
        var start = 0
        for span in regex.matches(in: searchable as String, range: range) where span.range.length > 0 {
            guard let item = resolve(searchable.substring(with: span.range)) else { continue }
            let head = folded.offsets[span.range.location]
            var end = folded.offsets[NSMaxRange(span.range)]
            guard head >= start else { continue }
            if let last = item.value.unicodeScalars.last, punctuation.contains(last),
               end < source.length, source.character(at: end) == 46 { end += 1 }
            output.append(source.substring(with: NSRange(location: start, length: head - start)))
            output.append(item.value)
            if output.length > 32_768 { return input }
            start = end
        }
        guard start > 0, output.length + source.length - start <= 32_768 else { return input }
        output.append(source.substring(from: start))
        return output as String
    }
}
