import UIKit
import ComposeApp

/**
 * The tracks under a fixed white playhead in the middle, top to bottom as on the site (Timeline.tsx): the seconds,
 * «Кадры» (tiles of the storyboard sprite), «Сцены», «Субтитры», «Звук» (the waveform) and «Правки» (the edits in
 * lanes, so that overlapping ones don't cover each other). A track shows only when it has something; «Правки» always.
 *
 * A tap on an edit chooses it, on a scene goes to its start, elsewhere seeks; a sideways drag moves the video; in the
 * «move» view it moves the chosen edit, and the ends of a chosen span can be dragged to stretch it. An upright drag
 * scrolls the tracks when they are taller than the view.
 */
final class TimelineView: UIView {
    /// Points per second.
    static let pps: CGFloat = 44
    static let rulerHeight: CGFloat = 14
    static let framesHeight: CGFloat = 40
    static let scenesHeight: CGFloat = 20
    static let subtitlesHeight: CGFloat = 18
    static let waveHeight: CGFloat = 28
    static let laneHeight: CGFloat = 22
    static let gap: CGFloat = 3
    /// A moment's chip, centred on its second.
    static let pointWidth: CGFloat = 20

    struct Item: Equatable {
        var id: String
        var start: Double
        /// The edit's own end (NaN — a moment): what is stretched and saved.
        var end: Double
        /// Where its bar ends (for a sound, the start + the file's length); NaN — a moment.
        var drawEnd: Double
        var kind: String
        var kindColor: UIColor
        var statusColor: UIColor
        /// open | done | declined | draft
        var status: String
        var ghost: Bool
        var title: String
        var assetUrl: String?

        var stretchable: Bool { !end.isNaN && kind != "audio" && !ghost && status != "draft" }
    }

    struct Span: Equatable {
        var start: Double, end: Double, text: String
    }

    struct Board: Equatable {
        var url: String, interval: Double, count: Int, cols: Int, rows: Int, tileW: Int, tileH: Int
    }

    enum Track: String { case frames, scenes, subtitles, wave, notes }

    // MARK: what it shows

    var now: Double = 0 { didSet { if now != oldValue { setNeedsDisplay() } } }
    var duration: Double = 0 { didSet { if duration != oldValue { setNeedsDisplay() } } }
    var items: [Item] = [] { didSet { if items != oldValue { relayout() } } }
    var draft: Item? {
        didSet {
            guard draft != oldValue else { return }
            if draft != nil && oldValue == nil { reveal = draft?.id }
            relayout()
        }
    }
    var board: Board? { didSet { if board != oldValue { tiles = [:]; relayout() } } }
    var scenes: [Span] = [] { didSet { if scenes != oldValue { relayout() } } }
    var subtitles: [Span] = [] { didSet { if subtitles != oldValue { relayout() } } }
    /// Peaks of the sound, 0..1, one every [bucketSec]; set with [setWave].
    private(set) var peaks: [Float] = []
    private(set) var bucketSec: Double = 0
    private var peakMax: Float = 1
    var selectedId: String? {
        didSet {
            guard selectedId != oldValue else { return }
            reveal = selectedId
            showReveal()
            setNeedsDisplay()
        }
    }
    /// An edit whose lane should be scrolled into sight once it can be (the chosen one, the new draft).
    private var reveal: String?
    var editable = false
    /// The «move» or «range» view: a drag moves the chosen edit.
    var moving = false
    /// «Отрезок» was pressed at this second and waits for its end.
    var rangeFrom: Double? { didSet { if rangeFrom != oldValue { setNeedsDisplay() } } }
    /// The names of the tracks, in the app's language.
    var names: [Track: String] = [:] { didSet { if names != oldValue { relayout() } } }
    /// The tallest it asks to be; taller tracks scroll upright inside.
    var maxHeight: CGFloat = 180 { didSet { if maxHeight != oldValue { onHeight?() } } }

    /// Loads a picture by its path (it needs the connection's token); the answer comes on the main thread.
    var loader: ((String, @escaping (UIImage?) -> Void) -> Void)?

    var onSelect: ((String) -> Void)?
    var onSeek: ((Double) -> Void)?
    var onDragStart: (() -> Void)?
    var onRetime: ((String, Double, Double) -> Void)?
    /// The height it wants changed (tracks or lanes came or went).
    var onHeight: (() -> Void)?

    // MARK: layout of the tracks

    private var tracks: [(track: Track, y: CGFloat, h: CGFloat)] = []
    private var lanes: [String: Int] = [:]
    private var laneCount = 1
    private(set) var contentHeight: CGFloat = 0
    /// What it asks of the layout: all of its tracks, but no more than [maxHeight].
    var preferredHeight: CGFloat { min(contentHeight, maxHeight) }
    private var yOffset: CGFloat = 0

    // MARK: pictures

    private var images: [String: UIImage] = [:]
    private var requested: Set<String> = []
    private var tiles: [Int: UIImage] = [:]
    private var symbols: [String: UIImage] = [:]

    // MARK: touches

    private enum Drag { case scrub, scroll, start, end, move }
    private var dragMode: Drag?
    private var shift: (Double, Double) = (0, 0)
    private var scrubFrom: Double = 0
    private var scrollFrom: CGFloat = 0

    override init(frame: CGRect) {
        super.init(frame: frame)
        backgroundColor = .clear
        isOpaque = false
        clipsToBounds = true
        contentMode = .redraw
        mark(self, "timeline")
        isAccessibilityElement = true
        accessibilityTraits = .allowsDirectInteraction
        addGestureRecognizer(UITapGestureRecognizer(target: self, action: #selector(tapped(_:))))
        let pan = UIPanGestureRecognizer(target: self, action: #selector(panned(_:)))
        pan.maximumNumberOfTouches = 1
        addGestureRecognizer(pan)
        relayout()
    }

    required init?(coder: NSCoder) { fatalError() }

    /// The sound, copied once when it changes (not on every draw).
    func setWave(_ peaks: [Float], bucketSec: Double) {
        guard peaks != self.peaks || bucketSec != self.bucketSec else { return }
        self.peaks = peaks
        self.bucketSec = bucketSec
        peakMax = max(0.01, peaks.max() ?? 0)
        relayout()
    }

    private func relayout() {
        var y = Self.rulerHeight
        var out: [(Track, CGFloat, CGFloat)] = []
        func add(_ t: Track, _ h: CGFloat) {
            out.append((t, y, h))
            y += h + Self.gap
        }
        if let b = board, b.count > 0, b.cols > 0, b.rows > 0, b.tileW > 0, b.tileH > 0 { add(.frames, Self.framesHeight) }
        if !scenes.isEmpty { add(.scenes, Self.scenesHeight) }
        if !subtitles.isEmpty { add(.subtitles, Self.subtitlesHeight) }
        if !peaks.isEmpty && bucketSec > 0 { add(.wave, Self.waveHeight) }
        lanes = Self.lanesOf(items + (draft.map { [$0] } ?? []))
        laneCount = max(1, (lanes.values.max() ?? -1) + 1)
        add(.notes, CGFloat(laneCount) * Self.laneHeight + 2)
        tracks = out.map { (track: $0.0, y: $0.1, h: $0.2) }
        let height = y + 1
        accessibilityValue = tracks.map { names[$0.track] ?? $0.track.rawValue }.joined(separator: ", ")
        if height != contentHeight {
            contentHeight = height
            onHeight?()
        }
        clampScroll()
        showReveal()
        setNeedsDisplay()
    }

    /// Scrolls upright so that the lane of [reveal] is in sight.
    private func showReveal() {
        guard let id = reveal, bounds.height > 0 else { return }
        reveal = nil
        guard let t = track(.notes), let lane = lanes[id] else { return }
        let top = t.y + CGFloat(lane) * Self.laneHeight - 2
        let bottom = top + Self.laneHeight + 4
        if top < yOffset { yOffset = top } else if bottom > yOffset + bounds.height { yOffset = bottom - bounds.height }
        clampScroll()
        setNeedsDisplay()
    }

    /// Greedy lanes (lanesOf in Timeline.tsx): each edit goes to the first lane free at its start. A moment and a short
    /// span still take their chip's room.
    static func lanesOf(_ notes: [Item]) -> [String: Int] {
        var ends: [Double] = []
        var out: [String: Int] = [:]
        let half = Double(pointWidth / 2 / pps)
        let minW = Double(pointWidth / pps)
        let extents = notes.map { n -> (String, Double, Double) in
            let e = n.drawEnd.isNaN ? n.end : n.drawEnd
            if e.isNaN { return (n.id, n.start - half, n.start + half) }
            return (n.id, n.start, max(e, n.start + minW))
        }
        for (id, from, to) in extents.sorted(by: { $0.1 < $1.1 }) {
            let lane = ends.firstIndex { $0 <= from } ?? ends.count
            if lane == ends.count { ends.append(to) } else { ends[lane] = to }
            out[id] = lane
        }
        return out
    }

    private func track(_ t: Track) -> (y: CGFloat, h: CGFloat)? {
        tracks.first { $0.track == t }.map { ($0.y, $0.h) }
    }

    private var overflow: CGFloat { max(0, contentHeight - bounds.height) }

    private func clampScroll() {
        yOffset = min(max(yOffset, 0), overflow)
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        clampScroll()
        showReveal()
    }

    private var center0: CGFloat { bounds.width / 2 }
    private func x0(_ at: Double) -> CGFloat { center0 - CGFloat(at) * Self.pps }
    /// How long the tracks are: the video's length, or what the storyboard and the sound cover while it is unknown.
    private var length: Double {
        if duration.isFinite && duration > 0 { return duration }
        if let b = board { return b.interval * Double(b.count) }
        return Double(peaks.count) * bucketSec
    }

    // MARK: pictures

    private func image(_ url: String) -> UIImage? {
        if let i = images[url] { return i }
        if !requested.contains(url), let loader {
            requested.insert(url)
            loader(url) { [weak self] img in
                guard let self, let img else { return }
                self.images[url] = img
                if url == self.board?.url { self.tiles = [:] }
                self.setNeedsDisplay()
            }
        }
        return nil
    }

    /// The tile [index] cut from the sprite once, then kept.
    private func tile(_ index: Int, _ b: Board, _ sprite: UIImage) -> UIImage? {
        if let t = tiles[index] { return t }
        guard let cg = sprite.cgImage else { return nil }
        // The sprite's pixels per tile (it may have come at another scale than its declared size).
        let sx = CGFloat(cg.width) / CGFloat(b.cols * b.tileW)
        let sy = CGFloat(cg.height) / CGFloat(b.rows * b.tileH)
        let r = CGRect(x: CGFloat((index % b.cols) * b.tileW) * sx, y: CGFloat((index / b.cols) * b.tileH) * sy,
                       width: CGFloat(b.tileW) * sx, height: CGFloat(b.tileH) * sy).integral
        guard let crop = cg.cropping(to: r) else { return nil }
        let t = UIImage(cgImage: crop)
        tiles[index] = t
        return t
    }

    private func symbol(for kind: String) -> UIImage? {
        if let s = symbols[kind] { return s }
        let name: String
        switch kind {
        case "text": name = "textformat"
        case "image": name = "photo"
        case "audio": name = "music.note"
        case "chunk": name = "puzzlepiece"
        default: name = "text.bubble"
        }
        let s = UIImage(systemName: name, withConfiguration: UIImage.SymbolConfiguration(pointSize: 10, weight: .semibold))?
            .withTintColor(.white, renderingMode: .alwaysOriginal)
        symbols[kind] = s
        return s
    }

    // MARK: touches

    @objc private func tapped(_ g: UITapGestureRecognizer) {
        let at = g.location(in: self)
        let y = at.y + yOffset
        let time = Double((at.x - x0(now)) / Self.pps)
        if let t = track(.notes), y >= t.y - 4 {
            if let hit = noteAt(CGPoint(x: at.x, y: y)) {
                onSelect?(hit.id)
                return
            }
        } else if let t = track(.scenes), y >= t.y, y <= t.y + t.h,
                  let scene = scenes.first(where: { time >= $0.start && time <= $0.end }) {
            onSeek?(max(scene.start, 0))
            return
        }
        onSeek?(min(max(time, 0), max(length, 0)))
    }

    /// The edit under a point of the content (not the draft): the chosen one first, then the topmost drawn.
    private func noteAt(_ p: CGPoint) -> Item? {
        let x0 = self.x0(now)
        let ordered = items.filter { $0.id == selectedId } + items.reversed().filter { $0.id != selectedId }
        return ordered.first { rect(of: $0, x0: x0).insetBy(dx: -6, dy: -3).contains(p) }
    }

    /// Only a sideways drag is the timeline's, or an upright one when its tracks are taller than it.
    override func gestureRecognizerShouldBegin(_ g: UIGestureRecognizer) -> Bool {
        guard let pan = g as? UIPanGestureRecognizer, pan.view === self else { return super.gestureRecognizerShouldBegin(g) }
        let v = pan.velocity(in: self)
        return abs(v.x) >= abs(v.y) || overflow > 0
    }

    @objc private func panned(_ g: UIPanGestureRecognizer) {
        let t = g.translation(in: self)
        let dx = Double(t.x / Self.pps)
        switch g.state {
        case .began:
            let v = g.velocity(in: self)
            if abs(v.y) > abs(v.x) && overflow > 0 {
                dragMode = .scroll
                scrollFrom = yOffset
                scroll(t.y)
                return
            }
            onDragStart?()
            let loc = g.location(in: self)
            let at = CGPoint(x: loc.x - t.x, y: loc.y - t.y + yOffset)
            dragMode = .scrub
            scrubFrom = now
            if editable, let n = items.first(where: { $0.id == selectedId }), !n.ghost {
                let r = rect(of: n, x0: x0(now))
                let onBar = at.y >= r.minY - 10 && at.y <= r.maxY + 10
                let grab: CGFloat = 22
                if n.stretchable && onBar && abs(at.x - r.minX) < grab { dragMode = .start }
                else if n.stretchable && onBar && abs(at.x - r.maxX) < grab { dragMode = .end }
                else if moving { dragMode = .move }
            }
            shift = (0, 0)
            drag(dx)
        case .changed:
            if dragMode == .scroll { scroll(t.y) } else { drag(dx) }
        case .ended:
            if dragMode == .scroll { scroll(t.y); dragMode = nil; return }
            drag(dx)
            if dragMode == .start || dragMode == .end || dragMode == .move,
               let id = selectedId, let n = items.first(where: { $0.id == id }) {
                onRetime?(id, n.start + shift.0, n.end.isNaN ? .nan : n.end + shift.1)
            }
            dragMode = nil
            shift = (0, 0)
            setNeedsDisplay()
        default:
            dragMode = nil
            shift = (0, 0)
            setNeedsDisplay()
        }
    }

    private func scroll(_ dy: CGFloat) {
        yOffset = scrollFrom - dy
        clampScroll()
        setNeedsDisplay()
    }

    /// [dx] — seconds the finger went since the start of the drag.
    private func drag(_ dx: Double) {
        switch dragMode {
        case .start: shift = (dx, 0)
        case .end: shift = (0, dx)
        case .move: shift = (dx, dx)
        default:
            onSeek?(min(max(scrubFrom - dx, 0), max(length, 0)))
            return
        }
        setNeedsDisplay()
    }

    // MARK: geometry of an edit

    /// Where an edit is drawn, in content coordinates, with the drag in progress applied to the chosen one.
    private func rect(of n: Item, x0: CGFloat) -> CGRect {
        guard let t = track(.notes) else { return .zero }
        var from = n.start
        var to = n.drawEnd.isNaN ? n.end : n.drawEnd
        if dragMode != nil && dragMode != .scrub && dragMode != .scroll && n.id == selectedId && n.status != "draft" {
            from += shift.0
            if !to.isNaN { to += n.stretchable ? shift.1 : shift.0 }
        }
        let y = t.y + 1 + CGFloat(lanes[n.id] ?? 0) * Self.laneHeight
        let h = Self.laneHeight - 4
        let x = x0 + CGFloat(from) * Self.pps
        if to.isNaN { return CGRect(x: x - Self.pointWidth / 2, y: y, width: Self.pointWidth, height: h) }
        return CGRect(x: x, y: y, width: max(CGFloat(to - from) * Self.pps, Self.pointWidth), height: h)
    }

    // MARK: drawing

    private static let labelFont = UIFont.systemFont(ofSize: 10, weight: .medium)
    private static let smallFont = UIFont.systemFont(ofSize: 9, weight: .medium)
    private static let rulerFont = UIFont.monospacedDigitSystemFont(ofSize: 8.5, weight: .regular)
    private static let oneLine: NSParagraphStyle = {
        let p = NSMutableParagraphStyle()
        p.lineBreakMode = .byTruncatingTail
        return p
    }()

    private func text(_ s: String, in r: CGRect, font: UIFont, color: UIColor) {
        guard r.width > 8, !s.isEmpty else { return }
        let h = font.lineHeight
        let box = CGRect(x: r.minX, y: r.midY - h / 2, width: r.width, height: h)
        (s as NSString).draw(with: box, options: [.usesLineFragmentOrigin, .truncatesLastVisibleLine],
                             attributes: [.font: font, .foregroundColor: color, .paragraphStyle: Self.oneLine], context: nil)
    }

    override func draw(_ rect: CGRect) {
        guard let ctx = UIGraphicsGetCurrentContext() else { return }
        let x0 = self.x0(now)
        let width = bounds.width
        let len = length
        ctx.saveGState()
        ctx.translateBy(x: 0, y: -yOffset)

        drawRuler(ctx, x0: x0, width: width, len: len)
        for t in tracks {
            // Only the tracks in sight.
            guard t.y + t.h >= yOffset, t.y <= yOffset + bounds.height else { continue }
            switch t.track {
            case .frames: drawFrames(ctx, x0: x0, width: width, len: len, y: t.y, h: t.h)
            case .scenes: drawSpans(ctx, scenes, x0: x0, width: width, y: t.y, h: t.h, scenes: true)
            case .subtitles: drawSpans(ctx, subtitles, x0: x0, width: width, y: t.y, h: t.h, scenes: false)
            case .wave: drawWave(ctx, x0: x0, width: width, y: t.y, h: t.h)
            case .notes: drawNotes(ctx, x0: x0, width: width, y: t.y, h: t.h)
            }
        }
        if let from = rangeFrom {
            let x = x0 + CGFloat(from) * Self.pps
            ctx.setFillColor(UIColor(white: 1, alpha: 0.12).cgColor)
            ctx.fill(CGRect(x: min(x, center0), y: 0, width: abs(center0 - x), height: contentHeight))
            ctx.setFillColor(UIColor(white: 1, alpha: 0.5).cgColor)
            ctx.fill(CGRect(x: min(x, center0), y: Self.rulerHeight - 4, width: abs(center0 - x), height: 3))
        }
        drawNames(ctx, x0: x0)
        ctx.restoreGState()

        // The playhead.
        ctx.setFillColor(UIColor.white.cgColor)
        ctx.fill(CGRect(x: center0 - 1, y: 0, width: 2, height: bounds.height))
        // Where the upright scroll is.
        if overflow > 0 {
            let h = max(16, bounds.height * bounds.height / contentHeight)
            let y = (bounds.height - h) * yOffset / overflow
            ctx.setFillColor(UIColor(white: 1, alpha: 0.35).cgColor)
            ctx.addPath(UIBezierPath(roundedRect: CGRect(x: width - 3, y: y, width: 2, height: h), cornerRadius: 1).cgPath)
            ctx.fillPath()
        }
    }

    /// A dot every second, a time every five.
    private func drawRuler(_ ctx: CGContext, x0: CGFloat, width: CGFloat, len: Double) {
        guard len.isFinite && len > 0 else { return }
        let first = max(0, Int(floor(Double(-x0 / Self.pps))) - 1)
        let last = min(Int(len), Int(ceil(Double((width - x0) / Self.pps))))
        guard first <= last else { return }
        let dot = UIColor(rgb: 0x5A5A62)
        let y = Self.rulerHeight - 5
        for sec in first...last {
            let x = x0 + CGFloat(sec) * Self.pps
            ctx.setFillColor(dot.cgColor)
            if sec % 5 == 0 {
                ctx.fill(CGRect(x: x - 0.5, y: y - 3, width: 1, height: 6))
                text(clockText(Double(sec)), in: CGRect(x: x + 3, y: 0, width: 40, height: Self.rulerHeight - 3),
                     font: Self.rulerFont, color: EditorStyle.muted)
            } else {
                ctx.fillEllipse(in: CGRect(x: x - 1.5, y: y - 1.5, width: 3, height: 3))
            }
        }
    }

    /// Cells of the tile's own shape at the track's height, from the video's start; each shows the tile of its middle.
    private func drawFrames(_ ctx: CGContext, x0: CGFloat, width: CGFloat, len: Double, y: CGFloat, h: CGFloat) {
        guard let b = board, len > 0 else { return }
        let total = CGFloat(len) * Self.pps
        let visible = CGRect(x: max(x0, 0), y: y, width: max(0, min(x0 + total, width) - max(x0, 0)), height: h)
        guard visible.width > 0 else { return }
        ctx.setFillColor(UIColor(rgb: 0x1F1F24).cgColor)
        ctx.fill(visible)
        guard let sprite = image(b.url) else { return }
        let cellW = max(8, CGFloat(b.tileW) * h / CGFloat(b.tileH))
        let first = max(0, Int(floor(-x0 / cellW)))
        let last = min(Int(ceil(total / cellW)) - 1, Int(floor((width - x0) / cellW)))
        guard first <= last else { return }
        ctx.saveGState()
        ctx.clip(to: visible)
        for i in first...last {
            let mid = (CGFloat(i) * cellW + cellW / 2) / Self.pps
            let index = min(b.count - 1, max(0, Int(Double(mid) / max(b.interval, 0.001))))
            guard let tile = tile(index, b, sprite) else { continue }
            tile.draw(in: CGRect(x: x0 + CGFloat(i) * cellW, y: y, width: cellW, height: h))
        }
        // Thin seams between the cells.
        ctx.setFillColor(UIColor(white: 0, alpha: 0.35).cgColor)
        for i in first...last { ctx.fill(CGRect(x: x0 + CGFloat(i + 1) * cellW - 0.5, y: y, width: 0.5, height: h)) }
        ctx.restoreGState()
    }

    /// Scenes: alternating grey blocks with their labels; subtitles: small amber blocks with their words.
    private func drawSpans(_ ctx: CGContext, _ spans: [Span], x0: CGFloat, width: CGFloat, y: CGFloat, h: CGFloat, scenes: Bool) {
        for (i, s) in spans.enumerated() {
            let x = x0 + CGFloat(s.start) * Self.pps
            let w = max(scenes ? 4 : 3, CGFloat(s.end - s.start) * Self.pps - 1)
            guard x + w >= 0, x <= width else { continue }
            let r = CGRect(x: x, y: y + 1, width: w, height: h - 2)
            let path = UIBezierPath(roundedRect: r, cornerRadius: 3).cgPath
            let fill: UIColor, line: UIColor, ink: UIColor
            if scenes {
                fill = UIColor(rgb: i % 2 == 0 ? 0x475569 : 0x334155)
                line = UIColor(rgb: i % 2 == 0 ? 0x64748B : 0x475569)
                ink = UIColor(rgb: 0xE2E8F0)
            } else {
                fill = UIColor(rgb: 0x78350F)
                line = UIColor(rgb: 0x92400E)
                ink = UIColor(rgb: 0xFEF3C7)
            }
            ctx.setFillColor(fill.cgColor)
            ctx.addPath(path)
            ctx.fillPath()
            ctx.setStrokeColor(line.cgColor)
            ctx.setLineWidth(0.5)
            ctx.addPath(path)
            ctx.strokePath()
            // The words stay in sight while the block's start is off the left edge.
            let from = max(r.minX, 0) + 4
            text(s.text, in: CGRect(x: from, y: r.minY, width: r.maxX - from - 3, height: r.height),
                 font: scenes ? Self.labelFont : Self.smallFont, color: ink)
        }
    }

    /// Bars of the sound, normalised to its loudest peak; buckets thinner than 2 pt are joined by their max.
    private func drawWave(_ ctx: CGContext, x0: CGFloat, width: CGFloat, y: CGFloat, h: CGFloat) {
        let bucketW = CGFloat(bucketSec) * Self.pps
        guard bucketW > 0, !peaks.isEmpty else { return }
        let group = max(1, Int(ceil(2 / bucketW)))
        let barW = bucketW * CGFloat(group)
        let groups = (peaks.count + group - 1) / group
        let first = max(0, Int(floor(-x0 / barW)))
        let last = min(groups - 1, Int(ceil((width - x0) / barW)))
        guard first <= last else { return }
        let mid = y + h / 2
        let path = CGMutablePath()
        for g in first...last {
            var p: Float = 0
            let from = g * group
            for k in from..<min(from + group, peaks.count) { p = max(p, peaks[k]) }
            let bh = max(1, CGFloat(p / peakMax) * (h - 2))
            path.addRect(CGRect(x: x0 + CGFloat(g) * barW, y: mid - bh / 2, width: max(1, barW * 0.8), height: bh))
        }
        ctx.setFillColor(UIColor(rgb: 0x22D3EE, alpha: 0.85).cgColor)
        ctx.addPath(path)
        ctx.fillPath()
    }

    private func drawNotes(_ ctx: CGContext, x0: CGFloat, width: CGFloat, y: CGFloat, h: CGFloat) {
        // Faint lines between the lanes.
        if laneCount > 1 {
            ctx.setFillColor(UIColor(white: 1, alpha: 0.04).cgColor)
            for l in stride(from: 1, to: laneCount, by: 2) {
                ctx.fill(CGRect(x: 0, y: y + CGFloat(l) * Self.laneHeight - 1, width: width, height: Self.laneHeight))
            }
        }
        var chosen: Item?
        for n in items {
            if n.id == selectedId { chosen = n; continue }
            drawNote(ctx, n, x0: x0, width: width, selected: false)
        }
        if let d = draft { drawNote(ctx, d, x0: x0, width: width, selected: false) }
        // The chosen one last, over its neighbours.
        if let chosen { drawNote(ctx, chosen, x0: x0, width: width, selected: true) }
    }

    private func drawNote(_ ctx: CGContext, _ n: Item, x0: CGFloat, width: CGFloat, selected: Bool) {
        let r = rect(of: n, x0: x0)
        guard r.maxX >= -4, r.minX <= width + 4 else { return }
        ctx.saveGState()
        if n.ghost { ctx.setAlpha(0.35) }
        let path = UIBezierPath(roundedRect: r, cornerRadius: 5).cgPath
        let settled = n.status == "done" || n.status == "declined"
        ctx.setFillColor(n.kindColor.withAlphaComponent(n.status == "draft" ? 0.45 : settled ? 0.7 : 0.95).cgColor)
        ctx.addPath(path)
        ctx.fillPath()

        // The border by its status: done light green, declined dashed red, the draft dashed white.
        switch n.status {
        case "done":
            ctx.setStrokeColor(UIColor(rgb: 0x6EE7B7).cgColor)
            ctx.setLineWidth(1)
        case "declined":
            ctx.setStrokeColor(UIColor(rgb: 0xFCA5A5).cgColor)
            ctx.setLineWidth(1)
            ctx.setLineDash(phase: 0, lengths: [3, 2])
        case "draft":
            ctx.setStrokeColor(UIColor.white.cgColor)
            ctx.setLineWidth(1.5)
            ctx.setLineDash(phase: 0, lengths: [4, 3])
        default:
            ctx.setStrokeColor(UIColor(white: 0, alpha: 0.25).cgColor)
            ctx.setLineWidth(0.5)
        }
        ctx.addPath(UIBezierPath(roundedRect: r.insetBy(dx: 0.5, dy: 0.5), cornerRadius: 4.5).cgPath)
        ctx.strokePath()
        ctx.setLineDash(phase: 0, lengths: [])

        // Inside: the kind's sign, ✓ / ✗, the picture, the words — what fits, kept in sight at the left edge.
        ctx.saveGState()
        ctx.clip(to: r.insetBy(dx: 1, dy: 1))
        let point = r.width <= Self.pointWidth
        var x = point ? r.midX - 6 : max(r.minX, 0) + 4
        let right = r.maxX - 3
        if let s = symbol(for: n.kind) {
            let sz = s.size
            s.draw(in: CGRect(x: x + (12 - sz.width) / 2, y: r.midY - sz.height / 2, width: sz.width, height: sz.height))
            x += 14
        }
        if !point {
            if n.status == "done" || n.status == "declined", right - x > 10 {
                text(n.status == "done" ? "✓" : "✗", in: CGRect(x: x, y: r.minY, width: 10, height: r.height),
                     font: Self.smallFont, color: .white)
                x += 10
            }
            if n.kind == "image", let url = n.assetUrl, right - x >= r.height + 4 {
                let box = CGRect(x: x, y: r.minY + 2, width: r.height - 4, height: r.height - 4)
                if let img = image(url) {
                    ctx.saveGState()
                    ctx.addPath(UIBezierPath(roundedRect: box, cornerRadius: 2).cgPath)
                    ctx.clip()
                    img.draw(in: fill(img.size, box))
                    ctx.restoreGState()
                } else {
                    ctx.setFillColor(UIColor(white: 0, alpha: 0.25).cgColor)
                    ctx.fill(box)
                }
                x += box.width + 3
            }
            let dot = !settled && n.status != "draft" && r.width >= 40
            text(n.title, in: CGRect(x: x, y: r.minY, width: right - x - (dot ? 7 : 0), height: r.height),
                 font: Self.smallFont, color: .white)
            if dot {
                ctx.setFillColor(n.statusColor.cgColor)
                ctx.fillEllipse(in: CGRect(x: r.maxX - 8, y: r.minY + 3, width: 5, height: 5))
            }
        }
        ctx.restoreGState()

        if selected {
            ctx.setStrokeColor(UIColor.white.cgColor)
            ctx.setLineWidth(2)
            ctx.addPath(UIBezierPath(roundedRect: r.insetBy(dx: -1.5, dy: -1.5), cornerRadius: 6).cgPath)
            ctx.strokePath()
            if editable && n.stretchable {
                ctx.setFillColor(UIColor.white.cgColor)
                ctx.addPath(UIBezierPath(roundedRect: CGRect(x: r.minX - 3, y: r.minY - 2, width: 6, height: r.height + 4), cornerRadius: 2).cgPath)
                ctx.addPath(UIBezierPath(roundedRect: CGRect(x: r.maxX - 3, y: r.minY - 2, width: 6, height: r.height + 4), cornerRadius: 2).cgPath)
                ctx.fillPath()
            }
        }
        ctx.restoreGState()
    }

    /// [size] scaled to cover [box], centred.
    private func fill(_ size: CGSize, _ box: CGRect) -> CGRect {
        guard size.width > 0, size.height > 0 else { return box }
        let s = max(box.width / size.width, box.height / size.height)
        let w = size.width * s, h = size.height * s
        return CGRect(x: box.midX - w / 2, y: box.midY - h / 2, width: w, height: h)
    }

    /// The tracks' names, small, at the left edge — only while nothing is under them (the video starts to their right).
    private func drawNames(_ ctx: CGContext, x0: CGFloat) {
        for t in tracks {
            guard let name = names[t.track], !name.isEmpty else { continue }
            let attrs: [NSAttributedString.Key: Any] = [.font: Self.smallFont, .foregroundColor: UIColor(white: 1, alpha: 0.75)]
            let size = (name as NSString).size(withAttributes: attrs)
            let box = CGRect(x: 3, y: t.y + 1, width: size.width + 8, height: size.height + 2)
            guard x0 >= box.maxX + 4 else { continue }
            ctx.setFillColor(UIColor(white: 0, alpha: 0.55).cgColor)
            ctx.addPath(UIBezierPath(roundedRect: box, cornerRadius: 4).cgPath)
            ctx.fillPath()
            (name as NSString).draw(at: CGPoint(x: box.minX + 4, y: box.minY + 1), withAttributes: attrs)
        }
    }
}

/// The colour of an edit's kind, as the site's timeline (for the draft, which carries no colour of its own).
func kindColor(_ kind: String) -> UIColor {
    switch kind {
    case "text": return UIColor(rgb: 0x0EA5E9)
    case "image": return UIColor(rgb: 0x10B981)
    case "audio": return UIColor(rgb: 0xF97316)
    case "chunk": return UIColor(rgb: 0xEC4899)
    default: return UIColor(rgb: 0x8B5CF6)
    }
}
