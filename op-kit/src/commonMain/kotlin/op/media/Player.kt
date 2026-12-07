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

    val positionMs: StateFlow<Long> = _position.asStateFlow()
    val durationMs: StateFlow<Long> = _duration.asStateFlow()
    val playing: StateFlow<Boolean> = _playing.asStateFlow()
    val ready: StateFlow<Boolean> = _ready.asStateFlow()
    val error: StateFlow<String?> = _error.asStateFlow()

    internal var engine: PlayerEngine? = null
        set(value) {
            field = value
            pendingSeek?.let { value?.seekTo(it) }
            if (value != null) pendingSeek = null
        }
    private var pendingSeek: Long? = null

    fun play() = engine?.play() ?: Unit
    fun pause() = engine?.pause() ?: Unit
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
}

/**
 * The picture of a video at [url], drawn to fit, black around it; no controls of its own. [covered]: something of
 * the app lies over it (a dialog) — in a browser the HTML element would show through it, so it is taken away.
 */
@Composable
expect fun VideoSurface(url: String?, controller: PlayerController, modifier: Modifier = Modifier, covered: Boolean = false, marks: List<FrameMark> = emptyList())

/** A mark over the frame, in percent of the picture by its centre; [w] and [h] — 0 for a point. ARGB colour. */
data class FrameMark(val x: Float, val y: Float, val w: Float, val h: Float, val argb: Long)
