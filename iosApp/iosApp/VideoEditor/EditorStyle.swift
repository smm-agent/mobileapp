import UIKit
import ComposeApp

/// The dark editor's colours and small controls, as in EditorScreen.kt (Compose).
enum EditorStyle {
    static let ink = UIColor(rgb: 0x0B0B0D)
    static let sheet = UIColor(rgb: 0x17171B)
    static let muted = UIColor(rgb: 0x9A9AA3)
    static let disabled = UIColor(rgb: 0x4C4C54)
    static let card = UIColor(rgb: 0x1F1F24)
    static let cardSelected = UIColor(rgb: 0x2A2A31)
    static let border = UIColor(rgb: 0x2E2E35)
    static let problem = UIColor(rgb: 0xFF8A80)
    static let danger = UIColor(rgb: 0xE5484D)

    static let caption = UIFont.systemFont(ofSize: 12, weight: .regular)
    static let body = UIFont.systemFont(ofSize: 15, weight: .medium)
    static let small = UIFont.systemFont(ofSize: 13, weight: .medium)
    static let num = UIFont.monospacedDigitSystemFont(ofSize: 13, weight: .regular)
}

extension UIColor {
    convenience init(rgb: UInt32, alpha: CGFloat = 1) {
        self.init(red: CGFloat((rgb >> 16) & 0xFF) / 255, green: CGFloat((rgb >> 8) & 0xFF) / 255, blue: CGFloat(rgb & 0xFF) / 255, alpha: alpha)
    }

    /// 0xAARRGGBB, as the notes carry it.
    convenience init(argb: Int64) {
        let v = UInt64(bitPattern: argb)
        self.init(red: CGFloat((v >> 16) & 0xFF) / 255, green: CGFloat((v >> 8) & 0xFF) / 255, blue: CGFloat(v & 0xFF) / 255, alpha: CGFloat((v >> 24) & 0xFF) / 255)
    }
}

/// The marks key of a view, as Compose's `Modifier.mark(key)` makes it (`op:` + key) — the UI tests find them so.
func mark(_ view: UIView, _ key: String) {
    view.accessibilityIdentifier = "op:editor:" + key
}

/// «00:12», as `time` in EditorScreen.kt.
func clockText(_ sec: Double) -> String {
    let s = sec.isFinite ? max(0, Int(sec)) : 0
    return String(format: "%02d:%02d", s / 60, s % 60)
}

/// A span: «00:12» or «00:12–00:15».
func spanText(_ start: Double, _ end: Double) -> String {
    clockText(start) + (end.isNaN ? "" : "–" + clockText(end))
}

extension NativeEditor {
    /// `tr` with «{0}», «{1}»… filled in.
    func tr(_ ru: String, _ args: String...) -> String {
        var text = tr(ru: ru)
        for (i, a) in args.enumerated() { text = text.replacingOccurrences(of: "{\(i)}", with: a) }
        return text
    }

    func kindName(_ kind: String) -> String {
        switch kind {
        case "comment": return tr(ru: "Комментарий")
        case "text": return tr(ru: "Текст")
        case "image": return tr(ru: "Картинка")
        case "audio": return tr(ru: "Звук")
        case "chunk": return tr(ru: "Чанк")
        default: return kind
        }
    }
}

func symbol(_ name: String, _ size: CGFloat = 20, weight: UIImage.SymbolWeight = .regular) -> UIImage? {
    UIImage(systemName: name, withConfiguration: UIImage.SymbolConfiguration(pointSize: size, weight: weight))
}

/// A 44-pt icon key (`Key` in Compose).
final class KeyButton: UIControl {
    private let icon = UIImageView()

    init(_ symbolName: String, label: String, key: String) {
        super.init(frame: .zero)
        icon.contentMode = .center
        icon.translatesAutoresizingMaskIntoConstraints = false
        addSubview(icon)
        translatesAutoresizingMaskIntoConstraints = false
        NSLayoutConstraint.activate([
            widthAnchor.constraint(equalToConstant: 44), heightAnchor.constraint(equalToConstant: 44),
            icon.centerXAnchor.constraint(equalTo: centerXAnchor), icon.centerYAnchor.constraint(equalTo: centerYAnchor),
        ])
        layer.cornerRadius = 12
        isAccessibilityElement = true
        accessibilityTraits = .button
        accessibilityLabel = label
        mark(self, key)
        setSymbol(symbolName)
        recolour()
    }

    required init?(coder: NSCoder) { fatalError() }

    func setSymbol(_ name: String) { icon.image = symbol(name, 20)?.withRenderingMode(.alwaysTemplate) }

    override var isEnabled: Bool {
        didSet {
            recolour()
            accessibilityTraits = isEnabled ? .button : [.button, .notEnabled]
        }
    }

    override var isHighlighted: Bool { didSet { backgroundColor = isHighlighted ? UIColor(white: 1, alpha: 0.08) : .clear } }

    private func recolour() { icon.tintColor = isEnabled ? .white : EditorStyle.disabled }
}

/// An icon over a caption (`Tool` in Compose); 74 pt wide unless stretched.
final class ToolButton: UIControl {
    private let icon = UIImageView()
    let label = UILabel()

    init(_ symbolName: String, title: String, key: String, fixedWidth: Bool = true) {
        super.init(frame: .zero)
        translatesAutoresizingMaskIntoConstraints = false
        icon.image = symbol(symbolName, 20)?.withRenderingMode(.alwaysTemplate)
        icon.contentMode = .center
        label.font = EditorStyle.caption
        label.textAlignment = .center
        label.adjustsFontSizeToFitWidth = true
        label.minimumScaleFactor = 0.8
        let stack = UIStackView(arrangedSubviews: [icon, label])
        stack.axis = .vertical
        stack.alignment = .center
        stack.spacing = 4
        stack.isUserInteractionEnabled = false
        stack.translatesAutoresizingMaskIntoConstraints = false
        addSubview(stack)
        NSLayoutConstraint.activate([
            stack.topAnchor.constraint(equalTo: topAnchor, constant: 8),
            stack.bottomAnchor.constraint(equalTo: bottomAnchor, constant: -8),
            stack.leadingAnchor.constraint(equalTo: leadingAnchor, constant: 2),
            stack.trailingAnchor.constraint(equalTo: trailingAnchor, constant: -2),
            icon.heightAnchor.constraint(equalToConstant: 22),
        ])
        if fixedWidth { widthAnchor.constraint(equalToConstant: 74).isActive = true }
        layer.cornerRadius = 10
        isAccessibilityElement = true
        accessibilityTraits = .button
        mark(self, key)
        setTitle(title)
        recolour()
    }

    required init?(coder: NSCoder) { fatalError() }

    func setTitle(_ title: String) {
        if label.text != title { label.text = title }
        accessibilityLabel = title
    }

    func setSymbol(_ name: String) { icon.image = symbol(name, 20)?.withRenderingMode(.alwaysTemplate) }

    override var isEnabled: Bool {
        didSet {
            recolour()
            accessibilityTraits = isEnabled ? .button : [.button, .notEnabled]
        }
    }

    override var isHighlighted: Bool { didSet { backgroundColor = isHighlighted ? UIColor(white: 1, alpha: 0.08) : .clear } }

    private func recolour() {
        let c = isEnabled ? UIColor.white : EditorStyle.disabled
        icon.tintColor = c
        label.textColor = c
    }
}

/// A capsule chip (`Chip` in the kit): white when chosen, a card with a border otherwise.
final class ChipButton: UIButton {
    private var chipTitle = ""
    private var count: Int?
    var chosen = false { didSet { if chosen != oldValue { restyle() } } }

    convenience init(_ title: String, key: String?) {
        self.init(type: .system)
        if let key { mark(self, key) }
        heightAnchor.constraint(equalToConstant: 32).isActive = true
        // As wide as its words: a row of chips scrolls, it does not stretch them.
        setContentHuggingPriority(.required, for: .horizontal)
        setContentCompressionResistancePriority(.required, for: .horizontal)
        set(title)
    }

    func set(_ title: String, count: Int? = nil, chosen: Bool? = nil) {
        let changed = title != chipTitle || count != self.count || (chosen != nil && chosen != self.chosen)
        chipTitle = title
        self.count = count
        if let chosen { self.chosen = chosen }
        if changed || configuration == nil { restyle() }
    }

    private func restyle() {
        var c = UIButton.Configuration.plain()
        let fg: UIColor = chosen ? .black : .white
        var text = AttributedString(chipTitle)
        text.font = EditorStyle.small
        text.foregroundColor = fg
        if let count {
            var n = AttributedString("  \(count)")
            n.font = UIFont.monospacedDigitSystemFont(ofSize: 12, weight: .regular)
            n.foregroundColor = chosen ? UIColor(white: 0, alpha: 0.7) : EditorStyle.muted
            text += n
        }
        c.attributedTitle = text
        c.contentInsets = NSDirectionalEdgeInsets(top: 0, leading: 12, bottom: 0, trailing: 12)
        c.background.backgroundColor = chosen ? .white : EditorStyle.card
        c.background.cornerRadius = 16
        c.background.strokeColor = chosen ? .clear : EditorStyle.border
        c.background.strokeWidth = chosen ? 0 : 1
        configuration = c
        accessibilityLabel = chipTitle
        accessibilityTraits = chosen ? [.button, .selected] : .button
    }
}

/// The kit's Button: filled (white), secondary, ghost or outline.
final class PillButton: UIButton {
    enum Variant { case filled, secondary, ghost, outline }
    private var variant: Variant = .filled
    private var small = false

    convenience init(_ title: String, variant: Variant = .filled, small: Bool = false, key: String?) {
        self.init(type: .system)
        self.variant = variant
        self.small = small
        if let key { mark(self, key) }
        heightAnchor.constraint(equalToConstant: small ? 32 : 40).isActive = true
        setTitleText(title)
    }

    func setTitleText(_ title: String) {
        if configuration?.title == title { return }
        var c: UIButton.Configuration
        switch variant {
        case .filled:
            c = .filled()
            c.baseBackgroundColor = .white
            c.baseForegroundColor = .black
        case .secondary:
            c = .filled()
            c.baseBackgroundColor = EditorStyle.cardSelected
            c.baseForegroundColor = .white
        case .ghost:
            c = .plain()
            c.baseForegroundColor = .white
        case .outline:
            c = .plain()
            c.baseForegroundColor = .white
            c.background.strokeColor = EditorStyle.border
            c.background.strokeWidth = 1
        }
        c.title = title
        c.titleLineBreakMode = .byTruncatingTail
        c.titleTextAttributesTransformer = UIConfigurationTextAttributesTransformer { [small] a in
            var a = a
            a.font = small ? EditorStyle.small : EditorStyle.body
            return a
        }
        c.background.cornerRadius = 10
        c.cornerStyle = .fixed
        c.contentInsets = NSDirectionalEdgeInsets(top: 0, leading: small ? 12 : 16, bottom: 0, trailing: small ? 12 : 16)
        configuration = c
    }

    override var isEnabled: Bool { didSet { alpha = isEnabled ? 1 : 0.4 } }
}

/// A row of views that scrolls sideways when it does not fit.
final class ScrollRow: UIScrollView {
    let stack = UIStackView()

    init(spacing: CGFloat, inset: CGFloat = 0) {
        super.init(frame: .zero)
        showsHorizontalScrollIndicator = false
        alwaysBounceHorizontal = false
        translatesAutoresizingMaskIntoConstraints = false
        stack.axis = .horizontal
        stack.spacing = spacing
        stack.alignment = .center
        stack.translatesAutoresizingMaskIntoConstraints = false
        addSubview(stack)
        NSLayoutConstraint.activate([
            stack.topAnchor.constraint(equalTo: contentLayoutGuide.topAnchor),
            stack.bottomAnchor.constraint(equalTo: contentLayoutGuide.bottomAnchor),
            stack.leadingAnchor.constraint(equalTo: contentLayoutGuide.leadingAnchor, constant: inset),
            stack.trailingAnchor.constraint(equalTo: contentLayoutGuide.trailingAnchor, constant: -inset),
            stack.heightAnchor.constraint(equalTo: frameLayoutGuide.heightAnchor),
        ])
    }

    required init?(coder: NSCoder) { fatalError() }

    func setViews(_ views: [UIView]) {
        stack.arrangedSubviews.forEach { $0.removeFromSuperview() }
        views.forEach(stack.addArrangedSubview)
    }
}

/// A multi-line input with a placeholder (the kit's Input with singleLine = false).
final class InputView: UITextView, UITextViewDelegate {
    private let placeholderLabel = UILabel()
    var onChange: ((String) -> Void)?

    init(key: String, minHeight: CGFloat) {
        super.init(frame: .zero, textContainer: nil)
        mark(self, key)
        font = UIFont.systemFont(ofSize: 15)
        textColor = .white
        tintColor = .white
        backgroundColor = UIColor(rgb: 0x0F0F12)
        layer.cornerRadius = 10
        layer.borderWidth = 1
        layer.borderColor = EditorStyle.border.cgColor
        textContainerInset = UIEdgeInsets(top: 10, left: 8, bottom: 10, right: 8)
        keyboardAppearance = .dark
        delegate = self
        translatesAutoresizingMaskIntoConstraints = false
        heightAnchor.constraint(equalToConstant: minHeight).isActive = true
        placeholderLabel.font = font
        placeholderLabel.textColor = EditorStyle.muted
        placeholderLabel.translatesAutoresizingMaskIntoConstraints = false
        addSubview(placeholderLabel)
        NSLayoutConstraint.activate([
            placeholderLabel.topAnchor.constraint(equalTo: topAnchor, constant: 10),
            placeholderLabel.leadingAnchor.constraint(equalTo: leadingAnchor, constant: 13),
        ])
    }

    required init?(coder: NSCoder) { fatalError() }

    var placeholder: String {
        get { placeholderLabel.text ?? "" }
        set { if placeholderLabel.text != newValue { placeholderLabel.text = newValue } }
    }

    /// Takes the editor's text unless the person is typing (then it is the same text anyway).
    func show(_ value: String) {
        if !isFirstResponder && text != value { text = value }
        placeholderLabel.isHidden = !text.isEmpty
    }

    func clear() {
        text = ""
        placeholderLabel.isHidden = false
    }

    func textViewDidChange(_ textView: UITextView) {
        placeholderLabel.isHidden = !text.isEmpty
        onChange?(text)
    }
}

/// One line of the toasts at the bottom.
final class ToastView: UIView {
    init(title: String, detail: String?, danger: Bool) {
        super.init(frame: .zero)
        backgroundColor = danger ? UIColor(rgb: 0x3A1517) : UIColor(rgb: 0x26262C)
        layer.cornerRadius = 12
        layer.borderWidth = 1
        layer.borderColor = (danger ? EditorStyle.danger : EditorStyle.border).cgColor
        let t = UILabel()
        t.text = title
        t.font = EditorStyle.small
        t.textColor = .white
        t.numberOfLines = 2
        let stack = UIStackView(arrangedSubviews: [t])
        if let detail, !detail.isEmpty {
            let d = UILabel()
            d.text = detail
            d.font = EditorStyle.caption
            d.textColor = EditorStyle.muted
            d.numberOfLines = 3
            stack.addArrangedSubview(d)
        }
        stack.axis = .vertical
        stack.spacing = 2
        stack.translatesAutoresizingMaskIntoConstraints = false
        addSubview(stack)
        NSLayoutConstraint.activate([
            stack.topAnchor.constraint(equalTo: topAnchor, constant: 10),
            stack.bottomAnchor.constraint(equalTo: bottomAnchor, constant: -10),
            stack.leadingAnchor.constraint(equalTo: leadingAnchor, constant: 14),
            stack.trailingAnchor.constraint(equalTo: trailingAnchor, constant: -14),
        ])
        isAccessibilityElement = true
        accessibilityLabel = [title, detail].compactMap { $0 }.joined(separator: ". ")
        accessibilityIdentifier = "op:toast"
    }

    required init?(coder: NSCoder) { fatalError() }
}

/// A target for CADisplayLink / Timer that does not keep its owner alive.
final class WeakTicker: NSObject {
    private let tick: () -> Void
    init(_ tick: @escaping () -> Void) { self.tick = tick }
    @objc func fire() { tick() }
}
