@file:OptIn(ExperimentalForeignApi::class, ExperimentalComposeUiApi::class)

package op.media

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readValue
import kotlinx.cinterop.useContents
import kotlinx.coroutines.delay
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.setActive
import platform.AVFoundation.*
import platform.CoreGraphics.CGRectZero
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreMedia.CMTimeMake
import platform.CoreMedia.kCMTimeZero
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.QuartzCore.CATransaction
import platform.QuartzCore.kCATransactionDisableActions
import platform.UIKit.UIColor
import platform.UIKit.UIView

/** The player's layer, kept the size of the view without Core Animation easing it there. */
private class PlayerLayerView(player: AVPlayer) : UIView(frame = CGRectZero.readValue()) {
    private val video = AVPlayerLayer.playerLayerWithPlayer(player)

    init {
        backgroundColor = UIColor.blackColor
        video.videoGravity = AVLayerVideoGravityResizeAspect
        layer.addSublayer(video)
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        CATransaction.begin()
        CATransaction.setValue(true, kCATransactionDisableActions)
        video.setFrame(bounds)
        CATransaction.commit()
    }
}

/** AVPlayer in a layer of its own, without controls: the screen draws its own. */
@Composable
actual fun VideoSurface(url: String?, controller: PlayerController, modifier: Modifier, covered: Boolean, marks: List<FrameMark>, story: Boolean) {
    val player = remember { AVPlayer() }
    var ratio by remember { mutableStateOf(9f / 16f) }

    DisposableEffect(player) {
        // Review is watching with sound: the silent switch must not take it away.
        AVAudioSession.sharedInstance().setCategory(AVAudioSessionCategoryPlayback, error = null)
        AVAudioSession.sharedInstance().setActive(true, error = null)
        controller.engine = object : PlayerEngine {
            override fun play() = player.play()
            override fun pause() = player.pause()
            override fun seekTo(ms: Long) = player.seek(ms)
            override fun setMuted(muted: Boolean) = player.setMuted(muted)
        }
        // Round and round: at the end back to the start, without the pause a stopped player makes.
        if (story) player.actionAtItemEnd = AVPlayerActionAtItemEndNone
        val again = if (!story) null else NSNotificationCenter.defaultCenter.addObserverForName(AVPlayerItemDidPlayToEndTimeNotification, null, NSOperationQueue.mainQueue) { n ->
            if (n?.`object` == player.currentItem) player.seek(0)
        }
        onDispose {
            again?.let { NSNotificationCenter.defaultCenter.removeObserver(it) }
            controller.engine = null
            controller._playing.value = false
            player.pause()
            player.replaceCurrentItemWithPlayerItem(null)
        }
    }

    LaunchedEffect(url) {
        controller._ready.value = false
        controller._error.value = null
        val address = url?.let { NSURL.URLWithString(it) } ?: return@LaunchedEffect
        val item = AVPlayerItem.playerItemWithURL(address)
        // The neighbours in the run are loading too: a few seconds each.
        if (story) item.preferredForwardBufferDuration = 5.0
        player.replaceCurrentItemWithPlayerItem(item)
        val at = controller.positionMs.value
        if (at > 0) player.seek(at)
    }

    // AVPlayer's state, ten times a second: simpler than observing its keys from Kotlin.
    LaunchedEffect(player) {
        while (true) {
            val item = player.currentItem
            when (item?.status) {
                AVPlayerItemStatusReadyToPlay -> {
                    val seconds = CMTimeGetSeconds(item.duration)
                    if (!seconds.isNaN()) controller._duration.value = (seconds * 1000).toLong().coerceAtLeast(0)
                    item.presentationSize.useContents { if (width > 0 && height > 0) ratio = (width / height).toFloat() }
                    controller._ready.value = true
                    val at = CMTimeGetSeconds(player.currentTime())
                    if (!at.isNaN()) controller._position.value = (at * 1000).toLong().coerceAtLeast(0)
                }
                AVPlayerItemStatusFailed -> controller._error.value = item.error?.localizedDescription ?: "video"
                else -> Unit
            }
            controller._playing.value = player.rate != 0f
            delay(100)
        }
    }

    // The native view lies under Compose's canvas, so marks and dialogs draw over it.
    Box(modifier) {
        UIKitView(
            factory = { PlayerLayerView(player) },
            modifier = Modifier.fillMaxSize(),
            properties = UIKitInteropProperties(interactionMode = null, isNativeAccessibilityEnabled = false),
        )
        MarksCanvas(marks, ratio, Modifier.fillMaxSize())
    }
}

/** To the exact frame: an edit is pinned to a moment. */
private fun AVPlayer.seek(ms: Long) =
    seekToTime(CMTimeMake(ms, 1000), toleranceBefore = kCMTimeZero.readValue(), toleranceAfter = kCMTimeZero.readValue())

actual val drawsOverVideo: Boolean = true
