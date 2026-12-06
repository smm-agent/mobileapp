import UIKit
import ComposeApp

/**
 * A sheet over the editor (the kit's Dialog): a title, a line under it, a close key and a scrolling body. The
 * editor's view says which one is open; closing it (× or a swipe down) sets the view back to null.
 */
class EditorDialogController: UIViewController {
    let editor: NativeEditor
    /// The view of the editor this sheet shows: list | thread | versions | send.
    let kind: String
    let body = UIStackView()
    let scroll = UIScrollView()
    private let titleLabel = UILabel()
    private let subtitleLabel = UILabel()

    init(editor: NativeEditor, kind: String) {
        self.editor = editor
        self.kind = kind
        super.init(nibName: nil, bundle: nil)
        modalPresentationStyle = .pageSheet
        overrideUserInterfaceStyle = .dark
        if let sheet = sheetPresentationController {
            sheet.detents = [.medium(), .large()]
            sheet.prefersGrabberVisible = true
            sheet.prefersScrollingExpandsWhenScrolledToEdge = true
        }
    }

    required init?(coder: NSCoder) { fatalError() }

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = EditorStyle.sheet
        view.accessibilityIdentifier = "op:editor:dialog-\(kind)"
        titleLabel.font = UIFont.systemFont(ofSize: 17, weight: .semibold)
        titleLabel.textColor = .white
        titleLabel.numberOfLines = 2
        subtitleLabel.font = EditorStyle.caption
        subtitleLabel.textColor = EditorStyle.muted
        let close = KeyButton("xmark", label: editor.tr("Закрыть"), key: "dialog-close")
        close.addAction(UIAction { [weak self] _ in self?.closeByPerson() }, for: .touchUpInside)
        let titles = UIStackView(arrangedSubviews: [titleLabel, subtitleLabel])
        titles.axis = .vertical
        titles.spacing = 2
        let header = UIStackView(arrangedSubviews: [titles, close])
        header.alignment = .center
        header.spacing = 8
        header.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(header)

        body.axis = .vertical
        body.spacing = 10
        body.translatesAutoresizingMaskIntoConstraints = false
        scroll.translatesAutoresizingMaskIntoConstraints = false
        scroll.alwaysBounceVertical = true
        scroll.keyboardDismissMode = .interactive
        scroll.addSubview(body)
        view.addSubview(scroll)
        let g = view.safeAreaLayoutGuide
        NSLayoutConstraint.activate([
            header.topAnchor.constraint(equalTo: g.topAnchor, constant: 16),
            header.leadingAnchor.constraint(equalTo: g.leadingAnchor, constant: 20),
            header.trailingAnchor.constraint(equalTo: g.trailingAnchor, constant: -8),
            scroll.topAnchor.constraint(equalTo: header.bottomAnchor, constant: 8),
            scroll.leadingAnchor.constraint(equalTo: g.leadingAnchor),
            scroll.trailingAnchor.constraint(equalTo: g.trailingAnchor),
            scroll.bottomAnchor.constraint(equalTo: view.keyboardLayoutGuide.topAnchor),
            body.topAnchor.constraint(equalTo: scroll.contentLayoutGuide.topAnchor, constant: 4),
            body.bottomAnchor.constraint(equalTo: scroll.contentLayoutGuide.bottomAnchor, constant: -20),
            body.leadingAnchor.constraint(equalTo: scroll.frameLayoutGuide.leadingAnchor, constant: 20),
            body.trailingAnchor.constraint(equalTo: scroll.frameLayoutGuide.trailingAnchor, constant: -20),
        ])
        build()
    }

    func setTitles(_ title: String, _ subtitle: String?) {
        titleLabel.text = title
        subtitleLabel.text = subtitle
        subtitleLabel.isHidden = subtitle == nil
    }

    /// Makes the body once; [update] fills it on every snapshot.
    func build() {}

    func update(_ s: NativeEditorSnapshot) {}

    /// The person closed it: the editor's view goes back to none.
    func closeByPerson() {
        view.endEditing(true)
        editor.setView(view: nil)
    }

    func caption(_ text: String, color: UIColor = EditorStyle.muted) -> UILabel {
        let l = UILabel()
        l.text = text
        l.font = EditorStyle.caption
        l.textColor = color
        l.numberOfLines = 0
        return l
    }
}

/// «Правки» — the list in a sheet, on a phone (and from «Список» anywhere).
final class ListDialogController: EditorDialogController {
    private lazy var list = NoteListView(editor: editor, title: false)
    private var pending: NativeEditorSnapshot?

    init(editor: NativeEditor) { super.init(editor: editor, kind: "list") }
    required init?(coder: NSCoder) { fatalError() }

    override func viewDidLoad() {
        super.viewDidLoad()
        // The list scrolls by itself: the sheet's own scroll gives it all the room.
        scroll.isScrollEnabled = false
        list.heightAnchor.constraint(equalTo: scroll.frameLayoutGuide.heightAnchor, constant: -24).isActive = true
        if let pending { update(pending) }
    }

    override func build() { body.addArrangedSubview(list) }

    override func update(_ s: NativeEditorSnapshot) {
        guard isViewLoaded else { pending = s; return }
        setTitles(editor.tr("Правки"), editor.tr("открытых: {0}", "\(s.openCount)"))
        list.update(s)
    }
}

/// The talk about one edit with the agent, and a reply.
final class ThreadDialogController: EditorDialogController {
    let noteId: String
    private let mainText = UILabel()
    private let messages = UIStackView()
    private lazy var input = InputView(key: "reply-text", minHeight: 44)
    private lazy var send = PillButton(editor.tr("Отправить"), key: "reply-send")
    private var busy = false
    private var pending: NativeEditorSnapshot?

    init(editor: NativeEditor, noteId: String) {
        self.noteId = noteId
        super.init(editor: editor, kind: "thread")
    }

    required init?(coder: NSCoder) { fatalError() }

    override func viewDidLoad() {
        super.viewDidLoad()
        if let pending { update(pending) }
    }

    override func build() {
        mainText.font = EditorStyle.body
        mainText.textColor = .white
        mainText.numberOfLines = 0
        messages.axis = .vertical
        messages.spacing = 6
        input.placeholder = editor.tr("Ответить агенту")
        input.onChange = { [weak self] _ in self?.refreshSend() }
        send.addAction(UIAction { [weak self] _ in
            guard let self else { return }
            let text = self.input.text.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !text.isEmpty else { return }
            self.editor.reply(id: self.noteId, text: text)
            self.input.clear()
            self.refreshSend()
        }, for: .touchUpInside)
        [mainText, messages, input, send].forEach(body.addArrangedSubview)
    }

    private func refreshSend() {
        send.isEnabled = !input.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && !busy
    }

    override func update(_ s: NativeEditorSnapshot) {
        guard isViewLoaded else { pending = s; return }
        guard let n = s.notes.first(where: { $0.id == noteId }) else { return }
        busy = s.busy
        setTitles(n.span + " · " + n.kindName, n.statusName)
        mainText.text = n.title
        messages.arrangedSubviews.forEach { $0.removeFromSuperview() }
        for m in n.thread {
            messages.addArrangedSubview(caption(m.who + " · " + m.whenText + ": " + m.text))
        }
        if n.thread.isEmpty, let r = n.reply {
            messages.addArrangedSubview(caption(editor.tr("Агент: {0}", r), color: .white))
        }
        messages.isHidden = messages.arrangedSubviews.isEmpty
        refreshSend()
    }
}

/// «Версии» — every revision of the variant, newest first.
final class VersionsDialogController: EditorDialogController {
    private var shown: [NativeVersion] = []
    private var pending: NativeEditorSnapshot?

    init(editor: NativeEditor) { super.init(editor: editor, kind: "versions") }
    required init?(coder: NSCoder) { fatalError() }

    override func viewDidLoad() {
        super.viewDidLoad()
        setTitles(editor.tr("Версии"), nil)
        if let pending { update(pending) }
    }

    override func update(_ s: NativeEditorSnapshot) {
        guard isViewLoaded else { pending = s; return }
        let list = s.versions.sorted { $0.number > $1.number }
        if list == shown { return }
        shown = list
        body.arrangedSubviews.forEach { $0.removeFromSuperview() }
        for v in list {
            let b = PillButton(v.label, variant: v.current ? .filled : .outline, key: "version-\(v.number)")
            let number = v.number
            b.addAction(UIAction { [weak self] _ in self?.editor.showVersion(number: number) }, for: .touchUpInside)
            body.addArrangedSubview(b)
        }
    }
}

/// Sending the open edits to the agent, with a comment.
final class SendDialogController: EditorDialogController {
    private let intro = UILabel()
    private let bullets = UIStackView()
    private lazy var comment = InputView(key: "send-comment", minHeight: 64)
    private lazy var confirm = PillButton(editor.tr("Отправить агенту"), key: "send-confirm")
    private var pending: NativeEditorSnapshot?

    init(editor: NativeEditor) { super.init(editor: editor, kind: "send") }
    required init?(coder: NSCoder) { fatalError() }

    override func viewDidLoad() {
        super.viewDidLoad()
        if let pending { update(pending) }
    }

    override func build() {
        intro.text = editor.tr("Вариант уйдёт на доработку с этими правками и вернётся новой версией.")
        intro.font = EditorStyle.caption
        intro.textColor = EditorStyle.muted
        intro.numberOfLines = 0
        bullets.axis = .vertical
        bullets.spacing = 4
        comment.placeholder = editor.tr("Комментарий (необязательно)")
        confirm.addAction(UIAction { [weak self] _ in
            guard let self else { return }
            self.view.endEditing(true)
            self.editor.send(comment: self.comment.text)
        }, for: .touchUpInside)
        [intro, bullets, comment, confirm].forEach(body.addArrangedSubview)
    }

    override func update(_ s: NativeEditorSnapshot) {
        guard isViewLoaded else { pending = s; return }
        setTitles(editor.tr("Отправить правки агенту"), editor.tr("открытых: {0}", "\(s.openCount)"))
        bullets.arrangedSubviews.forEach { $0.removeFromSuperview() }
        for n in s.notes where n.status == "open" {
            bullets.addArrangedSubview(caption("• " + n.span + " " + n.title, color: .white))
        }
        confirm.isEnabled = !s.busy && s.openCount > 0
    }
}
