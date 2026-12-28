import UIKit
import SesleCore

/// A text keyboard even without Full Access. The containing app owns every recording.
final class KeyboardViewController: UIInputViewController {
    private var typing = KeyboardTyping(language:
        KeyboardCopy.locale.language.languageCode?.identifier == "tr" ? .turkish : .english)
    private let voice = KeyboardVoiceStrip()
    private var lines: [KeyLine] = []
    private var printable: [[KeyboardButton]] = []
    private weak var shiftKey: KeyboardButton?
    private var height: NSLayoutConstraint?
    private var document: UUID?
    private var trackOrigin: CGFloat = 0
    private var repeating: Timer?
    private var pollTimer: Timer?
    private let reader = DispatchQueue(label: "Sesle.Keyboard.Reader", qos: .userInitiated)
    private var generation = 0
    private var polling = false

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = KeyColor.base
        inputView?.allowsSelfSizing = true
        view.addSubview(voice)
        voice.onHide = { [weak self] in self?.dismissKeyboard() }
        voice.onResize = { [weak self] in self?.view.setNeedsLayout() }
        voice.onCommand = { [weak self] command, id in
            guard let self, self.voiceAllowed else { return }
            VoiceBridge.request(command, id: id)
            self.reloadVoice()
        }
        voice.onClose = { [weak self] id in
            guard let self, self.voiceAllowed else { return }
            VoiceBridge.clear(id)
            self.reloadVoice()
        }
        voice.onInsert = { [weak self] id, index in self?.insertResult(id: id, index: index) }
        let constraint = view.heightAnchor.constraint(equalToConstant: 270)
        constraint.priority = UILayoutPriority(999)
        constraint.isActive = true
        height = constraint
    }

    override func viewWillAppear(_ animated: Bool) {
        super.viewWillAppear(animated)
        configureForField()
    }

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        pollTimer?.invalidate()
        pollTimer = Timer.scheduledTimer(timeInterval: 0.5, target: self,
                                         selector: #selector(refreshVoice), userInfo: nil, repeats: true)
        pollTimer?.tolerance = 0.08
        refreshVoice()
    }

    override func viewWillDisappear(_ animated: Bool) {
        pollTimer?.invalidate()
        pollTimer = nil
        stopDeleting()
        generation += 1
        document = nil
        voice.clear()
        super.viewWillDisappear(animated)
    }

    override func textDidChange(_ textInput: UITextInput?) {
        super.textDidChange(textInput)
        if isViewLoaded && view.window != nil && document != textDocumentProxy.documentIdentifier {
            configureForField()
        }
    }

    private func configureForField() {
        let proxy = textDocumentProxy
        document = proxy.documentIdentifier
        let kind = proxy.keyboardType ?? .default
        let numeric: Bool = [.numberPad, .decimalPad, .phonePad, .asciiCapableNumberPad,
                             .numbersAndPunctuation].contains(kind)
        let capitalize = proxy.autocapitalizationType != UITextAutocapitalizationType.none &&
            ![UIKeyboardType.URL, .emailAddress, .asciiCapable, .webSearch].contains(kind)
        typing.begin(capitalize: capitalize, numeric: numeric)
        rebuild()
        voice.clear()
        reloadVoice()
    }

    // No text before or after the cursor, selected text or clipboard is inspected.
    private var voiceAllowed: Bool {
        hasFullAccess && textDocumentProxy.isSecureTextEntry != true
    }

    private func reloadVoice() {
        generation += 1
        polling = false
        refreshVoice()
    }

    @objc private func refreshVoice() {
        guard voiceAllowed else {
            voice.display(nil, access: false)
            return
        }
        guard !polling, document != nil else { return }
        polling = true
        let token = generation
        reader.async { [weak self] in
            let snapshot = VoiceBridge.snapshot()
            DispatchQueue.main.async { [weak self] in
                guard let self, token == self.generation else { return }
                self.polling = false
                guard self.document != nil, self.document == self.textDocumentProxy.documentIdentifier else { return }
                self.voice.display(snapshot, access: self.voiceAllowed)
            }
        }
    }

    private func insertResult(id: UUID, index: Int) {
        guard KeyboardSession.permitsInsertion(previewDocument: document,
                                               currentDocument: textDocumentProxy.documentIdentifier,
                                               fullAccess: hasFullAccess, secure: textDocumentProxy.isSecureTextEntry == true),
              let text = VoiceBridge.consume(id: id, index: index),
              document == textDocumentProxy.documentIdentifier else {
            UIAccessibility.post(notification: .announcement, argument: KeyboardCopy.unavailable.text)
            reloadVoice()
            return
        }
        voice.clear()
        typing.invalidateCursor()
        textDocumentProxy.insertText(text)
        reloadVoice()
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        let insets = view.safeAreaInsets
        let width = view.bounds.width - insets.left - insets.right
        guard width > 0 else { return }
        let compact = traitCollection.verticalSizeClass == .compact
        let wide = width >= 650 && !compact
        let row: CGFloat = compact ? 39 : wide ? 60 : 50
        let top: CGFloat = voice.expanded ? (compact ? 94 : wide ? 148 : 126) : (compact ? 55 : 68)
        let target = top + 4 * row + 5 + insets.top + insets.bottom
        if height?.constant != target { height?.constant = target }
        let x = insets.left + 2
        let w = width - 4
        let stripWidth = min(630, w - 8)
        voice.frame = CGRect(x: x + (w - stripWidth) / 2, y: insets.top + 4,
                             width: stripWidth, height: top - 7)
        let actual = min(row, max(30, (view.bounds.height - insets.top - insets.bottom - top - 5) / 4))
        for (index, line) in lines.enumerated() {
            line.frame = CGRect(x: x, y: insets.top + top + CGFloat(index) * actual,
                                width: w, height: actual)
        }
    }

    private func rebuild() {
        stopDeleting()
        lines.forEach { $0.removeFromSuperview() }
        lines = (0..<4).map { _ in KeyLine() }
        lines.forEach { view.addSubview($0) }
        printable = []
        let rows = typing.rows
        lines[1].gutter = CGFloat(rows[0].count - rows[1].count) / 2
        let shift = KeyboardButton()
        shift.onTap { [weak self] in
            guard let self else { return }
            self.typing.tapShift(at: ProcessInfo.processInfo.systemUptime)
            self.refreshKeys()
        }
        shiftKey = shift
        lines[2].add(shift, weight: 1.5)
        for (index, keys) in rows.enumerated() {
            let buttons = keys.map { letter in
                let key = KeyboardButton(letter, style: .letter)
                key.onTap { [weak self, weak key] in
                    if let value = key?.title(for: .normal) { self?.type(value) }
                }
                lines[index].add(key)
                return key
            }
            printable.append(buttons)
        }
        let delete = KeyboardButton(symbol: "delete.left", label: KeyboardCopy.delete.text)
        delete.addTarget(self, action: #selector(startDeleting), for: .touchDown)
        delete.addTarget(self, action: #selector(stopDeleting),
                         for: [.touchUpInside, .touchUpOutside, .touchDragExit, .touchCancel])
        delete.onAccessibilityTap = { [weak self] in self?.deleteCharacter() }
        lines[2].add(delete, weight: 1.5)
        bottomRow(lines[3])
        refreshKeys()
        view.setNeedsLayout()
    }

    private func refreshKeys() {
        for (buttons, values) in zip(printable, typing.rows) {
            for (key, value) in zip(buttons, values) {
                key.setTitle(value, for: .normal)
                key.accessibilityLabel = value
            }
        }
        guard let shiftKey else { return }
        if typing.page == .letters {
            let locked = typing.shift == .locked
            shiftKey.setSymbol(locked ? "capslock.fill" : typing.shift == .once ? "shift.fill" : "shift")
            shiftKey.accessibilityLabel = locked ? KeyboardCopy.lock.text : KeyboardCopy.shift.text
            shiftKey.accessibilityTraits = typing.shift == .off ? .keyboardKey : [.keyboardKey, .selected]
        } else {
            let numeric = typing.page == .numbers
            shiftKey.setTitle(numeric ? "#+=" : "123", for: .normal)
            shiftKey.accessibilityLabel = numeric ? KeyboardCopy.symbols.text : KeyboardCopy.numbers.text
        }
    }

    private func bottomRow(_ row: KeyLine) {
        let letters = typing.page == .letters
        let page = KeyboardButton(letters ? "123" : "ABC",
                                  label: letters ? KeyboardCopy.numbers.text : KeyboardCopy.letters.text)
        page.onTap { [weak self] in self?.typing.togglePage(); self?.rebuild() }
        row.add(page, weight: 1.1)

        let globe = KeyboardButton(symbol: "globe", label: KeyboardCopy.switchKeyboard.text)
        globe.accessibilityHint = KeyboardCopy.holdGlobe.text
        globe.addTarget(self, action: #selector(handleInputModeList(from:with:)), for: .allTouchEvents)
        globe.onAccessibilityTap = { [weak self] in self?.advanceToNextInputMode() }
        row.add(globe)

        let target: KeyboardTyping.Language = typing.language == .english ? .turkish : .english
        let language = KeyboardButton(target.rawValue.uppercased(),
                                      label: KeyboardCopy.locale.localizedString(forLanguageCode: target.rawValue))
        language.onTap { [weak self] in self?.typing.switchLanguage(); self?.rebuild() }
        row.add(language)

        let space = KeyboardButton(KeyboardCopy.space.text, style: .letter)
        space.titleLabel?.font = .systemFont(ofSize: 15)
        space.accessibilityHint = KeyboardCopy.glide.text
        space.accessibilityCustomActions = [
            UIAccessibilityCustomAction(name: KeyboardCopy.left.text, target: self, selector: #selector(moveLeft)),
            UIAccessibilityCustomAction(name: KeyboardCopy.right.text, target: self, selector: #selector(moveRight))
        ]
        space.onTap { [weak self] in self?.type(" ") }
        let hold = UILongPressGestureRecognizer(target: self, action: #selector(glide(_:)))
        hold.minimumPressDuration = 0.28
        hold.allowableMovement = 24
        hold.cancelsTouchesInView = true
        space.addGestureRecognizer(hold)
        row.add(space, weight: 2.7)

        let punctuation = textDocumentProxy.keyboardType == .emailAddress ? "@" : "."
        let dot = KeyboardButton(punctuation, style: .letter)
        dot.onTap { [weak self] in self?.type(punctuation) }
        row.add(dot, weight: 0.92)

        let key: (String, KeyboardCopy)
        switch textDocumentProxy.returnKeyType ?? .default {
        case .search, .google, .yahoo: key = ("magnifyingglass", .search)
        case .send: key = ("paperplane.fill", .send)
        case .go, .next, .continue: key = ("arrow.right", .next)
        case .done: key = ("checkmark", .done)
        default: key = ("return", .enter)
        }
        let enter = KeyboardButton(symbol: key.0, label: key.1.text, style: .selected)
        enter.onTap { [weak self] in self?.type("\n") }
        row.add(enter, weight: 1.23)
    }

    private func type(_ value: String) {
        let page = typing.page
        let shift = typing.shift
        typing.typed(value)
        if page != typing.page { rebuild() }
        else if shift != typing.shift { refreshKeys() }
        textDocumentProxy.insertText(value)
    }

    private func deleteCharacter() {
        typing.invalidateCursor()
        textDocumentProxy.deleteBackward()
    }

    @objc private func startDeleting() {
        stopDeleting()
        deleteCharacter()
        repeating = Timer.scheduledTimer(timeInterval: 0.39, target: self,
                                          selector: #selector(repeatDelete), userInfo: nil, repeats: false)
    }

    @objc private func repeatDelete() {
        deleteCharacter()
        repeating = Timer.scheduledTimer(timeInterval: 0.085, target: self,
                                          selector: #selector(deleteTick), userInfo: nil, repeats: true)
    }

    @objc private func deleteTick() { deleteCharacter() }

    @objc private func stopDeleting() {
        repeating?.invalidate()
        repeating = nil
    }

    @objc private func moveLeft() -> Bool { move(-1); return true }
    @objc private func moveRight() -> Bool { move(1); return true }

    private func move(_ offset: Int) {
        typing.invalidateCursor()
        textDocumentProxy.adjustTextPosition(byCharacterOffset: offset)
    }

    @objc private func glide(_ recognizer: UILongPressGestureRecognizer) {
        let x = recognizer.location(in: view).x
        if recognizer.state == .began {
            trackOrigin = x
        } else if recognizer.state == .changed {
            let step = KeyboardTyping.cursorOffset(distance: Double(x - trackOrigin))
            if step != 0 {
                move(step)
                trackOrigin += CGFloat(step) * 9
            }
        }
    }
}
