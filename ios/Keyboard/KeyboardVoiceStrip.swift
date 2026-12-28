import UIKit
import SesleCore

/// A small status card at rest. Only an explicit result expands the reading area.
final class KeyboardVoiceStrip: UIView {
    var onCommand: ((KeyboardSession.Command, UUID) -> Void)?
    var onInsert: ((UUID, Int) -> Void)?
    var onClose: ((UUID) -> Void)?
    var onHide: (() -> Void)?
    var onResize: (() -> Void)?

    private let header = UIStackView()
    private let preview = UITextView()
    private let elapsed = UILabel()
    private var state: KeyboardSession?
    private var access: Bool?
    private var selection = 0
    private var finishing = false
    var expanded: Bool { state?.phase == .ready }

    override init(frame: CGRect) {
        super.init(frame: frame)
        backgroundColor = KeyColor.voice
        layer.cornerRadius = 17
        layer.cornerCurve = .continuous
        clipsToBounds = true
        header.axis = .horizontal
        header.alignment = .center
        header.spacing = 5
        addSubview(header)
        preview.backgroundColor = .clear
        preview.textColor = KeyColor.ink
        preview.font = UIFontMetrics(forTextStyle: .body)
            .scaledFont(for: .systemFont(ofSize: 17), maximumPointSize: 27)
        preview.adjustsFontForContentSizeCategory = true
        preview.isEditable = false
        preview.isSelectable = false
        preview.isScrollEnabled = true
        preview.showsVerticalScrollIndicator = true
        preview.dataDetectorTypes = []
        preview.textContainerInset = UIEdgeInsets(top: 2, left: 5, bottom: 6, right: 5)
        preview.isHidden = true
        addSubview(preview)
        elapsed.font = .monospacedDigitSystemFont(ofSize: 17, weight: .semibold)
        elapsed.textColor = KeyColor.ink
        elapsed.adjustsFontSizeToFitWidth = true
        elapsed.minimumScaleFactor = 0.75
    }

    required init?(coder: NSCoder) { fatalError("Programmatic keyboard") }

    override func layoutSubviews() {
        super.layoutSubviews()
        let height: CGFloat = expanded ? 46 : min(52, bounds.height)
        header.frame = CGRect(x: 7, y: expanded ? 2 : (bounds.height - height) / 2,
                              width: max(0, bounds.width - 14), height: height)
        preview.frame = CGRect(x: 4, y: header.frame.maxY, width: max(0, bounds.width - 8),
                               height: max(0, bounds.height - header.frame.maxY - 2))
    }

    private func text(_ value: String, size: CGFloat = 14, bold: Bool = false) -> UILabel {
        let label = UILabel()
        label.text = value
        label.font = .systemFont(ofSize: size, weight: bold ? .semibold : .regular)
        label.textColor = bold ? KeyColor.ink : KeyColor.muted
        label.numberOfLines = bold ? 1 : 2
        label.minimumScaleFactor = 0.78
        label.adjustsFontSizeToFitWidth = true
        label.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)
        return label
    }

    private func add(_ control: UIView, width: CGFloat) {
        control.translatesAutoresizingMaskIntoConstraints = false
        header.addArrangedSubview(control)
        control.widthAnchor.constraint(equalToConstant: width).isActive = true
        control.heightAnchor.constraint(equalToConstant: 44).isActive = true
    }

    private func action(_ label: KeyboardCopy, icon: String? = nil, selected: Bool = false,
                        tap: @escaping () -> Void) -> KeyboardButton {
        let button = KeyboardButton(icon == nil ? label.text : nil, symbol: icon, label: label.text,
                                    style: icon == nil ? .accent : selected ? .selected : .quiet)
        button.accessibilityTraits = selected ? [.button, .selected] : .button
        button.onTap(tap)
        add(button, width: icon == nil ? 80 : 44)
        return button
    }

    func clear() {
        access = nil
        state = nil
        preview.text = nil
        preview.isHidden = true
        header.arrangedSubviews.forEach { $0.removeFromSuperview() }
    }

    func display(_ incoming: KeyboardSession?, access enabled: Bool) {
        let value = enabled ? incoming : nil
        let waiting = value.map { $0.phase == .recording && Date() >= $0.deadline } ?? false
        if let value, value.phase == .recording {
            let count = Int(max(0, min(Date(), value.deadline).timeIntervalSince(value.started)))
            elapsed.text = String(format: "%d:%02d", count / 60, count % 60)
        }
        guard state != value || access != enabled || finishing != waiting else { return }
        clear()
        state = value
        finishing = waiting
        access = enabled
        selection = 0
        if let value {
            switch value.phase {
            case .recording where !waiting: recording(value)
            case .recording, .processing:
                let indicator = UIActivityIndicatorView(style: .medium)
                indicator.startAnimating()
                add(indicator, width: 42)
                let status: KeyboardCopy = value.composing ? .writing : .processing
                header.addArrangedSubview(text(status.text, size: 16, bold: true))
                hideButton()
            case .ready: results(value)
            }
        } else {
            let mark = UIImageView(image: UIImage(systemName: "waveform"))
            mark.backgroundColor = KeyColor.deep
            mark.tintColor = KeyColor.coral
            mark.contentMode = .center
            mark.layer.cornerRadius = 22
            add(mark, width: 44)
            let hint: KeyboardCopy = enabled ? .idle : .limited
            let stack = UIStackView(arrangedSubviews: [
                text("Sesle", size: 14, bold: true), text(hint.text, size: 13)
            ])
            stack.axis = .vertical
            stack.spacing = 1
            header.addArrangedSubview(stack)
            hideButton()
        }
        setNeedsLayout()
        onResize?()
    }

    private func hideButton() {
        _ = action(.hide, icon: "keyboard.chevron.compact.down") { [weak self] in self?.onHide?() }
    }

    private func recording(_ session: KeyboardSession) {
        let id = session.id
        let cancel = action(.cancel, icon: "xmark") { [weak self] in self?.onCommand?(.cancel, id) }
        cancel.isEnabled = session.pending == nil || session.pending == .compose
        let mode: KeyboardCopy = session.composing || session.pending == .compose ? .compose : .recording
        let status = text(mode.text, size: 13, bold: true)
        status.textColor = KeyColor.live
        let stack = UIStackView(arrangedSubviews: [status, elapsed])
        stack.axis = .vertical
        stack.spacing = 1
        header.addArrangedSubview(stack)
        let spark = action(.compose, icon: "sparkles", selected: session.composing) { [weak self] in
            self?.onCommand?(.compose, id)
        }
        spark.isEnabled = !session.composing && session.pending == nil
        let stop = action(.finish) { [weak self] in self?.onCommand?(.finish, id) }
        stop.isEnabled = session.pending == nil
    }

    private func results(_ session: KeyboardSession) {
        let id = session.id
        if session.results.count == 2 {
            var labels = session.results.map { $0.language.uppercased() }
            if labels[0] == labels[1] || labels.contains("") { labels = ["1", "2"] }
            let picker = UISegmentedControl(items: labels)
            picker.selectedSegmentIndex = 0
            picker.selectedSegmentTintColor = KeyColor.mint
            picker.setTitleTextAttributes([.foregroundColor: KeyColor.ink], for: .normal)
            picker.setTitleTextAttributes([.foregroundColor: KeyColor.ink], for: .selected)
            picker.addAction(UIAction { [weak self, weak picker] _ in
                guard let self, let index = picker?.selectedSegmentIndex,
                      self.state?.id == id else { return }
                self.showSelection(index)
            }, for: .valueChanged)
            header.addArrangedSubview(picker)
        } else {
            let language = session.results[0].language
            let title = KeyboardCopy.locale.localizedString(forLanguageCode: language) ?? KeyboardCopy.result.text
            header.addArrangedSubview(text("  " + title, size: 16, bold: true))
        }
        _ = action(.insert) { [weak self] in
            guard let self, self.state?.id == id else { return }
            self.onInsert?(id, self.selection)
        }
        _ = action(.close, icon: "xmark") { [weak self] in self?.onClose?(id) }
        showSelection(0)
    }

    private func showSelection(_ index: Int) {
        guard let state, state.results.indices.contains(index) else { return }
        selection = index
        preview.isHidden = false
        preview.text = state.results[index].text
        preview.setContentOffset(.zero, animated: false)
    }
}
