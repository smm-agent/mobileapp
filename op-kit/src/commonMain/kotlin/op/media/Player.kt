package op.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What a screen holds to drive a video: play, pause, seek, and what the player says back — the position, the
 * length, whether it plays, whether it is ready, an error. The surface it drives is [VideoSurface].
 */
@Stable
class PlayerController {
    internal val _position = MutableStateFlow(0L)
    internal val _duration = MutableStateFlow(0L)
    internal val _playing = MutableStateFlow(false)
    internal val _ready = MutableStateFlow(false)
    internal val _error = MutableStateFlow<String?>(null)
    internal val _muted = MutableStateFlow(false)

    val positionMs: StateFlow<Long> = _position.asStateFlow()
    val durationMs: StateFlow<Long> = _duration.asStateFlow()
    val playing: StateFlow<Boolean> = _playing.asStateFlow()
    val ready: StateFlow<Boolean> = _ready.asStateFlow()
    val error: StateFlow<String?> = _error.asStateFlow()

    /** Without sound: as asked by [setMuted], or because a browser would not start a video with sound by itself. */
    val muted: StateFlow<Boolean> = _muted.asStateFlow()

    internal var engine: PlayerEngine? = null
        set(value) {
            field = value
            value?.setMuted(_muted.value)
            pendingSeek?.let { value?.seekTo(it) }
            if (value != null) pendingSeek = null
            if (pendingPlay) value?.play()
            pendingPlay = false
        }
    private var pendingSeek: Long? = null
    private var pendingPlay = false

    /** Plays now, or as soon as the surface is there. */
    fun play() {
        engine?.play() ?: run { pendingPlay = true }
    }

    fun pause() {
        pendingPlay = false
        engine?.pause()
    }

    fun setMuted(muted: Boolean) {
        _muted.value = muted
        engine?.setMuted(muted)
    }

    fun toggle() = if (_playing.value) pause() else play()

    /** Seeks now, or as soon as the surface is there: a link's `t=` is asked for before the video has loaded. */
    fun seekTo(ms: Long) {
        val to = ms.coerceAtLeast(0)
        _position.value = to
        engine?.seekTo(to) ?: run { pendingSeek = to }
    }

    /**
     * A player drawn outside Compose — the AVPlayer of a native screen — instead of [VideoSurface]: it is driven
     * through [engine] and tells what it does by [report]. Null takes it away.
     */
    fun attach(engine: PlayerEngine?) {
        this.engine = engine
        if (engine == null) _playing.value = false
    }

    /**
     * What the attached player says: where it is and how long the video is (null — not known yet), whether it
     * plays, whether it is ready, an error. Not for [VideoSurface], which reports by itself.
     */
    fun report(positionMs: Long?, durationMs: Long?, playing: Boolean, ready: Boolean, error: String?) {
        positionMs?.let { _position.value = it.coerceAtLeast(0) }
        durationMs?.let { _duration.value = it.coerceAtLeast(0) }
        _playing.value = playing
        _ready.value = ready
        _error.value = error
    }
}

/** What [PlayerController] drives: [VideoSurface]'s own player, or one [PlayerController.attach]ed. */
interface PlayerEngine {
    fun play()
    fun pause()
    fun seekTo(ms: Long)
    fun setMuted(muted: Boolean) {}
}

/**
 * The picture of a video at [url], drawn to fit, black around it; no controls of its own. [covered]: something of
 * the app lies over it (a dialog) — in a browser the HTML element would show through it, so it is taken away.
 *
 * [story]: one of a run of videos leafed through on the whole screen. It plays round and round, starts as soon as
 * there is something to show, and keeps a short buffer — its neighbours are being loaded at the same time.
 */
@Composable
expect fun VideoSurface(
    url: String?,
    controller: PlayerController,
    modifier: Modifier = Modifier,
    covered: Boolean = false,
    marks: List<FrameMark> = emptyList(),
    story: Boolean = false,
)

/** What the app draws over a video is seen over it. Not in a browser: there the video is an element above the canvas. */
expect val drawsOverVideo: Boolean

/** A mark over the frame, in percent of the picture by its centre; [w] and [h] — 0 for a point. ARGB colour. */
data class FrameMark(val x: Float, val y: Float, val w: Float, val h: Float, val argb: Long)
