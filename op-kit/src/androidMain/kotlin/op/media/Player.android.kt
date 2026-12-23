package op.media

import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay

/** ExoPlayer (Media3) in a PlayerView without its controls: the screen draws its own. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
actual fun VideoSurface(url: String?, controller: PlayerController, modifier: Modifier, covered: Boolean, marks: List<FrameMark>, story: Boolean) {
    val context = LocalContext.current
    val player = remember {
        val builder = ExoPlayer.Builder(context)
        // The usual buffer is 50 s, and three of a run load at once; half a second is enough to start.
        if (story) builder.setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(5_000, 15_000, 500, 1_000).build())
        builder.build().apply { if (story) repeatMode = Player.REPEAT_MODE_ONE }
    }

    // A story plays by itself, so it also stops by itself when the app leaves the screen, and goes on after.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(player, lifecycle) {
        var played = false
        val observer = LifecycleEventObserver { _, event ->
            if (story && event == Lifecycle.Event.ON_STOP) {
                played = player.playWhenReady
                player.pause()
            }
            if (story && event == Lifecycle.Event.ON_START && played) {
                played = false
                player.play()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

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
            override fun setMuted(muted: Boolean) {
                player.volume = if (muted) 0f else 1f
            }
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
        MarksCanvas(marks, ratio, Modifier.fillMaxSize())
    }
}

actual val drawsOverVideo: Boolean = true
