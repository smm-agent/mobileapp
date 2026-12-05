@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class, androidx.compose.ui.ExperimentalComposeUiApi::class)

package op.media

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.WebElementView
import kotlinx.browser.document
import org.w3c.dom.HTMLVideoElement

/**
 * A `<video>` element laid over the canvas where this composable sits. The browser plays it — Range requests,
 * seeking, decoding — and the screen drives it through [PlayerController]. A signed URL, because the element
 * cannot send an Authorization header.
 */
@Composable
actual fun VideoSurface(url: String?, controller: PlayerController, modifier: Modifier, covered: Boolean) {
    val video = remember {
        (document.createElement("video") as HTMLVideoElement).apply {
            setAttribute("playsinline", "")
            setAttribute("preload", "auto")
            setAttribute("crossorigin", "anonymous")
            style.width = "100%"
            style.height = "100%"
            style.setProperty("object-fit", "contain")
            style.background = "black"
        }
    }

    DisposableEffect(video) {
        fun sync() {
            controller._position.value = (video.currentTime * 1000).toLong()
            val d = video.duration
            if (!d.isNaN() && d > 0) controller._duration.value = (d * 1000).toLong()
            controller._playing.value = !video.paused && !video.ended
        }
        video.addEventListener("timeupdate", { sync() })
        video.addEventListener("loadedmetadata", { controller._ready.value = true; sync() })
        video.addEventListener("play", { sync() })
        video.addEventListener("pause", { sync() })
        video.addEventListener("ended", { sync() })
        video.addEventListener("seeked", { sync() })
        video.addEventListener("error", { controller._error.value = "media error " + (video.error?.code ?: 0) })
        controller.engine = object : PlayerEngine {
            override fun play() { video.play() }
            override fun pause() = video.pause()
            override fun seekTo(ms: Long) { video.currentTime = ms / 1000.0 }
        }
        onDispose {
            controller.engine = null
            video.pause()
            video.removeAttribute("src")
            video.load()
        }
    }

    DisposableEffect(url) {
        controller._ready.value = false
        controller._error.value = null
        if (url != null && video.src != url) {
            val at = controller.positionMs.value
            video.src = url
            if (at > 0) video.currentTime = at / 1000.0
        }
        onDispose { }
    }

    // The element is kept (and its place in the video) while it is off the page.
    if (covered) {
        LaunchedEffect(Unit) { video.pause() }
        Box(modifier.background(Color.Black))
    } else WebElementView(factory = { video }, modifier = modifier)
}
