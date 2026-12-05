package op.ui.kit

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.LocalPlatformContext
import coil3.network.ktor3.KtorNetworkFetcherFactory
import io.ktor.client.HttpClient
import op.LocalSafeArea
import op.LocalToasts
import op.SafeArea
import op.Toasts
import op.theme.OpTheme

/**
 * What a full-screen OpenPost app needs around its content: the theme, the window class, the system insets, the
 * toasts and the picture loader ([pictureHttp] adds the connection's token).
 */
@Composable
fun OpSurface(dark: Boolean, toastsBelow: Boolean = false, toasts: Toasts, pictureHttp: () -> HttpClient, absolute: (String, String) -> String, content: @Composable () -> Unit) {
    val coil = LocalPlatformContext.current
    val pictures = remember {
        Pictures(ImageLoader.Builder(coil).components { add(KtorNetworkFetcherFactory(httpClient = pictureHttp)) }.build(), absolute)
    }
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val safe = SafeArea(top = insets.calculateTopPadding(), bottom = insets.calculateBottomPadding())
    OpTheme(dark) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val cls = when {
                maxWidth < 600.dp -> WindowClass.Compact
                maxWidth < 1000.dp -> WindowClass.Medium
                else -> WindowClass.Expanded
            }
            CompositionLocalProvider(LocalWindowClass provides cls, LocalSafeArea provides safe, LocalToasts provides toasts, LocalPictures provides pictures) {
                content()
                Box(Modifier.fillMaxSize()) { Toaster(toastsBelow) }
            }
        }
    }
}
