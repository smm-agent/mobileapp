package openpost.contract

import kotlin.math.roundToLong

/**
 * A canonical OpenPost web URL parsed into a typed target.
 * Shared between `:op-contract`, `:composeApp`, `:apps:openpost`, `:apps:video-editor`,
 * `:apps:photo-editor`, and `:apps:assistant` without depending on any app module.
 */
public sealed interface WebTarget {
    public data class Projects(public val server: String) : WebTarget
    public data class Home(public val server: String, public val projectId: String) : WebTarget
    public data class Review(public val server: String, public val projectId: String) : WebTarget
    public data class Publication(
        public val server: String,
        public val projectId: String,
        public val publicationId: String,
        public val variantId: String? = null,
        public val accountId: String? = null,
        public val revisionId: String? = null,
        /** `null` or `"history"`. */
        public val view: String? = null,
    ) : WebTarget

    public data class VideoEdits(
        public val server: String,
        public val projectId: String,
        public val publicationId: String,
        public val variantId: String,
        public val revisionId: String? = null,
        public val t: Double? = null,
        public val noteId: String? = null,
    ) : WebTarget

    public data class ImageMarks(
        public val server: String,
        public val projectId: String,
        public val publicationId: String,
        public val variantId: String,
        public val imageId: String? = null,
        public val noteId: String? = null,
    ) : WebTarget

    public data class Tasks(
        public val server: String,
        public val projectId: String,
        /** `"list"` or `"board"`. */
        public val view: String = "list",
        /** Web status filter: `"claimed"`, `"pending"`, `"failed"`, etc. */
        public val status: String? = null,
    ) : WebTarget

    public data class Task(
        public val server: String,
        public val projectId: String,
        public val taskId: String,
    ) : WebTarget

    public data class TaskNew(public val server: String, public val projectId: String) : WebTarget
    public data class ContentBoard(public val server: String, public val projectId: String) : WebTarget
    public data class ContentCalendar(
        public val server: String,
        public val projectId: String,
        /** `"day"`, `"week"`, or `"month"`. */
        public val scale: String = "month",
        /** `YYYY-MM-DD`, if specified. */
        public val date: String? = null,
    ) : WebTarget

    public data class Published(
        public val server: String,
        public val projectId: String,
        public val variantId: String? = null,
    ) : WebTarget

    public data class Media(
        public val server: String,
        public val projectId: String,
        public val mediaId: String? = null,
    ) : WebTarget

    public data class Plans(
        public val server: String,
        public val projectId: String,
        public val planId: String? = null,
    ) : WebTarget

    public data class Accounts(
        public val server: String,
        public val projectId: String,
        public val accountId: String? = null,
    ) : WebTarget

    public data class Audiences(public val server: String, public val projectId: String) : WebTarget
    public data class PostTypes(
        public val server: String,
        public val projectId: String,
        public val postTypeId: String? = null,
    ) : WebTarget

    public data class Topics(
        public val server: String,
        public val projectId: String,
        public val topicId: String? = null,
    ) : WebTarget

    public data class Chunks(
        public val server: String,
        public val projectId: String,
        public val chunkId: String? = null,
    ) : WebTarget

    public data class Settings(public val server: String, public val projectId: String) : WebTarget
    public data class Notifications(
        public val server: String,
        public val projectId: String,
        public val all: Boolean = false,
    ) : WebTarget

    public data class Agents(public val server: String) : WebTarget
    public data class Profile(public val server: String) : WebTarget
    public data class Assistant(public val server: String, public val conversationId: String? = null) : WebTarget

    /** A web-only or legacy link (e.g. `/notes`, `/consult`, `/publication/new`, numeric `/project/12/...`). */
    public data class WebOnly(public val url: String) : WebTarget
}

/** The app and config that a [WebTarget] launches inside Superizer. */
public sealed interface AppJump {
    public data class OpenPost(public val config: OpenPostConfig) : AppJump
    public data class VideoEditor(public val config: VideoEditorConfig) : AppJump
    public data class PhotoEditor(public val config: PhotoEditorConfig) : AppJump
    public data class Assistant(public val config: AssistantConfig) : AppJump
}

/** Normalized origin (`https://host[:port]`) of [WebTarget], or null for [WebTarget.WebOnly]. */
public val WebTarget.serverOrNull: String?
    get() = when (this) {
        is WebTarget.Projects -> server
        is WebTarget.Home -> server
        is WebTarget.Review -> server
        is WebTarget.Publication -> server
        is WebTarget.VideoEdits -> server
        is WebTarget.ImageMarks -> server
        is WebTarget.Tasks -> server
        is WebTarget.Task -> server
        is WebTarget.TaskNew -> server
        is WebTarget.ContentBoard -> server
        is WebTarget.ContentCalendar -> server
        is WebTarget.Published -> server
        is WebTarget.Media -> server
        is WebTarget.Plans -> server
        is WebTarget.Accounts -> server
        is WebTarget.Audiences -> server
        is WebTarget.PostTypes -> server
        is WebTarget.Topics -> server
        is WebTarget.Chunks -> server
        is WebTarget.Settings -> server
        is WebTarget.Notifications -> server
        is WebTarget.Agents -> server
        is WebTarget.Profile -> server
        is WebTarget.Assistant -> server
        is WebTarget.WebOnly -> null
    }?.takeIf { it.isNotEmpty() }

/** Project UUID of [WebTarget], if the target is inside a project. */
public val WebTarget.projectIdOrNull: String?
    get() = when (this) {
        is WebTarget.Home -> projectId
        is WebTarget.Review -> projectId
        is WebTarget.Publication -> projectId
        is WebTarget.VideoEdits -> projectId
        is WebTarget.ImageMarks -> projectId
        is WebTarget.Tasks -> projectId
        is WebTarget.Task -> projectId
        is WebTarget.TaskNew -> projectId
        is WebTarget.ContentBoard -> projectId
        is WebTarget.ContentCalendar -> projectId
        is WebTarget.Published -> projectId
        is WebTarget.Media -> projectId
        is WebTarget.Plans -> projectId
        is WebTarget.Accounts -> projectId
        is WebTarget.Audiences -> projectId
        is WebTarget.PostTypes -> projectId
        is WebTarget.Topics -> projectId
        is WebTarget.Chunks -> projectId
        is WebTarget.Settings -> projectId
        is WebTarget.Notifications -> projectId
        else -> null
    }

/**
 * Bidirectional mapping between OpenPost's canonical HTTPS URLs (`web/src/v2/url.ts`, `routes.ts`)
 * and [WebTarget] / [AppJump] configs.
 */
public object WebLinks {
    private val UUID_RE = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$", RegexOption.IGNORE_CASE)
    private val MODEL_ID_RE = Regex("^[0-9a-f-]+$", RegexOption.IGNORE_CASE)
    private val DATE_RE = Regex("^\\d{4}-\\d{2}-\\d{2}$")

    private val URL_MODELS = listOf(
        "publication", "account", "variant", "revision", "note",
        "topic", "chunk", "media-file", "content-plan",
    )
    private val URL_MODEL_SET = URL_MODELS.toSet()

    private val WEB_ONLY_PREFIXES = listOf(
        "/login", "/auth/", "/admin", "/profile/app",
        "/api/", "/graphql", "/mcp", "/chatgpt/",
        "/agent/", "/media/", "/oauth/", "/.well-known/",
        "/openpost-assets/", "/p/", "/v2/kit",
    )

    public fun isUuid(value: String?): Boolean = value != null && UUID_RE.matches(value)

    /** Extract normalized origin (`scheme://host[:port]`, lowercased scheme & host, no trailing slash). */
    public fun originOf(url: String): String? {
        val trimmed = url.trim()
        val schemeEnd = trimmed.indexOf("://")
        if (schemeEnd <= 0) return null
        val scheme = trimmed.substring(0, schemeEnd).lowercase()
        if (scheme != "http" && scheme != "https") return null
        val afterScheme = trimmed.substring(schemeEnd + 3)
        if (afterScheme.isEmpty()) return null
        val authorityEnd = afterScheme.indexOfFirst { it == '/' || it == '?' || it == '#' }
            .let { if (it < 0) afterScheme.length else it }
        val authority = afterScheme.substring(0, authorityEnd).lowercase()
        if (authority.isEmpty() || authority.contains('@')) return null
        return "$scheme://$authority"
    }

    /** Formats a video timestamp for `?t=` (`12` for whole seconds, `12.5` for fractional). */
    public fun formatTimeParam(seconds: Double): String? {
        if (!seconds.isFinite() || seconds < 0.0) return null
        val tenths = (seconds * 10.0).roundToLong()
        val whole = tenths / 10L
        val frac = tenths % 10L
        return if (frac == 0L) whole.toString() else "$whole.$frac"
    }

    /**
     * Parses an absolute `http(s)://...` URL or relative `/...` path into a [WebTarget].
     * - Returns `null` for non-http(s) schemes (`openpost://`, `javascript:`, `//host/...`, bare strings).
     * - Returns [WebTarget.WebOnly] for web-only routes and legacy numeric `/project/12/...` URLs.
     */
    public fun parse(url: String, defaultServer: String? = null): WebTarget? {
        val raw = url.trim()
        if (raw.isEmpty()) return null
        val isAbsolute = raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)
        val server: String
        val pathAndQuery: String
        if (isAbsolute) {
            val origin = originOf(raw) ?: return null
            server = origin
            val schemeEnd = raw.indexOf("://")
            val afterScheme = raw.substring(schemeEnd + 3)
            val restIdx = afterScheme.indexOfFirst { it == '/' || it == '?' || it == '#' }
            pathAndQuery = if (restIdx < 0) "/" else afterScheme.substring(restIdx)
        } else {
            if (!raw.startsWith("/") || raw.startsWith("//")) return null
            server = defaultServer?.let(::originOf).orEmpty()
            pathAndQuery = raw
        }

        val withoutHash = pathAndQuery.substringBefore('#')
        val pathname = withoutHash.substringBefore('?').ifEmpty { "/" }
        val query = parseQuery(withoutHash.substringAfter('?', ""))
        val fullUrl = if (isAbsolute) raw else if (server.isNotEmpty()) server + raw else raw

        if (isWebOnlyPath(pathname)) return WebTarget.WebOnly(fullUrl)

        val parts = pathname.split('/').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return WebTarget.Projects(server)

        return when (parts[0]) {
            "agents" -> if (parts.size == 1) WebTarget.Agents(server) else WebTarget.WebOnly(fullUrl)
            "profile" -> if (parts.size == 1) WebTarget.Profile(server) else WebTarget.WebOnly(fullUrl)
            "assistant" -> if (parts.size == 1) WebTarget.Assistant(server, query["c"]?.takeIf { it.isNotBlank() }) else WebTarget.WebOnly(fullUrl)
            "project" -> parseProjectPath(server, parts, query, fullUrl)
            else -> WebTarget.WebOnly(fullUrl)
        }
    }

    private fun isWebOnlyPath(pathname: String): Boolean =
        WEB_ONLY_PREFIXES.any { prefix ->
            if (prefix.endsWith('/')) pathname.startsWith(prefix)
            else pathname == prefix || pathname.startsWith("$prefix/")
        }

    private fun parseProjectPath(
        server: String,
        parts: List<String>,
        query: Map<String, String>,
        fullUrl: String,
    ): WebTarget {
        val rawPid = parts.getOrNull(1) ?: return WebTarget.WebOnly(fullUrl)
        // Legacy numeric `/project/12/...` or invalid ids go to the browser so legacyLinks.ts can 302 them.
        if (!isUuid(rawPid)) return WebTarget.WebOnly(fullUrl)
        val pid = rawPid.lowercase()

        val parsed = parseModelPath(parts)
        val models = parsed.models
        val tail = parsed.tail
        val screen = parsed.head.getOrNull(2) ?: if (models.containsKey("publication")) "publication" else null
        val sub = parsed.head.getOrNull(3)

        if (screen == null && models.isEmpty()) return WebTarget.Home(server, pid)

        return when (screen) {
            "review" -> {
                val pubId = uuidOrNull(models["publication"])
                if (pubId != null) {
                    parsePublicationTarget(server, pid, pubId, models, tail, query, fullUrl)
                } else if (parts.size == 3) {
                    WebTarget.Review(server, pid)
                } else {
                    WebTarget.WebOnly(fullUrl)
                }
            }
            "publication" -> {
                if (sub == "new") return WebTarget.WebOnly(fullUrl)
                val pubId = uuidOrNull(models["publication"]) ?: return WebTarget.WebOnly(fullUrl)
                parsePublicationTarget(server, pid, pubId, models, tail, query, fullUrl)
            }
            "tasks" -> when (sub) {
                "new" -> WebTarget.TaskNew(server, pid)
                null -> WebTarget.Tasks(
                    server = server,
                    projectId = pid,
                    view = if (query["view"] == "board") "board" else "list",
                    status = query["status"]?.takeIf { it.isNotBlank() },
                )
                else -> WebTarget.WebOnly(fullUrl)
            }
            "task" -> {
                val taskId = uuidOrNull(sub) ?: return WebTarget.WebOnly(fullUrl)
                WebTarget.Task(server, pid, taskId)
            }
            "content" -> when (sub) {
                null, "board" -> WebTarget.ContentBoard(server, pid)
                "day", "week", "month" -> WebTarget.ContentCalendar(
                    server = server,
                    projectId = pid,
                    scale = sub,
                    date = query["date"]?.takeIf { DATE_RE.matches(it) },
                )
                else -> WebTarget.WebOnly(fullUrl)
            }
            "published" -> {
                val variantId = uuidOrNull(models["variant"]) ?: uuidOrNull(query["variant"])
                WebTarget.Published(server, pid, variantId)
            }
            "media" -> WebTarget.Media(server, pid, uuidOrNull(models["media-file"]))
            "plans" -> WebTarget.Plans(server, pid, uuidOrNull(models["content-plan"]))
            "accounts" -> when (query["section"]) {
                "audiences" -> WebTarget.Audiences(server, pid)
                "post-types" -> WebTarget.PostTypes(server, pid, uuidOrNull(query["id"]))
                else -> WebTarget.Accounts(server, pid, uuidOrNull(models["account"]))
            }
            "topics" -> WebTarget.Topics(server, pid, uuidOrNull(models["topic"]))
            "chunks" -> WebTarget.Chunks(server, pid, uuidOrNull(models["chunk"]))
            "settings" -> WebTarget.Settings(server, pid)
            "notifications" -> WebTarget.Notifications(server, pid, all = query["all"] == "1")
            "notes", "consult" -> WebTarget.WebOnly(fullUrl)
            else -> WebTarget.WebOnly(fullUrl)
        }
    }

    private fun parsePublicationTarget(
        server: String,
        projectId: String,
        publicationId: String,
        models: Map<String, String>,
        tail: List<String>,
        query: Map<String, String>,
        fullUrl: String,
    ): WebTarget {
        val variantId = uuidOrNull(models["variant"]) ?: uuidOrNull(query["variant"])
        val accountId = uuidOrNull(models["account"])
        val revisionId = uuidOrNull(models["revision"]) ?: uuidOrNull(query["revision"])
        val noteId = uuidOrNull(models["note"]) ?: uuidOrNull(query["note"])
        val imageId = uuidOrNull(query["image"])
        val tab = query["tab"]
        val isVideo = query["video"] == "1" || tab == "video"
        val isImages = tab == "images"
        val isHistory = "history" in tail || tab == "history"
        val t = query["t"]?.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }

        return when {
            isVideo && variantId != null -> WebTarget.VideoEdits(
                server = server,
                projectId = projectId,
                publicationId = publicationId,
                variantId = variantId,
                revisionId = revisionId,
                t = t,
                noteId = noteId,
            )
            isImages && variantId != null -> WebTarget.ImageMarks(
                server = server,
                projectId = projectId,
                publicationId = publicationId,
                variantId = variantId,
                imageId = imageId,
                noteId = noteId,
            )
            isHistory -> WebTarget.Publication(
                server = server,
                projectId = projectId,
                publicationId = publicationId,
                variantId = variantId,
                accountId = accountId,
                revisionId = revisionId,
                view = "history",
            )
            tail.isEmpty() -> WebTarget.Publication(
                server = server,
                projectId = projectId,
                publicationId = publicationId,
                variantId = variantId,
                accountId = accountId,
                revisionId = revisionId,
                view = null,
            )
            else -> WebTarget.WebOnly(fullUrl)
        }
    }

    private class ParsedModelPath(
        val head: List<String>,
        val models: Map<String, String>,
        val tail: List<String>,
    )

    /** Mirrors `parsePath` from `layers/app-openpost-web/web/src/v2/url.ts`. */
    private fun parseModelPath(parts: List<String>): ParsedModelPath {
        val head = mutableListOf<String>()
        val tail = mutableListOf<String>()
        val models = linkedMapOf<String, String>()
        var i = if (parts.firstOrNull() == "project" && parts.size >= 2) {
            head.add(parts[0])
            head.add(parts[1])
            2
        } else {
            0
        }
        var seen = false
        while (i < parts.size) {
            val part = parts[i]
            val next = parts.getOrNull(i + 1)
            if (part in URL_MODEL_SET && next != null && MODEL_ID_RE.matches(next)) {
                models[part] = next
                seen = true
                i += 2
            } else {
                if (seen) tail.add(part) else head.add(part)
                i += 1
            }
        }
        return ParsedModelPath(head, models, tail)
    }

    /** Generates the canonical HTTPS URL for [target] on [server]. */
    public fun url(server: String, target: WebTarget): String {
        if (target is WebTarget.WebOnly) return target.url
        val base = originOf(server) ?: server.trim().trimEnd('/')
        val path = path(target)
        return base + path
    }

    /** Generates the canonical path + query string (starting with `/`) for [target]. */
    public fun path(target: WebTarget): String = when (target) {
        is WebTarget.Projects -> "/"
        is WebTarget.Home -> "/project/${target.projectId}"
        is WebTarget.Review -> "/project/${target.projectId}/review"
        is WebTarget.Publication -> {
            val segs = buildList {
                add("project"); add(target.projectId)
                add("publication"); add(target.publicationId)
                target.accountId?.takeIf { it.isNotBlank() }?.let { add("account"); add(it) }
                target.variantId?.takeIf { it.isNotBlank() }?.let { add("variant"); add(it) }
                target.revisionId?.takeIf { it.isNotBlank() }?.let { add("revision"); add(it) }
                if (target.view == "history") add("history")
            }
            "/" + segs.joinToString("/")
        }
        is WebTarget.VideoEdits -> {
            val segs = buildList {
                add("project"); add(target.projectId)
                add("publication"); add(target.publicationId)
                add("variant"); add(target.variantId)
                target.revisionId?.takeIf { it.isNotBlank() }?.let { add("revision"); add(it) }
                target.noteId?.takeIf { it.isNotBlank() }?.let { add("note"); add(it) }
            }
            "/" + segs.joinToString("/") + query(
                "video" to "1",
                "t" to target.t?.let(::formatTimeParam),
            )
        }
        is WebTarget.ImageMarks -> {
            val segs = buildList {
                add("project"); add(target.projectId)
                add("publication"); add(target.publicationId)
                add("variant"); add(target.variantId)
                target.noteId?.takeIf { it.isNotBlank() }?.let { add("note"); add(it) }
            }
            "/" + segs.joinToString("/") + query(
                "tab" to "images",
                "image" to target.imageId?.takeIf { it.isNotBlank() },
            )
        }
        is WebTarget.Tasks -> "/project/${target.projectId}/tasks" + query(
            "view" to target.view.takeIf { it == "board" },
            "status" to target.status?.takeIf { it.isNotBlank() },
        )
        is WebTarget.Task -> "/project/${target.projectId}/task/${target.taskId}"
        is WebTarget.TaskNew -> "/project/${target.projectId}/tasks/new"
        is WebTarget.ContentBoard -> "/project/${target.projectId}/content/board"
        is WebTarget.ContentCalendar -> {
            val scale = target.scale.takeIf { it in setOf("day", "week", "month") } ?: "month"
            "/project/${target.projectId}/content/$scale" + query(
                "date" to target.date?.takeIf { it.isNotBlank() },
            )
        }
        is WebTarget.Published -> "/project/${target.projectId}/published" +
            (target.variantId?.takeIf { it.isNotBlank() }?.let { "/variant/$it" } ?: "")
        is WebTarget.Media -> "/project/${target.projectId}/media" +
            (target.mediaId?.takeIf { it.isNotBlank() }?.let { "/media-file/$it" } ?: "")
        is WebTarget.Plans -> "/project/${target.projectId}/plans" +
            (target.planId?.takeIf { it.isNotBlank() }?.let { "/content-plan/$it" } ?: "")
        is WebTarget.Accounts -> "/project/${target.projectId}/accounts" +
            (target.accountId?.takeIf { it.isNotBlank() }?.let { "/account/$it" } ?: "")
        is WebTarget.Audiences -> "/project/${target.projectId}/accounts?section=audiences"
        is WebTarget.PostTypes -> "/project/${target.projectId}/accounts" + query(
            "section" to "post-types",
            "id" to target.postTypeId?.takeIf { it.isNotBlank() },
        )
        is WebTarget.Topics -> "/project/${target.projectId}/topics" +
            (target.topicId?.takeIf { it.isNotBlank() }?.let { "/topic/$it" } ?: "")
        is WebTarget.Chunks -> "/project/${target.projectId}/chunks" +
            (target.chunkId?.takeIf { it.isNotBlank() }?.let { "/chunk/$it" } ?: "")
        is WebTarget.Settings -> "/project/${target.projectId}/settings"
        is WebTarget.Notifications -> "/project/${target.projectId}/notifications" +
            if (target.all) "?all=1" else ""
        is WebTarget.Agents -> "/agents"
        is WebTarget.Profile -> "/profile"
        is WebTarget.Assistant -> "/assistant" + query("c" to target.conversationId?.takeIf { it.isNotBlank() })
        is WebTarget.WebOnly -> target.url
    }

    /** Maps a web task status filter (`claimed`/`pending`/`failed`) to the app filter (`running`/`queued`/`failed`). */
    public fun webTaskStatusToApp(status: String?): String? = when (status) {
        "claimed", "running" -> "running"
        "pending", "queued" -> "queued"
        "failed" -> "failed"
        else -> null
    }

    /** Maps an app task status filter (`running`/`queued`/`failed`) to the web status filter (`claimed`/`pending`/`failed`). */
    public fun appTaskStatusToWeb(filter: String?): String? = when (filter) {
        "running", "claimed" -> "claimed"
        "queued", "pending" -> "pending"
        "failed" -> "failed"
        else -> null
    }

    /**
     * Converts [target] to an [AppJump] targeting [conn] (or [OpLinks.UNRESOLVED] with [server] for multi-account resolution).
     * Returns `null` for [WebTarget.WebOnly].
     */
    public fun toAppJump(target: WebTarget, conn: String, server: String? = target.serverOrNull): AppJump? {
        val cleanServer = server?.takeIf { it.isNotBlank() }
        return when (target) {
            is WebTarget.WebOnly -> null
            is WebTarget.Assistant -> AppJump.Assistant(AssistantConfig(conn = conn, c = target.conversationId))
            is WebTarget.VideoEdits -> AppJump.VideoEditor(
                VideoEditorConfig(
                    conn = conn,
                    project = target.projectId,
                    pub = target.publicationId,
                    net = target.variantId,
                    revId = target.revisionId,
                    t = target.t,
                    note = target.noteId,
                    server = cleanServer,
                    linked = true,
                ),
            )
            is WebTarget.ImageMarks -> AppJump.PhotoEditor(
                PhotoEditorConfig(
                    conn = conn,
                    project = target.projectId,
                    pub = target.publicationId,
                    net = target.variantId,
                    media = target.imageId,
                    mark = target.noteId,
                    server = cleanServer,
                    linked = true,
                ),
            )
            else -> openPostAt(target, conn, cleanServer)?.let { AppJump.OpenPost(OpenPostConfig(at = it)) }
        }
    }

    /** Converts a [WebTarget] into OpenPost's internal route path (`OpenPostConfig.at`), or null if another app handles it. */
    public fun openPostAt(target: WebTarget, conn: String, server: String? = target.serverOrNull): String? {
        val srv = if (conn == OpLinks.UNRESOLVED) server?.takeIf { it.isNotBlank() } else null
        fun base(pid: String): String = "c/$conn/p/$pid"
        return when (target) {
            is WebTarget.Projects -> "projects"
            is WebTarget.Home -> "${base(target.projectId)}/home" + OpLinks.query("server" to srv)
            is WebTarget.Review -> "${base(target.projectId)}/review" + OpLinks.query("server" to srv)
            is WebTarget.Publication -> "${base(target.projectId)}/pub/${target.publicationId}" +
                (target.variantId?.let { "/$it" } ?: "") +
                OpLinks.query("view" to target.view, "revId" to target.revisionId, "server" to srv)
            is WebTarget.Tasks -> "${base(target.projectId)}/tasks" +
                OpLinks.query("view" to target.view, "f" to webTaskStatusToApp(target.status), "server" to srv)
            is WebTarget.Task -> "${base(target.projectId)}/tasks/${target.taskId}" + OpLinks.query("server" to srv)
            is WebTarget.TaskNew -> "${base(target.projectId)}/tasks/new" + OpLinks.query("server" to srv)
            is WebTarget.ContentBoard -> "${base(target.projectId)}/tasks" + OpLinks.query("server" to srv)
            is WebTarget.ContentCalendar -> "${base(target.projectId)}/tasks" +
                OpLinks.query("view" to "calendar", "date" to target.date, "server" to srv)
            is WebTarget.Published -> if (target.variantId != null) {
                "${base(target.projectId)}/published/variant/${target.variantId}" + OpLinks.query("server" to srv)
            } else {
                "${base(target.projectId)}/tasks" + OpLinks.query("pf" to "out", "server" to srv)
            }
            is WebTarget.Media -> "${base(target.projectId)}/media" + OpLinks.query("item" to target.mediaId, "server" to srv)
            is WebTarget.Plans -> "${base(target.projectId)}/plans" +
                (target.planId?.let { "/$it" } ?: "") +
                OpLinks.query("server" to srv)
            is WebTarget.Accounts -> "${base(target.projectId)}/s/platforms" +
                (target.accountId?.let { "/$it" } ?: "") +
                OpLinks.query("server" to srv)
            is WebTarget.Audiences -> "${base(target.projectId)}/s/audiences" + OpLinks.query("server" to srv)
            is WebTarget.PostTypes -> "${base(target.projectId)}/s/post-types" +
                (target.postTypeId?.let { "/$it" } ?: "") +
                OpLinks.query("server" to srv)
            is WebTarget.Topics -> "${base(target.projectId)}/s/themes" +
                (target.topicId?.let { "/$it" } ?: "") +
                OpLinks.query("server" to srv)
            is WebTarget.Chunks -> "${base(target.projectId)}/s/chunks" +
                (target.chunkId?.let { "/$it" } ?: "") +
                OpLinks.query("server" to srv)
            is WebTarget.Settings -> "${base(target.projectId)}/s/settings" + OpLinks.query("server" to srv)
            is WebTarget.Notifications -> "notifications" + OpLinks.query("f" to conn.takeIf { it != OpLinks.UNRESOLVED })
            is WebTarget.Agents -> "agents" + OpLinks.query("c" to conn.takeIf { it != OpLinks.UNRESOLVED })
            is WebTarget.Profile -> "profile" + OpLinks.query("c" to conn.takeIf { it != OpLinks.UNRESOLVED })
            is WebTarget.VideoEdits, is WebTarget.ImageMarks, is WebTarget.Assistant, is WebTarget.WebOnly -> null
        }
    }

    private fun uuidOrNull(value: String?): String? = value?.takeIf(::isUuid)?.lowercase()

    private fun parseQuery(raw: String): Map<String, String> {
        if (raw.isEmpty()) return emptyMap()
        return raw.split('&').mapNotNull { kv ->
            val eq = kv.indexOf('=')
            if (eq <= 0) return@mapNotNull null
            val key = decode(kv.substring(0, eq))
            val value = decode(kv.substring(eq + 1))
            key to value
        }.toMap()
    }

    private fun query(vararg kv: Pair<String, String?>): String = OpLinks.query(*kv)

    /** Percent-decodes a query component (`+` treated as space). */
    public fun decode(value: String): String {
        val out = mutableListOf<Byte>()
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            if (ch == '+') {
                out.add(' '.code.toByte())
                i += 1
                continue
            }
            val hex = if (ch == '%' && i + 2 < value.length) value.substring(i + 1, i + 3).toIntOrNull(16) else null
            if (hex != null) {
                out.add(hex.toByte())
                i += 3
            } else {
                ch.toString().encodeToByteArray().forEach { out.add(it) }
                i += 1
            }
        }
        return out.toByteArray().decodeToString()
    }
}
