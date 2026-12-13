import UIKit
import ComposeApp

private func captionLabel(_ color: UIColor = .white, lines: Int = 1) -> UILabel {
    let l = UILabel()
    l.font = EditorStyle.caption
    l.textColor = color
    l.numberOfLines = lines
    l.lineBreakMode = .byTruncatingTail
    return l
}

private func dot(_ color: UIColor) -> UIView {
    let v = UIView()
    v.backgroundColor = color
    v.layer.cornerRadius = 4.5
    v.translatesAutoresizingMaskIntoConstraints = false
    NSLayoutConstraint.activate([v.widthAnchor.constraint(equalToConstant: 9), v.heightAnchor.constraint(equalToConstant: 9)])
    return v
}

private func padded(_ content: UIView, _ insets: UIEdgeInsets) -> UIView {
    let box = UIView()
    content.translatesAutoresizingMaskIntoConstraints = false
    box.addSubview(content)
    NSLayoutConstraint.activate([
        content.topAnchor.constraint(equalTo: box.topAnchor, constant: insets.top),
        content.bottomAnchor.constraint(equalTo: box.bottomAnchor, constant: -insets.bottom),
        content.leadingAnchor.constraint(equalTo: box.leadingAnchor, constant: insets.left),
        content.trailingAnchor.constraint(equalTo: box.trailingAnchor, constant: -insets.right),
    ])
    return box
}

// MARK: - tools

/// The tools under the timeline (Tools in Compose): the read-only note, then a row that scrolls sideways.
final class ToolsView: UIView {
    private let editor: NativeEditor
    private let readonly = captionLabel(EditorStyle.muted, lines: 2)
    private let row = ScrollRow(spacing: 2, inset: 6)
    let note: ToolButton, range: ToolButton, area: ToolButton, chunk: ToolButton, list: ToolButton, send: ToolButton
    var onRange: (() -> Void)?

    init(editor: NativeEditor) {
        self.editor = editor
        note = ToolButton("plus.bubble", title: editor.tr("Правка"), key: "tool-note")
        range = ToolButton("arrow.left.and.right", title: editor.tr("Отрезок"), key: "tool-range")
        area = ToolButton("square.dashed", title: editor.tr("Область"), key: "tool-area")
        chunk = ToolButton("puzzlepiece", title: editor.tr("Чанк"), key: "tool-chunk")
        list = ToolButton("list.bullet", title: editor.tr("Список"), key: "tool-list")
        send = ToolButton("paperplane", title: editor.tr("Отправить"), key: "tool-send")
        super.init(frame: .zero)
        mark(readonly, "readonly")
        row.setViews([note, range, area, chunk, list, send])
        let stack = UIStackView(arrangedSubviews: [padded(readonly, UIEdgeInsets(top: 0, left: 12, bottom: 0, right: 12)), row])
        stack.axis = .vertical
        stack.translatesAutoresizingMaskIntoConstraints = false
        addSubview(stack)
        NSLayoutConstraint.activate([
            stack.topAnchor.constraint(equalTo: topAnchor),
            stack.bottomAnchor.constraint(equalTo: bottomAnchor),
            stack.leadingAnchor.constraint(equalTo: leadingAnchor),
            stack.trailingAnchor.constraint(equalTo: trailingAnchor),
            row.heightAnchor.constraint(equalToConstant: 66),
        ])
        note.addAction(UIAction { [weak self] _ in self?.editor.begin(kind: "comment") }, for: .touchUpInside)
        range.addAction(UIAction { [weak self] _ in self?.onRange?() }, for: .touchUpInside)
        area.addAction(UIAction { [weak self] _ in self?.editor.beginArea() }, for: .touchUpInside)
        chunk.addAction(UIAction { [weak self] _ in self?.editor.begin(kind: "chunk") }, for: .touchUpInside)
        list.addAction(UIAction { [weak self] _ in self?.editor.setView(view: "list") }, for: .touchUpInside)
        send.addAction(UIAction { [weak self] _ in self?.editor.setView(view: "send") }, for: .touchUpInside)
    }

    required init?(coder: NSCoder) { fatalError() }

    func update(_ s: NativeEditorSnapshot, wide: Bool) {
        readonly.text = s.readonlyText
        readonly.superview?.isHidden = s.readonlyText == nil
        for t in [note, range, area, chunk] { t.isEnabled = s.editable }
        range.setTitle(s.rangeStarted ? editor.tr("Конец") : editor.tr("Отрезок"))
        list.setTitle(editor.tr("Список") + (s.openCount > 0 ? " \(s.openCount)" : ""))
        list.isHidden = wide
        send.isHidden = wide
        send.isEnabled = s.canSend
    }
}

/// The chosen edit (SelectedTools in Compose): its line, the agent's answer, and what can be done with it.
final class SelectedToolsView: UIView {
    private let editor: NativeEditor
    private let line = UIControl()
    private let lineDot = dot(.white)
    private let lineText = captionLabel()
    private let reply = captionLabel(EditorStyle.muted)
    private let replyBox: UIView
    private let back: KeyButton
    private let editTool: ToolButton, move: ToolButton, done: ToolButton, reopen: ToolButton, thread: ToolButton, delete: ToolButton
    private var noteId: String?

    init(editor: NativeEditor) {
        self.editor = editor
        back = KeyButton("chevron.left", label: editor.tr("Назад к инструментам"), key: "unselect")
        editTool = ToolButton("pencil", title: editor.tr("Изменить"), key: "note-edit", fixedWidth: false)
        move = ToolButton("arrow.up.and.down.and.arrow.left.and.right", title: editor.tr("Сдвинуть"), key: "note-move", fixedWidth: false)
        done = ToolButton("checkmark", title: editor.tr("Решено"), key: "note-done", fixedWidth: false)
        reopen = ToolButton("arrow.counterclockwise", title: editor.tr("Открыть"), key: "note-reopen", fixedWidth: false)
        thread = ToolButton("bubble.left", title: editor.tr("Обсудить"), key: "note-thread", fixedWidth: false)
        delete = ToolButton("trash", title: editor.tr("Удалить"), key: "note-delete", fixedWidth: false)
        replyBox = padded(reply, UIEdgeInsets(top: 0, left: 14, bottom: 0, right: 14))
        super.init(frame: .zero)

        let lineStack = UIStackView(arrangedSubviews: [lineDot, lineText])
        lineStack.spacing = 8
        lineStack.alignment = .center
        lineStack.isUserInteractionEnabled = false
        lineStack.translatesAutoresizingMaskIntoConstraints = false
        line.addSubview(lineStack)
        NSLayoutConstraint.activate([
            lineStack.topAnchor.constraint(equalTo: line.topAnchor, constant: 2),
            lineStack.bottomAnchor.constraint(equalTo: line.bottomAnchor, constant: -2),
            lineStack.leadingAnchor.constraint(equalTo: line.leadingAnchor, constant: 14),
            lineStack.trailingAnchor.constraint(equalTo: line.trailingAnchor, constant: -14),
        ])
        mark(line, "selected")
        line.isAccessibilityElement = true
        line.accessibilityTraits = .button
        mark(reply, "reply")

        let tools = UIStackView(arrangedSubviews: [editTool, move, done, reopen, thread, delete])
        tools.distribution = .fillEqually
        let row = UIStackView(arrangedSubviews: [back, tools])
        row.alignment = .center
        let stack = UIStackView(arrangedSubviews: [line, replyBox, padded(row, UIEdgeInsets(top: 4, left: 4, bottom: 4, right: 4))])
        stack.axis = .vertical
        stack.translatesAutoresizingMaskIntoConstraints = false
        addSubview(stack)
        NSLayoutConstraint.activate([
            stack.topAnchor.constraint(equalTo: topAnchor),
            stack.bottomAnchor.constraint(equalTo: bottomAnchor),
            stack.leadingAnchor.constraint(equalTo: leadingAnchor),
            stack.trailingAnchor.constraint(equalTo: trailingAnchor),
        ])

        line.addAction(UIAction { [weak self] _ in self?.editor.setView(view: "thread") }, for: .touchUpInside)
        back.addAction(UIAction { [weak self] _ in self?.editor.select(id: nil) }, for: .touchUpInside)
        editTool.addAction(UIAction { [weak self] _ in self?.act { $0.edit(id: $1) } }, for: .touchUpInside)
        move.addAction(UIAction { [weak self] _ in self?.editor.setView(view: "move") }, for: .touchUpInside)
        done.addAction(UIAction { [weak self] _ in self?.act { $0.resolve(id: $1, done: true) } }, for: .touchUpInside)
        reopen.addAction(UIAction { [weak self] _ in self?.act { $0.resolve(id: $1, done: false) } }, for: .touchUpInside)
        thread.addAction(UIAction { [weak self] _ in self?.editor.setView(view: "thread") }, for: .touchUpInside)
        delete.addAction(UIAction { [weak self] _ in self?.act { $0.delete(id: $1) } }, for: .touchUpInside)
    }

    required init?(coder: NSCoder) { fatalError() }

    private func act(_ block: (NativeEditor, String) -> Void) {
        if let noteId { block(editor, noteId) }
    }

    func update(_ n: NativeNote, _ s: NativeEditorSnapshot) {
        noteId = n.id
        lineDot.backgroundColor = UIColor(argb: n.argb)
        lineText.text = n.span + " · " + n.title
        line.accessibilityLabel = lineText.text
        reply.text = n.reply.map { editor.tr("Агент: {0}", $0) }
        replyBox.isHidden = n.reply == nil
        editTool.isEnabled = n.canChange
        move.isEnabled = n.canChange
        let open = n.status == "open"
        done.isHidden = !open
        reopen.isHidden = open
        done.isEnabled = n.canResolve
        reopen.isEnabled = n.canResolve
        delete.isEnabled = n.canDelete
    }
}

/// A line of advice with «Готово» (Hint in Compose).
final class HintView: UIView {
    private let label = captionLabel(lines: 3)
    let button: PillButton

    init(editor: NativeEditor) {
        button = PillButton(editor.tr("Готово"), small: true, key: "hint-done")
        super.init(frame: .zero)
        let row = UIStackView(arrangedSubviews: [label, button])
        row.spacing = 12
        row.alignment = .center
        button.setContentHuggingPriority(.required, for: .horizontal)
        button.setContentCompressionResistancePriority(.required, for: .horizontal)
        row.translatesAutoresizingMaskIntoConstraints = false
        addSubview(row)
        NSLayoutConstraint.activate([
            row.topAnchor.constraint(equalTo: topAnchor, constant: 12),
            row.bottomAnchor.constraint(equalTo: bottomAnchor, constant: -12),
            row.leadingAnchor.constraint(equalTo: leadingAnchor, constant: 12),
            row.trailingAnchor.constraint(equalTo: trailingAnchor, constant: -12),
        ])
    }

    required init?(coder: NSCoder) { fatalError() }

    func show(_ text: String) { label.text = text }
}

// MARK: - the draft

/// The edit being written (DraftSheet in Compose): its kind, chunk or file, the words, the span and the area.
final class DraftSheetView: UIView {
    static let kinds = ["comment", "text", "image", "audio", "chunk"]
    private let editor: NativeEditor
    private let kindsRow = ScrollRow(spacing: 6)
    private let chunksRow = ScrollRow(spacing: 6)
    private var kindChips: [String: ChipButton] = [:]
    private var chunkChips: [String: ChipButton] = [:]
    private var chunkIds: [String] = []
    private let asset: PillButton
    let text: InputView
    private let spanRow = ScrollRow(spacing: 6)
    private let span = ChipButton("", key: "span")
    private let endHere: ChipButton
    private let momentOnly: ChipButton
    private let area: ChipButton
    private let cancel: PillButton
    private let save: PillButton
    private var startSec: Double = 0
    var onPickFile: ((String) -> Void)?
    private var kind = ""

    init(editor: NativeEditor) {
        self.editor = editor
        asset = PillButton(editor.tr("Выбрать файл"), variant: .outline, small: true, key: "asset")
        text = InputView(key: "text", minHeight: 64)
        endHere = ChipButton(editor.tr("Конец здесь"), key: "end-here")
        momentOnly = ChipButton(editor.tr("Только момент"), key: "moment-only")
        area = ChipButton(editor.tr("Область"), key: "area")
        cancel = PillButton(editor.tr("Отмена"), variant: .ghost, key: "cancel")
        save = PillButton(editor.tr("Добавить"), key: "save")
        super.init(frame: .zero)
        backgroundColor = EditorStyle.sheet
        mark(self, "draft")

        for k in Self.kinds {
            let chip = ChipButton(editor.kindName(k), key: "kind-\(k)")
            chip.addAction(UIAction { [weak self] _ in self?.editor.setDraftKind(kind: k) }, for: .touchUpInside)
            kindChips[k] = chip
        }
        kindsRow.setViews(Self.kinds.compactMap { kindChips[$0] })
        span.chosen = true
        spanRow.setViews([span, endHere, momentOnly, area])
        let assetRow = UIStackView(arrangedSubviews: [asset, UIView()])
        let buttons = UIStackView(arrangedSubviews: [cancel, save])
        buttons.spacing = 8
        cancel.setContentHuggingPriority(.required, for: .horizontal)
        let stack = UIStackView(arrangedSubviews: [kindsRow, chunksRow, assetRow, text, spanRow, buttons])
        stack.axis = .vertical
        stack.spacing = 8
        stack.translatesAutoresizingMaskIntoConstraints = false
        addSubview(stack)
        NSLayoutConstraint.activate([
            stack.topAnchor.constraint(equalTo: topAnchor, constant: 12),
            stack.bottomAnchor.constraint(equalTo: bottomAnchor, constant: -12),
            stack.leadingAnchor.constraint(equalTo: leadingAnchor, constant: 12),
            stack.trailingAnchor.constraint(equalTo: trailingAnchor, constant: -12),
            kindsRow.heightAnchor.constraint(equalToConstant: 32),
            chunksRow.heightAnchor.constraint(equalToConstant: 32),
            spanRow.heightAnchor.constraint(equalToConstant: 32),
        ])

        asset.addAction(UIAction { [weak self] _ in
            guard let self else { return }
            self.onPickFile?(self.kind)
        }, for: .touchUpInside)
        text.onChange = { [weak self] t in self?.editor.setDraftText(text: t) }
        span.addAction(UIAction { [weak self] _ in
            guard let self else { return }
            self.editor.seek(sec: self.startSec)
        }, for: .touchUpInside)
        endHere.addAction(UIAction { [weak self] _ in self?.editor.draftEndHere() }, for: .touchUpInside)
        momentOnly.addAction(UIAction { [weak self] _ in self?.editor.draftMomentOnly() }, for: .touchUpInside)
        area.addAction(UIAction { [weak self] _ in self?.editor.setView(view: "area") }, for: .touchUpInside)
        cancel.addAction(UIAction { [weak self] _ in
            self?.text.resignFirstResponder()
            self?.editor.cancelDraft()
        }, for: .touchUpInside)
        save.addAction(UIAction { [weak self] _ in
            self?.text.resignFirstResponder()
            self?.editor.save()
        }, for: .touchUpInside)
    }

    required init?(coder: NSCoder) { fatalError() }

    func update(_ d: NativeDraft, _ s: NativeEditorSnapshot) {
        kind = d.kind
        startSec = d.startSec
        for (k, chip) in kindChips { chip.chosen = k == d.kind }

        chunksRow.isHidden = d.kind != "chunk"
        let ids = s.chunks.map { $0.id }
        if ids != chunkIds {
            chunkIds = ids
            chunkChips = [:]
            chunksRow.setViews(s.chunks.map { c in
                let chip = ChipButton(c.name, key: "chunk-\(c.id)")
                let id = c.id
                chip.addAction(UIAction { [weak self] _ in self?.editor.setDraftChunk(id: id) }, for: .touchUpInside)
                chunkChips[c.id] = chip
                return chip
            })
        }
        for (id, chip) in chunkChips { chip.chosen = id == d.chunkId }

        asset.superview?.isHidden = !(d.kind == "image" || d.kind == "audio")
        asset.setTitleText(d.assetName ?? editor.tr("Выбрать файл"))

        text.placeholder = d.placeholder
        text.show(d.text)

        span.set(spanText(d.startSec, d.endSec))
        momentOnly.isHidden = d.endSec.isNaN
        area.set(d.hasArea ? editor.tr("Область ✓") : editor.tr("Область"), chosen: d.hasArea)

        save.setTitleText(d.existing ? editor.tr("Сохранить") : editor.tr("Добавить"))
        save.isEnabled = d.ready && !s.busy
    }
}

// MARK: - the list

/// The edits of the video, open or settled (NoteList in Compose); the filter is the screen's own.
final class NoteListView: UIView {
    private let editor: NativeEditor
    private let titleLabel = UILabel()
    private let openChip: ChipButton
    private let closedChip: ChipButton
    private let scroll = UIScrollView()
    private let rows = UIStackView()
    private var filter = "open"
    private var last: NativeEditorSnapshot?
    private var shownKey = ""

    init(editor: NativeEditor, title: Bool) {
        self.editor = editor
        openChip = ChipButton(editor.tr("Открытые"), key: "f-open")
        closedChip = ChipButton(editor.tr("Решённые"), key: "f-closed")
        super.init(frame: .zero)
        titleLabel.text = editor.tr("Правки")
        titleLabel.font = EditorStyle.body
        titleLabel.textColor = .white
        titleLabel.isHidden = !title
        let chips = UIStackView(arrangedSubviews: [openChip, closedChip, UIView()])
        chips.spacing = 6
        rows.axis = .vertical
        rows.spacing = 6
        rows.translatesAutoresizingMaskIntoConstraints = false
        scroll.translatesAutoresizingMaskIntoConstraints = false
        scroll.addSubview(rows)
        scroll.alwaysBounceVertical = true
        let stack = UIStackView(arrangedSubviews: [titleLabel, chips, scroll])
        stack.axis = .vertical
        stack.spacing = 8
        stack.translatesAutoresizingMaskIntoConstraints = false
        addSubview(stack)
        let pad: CGFloat = title ? 12 : 0
        NSLayoutConstraint.activate([
            stack.topAnchor.constraint(equalTo: topAnchor, constant: pad),
            stack.bottomAnchor.constraint(equalTo: bottomAnchor, constant: -pad),
            stack.leadingAnchor.constraint(equalTo: leadingAnchor, constant: pad),
            stack.trailingAnchor.constraint(equalTo: trailingAnchor, constant: -pad),
            rows.topAnchor.constraint(equalTo: scroll.contentLayoutGuide.topAnchor),
            rows.bottomAnchor.constraint(equalTo: scroll.contentLayoutGuide.bottomAnchor),
            rows.leadingAnchor.constraint(equalTo: scroll.contentLayoutGuide.leadingAnchor),
            rows.trailingAnchor.constraint(equalTo: scroll.contentLayoutGuide.trailingAnchor),
            rows.widthAnchor.constraint(equalTo: scroll.frameLayoutGuide.widthAnchor),
        ])
        openChip.addAction(UIAction { [weak self] _ in self?.setFilter("open") }, for: .touchUpInside)
        closedChip.addAction(UIAction { [weak self] _ in self?.setFilter("closed") }, for: .touchUpInside)
    }

    required init?(coder: NSCoder) { fatalError() }

    /// The height its rows want (for the dialog, up to a limit).
    var rowsHeight: CGFloat { rows.systemLayoutSizeFitting(CGSize(width: bounds.width, height: 0)).height }

    private func setFilter(_ f: String) {
        filter = f
        if let last { update(last) }
    }

    func update(_ s: NativeEditorSnapshot) {
        last = s
        let open = Int(s.openCount)
        openChip.set(editor.tr("Открытые"), count: open, chosen: filter == "open")
        closedChip.set(editor.tr("Решённые"), count: s.notes.count - open, chosen: filter == "closed")
        let list = s.notes.filter { ($0.status == "open") == (filter == "open") }
        let key = filter + "|" + (s.selectedId ?? "") + "|" + list.map { [$0.id, $0.status, $0.span, $0.title, $0.reply ?? "", "\($0.argb)"].joined(separator: "\u{1}") }.joined(separator: "\u{2}")
        if key == shownKey { return }
        shownKey = key
        rows.arrangedSubviews.forEach { $0.removeFromSuperview() }
        if list.isEmpty {
            let empty = captionLabel(EditorStyle.muted)
            empty.text = editor.tr("Пусто")
            rows.addArrangedSubview(empty)
        }
        for n in list { rows.addArrangedSubview(row(n, selected: n.id == s.selectedId)) }
    }

    private func row(_ n: NativeNote, selected: Bool) -> UIView {
        let box = UIControl()
        box.backgroundColor = selected ? EditorStyle.cardSelected : EditorStyle.card
        box.layer.cornerRadius = 10
        mark(box, "note-\(n.id)")
        let meta = captionLabel(EditorStyle.muted)
        meta.text = n.span + " · " + n.kindName + " · " + n.statusName
        let head = UIStackView(arrangedSubviews: [dot(UIColor(argb: n.argb)), meta])
        head.spacing = 8
        head.alignment = .center
        let title = UILabel()
        title.text = n.title
        title.font = EditorStyle.body
        title.textColor = .white
        title.numberOfLines = 0
        let stack = UIStackView(arrangedSubviews: [head, title])
        if let r = n.reply {
            let reply = captionLabel(EditorStyle.muted, lines: 0)
            reply.text = editor.tr("Агент: {0}", r)
            stack.addArrangedSubview(reply)
        }
        stack.axis = .vertical
        stack.spacing = 3
        stack.isUserInteractionEnabled = false
        stack.translatesAutoresizingMaskIntoConstraints = false
        box.addSubview(stack)
        NSLayoutConstraint.activate([
            stack.topAnchor.constraint(equalTo: box.topAnchor, constant: 10),
            stack.bottomAnchor.constraint(equalTo: box.bottomAnchor, constant: -10),
            stack.leadingAnchor.constraint(equalTo: box.leadingAnchor, constant: 10),
            stack.trailingAnchor.constraint(equalTo: box.trailingAnchor, constant: -10),
        ])
        box.isAccessibilityElement = true
        box.accessibilityTraits = selected ? [.button, .selected] : .button
        box.accessibilityLabel = [meta.text, n.title].compactMap { $0 }.joined(separator: ". ")
        let id = n.id
        box.addAction(UIAction { [weak self] _ in self?.editor.select(id: id) }, for: .touchUpInside)
        return box
    }
}
