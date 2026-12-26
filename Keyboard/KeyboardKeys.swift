import UIKit

enum KeyColor {
    private static func color(_ light: Int, _ dark: Int) -> UIColor {
        UIColor { traits in
            let rgb = traits.userInterfaceStyle == .dark ? dark : light
            return UIColor(red: CGFloat((rgb >> 16) & 255) / 255,
                           green: CGFloat((rgb >> 8) & 255) / 255,
                           blue: CGFloat(rgb & 255) / 255, alpha: 1)
        }
    }

    static let base = color(0xE6EBE8, 0x17211F)
    static let key = color(0xFFFFFF, 0x394441)
    static let function = color(0xCCD9D4, 0x273431)
    static let ink = color(0x102F2C, 0xF6FAF8)
    static let muted = color(0x425F58, 0xC1D1CA)
    static let voice = color(0xF9FBF8, 0x202E2B)
    static let deep = color(0x103631, 0x103631)
    static let coral = color(0xFF9374, 0xFF9B7C)
    static let mint = color(0xC1ECDD, 0x345B50)
    static let pressed = color(0xBEDCCA, 0x4C685F)
    static let live = color(0xB23523, 0xFFAA8C)
}

/// The rounded keycap is inset. The entire cell, including the gap, accepts touches.
final class KeyboardButton: UIButton {
    enum Style { case letter, modifier, accent, quiet, selected }
    private let cap = UIView()
    private let style: Style
    var onAccessibilityTap: (() -> Void)?

    init(_ title: String? = nil, symbol: String? = nil, label: String? = nil, style: Style = .modifier) {
        self.style = style
        super.init(frame: .zero)
        cap.isUserInteractionEnabled = false
        cap.layer.cornerCurve = .continuous
        cap.layer.cornerRadius = style == .letter || style == .modifier ? 7 : 13
        if style == .letter || style == .modifier {
            cap.layer.shadowColor = UIColor.black.cgColor
            cap.layer.shadowOpacity = 0.22
            cap.layer.shadowOffset = CGSize(width: 0, height: 1)
            cap.layer.shadowRadius = 0
        }
        insertSubview(cap, at: 0)
        titleLabel?.font = .systemFont(ofSize: style == .letter ? 23 : 15,
                                       weight: style == .letter ? .regular : .semibold)
        titleLabel?.adjustsFontSizeToFitWidth = true
        titleLabel?.minimumScaleFactor = 0.55
        titleLabel?.lineBreakMode = .byClipping
        setTitle(title, for: .normal)
        if let symbol { setSymbol(symbol) }
        accessibilityLabel = label ?? title
        accessibilityTraits = .keyboardKey
        refresh()
    }

    required init?(coder: NSCoder) { fatalError("Programmatic keyboard") }

    func setSymbol(_ name: String) {
        let configuration = UIImage.SymbolConfiguration(pointSize: 18, weight: .medium)
        setImage(UIImage(systemName: name, withConfiguration: configuration), for: .normal)
    }

    override var isHighlighted: Bool { didSet { refresh() } }
    override var isEnabled: Bool { didSet { alpha = isEnabled ? 1 : 0.52 } }

    private func refresh() {
        let fill: UIColor
        switch style {
        case .letter: fill = KeyColor.key
        case .modifier: fill = KeyColor.function
        case .accent: fill = KeyColor.coral
        case .quiet: fill = .clear
        case .selected: fill = KeyColor.mint
        }
        cap.backgroundColor = isHighlighted ? KeyColor.pressed : fill
        let text = style == .accent && !isHighlighted ? KeyColor.deep : KeyColor.ink
        setTitleColor(text, for: .normal)
        tintColor = text
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        let gap: CGFloat = bounds.width < 33 ? 1.5 : 2.5
        cap.frame = bounds.insetBy(dx: gap, dy: 3)
        sendSubviewToBack(cap)
    }

    override func accessibilityActivate() -> Bool {
        if let onAccessibilityTap { onAccessibilityTap(); return true }
        return super.accessibilityActivate()
    }

    func onTap(_ body: @escaping () -> Void) {
        addAction(UIAction { _ in body() }, for: .touchUpInside)
    }
}

final class KeyLine: UIView {
    private var keys: [(button: KeyboardButton, weight: CGFloat)] = []
    var gutter: CGFloat = 0

    func add(_ button: KeyboardButton, weight: CGFloat = 1) {
        keys.append((button, weight))
        addSubview(button)
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        let total = keys.reduce(2 * gutter) { $0 + $1.weight }
        guard total > 0 else { return }
        let step = bounds.width / total
        var x = gutter * step
        for key in keys {
            let next = x + key.weight * step
            key.button.frame = CGRect(x: x.rounded(), y: 0,
                                      width: next.rounded() - x.rounded(), height: bounds.height)
            x = next
        }
    }
}
