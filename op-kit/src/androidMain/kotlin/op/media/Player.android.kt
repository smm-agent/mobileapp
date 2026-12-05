package op.media

import android.view.ViewGroup
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay

/** ExoPlayer (Media3) in a PlayerView without its controls: the screen draws its own. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
actual fun VideoSurface(url: String?, controller: PlayerController, modifier: Modifier, covered: Boolean, marks: List<FrameMark>) {
    val context = LocalContext.current
    val player = remember { ExoPlayer.Builder(context).build() }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                controller._playing.value = isPlaying
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) {
                    controller._ready.value = true
                    controller._duration.value = player.duration.coerceAtLeast(0)
                }
                if (state == Player.STATE_ENDED) controller._playing.value = false
            }

            override fun onPlayerError(error: PlaybackException) {
                controller._error.value = error.errorCodeName + ": " + (error.cause?.message ?: error.message)
            }
        }
        player.addListener(listener)
        controller.engine = object : PlayerEngine {
            override fun play() = player.play()
            override fun pause() = player.pause()
            override fun seekTo(ms: Long) = player.seekTo(ms)
        }
        onDispose {
            controller.engine = null
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(url) {
        controller._ready.value = false
        controller._error.value = null
        if (url == null) return@LaunchedEffect
        player.setMediaItem(MediaItem.fromUri(url))
        player.prepare()
        val at = controller.positionMs.value
        if (at > 0) player.seekTo(at)
    }

    // The position, ten times a second while it plays: ExoPlayer does not push it.
    LaunchedEffect(player) {
        while (true) {
            if (player.isPlaying || controller._ready.value) controller._position.value = player.currentPosition.coerceAtLeast(0)
            delay(100)
        }
    }

    // Compose draws over the player's view, so the marks are a canvas of its own on top.
    Box(modifier) {
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                this.player = player
            }
        },
        modifier = Modifier.fillMaxSize(),
    )
        val ratio = player.videoSize.let { v -> if (v.width > 0 && v.height > 0) v.width.toFloat() / v.height else 9f / 16f }
        Canvas(Modifier.fillMaxSize()) {
            // The picture inside the box, as RESIZE_MODE_FIT places it.
            val wide = size.width / size.height > ratio
            val w = if (wide) size.height * ratio else size.width
            val h = if (wide) size.height else size.width / ratio
            val left = (size.width - w) / 2
            val top = (size.height - h) / 2
            marks.forEach { m ->
                val color = Color(m.argb)
                val cx = left + m.x / 100f * w
                val cy = top + m.y / 100f * h
                if (m.w >= 1f && m.h >= 1f) {
                    val mw = m.w / 100f * w
                    val mh = m.h / 100f * h
                    drawRect(color.copy(alpha = 0.18f), Offset(cx - mw / 2, cy - mh / 2), Size(mw, mh))
                    drawRect(color, Offset(cx - mw / 2, cy - mh / 2), Size(mw, mh), style = Stroke(2.dp.toPx()))
                } else {
                    drawCircle(color, 7.dp.toPx(), Offset(cx, cy))
                    drawCircle(Color.White, 9.dp.toPx(), Offset(cx, cy), style = Stroke(2.dp.toPx()))
                }
            }
        }
    }
}
