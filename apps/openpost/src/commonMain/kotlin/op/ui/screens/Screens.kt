package op.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Hammer
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.RefreshCw
import com.composables.icons.lucide.TriangleAlert
import cx.m42.superizer.kit.Button
import cx.m42.superizer.kit.ButtonVariant
import cx.m42.superizer.kit.Text
import cx.m42.superizer.kit.TextVariant
import op.Loaded
import op.Route
import op.i18n.tr
import op.ui.kit.EmptyState
import op.ui.kit.Tone
import op.ui.parts.Banner
import op.ui.parts.Screen
import op.ui.parts.Top
import op.path

/** The screen of a route. Every screen opens from a link: the route is the whole of what it needs. */
@Composable
fun Screens(route: Route) {
    when (route) {
        is Route.Projects -> ProjectsScreen(route)
        Route.Summary -> SummaryScreen()
        is Route.Home -> HomeScreen(route.conn, route.project)
        is Route.Review -> ReviewScreen(route)
        is Route.Pub -> PubScreen(route)
        is Route.Connect -> ConnectScreen(route)
        else -> SoonScreen(route)
    }
}

/** A route whose screen is not on real data yet. */
@Composable
fun SoonScreen(route: Route) {
    Screen {
        Top(tr("Скоро"), route.path())
        EmptyState(Lucide.Hammer, tr("Этот экран ещё переносится"), tr("Адрес экрана уже работает: {0}", route.path()))
    }
}

/**
 * What a screen loaded: its content, the last value while it reloads, an error with «Повторить» when there is
 * nothing to show.
 */
@Composable
fun <T> Loads(l: Loaded<T>, content: @Composable (T) -> Unit) {
    val v = l.value
    if (v != null) {
        if (l.error != null) Banner(tr("Не удалось обновить: {0}", l.error.message ?: ""), Tone.Warn, Lucide.TriangleAlert, action = tr("Повторить"), onAction = l.reload)
        content(v)
        return
    }
    if (l.error != null) {
        Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tr("Не удалось загрузить"), variant = TextVariant.Large)
            Text(l.error.message ?: "", variant = TextVariant.Muted)
            Button(tr("Повторить"), onClick = l.reload, variant = ButtonVariant.Outline, leadingIcon = Lucide.RefreshCw)
        }
        return
    }
    Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) {
        Text(tr("Загрузка…"), variant = TextVariant.Muted)
    }
}
