package op.assistant

/**
 * The assistant answers with the pages of the web (`/project/<id>/review`, …: its system prompt lists them). In the
 * app a page of a project is a screen of OpenPost, so such a link opens there — as the path of OpenPost's own routes
 * (`c/<conn>/p/<project>/…`, [openpost.contract.OpenPostConfig.at]). Null: not a page the app has — the caller opens
 * it in the browser.
 *
 * [address] is the server the chat talks to: an absolute link to it is read as its path. Only paths of this server
 * map; a link to another site never does.
 */
internal fun appPathOf(href: String, conn: String, address: String): String? {
    if (conn.isBlank()) return null
    var path = href.trim()
    val server = address.trimEnd('/')
    if (path.startsWith("http://") || path.startsWith("https://")) {
        if (server.isEmpty() || !(path == server || path.startsWith("$server/") || path.startsWith("$server?") || path.startsWith("$server#"))) return null
        path = path.removePrefix(server)
    }
    if (!path.startsWith("/") || path.startsWith("//")) return null
    val parts = path.substringBefore('#').substringBefore('?').trim('/').split('/').filter { it.isNotEmpty() }
    if (parts.isEmpty()) return "projects"
    if (parts[0] != "project" || parts.size < 2) return null
    val project = parts[1]
    if (project.isBlank() || '.' in project) return null
    val base = "c/$conn/p/$project"
    val rest = parts.drop(2)
    return when (rest.firstOrNull()) {
        null -> base
        "review" -> "$base/review"
        "tasks" -> if (rest.getOrNull(1) == "new") "$base/tasks/new" else "$base/tasks"
        "task" -> rest.getOrNull(1)?.let { "$base/tasks/$it" }
        "content" -> "$base/content" + (rest.getOrNull(1)?.let { "/$it" } ?: "")
        "published" -> "$base/content/published"
        "media" -> "$base/media"
        "plans" -> "$base/plans" + (rest.getOrNull(1)?.let { "/$it" } ?: "")
        "accounts" -> "$base/s/platforms"
        "topics" -> "$base/s/themes"
        "chunks" -> "$base/s/chunks"
        "settings" -> "$base/s/settings"
        "publication" -> {
            val pub = rest.getOrNull(1) ?: return null
            if (pub == "new") return null
            // `/variant/<id>`: the variant is the app's «net» of the publication's path.
            val variant = if (rest.getOrNull(2) == "variant") rest.getOrNull(3) else null
            "$base/pub/$pub" + (variant?.let { "/$it" } ?: "")
        }
        else -> null
    }
}
