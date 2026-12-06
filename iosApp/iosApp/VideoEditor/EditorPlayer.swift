import AVFoundation
import UIKit
import ComposeApp

/// The view the picture is drawn in: its layer is the AVPlayerLayer.
final class PlayerLayerView: UIView {
    override class var layerClass: AnyClass { AVPlayerLayer.self }
    var playerLayer: AVPlayerLayer { layer as! AVPlayerLayer }
}

/**
 * The editor's player around AVPlayer: Kotlin drives it through [NativePlayer] (play, pause, seekTo) and hears
 * from it through `playerReport` ten times a second. Seeks are exact (zero tolerance); a seek asked for while
 * another runs waits and only the newest is made, so a scrub does not pile them up.
 */
final class EditorPlayer: NSObject, NativePlayer {
    let player = AVPlayer()
    let view = PlayerLayerView()
    /// Called on every report tick (the controller redraws the moment).
    var onTick: (() -> Void)?
    private weak var editor: NativeEditor?
    private var url: String?
    /// Where to go once the video is ready.
    private var startAt: Double = .nan
    private var seeking = false
    /// The seek in flight or waiting, in seconds: shown as «now» until it lands.
    private var target: Double?
    private var queued: Double?
    private var statusObservation: NSKeyValueObservation?
    private var timer: Timer?
    private var last: (Double, Double, Bool, String?) = (.nan, .nan, false, nil)

    init(editor: NativeEditor) {
        self.editor = editor
        super.init()
        view.playerLayer.player = player
        view.playerLayer.videoGravity = .resizeAspect
        view.backgroundColor = .black
        player.actionAtItemEnd = .pause
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
        try? AVAudioSession.sharedInstance().setActive(true)
        let ticker = WeakTicker { [weak self] in self?.report() }
        let t = Timer(timeInterval: 0.1, target: ticker, selector: #selector(WeakTicker.fire), userInfo: nil, repeats: true)
        RunLoop.main.add(t, forMode: .common)
        timer = t
    }

    /// Stops for good: the screen is gone.
    func shutDown() {
        timer?.invalidate()
        timer = nil
        statusObservation = nil
        player.pause()
        player.replaceCurrentItem(with: nil)
    }

    // MARK: NativePlayer

    func play() {
        if let item = player.currentItem, item.duration.isNumeric, item.currentTime() >= item.duration {
            seekTo(ms: 0)
        }
        player.play()
        report()
    }

    func pause() {
        player.pause()
        report()
    }

    func seekTo(ms: Int64) {
        let sec = max(0, Double(ms) / 1000)
        guard let item = player.currentItem, item.status == .readyToPlay else {
            startAt = sec
            return
        }
        target = sec
        if seeking {
            queued = sec
        } else {
            exactSeek(sec)
        }
        onTick?()
    }

    private func exactSeek(_ sec: Double) {
        seeking = true
        player.seek(to: CMTime(seconds: sec, preferredTimescale: 600), toleranceBefore: .zero, toleranceAfter: .zero) { [weak self] _ in
            DispatchQueue.main.async {
                guard let self else { return }
                if let next = self.queued {
                    self.queued = nil
                    self.exactSeek(next)
                } else {
                    self.seeking = false
                    self.target = nil
                    self.report()
                }
            }
        }
    }

    // MARK: state

    /// Loads a new video when the link changes; starts at [position] once it is ready.
    func load(_ link: String?, position: Double) {
        guard link != url else { return }
        url = link
        statusObservation = nil
        seeking = false
        queued = nil
        target = nil
        guard let link, let u = URL(string: link) else {
            player.replaceCurrentItem(with: nil)
            report()
            return
        }
        startAt = position.isFinite && position > 0 ? position : .nan
        let item = AVPlayerItem(url: u)
        statusObservation = item.observe(\.status, options: [.new]) { [weak self] item, _ in
            DispatchQueue.main.async { self?.itemStatusChanged(item) }
        }
        player.replaceCurrentItem(with: item)
    }

    private func itemStatusChanged(_ item: AVPlayerItem) {
        guard item === player.currentItem else { return }
        if item.status == .readyToPlay, startAt.isFinite {
            let at = startAt
            startAt = .nan
            target = at
            exactSeek(at)
        }
        report()
    }

    /// The moment shown: the seek being made, else where the player is; NaN without a video.
    var now: Double {
        if let target { return target }
        guard player.currentItem != nil else { return startAt.isFinite ? startAt : .nan }
        if startAt.isFinite { return startAt }
        let t = player.currentTime().seconds
        return t.isFinite ? t : .nan
    }

    var duration: Double {
        guard let d = player.currentItem?.duration, d.isNumeric else { return .nan }
        let s = d.seconds
        return s.isFinite && s > 0 ? s : .nan
    }

    var isPlaying: Bool { player.rate != 0 || player.timeControlStatus == .waitingToPlayAtSpecifiedRate }

    /// The picture's own size, when the video knows it.
    var presentationSize: CGSize { player.currentItem?.presentationSize ?? .zero }

    private func report() {
        onTick?()
        guard let editor else { return }
        let error = player.currentItem?.error?.localizedDescription ?? player.error?.localizedDescription
        let now = (self.now * 1000).rounded() / 1000
        let next = (now, duration, isPlaying, error)
        if same(next.0, last.0) && same(next.1, last.1) && next.2 == last.2 && next.3 == last.3 { return }
        last = next
        editor.playerReport(positionSec: next.0, durationSec: next.1, playing: next.2, error: next.3)
    }

    private func same(_ a: Double, _ b: Double) -> Bool { (a.isNaN && b.isNaN) || a == b }
}
