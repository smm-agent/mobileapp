package op.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Link
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.QrCode
import com.composables.icons.lucide.ScanLine
import cx.m42.superizer.kit.Button
import cx.m42.superizer.kit.ButtonSize
import cx.m42.superizer.kit.ButtonVariant
import cx.m42.superizer.kit.Field
import cx.m42.superizer.kit.Input
import cx.m42.superizer.kit.Kit
import cx.m42.superizer.kit.Text
import cx.m42.superizer.kit.TextVariant
import kotlinx.coroutines.launch
import op.LocalApp
import op.LocalStore
import op.Route
import op.i18n.plural
import op.i18n.tr
import op.mark
import op.media.rememberQrScanner
import op.theme.Type
import op.ui.kit.Chip
import op.ui.kit.ConfirmDialog
import op.ui.kit.Dialog
import op.ui.kit.DialogActions
import op.ui.kit.Panel
import op.ui.kit.Pill
import op.ui.kit.Tone
import op.ui.kit.connColor
import op.ui.parts.Banner
import op.ui.parts.ChipRow
import op.ui.parts.ConnDot
import op.ui.parts.Label
import op.ui.parts.Screen
import op.ui.parts.Seg
import op.ui.parts.Top
import openpost.contract.OpConnection
import openpost.contract.WebLinks
import openpost.data.ConnectionColors

/** What a QR of the web's «Подключить приложение» says, or a link pasted by hand. */
fun parseConnectLink(text: String): Route.Connect? {
    val link = text.trim()
    if (!link.startsWith("openpost://connect")) return null
    val q = link.substringAfter('?', "").split('&').mapNotNull { kv -> kv.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to op.percentDecode(it[1]) } }.toMap()
    val server = q["server"] ?: return null
    val code = q["code"] ?: return null
    return Route.Connect("manual", server, code, q["name"])
}

/**
 * 31–32 — adding a connection: by the code of the web's QR (scanned, or typed), or with a password. After a code
 * the account and its projects are shown, and the connection gets its name and colour.
 */
@Composable
fun ConnectScreen(r: Route.Connect) {
    val app = LocalApp.current
    val store = LocalStore.current
    val connections by store.session.connections.collectAsState()
    val password = r.step == "password"
    var server by remember(r.server) { mutableStateOf(r.server ?: if (store.debug) "http://localhost:17280" else "") }
    var code by remember(r.code) { mutableStateOf(r.code ?: "") }
    var email by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    var title by remember(r.name) { mutableStateOf("") }
    var color by remember { mutableStateOf(ConnectionColors[connections.size % ConnectionColors.size]) }
    var pasted by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var about by remember { mutableStateOf<String?>(null) }
    val scan = rememberQrScanner { text -> parseConnectLink(text)?.let { app.go(it) } ?: run { error = tr("Это не код подключения OpenPost") } }
    LaunchedEffect(r.server) {
        about = r.server?.let { store.session.about(it).getOrNull()?.name }
    }
    val pending = app.pendingLink?.peek()
    val pendingOrigin = pending?.let { WebLinks.originOf(it) }
    val pendingHost = pendingOrigin?.substringAfter("://")
    fun finish(first: Boolean, result: Result<OpConnection>) {
        result.onSuccess { c ->
            store.scope.launch {
                val targetLink = app.pendingLink?.peek()?.takeIf { WebLinks.originOf(it) == WebLinks.originOf(c.server) }
                if (targetLink != null) {
                    app.pendingLink?.consume()
                    store.refreshProjects()
                    app.pendingLink?.deliver(targetLink)
                    app.toast(tr("Подключено"), "${c.title} · ${c.userName}")
                    return@launch
                }
                store.refreshProjects()
                val project = store.projects[c.id]?.firstOrNull()
                val to = if (first && project != null) Route.Home(c.id, project.id) else Route.Connections(c.id)
                if (first) app.reset(to) else app.go(to)
                app.toast(tr("Подключено"), "${c.title} · ${c.userName}")
            }
        }.onFailure { error = it.message }
        busy = false
    }
    Screen {
        Top(tr("Подключить сервер"), about?.let { "$it · $server" } ?: tr("Адрес сервера OpenPost и ваш вход"), back = connections.isNotEmpty())
        if (pendingHost != null) {
            Banner(tr("Войдите на {0}, чтобы открыть ссылку", pendingHost), Tone.Brand, Lucide.Link)
        }
        Seg(listOf("manual" to tr("Код из веба"), "password" to tr("Пароль")), if (password) "password" else "manual", { app.go(r.copy(step = it)) }, Modifier.fillMaxWidth(), fill = true)
        if (!password) Panel(gap = 10.dp) {
            Text(tr("Откройте OpenPost в браузере → меню профиля → «Подключить приложение»."), style = Type.caption, color = Kit.colors.mutedForeground)
            if (scan != null) Button(tr("Сканировать QR"), onClick = scan, leadingIcon = Lucide.ScanLine, modifier = Modifier.fillMaxWidth().mark("connect:scan"))
            Input(pasted, { pasted = it; parseConnectLink(it)?.let { found -> app.go(found) } }, Modifier.fillMaxWidth().mark("connect:link"), placeholder = tr("или вставьте ссылку из QR"))
        }
        Panel {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Field(tr("Сервер")) { Input(server, { server = it }, Modifier.fillMaxWidth().mark("connect:server"), placeholder = "https://openpost.example.com") }
                if (password) {
                    Field(tr("Почта")) { Input(email, { email = it }, Modifier.fillMaxWidth().mark("connect:email"), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)) }
                    Field(tr("Пароль")) { Input(secret, { secret = it }, Modifier.fillMaxWidth().mark("connect:password"), password = true) }
                } else Field(tr("Код")) { Input(code, { code = it }, Modifier.fillMaxWidth().mark("connect:code"), placeholder = "XXXX-XXXX") }
                Field(tr("Название в приложении")) { Input(title, { title = it }, Modifier.fillMaxWidth().mark("connect:title"), placeholder = r.name ?: tr("например, Агентство")) }
                Label(tr("Цвет метки"))
                ChipRow {
                    ConnectionColors.forEach { key ->
                        Row(Modifier.mark("color:$key").opTap { color = key }, verticalAlignment = Alignment.CenterVertically) {
                            ConnDot(connColor(key), if (color == key) 26.dp else 18.dp)
                        }
                    }
                }
                error?.let { Text(it, Modifier.mark("connect:error"), variant = TextVariant.Small, color = Kit.colors.destructive) }
                val ready = server.isNotBlank() && if (password) email.isNotBlank() && secret.isNotEmpty() else code.length >= 8
                Button(
                    if (password) tr("Войти") else tr("Подключить"),
                    enabled = ready && !busy,
                    loading = busy,
                    modifier = Modifier.fillMaxWidth().mark("connect:login"),
                    onClick = {
                        busy = true
                        error = null
                        val first = connections.isEmpty()
                        // The QR suggests a name; typing replaces it.
                        val name = title.trim().ifEmpty { r.name }
                        // The app's scope: this screen goes away the moment the first connection is added.
                        store.scope.launch {
                            finish(first, if (password) store.session.login(server, email, secret, name, color) else store.session.pair(server, code, name, color))
                        }
                    },
                )
            }
        }
    }
}

/** 33 — my connections: label, server, account, what waits; rename, sign in again, remove. */
@Composable
fun ConnectionsScreen(r: Route.Connections) {
    val app = LocalApp.current
    val store = LocalStore.current
    val connections by store.session.connections.collectAsState()
    val open = connections.firstOrNull { it.id == r.item }
    Screen {
        Top(tr("Мои подключения"), plural(connections.size, "подключение", "подключения", "подключений", "connection", "connections"))
        connections.forEach { c ->
            val projects = store.projects[c.id].orEmpty()
            Panel(Modifier.mark("connection:${c.id}"), onClick = { app.go(r.copy(item = c.id)) }, gap = 8.dp) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ConnDot(connColor(c.color), 14.dp)
                    Text(c.title, Modifier.weight(1f), style = Type.bodyMedium)
                    if (!c.signedIn) Pill(tr("Нужен вход"), Tone.Warn) else if (!c.reachable) Pill(tr("Сервер недоступен"), Tone.Danger)
                }
                Text("${c.server} · ${c.userName}", style = Type.caption, color = Kit.colors.mutedForeground)
                Text(tr("проектов: {0} · ждут: {1}", projects.size, projects.sumOf { it.counters.pendingReview }), style = Type.caption, color = Kit.colors.mutedForeground)
            }
        }
        Button(tr("Добавить подключение по QR"), onClick = { app.go(Route.Connect("manual")) }, leadingIcon = Lucide.QrCode, modifier = Modifier.fillMaxWidth().mark("add-connection"))
    }
    if (open != null) ConnectionDialog(r, open)
}

@Composable
private fun ConnectionDialog(r: Route.Connections, c: OpConnection) {
    val app = LocalApp.current
    val store = LocalStore.current
    var title by remember(c.id) { mutableStateOf(c.title) }
    var color by remember(c.id) { mutableStateOf(c.color) }
    var confirm by remember { mutableStateOf(false) }
    val close = { app.go(r.copy(item = null)) }
    Dialog(close, c.title, "${c.server} · ${c.userEmail}", footer = {
        DialogActions(tr("Сохранить"), onCancel = close, enabled = title.isNotBlank(), onConfirm = {
            store.scope.launch { store.session.rename(c.id, title.trim(), color); close() }
        })
    }) {
        Input(title, { title = it }, Modifier.fillMaxWidth().mark("rename"))
        ChipRow {
            ConnectionColors.forEach { key -> Chip(if (color == key) "●" else "○", color == key, { color = key }, Modifier.mark("color:$key")) }
        }
        if (!c.signedIn) {
            val pendingForServer = app.pendingLink?.peek()?.takeIf { WebLinks.originOf(it) == WebLinks.originOf(c.server) }
            if (pendingForServer != null) {
                Banner(tr("Войдите снова, чтобы открыть ссылку"), Tone.Warn, Lucide.Link)
            }
            Button(tr("Войти заново"), onClick = { app.go(Route.Connect("password", server = c.server)) }, modifier = Modifier.mark("sign-again"))
        }
        Button(tr("Отключить"), variant = ButtonVariant.Destructive, size = ButtonSize.Sm, onClick = { confirm = true }, modifier = Modifier.mark("remove-connection"))
    }
    if (confirm) ConfirmDialog(
        title = tr("Отключить «{0}»?", c.title), text = tr("Это устройство выйдет из аккаунта и забудет подключение."), confirm = tr("Отключить"), destructive = true,
        onDismiss = { confirm = false },
        onConfirm = {
            confirm = false
            store.scope.launch {
                store.session.remove(c.id)
                store.projects.remove(c.id)
                store.notices.remove(c.id)
                val next = store.firstProject()
                app.reset(if (next != null) Route.Connections() else Route.Connect("manual"))
                if (next != null) app.focus(next.first, next.second)
            }
        },
    )
}
