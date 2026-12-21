package op.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import op.LocalApp
import op.LocalStore
import op.Route
import op.i18n.tr
import op.mark
import op.ui.kit.Chip
import op.ui.kit.ago
import op.ui.parts.ChipRow
import op.ui.parts.Screen
import op.ui.parts.Top
import com.composables.icons.lucide.Bell
import com.composables.icons.lucide.Settings
import com.composables.icons.lucide.Smartphone
import cx.m42.superizer.kit.Button
import cx.m42.superizer.push.PushPermission
import kotlinx.coroutines.launch
import openpost.data.Notification

private fun kindGroup(kind: String): String = when (kind) {
    "submitted" -> "review"
    "publish_failed", "task_failed", "task_error" -> "error"
    "task_question" -> "question"
    "published", "manual_published" -> "published"
    else -> kind
}

/** 27 — one feed of every server and account: whose each is, filters by connection and kind, the unread stand out. */
@Composable
fun NotificationsScreen(r: Route.Notifications) {
    val app = LocalApp.current
    val store = LocalStore.current
    val connections by store.session.connections.collectAsState()
    LaunchedEffect(store.version) { store.refreshInbox() }
    // What was unread when the screen opened stays marked while it is looked at.
    val seenBefore = remember { store.seenAt.toMap() }
    LaunchedEffect(store.notices.values.sumOf { it.size }) { store.markSeen() }
    val all: List<Pair<String, Notification>> = connections.flatMap { c -> store.notices[c.id].orEmpty().map { c.id to it } }.sortedByDescending { it.second.createdAt }
    val list = all.filter { (r.f == null || it.first == r.f) && (r.kind == null || kindGroup(it.second.kind) == r.kind) }
    val now = remember(store.version) { kotlin.time.Clock.System.now().toEpochMilliseconds() }
    Screen {
        Top(tr("Уведомления")) {
            op.ui.parts.RoundKey(com.composables.icons.lucide.Lucide.Settings, tr("Настройки уведомлений"), "notify-settings") { app.go(Route.NotifySettings) }
        }
        ChipRow {
            Chip(tr("Все"), r.f == null, { app.go(r.copy(f = null)) }, Modifier.mark("f:all"))
            connections.forEach { c -> Chip(c.title, r.f == c.id, { app.go(r.copy(f = c.id)) }, Modifier.mark("f:${c.id}"), count = store.notices[c.id].orEmpty().size) }
        }
        ChipRow {
            listOf(null to tr("Любые"), "review" to tr("На согласование"), "error" to tr("Ошибки"), "question" to tr("Вопросы агентов"), "published" to tr("Опубликовано")).forEach { (k, label) ->
                Chip(label, r.kind == k, { app.go(r.copy(kind = k)) }, Modifier.mark("kind:${k ?: "all"}"))
            }
        }
        val owner = list.associate { it.second.id to it.first }
        Notices(
            null, list.map { it.second }, tr("Уведомлений нет"),
            sub = { n ->
                val conn = owner[n.id].orEmpty()
                listOfNotNull(store.connection(conn)?.title, store.project(conn, n.projectId)?.name, ago(n.createdAt, now)).joinToString(" · ")
            },
            unread = { n -> n.createdAt > (seenBefore[owner[n.id]] ?: "") },
        ) { n -> app.go(noticeRoute(owner[n.id].orEmpty(), n)) }
    }
}

/** 29 — what the phone notifies about, whether it may, and the button that turns it on. */
@Composable
fun NotifySettingsScreen() {
    val app = LocalApp.current
    val push = app.phonePush
    val scope = rememberCoroutineScope()
    val permission = push?.permission?.collectAsState()?.value ?: PushPermission.Unavailable
    Screen {
        Top(tr("Настройки уведомлений"))
        op.ui.kit.EmptyState(
            com.composables.icons.lucide.Lucide.Bell,
            when (permission) {
                PushPermission.Granted -> tr("Уведомления включены")
                PushPermission.Off, PushPermission.Blocked -> tr("Уведомления выключены")
                PushPermission.Unavailable -> tr("Уведомления недоступны в этой сборке")
            },
            tr("Телефон сообщит, когда публикация ждёт согласования, агент задал вопрос, что-то вышло или не удалось."),
        ) {
            // Always here, whatever the answer was: the question, or the phone's settings once it cannot be asked.
            Button(
                if (permission == PushPermission.Off || permission == PushPermission.Unavailable) tr("Включить уведомления") else tr("Открыть настройки телефона"),
                onClick = { scope.launch { push?.enable() } },
                modifier = Modifier.mark("notify:enable"),
                enabled = permission != PushPermission.Unavailable,
            )
        }
        op.ui.parts.Line(
            tr("Настройки приложения"), Modifier.mark("notify:app-settings"), chevron = true,
            leading = { cx.m42.superizer.kit.Icon(com.composables.icons.lucide.Lucide.Smartphone, null, size = 20.dp) }, onClick = app.openAppSettings,
        )
    }
}
