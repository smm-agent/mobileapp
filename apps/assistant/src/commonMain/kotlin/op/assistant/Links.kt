package op.assistant

import openpost.contract.AppJump
import openpost.contract.WebLinks
import openpost.contract.WebTarget

/**
 * Resolves a link from the assistant's message (relative `/project/...` or absolute `https://<this-server>/...`)
 * into an [AppJump] using the shared [WebLinks] parser. Returns `null` for external hosts, non-http(s) schemes,
 * legacy numeric URLs, and web-only routes so the caller opens them in the browser (or ignores invalid schemes).
 */
internal fun appJumpOf(href: String, conn: String, address: String): AppJump? {
    if (conn.isBlank()) return null
    val raw = href.trim()
    val isAbsolute = raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)
    if (isAbsolute) {
        val serverOrigin = WebLinks.originOf(address) ?: return null
        val linkOrigin = WebLinks.originOf(raw) ?: return null
        if (linkOrigin != serverOrigin) return null
    }
    val target = WebLinks.parse(raw, defaultServer = address) ?: return null
    if (target is WebTarget.WebOnly) return null
    return WebLinks.toAppJump(target, conn, WebLinks.originOf(address))
}

/**
 * Maps a web link to OpenPost's internal route path (`c/<conn>/p/<project>/…`, [openpost.contract.OpenPostConfig.at]).
 * Kept as a convenience wrapper over [WebLinks].
 */
internal fun appPathOf(href: String, conn: String, address: String): String? =
    (appJumpOf(href, conn, address) as? AppJump.OpenPost)?.config?.at
