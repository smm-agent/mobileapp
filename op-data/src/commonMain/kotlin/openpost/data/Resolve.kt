package openpost.data

/**
 * The connection a forwarded link means. `conn` is this device's own name for a server and account, so a link from
 * another device names one that is not here; the project's id is the server's and finds the right connection.
 * Null when none of the connections can see the project.
 */
public suspend fun OpClient.connectionFor(conn: String, project: String, server: String? = null, user: String? = null): String? {
    val connections = session.connections.value
    val base = server?.trimServer()?.takeIf { it.isNotEmpty() }
    // A notification names the server and the person, not a connection of this device.
    if (base != null && user != null) {
        connections.firstOrNull { it.server == base && it.userId == user }?.let { return it.id }
    }
    if (connections.any { it.id == conn }) return conn
    if (project.isEmpty()) return null
    val candidates = (if (base != null) connections.filter { it.server == base } else connections)
        .filter { it.signedIn }
    return candidates.firstOrNull { c ->
        query(c.id, "query(\$id: ID!) { project(id: \$id) { id } }", vars("id" to project))
            .getOrNull()?.get("project")?.let { it !is kotlinx.serialization.json.JsonNull } == true
    }?.id
}
