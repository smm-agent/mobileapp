package op

import kotlinx.datetime.LocalDate
import op.ui.kit.Dates
import openpost.contract.OpLinks
import openpost.contract.WebLinks

/**
 * The only place an address is written. The path is the URL hash and, later, the app's deep link: every screen
 * opens from a forwarded link. A project's screens name the connection and the project in the path
 * (`c/main/p/restoapp/home`) — one app holds several servers and accounts, and a link must not depend on which
 * one happens to be chosen. What a person chose on a screen (a filter, a tab, an open record) sits in the query.
 */
sealed interface Route {
    // ── across every connection ──
    /** The projects of every connected account, grouped by connection; [f] — one connection only. */
    data class Projects(val f: String? = null) : Route
    /** The combined summary when «Все аккаунты» is chosen. */
    data object Summary : Route
    /** The one feed of notifications of every server and account; [f] — a connection, [kind] — a kind of event. */
    data class Notifications(val f: String? = null, val kind: String? = null) : Route
    data object NotifySettings : Route
    data class Connections(val item: String? = null) : Route
    /** Adding a connection. [step]: scan | manual | password. A QR fills [server], [code] and [name]. */
    data class Connect(val step: String = "scan", val server: String? = null, val code: String? = null, val name: String? = null) : Route

    /**
     * «Лента» on the whole screen: [conn] and [project] null — every project of every connection (`feed`), else one
     * project (`c/<conn>/p/<project>/feed`). The filters ([st] status, [fmt] format, [net] platform) sit in the query and
     * every way into the feed opens it without them. [item] and [sheet] — the variant whose sheet is open:
     * magic | revise | decline | filter (the filter sheet needs no variant).
     */
    data class Feed(
        val conn: String? = null,
        val project: String? = null,
        val st: String? = null,
        val fmt: String? = null,
        val net: String? = null,
        val item: String? = null,
        val sheet: String? = null,
    ) : Route

    /**
     * What waits for the person, one at a time on the whole screen, as stories: opened at [variant] of connection
     * [vconn]. [conn] and [project] null — of every project (`stories/c/<vconn>/variant/<id>`), else of one
     * (`c/<conn>/p/<project>/stories/variant/<id>`). [sheet]: magic | revise | decline | send. [src]: `feed` — what is
     * leafed through is the feed, not only what waits: the feed as [st], [fmt] and [net] filter it ([Feed]). The link
     * carries them because an editor is an app of its own: on the way back from it this screen is made anew.
     */
    data class Stories(
        val conn: String?,
        val project: String?,
        val vconn: String,
        val variant: String,
        val sheet: String? = null,
        val src: String? = null,
        val st: String? = null,
        val fmt: String? = null,
        val net: String? = null,
    ) : Route

    // ── one project of one connection ──
    sealed interface InProject : Route {
        val conn: String
        val project: String
    }

    data class Home(override val conn: String, override val project: String) : InProject
    /** The queue. [f]: null | post | video | story; [revise] — the variant whose «На доработку» is open. */
    data class Review(override val conn: String, override val project: String, val f: String? = null, val revise: String? = null) : InProject
    /**
     * A publication on one platform. [view]: null | preview | history | time | revise | add | edit | picture.
     * [revId]: UUID from a web URL. [media]: the picture on the whole screen when [view] is «picture».
     */
    data class Pub(
        override val conn: String,
        override val project: String,
        val pub: String,
        val net: String? = null,
        val view: String? = null,
        val v: Int? = null,
        val revId: String? = null,
        val media: String? = null,
    ) : InProject
    /** Resolves `/project/:pid/published/variant/:vid` to [Pub] inside the app with a loading indicator. */
    data class PublishedVariant(override val conn: String, override val project: String, val variantId: String) : InProject
    /** Marks on a variant's picture. */
    data class Marks(
        override val conn: String,
        override val project: String,
        val pub: String,
        val net: String,
        val mark: String? = null,
        val view: String? = null,
        val media: String? = null,
    ) : InProject
    /** The library; [item] — the file that is open, [view] «picture» — that file on the whole screen. */
    data class Media(override val conn: String, override val project: String, val f: String? = null, val item: String? = null, val view: String? = null) : InProject
    /** [run] — the «Сгенерировать сейчас» dialog of [plan] is open. */
    data class Plans(override val conn: String, override val project: String, val plan: String? = null, val run: Boolean = false) : InProject
    /**
     * The publications of the project and the agents' tasks. [view]: null (publications) | list | board | calendar.
     * [f] — a filter of the tasks: null | running | queued | failed; [pf] — of the publications: null | going | out | help | rejected.
     * The calendar: [month] — the month's offset from the current one, [day] — the chosen day's offset from today.
     */
    data class Tasks(
        override val conn: String,
        override val project: String,
        val f: String? = null,
        val view: String? = null,
        val pf: String? = null,
        val month: Int? = null,
        val day: Int? = null,
    ) : InProject
    data class Task(override val conn: String, override val project: String, val task: String) : InProject
    data class TaskNew(override val conn: String, override val project: String) : InProject
    data class More(override val conn: String, override val project: String) : InProject
    /** A directory or the settings: platforms | audiences | post-types | themes | chunks | agents | settings | profile. */
    data class Section(override val conn: String, override val project: String, val name: String, val item: String? = null) : InProject

    /** A server-wide section (`/agents`, `/profile`) that resolves its first project once loaded. */
    data class ServerSection(val conn: String, val name: String) : Route

    /** Shown when none of the accounts on [server] can open the linked project. */
    data class NoAccess(val server: String, val url: String) : Route

    /**
     * The editor of edits on a variant's video: the publication, the platform and the version are in the path,
     * the moment, the chosen edit and the open panel in the query — a forwarded link opens the same view.
     * [view]: null | new | list | thread | send | versions | area | range | move | full.
     */
    data class Edits(
        override val conn: String,
        override val project: String,
        val pub: String,
        val net: String,
        val version: Int? = null,
        val t: Double? = null,
        val note: String? = null,
        val view: String? = null,
        val revId: String? = null,
    ) : InProject
}

private fun query(vararg kv: Pair<String, Any?>): String =
    kv.filter { it.second != null }.joinToString("&") { "${it.first}=${it.second}" }.let { if (it.isEmpty()) "" else "?$it" }

fun Route.path(): String = when (this) {
    is Route.Projects -> "projects" + query("f" to f)
    Route.Summary -> "summary"
    is Route.Notifications -> "notifications" + query("f" to f, "kind" to kind)
    Route.NotifySettings -> "notifications/settings"
    is Route.Connections -> "connections" + query("item" to item)
    is Route.Connect -> "connect/$step" + query("server" to server?.let { OpLinks.encode(it) }, "code" to code, "name" to name?.let { OpLinks.encode(it) })
    is Route.ServerSection -> name + query("c" to conn.takeIf { it.isNotBlank() })
    is Route.NoAccess -> "no-access" + query("server" to OpLinks.encode(server), "url" to OpLinks.encode(url))
    is Route.Feed -> (if (conn != null && project != null) "c/$conn/p/$project/feed" else "feed") +
        query("st" to st, "fmt" to fmt, "net" to net, "item" to item, "sheet" to sheet)
    is Route.Stories -> (if (conn != null && project != null) "c/$conn/p/$project/stories/variant/$variant" else "stories/c/$vconn/variant/$variant") +
        query("src" to src, "st" to st, "fmt" to fmt, "net" to net, "sheet" to sheet)
    is Route.InProject -> "c/$conn/p/$project/" + when (this) {
        is Route.Home -> "home"
        is Route.Review -> "review" + query("f" to f, "revise" to revise)
        is Route.Pub -> "pub/$pub" + (net?.let { "/$it" } ?: "") + query("view" to view, "v" to v, "revId" to revId, "media" to media)
        is Route.PublishedVariant -> "published/variant/$variantId"
        is Route.Marks -> "pub/$pub/$net/marks" + query("mark" to mark, "view" to view, "media" to media)
        is Route.Media -> "media" + query("f" to f, "item" to item, "view" to view)
        is Route.Plans -> "plans" + (plan?.let { "/$it" } ?: "") + query("run" to if (run) 1 else null)
        is Route.Tasks -> "tasks" + query("f" to f, "view" to view, "pf" to pf, "month" to month, "day" to day)
        is Route.Task -> "tasks/$task"
        is Route.TaskNew -> "tasks/new"
        is Route.More -> "more"
        is Route.Section -> "s/$name" + (item?.let { "/$it" } ?: "")
        is Route.Edits -> "pub/$pub/$net/" + (version?.let { "v$it/" } ?: "") + "edits" + query("t" to t?.let(WebLinks::formatTimeParam), "note" to note, "view" to view, "revId" to revId)
    }
}

/** Converts `YYYY-MM-DD` to `(monthOffset, dayOffset)` relative to [today]. */
internal fun calendarOffsets(isoDate: String, today: LocalDate = Dates.today()): Pair<Int, Int>? {
    val date = runCatching { LocalDate.parse(isoDate) }.getOrNull() ?: return null
    val monthOffset = (date.year - today.year) * 12 + (date.month.ordinal - today.month.ordinal)
    val dayOffset = (date.toEpochDays() - today.toEpochDays()).toInt()
    return monthOffset to dayOffset
}

/** Converts `(monthOffset, dayOffset)` back to `YYYY-MM-DD` relative to [today], or null if neither is set. */
internal fun calendarDateFromOffsets(monthOffset: Int?, dayOffset: Int?, today: LocalDate = Dates.today()): String? {
    if (dayOffset != null) return LocalDate.fromEpochDays(today.toEpochDays() + dayOffset).toString()
    if (monthOffset != null) {
        val totalMonths = today.year * 12 + today.month.ordinal + monthOffset
        val year = totalMonths.floorDiv(12)
        val month = totalMonths.mod(12) + 1
        return "${year.toString().padStart(4, '0')}-${month.toString().padStart(2, '0')}-01"
    }
    return null
}

/** An unknown path opens the first project's home, never a blank screen. */
fun parseRoute(path: String, fallback: Route): Route {
    val p = path.substringBefore('?').trim('/').split('/').filter { it.isNotEmpty() }
    val q = path.substringAfter('?', "").split('&').mapNotNull { kv -> kv.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to percentDecode(it[1]) } }.toMap()
    if (p.getOrNull(0) == "c" && p.getOrNull(2) == "p" && p.size >= 4) {
        val c = p[1]
        val pr = p[3]
        val a = p.getOrNull(5)
        return when (p.getOrNull(4)) {
            "feed" -> Route.Feed(c, pr, q["st"], q["fmt"], q["net"], q["item"], q["sheet"])
            "stories" -> p.getOrNull(6)?.let { Route.Stories(c, pr, c, it, q["sheet"], q["src"], q["st"], q["fmt"], q["net"]) } ?: Route.Feed(c, pr)
            "review" -> Route.Review(c, pr, q["f"], q["revise"])
            "pub" -> when {
                a == null -> Route.Review(c, pr)
                p.lastOrNull() == "edits" && p.size >= 8 -> Route.Edits(
                    c, pr, a, p[6],
                    p.getOrNull(7)?.removePrefix("v")?.toIntOrNull(),
                    q["t"]?.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 },
                    q["note"], q["view"], q["revId"]?.takeIf { it.isNotBlank() },
                )
                p.lastOrNull() == "marks" && p.size >= 8 -> Route.Marks(c, pr, a, p[6], q["mark"], q["view"], q["media"]?.takeIf { it.isNotBlank() })
                else -> Route.Pub(c, pr, a, p.getOrNull(6), q["view"], q["v"]?.toIntOrNull(), q["revId"]?.takeIf { it.isNotBlank() }, q["media"]?.takeIf { it.isNotBlank() })
            }
            "published" -> if (a == "variant" && p.size >= 7) Route.PublishedVariant(c, pr, p[6]) else Route.Tasks(c, pr, pf = "out")
            // «Контент» joined «Публикации»: its old links (and notifications) land on the calendar or a filter there.
            "content" -> when (a) {
                "board" -> Route.Tasks(c, pr, pf = if (q["f"] == "failed") "help" else null)
                "published" -> Route.Tasks(c, pr, pf = "out")
                else -> {
                    val offsets = q["date"]?.let(::calendarOffsets)
                    Route.Tasks(c, pr, view = "calendar", month = offsets?.first, day = offsets?.second ?: q["day"]?.toIntOrNull())
                }
            }
            "media" -> Route.Media(c, pr, q["f"], q["item"], q["view"])
            "plans" -> Route.Plans(c, pr, a, q["run"] == "1")
            "tasks" -> when (a) {
                null -> {
                    val offsets = q["date"]?.let(::calendarOffsets)
                    Route.Tasks(
                        c, pr, q["f"], q["view"], q["pf"],
                        offsets?.first ?: q["month"]?.toIntOrNull(),
                        offsets?.second ?: q["day"]?.toIntOrNull(),
                    )
                }
                "new" -> Route.TaskNew(c, pr)
                else -> Route.Task(c, pr, a)
            }
            "more" -> Route.More(c, pr)
            "s" -> if (a != null) Route.Section(c, pr, a, p.getOrNull(6)) else Route.More(c, pr)
            else -> Route.Home(c, pr)
        }
    }
    return when (p.getOrNull(0)) {
        "projects" -> Route.Projects(q["f"])
        "summary" -> Route.Summary
        "feed" -> Route.Feed(st = q["st"], fmt = q["fmt"], net = q["net"], item = q["item"], sheet = q["sheet"])
        "stories" -> if (p.getOrNull(1) == "c" && p.size >= 5) Route.Stories(null, null, p[2], p[4], q["sheet"], q["src"], q["st"], q["fmt"], q["net"]) else Route.Feed()
        "notifications" -> if (p.getOrNull(1) == "settings") Route.NotifySettings else Route.Notifications(q["f"], q["kind"])
        "connections" -> Route.Connections(q["item"])
        "connect" -> Route.Connect(p.getOrNull(1) ?: "scan", q["server"], q["code"], q["name"])
        "agents" -> Route.ServerSection(q["c"].orEmpty(), "agents")
        "profile" -> Route.ServerSection(q["c"].orEmpty(), "profile")
        "no-access" -> Route.NoAccess(q["server"].orEmpty(), q["url"].orEmpty())
        else -> fallback
    }
}

/**
 * The four destinations of a project: the phone's bottom bar, the tablet's rail. The round «Ассистент» in the middle
 * of the bar is not a tab: it opens the assistant's app over this one.
 */
enum class Tab { Home, Review, Tasks, More }

val Route.tab: Tab?
    get() = when (this) {
        is Route.Home -> Tab.Home
        is Route.Review, is Route.Pub, is Route.Marks, is Route.Edits -> Tab.Review
        is Route.Tasks, is Route.Task, is Route.TaskNew -> Tab.Tasks
        is Route.More, is Route.Section, is Route.Media, is Route.Plans -> Tab.More
        else -> null
    }

fun Tab.route(conn: String, project: String): Route = when (this) {
    Tab.Home -> Route.Home(conn, project)
    Tab.Review -> Route.Review(conn, project)
    Tab.Tasks -> Route.Tasks(conn, project)
    Tab.More -> Route.More(conn, project)
}

/** Screens that take the whole window and draw no navigation of the app around themselves. */
val Route.focused: Boolean get() = this is Route.Edits || this is Route.Feed || this is Route.Stories || (this is Route.Connect && step == "scan") || wholePicture

/** A picture on the whole screen: a publication's or a file of the library. */
val Route.wholePicture: Boolean get() = (this is Route.Pub && view == "picture") || (this is Route.Media && view == "picture")

/**
 * A record opened from a list. On a phone it replaces the tab bar with its own actions and gets a way back in
 * its title; the tablet keeps the rail.
 */
val Route.detail: Boolean
    get() = when (this) {
        is Route.Pub, is Route.PublishedVariant, is Route.Marks, is Route.Task, is Route.TaskNew, is Route.Section,
        is Route.ServerSection, is Route.NoAccess, is Route.Media, is Route.Plans,
        is Route.Notifications, Route.NotifySettings, is Route.Connections, is Route.Connect -> true
        else -> false
    }

/** Where «back» leads when the screen was opened from a link and there is nothing to return to. */
fun Route.parent(conn: String, project: String): Route = when (this) {
    is Route.Pub -> if (view == "picture") copy(view = null, media = null) else Route.Review(this.conn, this.project)
    is Route.PublishedVariant -> Route.Tasks(this.conn, this.project, pf = "out")
    is Route.Marks -> Route.Pub(this.conn, this.project, pub, net)
    is Route.Edits -> Route.Pub(this.conn, this.project, pub, net)
    is Route.Task, is Route.TaskNew -> Route.Tasks((this as Route.InProject).conn, this.project)
    is Route.Media -> if (view == "picture") copy(view = null) else Route.More(this.conn, this.project)
    is Route.Section, is Route.Plans -> Route.More((this as Route.InProject).conn, this.project)
    is Route.ServerSection, is Route.NoAccess -> Route.Projects()
    Route.NotifySettings -> Route.Notifications()
    is Route.Connect -> Route.Connections()
    // The feed and the stories come back to the home they were opened from: a project's, or the summary of all.
    is Route.Feed -> if (this.conn != null && this.project != null) Route.Home(this.conn, this.project) else Route.Summary
    is Route.Stories -> if (src == "feed") Route.Feed(this.conn, this.project, st, fmt, net)
        else if (this.conn != null && this.project != null) Route.Home(this.conn, this.project) else Route.Summary
    else -> Route.Home(conn, project)
}

/** The same screen whatever is chosen on it: the stack of «back» holds one entry per screen, not per filter. */
val Route.screen: String
    get() = when (this) {
        is Route.Edits -> "edits/$pub/$net"
        is Route.Pub -> "pub/$pub" + if (view == "preview" || view == "history" || view == "tasks" || view == "overview" || view == "picture") "/$view" else ""
        // Leafing through the pictures of a post stays one screen; a library file on the whole screen is its own.
        is Route.Media -> path().substringBefore('?') + if (view == "picture") "/picture" else ""
        is Route.Tasks -> "tasks"
        // One screen whatever story is on it: leafing through them does not fill the trail of «back».
        is Route.Stories -> "stories"
        else -> path().substringBefore('?')
    }

/** The server address and person a notification link (`OpLinks.noticeAt`) names, or null for any other route. */
fun noticeWho(at: String?): Pair<String, String>? {
    if (at == null || !at.startsWith("c/${OpLinks.UNRESOLVED}/")) return null
    val q = at.substringAfter('?', "").split('&').mapNotNull { kv -> kv.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to percentDecode(it[1]) } }.toMap()
    val server = q["server"]?.takeIf { it.isNotBlank() } ?: return null
    val user = q["user"]?.takeIf { it.isNotBlank() } ?: return null
    return server to user
}

/** The `server` query parameter from an unresolved route (`c/~/p/...?server=...`), or null. */
fun unresolvedServer(at: String?): String? {
    if (at == null || !at.startsWith("c/${OpLinks.UNRESOLVED}/")) return null
    val q = at.substringAfter('?', "").split('&').mapNotNull { kv -> kv.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to percentDecode(it[1]) } }.toMap()
    return q["server"]?.takeIf { it.isNotBlank() }
}

/** The reverse of [OpLinks.encode]. */
fun percentDecode(value: String): String {
    val out = mutableListOf<Byte>()
    var i = 0
    while (i < value.length) {
        val hex = if (value[i] == '%' && i + 2 < value.length) value.substring(i + 1, i + 3).toIntOrNull(16) else null
        if (hex != null) {
            out += hex.toByte()
            i += 3
        } else {
            value[i].toString().encodeToByteArray().forEach { out += it }
            i++
        }
    }
    return out.toByteArray().decodeToString()
}
