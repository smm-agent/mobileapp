package openpost.data

/**
 * The connection a forwarded link means. `conn` is this device's own name for a server and account, so a link from
 * another device names one that is not here; the project's id is the server's and finds the right connection.
 * Null when none of the connections can see the project.
 */
public suspend fun OpClient.connectionFor(conn: String, project: String): String? {
    val connections = session.connections.value
    if (connections.any { it.id == conn }) return conn
    if (project.isEmpty()) return null
    return connections.firstOrNull { c ->
        query(c.id, "query(\$id: ID!) { project(id: \$id) { id } }", vars("id" to project))
            .getOrNull()?.get("project")?.let { it !is kotlinx.serialization.json.JsonNull } == true
    }?.id
}
