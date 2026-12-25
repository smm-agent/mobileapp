package op.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import op.Toasts
import op.i18n.tr
import op.media.PlayerController
import openpost.contract.OpLinks
import openpost.contract.VideoEditorConfig
import openpost.contract.WebLinks
import openpost.contract.WebTarget
import openpost.data.Media
import openpost.data.OpClient
import openpost.data.Revision
import openpost.data.RevisionVideo
import openpost.data.Variant
import openpost.data.VideoNote
import openpost.data.addVideoNote
import openpost.data.reopenVideoNote
import openpost.data.replyVideoNote
import openpost.data.resolveVideoNote
import openpost.data.connectionFor
import openpost.data.deleteVideoNote
import openpost.data.live
import openpost.data.requestChanges
import openpost.data.updateVideoNote
import openpost.data.uploadMedia
import openpost.data.variantForEditing
import openpost.data.vars
import openpost.data.videoNotes

/** An area of the frame in percent, by its centre, as the server keeps it. */
internal data class Area(val x: Float, val y: Float, val w: Float, val h: Float)

internal fun VideoNote.area(): Area? {
    fun n(key: String) = (props[key] as? JsonPrimitive)?.doubleOrNull?.toFloat()
    val x = n("x") ?: return null
    val y = n("y") ?: return null
    return Area(x, y, n("w") ?: 0f, n("h") ?: 0f)
}

/** The edit being written. */
internal data class Draft(
    val kind: String,
    val start: Double,
    val end: Double?,
    val text: String = "",
    val area: Area? = null,
    val chunkId: String? = null,
    val assetMediaId: String? = null,
    val assetName: String? = null,
    /** Set when an existing edit is being changed. */
    val id: String? = null,
    /** false: «только для этой площадки». */
    val shared: Boolean = true,
) {
    /** Everything it needs is there: words, a chunk or a file, by its kind. */
    val ready: Boolean
        get() = when (kind) {
            "chunk" -> chunkId != null
            "image", "audio" -> assetMediaId != null || id != null
            else -> text.isNotBlank()
        }

    val placeholder: String
        get() = when (kind) { "text" -> tr("Какой текст показать"); "chunk" -> tr("Что с ним сделать"); else -> tr("Что переделать") }
}

/** The most a picked file may weigh: it is read whole into memory. */
internal const val MAX_FILE_BYTES: Long = 20L * 1024 * 1024

/**
 * Everything the editor knows and does. The view (`view`, the chosen edit, the moment) is part of it, so the
 * link of the screen and the state kept across a restart are the same facts.
 */
internal class EditorState(
    val client: OpClient,
    val scope: CoroutineScope,
    val config: VideoEditorConfig,
    val player: PlayerController,
    val toasts: Toasts,
) {
    var conn by mutableStateOf<String?>(null)
        private set
    var variant by mutableStateOf<Variant?>(null)
        private set
    var url by mutableStateOf<String?>(null)
        private set
    var problem by mutableStateOf<String?>(null)
        private set

    /** The revision on screen: its number, null — the latest. */
    var version by mutableStateOf(config.v)
        private set

    val notes = mutableStateListOf<VideoNote>()

    var selected by mutableStateOf(config.note)

    /** new | list | thread | send | versions | area | range | move | full, or null. */
    var view by mutableStateOf(config.view)

    var draft by mutableStateOf<Draft?>(null)

    /** «Отрезок»: the first press marked the start and waits for the second. */
    var rangeFrom by mutableStateOf<Double?>(null)

    var busy by mutableStateOf(false)
        private set

    private val undo = mutableStateListOf<suspend () -> Unit>()
    val canUndo: Boolean get() = undo.isNotEmpty()

    val revision: Revision?
        get() = variant?.revisions?.firstOrNull { it.number == version } ?: variant?.revisions?.maxByOrNull { it.number }

    val media: Media? get() = (revision?.media ?: variant?.media)?.firstOrNull { it.isVideo }

    val latest: Boolean get() = revision == null || revision?.number == variant?.revisions?.maxOfOrNull { it.number }

    /** Edits are made on the latest revision of a variant that is still being worked on. */
    val editable: Boolean get() = latest && variant?.status in setOf("draft", "pending_review", "changes_requested", "approved")

    val duration: Double get() = media?.av?.durationSec ?: (player.durationMs.value / 1000.0)

    /** The edits of the video on screen, in the order of time. */
    val shown: List<VideoNote>
        get() = notes.filter { it.mediaKind != "image" && (it.mediaId == null || it.mediaId == media?.id || it.status == "open") }.sortedBy { it.startSec }

    val open: List<VideoNote> get() = shown.filter { it.status == "open" }

    /**
     * The edits on the timeline, as the site draws them: every edit of the video, also those placed on another cut
     * ([ghost]), in the order of where they are in the revision on screen ([timeOf]).
     */
    val timeline: List<VideoNote>
        get() = notes.filter { it.mediaKind != "image" }.sortedBy { timeOf(it).first }

    /** Where an edit is in the revision on screen: the agent may have moved it there when it settled it. */
    fun timeOf(n: VideoNote): Pair<Double, Double?> {
        val moved = n.newStartSec
        return if (moved != null && n.resolvedRevisionId != null && n.resolvedRevisionId == revision?.id) moved to n.newEndSec
        else n.startSec to n.endSec
    }

    /**
     * Placed on another cut (an older revision's video), not the one on screen: drawn faded, not changed. An edit
     * of no particular video (an old one, without mediaId) belongs to every cut.
     */
    fun ghost(n: VideoNote): Boolean {
        val r = revision ?: return false
        return n.mediaId != null && n.mediaId != media?.id && n.resolvedRevisionId != r.id
    }

    /** Where its bar ends: its end, or for a sound the start and its file's length (5 s when unknown). */
    fun drawEnd(n: VideoNote): Double? {
        val (start, end) = timeOf(n)
        return if (n.kind == "audio") end ?: (start + (n.asset?.av?.durationSec ?: 5.0)) else end
    }

    /** The agent's scenes and subtitles of the revision on screen. */
    val edit: RevisionVideo get() = revision?.edit ?: RevisionVideo()

    val note: VideoNote? get() = notes.firstOrNull { it.id == selected }

    val now: Double get() = player.positionMs.value / 1000.0

    /** Whether [config.revId] was already resolved to a revision number. */
    private var revIdResolved = false

    suspend fun start() {
        val found = client.connectionFor(config.conn, config.project, config.server)
        if (found == null) {
            problem = tr("Нет подключения с этим проектом")
            return
        }
        conn = found
        load()
        // A change by the agent — an answer, a new version — shows by itself.
        scope.launch { client.live(found).collect { delay(300); load() } }
    }

    suspend fun load() {
        val c = conn ?: return
        client.variantForEditing(c, config.net).onSuccess { v ->
            val before = media?.id
            variant = v
            if (!revIdResolved && version == null && config.revId != null) {
                revIdResolved = true
                v.revisions.firstOrNull { it.id == config.revId }?.let { version = it.number }
            }
            problem = null
            val m = media
            if (m == null) problem = tr("В варианте нет видео")
            else if (m.id != before || url == null) client.mediaUrl(c, m.id).onSuccess { url = it }.onFailure { problem = it.message }
        }.onFailure { problem = it.message }
        client.videoNotes(c, config.net).onSuccess { list ->
            notes.clear()
            notes.addAll(list)
        }
    }

    /** A signed link lives for minutes: when the player fails, a fresh one is asked once. */
    private var refreshed = false

    fun playerFailed() {
        val c = conn ?: return
        val m = media ?: return
        if (refreshed) return
        refreshed = true
        scope.launch { client.mediaUrl(c, m.id).onSuccess { url = it } }
    }

    /** The canonical HTTPS link of what is on screen (falls back to `openpost://` only when no server is known). */
    fun link(): String {
        val c = conn ?: config.conn
        val server = client.serverOf(c) ?: config.server
        val tSec = now.takeIf { it.isFinite() && it >= 0.0 }?.let { kotlin.math.round(it * 10.0) / 10.0 }
        if (!server.isNullOrBlank()) {
            return WebLinks.url(
                server,
                WebTarget.VideoEdits(
                    server = server,
                    projectId = config.project,
                    publicationId = config.pub,
                    variantId = config.net,
                    revisionId = revision?.id ?: config.revId,
                    t = tSec,
                    noteId = selected,
                ),
            )
        }
        return OpLinks.edits(config.copy(conn = c, v = version, revId = revision?.id ?: config.revId, t = tSec, note = selected, view = view))
    }

    /** A picked file for an «image» or «audio» edit: uploaded, then named in the draft. */
    fun attach(name: String, mimeType: String, bytes: ByteArray) {
        val c = conn ?: return
        scope.launch {
            client.uploadMedia(c, config.project, name, mimeType, bytes)
                .onSuccess { draft = draft?.copy(assetMediaId = it.id, assetName = it.name) }
                .onFailure { toasts.error(it) }
        }
    }

    fun showVersion(number: Int?) {
        version = number
        url = null
        view = null
        selected = null
        scope.launch { load() }
    }

    fun select(id: String?) {
        selected = id
        view = null
        notes.firstOrNull { it.id == id }?.let { player.pause(); player.seekTo((timeOf(it).first * 1000).toLong()) }
    }

    /** The previous or next edit from the playhead. */
    fun step(forward: Boolean) {
        val at = now
        val to = if (forward) shown.firstOrNull { it.startSec > at + 0.2 } else shown.lastOrNull { it.startSec < at - 0.2 }
        if (to != null) select(to.id)
    }

    fun begin(kind: String = "comment") {
        player.pause()
        selected = null
        draft = Draft(kind, round(now), null)
        view = "new"
    }

    /** «Отрезок»: the first press marks where it begins, the second where it ends and opens the edit. */
    fun markRange() {
        val from = rangeFrom
        if (from == null) {
            rangeFrom = round(now)
            toasts.show(tr("Начало отрезка"), tr("Перейдите к концу и нажмите «Отрезок» ещё раз"))
            return
        }
        rangeFrom = null
        val to = round(now)
        player.pause()
        selected = null
        draft = Draft("comment", minOf(from, to), maxOf(from, to).takeIf { it - minOf(from, to) >= 0.1 })
        view = "new"
    }

    fun beginArea() {
        player.pause()
        if (draft == null) draft = Draft("comment", round(now), null)
        view = "area"
    }

    fun edit(n: VideoNote) {
        draft = Draft(n.kind, n.startSec, n.endSec, n.text.orEmpty(), n.area(), n.chunk?.id, id = n.id, shared = n.shared)
        view = "new"
    }

    fun cancelDraft() {
        draft = null
        view = null
    }

    private fun input(d: Draft): JsonObject {
        val props = buildList<Pair<String, Any?>> {
            d.area?.let {
                add("x" to it.x)
                add("y" to it.y)
                if (it.w >= 1f && it.h >= 1f) {
                    add("w" to it.w)
                    add("h" to it.h)
                }
            }
            d.chunkId?.let { add("chunkId" to it) }
        }
        return vars(
            *listOfNotNull(
                "kind" to d.kind,
                "startSec" to d.start,
                "endSec" to d.end,
                "text" to d.text.trim(),
                "shared" to d.shared,
                "props" to vars(*props.toTypedArray()),
                media?.id?.let { "mediaId" to it },
                d.assetMediaId?.let { "assetMediaId" to it },
            ).toTypedArray(),
        )
    }

    /** Runs a change, reloads, and keeps how to take it back. */
    private fun act(done: String, block: suspend (conn: String) -> (suspend () -> Unit)?) {
        val c = conn ?: return
        if (busy) return
        busy = true
        scope.launch {
            runCatching { block(c) }
                .onSuccess { back ->
                    if (back != null) undo += back
                    load()
                    toasts.show(done)
                }
                .onFailure { toasts.error(it) }
            busy = false
        }
    }

    fun save() {
        val d = draft ?: return
        val before = d.id?.let { id -> notes.firstOrNull { it.id == id } }
        act(if (d.id == null) tr("Правка добавлена") else tr("Правка изменена")) { c ->
            val saved = if (d.id == null) client.addVideoNote(c, config.net, input(d)).getOrThrow()
            else client.updateVideoNote(c, d.id, input(d)).getOrThrow()
            draft = null
            view = null
            selected = saved.id
            if (before == null) suspend { client.deleteVideoNote(c, saved.id).getOrThrow() }
            else suspend { client.updateVideoNote(c, before.id, input(draftOf(before))).getOrThrow(); Unit }
        }
    }

    private fun draftOf(n: VideoNote) = Draft(n.kind, n.startSec, n.endSec, n.text.orEmpty(), n.area(), n.chunk?.id, id = n.id, shared = n.shared)

    /** Moves or stretches an edit on the timeline. */
    fun retime(n: VideoNote, start: Double, end: Double?) {
        val from = round(start.coerceIn(0.0, duration))
        val to = end?.let { round(it.coerceIn(from + 0.1, maxOf(duration, from + 0.1))) }
        if (from == n.startSec && to == n.endSec) return
        act(tr("Время правки изменено")) { c ->
            client.updateVideoNote(c, n.id, input(draftOf(n).copy(start = from, end = to))).getOrThrow()
            suspend { client.updateVideoNote(c, n.id, input(draftOf(n))).getOrThrow(); Unit }
        }
    }

    fun delete(n: VideoNote) {
        act(tr("Правка удалена")) { c ->
            client.deleteVideoNote(c, n.id).getOrThrow()
            selected = null
            suspend { client.addVideoNote(c, config.net, input(draftOf(n))).getOrThrow(); Unit }
        }
    }

    fun resolve(n: VideoNote, done: Boolean) {
        act(if (done) tr("Отмечено решённой") else tr("Открыта снова")) { c ->
            if (done) client.resolveVideoNote(c, n.id, "done").getOrThrow() else client.reopenVideoNote(c, n.id).getOrThrow()
            null
        }
    }

    fun reply(n: VideoNote, text: String) {
        act(tr("Ответ отправлен")) { c ->
            client.replyVideoNote(c, n.id, text).getOrThrow()
            null
        }
    }

    fun undoLast() {
        val last = undo.removeLastOrNull() ?: return
        act(tr("Отменено")) {
            last()
            null
        }
    }

    /** «Отправить агенту»: the variant goes back with its open edits. */
    fun send(comment: String) {
        act(tr("Отправлено агенту")) { c ->
            client.requestChanges(c, config.net, comment.trim()).getOrThrow()
            view = null
            undo.clear()
            null
        }
    }

    private fun round(sec: Double): Double = kotlin.math.round(sec * 10) / 10.0
}
