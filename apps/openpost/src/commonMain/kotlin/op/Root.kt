package op

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.LocalPlatformContext as CoilContext
import coil3.network.ktor3.KtorNetworkFetcherFactory
import cx.m42.superizer.kit.Kit
import cx.m42.superizer.runtime.LocalAppRuntime
import cx.m42.superizer.ui.platform.SystemBackHandler
import op.i18n.I18n
import op.theme.Op
import op.theme.OpTheme
import op.ui.kit.LocalPictures
import op.ui.kit.LocalWindowClass
import op.ui.kit.Pictures
import op.ui.kit.Toaster
import op.ui.kit.WindowClass
import op.ui.screens.ConnectScreen
import op.ui.screens.Screens
import op.ui.shell.Shell

/** The root of OpenPost: the theme, the window class, the insets, the state, the shell and the screen of the route. */
@Composable
internal fun OpRoot(instance: OpenPostInstance) {
    val app = instance.app
    val store = instance.store
    val lang by instance.runtime.locale.langTag.collectAsState()
    I18n.lang = if (lang.startsWith("en")) "en" else "ru"
    val connections by store.session.connections.collectAsState()
    // A connection added, removed or signed in again: its projects are read.
    LaunchedEffect(connections.map { it.id to it.signedIn }) {
        store.refreshProjects()
        store.refreshInbox()
        store.listen()
    }
    val coil = CoilContext.current
    val pictures = remember(store) {
        Pictures(
            ImageLoader.Builder(coil).components { add(KtorNetworkFetcherFactory(httpClient = { store.client.pictureHttp })) }.build(),
            store.client::absolute,
        )
    }
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val safe = SafeArea(top = insets.calculateTopPadding(), bottom = insets.calculateBottomPadding())

    OpTheme(dark = Kit.colors.isDark) {
        // iOS has no system back, and OpenPost draws the whole screen itself: a swipe from the left edge is its way back
        // everywhere, as the arrow is where there is one. Android's own edge gesture comes first there anyway.
        BoxWithConstraints(Modifier.fillMaxSize().background(Op.colors.canvas).edgeSwipeBack(app.canGoBack) { app.back() }) {
            val cls = when {
                maxWidth < 600.dp -> WindowClass.Compact
                maxWidth < 1000.dp -> WindowClass.Medium
                else -> WindowClass.Expanded
            }
            CompositionLocalProvider(
                LocalWindowClass provides cls,
                LocalApp provides app,
                LocalStore provides store,
                LocalToasts provides instance.toasts,
                LocalSafeArea provides safe,
                LocalPictures provides pictures,
            ) {
                // Back inside OpenPost first; at its first screen back is the platform's (the shell's start app).
                SystemBackHandler(enabled = app.canGoBack) { app.back() }
                val route = app.route
                when {
                    connections.isEmpty() -> ConnectScreen(route as? Route.Connect ?: Route.Connect("password"))
                    route.focused -> key(route.screen) { Screens(route) }
                    else -> Shell { key(route.screen) { Screens(route) } }
                }
                Box(Modifier.fillMaxSize()) { Toaster() }
            }
        }
    }
}

/**
 * Back on a swipe from the left edge to the right: a touch that starts within the edge and goes right far enough.
 * Taken before the screen's own scrolls see it, and only once it is plainly sideways, so a tap at the edge still taps.
 */
private fun Modifier.edgeSwipeBack(enabled: Boolean, onBack: () -> Unit): Modifier = if (!enabled) this else composed {
    val back by rememberUpdatedState(onBack)
    pointerInput(Unit) {
        val edge = 24.dp.toPx()
        val far = 72.dp.toPx()
        val slop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (down.position.x > edge) return@awaitEachGesture
            var sideways = false
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                val dx = change.position.x - down.position.x
                val dy = change.position.y - down.position.y
                if (!change.pressed) {
                    if (sideways && dx > far) back()
                    break
                }
                if (!sideways) {
                    if (abs(dy) > slop && abs(dy) > dx) break
                    if (dx > slop) sideways = true
                }
                if (sideways) change.consume()
            }
        }
    }
}
