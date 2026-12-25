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
import androidx.compose.runtime.LaunchedEffect
import com.composables.icons.lucide.ExternalLink
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.RefreshCw
import com.composables.icons.lucide.ShieldAlert
import com.composables.icons.lucide.TriangleAlert
import com.composables.icons.lucide.UserPlus
import cx.m42.superizer.kit.Button
import cx.m42.superizer.kit.ButtonVariant
import cx.m42.superizer.kit.Text
import cx.m42.superizer.kit.TextVariant
import op.Loaded
import op.LocalApp
import op.LocalStore
import op.Route
import op.i18n.tr
import op.mark
import op.media.openInExternalBrowser
import op.ui.kit.EmptyState
import op.ui.kit.Tone
import op.ui.parts.Banner
import op.ui.parts.Screen
import op.ui.parts.Top
import openpost.contract.OpLinks
import openpost.data.variant

/** The screen of a route. Every screen opens from a link: the route is the whole of what it needs. */
@Composable
fun Screens(route: Route) {
    when (route) {
        is Route.Projects -> ProjectsScreen(route)
        Route.Summary -> SummaryScreen()
        is Route.Feed -> FeedScreen(route)
        is Route.Stories -> StoriesScreen(route)
        is Route.Home -> HomeScreen(route.conn, route.project)
        is Route.Review -> ReviewScreen(route)
        is Route.Pub -> PubScreen(route)
        is Route.PublishedVariant -> PublishedVariantScreen(route)
        is Route.Tasks -> TasksScreen(route)
        is Route.Task -> TaskScreen(route)
        is Route.TaskNew -> TaskNewScreen(route)
        is Route.Plans -> PlansScreen(route)
        is Route.Media -> MediaScreen(route)
        is Route.Connect -> ConnectScreen(route)
        is Route.More -> MoreScreen(route)
        is Route.Section -> SectionScreen(route)
        is Route.ServerSection -> ServerSectionScreen(route)
        is Route.NoAccess -> NoAccessScreen(route)
        is Route.Notifications -> NotificationsScreen(route)
        Route.NotifySettings -> NotifySettingsScreen()
        is Route.Connections -> ConnectionsScreen(route)
        // The editors are other apps: AppState.go opens them, a route of theirs is never drawn here.
        is Route.Edits, is Route.Marks -> Unit
    }
}

/** Resolves `/project/:pid/published/variant/:vid` to [Route.Pub] with a loading indicator. */
@Composable
private fun PublishedVariantScreen(r: Route.PublishedVariant) {
    val app = LocalApp.current
    val store = LocalStore.current
    val l = op.rememberLoad(r.conn, r.variantId) { store.client.variant(r.conn, r.variantId) }
    LaunchedEffect(r.conn, r.variantId, l.value) {
        if (r.conn == OpLinks.UNRESOLVED) return@LaunchedEffect
        val v = l.value ?: return@LaunchedEffect
        app.replace(Route.Pub(r.conn, v.publication?.projectId?.takeIf { it.isNotBlank() } ?: r.project, v.publicationId, v.id))
    }
    Screen {
        Top(tr("Публикация"), back = true)
        Loads(l) {
            Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) {
                Text(tr("Загрузка…"), variant = TextVariant.Muted)
            }
        }
    }
}

/** Placeholder shown while `/agents` or `/profile` resolves its first project on the connection. */
@Composable
private fun ServerSectionScreen(r: Route.ServerSection) {
    val app = LocalApp.current
    val store = LocalStore.current
    LaunchedEffect(r.conn, r.name, store.loadedOnce, store.version) {
        if (!store.loadedOnce) return@LaunchedEffect
        val chosenConn = r.conn.takeIf { it.isNotEmpty() && store.projects[it]?.isNotEmpty() == true }
            ?: store.firstProject()?.first
        val firstProj = chosenConn?.let { store.projects[it]?.firstOrNull()?.id }
        if (chosenConn != null && firstProj != null) {
            app.replace(Route.Section(chosenConn, firstProj, r.name))
        }
    }
    Screen {
        Top(if (r.name == "agents") tr("Агенты") else tr("Профиль"), back = true)
        if (store.loadedOnce && store.firstProject() == null) {
            EmptyState(Lucide.TriangleAlert, tr("Проектов пока нет"), tr("Создайте проект в веб-версии или выберите другое подключение."))
        } else {
            Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) {
                Text(tr("Загрузка…"), variant = TextVariant.Muted)
            }
        }
    }
}

/** Shown when no signed-in account on [Route.NoAccess.server] can see the linked project. */
@Composable
private fun NoAccessScreen(r: Route.NoAccess) {
    val app = LocalApp.current
    Screen {
        Top(tr("Нет доступа к проекту"), back = true)
        EmptyState(
            Lucide.ShieldAlert,
            tr("Нет доступа к проекту в текущем аккаунте"),
            tr("Аккаунты для {0} не видят этот проект.", r.server.substringAfter("://")),
            Modifier.mark("no-access"),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (r.url.isNotBlank()) {
                    Button(tr("Открыть в браузере"), onClick = { openInExternalBrowser(r.url) }, leadingIcon = Lucide.ExternalLink, modifier = Modifier.mark("no-access:browser"))
                }
                Button(tr("Добавить другой аккаунт"), onClick = { app.go(Route.Connect("password", server = r.server)) }, variant = ButtonVariant.Outline, leadingIcon = Lucide.UserPlus, modifier = Modifier.mark("no-access:add-account"))
            }
        }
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
