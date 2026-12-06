package op.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import platform.UIKit.UIApplication
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIWindow

/** The window takes the dark style while the screen is shown, so the status bar's text turns light. */
@Composable
actual fun DarkSystemBars() {
    DisposableEffect(Unit) {
        @Suppress("DEPRECATION")
        val windows = UIApplication.sharedApplication.windows.mapNotNull { it as? UIWindow }
        val before = windows.map { it.overrideUserInterfaceStyle }
        windows.forEach { it.overrideUserInterfaceStyle = UIUserInterfaceStyle.UIUserInterfaceStyleDark }
        onDispose { windows.forEachIndexed { i, window -> window.overrideUserInterfaceStyle = before[i] } }
    }
}
