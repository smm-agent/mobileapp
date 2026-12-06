import UIKit
import ComposeApp

/**
 * The tracks under a fixed white playhead in the middle (Timeline.kt): the edits above as dots (a moment) and
 * bars (a span). A tap on an edit chooses it, elsewhere it seeks; a sideways drag moves the video; in the «move»
 * view it moves the chosen edit, and the ends of a chosen span can be dragged to stretch it.
 */
final class TimelineView: UIView {
    static let framesTop: CGFloat = 30
    static let framesHeight: CGFloat = 56
    static let notesTop: CGFloat = 2
    static let waveTop: CGFloat = framesTop + framesHeight + 4
    static let waveHeight: CGFloat = 36
    static let height: CGFloat = waveTop + waveHeight + 4
    /// Points per second.
    static let pps: CGFloat = 44

    struct Item: Equatable {
        var id: String, start: Double, end: Double, color: UIColor
    }

    var now: Double = 0 { didSet { if now != oldValue { setNeedsDisplay() } } }
    var duration: Double = 0
    var items: [Item] = [] { didSet { if items != oldValue { setNeedsDisplay() } } }
    var selectedId: String? { didSet { if selectedId != oldValue { setNeedsDisplay() } } }
    var editable = false
    /// The «move» or «range» view: a drag moves the chosen edit.
    var moving = false
    /// «Отрезок» was pressed at this second and waits for its end.
    var rangeFrom: Double? { didSet { if rangeFrom != oldValue { setNeedsDisplay() } } }

    var onSelect: ((String) -> Void)?
    var onSeek: ((Double) -> Void)?
    var onDragStart: (() -> Void)?
    var onRetime: ((String, Double, Double) -> Void)?

    private var edge: String?
    private var shift: (Double, Double) = (0, 0)
    private var scrubFrom: Double = 0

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
    }

    required init?(coder: NSCoder) { fatalError() }

    private var center0: CGFloat { bounds.width / 2 }
    private func x0(_ at: Double) -> CGFloat { center0 - CGFloat(at) * Self.pps }

    // MARK: touches

    @objc private func tapped(_ g: UITapGestureRecognizer) {
        let at = g.location(in: self)
        let time = Double((at.x - x0(now)) / Self.pps)
        let onNotes = at.y < Self.framesTop + 6
        let hit = items
            .filter { time >= $0.start - 0.35 && time <= ($0.end.isNaN ? $0.start : $0.end) + 0.35 }
            .min { abs($0.start - time) < abs($1.start - time) }
        if onNotes, let hit {
            onSelect?(hit.id)
        } else {
            onSeek?(min(max(time, 0), max(duration, 0)))
        }
    }

    /// Only a sideways drag is the timeline's; an upright one is left to what is around it.
    override func gestureRecognizerShouldBegin(_ g: UIGestureRecognizer) -> Bool {
        guard let pan = g as? UIPanGestureRecognizer, pan.view === self else { return super.gestureRecognizerShouldBegin(g) }
        let v = pan.velocity(in: self)
        return abs(v.x) >= abs(v.y)
    }

    @objc private func panned(_ g: UIPanGestureRecognizer) {
        let dx = Double(g.translation(in: self).x / Self.pps)
        switch g.state {
        case .began:
            onDragStart?()
            let t = g.translation(in: self)
            let loc = g.location(in: self)
            let at = CGPoint(x: loc.x - t.x, y: loc.y - t.y)
            edge = nil
            scrubFrom = now
            if let n = items.first(where: { $0.id == selectedId }), editable {
                let x = x0(now)
                let from = x + CGFloat(n.start) * Self.pps
                let to = x + CGFloat(n.end.isNaN ? n.start : n.end) * Self.pps
                let grab: CGFloat = 22
                if !n.end.isNaN && abs(at.x - from) < grab && at.y < Self.framesTop { edge = "start" }
                else if !n.end.isNaN && abs(at.x - to) < grab && at.y < Self.framesTop { edge = "end" }
                else if moving { edge = "move" }
            }
            shift = (0, 0)
            drag(dx)
        case .changed:
            drag(dx)
        case .ended:
            drag(dx)
            if edge != nil, let id = selectedId, let n = items.first(where: { $0.id == id }) {
                onRetime?(id, n.start + shift.0, n.end.isNaN ? .nan : n.end + shift.1)
            }
            edge = nil
            shift = (0, 0)
            setNeedsDisplay()
        default:
            edge = nil
            shift = (0, 0)
            setNeedsDisplay()
        }
    }

    /// [dx] — seconds the finger went since the start of the drag.
    private func drag(_ dx: Double) {
        switch edge {
        case "start": shift = (dx, 0)
        case "end": shift = (0, dx)
        case "move": shift = (dx, dx)
        default:
            onSeek?(min(max(scrubFrom - dx, 0), max(duration, 0)))
            return
        }
        setNeedsDisplay()
    }

    // MARK: drawing

    override func draw(_ rect: CGRect) {
        guard let ctx = UIGraphicsGetCurrentContext() else { return }
        let x0 = self.x0(now)
        // Seconds.
        if duration.isFinite && duration > 0 {
            ctx.setFillColor(UIColor(rgb: 0x5A5A62).cgColor)
            let first = max(0, Int(floor(Double(-x0 / Self.pps))))
            let last = min(Int(duration), Int(ceil(Double((bounds.width - x0) / Self.pps))))
            if first <= last {
                for sec in first...last {
                    let x = x0 + CGFloat(sec) * Self.pps
                    ctx.fillEllipse(in: CGRect(x: x - 1.5, y: Self.framesTop - 5 - 1.5, width: 3, height: 3))
                }
            }
        }
        // The edits: a dot for a moment, a bar for a span.
        let top = Self.notesTop, h: CGFloat = 16
        for n in items {
            var from = n.start, to = n.end
            if edge != nil && n.id == selectedId {
                from += shift.0
                if !to.isNaN { to += shift.1 }
            }
            let x = x0 + CGFloat(from) * Self.pps
            if to.isNaN {
                ctx.setFillColor(n.color.cgColor)
                ctx.fillEllipse(in: CGRect(x: x - 7, y: top + h / 2 - 7, width: 14, height: 14))
                if n.id == selectedId {
                    ctx.setStrokeColor(UIColor.white.cgColor)
                    ctx.setLineWidth(2)
                    ctx.strokeEllipse(in: CGRect(x: x - 9, y: top + h / 2 - 9, width: 18, height: 18))
                }
            } else {
                let w = max(CGFloat(to - from) * Self.pps, 1)
                let r = CGRect(x: x, y: top, width: w, height: h)
                ctx.setFillColor(n.color.withAlphaComponent(0.9).cgColor)
                ctx.addPath(UIBezierPath(roundedRect: r, cornerRadius: 5).cgPath)
                ctx.fillPath()
                if n.id == selectedId {
                    ctx.setStrokeColor(UIColor.white.cgColor)
                    ctx.setLineWidth(2)
                    ctx.addPath(UIBezierPath(roundedRect: r, cornerRadius: 5).cgPath)
                    ctx.strokePath()
                    ctx.setFillColor(UIColor.white.cgColor)
                    ctx.fill(CGRect(x: x - 3, y: top - 1, width: 6, height: h + 2))
                    ctx.fill(CGRect(x: x + w - 3, y: top - 1, width: 6, height: h + 2))
                }
            }
        }
        if let from = rangeFrom {
            let x = x0 + CGFloat(from) * Self.pps
            ctx.setFillColor(UIColor(white: 1, alpha: 0.3).cgColor)
            ctx.fill(CGRect(x: min(x, center0), y: Self.notesTop, width: abs(center0 - x), height: 16))
        }
        // The playhead.
        ctx.setFillColor(UIColor.white.cgColor)
        ctx.fill(CGRect(x: center0 - 1, y: 0, width: 2, height: bounds.height))
    }
}
