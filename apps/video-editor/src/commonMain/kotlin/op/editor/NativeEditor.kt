package op.editor

/*
 * The video editor for a screen drawn outside Compose — the UIKit one of iosApp (Swift). The logic stays
 * [EditorState]; this file is what Swift sees of it: one plain snapshot of everything the screen draws, given
 * again on every change, and plain calls back. Only Strings, Doubles, Ints, Booleans and Lists cross, so the
 * Objective-C header Swift reads stays simple. A missing number is NaN, not null (no KotlinDouble in Swift).
 *
 * Android, the web and the desktop tests keep EditorScreen (Compose).
 */

/** One edit as the screen shows it. Times in seconds; [endSec] NaN — a moment, not a span. */
public data class NativeNote(
    val id: String,
    val startSec: Double,
    val endSec: Double,
    /** comment | text | image | audio | chunk */
    val kind: String,
    val kindName: String,
    /** open | done | declined */
    val status: String,
    val statusName: String,
    /** The colour of its status, 0xAARRGGBB. */
    val argb: Long,
    /** «00:12–00:15» */
    val span: String,
    /** The words to show: the chunk's name and the text, or the kind's name. */
    val title: String,
    val reply: String?,
    val thread: List<NativeMessage>,
    val hasArea: Boolean,
    /** The area in percent of the frame, by its centre; w and h 0 — a point. */
    val x: Double,
    val y: Double,
    val w: Double,
    val h: Double,
    val canChange: Boolean,
    val canResolve: Boolean,
    val canDelete: Boolean,
    /** The colour of its kind, 0xAARRGGBB, as the site's timeline: comment violet, text sky, image emerald, audio orange, chunk pink. */
    val kindArgb: Long,
    /** Placed on another cut of the video (an older revision): drawn faded and not editable. */
    val ghost: Boolean,
    /** Where its bar ends on the timeline: [endSec], or for a sound the start + its file's length; NaN — a point. */
    val drawEndSec: Double,
    /** The picture or sound file of an «image» / «audio» edit: a path for [NativeEditorRegistry.loadImage], or null. */
    val assetUrl: String?,
    val assetName: String?,
)

/** A piece of the video from the agent's edit data: a scene (with its label) or a subtitle (with its text). */
public data class NativeSpan(val startSec: Double, val endSec: Double, val text: String)

/** The sprite of frames of the video: [count] tiles of [tileW]×[tileH] in [cols]×[rows], one every [intervalSec]. */
public data class NativeStoryboard(
    /** A path for [NativeEditorRegistry.loadImage] (it needs the connection's token). */
    val url: String,
    val intervalSec: Double,
    val count: Int,
    val cols: Int,
    val rows: Int,
    val tileW: Int,
    val tileH: Int,
)

public data class NativeMessage(val who: String, val whenText: String, val text: String)

public data class NativeVersion(val number: Int, val label: String, val current: Boolean, val latest: Boolean)

public data class NativeChunk(val id: String, val name: String)

/** The edit being written. [endSec] NaN — a moment. */
public data class NativeDraft(
    val kind: String,
    val startSec: Double,
    val endSec: Double,
    val text: String,
    val hasArea: Boolean,
    val x: Double,
    val y: Double,
    val w: Double,
    val h: Double,
    val chunkId: String?,
    val assetName: String?,
    /** True when an existing edit is being changed: the button says «Сохранить», not «Добавить». */
    val existing: Boolean,
    /** Everything it needs is there: words, a chunk or a file, by its kind. */
    val ready: Boolean,
    val placeholder: String,
)

/** Everything the screen draws, at one moment. */
public data class NativeEditorSnapshot(
    val title: String,
    /** «Версия 3», or null before the variant has loaded. */
    val versionLabel: String?,
    /** What went wrong, to show over the frame, or null. */
    val problem: String?,
    /** The signed link of the video, or null while there is none. */
    val videoUrl: String?,
    /** Where the player should start once it has the video (from the link's `t=` or the restored state). */
    val positionSec: Double,
    val durationSec: Double,
    val playing: Boolean,
    /** The picture's size from the server, 0 when unknown: the frame is fitted by it. */
    val videoWidth: Int,
    val videoHeight: Int,
    /** new | list | thread | send | versions | area | range | move | full, or null. */
    val view: String?,
    val selectedId: String?,
    val editable: Boolean,
    /** Why nothing can be changed, or null when it can. */
    val readonlyText: String?,
    val canUndo: Boolean,
    val busy: Boolean,
    val canSend: Boolean,
    /** «Отрезок» was pressed once and waits for the end: the button says «Конец». */
    val rangeStarted: Boolean,
    /** Where the pressed «Отрезок» began, in seconds; NaN when it was not pressed. */
    val rangeFromSec: Double,
    /**
     * The edits of the video, in the order of time, open and settled — also those placed on other revisions
     * ([NativeNote.ghost]), as the site shows them. Times are where the edit is in the revision on screen.
     */
    val notes: List<NativeNote>,
    /** Timeline tracks, as on the site: frames, the agent's scenes and subtitles, the sound. Empty / null — no track. */
    val storyboard: NativeStoryboard?,
    val scenes: List<NativeSpan>,
    val subtitles: List<NativeSpan>,
    /** Peaks of the sound, one every [waveformBucketSec], 0..1. */
    val waveformPeaks: FloatArray,
    val waveformBucketSec: Double,
    val openCount: Int,
    val draft: NativeDraft?,
    val versions: List<NativeVersion>,
    /** The project's chunks, for an edit of kind «chunk»; loaded when such a draft is open. */
    val chunks: List<NativeChunk>,
    /** Toasts to show now, newest last; each lives by itself and leaves the list. */
    val toasts: List<NativeToast>,
    /** ru | en */
    val lang: String,
)

public data class NativeToast(val id: Int, val title: String, val detail: String?, val danger: Boolean)

/** The video player of the native screen (AVPlayer in Swift): what the editor asks of it. */
public interface NativePlayer {
    public fun play()
    public fun pause()
    public fun seekTo(ms: Long)
}

/**
 * What Swift holds. It is given to the screen's factory with the instance and lives as long as it.
 * All calls on the main thread.
 */
public interface NativeEditor {
    /** Called at once with the current snapshot and again on every change, until [stop]. */
    public fun observe(onChange: (NativeEditorSnapshot) -> Unit)
    public fun stop()

    /** The words of the app's language for [ru] (the Russian text is the key, as in `tr`). */
    public fun tr(ru: String): String

    // The player reports and is driven.
    public fun attachPlayer(player: NativePlayer?)
    /** Ten times a second or on change: where it is, how long, whether it plays, an error. NaN — unknown. */
    public fun playerReport(positionSec: Double, durationSec: Double, playing: Boolean, error: String?)
    public fun togglePlay()
    public fun seek(sec: Double)

    // What the buttons do — the same as on Android.
    public fun close()
    /** The forwardable link of what is on screen; Swift copies it and says so. */
    public fun shareLink(): String
    public fun setView(view: String?)
    public fun select(id: String?)
    public fun step(forward: Boolean)
    public fun begin(kind: String)
    public fun markRange()
    public fun beginArea()
    /** A tap or a drag on the frame in the «area» view, in percent of the frame by its centre. */
    public fun setArea(x: Double, y: Double, w: Double, h: Double)
    public fun edit(id: String)
    public fun cancelDraft()
    public fun setDraftKind(kind: String)
    public fun setDraftText(text: String)
    public fun setDraftChunk(id: String)
    public fun draftEndHere()
    public fun draftMomentOnly()
    /** The bytes of a picked file for an «image» or «audio» edit; uploaded, then named in the draft. */
    public fun attachFile(name: String, mimeType: String, bytes: ByteArray)
    public fun save()
    public fun retime(id: String, startSec: Double, endSec: Double)
    public fun resolve(id: String, done: Boolean)
    public fun delete(id: String)
    public fun reply(id: String, text: String)
    public fun undo()
    public fun showVersion(number: Int)
    public fun send(comment: String)
}
