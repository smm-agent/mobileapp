@file:OptIn(ExperimentalComposeUiApi::class, ExperimentalForeignApi::class, BetaInteropApi::class)

package op.editor

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitInteropInteractionMode
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitViewController
import cx.m42.superizer.ui.platform.SystemBackHandler
import op.media.DarkSystemBars
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import platform.Foundation.NSData
import platform.Foundation.dataWithBytes
import platform.UIKit.UIImage
import platform.UIKit.UIViewController
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.posix.memcpy

/** The UIKit screen of the editor, written in Swift (iosApp): it is given the editor and gives its controller. */
public interface NativeEditorScreens {
    public fun make(editor: NativeEditor): UIViewController
}

/** Where iosApp puts its screens at start (`NativeEditorRegistry.shared.screens = …`). Nothing there — Compose. */
public object NativeEditorRegistry {
    public var screens: NativeEditorScreens? = null

    /** Pictures already had, by their path: the last few (storyboard sprites, edits' pictures). */
    private val pictures = LinkedHashMap<String, UIImage>()
    private const val KEEP = 24

    /** Who waits for a picture already being fetched. */
    private val waiting = HashMap<String, MutableList<(UIImage?) -> Unit>>()

    /**
     * A picture of the server by its path ([NativeStoryboard.url], [NativeNote.assetUrl]): fetched with the
     * connection's token, given on the main thread — null when it can't be had. Swift:
     * `NativeEditorRegistry.shared.loadImage(editor:url:onLoaded:)`.
     */
    public fun loadImage(editor: NativeEditor, url: String, onLoaded: (UIImage?) -> Unit) {
        val impl = editor as? NativeEditorImpl ?: return onLoaded(null)
        pictures.remove(url)?.let { had ->
            pictures[url] = had
            return onLoaded(had)
        }
        waiting[url]?.let { it += onLoaded; return }
        waiting[url] = mutableListOf(onLoaded)
        val job = impl.work.launch(Dispatchers.Main) {
            val image = impl.picture(url)?.let { bytes -> UIImage.imageWithData(bytes.toNSData()) }
            if (image != null) {
                pictures[url] = image
                while (pictures.size > KEEP) pictures.remove(pictures.keys.first())
            }
            waiting.remove(url)?.forEach { it(image) }
        }
        // The editor was stopped before it ran: nobody is left hanging.
        job.invokeOnCompletion { cause -> if (cause != null) dispatch_async(dispatch_get_main_queue()) { waiting.remove(url)?.forEach { it(null) } } }
    }

    /**
     * A picked file for an «image» or «audio» edit, as Swift has it: copied in one go and uploaded as
     * [NativeEditor.attachFile]; a file over the limit is refused without copying. Swift:
     * `NativeEditorRegistry.shared.attachFile(editor:name:mimeType:data:)`.
     */
    public fun attachFile(editor: NativeEditor, name: String, mimeType: String, data: NSData) {
        val impl = editor as? NativeEditorImpl ?: return
        impl.attachFile(name, mimeType, data.length.toLong()) { data.toByteArray() }
    }
}

private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    val out = ByteArray(size)
    if (size > 0) out.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return out
}

private fun ByteArray.toNSData(): NSData =
    if (isEmpty()) NSData() else usePinned { NSData.dataWithBytes(it.addressOf(0), size.toULong()) }

@Composable
internal actual fun EditorContent(e: VideoEditorInstance) {
    val screens = NativeEditorRegistry.screens ?: return EditorScreen(e)
    val editor = remember(e) { NativeEditorImpl(e) }
    DisposableEffect(editor) { onDispose { editor.stop() } }
    DarkSystemBars()
    val s = e.state
    // iOS has no system back, but the host's back goes through the same claims: what is open closes first.
    SystemBackHandler(enabled = s.view != null || s.selected != null) {
        if (s.view != null) { s.view = null; s.draft = null } else s.selected = null
    }
    UIKitViewController(
        factory = { screens.make(editor) },
        modifier = Modifier.fillMaxSize(),
        // The whole screen is the native one's: its touches go to it at once, not after Compose has looked.
        properties = UIKitInteropProperties(interactionMode = UIKitInteropInteractionMode.NonCooperative, isNativeAccessibilityEnabled = true),
    )
}
