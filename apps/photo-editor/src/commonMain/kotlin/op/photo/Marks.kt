package op.photo

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Send
import com.composables.icons.lucide.Share2
import com.composables.icons.lucide.X
import cx.m42.superizer.kit.Button
import cx.m42.superizer.kit.ButtonSize
import cx.m42.superizer.kit.ButtonVariant
import cx.m42.superizer.kit.IconButton
import cx.m42.superizer.kit.Input
import cx.m42.superizer.kit.Kit
import cx.m42.superizer.kit.Text
import cx.m42.superizer.ui.platform.SystemBackHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import op.Toasts
import op.i18n.I18n
import op.i18n.tr
import op.mark
import op.media.rememberLinkSharer
import op.theme.Op
import op.theme.Type
import op.ui.kit.Chip
import op.ui.kit.Dialog
import op.ui.kit.OpSurface
import op.ui.kit.RemoteImage
import op.ui.kit.tap
import openpost.contract.OpLinks
import openpost.contract.PhotoEditorConfig
import openpost.contract.WebLinks
import openpost.contract.WebTarget
import openpost.data.Chunk
import openpost.data.Media
import openpost.data.OpClient
import openpost.data.Variant
import openpost.data.VideoNote
import openpost.data.addVideoNote
import openpost.data.chunks
import openpost.data.connectionFor
import openpost.data.deleteVideoNote
import openpost.data.live
import openpost.data.reopenVideoNote
import openpost.data.replyVideoNote
import openpost.data.requestChanges
import openpost.data.resolveVideoNote
import openpost.data.variant
import openpost.data.vars
import openpost.data.videoNotes

/** A mark being written: where, in percent of the picture by its centre (w, h — 0 for a point), and what. */
internal data class Draft(val x: Float, val y: Float, val w: Float = 0f, val h: Float = 0f, val kind: String = "comment", val text: String = "", val chunkId: String? = null, val shared: Boolean = true)

internal class MarksState(val client: OpClient, val scope: CoroutineScope, val config: PhotoEditorConfig, val toasts: Toasts) {
    var conn by mutableStateOf<String?>(null)
    var variant by mutableStateOf<Variant?>(null)
    var problem by mutableStateOf<String?>(null)
    var mediaId by mutableStateOf(config.media)
    var selected by mutableStateOf(config.mark)
    var view by mutableStateOf(config.view)
    var draft by mutableStateOf<Draft?>(null)
    var busy by mutableStateOf(false)
    val notes = mutableStateListOf<VideoNote>()

    private val currentRevMedia: List<Media>?
        get() {
            val v = variant ?: return null
            val rev = v.currentRevision ?: v.revisions.firstOrNull { it.id == v.currentRevisionId }
            return rev?.media ?: v.media
        }

    val pictures: List<Media> get() = currentRevMedia.orEmpty().filter { it.isImage }
    val picture: Media? get() = pictures.firstOrNull { it.id == mediaId } ?: pictures.firstOrNull()
    val shown: List<VideoNote> get() = notes.filter { it.mediaKind == "image" && (it.mediaId == null || it.mediaId == picture?.id) }.sortedBy { it.createdAt }
    val open: List<VideoNote> get() = shown.filter { it.status == "open" }
    val editable: Boolean get() = variant?.status in setOf("draft", "pending_review", "changes_requested", "approved")

    suspend fun start() {
        val found = client.connectionFor(config.conn, config.project, config.server)
        if (found == null) {
            problem = tr("Нет подключения с этим проектом")
            return
        }
        conn = found
        load()
        scope.launch { client.live(found).collect { delay(300); load() } }
    }

    private suspend fun load() {
        val c = conn ?: return
        client.variant(c, config.net).onSuccess {
            variant = it
            val revMedia = (it.currentRevision ?: it.revisions.firstOrNull { r -> r.id == it.currentRevisionId })?.media ?: it.media
            problem = if (revMedia.none { m -> m.isImage }) tr("В варианте нет картинки") else null
        }.onFailure { problem = it.message }
        client.videoNotes(c, config.net).onSuccess { notes.clear(); notes.addAll(it) }
    }

    fun link(): String {
        val c = conn ?: config.conn
        val server = client.serverOf(c) ?: config.server
        if (!server.isNullOrBlank()) {
            return WebLinks.url(
                server,
                WebTarget.ImageMarks(
                    server = server,
                    projectId = config.project,
                    publicationId = config.pub,
                    variantId = config.net,
                    imageId = picture?.id?.takeIf { it != pictures.firstOrNull()?.id },
                    noteId = selected,
                ),
            )
        }
        return OpLinks.marks(config.copy(conn = c, media = picture?.id, mark = selected, view = view))
    }

    private fun act(done: String, block: suspend (String) -> Unit) {
        val c = conn ?: return
        if (busy) return
        busy = true
        scope.launch {
            runCatching { block(c) }.onSuccess { load(); toasts.show(done) }.onFailure { toasts.error(it) }
            busy = false
        }
    }

    fun save() {
        val d = draft ?: return
        val props = vars(
            *listOfNotNull(
                "x" to d.x, "y" to d.y,
                d.w.takeIf { it >= 1f && d.h >= 1f }?.let { "w" to it },
                d.h.takeIf { it >= 1f && d.w >= 1f }?.let { "h" to it },
                d.chunkId?.let { "chunkId" to it },
            ).toTypedArray(),
        )
        act(tr("Метка добавлена")) { c ->
            val saved = client.addVideoNote(c, config.net, vars(*listOfNotNull("kind" to d.kind, "startSec" to 0, "text" to d.text.trim(), "shared" to d.shared, "props" to props, picture?.id?.let { "mediaId" to it }).toTypedArray())).getOrThrow()
            draft = null
            selected = saved.id
        }
    }

    fun resolve(n: VideoNote) = act(tr("Отмечено решённой")) { client.resolveVideoNote(it, n.id, "done").getOrThrow() }
    fun reopen(n: VideoNote) = act(tr("Открыта снова")) { client.reopenVideoNote(it, n.id).getOrThrow() }
    fun delete(n: VideoNote) = act(tr("Метка удалена")) { client.deleteVideoNote(it, n.id).getOrThrow(); selected = null }
    fun reply(n: VideoNote, text: String) = act(tr("Ответ отправлен")) { client.replyVideoNote(it, n.id, text).getOrThrow() }
    fun send(comment: String) = act(tr("Отправлено агенту")) { client.requestChanges(it, config.net, comment.trim()).getOrThrow(); view = null }
}

private fun number(n: VideoNote, key: String): Float? = (n.props[key] as? JsonPrimitive)?.doubleOrNull?.toFloat()

private fun markColor(status: String): Color = when (status) {
    "done" -> Color(0xFF34C77B)
    "declined" -> Color(0xFFE5484D)
    else -> Color(0xFFF5A524)
}

/** 14 — the picture with its numbered marks; the list below on a phone, at the right on a tablet. */
@Composable
internal fun MarksScreen(e: PhotoEditorInstance) {
    val lang by e.runtime.locale.langTag.collectAsState()
    I18n.lang = if (lang.startsWith("en")) "en" else "ru"
    val s = e.state
    LaunchedEffect(s) { s.start() }
    val share = rememberLinkSharer { s.toasts.show(tr("Ссылка скопирована")) }
    OpSurface(dark = Kit.colors.isDark, toasts = e.toasts, pictureHttp = { e.client.pictureHttp }, absolute = e.client::absolute) {
        SystemBackHandler(enabled = s.draft != null || s.view != null || s.selected != null) {
            if (s.draft != null) s.draft = null else if (s.view != null) s.view = null else s.selected = null
        }
        BoxWithConstraints(Modifier.fillMaxSize().background(Op.colors.canvas).windowInsetsPadding(WindowInsets.safeDrawing)) {
            val wide = maxWidth >= 840.dp
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(Lucide.X, tr("Закрыть"), onClick = { e.done(s.conn ?: s.config.conn) }, modifier = Modifier.mark("marks:close"))
                    Column(Modifier.weight(1f)) {
                        Text(tr("Метки на картинке"), style = Type.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
                        Text(s.variant?.publication?.name ?: "", style = Type.caption, color = Kit.colors.mutedForeground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(Lucide.Share2, tr("Поделиться"), onClick = {
                        share(s.link(), s.variant?.publication?.name)
                    }, modifier = Modifier.mark("marks:link"))
                    Button(tr("Отправить"), onClick = { s.view = "send" }, enabled = s.open.isNotEmpty() && s.variant?.status == "pending_review", size = ButtonSize.Sm, leadingIcon = Lucide.Send, modifier = Modifier.mark("marks:send"))
                }
                val picture: @Composable (Modifier) -> Unit = { Picture(s, it) }
                val list: @Composable (Modifier) -> Unit = { Marks(s, it) }
                if (wide) Row(Modifier.fillMaxSize()) {
                    picture(Modifier.weight(1f).fillMaxHeight().padding(12.dp))
                    list(Modifier.weight(0.5f).fillMaxHeight())
                } else Column(Modifier.fillMaxSize()) {
                    picture(Modifier.weight(0.55f).fillMaxWidth().padding(horizontal = 12.dp))
                    list(Modifier.weight(0.45f).fillMaxWidth())
                }
            }
        }
        if (s.view == "send") {
            var comment by remember { mutableStateOf("") }
            Dialog({ s.view = null }, tr("Отправить метки агенту"), tr("открытых: {0}", s.open.size)) {
                Input(comment, { comment = it }, Modifier.fillMaxWidth().mark("marks:send-comment"), placeholder = tr("Комментарий (необязательно)"), singleLine = false, minLines = 2)
                Button(tr("Отправить агенту"), enabled = !s.busy, modifier = Modifier.fillMaxWidth().mark("marks:send-confirm"), onClick = { s.send(comment) })
            }
        }
    }
}

@Composable
private fun Picture(s: MarksState, modifier: Modifier) {
    val media = s.picture
    val conn = s.conn
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (s.pictures.size > 1) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            s.pictures.forEachIndexed { i, m -> Chip(tr("Картинка {0}", i + 1), m.id == media?.id, { s.mediaId = m.id; s.selected = null }) }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            s.problem?.let { Text(it, Modifier.mark("marks:problem"), color = Kit.colors.destructive) }
            if (media == null || conn == null) return@BoxWithConstraints
            val w0 = media.av?.width
            val h0 = media.av?.height
            // The size comes from the server's probe; without it the picture is shown square.
            val ratio = if (w0 != null && h0 != null && h0 > 0) w0.toFloat() / h0 else imageRatio(media.name)
            val boxRatio = maxWidth / maxHeight
            val w = if (boxRatio > ratio) maxHeight * ratio else maxWidth
            val h = if (boxRatio > ratio) maxHeight else maxWidth / ratio
            Box(
                Modifier.size(w, h).mark("marks:picture").clip(RoundedCornerShape(8.dp))
                    .pointerInput(s.editable) {
                        detectTapGestures { at -> if (s.editable) { s.selected = null; s.draft = Draft(percent(at.x, size.width), percent(at.y, size.height)) } }
                    }
                    .pointerInput(s.editable) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            val a = down.position
                            drag(down.id) { change ->
                                val b = change.position
                                if (!s.editable || (b - a).getDistance() < viewConfiguration.touchSlop) return@drag
                                change.consume()
                                s.selected = null
                                s.draft = (s.draft ?: Draft(0f, 0f)).copy(
                                    x = percent((a.x + b.x) / 2, size.width), y = percent((a.y + b.y) / 2, size.height),
                                    w = percent(kotlin.math.abs(b.x - a.x), size.width), h = percent(kotlin.math.abs(b.y - a.y), size.height),
                                )
                            }
                        }
                    },
            ) {
                RemoteImage(conn, media.url, Modifier.fillMaxSize(), ContentScale.FillBounds)
                @Composable
                fun markAt(x: Float, y: Float, mw: Float, mh: Float, label: String, color: Color, key: String, chosen: Boolean, onClick: () -> Unit) {
                    if (mw >= 1f && mh >= 1f) Box(Modifier.offset(w * ((x - mw / 2) / 100f), h * ((y - mh / 2) / 100f)).size(w * (mw / 100f), h * (mh / 100f)).background(color.copy(alpha = 0.18f)).border(if (chosen) 3.dp else 2.dp, color))
                    Box(
                        Modifier.offset(w * (x / 100f) - 13.dp, h * (y / 100f) - 13.dp).size(26.dp).mark(key).clip(CircleShape).background(color).border(if (chosen) 3.dp else 1.dp, Color.White, CircleShape).tap(CircleShape, onClick = onClick),
                        contentAlignment = Alignment.Center,
                    ) { Text(label, style = Type.caption.copy(fontWeight = FontWeight.Bold), color = Color.White) }
                }
                s.shown.forEachIndexed { i, n ->
                    val x = number(n, "x") ?: return@forEachIndexed
                    val y = number(n, "y") ?: return@forEachIndexed
                    markAt(x, y, number(n, "w") ?: 0f, number(n, "h") ?: 0f, "${i + 1}", markColor(n.status), "marks:pin-${n.id}", n.id == s.selected) { s.selected = n.id; s.draft = null }
                }
                s.draft?.let { d -> markAt(d.x, d.y, d.w, d.h, "+", Color(0xFF2563EB), "marks:pin-new", true) {} }
            }
        }
        Text(if (s.editable) tr("Коснитесь места или обведите область") else tr("Только просмотр"), style = Type.caption, color = Kit.colors.mutedForeground)
    }
}

/** The seed and most exports name their format («16x9»); used only when the server sent no size. */
private fun imageRatio(name: String): Float {
    val m = Regex("(\\d{1,2})x(\\d{1,2})").find(name) ?: return 1f
    val a = m.groupValues[1].toFloat()
    val b = m.groupValues[2].toFloat()
    return if (b > 0f) a / b else 1f
}

private fun percent(v: Float, of: Int): Float = (kotlin.math.round(v / of * 1000f) / 10f).coerceIn(0f, 100f)

@Composable
private fun Marks(s: MarksState, modifier: Modifier) {
    Column(modifier.verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val d = s.draft
        if (d != null) DraftCard(s, d)
        if (s.shown.isEmpty() && d == null) Text(tr("Меток пока нет"), style = Type.caption, color = Kit.colors.mutedForeground)
        s.shown.forEachIndexed { i, n ->
            val chosen = n.id == s.selected
            Column(
                Modifier.fillMaxWidth().mark("marks:note-${n.id}").clip(RoundedCornerShape(10.dp)).background(if (chosen) Op.colors.brandSoft else Kit.colors.card)
                    .tap(hover = false) { s.selected = if (chosen) null else n.id }.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(20.dp).clip(CircleShape).background(markColor(n.status)), contentAlignment = Alignment.Center) { Text("${i + 1}", style = Type.caption, color = Color.White) }
                    Text(listOfNotNull(n.chunk?.name, n.text?.takeIf { it.isNotBlank() }).joinToString(": "), Modifier.weight(1f), style = Type.bodyMedium)
                }
                n.reply?.let { Text(tr("Агент: {0}", it), style = Type.caption, color = Kit.colors.mutedForeground) }
                if (chosen) {
                    var reply by remember(n.id) { mutableStateOf("") }
                    Input(reply, { reply = it }, Modifier.fillMaxWidth().mark("marks:reply-text"), placeholder = tr("Ответить агенту"))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (reply.isNotBlank()) Button(tr("Отправить"), onClick = { s.reply(n, reply.trim()); reply = "" }, size = ButtonSize.Sm, modifier = Modifier.mark("marks:reply-send"))
                        if (s.editable) {
                            if (n.status == "open") Button(tr("Решено"), onClick = { s.resolve(n) }, size = ButtonSize.Sm, variant = ButtonVariant.Outline, modifier = Modifier.mark("marks:done"))
                            else Button(tr("Открыть"), onClick = { s.reopen(n) }, size = ButtonSize.Sm, variant = ButtonVariant.Outline, modifier = Modifier.mark("marks:reopen"))
                            // The server keeps a mark that already has an answer.
                            if (n.reply == null && n.thread.isEmpty()) Button(tr("Удалить"), onClick = { s.delete(n) }, size = ButtonSize.Sm, variant = ButtonVariant.Destructive, modifier = Modifier.mark("marks:delete"))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DraftCard(s: MarksState, d: Draft) {
    var chunks by remember { mutableStateOf<List<Chunk>>(emptyList()) }
    LaunchedEffect(d.kind) { if (d.kind == "chunk") s.conn?.let { c -> s.client.chunks(c, s.config.project).onSuccess { list -> chunks = list.filter { it.isActive } } } }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Kit.colors.card).padding(10.dp).mark("marks:draft"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("comment" to tr("Комментарий"), "text" to tr("Текст"), "chunk" to tr("Чанк")).forEach { (k, label) -> Chip(label, d.kind == k, { s.draft = d.copy(kind = k) }, Modifier.mark("marks:kind-$k")) }
        }
        if (d.kind == "chunk") Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            chunks.forEach { c -> Chip(c.name, d.chunkId == c.id, { s.draft = d.copy(chunkId = c.id) }, Modifier.mark("marks:chunk-${c.id}")) }
        }
        Input(d.text, { s.draft = s.draft?.copy(text = it) }, Modifier.fillMaxWidth().mark("marks:text"), placeholder = tr("Что переделать"), singleLine = false, minLines = 2)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip(tr("Только для этой площадки"), !d.shared, { s.draft = s.draft?.copy(shared = !d.shared) }, Modifier.mark("marks:only-here"))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(tr("Отмена"), onClick = { s.draft = null }, variant = ButtonVariant.Ghost, size = ButtonSize.Sm)
            Button(tr("Добавить"), onClick = { s.save() }, enabled = !s.busy && if (d.kind == "chunk") d.chunkId != null else d.text.isNotBlank(), size = ButtonSize.Sm, modifier = Modifier.mark("marks:save"))
        }
        Box(Modifier.height(1.dp))
    }
}
