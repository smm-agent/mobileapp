package op.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Bell
import com.composables.icons.lucide.Bot
import com.composables.icons.lucide.CalendarClock
import com.composables.icons.lucide.Image
import com.composables.icons.lucide.Languages
import com.composables.icons.lucide.Layers
import com.composables.icons.lucide.GalleryVerticalEnd
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Sparkles
import com.composables.icons.lucide.Puzzle
import com.composables.icons.lucide.QrCode
import com.composables.icons.lucide.Send
import com.composables.icons.lucide.Share2
import com.composables.icons.lucide.Smartphone
import com.composables.icons.lucide.Settings
import com.composables.icons.lucide.Tags
import com.composables.icons.lucide.User
import com.composables.icons.lucide.Users
import cx.m42.superizer.kit.Button
import cx.m42.superizer.kit.ButtonSize
import cx.m42.superizer.kit.ButtonVariant
import cx.m42.superizer.kit.Icon
import cx.m42.superizer.kit.Input
import cx.m42.superizer.kit.Kit
import cx.m42.superizer.kit.Switch
import cx.m42.superizer.kit.SwitchItem
import cx.m42.superizer.kit.Text
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import op.LocalApp
import op.LocalStore
import op.Route
import op.i18n.tr
import op.mark
import op.media.rememberLinkSharer
import op.rememberLoad
import op.theme.Type
import op.ui.kit.Chip
import op.ui.kit.Dialog
import op.ui.kit.DialogActions
import op.ui.kit.EmptyState
import op.ui.kit.Nets
import op.ui.kit.Panel
import op.ui.kit.Pill
import op.ui.kit.RemoteImage
import op.ui.kit.RowLine
import op.ui.kit.Tone
import op.ui.kit.formatLabel
import op.ui.kit.whenText
import op.ui.parts.Avatar
import op.ui.parts.ChipRow
import op.ui.parts.Label
import op.ui.parts.Line
import op.ui.parts.NetBadge
import op.ui.parts.Screen
import op.ui.parts.Top
import openpost.data.Account
import openpost.data.Chunk
import openpost.data.PostType
import openpost.data.Topic
import openpost.data.accounts
import openpost.data.audiences
import openpost.data.chunk
import openpost.data.chunks
import openpost.data.issueWorkerKey
import openpost.data.postTypes
import openpost.data.run
import openpost.data.setWorkerStatus
import openpost.data.topics
import openpost.data.vars
import openpost.data.workers

/** 20 — the sections that have no tab of their own. */
@Composable
fun MoreScreen(r: Route.More) {
    val app = LocalApp.current
    val store = LocalStore.current
    LaunchedEffect(r.conn) { store.refreshAssistant(r.conn) }
    fun section(name: String) = Route.Section(r.conn, r.project, name)
    Screen {
        Top(tr("Ещё"), back = false)
        Panel(flush = true, gap = 0.dp) {
            // Only where the server has the assistant on; whether this person may use it, the chat tells.
            if (store.assistant[r.conn] == true) {
                Line(
                    tr("Ассистент"), Modifier.mark("more:assistant"), sub = tr("Спросить про посты, планы и задания"), chevron = true,
                    leading = { Icon(Lucide.Sparkles, null, size = 20.dp) }, onClick = { app.openAssistant(r.conn) },
                )
                RowLine(inset = 48.dp)
            }
            @Composable
            fun item(key: String, title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, to: Route) {
                Line(title, Modifier.mark("more:$key"), chevron = true, leading = { Icon(icon, null, size = 20.dp) }, onClick = { app.go(to) })
                RowLine(inset = 48.dp)
            }
            Line(
                tr("Лента"), Modifier.mark("more:feed"), sub = tr("Посты так, как их покажут площадки"), chevron = true,
                leading = { Icon(Lucide.GalleryVerticalEnd, null, size = 20.dp) }, onClick = { app.openFeed(store, r.conn, r.project) },
            )
            RowLine(inset = 48.dp)
            item("media", tr("Медиа"), Lucide.Image, Route.Media(r.conn, r.project))
            item("plans", tr("Планы"), Lucide.CalendarClock, Route.Plans(r.conn, r.project))
            item("platforms", tr("Площадки"), Lucide.Send, section("platforms"))
            item("audiences", tr("Аудитории"), Lucide.Users, section("audiences"))
            item("post-types", tr("Типы постов"), Lucide.Layers, section("post-types"))
            item("themes", tr("Темы"), Lucide.Tags, section("themes"))
            item("chunks", tr("Чанки"), Lucide.Puzzle, section("chunks"))
            item("agents", tr("Агенты"), Lucide.Bot, section("agents"))
            item("settings", tr("Настройки проекта"), Lucide.Settings, section("settings"))
            item("profile", tr("Профиль"), Lucide.User, section("profile"))
            item("connections", tr("Мои подключения"), Lucide.QrCode, Route.Connections())
            item("notify", tr("Уведомления на телефоне"), Lucide.Bell, Route.NotifySettings)
            Line(
                tr("Настройки приложения"), Modifier.mark("more:app-settings"), chevron = true,
                leading = { Icon(Lucide.Smartphone, null, size = 20.dp) }, onClick = app.openAppSettings,
            )
        }
    }
}

@Composable
fun SectionScreen(r: Route.Section) {
    when (r.name) {
        "platforms" -> Platforms(r)
        "audiences" -> Audiences(r)
        "post-types" -> PostTypes(r)
        "themes" -> Themes(r)
        "chunks" -> Chunks(r)
        "agents" -> Agents(r)
        "settings" -> ProjectSettings(r)
        "profile" -> Profile(r)
        else -> Screen { Top(tr("Раздел не найден")) }
    }
}

private fun publisher(mode: String): String = when (mode) {
    "agent" -> tr("публикует агент")
    "openpost" -> tr("публикует OpenPost")
    "human" -> tr("только человек")
    else -> mode
}

/** 21 — the platforms by group: who publishes, the audience, on and off. */
@Composable
private fun Platforms(r: Route.Section) {
    val app = LocalApp.current
    val store = LocalStore.current
    val l = rememberLoad(r.conn, r.project) { store.client.accounts(r.conn, r.project) }
    val audiences = rememberLoad(r.conn, r.project, "audiences") { store.client.audiences(r.conn, r.project) }
    Screen {
        Top(tr("Площадки"))
        Loads(l) { all ->
            val open = all.firstOrNull { it.id == r.item }
            listOf("social" to tr("Соцсети"), "listing" to tr("Карты и каталоги"), "blog" to tr("Блоги"), "community" to tr("Сообщества")).forEach { (category, title) ->
                val list = all.filter { it.category == category }
                if (list.isNotEmpty()) Panel(title = title, flush = true) {
                    list.forEachIndexed { i, a ->
                        if (i > 0) RowLine(inset = 56.dp)
                        Line(
                            a.name, Modifier.mark("platform:${a.id}"),
                            sub = listOfNotNull(Nets.of(a.socialNetwork).title, publisher(a.publishMode), audiences.value?.firstOrNull { it.id == a.audienceId }?.name).joinToString(" · "),
                            leading = { NetBadge(a.socialNetwork) }, onClick = { app.go(r.copy(item = a.id)) },
                        ) { if (!a.isActive) Pill(tr("выключена"), Tone.Muted) }
                    }
                }
            }
            if (open != null) PlatformDialog(r, open)
        }
    }
}

@Composable
private fun PlatformDialog(r: Route.Section, a: Account) {
    val app = LocalApp.current
    val store = LocalStore.current
    val share = rememberLinkSharer { app.toast(tr("Ссылка скопирована")) }
    Dialog({ app.go(r.copy(item = null)) }, a.name, Nets.of(a.socialNetwork).title + " · " + publisher(a.publishMode)) {
        a.postingDescription?.takeIf { it.isNotBlank() }?.let { Text(it, style = Type.bodyMedium) }
        Text(tr("Форматы: {0}", a.formats.joinToString(", ") { formatLabel(it) }), style = Type.caption, color = Kit.colors.mutedForeground)
        a.cadence?.takeIf { it.isNotBlank() }?.let { Text(tr("Частота: {0}", it), style = Type.caption, color = Kit.colors.mutedForeground) }
        a.url?.let { Text(it, style = Type.caption, color = Kit.colors.mutedForeground) }
        SwitchItem(tr("Площадка включена"), a.isActive, { on ->
            store.scope.launch {
                store.client.run(r.conn, "mutation(\$id: ID!, \$i: AccountInput!) { updateAccount(id: \$id, input: \$i) { id } }", vars("id" to a.id, "i" to vars("isActive" to on)))
                    .onSuccess { store.changed() }.onFailure { app.toasts.error(it) }
            }
        }, Modifier.mark("platform-active"))
        Button(tr("Поделиться"), onClick = { share(shareLink(store, r.copy(item = a.id)), a.name) }, variant = ButtonVariant.Outline, size = ButtonSize.Sm, leadingIcon = Lucide.Share2, modifier = Modifier.mark("platform-share"))
    }
}

/** 22 — audiences: the language and the platforms attached to each. */
@Composable
private fun Audiences(r: Route.Section) {
    val store = LocalStore.current
    val l = rememberLoad(r.conn, r.project) { store.client.audiences(r.conn, r.project) }
    Screen {
        Top(tr("Аудитории"))
        Loads(l) { list ->
            if (list.isEmpty()) EmptyState(Lucide.Languages, tr("Аудиторий нет"), tr("Аудитория задаёт язык постов площадки"))
            list.forEach { a ->
                Panel(Modifier.mark("audience:${a.id}"), title = a.name, gap = 8.dp) {
                    Pill(a.language ?: "—", Tone.Brand)
                    a.description?.takeIf { it.isNotBlank() }?.let { Text(it, style = Type.caption, color = Kit.colors.mutedForeground) }
                    ChipRow { a.accounts.forEach { NetBadge(it.socialNetwork, 24.dp) } }
                }
            }
        }
    }
}

/** 22 — post types: named sets of platforms. */
@Composable
private fun PostTypes(r: Route.Section) {
    val app = LocalApp.current
    val store = LocalStore.current
    val l = rememberLoad(r.conn, r.project) { store.client.postTypes(r.conn, r.project) }
    val accounts = rememberLoad(r.conn, r.project, "accounts") { store.client.accounts(r.conn, r.project) }
    Screen {
        Top(tr("Типы постов"))
        Loads(l) { list ->
            list.forEach { t ->
                Panel(Modifier.mark("post-type:${t.id}"), title = t.name, onClick = { app.go(r.copy(item = t.id)) }, gap = 8.dp) {
                    if (t.isDefault) Pill(tr("по умолчанию"), Tone.Brand)
                    ChipRow { accounts.value.orEmpty().filter { it.id in t.accountIds }.forEach { NetBadge(it.socialNetwork, 24.dp) } }
                }
            }
            list.firstOrNull { it.id == r.item }?.let { PostTypeDialog(r, it, accounts.value.orEmpty()) }
        }
    }
}

@Composable
private fun PostTypeDialog(r: Route.Section, t: PostType, accounts: List<Account>) {
    val app = LocalApp.current
    val store = LocalStore.current
    var picked by remember(t.id) { mutableStateOf(t.accountIds.toSet()) }
    val close = { app.go(r.copy(item = null)) }
    Dialog(close, t.name, tr("Площадки этого типа"), footer = {
        DialogActions(tr("Сохранить"), onCancel = close, enabled = picked.isNotEmpty() && picked != t.accountIds.toSet(), onConfirm = {
            store.scope.launch {
                store.client.run(r.conn, "mutation(\$id: ID!, \$i: PostTypeInput!) { updatePostType(id: \$id, input: \$i) { id } }", vars("id" to t.id, "i" to vars("accountIds" to JsonArray(picked.map { JsonPrimitive(it) }))))
                    .onSuccess { store.changed(); close(); app.toast(tr("Сохранено")) }.onFailure { app.toasts.error(it) }
            }
        })
    }) {
        accounts.forEach { a -> SwitchItem(a.name, a.id in picked, { on -> picked = if (on) picked + a.id else picked - a.id }, Modifier.mark("pt-platform:${a.id}"), description = Nets.of(a.socialNetwork).title) }
    }
}

private fun parseColor(hex: String?): Color = hex?.removePrefix("#")?.toLongOrNull(16)?.let { Color(0xFF000000 or it) } ?: Color(0xFF64748B)

/** 23 — topics: colour, description, the expected result, formats. */
@Composable
private fun Themes(r: Route.Section) {
    val app = LocalApp.current
    val store = LocalStore.current
    val l = rememberLoad(r.conn, r.project) { store.client.topics(r.conn, r.project) }
    Screen {
        Top(tr("Темы")) { Button(tr("Новая"), onClick = { app.go(r.copy(item = "new")) }, size = ButtonSize.Sm, modifier = Modifier.mark("new-topic")) }
        Loads(l) { list ->
            list.forEach { t ->
                Panel(Modifier.mark("topic:${t.id}"), onClick = { app.go(r.copy(item = t.id)) }, gap = 6.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(12.dp).clip(CircleShape).background(parseColor(t.color)))
                        Text(t.name, style = Type.bodyMedium)
                    }
                    t.prompt?.takeIf { it.isNotBlank() }?.let { Text(it, style = Type.caption, color = Kit.colors.mutedForeground) }
                    t.expectedOutput?.takeIf { it.isNotBlank() }?.let { Text(tr("Результат: {0}", it), style = Type.caption, color = Kit.colors.mutedForeground) }
                    if (t.formats.isNotEmpty()) Text(t.formats.joinToString(", "), style = Type.caption, color = Kit.colors.mutedForeground)
                }
            }
            if (r.item == "new") TopicDialog(r, null)
            list.firstOrNull { it.id == r.item }?.let { TopicDialog(r, it) }
        }
    }
}

@Composable
private fun TopicDialog(r: Route.Section, t: Topic?) {
    val app = LocalApp.current
    val store = LocalStore.current
    val share = rememberLinkSharer { app.toast(tr("Ссылка скопирована")) }
    var name by remember(t?.id) { mutableStateOf(t?.name ?: "") }
    var prompt by remember(t?.id) { mutableStateOf(t?.prompt ?: "") }
    var result by remember(t?.id) { mutableStateOf(t?.expectedOutput ?: "") }
    val close = { app.go(r.copy(item = null)) }
    Dialog(close, t?.name ?: tr("Новая тема"), footer = {
        DialogActions(tr("Сохранить"), onCancel = close, enabled = name.isNotBlank(), onConfirm = {
            val input = vars("name" to name.trim(), "prompt" to prompt.trim(), "expectedOutput" to result.trim())
            store.scope.launch {
                val done = if (t == null) store.client.run(r.conn, "mutation(\$p: ID!, \$i: TopicInput!) { createTopic(projectId: \$p, input: \$i) { id } }", vars("p" to r.project, "i" to input))
                else store.client.run(r.conn, "mutation(\$id: ID!, \$i: TopicInput!) { updateTopic(id: \$id, input: \$i) { id } }", vars("id" to t.id, "i" to input))
                done.onSuccess { store.changed(); close(); app.toast(tr("Сохранено")) }.onFailure { app.toasts.error(it) }
            }
        })
    }) {
        Label(tr("Название"))
        Input(name, { name = it }, Modifier.fillMaxWidth().mark("topic-name"))
        Label(tr("Описание для агента"))
        Input(prompt, { prompt = it }, Modifier.fillMaxWidth().mark("topic-prompt"), singleLine = false, minLines = 3)
        Label(tr("Ожидаемый результат"))
        Input(result, { result = it }, Modifier.fillMaxWidth().mark("topic-result"), singleLine = false, minLines = 2)
        if (t != null) Button(tr("Поделиться"), onClick = { share(shareLink(store, r.copy(item = t.id)), t.name) }, variant = ButtonVariant.Outline, size = ButtonSize.Sm, leadingIcon = Lucide.Share2, modifier = Modifier.mark("topic-share"))
    }
}

private fun chunkKind(k: String): String = when (k) {
    "prompt" -> tr("подсказка"); "text" -> tr("текст"); "link" -> tr("ссылка"); "logo" -> tr("логотип"); "image" -> tr("картинка")
    "sticker" -> tr("стикер"); "audio" -> tr("звук"); "video" -> tr("видео"); "template" -> tr("шаблон"); "file" -> tr("файл")
    else -> k
}

/** 24 — chunks: pieces of the project with versions and the formats they are bound to. */
@Composable
private fun Chunks(r: Route.Section) {
    val app = LocalApp.current
    val store = LocalStore.current
    val l = rememberLoad(r.conn, r.project) { store.client.chunks(r.conn, r.project) }
    Screen {
        Top(tr("Чанки"))
        Loads(l) { list ->
            if (list.isEmpty()) EmptyState(Lucide.Puzzle, tr("Чанков нет"), tr("Логотип, подпись, ссылка, интро — то, что агент вставляет в посты"))
            else Panel(flush = true, gap = 0.dp) {
                list.forEachIndexed { i, c ->
                    if (i > 0) RowLine(inset = 16.dp)
                    Line(
                        c.name, Modifier.mark("chunk:${c.id}"),
                        sub = listOfNotNull(chunkKind(c.kind), c.currentVersion?.let { tr("версия {0}", it.number) }, c.bindings.formats.takeIf { it.isNotEmpty() }?.joinToString { formatLabel(it) }).joinToString(" · "),
                        onClick = { app.go(r.copy(item = c.id)) },
                    ) { if (!c.isActive) Pill(tr("выключен"), Tone.Muted) }
                }
            }
        }
    }
    r.item?.let { ChunkDialog(r, it) }
}

@Composable
private fun ChunkDialog(r: Route.Section, id: String) {
    val app = LocalApp.current
    val store = LocalStore.current
    val share = rememberLinkSharer { app.toast(tr("Ссылка скопирована")) }
    val l = rememberLoad(r.conn, id) { store.client.chunk(r.conn, id) }
    val close = { app.go(r.copy(item = null)) }
    val c: Chunk = l.value ?: return
    var text by remember(c.id, c.currentVersion?.id) { mutableStateOf(c.currentVersion?.text ?: "") }
    Dialog(close, c.name, chunkKind(c.kind)) {
        Button(tr("Поделиться"), onClick = { share(shareLink(store, r.copy(item = c.id)), c.name) }, variant = ButtonVariant.Outline, size = ButtonSize.Sm, leadingIcon = Lucide.Share2, modifier = Modifier.mark("chunk-share"))
        c.currentVersion?.usage?.takeIf { it.isNotBlank() }?.let { Text(it, style = Type.caption, color = Kit.colors.mutedForeground) }
        c.currentVersion?.media?.forEach { m -> if (m.isImage) RemoteImage(r.conn, m.url, Modifier.fillMaxWidth().size(160.dp), androidx.compose.ui.layout.ContentScale.Fit) else Text(m.name, style = Type.caption) }
        if (c.kind in setOf("prompt", "text", "link", "template")) {
            Input(text, { text = it }, Modifier.fillMaxWidth().mark("chunk-text"), singleLine = false, minLines = 3)
            Button(tr("Сохранить как новую версию"), enabled = text.isNotBlank() && text != (c.currentVersion?.text ?: ""), size = ButtonSize.Sm, modifier = Modifier.mark("chunk-save"), onClick = {
                store.scope.launch {
                    store.client.run(r.conn, "mutation(\$id: ID!, \$i: ChunkInput!) { updateChunk(id: \$id, input: \$i) { id } }", vars("id" to c.id, "i" to vars("text" to text)))
                        .onSuccess { store.changed(); app.toast(tr("Новая версия сохранена")) }.onFailure { app.toasts.error(it) }
                }
            })
        }
        Label(tr("Версии"))
        c.versions.sortedByDescending { it.number }.take(8).forEach { v ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Версия {0}", v.number) + " · " + whenText(v.createdAt), Modifier.weight(1f), style = Type.caption)
                if (v.id == c.currentVersion?.id) Pill(tr("действует"), Tone.Success)
                else Button(tr("Вернуть"), variant = ButtonVariant.Outline, size = ButtonSize.Sm, modifier = Modifier.mark("chunk-version:${v.number}"), onClick = {
                    store.scope.launch {
                        store.client.run(r.conn, "mutation(\$id: ID!, \$v: Int!) { setChunkVersion(id: \$id, version: \$v) { id } }", vars("id" to c.id, "v" to v.number))
                            .onSuccess { store.changed() }.onFailure { app.toasts.error(it) }
                    }
                })
            }
        }
    }
}

/** 25 — the agents: online, open tasks, pause; issuing a key. */
@Composable
private fun Agents(r: Route.Section) {
    val app = LocalApp.current
    val store = LocalStore.current
    val clipboard = LocalClipboardManager.current
    val l = rememberLoad(r.conn) { store.client.workers(r.conn) }
    var name by remember { mutableStateOf("") }
    var issued by remember { mutableStateOf<openpost.data.IssuedWorkerKey?>(null) }
    val close = { issued = null; app.go(r.copy(item = null)) }
    Screen {
        Top(tr("Агенты")) { Button(tr("Выпустить ключ"), onClick = { app.go(r.copy(item = "new")) }, size = ButtonSize.Sm, modifier = Modifier.mark("new-key")) }
        Loads(l) { list ->
            if (list.isEmpty()) EmptyState(Lucide.Bot, tr("Агентов нет"), tr("Выпустите ключ и передайте его агенту"))
            else Panel(flush = true, gap = 0.dp) {
                list.forEachIndexed { i, w ->
                    if (i > 0) RowLine(inset = 16.dp)
                    Line(
                        w.name, Modifier.mark("agent:${w.id}"),
                        sub = listOfNotNull(if (w.connection == "online") tr("на связи") else tr("не на связи"), tr("заданий: {0}", w.openTaskCount), w.lastSeenAt?.let { whenText(it) }, w.keyPrefix + "…").joinToString(" · "),
                    ) {
                        if (w.status != "revoked") Switch(w.status == "active", { on ->
                            store.scope.launch { store.client.setWorkerStatus(r.conn, w.id, if (on) "active" else "paused").onSuccess { store.changed() }.onFailure { app.toasts.error(it) } }
                        }, Modifier.mark("agent-on:${w.id}"), contentDescription = tr("Работает"))
                        else Pill(tr("отозван"), Tone.Muted)
                    }
                }
            }
        }
    }
    if (r.item == "new") Dialog(close, tr("Новый ключ агента"), tr("Ключ показывается один раз")) {
        val key = issued
        if (key == null) {
            Input(name, { name = it }, Modifier.fillMaxWidth().mark("key-name"), placeholder = tr("Имя агента"))
            Button(tr("Выпустить"), enabled = name.isNotBlank(), modifier = Modifier.mark("key-issue"), onClick = {
                store.scope.launch {
                    store.client.issueWorkerKey(r.conn, name.trim(), listOf(r.project)).onSuccess { issued = it; store.changed() }.onFailure { app.toasts.error(it) }
                }
            })
        } else {
            Text(key.key, Modifier.mark("key-value"), style = Type.bodyMedium)
            Text(key.mcpUrl, style = Type.caption, color = Kit.colors.mutedForeground)
            Button(tr("Скопировать ключ"), onClick = { clipboard.setText(AnnotatedString(key.key)); app.toast(tr("Ключ скопирован")) })
        }
    }
}

/** 26 — the project: name, time zone, the agent's brief. */
@Composable
private fun ProjectSettings(r: Route.Section) {
    val app = LocalApp.current
    val store = LocalStore.current
    val p = store.project(r.conn, r.project)
    var name by remember(p?.id) { mutableStateOf(p?.name ?: "") }
    var zone by remember(p?.id) { mutableStateOf(p?.timezone ?: "") }
    var brief by remember(p?.id) { mutableStateOf(p?.agentPrompt ?: "") }
    var loaded by remember(p?.id) { mutableStateOf(false) }
    if (p != null && !loaded) {
        loaded = true
        androidx.compose.runtime.LaunchedEffect(p.id) {
            store.client.query(r.conn, "query(\$id: ID!) { project(id: \$id) { agentPrompt } }", vars("id" to p.id)).onSuccess {
                brief = (it["project"] as? kotlinx.serialization.json.JsonObject)?.get("agentPrompt")?.let { v -> (v as? JsonPrimitive)?.takeIf { s -> s.isString }?.content } ?: ""
            }
        }
    }
    Screen {
        Top(tr("Настройки проекта"), p?.name)
        Panel(gap = 10.dp) {
            Label(tr("Название"))
            Input(name, { name = it }, Modifier.fillMaxWidth().mark("project-name"))
            Label(tr("Часовой пояс"))
            Input(zone, { zone = it }, Modifier.fillMaxWidth().mark("project-zone"))
            Label(tr("Подсказка агенту"))
            Input(brief, { brief = it }, Modifier.fillMaxWidth().mark("project-brief"), singleLine = false, minLines = 4)
            Button(tr("Сохранить"), enabled = name.isNotBlank() && zone.isNotBlank(), modifier = Modifier.mark("project-save"), onClick = {
                store.scope.launch {
                    store.client.run(r.conn, "mutation(\$id: ID!, \$i: ProjectInput!) { updateProject(id: \$id, input: \$i) { id } }", vars("id" to r.project, "i" to vars("name" to name.trim(), "timezone" to zone.trim(), "agentPrompt" to brief)))
                        .onSuccess { store.changed(); app.toast(tr("Сохранено")) }.onFailure { app.toasts.error(it) }
                }
            })
        }
    }
}

/** 26 — who is signed in on this connection. */
@Composable
private fun Profile(r: Route.Section) {
    val app = LocalApp.current
    val store = LocalStore.current
    val connections by store.session.connections.collectAsState()
    val c = connections.firstOrNull { it.id == r.conn }
    Screen {
        Top(tr("Профиль"))
        if (c != null) Panel(gap = 10.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Avatar(c.userName, 48.dp)
                Column {
                    Text(c.userName, style = Type.bodyMedium)
                    Text(c.userEmail, style = Type.caption, color = Kit.colors.mutedForeground)
                    Text(c.server + (if (c.role == "admin") " · " + tr("администратор") else ""), style = Type.caption, color = Kit.colors.mutedForeground)
                }
            }
            Button(tr("Мои подключения"), variant = ButtonVariant.Outline, onClick = { app.go(Route.Connections()) }, modifier = Modifier.mark("to-connections"))
        }
        Text(tr("Тема и язык берутся из настроек устройства."), style = Type.caption, color = Kit.colors.mutedForeground)
    }
}
