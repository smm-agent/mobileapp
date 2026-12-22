package op.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Bell
import com.composables.icons.lucide.CalendarCheck
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.CircleCheck
import com.composables.icons.lucide.Ellipsis
import com.composables.icons.lucide.House
import com.composables.icons.lucide.Sparkles
import com.composables.icons.lucide.GalleryVerticalEnd
import com.composables.icons.lucide.Lucide
import cx.m42.superizer.kit.Icon
import cx.m42.superizer.kit.Kit
import cx.m42.superizer.kit.Text
import cx.m42.superizer.kit.TextVariant
import op.LocalApp
import op.Route
import op.ui.screens.openFeed
import op.Tab
import op.LocalStore
import op.ui.kit.connColor
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.composables.icons.lucide.Layers
import com.composables.icons.lucide.QrCode
import com.composables.icons.lucide.Settings
import op.ui.kit.Dialog
import op.detail
import op.i18n.tr
import op.mark
import op.safeArea
import op.tab
import op.theme.Op
import op.theme.Type
import op.ui.kit.Menu
import op.ui.kit.MenuItem
import op.ui.kit.MenuLabel
import op.ui.kit.MenuSeparator
import op.ui.kit.compact
import op.ui.kit.tap
import op.ui.parts.Avatar
import op.ui.parts.ConnDot
import op.ui.parts.CountBadge
import op.ui.parts.OpLogo

private val Tab.title: String
    get() = when (this) {
        Tab.Home -> tr("Главная")
        Tab.Review -> tr("Согласование")
        Tab.Tasks -> tr("Публикации")
        Tab.More -> tr("Ещё")
    }

private val Tab.icon: ImageVector
    get() = when (this) {
        Tab.Home -> Lucide.House
        Tab.Review -> Lucide.CircleCheck
        Tab.Tasks -> Lucide.CalendarCheck
        Tab.More -> Lucide.Ellipsis
    }

/** What waits on a tab: the queue of review, for now. */
@Composable
private fun badgeOf(tab: Tab): Int? {
    val app = LocalApp.current
    val store = LocalStore.current
    return if (tab == Tab.Review) store.project(app.conn, app.project)?.counters?.pendingReview?.takeIf { it > 0 } else null
}

/**
 * The frame around every screen. A phone: the header (project, bell, avatar) and the bottom bar of four tabs with the
 * round «Ассистент» in the middle. A tablet: the rail on the left with the project and the same destinations, the bell on top.
 */
@Composable
fun Shell(content: @Composable () -> Unit) {
    if (compact) PhoneShell(content) else TabletShell(content)
}

@Composable
private fun PhoneShell(content: @Composable () -> Unit) {
    val safe = safeArea()
    val app = LocalApp.current
    // A record keeps its own title with the way back on top and its own actions; the tab bar stays under it, so any screen is one tap from the others.
    val detail = app.route.detail
    Column(Modifier.fillMaxSize().background(Op.colors.canvas)) {
        if (detail) Spacer(Modifier.height(safe.top)) else Row(
            Modifier.fillMaxWidth().background(Op.colors.canvas).padding(top = safe.top).height(56.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OpLogo(size = 28.dp, word = false)
            ProjectChooser()
            Spacer(Modifier.weight(1f))
            Bell()
            Box(Modifier.mark("avatar").clip(CircleShape).tap { app.go(Route.Section(app.conn, app.project, "profile")) }) { Avatar(LocalStore.current.connection(LocalApp.current.conn)?.userName ?: "", size = 32.dp) }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) { content() }
        BottomBar()
    }
}

@Composable
private fun BottomBar() {
    val app = LocalApp.current
    val safe = safeArea()
    Column(Modifier.fillMaxWidth().background(Kit.colors.card)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Kit.colors.border))
        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 6.dp).padding(bottom = safe.under(6.dp)), verticalAlignment = Alignment.CenterVertically) {
            Tab.entries.forEach { t ->
                // The round «Ассистент» stands in the middle: between «Согласование» and «Публикации».
                if (t == Tab.Tasks) AssistantKey()
                val on = app.route.tab == t
                Column(
                    Modifier.weight(1f).mark("tab:${t.name}").tap(RoundedCornerShape(12.dp), hover = false) { app.go(t) }
                        .background(if (on) Op.colors.brandSoft else Kit.colors.card, RoundedCornerShape(12.dp)).padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Box {
                        Icon(t.icon, t.title, size = 22.dp, tint = if (on) Op.colors.brandText else Kit.colors.mutedForeground)
                        badgeOf(t)?.let { CountBadge(it, Modifier.align(Alignment.TopEnd).offset(x = 12.dp, y = (-6).dp), color = Op.colors.brand, ring = Kit.colors.card) }
                    }
                    Text(
                        t.title,
                        style = Type.caption.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, fontSize = androidx.compose.ui.unit.TextUnit(11f, androidx.compose.ui.unit.TextUnitType.Sp), letterSpacing = androidx.compose.ui.unit.TextUnit(-0.01f, androidx.compose.ui.unit.TextUnitType.Em)),
                        color = if (on) Op.colors.brandText else Kit.colors.mutedForeground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Whether the server of the connection in force has the assistant on; asked once per connection. */
@Composable
private fun hasAssistant(): Boolean {
    val app = LocalApp.current
    val store = LocalStore.current
    LaunchedEffect(app.conn) { if (app.conn.isNotEmpty() && store.assistant[app.conn] == null) store.refreshAssistant(app.conn) }
    return app.conn.isNotEmpty() && store.assistant[app.conn] == true
}

/** The round key of the assistant in the middle of the bottom bar: it opens the chat over the app. */
@Composable
private fun RowScope.AssistantKey() {
    val app = LocalApp.current
    if (!hasAssistant()) return
    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(48.dp).mark("tab:Assistant").clip(CircleShape).background(Op.colors.brand).tap(CircleShape) { app.openAssistant(app.conn) },
            contentAlignment = Alignment.Center,
        ) { Icon(Lucide.Sparkles, tr("Ассистент"), size = 24.dp, tint = Color.White) }
    }
}

@Composable
private fun TabletShell(content: @Composable () -> Unit) {
    val app = LocalApp.current
    val safe = safeArea()
    Row(Modifier.fillMaxSize().background(Op.colors.canvas)) {
        Column(
            Modifier.width(248.dp).fillMaxHeight().background(Op.colors.sidebar).padding(top = safe.top + 18.dp, bottom = safe.bottom + 16.dp, start = 14.dp, end = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OpLogo(modifier = Modifier.padding(start = 6.dp, bottom = 14.dp))
            ProjectChooser(Modifier.fillMaxWidth(), wide = true)
            Spacer(Modifier.height(12.dp))
            val assistant = hasAssistant()
            val store = LocalStore.current
            Tab.entries.forEach { t ->
                // «Лента» stands under «Главная»: it opens on the whole screen, over the rail.
                if (t == Tab.Review) Row(
                    Modifier.fillMaxWidth().mark("rail:Feed").tap(RoundedCornerShape(10.dp)) { app.openFeed(store, app.conn.ifEmpty { null }, app.project.ifEmpty { null }) }.padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Lucide.GalleryVerticalEnd, null, size = 20.dp, tint = Kit.colors.mutedForeground)
                    Text(tr("Лента"), Modifier.weight(1f), style = Type.bodyMedium.copy(fontWeight = FontWeight.Medium), color = Kit.colors.foreground)
                }
                if (t == Tab.Tasks && assistant) Row(
                    Modifier.fillMaxWidth().mark("rail:Assistant").tap(RoundedCornerShape(10.dp)) { app.openAssistant(app.conn) }.padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Lucide.Sparkles, null, size = 20.dp, tint = Op.colors.brandText)
                    Text(tr("Ассистент"), Modifier.weight(1f), style = Type.bodyMedium.copy(fontWeight = FontWeight.Medium), color = Kit.colors.foreground)
                }
                val on = app.route.tab == t
                Row(
                    Modifier.fillMaxWidth().mark("rail:${t.name}").tap(RoundedCornerShape(10.dp)) { app.go(t) }
                        .background(if (on) Op.colors.brandSoft else Op.colors.sidebar, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(t.icon, null, size = 20.dp, tint = if (on) Op.colors.brandText else Kit.colors.mutedForeground)
                    Text(t.title, Modifier.weight(1f), style = Type.bodyMedium.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium), color = if (on) Op.colors.brandText else Kit.colors.foreground)
                    badgeOf(t)?.let { CountBadge(it, color = Op.colors.brand) }
                }
            }
            Spacer(Modifier.weight(1f))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Kit.colors.border))
            val c = LocalStore.current.connection(app.conn)
            Row(Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(10.dp)).tap { app.go(Route.Section(app.conn, app.project, "profile")) }.padding(4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Avatar(c?.userName ?: "", size = 38.dp)
                Column(Modifier.weight(1f)) {
                    Text(c?.userName ?: "", style = Type.bodyMedium.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(c?.title ?: "", variant = TextVariant.Muted, maxLines = 1)
                }
            }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(Kit.colors.border))
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Row(Modifier.fillMaxWidth().padding(top = safe.top + 10.dp, end = 24.dp, start = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                Bell()
            }
            Box(Modifier.weight(1f).fillMaxWidth()) { content() }
        }
    }
}

/** The bell: the one feed of every connection, its unread count over it. */
@Composable
private fun Bell() {
    val app = LocalApp.current
    Box(Modifier.size(40.dp).mark("bell").tap(CircleShape) { app.go(Route.Notifications()) }, contentAlignment = Alignment.Center) {
        Icon(Lucide.Bell, tr("Уведомления"), size = 22.dp, tint = Kit.colors.foreground)
        val unread = LocalStore.current.unread
        if (unread > 0) CountBadge(unread, Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = 2.dp), ring = Op.colors.canvas)
    }
}

/**
 * The project in force and the way to another: a chip on the phone's header, a field on the tablet's rail.
 * It opens the switcher (screen 34): a sheet on a phone, a list under the field on a tablet.
 */
@Composable
private fun ProjectChooser(modifier: Modifier = Modifier, wide: Boolean = false) {
    val app = LocalApp.current
    val all = app.route is Route.Summary || app.route is Route.Projects
    val store = LocalStore.current
    val p = store.project(app.conn, app.project)
    val c = store.connection(app.conn)
    val shape = RoundedCornerShape(10.dp)
    Box(modifier) {
        Row(
            (if (wide) Modifier.fillMaxWidth() else Modifier).mark("project-chooser").clip(shape).border(1.dp, Kit.colors.border, shape).background(Kit.colors.card)
                .tap { app.switcher = true }.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (all) Icon(Lucide.Layers, null, size = 16.dp, tint = Op.colors.brandText) else if (c != null) ConnDot(connColor(c.color), 8.dp)
            Text(if (all) tr("Все аккаунты") else p?.name ?: "", if (wide) Modifier.weight(1f) else Modifier, style = Type.bodyMedium.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Lucide.ChevronDown, null, size = 16.dp, tint = Kit.colors.mutedForeground)
        }
        if (compact) {
            if (app.switcher) Dialog({ app.switcher = false }, tr("Аккаунты и проекты")) { Switcher() }
        } else Menu(app.switcher, onDismiss = { app.switcher = false }, alignEnd = false, width = 300.dp, maxHeight = 620.dp) { Switcher() }
    }
}

/** «Все аккаунты», then every connection with its projects and what waits in each, then the ways to add and manage. */
@Composable
private fun Switcher() {
    val app = LocalApp.current
    val all = app.route is Route.Summary || app.route is Route.Projects
    val store = LocalStore.current
    val connections by store.session.connections.collectAsState()
    MenuItem(tr("Все аккаунты"), onClick = { app.go(Route.Summary) }, icon = Lucide.Layers, selected = all, hint = tr("ждут: {0}", store.projects.values.flatten().sumOf { it.counters.pendingReview }))
    connections.forEach { conn ->
        MenuSeparator()
        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ConnDot(connColor(conn.color), 8.dp)
            Text(conn.title, style = Type.caption.copy(fontWeight = FontWeight.SemiBold))
            val ok = conn.signedIn && conn.reachable
            Text(
                when { !conn.signedIn -> tr("Нужен вход"); !conn.reachable -> tr("Сервер недоступен"); else -> conn.server.substringAfter("://") },
                style = Type.caption, color = if (ok) Kit.colors.mutedForeground else Kit.colors.destructive, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        store.projects[conn.id].orEmpty().forEach { pr ->
            MenuItem(
                pr.name,
                onClick = { app.go(Route.Home(conn.id, pr.id)) },
                selected = !all && pr.id == app.project && conn.id == app.conn,
                hint = pr.counters.pendingReview.takeIf { it > 0 }?.let { tr("ждут: {0}", it) },
            )
        }
    }
    MenuSeparator()
    MenuItem(tr("Добавить подключение по QR"), onClick = { app.go(Route.Connect()) }, icon = Lucide.QrCode)
    MenuItem(tr("Управление подключениями"), onClick = { app.go(Route.Connections()) }, icon = Lucide.Settings)
}
