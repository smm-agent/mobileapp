@file:OptIn(ExperimentalComposeUiApi::class)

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
import platform.UIKit.UIViewController

/** The UIKit screen of the editor, written in Swift (iosApp): it is given the editor and gives its controller. */
public interface NativeEditorScreens {
    public fun make(editor: NativeEditor): UIViewController
}

/** Where iosApp puts its screens at start (`NativeEditorRegistry.shared.screens = …`). Nothing there — Compose. */
public object NativeEditorRegistry {
    public var screens: NativeEditorScreens? = null
}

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
