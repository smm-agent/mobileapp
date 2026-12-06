package op.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.toArgb
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import io.ktor.http.isSuccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import op.i18n.I18n
import op.i18n.tr
import op.media.PlayerEngine
import op.ui.kit.whenText
import openpost.data.Chunk
import openpost.data.Waveform
import openpost.data.chunks

/**
 * [NativeEditor] over the same [EditorState] the Compose screen drives: every button is the call EditorScreen
 * makes, and the snapshot is what EditorScreen reads. Changes come from Compose's snapshot state (the state,
 * the toasts), the player's flows and the app's language.
 */
internal class NativeEditorImpl(private val e: VideoEditorInstance) : NativeEditor {
    private val s = e.state
    private val job = SupervisorJob(e.runtime.scope.coroutineContext[Job])
    private val scope = CoroutineScope(e.runtime.scope.coroutineContext + job)
    private val listeners = mutableListOf<(NativeEditorSnapshot) -> Unit>()
    private var watching: Job? = null
    private var last: NativeEditorSnapshot? = null
    private var stopped = false

    /** The project's chunks, for a draft of kind «chunk»: loaded when such a draft opens, as DraftSheet does. */
    private var chunks by mutableStateOf<List<Chunk>>(emptyList())

    /**
     * State written outside a composition is seen by snapshotFlow only once the change is applied. With a
     * Compose window on screen its GlobalSnapshotManager does that; this one does it whether or not there is one.
     */
    private var applyPending = false
    private val writes = Snapshot.registerGlobalWriteObserver {
        if (!applyPending) {
            applyPending = true
            scope.launch {
                applyPending = false
                Snapshot.sendApplyNotifications()
            }
        }
    }

    init {
        setLang(e.runtime.locale.langTag.value)
        scope.launch { s.start() }
        // A signed link lives for minutes: a failed player asks for a fresh one, as EditorScreen does.
        scope.launch { s.player.error.collect { if (it != null) s.playerFailed() } }
        scope.launch {
            snapshotFlow { s.draft?.kind == "chunk" }.filter { it }.collect {
                val c = s.conn ?: return@collect
                s.client.chunks(c, s.config.project).onSuccess { list -> chunks = list.filter { it.isActive } }
            }
        }
    }

    private fun setLang(tag: String) {
        I18n.lang = if (tag.startsWith("en")) "en" else "ru"
    }

    override fun observe(onChange: (NativeEditorSnapshot) -> Unit) {
        if (stopped) return
        listeners += onChange
        onChange(build().also { last = it })
        if (watching != null) return
        val ticks = merge(
            s.player.positionMs, s.player.durationMs, s.player.playing,
            e.runtime.locale.langTag.onEach { setLang(it) },
        ).map { }.onStart { emit(Unit) }
        watching = scope.launch {
            // snapshotFlow follows what build() reads of the snapshot state; the rest comes as ticks.
            combine(snapshotFlow { build() }, ticks) { _, _ -> build() }
                .collect { snap ->
                    if (snap == last) return@collect
                    last = snap
                    listeners.toList().forEach { it(snap) }
                }
        }
    }

    override fun stop() {
        if (stopped) return
        stopped = true
        listeners.clear()
        if (attached != null) attachPlayer(null)
        writes.dispose()
        job.cancel()
    }

    override fun tr(ru: String): String = op.i18n.tr(ru)

    // ── the player ──

    private var attached: NativePlayer? = null

    override fun attachPlayer(player: NativePlayer?) {
        attached = player
        s.player.attach(
            player?.let { p ->
                object : PlayerEngine {
                    override fun play() = p.play()
                    override fun pause() = p.pause()
                    override fun seekTo(ms: Long) = p.seekTo(ms)
                }
            },
        )
    }

    override fun playerReport(positionSec: Double, durationSec: Double, playing: Boolean, error: String?) {
        // Before the video is ready (no length yet) its position is not taken: it would undo the link's `t=`.
        s.player.report(
            positionMs = positionSec.takeUnless { it.isNaN() || durationSec.isNaN() }?.let { (it * 1000).toLong() },
            durationMs = durationSec.takeUnless { it.isNaN() }?.let { (it * 1000).toLong() },
            playing = playing,
            ready = error == null && !durationSec.isNaN(),
            error = error,
        )
    }

    override fun togglePlay() = s.player.toggle()

    override fun seek(sec: Double) = s.player.seekTo((sec * 1000).toLong())

    // ── the buttons ──

    override fun close() = e.done(s.conn ?: s.config.conn)

    override fun shareLink(): String = s.link()

    override fun setView(view: String?) {
        s.view = view
    }

    override fun select(id: String?) = s.select(id)

    override fun step(forward: Boolean) = s.step(forward)

    override fun begin(kind: String) = s.begin(kind)

    override fun markRange() = s.markRange()

    override fun beginArea() = s.beginArea()

    override fun setArea(x: Double, y: Double, w: Double, h: Double) {
        s.draft = s.draft?.copy(area = Area(x.toFloat(), y.toFloat(), w.toFloat(), h.toFloat()))
    }

    override fun edit(id: String) {
        s.notes.firstOrNull { it.id == id }?.let { s.edit(it) }
    }

    override fun cancelDraft() = s.cancelDraft()

    override fun setDraftKind(kind: String) {
        s.draft = s.draft?.copy(kind = kind)
    }

    override fun setDraftText(text: String) {
        s.draft = s.draft?.copy(text = text)
    }

    override fun setDraftChunk(id: String) {
        s.draft = s.draft?.copy(chunkId = id)
    }

    override fun draftEndHere() {
        val d = s.draft ?: return
        if (s.now > d.start + 0.1) s.draft = d.copy(end = kotlin.math.round(s.now * 10) / 10.0)
    }

    override fun draftMomentOnly() {
        s.draft = s.draft?.copy(end = null)
    }

    override fun attachFile(name: String, mimeType: String, bytes: ByteArray) = attachFile(name, mimeType, bytes.size.toLong()) { bytes }

    /** A picked file of [size] bytes: too big — said so, without reading it; else read by [bytes] and uploaded. */
    internal fun attachFile(name: String, mimeType: String, size: Long, bytes: () -> ByteArray) {
        if (size > MAX_FILE_BYTES) s.toasts.show(tr("Файл слишком большой"), name, "danger")
        else s.attach(name, mimeType, bytes())
    }

    /** Where the screen's own work runs: it ends with [stop]. */
    internal val work: CoroutineScope get() = scope

    /**
     * The bytes of a picture of the server — a storyboard sprite, an edit's file — by its path, through the client
     * that adds the connection's token; null when it can't be had.
     */
    internal suspend fun picture(url: String): ByteArray? {
        val c = s.conn ?: return null
        return runCatching {
            val answer = s.client.pictureHttp.get(s.client.absolute(c, url))
            if (answer.status.isSuccess()) answer.readRawBytes() else null
        }.getOrNull()
    }

    override fun save() = s.save()

    override fun retime(id: String, startSec: Double, endSec: Double) {
        s.notes.firstOrNull { it.id == id }?.let { s.retime(it, startSec, endSec.takeUnless { end -> end.isNaN() }) }
    }

    override fun resolve(id: String, done: Boolean) {
        s.notes.firstOrNull { it.id == id }?.let { s.resolve(it, done) }
    }

    override fun delete(id: String) {
        s.notes.firstOrNull { it.id == id }?.let { s.delete(it) }
    }

    override fun reply(id: String, text: String) {
        if (text.isBlank()) return
        s.notes.firstOrNull { it.id == id }?.let { s.reply(it, text.trim()) }
    }

    override fun undo() = s.undoLast()

    /** The latest is shown as «no number», so a link to it stays a link to the latest. */
    override fun showVersion(number: Int) {
        val latest = s.variant?.revisions?.maxOfOrNull { it.number }
        s.showVersion(number.takeIf { it != latest })
    }

    override fun send(comment: String) = s.send(comment)

    // ── the snapshot ──

    /**
     * The peaks as one array per waveform: the snapshot is a data class, and an array is equal only to itself —
     * a new one on every build would make every snapshot new.
     */
    private var peaks: Pair<Waveform?, FloatArray> = null to FloatArray(0)

    private fun peaksOf(w: Waveform?): FloatArray {
        if (peaks.first !== w) peaks = w to (w?.peaks?.toFloatArray() ?: FloatArray(0))
        return peaks.second
    }

    internal fun build(): NativeEditorSnapshot {
        val variant = s.variant
        val revision = s.revision
        val av = s.media?.av
        val latestNumber = variant?.revisions?.maxOfOrNull { it.number }
        val edit = s.edit
        val waveform = s.media?.waveform
        return NativeEditorSnapshot(
            title = variant?.publication?.name ?: "",
            versionLabel = revision?.let { tr("Версия {0}", it.number) },
            problem = s.problem,
            videoUrl = s.url,
            positionSec = s.player.positionMs.value / 1000.0,
            durationSec = s.duration,
            playing = s.player.playing.value,
            videoWidth = av?.width ?: 0,
            videoHeight = av?.height ?: 0,
            view = s.view,
            selectedId = s.selected,
            editable = s.editable,
            readonlyText = if (!s.editable && variant != null) {
                if (!s.latest) tr("Прежняя версия — только просмотр") else tr("Вариант уже не на согласовании — только просмотр")
            } else null,
            canUndo = s.canUndo,
            busy = s.busy,
            canSend = s.open.isNotEmpty() && variant?.status == "pending_review",
            rangeStarted = s.rangeFrom != null,
            rangeFromSec = s.rangeFrom ?: Double.NaN,
            notes = s.timeline.map { n ->
                val a = n.area()
                val (start, end) = s.timeOf(n)
                val ghost = s.ghost(n)
                NativeNote(
                    id = n.id,
                    startSec = start,
                    endSec = end ?: Double.NaN,
                    kind = n.kind,
                    kindName = kindName(n.kind),
                    status = n.status,
                    statusName = statusName(n.status),
                    argb = noteColor(n.status).toArgb().toLong() and 0xFFFFFFFFL,
                    span = span(start, end),
                    title = listOfNotNull(n.chunk?.name?.takeIf { it.isNotBlank() }, n.text?.takeIf { it.isNotBlank() }).joinToString(": ").ifEmpty { kindName(n.kind) },
                    reply = n.reply,
                    thread = n.thread.map { m -> NativeMessage(if (m.actorType == "agent") tr("Агент") else tr("Человек"), whenText(m.at), m.text) },
                    hasArea = a != null,
                    x = a?.x?.toDouble() ?: 0.0,
                    y = a?.y?.toDouble() ?: 0.0,
                    w = a?.w?.toDouble() ?: 0.0,
                    h = a?.h?.toDouble() ?: 0.0,
                    canChange = s.editable && n.status == "open" && !ghost,
                    canResolve = s.editable,
                    // The server keeps an edit that already has an answer: it is history.
                    canDelete = s.editable && !ghost && n.reply == null && n.thread.isEmpty(),
                    kindArgb = kindArgb(n.kind),
                    ghost = ghost,
                    drawEndSec = s.drawEnd(n) ?: Double.NaN,
                    assetUrl = n.asset?.url?.takeIf { it.isNotBlank() },
                    assetName = n.asset?.name?.takeIf { it.isNotBlank() },
                )
            },
            storyboard = s.media?.av?.storyboard?.takeIf { it.count > 0 && it.url.isNotBlank() }?.let { b ->
                NativeStoryboard(b.url, b.intervalSec, b.count, b.cols, b.rows, b.tileW, b.tileH)
            },
            scenes = edit.scenes.map { NativeSpan(it.start, it.end, it.text) },
            subtitles = edit.subtitles.map { NativeSpan(it.start, it.end, it.text) },
            waveformPeaks = peaksOf(waveform),
            waveformBucketSec = waveform?.bucketSec ?: 0.0,
            openCount = s.open.size,
            draft = s.draft?.let { d ->
                NativeDraft(
                    kind = d.kind,
                    startSec = d.start,
                    endSec = d.end ?: Double.NaN,
                    text = d.text,
                    hasArea = d.area != null,
                    x = d.area?.x?.toDouble() ?: 0.0,
                    y = d.area?.y?.toDouble() ?: 0.0,
                    w = d.area?.w?.toDouble() ?: 0.0,
                    h = d.area?.h?.toDouble() ?: 0.0,
                    chunkId = d.chunkId,
                    assetName = d.assetName,
                    existing = d.id != null,
                    ready = d.ready,
                    placeholder = d.placeholder,
                )
            },
            versions = variant?.revisions.orEmpty().sortedByDescending { it.number }.map { r ->
                NativeVersion(
                    number = r.number,
                    label = tr("Версия {0}", r.number) + " · " + (if (r.authorType == "agent") tr("Агент") else tr("Человек")) + " · " + whenText(r.createdAt),
                    current = r.number == revision?.number,
                    latest = r.number == latestNumber,
                )
            },
            chunks = if (s.draft?.kind == "chunk") chunks.map { NativeChunk(it.id, it.name) } else emptyList(),
            toasts = e.toasts.items.map { NativeToast(it.id, it.title, it.detail, it.tone == "danger") },
            lang = I18n.lang,
        )
    }
}
