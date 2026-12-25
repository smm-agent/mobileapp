package op

import openpost.contract.OpLinks
import openpost.contract.WebLinks
import openpost.contract.WebTarget

/**
 * Bidirectional mapping between `:apps:openpost`'s [Route] and `:op-contract`'s [WebTarget].
 * Kept inside `:apps:openpost` so `:op-contract` never depends on any app module.
 */
object WebRoutes {
    /**
     * Converts a [Route] to its canonical [WebTarget] for sharing as an HTTPS URL.
     * [server] is the normalized origin of the route's connection (e.g. `https://openpost.m42.cx`).
     * [revId] overrides the revision UUID when the caller already resolved `route.v: Int` from `variant.revisions`.
     */
    fun toWebTarget(route: Route, server: String, revId: String? = null, calendarDate: String? = null): WebTarget = when (route) {
        is Route.Projects, Route.Summary -> WebTarget.Projects(server)
        is Route.Home -> WebTarget.Home(server, route.project)
        is Route.Review -> WebTarget.Review(server, route.project)
        is Route.Pub -> WebTarget.Publication(
            server = server,
            projectId = route.project,
            publicationId = route.pub,
            variantId = route.net,
            revisionId = revId ?: route.revId,
            view = if (route.view == "history") "history" else null,
        )
        is Route.Edits -> WebTarget.VideoEdits(
            server = server,
            projectId = route.project,
            publicationId = route.pub,
            variantId = route.net,
            revisionId = revId ?: route.revId,
            t = route.t,
            noteId = route.note,
        )
        is Route.Marks -> WebTarget.ImageMarks(
            server = server,
            projectId = route.project,
            publicationId = route.pub,
            variantId = route.net,
            imageId = route.media,
            noteId = route.mark,
        )
        is Route.Tasks -> when {
            route.view == "calendar" -> WebTarget.ContentCalendar(server, route.project, "month", calendarDate)
            route.view == "board" -> WebTarget.Tasks(
                server = server,
                projectId = route.project,
                view = "board",
                status = WebLinks.appTaskStatusToWeb(route.f),
            )
            route.view == "list" || route.f != null -> WebTarget.Tasks(
                server = server,
                projectId = route.project,
                view = "list",
                status = WebLinks.appTaskStatusToWeb(route.f),
            )
            route.pf == "out" -> WebTarget.Published(server, route.project)
            else -> WebTarget.ContentBoard(server, route.project)
        }
        is Route.Task -> WebTarget.Task(server, route.project, route.task)
        is Route.TaskNew -> WebTarget.TaskNew(server, route.project)
        is Route.PublishedVariant -> WebTarget.Published(server, route.project, route.variantId)
        is Route.Media -> WebTarget.Media(server, route.project, route.item)
        is Route.Plans -> WebTarget.Plans(server, route.project, route.plan)
        is Route.More -> WebTarget.Home(server, route.project)
        is Route.Section -> when (route.name) {
            "platforms" -> WebTarget.Accounts(server, route.project, route.item)
            "audiences" -> WebTarget.Audiences(server, route.project)
            "post-types" -> WebTarget.PostTypes(server, route.project, route.item)
            "themes" -> WebTarget.Topics(server, route.project, route.item)
            "chunks" -> WebTarget.Chunks(server, route.project, route.item)
            "settings" -> WebTarget.Settings(server, route.project)
            "agents" -> WebTarget.Agents(server)
            "profile" -> WebTarget.Profile(server)
            else -> WebTarget.Home(server, route.project)
        }
        is Route.ServerSection -> when (route.name) {
            "agents" -> WebTarget.Agents(server)
            "profile" -> WebTarget.Profile(server)
            else -> WebTarget.Projects(server)
        }
        is Route.Notifications, Route.NotifySettings -> {
            val conn = (route as? Route.Notifications)?.f
            // Web notifications are project-scoped; caller can supply a project via Home/Review if needed.
            if (conn != null) WebTarget.Projects(server) else WebTarget.Projects(server)
        }
        // Sharing a specific post from Feed / Stories always links to its canonical Publication/Variant page.
        is Route.Feed -> when {
            route.conn != null && route.project != null -> WebTarget.Review(server, route.project)
            else -> WebTarget.Projects(server)
        }
        is Route.Stories -> when {
            route.conn != null && route.project != null -> WebTarget.Review(server, route.project)
            else -> WebTarget.Projects(server)
        }
        is Route.Connections, is Route.Connect -> WebTarget.Projects(server)
        is Route.NoAccess -> WebTarget.WebOnly(route.url)
    }

    /** Generates the canonical HTTPS URL for [route] on [server]. */
    fun url(route: Route, server: String, revId: String? = null, calendarDate: String? = null): String =
        WebLinks.url(server, toWebTarget(route, server, revId = revId, calendarDate = calendarDate))

    /** Generates the canonical HTTPS URL for a project-scoped notification screen. */
    fun notificationsUrl(server: String, projectId: String, all: Boolean = false): String =
        WebLinks.url(server, WebTarget.Notifications(server, projectId, all))

    /**
     * Converts a [WebTarget] into an OpenPost [Route] (for tests and internal routing).
     * Returns `null` for targets handled by other apps (`VideoEdits`, `ImageMarks`, `Assistant`) or [WebTarget.WebOnly].
     */
    fun toRoute(target: WebTarget, conn: String): Route? {
        val at = WebLinks.openPostAt(target, conn, target.serverOrNullOrEmpty()) ?: return null
        return parseRoute(at, Route.Projects())
    }

    /** Convenience for [Route.InProject] when an account lacks access: reconstructs the web URL on [server]. */
    fun fallbackUrl(route: Route.InProject, server: String): String = url(route, server)

    /** Ensures unresolved links still keep a `server` query for [OpenPostInstance]. */
    fun unresolvedAt(target: WebTarget, server: String): String? =
        WebLinks.openPostAt(target, OpLinks.UNRESOLVED, server)

    private fun WebTarget.serverOrNullOrEmpty(): String? = when (this) {
        is WebTarget.WebOnly -> null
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
    }?.takeIf { it.isNotEmpty() }
}
