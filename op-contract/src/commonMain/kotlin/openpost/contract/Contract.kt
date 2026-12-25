package openpost.contract

import cx.m42.superizer.app.AppConfig
import cx.m42.superizer.app.AppConfigSpec
import cx.m42.superizer.app.AppId
import kotlinx.serialization.Serializable

/** The ids the apps of OpenPost are registered under. */
public object OpApps {
    public val OpenPost: AppId = AppId("openpost")
    public val VideoEditor: AppId = AppId("video-editor")
    public val PhotoEditor: AppId = AppId("photo-editor")
    public val Assistant: AppId = AppId("assistant")
}

/** `openpost://app/<id>/<path>?…` — the scheme the shell answers to. */
public const val OP_SCHEME: String = "openpost"

/**
 * What OpenPost opens on: [at] is a screen's path — `c/<conn>/p/<project>/pub/<pub>/<net>?view=…`,
 * the same paths the prototype's links used. Null: wherever the person was last.
 * Link: `openpost://app/openpost/open?at=<path, percent-encoded>`.
 */
@Serializable
public data class OpenPostConfig(val at: String? = null)

/**
 * The edits of one platform's video in one publication. `conn → project → pub → net (variant) → v (revision)`;
 * the moment, the chosen edit and the open panel ride along, so a forwarded link opens the same view.
 */
@Serializable
public data class VideoEditorConfig(
    val conn: String = "",
    val project: String = "",
    val pub: String = "",
    /** The variant (publication × platform) id. */
    val net: String = "",
    /** The revision number; null — the latest. */
    val v: Int? = null,
    /** The revision UUID from a web URL (`/revision/<uuid>`), resolved against `variant.revisions` once loaded. */
    val revId: String? = null,
    /** The moment, in seconds (fractional allowed, e.g. `12.5`). */
    val t: Double? = null,
    /** The chosen edit (video note id). */
    val note: String? = null,
    /** The open panel: new | list | thread | send | versions | area | range | move | full. */
    val view: String? = null,
    /** Server origin for multi-account resolution when [conn] is [OpLinks.UNRESOLVED]. */
    val server: String? = null,
    /** Opened by a link, so nothing in the app opened it: «Готово» leads to its publication. */
    val linked: Boolean = false,
)

/** Marks on a picture of a variant: the same chain, the picture's media id, the chosen mark, the open panel. */
@Serializable
public data class PhotoEditorConfig(
    val conn: String = "",
    val project: String = "",
    val pub: String = "",
    val net: String = "",
    val v: Int? = null,
    val media: String? = null,
    val mark: String? = null,
    val view: String? = null,
    /** Server origin for multi-account resolution when [conn] is [OpLinks.UNRESOLVED]. */
    val server: String? = null,
    val linked: Boolean = false,
)

/**
 * The assistant of one server: the same agent as the web's `/assistant`, over the device's connection [conn]
 * (empty: the first connection that is signed in) and, when a link names one, its conversation [c].
 * Link: `openpost://app/assistant/chat?conn=<id>&c=<conversation id>`.
 */
@Serializable
public data class AssistantConfig(
    val conn: String = "",
    val c: String? = null,
)

public object OpConfigs {
    public val openPost: AppConfigSpec<OpenPostConfig> = AppConfigSpec(OpenPostConfig.serializer(), OpenPostConfig())
    public val videoEditor: AppConfigSpec<VideoEditorConfig> = AppConfigSpec(VideoEditorConfig.serializer(), VideoEditorConfig())
    public val photoEditor: AppConfigSpec<PhotoEditorConfig> = AppConfigSpec(PhotoEditorConfig.serializer(), PhotoEditorConfig())
    public val assistant: AppConfigSpec<AssistantConfig> = AppConfigSpec(AssistantConfig.serializer(), AssistantConfig())

    public fun openPost(value: OpenPostConfig): AppConfig = openPost.encode(value)
    public fun videoEditor(value: VideoEditorConfig): AppConfig = videoEditor.encode(value)
    public fun photoEditor(value: PhotoEditorConfig): AppConfig = photoEditor.encode(value)
    public fun assistant(value: AssistantConfig): AppConfig = assistant.encode(value)
}

/**
 * The deep links. Superizer matches a link's path exactly, so the ids travel in the query:
 * `openpost://app/openpost/open?at=…`, `openpost://app/video-editor/edits?conn=…&project=…&pub=…&net=…&v=…&t=…&note=…&view=…`,
 * `openpost://app/photo-editor/marks?conn=…&project=…&pub=…&net=…&v=…&media=…&mark=…&view=…`,
 * `openpost://app/assistant/chat?conn=…&c=…`.
 */
public object OpLinks {
    /** The screen of a publication's variant, as OpenPost's own routes spell it (`OpenPostConfig.at`). */
    public fun pubPath(conn: String, project: String, pub: String, net: String): String =
        "c/$conn/p/$project/pub/$pub" + if (net.isEmpty()) "" else "/$net"

    public const val OPEN: String = "open"

    /**
     * A notification's door: `openpost://app/openpost/notice?server=…&user=…&project=…[&pub=…][&variant=…][&task=…]`.
     * The server sends it in a push; `conn` is this device's own name for a server and account, so the link names them
     * by the server's address and the person's id instead, and the app finds its connection. A link with `task` (an
     * agent's question, a failed or finished task, new feedback) opens the task, where it is answered; otherwise the
     * publication (approvals, published, not published).
     */
    public const val NOTICE: String = "notice"

    /** The `conn` a link not yet resolved carries in its path (`c/~/p/…`): no connection is called that. */
    public const val UNRESOLVED: String = "~"

    /** The route `notice` opens, as `OpenPostConfig.at`: the task or the publication, with who it is for in the query. */
    public fun noticeAt(q: Map<String, String>): String? {
        val project = q["project"]?.takeIf { it.isNotBlank() } ?: return null
        val who = query("server" to q["server"], "user" to q["user"])
        q["task"]?.takeIf { it.isNotBlank() }?.let { task -> return "c/$UNRESOLVED/p/${encode(project)}/tasks/${encode(task)}$who" }
        val pub = q["pub"]?.takeIf { it.isNotBlank() } ?: return null
        val variant = q["variant"]?.takeIf { it.isNotBlank() }
        return "c/$UNRESOLVED/p/${encode(project)}/pub/${encode(pub)}" + (variant?.let { "/${encode(it)}" } ?: "") + who
    }

    public const val EDITS: String = "edits"
    public const val MARKS: String = "marks"
    public const val CHAT: String = "chat"

    public fun openPostConfig(q: Map<String, String>): OpenPostConfig = OpenPostConfig(at = q["at"]?.takeIf { it.isNotBlank() })

    public fun videoEditorConfig(q: Map<String, String>): VideoEditorConfig = VideoEditorConfig(
        conn = q["conn"].orEmpty(), project = q["project"].orEmpty(), pub = q["pub"].orEmpty(), net = q["net"].orEmpty(),
        v = q["v"]?.toIntOrNull(), revId = q["revId"]?.takeIf { it.isNotBlank() },
        t = q["t"]?.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 },
        note = q["note"], view = q["view"], server = q["server"]?.takeIf { it.isNotBlank() }, linked = true,
    )

    public fun photoEditorConfig(q: Map<String, String>): PhotoEditorConfig = PhotoEditorConfig(
        conn = q["conn"].orEmpty(), project = q["project"].orEmpty(), pub = q["pub"].orEmpty(), net = q["net"].orEmpty(),
        v = q["v"]?.toIntOrNull(), media = q["media"], mark = q["mark"], view = q["view"],
        server = q["server"]?.takeIf { it.isNotBlank() }, linked = true,
    )

    public fun assistantConfig(q: Map<String, String>): AssistantConfig =
        AssistantConfig(conn = q["conn"].orEmpty(), c = q["c"]?.takeIf { it.isNotBlank() })

    public fun open(at: String): String = "$OP_SCHEME://app/${OpApps.OpenPost}/$OPEN" + query("at" to at)

    public fun edits(c: VideoEditorConfig): String = "$OP_SCHEME://app/${OpApps.VideoEditor}/$EDITS" + query(
        "conn" to c.conn, "project" to c.project, "pub" to c.pub, "net" to c.net,
        "v" to c.v, "revId" to c.revId, "t" to c.t?.let(WebLinks::formatTimeParam),
        "note" to c.note, "view" to c.view, "server" to c.server,
    )

    public fun marks(c: PhotoEditorConfig): String = "$OP_SCHEME://app/${OpApps.PhotoEditor}/$MARKS" + query(
        "conn" to c.conn, "project" to c.project, "pub" to c.pub, "net" to c.net,
        "v" to c.v, "media" to c.media, "mark" to c.mark, "view" to c.view, "server" to c.server,
    )

    public fun chat(c: AssistantConfig): String = "$OP_SCHEME://app/${OpApps.Assistant}/$CHAT" + query("conn" to c.conn, "c" to c.c)

    public fun query(vararg kv: Pair<String, Any?>): String =
        kv.filter { it.second != null && it.second != "" }
            .joinToString("&") { "${it.first}=${encode(it.second.toString())}" }
            .let { if (it.isEmpty()) "" else "?$it" }

    /** Percent-encodes everything but the unreserved characters and `/`. */
    public fun encode(value: String): String = buildString {
        value.encodeToByteArray().forEach { b ->
            val c = b.toInt() and 0xff
            val ch = c.toChar()
            if (ch.isLetterOrDigit() && c < 128 || ch in "-._~/") append(ch) else append('%').append(HEX[c shr 4]).append(HEX[c and 15])
        }
    }

    private const val HEX = "0123456789ABCDEF"
}
