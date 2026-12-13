import UIKit
import ComposeApp

/// One mark on the frame: in percent of the frame by its centre; w and h under 1 — a point.
struct FrameMark: Equatable {
    var x: Double, y: Double, w: Double, h: Double
    var color: UIColor
}

/// Draws the marks over the fitted picture, as MarksCanvas.kt does.
final class MarksView: UIView {
    var marks: [FrameMark] = [] { didSet { if marks != oldValue { setNeedsDisplay() } } }

    override init(frame: CGRect) {
        super.init(frame: frame)
        isOpaque = false
        backgroundColor = .clear
        contentMode = .redraw
    }

    required init?(coder: NSCoder) { fatalError() }

    override func draw(_ rect: CGRect) {
        guard let ctx = UIGraphicsGetCurrentContext() else { return }
        let w = bounds.width, h = bounds.height
        for m in marks {
            let cx = CGFloat(m.x) / 100 * w, cy = CGFloat(m.y) / 100 * h
            if m.w >= 1 && m.h >= 1 {
                let mw = CGFloat(m.w) / 100 * w, mh = CGFloat(m.h) / 100 * h
                let r = CGRect(x: cx - mw / 2, y: cy - mh / 2, width: mw, height: mh)
                ctx.setFillColor(m.color.withAlphaComponent(0.18).cgColor)
                ctx.fill(r)
                ctx.setStrokeColor(m.color.cgColor)
                ctx.setLineWidth(2)
                ctx.stroke(r)
            } else {
                ctx.setFillColor(m.color.cgColor)
                ctx.fillEllipse(in: CGRect(x: cx - 7, y: cy - 7, width: 14, height: 14))
                ctx.setStrokeColor(UIColor.white.cgColor)
                ctx.setLineWidth(2)
                ctx.strokeEllipse(in: CGRect(x: cx - 9, y: cy - 9, width: 18, height: 18))
            }
        }
    }
}

/**
 * The picture (Preview in EditorScreen.kt): the video fitted in black, the marks of the moment over it, and the
 * frame that takes the touches — a tap plays or pauses; in the «area» view a tap marks a point and a drag an area.
 */
final class FrameView: UIView {
    let frameArea = UIView()
    let marksView = MarksView()
    private let problemLabel = UILabel()
    private weak var playerView: UIView?
    private var ratio: CGFloat = 9.0 / 16.0
    private var marking = false
    private lazy var pan = UIPanGestureRecognizer(target: self, action: #selector(panned(_:)))
    var onTap: ((Double, Double) -> Void)?
    var onArea: ((Double, Double, Double, Double) -> Void)?

    init(playerView: UIView) {
        super.init(frame: .zero)
        backgroundColor = .black
        clipsToBounds = true
        self.playerView = playerView
        addSubview(playerView)
        mark(playerView, "video")
        playerView.isUserInteractionEnabled = false
        marksView.isUserInteractionEnabled = false
        frameArea.addSubview(marksView)
        addSubview(frameArea)
        mark(frameArea, "frame")
        frameArea.isAccessibilityElement = true
        frameArea.accessibilityTraits = .allowsDirectInteraction
        problemLabel.textColor = EditorStyle.problem
        problemLabel.font = UIFont.systemFont(ofSize: 15)
        problemLabel.numberOfLines = 0
        problemLabel.textAlignment = .center
        problemLabel.isHidden = true
        mark(problemLabel, "problem")
        addSubview(problemLabel)
        let tap = UITapGestureRecognizer(target: self, action: #selector(tapped(_:)))
        frameArea.addGestureRecognizer(tap)
        pan.maximumNumberOfTouches = 1
        pan.isEnabled = false
        frameArea.addGestureRecognizer(pan)
    }

    required init?(coder: NSCoder) { fatalError() }

    /// The picture's proportion (width / height), the mode, the problem text and the marks of the moment.
    func update(ratio: CGFloat, marking: Bool, problem: String?, marks: [FrameMark]) {
        if abs(ratio - self.ratio) > 0.0001 {
            self.ratio = ratio
            setNeedsLayout()
        }
        self.marking = marking
        pan.isEnabled = marking
        problemLabel.text = problem
        problemLabel.isHidden = problem == nil
        marksView.marks = marks
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        playerView?.frame = bounds
        // The frame inside the box, as the picture is fitted.
        let b = bounds.size
        guard b.width > 0, b.height > 0 else { return }
        let boxRatio = b.width / b.height
        let w = boxRatio > ratio ? b.height * ratio : b.width
        let h = boxRatio > ratio ? b.height : b.width / ratio
        frameArea.frame = CGRect(x: (b.width - w) / 2, y: (b.height - h) / 2, width: w, height: h)
        marksView.frame = frameArea.bounds
        let size = problemLabel.sizeThatFits(CGSize(width: b.width - 32, height: b.height))
        problemLabel.frame = CGRect(x: 16, y: (b.height - size.height) / 2, width: b.width - 32, height: size.height)
    }

    private func percent(_ v: CGFloat, _ of: CGFloat) -> Double {
        guard of > 0 else { return 0 }
        return min(100, max(0, (Double(v / of) * 1000).rounded() / 10))
    }

    @objc private func tapped(_ g: UITapGestureRecognizer) {
        let p = g.location(in: frameArea)
        let s = frameArea.bounds.size
        onTap?(percent(p.x, s.width), percent(p.y, s.height))
    }

    @objc private func panned(_ g: UIPanGestureRecognizer) {
        guard marking, g.state == .began || g.state == .changed || g.state == .ended else { return }
        // From where the finger went down, not from where the gesture was recognised.
        let b = g.location(in: frameArea)
        let t = g.translation(in: frameArea)
        let a = CGPoint(x: b.x - t.x, y: b.y - t.y)
        let s = frameArea.bounds.size
        onArea?(percent((a.x + b.x) / 2, s.width), percent((a.y + b.y) / 2, s.height), percent(abs(b.x - a.x), s.width), percent(abs(b.y - a.y), s.height))
    }
}
