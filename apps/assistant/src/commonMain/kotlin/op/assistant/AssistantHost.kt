package op.assistant

import io.ktor.client.HttpClient
import openpost.data.OpClient

/**
 * What the chat needs of the connection it runs under — the one seam between the chat and the rest of the app, so
 * the chat (transport, protocol, screen) stays a plain client of the agent's routes and a test can pass
 * its own. [OpConnectionHost] is the app's: one signed-in connection of [OpClient].
 */
internal interface AssistantHost {
    /** The id of the connection the chat runs under. */
    val conn: String

    /** The server's address as this device reaches it, `https://post.example.com`; empty when the connection is gone. */
    fun address(): String

    /** What the person calls this server (the connection's title), for the header. */
    fun label(): String

    /** How many connections the app holds: the label is shown only when it tells them apart. */
    fun connections(): Int

    /** The client of the app: the same engine, timeouts overridden per request. */
    val http: HttpClient

    /** The device's token on this connection; null when it is gone. */
    suspend fun token(): String?

    /** The server refused the device's token: the connection is shown as «Нужен вход». */
    fun unauthorized()
}

/** The assistant of the connection [conn] of [client], as the signed-in person of that connection. */
internal class OpConnectionHost(private val client: OpClient, override val conn: String) : AssistantHost {
    override val http: HttpClient get() = client.http

    override fun address(): String = client.serverOf(conn).orEmpty().trimEnd('/')

    override fun label(): String = client.session.connections.value.firstOrNull { it.id == conn }?.title.orEmpty()

    override fun connections(): Int = client.session.connections.value.size

    override fun unauthorized() = client.session.markSignedOut(conn)

    override suspend fun token(): String? = client.session.token(conn)
}
