import PhotosUI
import UIKit
import UniformTypeIdentifiers
import ComposeApp

/// What Kotlin asks for when it opens the video editor on iOS: the UIKit screen below.
final class VideoEditorScreens: NSObject, NativeEditorScreens {
    func make(editor: NativeEditor) -> UIViewController {
        VideoEditorViewController(editor: editor)
    }
}

/// The play keys under the picture (Transport in Compose): full screen, previous edit, play, next edit, undo.
final class TransportView: UIView {
    let full: KeyButton, prevKey: KeyButton, play: KeyButton, nextKey: KeyButton, undo: KeyButton
    private let spacer = UIView()

    init(editor: NativeEditor) {
        full = KeyButton("arrow.up.left.and.arrow.down.right", label: editor.tr("На весь экран"), key: "full")
        prevKey = KeyButton("backward.end.fill", label: editor.tr("Предыдущая правка"), key: "prev")
        play = KeyButton("play.fill", label: editor.tr("Пуск"), key: "play")
        nextKey = KeyButton("forward.end.fill", label: editor.tr("Следующая правка"), key: "next")
        undo = KeyButton("arrow.uturn.backward", label: editor.tr("Отменить"), key: "undo")
        super.init(frame: .zero)
        let middle = UIStackView(arrangedSubviews: [prevKey, play, nextKey])
        spacer.translatesAutoresizingMaskIntoConstraints = false
        for v in [full, spacer, middle, undo] as [UIView] {
            v.translatesAutoresizingMaskIntoConstraints = false
            addSubview(v)
        }
        NSLayoutConstraint.activate([
            heightAnchor.constraint(equalToConstant: 44),
            full.leadingAnchor.constraint(equalTo: leadingAnchor, constant: 12),
            full.centerYAnchor.constraint(equalTo: centerYAnchor),
            spacer.leadingAnchor.constraint(equalTo: leadingAnchor, constant: 12),
            spacer.widthAnchor.constraint(equalToConstant: 44), spacer.heightAnchor.constraint(equalToConstant: 44),
            spacer.centerYAnchor.constraint(equalTo: centerYAnchor),
            middle.centerXAnchor.constraint(equalTo: centerXAnchor),
            middle.centerYAnchor.constraint(equalTo: centerYAnchor),
            undo.trailingAnchor.constraint(equalTo: trailingAnchor, constant: -12),
            undo.centerYAnchor.constraint(equalTo: centerYAnchor),
        ])
    }

    required init?(coder: NSCoder) { fatalError() }

    /// In the full-screen view the full-screen key gives its place to an empty one.
    func setShowsFull(_ shows: Bool) {
        full.isHidden = !shows
        spacer.isHidden = shows
    }
}

/**
 * The video editor of iOS in UIKit — the same screen as EditorScreen.kt (Compose), drawn from the snapshots of
 * [NativeEditor]. Nothing of the edits is kept here: every change comes as a whole snapshot and is drawn again;
 * only what is the screen's own (the typed words, the list's filter, the sheet that is up) lives in this class.
 */
final class VideoEditorViewController: UIViewController, UIAdaptivePresentationControllerDelegate, UIDocumentPickerDelegate, PHPickerViewControllerDelegate {
    private let editor: NativeEditor
    private lazy var player = EditorPlayer(editor: editor)
    private var snapshot: NativeEditorSnapshot?
    private var attached = false
    private var observing = false
    private var wide = false
    private var full = false

    // The views.
    private let mainColumn = UIStackView()
    private let side = UIView()
    private let sideStack = UIStackView()
    private let sideBottom = UIStackView()
    private let fullOverlay = UIView()
    private lazy var closeKey = KeyButton("xmark", label: editor.tr("Закрыть"), key: "close")
    private let titleLabel = UILabel()
    private let versionsButton = UIButton(type: .system)
    private lazy var linkKey = KeyButton("square.and.arrow.up", label: editor.tr("Поделиться"), key: "link")
    private lazy var frameView = FrameView(playerView: player.view)
    private lazy var transport = TransportView(editor: editor)
    private let clock = UILabel()
    private let timeline = TimelineView()
    private var timelineHeight: NSLayoutConstraint!
    /// The sound's peaks last copied into the timeline (copied again only when the editor gives another array).
    private var wavePeaks: KotlinFloatArray?
    private let bottom = UIStackView()
    private lazy var tools = ToolsView(editor: editor)
    private lazy var selectedTools = SelectedToolsView(editor: editor)
    private lazy var hint = HintView(editor: editor)
    private lazy var draft = DraftSheetView(editor: editor)
    private lazy var sideList = NoteListView(editor: editor, title: true)
    private lazy var addWide = PillButton(editor.tr("Добавить правку"), key: "add-wide")
    private lazy var sendWide = PillButton(editor.tr("Отправить агенту"), variant: .secondary, key: "send-wide")
    private lazy var sideButtons = UIStackView(arrangedSubviews: [addWide, sendWide])
    private lazy var unfullKey = KeyButton("arrow.down.right.and.arrow.up.left", label: editor.tr("Свернуть"), key: "unfull")
    private let toastStack = UIStackView()
    private var sideWidthWide: NSLayoutConstraint!
    private var sideWidthNarrow: NSLayoutConstraint!
    private var displayLink: CADisplayLink?

    // The sheet that is up.
    private var modal: EditorDialogController?
    private var modalKey: String?
    private var modalMoving = false

    // Toasts of the screen itself («Ссылка скопирована»), next to the editor's.
    private struct LocalToast { let id: Int; let title: String; let detail: String?; let danger: Bool }
    private var localToasts: [LocalToast] = []
    private var localToastId = 0
    private var toastKey = ""

    init(editor: NativeEditor) {
        self.editor = editor
        super.init(nibName: nil, bundle: nil)
        overrideUserInterfaceStyle = .dark
        modalPresentationStyle = .fullScreen
    }

    required init?(coder: NSCoder) { fatalError() }

    override var preferredStatusBarStyle: UIStatusBarStyle { .lightContent }
    override var prefersHomeIndicatorAutoHidden: Bool { full }

    // MARK: lifecycle

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = EditorStyle.ink
        build()
        wire()
        attach()
    }

    override func viewWillAppear(_ animated: Bool) {
        super.viewWillAppear(animated)
        attach()
    }

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        syncModal()
    }

    override func viewDidDisappear(_ animated: Bool) {
        super.viewDidDisappear(animated)
        if isBeingDismissed || isMovingFromParent || (parent == nil && presentingViewController == nil) { detach() }
    }

    override func didMove(toParent parent: UIViewController?) {
        super.didMove(toParent: parent)
        if parent == nil && presentingViewController == nil && view.window == nil { detach() }
    }

    deinit {
        displayLink?.invalidate()
        player.shutDown()
    }

    private func attach() {
        guard !attached else { return }
        attached = true
        editor.attachPlayer(player: player)
        let link = CADisplayLink(target: WeakTicker { [weak self] in self?.tick() }, selector: #selector(WeakTicker.fire))
        link.add(to: .main, forMode: .common)
        displayLink = link
        if !observing {
            observing = true
            editor.observe { [weak self] s in self?.apply(s) }
        }
    }

    private func detach() {
        guard attached else { return }
        attached = false
        displayLink?.invalidate()
        displayLink = nil
        player.pause()
        editor.attachPlayer(player: nil)
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        let w = view.safeAreaLayoutGuide.layoutFrame.width
        let nowWide = w >= 840
        // The tracks take at most about a quarter of the screen's height; taller ones scroll inside.
        let h = view.safeAreaLayoutGuide.layoutFrame.height
        if h > 0 { timeline.maxHeight = min(220, max(110, (h * 0.27).rounded())) }
        if nowWide != wide {
            wide = nowWide
            if let snapshot { apply(snapshot) }
        }
    }

    // MARK: building

    private func build() {
        // Header.
        titleLabel.font = EditorStyle.body
        titleLabel.textColor = .white
        titleLabel.lineBreakMode = .byTruncatingTail
        titleLabel.setContentHuggingPriority(.defaultLow, for: .horizontal)
        titleLabel.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)
        var vc = UIButton.Configuration.filled()
        vc.baseBackgroundColor = EditorStyle.sheet
        vc.baseForegroundColor = .white
        vc.cornerStyle = .capsule
        vc.image = symbol("chevron.down", 11, weight: .semibold)
        vc.imagePlacement = .trailing
        vc.imagePadding = 4
        vc.contentInsets = NSDirectionalEdgeInsets(top: 8, leading: 12, bottom: 8, trailing: 12)
        vc.titleTextAttributesTransformer = UIConfigurationTextAttributesTransformer { a in
            var a = a
            a.font = EditorStyle.caption
            return a
        }
        versionsButton.configuration = vc
        versionsButton.setContentCompressionResistancePriority(.required, for: .horizontal)
        mark(versionsButton, "versions")
        let header = UIStackView(arrangedSubviews: [closeKey, titleLabel, versionsButton, linkKey])
        header.alignment = .center
        header.spacing = 6
        let headerBox = UIView()
        header.translatesAutoresizingMaskIntoConstraints = false
        headerBox.addSubview(header)
        NSLayoutConstraint.activate([
            header.topAnchor.constraint(equalTo: headerBox.topAnchor, constant: 4),
            header.bottomAnchor.constraint(equalTo: headerBox.bottomAnchor, constant: -4),
            header.leadingAnchor.constraint(equalTo: headerBox.leadingAnchor, constant: 6),
            header.trailingAnchor.constraint(equalTo: headerBox.trailingAnchor, constant: -6),
        ])

        // The picture between 12-pt margins.
        let frameBox = UIView()
        frameView.translatesAutoresizingMaskIntoConstraints = false
        frameBox.addSubview(frameView)
        NSLayoutConstraint.activate([
            frameView.topAnchor.constraint(equalTo: frameBox.topAnchor),
            frameView.bottomAnchor.constraint(equalTo: frameBox.bottomAnchor),
            frameView.leadingAnchor.constraint(equalTo: frameBox.leadingAnchor, constant: 12),
            frameView.trailingAnchor.constraint(equalTo: frameBox.trailingAnchor, constant: -12),
        ])
        frameBox.setContentHuggingPriority(UILayoutPriority(1), for: .vertical)
        frameBox.setContentCompressionResistancePriority(UILayoutPriority(1), for: .vertical)
        frameBox.tag = 1

        clock.font = EditorStyle.num
        clock.textColor = EditorStyle.muted
        clock.textAlignment = .center
        clock.text = "00:00 / 00:00"
        mark(clock, "time")

        timelineHeight = timeline.heightAnchor.constraint(equalToConstant: timeline.preferredHeight)
        timelineHeight.priority = .defaultHigh
        timelineHeight.isActive = true
        timeline.onHeight = { [weak self] in
            guard let self, let c = self.timelineHeight else { return }
            let h = self.timeline.preferredHeight
            if c.constant != h { c.constant = h }
        }
        timeline.setContentCompressionResistancePriority(UILayoutPriority(100), for: .vertical)

        bottom.axis = .vertical
        [draft, hint, selectedTools, tools].forEach(bottom.addArrangedSubview)

        mainColumn.axis = .vertical
        [headerBox, frameBox, transport, clock, timeline, bottom].forEach(mainColumn.addArrangedSubview)

        // The side of a wide screen: the list, and the draft or the add and send buttons under it.
        side.backgroundColor = EditorStyle.sheet
        sideButtons.spacing = 8
        sendWide.setContentHuggingPriority(.required, for: .horizontal)
        sideBottom.axis = .vertical
        sideBottom.addArrangedSubview(sideButtons)
        sideBottom.isLayoutMarginsRelativeArrangement = true
        sideBottom.directionalLayoutMargins = NSDirectionalEdgeInsets(top: 12, leading: 12, bottom: 12, trailing: 12)
        sideStack.axis = .vertical
        sideStack.addArrangedSubview(sideList)
        sideStack.addArrangedSubview(sideBottom)
        sideList.setContentHuggingPriority(UILayoutPriority(1), for: .vertical)
        sideList.setContentCompressionResistancePriority(UILayoutPriority(1), for: .vertical)
        sideStack.translatesAutoresizingMaskIntoConstraints = false
        side.addSubview(sideStack)
        side.clipsToBounds = true

        fullOverlay.isHidden = true
        unfullKey.translatesAutoresizingMaskIntoConstraints = false
        fullOverlay.addSubview(unfullKey)

        toastStack.axis = .vertical
        toastStack.spacing = 8
        toastStack.isUserInteractionEnabled = false

        for v in [mainColumn, side, fullOverlay, toastStack] as [UIView] {
            v.translatesAutoresizingMaskIntoConstraints = false
            view.addSubview(v)
        }
        let g = view.safeAreaLayoutGuide
        let k = view.keyboardLayoutGuide
        sideWidthWide = side.widthAnchor.constraint(equalTo: g.widthAnchor, multiplier: 0.35)
        sideWidthNarrow = side.widthAnchor.constraint(equalToConstant: 0)
        sideWidthNarrow.isActive = true
        NSLayoutConstraint.activate([
            mainColumn.topAnchor.constraint(equalTo: g.topAnchor),
            mainColumn.bottomAnchor.constraint(equalTo: k.topAnchor),
            mainColumn.leadingAnchor.constraint(equalTo: g.leadingAnchor),
            mainColumn.trailingAnchor.constraint(equalTo: side.leadingAnchor),
            side.topAnchor.constraint(equalTo: g.topAnchor),
            side.bottomAnchor.constraint(equalTo: k.topAnchor),
            side.trailingAnchor.constraint(equalTo: g.trailingAnchor),
            sideStack.topAnchor.constraint(equalTo: side.topAnchor),
            sideStack.bottomAnchor.constraint(equalTo: side.bottomAnchor),
            sideStack.leadingAnchor.constraint(equalTo: side.leadingAnchor),
            sideStack.trailingAnchor.constraint(equalTo: side.trailingAnchor),
            fullOverlay.topAnchor.constraint(equalTo: g.topAnchor),
            fullOverlay.bottomAnchor.constraint(equalTo: g.bottomAnchor),
            fullOverlay.leadingAnchor.constraint(equalTo: g.leadingAnchor),
            fullOverlay.trailingAnchor.constraint(equalTo: g.trailingAnchor),
            unfullKey.topAnchor.constraint(equalTo: fullOverlay.topAnchor, constant: 8),
            unfullKey.trailingAnchor.constraint(equalTo: fullOverlay.trailingAnchor, constant: -8),
            toastStack.centerXAnchor.constraint(equalTo: g.centerXAnchor),
            toastStack.bottomAnchor.constraint(equalTo: k.topAnchor, constant: -16),
            toastStack.widthAnchor.constraint(lessThanOrEqualToConstant: 420),
            toastStack.leadingAnchor.constraint(greaterThanOrEqualTo: g.leadingAnchor, constant: 16),
        ])
        let toastWidth = toastStack.widthAnchor.constraint(equalTo: g.widthAnchor, constant: -32)
        toastWidth.priority = .defaultHigh
        toastWidth.isActive = true
    }

    private func wire() {
        closeKey.addAction(UIAction { [weak self] _ in self?.editor.close() }, for: .touchUpInside)
        versionsButton.addAction(UIAction { [weak self] _ in self?.editor.setView(view: "versions") }, for: .touchUpInside)
        linkKey.addAction(UIAction { [weak self] _ in
            guard let self else { return }
            let link = self.editor.shareLink()
            let item: Any = URL(string: link) ?? link
            let sheet = UIActivityViewController(activityItems: [item], applicationActivities: nil)
            if let popover = sheet.popoverPresentationController {
                popover.sourceView = self.linkKey
                popover.sourceRect = self.linkKey.bounds
            }
            self.present(sheet, animated: true)
        }, for: .touchUpInside)

        transport.full.addAction(UIAction { [weak self] _ in self?.editor.setView(view: "full") }, for: .touchUpInside)
        transport.prevKey.addAction(UIAction { [weak self] _ in self?.editor.step(forward: false) }, for: .touchUpInside)
        transport.play.addAction(UIAction { [weak self] _ in self?.editor.togglePlay() }, for: .touchUpInside)
        transport.nextKey.addAction(UIAction { [weak self] _ in self?.editor.step(forward: true) }, for: .touchUpInside)
        transport.undo.addAction(UIAction { [weak self] _ in self?.editor.undo() }, for: .touchUpInside)
        unfullKey.addAction(UIAction { [weak self] _ in self?.editor.setView(view: nil) }, for: .touchUpInside)

        frameView.onTap = { [weak self] x, y in
            guard let self else { return }
            if self.snapshot?.view == "area" {
                self.editor.setArea(x: x, y: y, w: 0, h: 0)
            } else {
                self.editor.togglePlay()
            }
        }
        frameView.onArea = { [weak self] x, y, w, h in self?.editor.setArea(x: x, y: y, w: w, h: h) }

        timeline.onSelect = { [weak self] id in self?.editor.select(id: id) }
        timeline.onSeek = { [weak self] sec in self?.editor.seek(sec: sec) }
        timeline.onDragStart = { [weak self] in self?.player.pause() }
        timeline.onRetime = { [weak self] id, start, end in self?.editor.retime(id: id, startSec: start, endSec: end) }
        timeline.loader = { [weak self] url, done in
            guard let self else { return }
            NativeEditorRegistry.shared.loadImage(editor: self.editor, url: url, onLoaded: { (image: UIImage?) in done(image) })
        }
        timeline.names = [
            .frames: editor.tr("Кадры"), .scenes: editor.tr("Сцены"), .subtitles: editor.tr("Субтитры"),
            .wave: editor.tr("Звук"), .notes: editor.tr("Правки"),
        ]

        tools.onRange = { [weak self] in self?.editor.markRange() }
        hint.button.addAction(UIAction { [weak self] _ in
            guard let self else { return }
            // From the area back to the draft it was drawn for; from moving, back to the edit.
            if self.snapshot?.view == "area" && self.snapshot?.draft != nil {
                self.editor.setView(view: "new")
            } else {
                self.editor.setView(view: nil)
            }
        }, for: .touchUpInside)
        draft.onPickFile = { [weak self] kind in self?.pickFile(kind) }
        addWide.addAction(UIAction { [weak self] _ in self?.editor.begin(kind: "comment") }, for: .touchUpInside)
        sendWide.addAction(UIAction { [weak self] _ in self?.editor.setView(view: "send") }, for: .touchUpInside)
        player.onTick = { [weak self] in self?.tick() }
    }

    // MARK: drawing a snapshot

    private func apply(_ s: NativeEditorSnapshot) {
        snapshot = s
        player.load(s.videoUrl, position: s.positionSec)

        // Header.
        titleLabel.text = s.title
        if let label = s.versionLabel {
            versionsButton.isHidden = false
            if versionsButton.configuration?.title != label {
                var c = versionsButton.configuration
                c?.title = label
                versionsButton.configuration = c
            }
        } else {
            versionsButton.isHidden = true
        }

        // Transport.
        transport.play.setSymbol(s.playing ? "pause.fill" : "play.fill")
        transport.undo.isEnabled = s.canUndo && !s.busy

        // Timeline.
        timeline.items = s.notes.map {
            TimelineView.Item(id: $0.id, start: $0.startSec, end: $0.endSec, drawEnd: $0.drawEndSec, kind: $0.kind,
                              kindColor: UIColor(argb: $0.kindArgb), statusColor: UIColor(argb: $0.argb), status: $0.status,
                              ghost: $0.ghost, title: $0.title, assetUrl: $0.assetUrl)
        }
        timeline.draft = s.draft.map {
            TimelineView.Item(id: "\u{0}draft", start: $0.startSec, end: $0.endSec, drawEnd: $0.endSec, kind: $0.kind,
                              kindColor: kindColor($0.kind), statusColor: .white, status: "draft", ghost: false,
                              title: $0.text.isEmpty ? editor.tr("Правка") : $0.text, assetUrl: nil)
        }
        timeline.board = s.storyboard.map {
            TimelineView.Board(url: $0.url, interval: $0.intervalSec, count: Int($0.count), cols: Int($0.cols), rows: Int($0.rows),
                               tileW: Int($0.tileW), tileH: Int($0.tileH))
        }
        timeline.scenes = s.scenes.map { TimelineView.Span(start: $0.startSec, end: $0.endSec, text: $0.text) }
        timeline.subtitles = s.subtitles.map { TimelineView.Span(start: $0.startSec, end: $0.endSec, text: $0.text) }
        if s.waveformPeaks !== wavePeaks {
            wavePeaks = s.waveformPeaks
            let a = s.waveformPeaks
            timeline.setWave((0..<Int(a.size)).map { a.get(index: Int32($0)) }, bucketSec: s.waveformBucketSec)
        }
        timeline.selectedId = s.selectedId
        timeline.editable = s.editable
        timeline.moving = s.view == "move" || s.view == "range"
        timeline.rangeFrom = s.rangeFromSec.isNaN ? nil : s.rangeFromSec

        layoutMode(full: s.view == "full")

        // What is under the timeline.
        let note = s.selectedId.flatMap { id in s.notes.first { $0.id == id } }
        let draftOpen = s.view == "new" && s.draft != nil
        let draftBelow = draftOpen && !wide
        let hinting = !draftBelow && (s.view == "area" || s.view == "move")
        let choosing = !draftBelow && !hinting && note != nil
        hint.isHidden = !hinting
        if s.view == "area" { hint.show(editor.tr("Обведите область на кадре или коснитесь точки")) }
        if s.view == "move" { hint.show(editor.tr("Тяните дорожку — правка двигается")) }
        selectedTools.isHidden = !choosing
        if choosing, let note { selectedTools.update(note, s) }
        tools.isHidden = draftBelow || hinting || choosing
        tools.update(s, wide: wide)

        // The draft: under the timeline on a phone, at the side on a wide screen.
        if draftOpen, let d = s.draft {
            if wide {
                if draft.superview !== sideBottom { sideBottom.insertArrangedSubview(draft, at: 0) }
            } else if draft.superview !== bottom {
                bottom.insertArrangedSubview(draft, at: 0)
            }
            draft.isHidden = false
            draft.update(d, s)
        } else {
            if draft.text.isFirstResponder { draft.text.resignFirstResponder() }
            draft.isHidden = true
        }

        // The wide side.
        side.isHidden = !wide || full
        sideWidthNarrow.isActive = !wide
        sideWidthWide.isActive = wide
        if wide {
            sideList.update(s)
            sideButtons.isHidden = draftOpen || !s.editable
            sendWide.isEnabled = s.canSend
            sideBottom.isHidden = sideButtons.isHidden && !draftOpen
            // The draft has its own margins.
            sideBottom.directionalLayoutMargins = draftOpen ? .zero : NSDirectionalEdgeInsets(top: 12, leading: 12, bottom: 12, trailing: 12)
        }

        showToasts()
        syncModal()
        tick()
    }

    /// The full-screen view borrows the picture and the play keys; back, they return to their places.
    private func layoutMode(full nowFull: Bool) {
        guard nowFull != full else { return }
        full = nowFull
        let frameBox = mainColumn.arrangedSubviews.first { $0.tag == 1 }
        if full {
            frameView.removeFromSuperview()
            transport.removeFromSuperview()
            fullOverlay.insertSubview(frameView, at: 0)
            fullOverlay.addSubview(transport)
            frameView.translatesAutoresizingMaskIntoConstraints = false
            transport.translatesAutoresizingMaskIntoConstraints = false
            NSLayoutConstraint.activate([
                frameView.topAnchor.constraint(equalTo: fullOverlay.topAnchor),
                frameView.bottomAnchor.constraint(equalTo: fullOverlay.bottomAnchor),
                frameView.leadingAnchor.constraint(equalTo: fullOverlay.leadingAnchor),
                frameView.trailingAnchor.constraint(equalTo: fullOverlay.trailingAnchor),
                transport.leadingAnchor.constraint(equalTo: fullOverlay.leadingAnchor, constant: 12),
                transport.trailingAnchor.constraint(equalTo: fullOverlay.trailingAnchor, constant: -12),
                transport.bottomAnchor.constraint(equalTo: fullOverlay.bottomAnchor, constant: -12),
            ])
            fullOverlay.bringSubviewToFront(unfullKey)
            transport.setShowsFull(false)
        } else {
            frameView.removeFromSuperview()
            transport.removeFromSuperview()
            if let frameBox {
                frameBox.addSubview(frameView)
                NSLayoutConstraint.activate([
                    frameView.topAnchor.constraint(equalTo: frameBox.topAnchor),
                    frameView.bottomAnchor.constraint(equalTo: frameBox.bottomAnchor),
                    frameView.leadingAnchor.constraint(equalTo: frameBox.leadingAnchor, constant: 12),
                    frameView.trailingAnchor.constraint(equalTo: frameBox.trailingAnchor, constant: -12),
                ])
                if let i = mainColumn.arrangedSubviews.firstIndex(of: frameBox) {
                    mainColumn.insertArrangedSubview(transport, at: i + 1)
                }
            }
            transport.setShowsFull(true)
        }
        fullOverlay.isHidden = !full
        mainColumn.isHidden = full
        side.isHidden = !wide || full
        setNeedsUpdateOfHomeIndicatorAutoHidden()
    }

    /// The moment shown: the player's (or the seek it is making); before the video, the editor's.
    private func currentTime() -> Double {
        let t = player.now
        if t.isFinite { return t }
        return snapshot.map { $0.positionSec.isFinite ? $0.positionSec : 0 } ?? 0
    }

    /// Redraws what moves with the video: the clock, the timeline and the marks of the moment.
    private func tick() {
        guard let s = snapshot else { return }
        let now = currentTime()
        let duration = s.durationSec.isFinite && s.durationSec > 0 ? s.durationSec : (player.duration.isFinite ? player.duration : 0)
        let text = clockText(now) + " / " + clockText(duration)
        if clock.text != text { clock.text = text }
        timeline.duration = duration
        timeline.now = now

        var marks: [FrameMark] = []
        if let d = s.draft, d.hasArea { marks.append(FrameMark(x: d.x, y: d.y, w: d.w, h: d.h, color: .white)) }
        for n in s.notes where n.hasArea {
            let end = n.endSec.isNaN ? n.startSec + 0.6 : n.endSec
            if n.id == s.selectedId || (now >= n.startSec - 0.05 && now <= end) {
                marks.append(FrameMark(x: n.x, y: n.y, w: n.w, h: n.h, color: UIColor(argb: n.argb)))
            }
        }
        var ratio: CGFloat = 9.0 / 16.0
        if s.videoWidth > 0 && s.videoHeight > 0 {
            ratio = CGFloat(s.videoWidth) / CGFloat(s.videoHeight)
        } else {
            let p = player.presentationSize
            if p.width > 0 && p.height > 0 { ratio = p.width / p.height }
        }
        frameView.update(ratio: ratio, marking: s.view == "area", problem: s.problem, marks: marks)
    }

    // MARK: sheets

    private func modalWanted(_ s: NativeEditorSnapshot) -> String? {
        switch s.view {
        case "list", "versions", "send": return s.view
        case "thread":
            guard let id = s.selectedId, s.notes.contains(where: { $0.id == id }) else { return nil }
            return "thread:" + id
        default: return nil
        }
    }

    /// Puts up the sheet the editor's view asks for, or takes down the one it no longer does.
    private func syncModal() {
        guard let s = snapshot, view.window != nil, !modalMoving else { return }
        let want = modalWanted(s)
        if let m = modal, modalKey == want {
            m.update(s)
            return
        }
        if let m = modal {
            modal = nil
            modalKey = nil
            if m.presentingViewController != nil {
                modalMoving = true
                m.dismiss(animated: true) { [weak self] in
                    self?.modalMoving = false
                    self?.syncModal()
                }
            } else {
                syncModal()
            }
            return
        }
        // A file picker is up: the sheet waits for it.
        guard let want, presentedViewController == nil else { return }
        let vc: EditorDialogController
        switch want {
        case "list": vc = ListDialogController(editor: editor)
        case "versions": vc = VersionsDialogController(editor: editor)
        case "send": vc = SendDialogController(editor: editor)
        default: vc = ThreadDialogController(editor: editor, noteId: String(want.dropFirst("thread:".count)))
        }
        vc.presentationController?.delegate = self
        vc.update(s)
        modal = vc
        modalKey = want
        modalMoving = true
        present(vc, animated: true) { [weak self] in
            self?.modalMoving = false
            self?.syncModal()
        }
    }

    func presentationControllerDidDismiss(_ presentationController: UIPresentationController) {
        guard let m = modal, presentationController.presentedViewController === m else { return }
        modal = nil
        modalKey = nil
        if let s = snapshot, s.view == m.kind { editor.setView(view: nil) }
    }

    // MARK: toasts

    private func showLocalToast(_ title: String, detail: String? = nil, danger: Bool = false) {
        localToastId += 1
        let id = localToastId
        localToasts.append(LocalToast(id: id, title: title, detail: detail, danger: danger))
        showToasts()
        DispatchQueue.main.asyncAfter(deadline: .now() + 2.5) { [weak self] in
            self?.localToasts.removeAll { $0.id == id }
            self?.showToasts()
        }
    }

    private func showToasts() {
        var all: [(String, String, String?, Bool)] = []
        for t in snapshot?.toasts ?? [] { all.append(("k\(t.id)", t.title, t.detail, t.danger)) }
        for t in localToasts { all.append(("l\(t.id)", t.title, t.detail, t.danger)) }
        let key = all.map { $0.0 }.joined(separator: ",")
        guard key != toastKey else { return }
        toastKey = key
        toastStack.arrangedSubviews.forEach { $0.removeFromSuperview() }
        for t in all { toastStack.addArrangedSubview(ToastView(title: t.1, detail: t.2, danger: t.3)) }
        view.bringSubviewToFront(toastStack)
    }

    // MARK: files for an «image» or «audio» edit

    private static let maxFileBytes = 20 * 1024 * 1024

    private func pickFile(_ kind: String) {
        if kind == "image" {
            var config = PHPickerConfiguration()
            config.filter = .images
            config.selectionLimit = 1
            let picker = PHPickerViewController(configuration: config)
            picker.delegate = self
            present(picker, animated: true)
        } else {
            let picker = UIDocumentPickerViewController(forOpeningContentTypes: [.audio], asCopy: true)
            picker.delegate = self
            picker.allowsMultipleSelection = false
            present(picker, animated: true)
        }
    }

    func picker(_ picker: PHPickerViewController, didFinishPicking results: [PHPickerResult]) {
        picker.dismiss(animated: true)
        guard let provider = results.first?.itemProvider else { return }
        let typeId = provider.registeredTypeIdentifiers.first { UTType($0)?.conforms(to: .image) == true } ?? UTType.image.identifier
        provider.loadFileRepresentation(forTypeIdentifier: typeId) { [weak self] url, _ in
            // The file is gone once this returns: read it here.
            guard let url, let data = try? Data(contentsOf: url) else { return }
            let type = UTType(typeId) ?? UTType(filenameExtension: url.pathExtension)
            let ext = type?.preferredFilenameExtension ?? url.pathExtension
            let base = provider.suggestedName ?? url.deletingPathExtension().lastPathComponent
            let name = ext.isEmpty ? base : base + "." + ext
            self?.hand(name: name, mimeType: type?.preferredMIMEType ?? "image/jpeg", data: data)
        }
    }

    func documentPicker(_ controller: UIDocumentPickerViewController, didPickDocumentsAt urls: [URL]) {
        guard let url = urls.first else { return }
        DispatchQueue.global(qos: .userInitiated).async { [weak self] in
            let scoped = url.startAccessingSecurityScopedResource()
            defer { if scoped { url.stopAccessingSecurityScopedResource() } }
            guard let data = try? Data(contentsOf: url) else { return }
            let mime = UTType(filenameExtension: url.pathExtension)?.preferredMIMEType ?? "application/octet-stream"
            self?.hand(name: url.lastPathComponent, mimeType: mime, data: data)
        }
    }

    /// Gives the bytes to the editor (it uploads them and names the file in the draft); too big — a toast.
    private func hand(name: String, mimeType: String, data: Data) {
        if data.count > Self.maxFileBytes {
            DispatchQueue.main.async { [weak self] in
                guard let self else { return }
                self.showLocalToast(self.editor.tr("Файл слишком большой"), detail: name, danger: true)
            }
            return
        }
        DispatchQueue.main.async { [weak self] in
            guard let self else { return }
            NativeEditorRegistry.shared.attachFile(editor: self.editor, name: name, mimeType: mimeType, data: data)
        }
    }
}
