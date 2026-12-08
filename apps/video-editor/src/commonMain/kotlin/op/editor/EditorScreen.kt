package op.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.ChevronLeft
import com.composables.icons.lucide.Link
import com.composables.icons.lucide.List
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Maximize
import com.composables.icons.lucide.MessageCircle
import com.composables.icons.lucide.MessageSquarePlus
import com.composables.icons.lucide.Minimize
import com.composables.icons.lucide.Move
import com.composables.icons.lucide.Pause
import com.composables.icons.lucide.Pencil
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.Puzzle
import com.composables.icons.lucide.RotateCcw
import com.composables.icons.lucide.Send
import com.composables.icons.lucide.SkipBack
import com.composables.icons.lucide.SkipForward
import com.composables.icons.lucide.SquareDashed
import com.composables.icons.lucide.Trash2
import com.composables.icons.lucide.Undo2
import com.composables.icons.lucide.UnfoldHorizontal
import com.composables.icons.lucide.X
import cx.m42.superizer.kit.Button
import cx.m42.superizer.kit.ButtonSize
import cx.m42.superizer.kit.ButtonVariant
import cx.m42.superizer.kit.Icon
import cx.m42.superizer.kit.Input
import cx.m42.superizer.kit.Kit
import cx.m42.superizer.kit.Text
import cx.m42.superizer.ui.platform.SystemBackHandler
import op.i18n.I18n
import op.i18n.tr
import op.mark
import op.media.DarkSystemBars
import op.media.FrameMark
import op.media.VideoSurface
import op.media.rememberFilePicker
import op.theme.Type
import kotlinx.coroutines.launch
import op.ui.kit.Chip
import op.ui.kit.Dialog
import op.ui.kit.OpSurface
import op.ui.kit.compact
import op.ui.kit.tap
import op.ui.kit.whenText
import openpost.contract.OpLinks
import openpost.data.VideoNote
import openpost.data.chunks
import openpost.data.createChunk
import openpost.data.uploadMedia

private val Ink = Color(0xFF0B0B0D)
private val Sheet = Color(0xFF17171B)
private val Muted = Color(0xFF9A9AA3)

internal fun time(sec: Double): String {
    val s = sec.toInt()
    return "${(s / 60).toString().padStart(2, '0')}:${(s % 60).toString().padStart(2, '0')}"
}

private fun span(n: VideoNote): String = time(n.startSec) + (n.endSec?.let { "–" + time(it) } ?: "")

private fun kindName(k: String): String = when (k) {
    "comment" -> tr("Комментарий")
    "text" -> tr("Текст")
    "image" -> tr("Картинка")
    "audio" -> tr("Звук")
    "chunk" -> tr("Чанк")
    else -> k
}

private fun statusName(s: String): String = when (s) {
    "done" -> tr("Решена")
    "declined" -> tr("Отклонена агентом")
    else -> tr("Открыта")
}

/** 10–13 — the dark editor of edits: nothing of the video is changed here, the person marks what the agent redoes. */
@Composable
internal fun EditorScreen(e: VideoEditorInstance) {
    val lang by e.runtime.locale.langTag.collectAsState()
    I18n.lang = if (lang.startsWith("en")) "en" else "ru"
    val s = e.state
    DarkSystemBars()
    LaunchedEffect(s) { s.start() }
    val error by s.player.error.collectAsState()
    LaunchedEffect(error) { if (error != null) s.playerFailed() }
    // Toasts below: over the picture they would be hidden by the browser's <video>.
    OpSurface(dark = true, toastsBelow = true, toasts = e.toasts, pictureHttp = { e.client.pictureHttp }, absolute = e.client::absolute) {
        // Back closes what is open on the editor first; then the editor itself is closed by the host.
        SystemBackHandler(enabled = s.view != null || s.selected != null) {
            if (s.view != null) { s.view = null; s.draft = null } else s.selected = null
        }
        BoxWithConstraints(Modifier.fillMaxSize().background(Ink).windowInsetsPadding(WindowInsets.safeDrawing)) {
            val wide = maxWidth >= 840.dp
            if (s.view == "full") Box(Modifier.fillMaxSize()) {
                Preview(s, Modifier.fillMaxSize())
                Key(Lucide.Minimize, tr("Свернуть"), "unfull", Modifier.align(Alignment.TopEnd).padding(8.dp)) { s.view = null }
                Row(Modifier.align(Alignment.BottomCenter).padding(12.dp)) { Transport(s, full = false) }
            } else Row(Modifier.fillMaxSize()) {
                Column(Modifier.weight(if (wide) 0.65f else 1f).fillMaxHeight()) {
                    Header(e, s)
                    Preview(s, Modifier.fillMaxWidth().weight(1f).padding(horizontal = 12.dp))
                    Transport(s)
                    Clock(s)
                    Timeline(s)
                    when {
                        s.view == "new" && s.draft != null && !wide -> DraftSheet(s)
                        s.view == "area" -> Hint(tr("Обведите область на кадре или коснитесь точки"), tr("Готово")) { s.view = if (s.draft != null) "new" else null }
                        s.view == "move" -> Hint(tr("Тяните дорожку — правка двигается"), tr("Готово")) { s.view = null }
                        s.note != null -> SelectedTools(s)
                        else -> Tools(s, wide)
                    }
                }
                if (wide) Column(Modifier.weight(0.35f).fillMaxHeight().background(Sheet)) {
                    NoteList(s, Modifier.weight(1f))
                    if (s.view == "new" && s.draft != null) DraftSheet(s) else if (s.editable) Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(tr("Добавить правку"), onClick = { s.begin() }, modifier = Modifier.weight(1f).mark("editor:add-wide"))
                        Button(tr("Отправить агенту"), onClick = { s.view = "send" }, enabled = s.open.isNotEmpty() && s.variant?.status == "pending_review", variant = ButtonVariant.Secondary, modifier = Modifier.mark("editor:send-wide"))
                    }
                }
            }
        }
        when (s.view) {
            "list" -> Dialog({ s.view = null }, tr("Правки"), tr("открытых: {0}", s.open.size)) { NoteList(s, Modifier.heightIn(max = 420.dp), title = false) }
            "thread" -> s.note?.let { Thread(s, it) }
            "versions" -> Versions(s)
            "send" -> SendDialog(s)
        }
    }
}

@Composable
private fun Key(icon: ImageVector, label: String, key: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(modifier.size(44.dp).mark("editor:$key").clip(RoundedCornerShape(12.dp)).clickable(enabled = enabled, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, size = 22.dp, tint = if (enabled) Color.White else Color(0xFF4C4C54))
    }
}

@Composable
private fun Header(e: VideoEditorInstance, s: EditorState) {
    val clipboard = LocalClipboardManager.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(44.dp).mark("editor:close").clickable { e.done(s.conn ?: s.config.conn) }, contentAlignment = Alignment.Center) { Icon(Lucide.X, tr("Закрыть"), tint = Color.White) }
        Text(s.variant?.publication?.name ?: "", Modifier.weight(1f), style = Type.bodyMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        s.revision?.let { r ->
            Row(Modifier.mark("editor:versions").clip(RoundedCornerShape(20.dp)).background(Sheet).clickable { s.view = "versions" }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Версия {0}", r.number), style = Type.caption, color = Color.White)
                Icon(Lucide.ChevronDown, null, size = 14.dp, tint = Color.White)
            }
        }
        Key(Lucide.Link, tr("Ссылка"), "link") {
            val link = OpLinks.edits(s.config.copy(conn = s.conn ?: s.config.conn, v = s.version, t = s.now.toInt(), note = s.selected, view = s.view))
            clipboard.setText(AnnotatedString(link))
            s.toasts.show(tr("Ссылка скопирована"))
        }
    }
}

/** The picture with the marks of the moment over it; in the «Область» view a drag marks the area. */
@Composable
private fun Preview(s: EditorState, modifier: Modifier) {
    val position by s.player.positionMs.collectAsState()
    val now = position / 1000.0
    val av = s.media?.av
    val ratio = if (av?.width != null && av.height != null && av.height!! > 0) av.width!!.toFloat() / av.height!! else 9f / 16f
    BoxWithConstraints(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        // The marks of the moment (and of the chosen edit), and the one being drawn.
        val marks = buildList {
            s.draft?.area?.let { add(FrameMark(it.x, it.y, it.w, it.h, 0xFFFFFFFF)) }
            s.shown.filter { n -> n.id == s.selected || (now >= n.startSec - 0.05 && now <= (n.endSec ?: (n.startSec + 0.6))) }
                .forEach { n -> n.area()?.let { a -> add(FrameMark(a.x, a.y, a.w, a.h, noteColor(n.status).toArgb().toLong())) } }
        }
        VideoSurface(s.url, s.player, Modifier.fillMaxSize().mark("editor:video"), covered = s.view in setOf("list", "thread", "versions", "send"), marks = marks)
        s.problem?.let { Text(it, Modifier.mark("editor:problem").padding(16.dp), color = Color(0xFFFF8A80)) }
        // The frame inside the box, as the picture is fitted.
        val boxRatio = maxWidth / maxHeight
        val w = if (boxRatio > ratio) maxHeight * ratio else maxWidth
        val h = if (boxRatio > ratio) maxHeight else maxWidth / ratio
        val marking = s.view == "area"
        Box(
            Modifier.size(w, h).mark("editor:frame")
                // Keyed by the mode: one key for both would leave the first mode's gestures running in the other.
                .pointerInput(marking) {
                    detectTapGestures { at ->
                        if (marking) s.draft = s.draft?.copy(area = Area(percent(at.x, size.width), percent(at.y, size.height), 0f, 0f))
                        else s.player.toggle()
                    }
                }
                .pointerInput(marking) {
                    // From where the finger went down, not from where the gesture was recognised.
                    if (marking) awaitEachGesture {
                        val down = awaitFirstDown()
                        val a = down.position
                        drag(down.id) { change ->
                        val b = change.position
                        if ((b - a).getDistance() < viewConfiguration.touchSlop) return@drag
                        change.consume()
                        s.draft = s.draft?.copy(
                            area = Area(percent((a.x + b.x) / 2, size.width), percent((a.y + b.y) / 2, size.height), percent(kotlin.math.abs(b.x - a.x), size.width), percent(kotlin.math.abs(b.y - a.y), size.height)),
                        )
                        }
                    }
                },
        )
    }
}

private fun percent(v: Float, of: Int): Float = (kotlin.math.round(v / of * 1000f) / 10f).coerceIn(0f, 100f)

@Composable
private fun Transport(s: EditorState, full: Boolean = true) {
    val playing by s.player.playing.collectAsState()
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (full) Key(Lucide.Maximize, tr("На весь экран"), "full") { s.view = "full" } else Box(Modifier.size(44.dp))
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center) {
            Key(Lucide.SkipBack, tr("Предыдущая правка"), "prev") { s.step(false) }
            Key(if (playing) Lucide.Pause else Lucide.Play, tr("Пуск"), "play") { s.player.toggle() }
            Key(Lucide.SkipForward, tr("Следующая правка"), "next") { s.step(true) }
        }
        Key(Lucide.Undo2, tr("Отменить"), "undo", enabled = s.canUndo && !s.busy) { s.undoLast() }
    }
}

@Composable
private fun Clock(s: EditorState) {
    val position by s.player.positionMs.collectAsState()
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text(time(position / 1000.0) + " / " + time(s.duration), Modifier.mark("editor:time"), style = Type.num, color = Muted)
    }
}

@Composable
private fun Tool(icon: ImageVector, label: String, key: String, enabled: Boolean = true, modifier: Modifier = Modifier.width(74.dp), onClick: () -> Unit) {
    Column(
        modifier.mark("editor:$key").clip(RoundedCornerShape(10.dp)).clickable(enabled = enabled, onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, null, size = 22.dp, tint = if (enabled) Color.White else Color(0xFF4C4C54))
        Text(label, style = Type.caption, color = if (enabled) Color.White else Color(0xFF4C4C54), maxLines = 1)
    }
}

@Composable
private fun Tools(s: EditorState, wide: Boolean) {
    Column {
        if (!s.editable && s.variant != null) Text(
            if (!s.latest) tr("Прежняя версия — только просмотр") else tr("Вариант уже не на согласовании — только просмотр"),
            Modifier.padding(horizontal = 12.dp).mark("editor:readonly"), style = Type.caption, color = Muted,
        )
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Tool(Lucide.MessageSquarePlus, tr("Правка"), "tool-note", s.editable) { s.begin() }
            Tool(Lucide.UnfoldHorizontal, if (s.rangeFrom == null) tr("Отрезок") else tr("Конец"), "tool-range", s.editable) { s.markRange() }
            Tool(Lucide.SquareDashed, tr("Область"), "tool-area", s.editable) { s.beginArea() }
            Tool(Lucide.Puzzle, tr("Чанк"), "tool-chunk", s.editable) { s.begin("chunk") }
            if (!wide) Tool(Lucide.List, tr("Список") + if (s.open.isNotEmpty()) " ${s.open.size}" else "", "tool-list") { s.view = "list" }
            if (!wide) Tool(Lucide.Send, tr("Отправить"), "tool-send", s.open.isNotEmpty() && s.variant?.status == "pending_review") { s.view = "send" }
        }
    }
}

/** 12 — the chosen edit: its agent's answer in one line, and what can be done with it. */
@Composable
private fun SelectedTools(s: EditorState) {
    val n = s.note ?: return
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp).mark("editor:selected").clickable { s.view = "thread" }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(9.dp).clip(RoundedCornerShape(9.dp)).background(noteColor(n.status)))
            Text(span(n) + " · " + (n.text?.takeIf { it.isNotBlank() } ?: n.chunk?.name ?: kindName(n.kind)), Modifier.weight(1f), style = Type.caption, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        n.reply?.let { Text(tr("Агент: {0}", it), Modifier.padding(horizontal = 14.dp).mark("editor:reply"), style = Type.caption, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Key(Lucide.ChevronLeft, tr("Назад к инструментам"), "unselect") { s.selected = null; s.view = null }
            Tool(Lucide.Pencil, tr("Изменить"), "note-edit", s.editable && n.status == "open", Modifier.weight(1f)) { s.edit(n) }
            Tool(Lucide.Move, tr("Сдвинуть"), "note-move", s.editable && n.status == "open", Modifier.weight(1f)) { s.view = "move" }
            if (n.status == "open") Tool(Lucide.Check, tr("Решено"), "note-done", s.editable, Modifier.weight(1f)) { s.resolve(n, true) }
            else Tool(Lucide.RotateCcw, tr("Открыть"), "note-reopen", s.editable, Modifier.weight(1f)) { s.resolve(n, false) }
            Tool(Lucide.MessageCircle, tr("Обсудить"), "note-thread", modifier = Modifier.weight(1f)) { s.view = "thread" }
            // The server keeps an edit that already has an answer: it is history.
            Tool(Lucide.Trash2, tr("Удалить"), "note-delete", s.editable && n.reply == null && n.thread.isEmpty(), Modifier.weight(1f)) { s.delete(n) }
        }
    }
}

@Composable
private fun Hint(text: String, button: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(text, Modifier.weight(1f), style = Type.caption, color = Color.White)
        Button(button, onClick = onClick, size = ButtonSize.Sm, modifier = Modifier.mark("editor:hint-done"))
    }
}

/** 11 — the edit being written: its kind, the words, the span and the area; the frame and the timeline stay in view. */
@Composable
private fun DraftSheet(s: EditorState) {
    val d = s.draft ?: return
    val chunks = remember { mutableStateOf<kotlin.collections.List<openpost.data.Chunk>>(emptyList()) }
    var newChunk by remember { mutableStateOf<Pair<String, String>?>(null) }
    var creating by remember { mutableStateOf(false) }
    LaunchedEffect(d.kind) { if (d.kind == "chunk") s.conn?.let { c -> s.client.chunks(c, s.config.project).onSuccess { list -> chunks.value = list.filter { it.isActive } } } }
    val pick = rememberFilePicker(20L * 1024 * 1024, { s.toasts.show(tr("Файл слишком большой"), it, "danger") }) { file ->
        val c = s.conn ?: return@rememberFilePicker
        s.scope.launch {
            s.client.uploadMedia(c, s.config.project, file.name, file.mimeType, file.bytes)
                .onSuccess { s.draft = s.draft?.copy(assetMediaId = it.id, assetName = it.name) }
                .onFailure { s.toasts.error(it) }
        }
    }
    Column(Modifier.fillMaxWidth().background(Sheet).padding(12.dp).mark("editor:draft"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("comment", "text", "image", "audio", "chunk").forEach { k -> Chip(kindName(k), d.kind == k, { s.draft = d.copy(kind = k) }, Modifier.mark("editor:kind-$k")) }
        }
        if (d.kind == "chunk") Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            chunks.value.forEach { c -> Chip(c.name, d.chunkId == c.id, { s.draft = d.copy(chunkId = c.id) }, Modifier.mark("editor:chunk-${c.id}")) }
            Chip("+ " + tr("Новый чанк"), newChunk != null, { newChunk = if (newChunk == null) "" to "" else null }, Modifier.mark("editor:chunk-new"))
        }
        // A chunk that is not in the project yet: made here, picked at once, and the edit goes on.
        val nc = newChunk
        if (d.kind == "chunk" && nc != null) {
            Input(nc.first, { newChunk = it to nc.second }, Modifier.fillMaxWidth().mark("editor:chunk-name"), placeholder = tr("Название чанка"))
            Input(nc.second, { newChunk = nc.first to it }, Modifier.fillMaxWidth().mark("editor:chunk-text"), placeholder = tr("Что в нём: текст, который агент вставит"), singleLine = false, minLines = 2)
            Button(tr("Создать чанк"), enabled = nc.first.isNotBlank() && nc.second.isNotBlank() && !creating, loading = creating, size = ButtonSize.Sm, variant = ButtonVariant.Outline, modifier = Modifier.mark("editor:chunk-create"), onClick = {
                val c = s.conn ?: return@Button
                creating = true
                s.scope.launch {
                    s.client.createChunk(c, s.config.project, nc.first.trim(), nc.second.trim())
                        .onSuccess { made -> chunks.value = chunks.value + made; s.draft = s.draft?.copy(chunkId = made.id); newChunk = null }
                        .onFailure { s.toasts.error(it) }
                    creating = false
                }
            })
        }
        if (d.kind == "image" || d.kind == "audio") Button(d.assetName ?: tr("Выбрать файл"), onClick = pick, variant = ButtonVariant.Outline, size = ButtonSize.Sm, modifier = Modifier.mark("editor:asset"))
        Input(
            d.text, { s.draft = s.draft?.copy(text = it) }, Modifier.fillMaxWidth().mark("editor:text"),
            placeholder = when (d.kind) { "text" -> tr("Какой текст показать"); "chunk" -> tr("Что с ним сделать"); else -> tr("Что переделать") },
            singleLine = false, minLines = 2,
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip(time(d.start) + (d.end?.let { "–" + time(it) } ?: ""), true, { s.player.seekTo((d.start * 1000).toLong()) }, Modifier.mark("editor:span"))
            Chip(tr("Конец здесь"), false, { if (s.now > d.start + 0.1) s.draft = d.copy(end = kotlin.math.round(s.now * 10) / 10.0) }, Modifier.mark("editor:end-here"))
            if (d.end != null) Chip(tr("Только момент"), false, { s.draft = d.copy(end = null) })
            Chip(if (d.area == null) tr("Область") else tr("Область ✓"), d.area != null, { s.view = "area" }, Modifier.mark("editor:area"))
        }
        val ready = when (d.kind) {
            "chunk" -> d.chunkId != null
            "image", "audio" -> d.assetMediaId != null || d.id != null
            else -> d.text.isNotBlank()
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(tr("Отмена"), onClick = { s.cancelDraft() }, variant = ButtonVariant.Ghost, modifier = Modifier.mark("editor:cancel"))
            Button(if (d.id == null) tr("Добавить") else tr("Сохранить"), onClick = { s.save() }, enabled = ready && !s.busy, modifier = Modifier.weight(1f).mark("editor:save"))
        }
    }
}

/** 13 — the edits of the video, open or settled. */
@Composable
private fun NoteList(s: EditorState, modifier: Modifier, title: Boolean = true) {
    var filter by remember { mutableStateOf("open") }
    Column(modifier.fillMaxWidth().padding(if (title) 12.dp else 0.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (title) Text(tr("Правки"), style = Type.bodyMedium, color = Color.White)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip(tr("Открытые"), filter == "open", { filter = "open" }, Modifier.mark("editor:f-open"), count = s.open.size)
            Chip(tr("Решённые"), filter == "closed", { filter = "closed" }, Modifier.mark("editor:f-closed"), count = s.shown.size - s.open.size)
        }
        val list = s.shown.filter { (it.status == "open") == (filter == "open") }
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (list.isEmpty()) Text(tr("Пусто"), style = Type.caption, color = Kit.colors.mutedForeground)
            list.forEach { n ->
                Column(
                    Modifier.fillMaxWidth().mark("editor:note-${n.id}").clip(RoundedCornerShape(10.dp)).background(if (n.id == s.selected) Color(0xFF2A2A31) else Color(0xFF1F1F24))
                        .tap(hover = false) { s.select(n.id) }.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(9.dp).clip(RoundedCornerShape(9.dp)).background(noteColor(n.status)))
                        Text(span(n) + " · " + kindName(n.kind) + " · " + statusName(n.status), style = Type.caption, color = Muted)
                    }
                    Text(listOfNotNull(n.chunk?.name, n.text?.takeIf { it.isNotBlank() }).joinToString(": "), style = Type.bodyMedium, color = Color.White)
                    n.reply?.let { Text(tr("Агент: {0}", it), style = Type.caption, color = Muted) }
                }
            }
        }
    }
}

@Composable
private fun Thread(s: EditorState, n: VideoNote) {
    var text by remember(n.id) { mutableStateOf("") }
    Dialog({ s.view = null }, span(n) + " · " + kindName(n.kind), statusName(n.status)) {
        Text(listOfNotNull(n.chunk?.name, n.text).joinToString(": "), style = Type.bodyMedium)
        n.thread.forEach { m -> Text((if (m.actorType == "agent") tr("Агент") else tr("Человек")) + " · " + whenText(m.at) + ": " + m.text, style = Type.caption, color = Kit.colors.mutedForeground) }
        if (n.thread.isEmpty()) n.reply?.let { Text(tr("Агент: {0}", it), style = Type.caption) }
        Input(text, { text = it }, Modifier.fillMaxWidth().mark("editor:reply-text"), placeholder = tr("Ответить агенту"))
        Button(tr("Отправить"), enabled = text.isNotBlank() && !s.busy, modifier = Modifier.mark("editor:reply-send"), onClick = { s.reply(n, text.trim()); text = "" })
    }
}

@Composable
private fun Versions(s: EditorState) {
    Dialog({ s.view = null }, tr("Версии")) {
        val list = s.variant?.revisions.orEmpty().sortedByDescending { it.number }
        list.forEach { r ->
            val current = r.number == s.revision?.number
            Button(
                tr("Версия {0}", r.number) + " · " + (if (r.authorType == "agent") tr("Агент") else tr("Человек")) + " · " + whenText(r.createdAt),
                onClick = { s.showVersion(r.number.takeIf { it != list.first().number }) },
                variant = if (current) ButtonVariant.Default else ButtonVariant.Outline,
                modifier = Modifier.fillMaxWidth().mark("editor:version-${r.number}"),
            )
        }
    }
}

@Composable
private fun SendDialog(s: EditorState) {
    var text by remember { mutableStateOf("") }
    Dialog({ s.view = null }, tr("Отправить правки агенту"), tr("открытых: {0}", s.open.size)) {
        Text(tr("Вариант уйдёт на доработку с этими правками и вернётся новой версией."), style = Type.caption, color = Kit.colors.mutedForeground)
        s.open.forEach { Text("• " + span(it) + " " + (it.text?.takeIf { t -> t.isNotBlank() } ?: it.chunk?.name ?: kindName(it.kind)), style = Type.caption) }
        Input(text, { text = it }, Modifier.fillMaxWidth().mark("editor:send-comment"), placeholder = tr("Комментарий (необязательно)"), singleLine = false, minLines = 2)
        Button(tr("Отправить агенту"), enabled = !s.busy && s.open.isNotEmpty(), modifier = Modifier.fillMaxWidth().mark("editor:send-confirm"), onClick = { s.send(text) })
    }
}
