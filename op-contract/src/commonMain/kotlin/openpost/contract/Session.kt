package openpost.contract

import cx.m42.superizer.runtime.ServiceKey
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/**
 * The connections to OpenPost servers — several servers, several accounts on one — given to every app
 * by the shell as a Superizer service: `runtime.service(OpSession.Key)`. Tokens never leave it; an app
 * asks it for an authorised request instead.
 */
public interface OpSession {
    public val connections: StateFlow<List<OpConnection>>

    /** The device token of [connId], or null when it needs a new sign-in. */
    public suspend fun token(connId: String): String?

    /** What the server says about itself before any sign-in. */
    public suspend fun about(server: String): Result<ServerAbout>

    /** Signs in with a password and adds the connection (or refreshes it, for the same server and account). */
    public suspend fun login(server: String, email: String, password: String, title: String? = null, color: String? = null): Result<OpConnection>

    /** Exchanges the one-time code of the web's «Подключить приложение» for a device token. */
    public suspend fun pair(server: String, code: String, title: String? = null, color: String? = null): Result<OpConnection>

    public suspend fun rename(connId: String, title: String, color: String? = null)

    /** Signs the device out on the server, when it can be reached, and forgets the connection. */
    public suspend fun remove(connId: String)

    /** The server refused the token (401): the connection is kept and shown as «Нужен вход». */
    public fun markSignedOut(connId: String)

    public fun markReachable(connId: String, reachable: Boolean)

    /**
     * Gives the server of [connId] this install's push token (FCM), for the device that signed in there.
     * Answers whether that server can send push at all; a failure is the server unreachable or the sign-in gone.
     * A session that keeps nothing (a test) accepts and does nothing.
     */
    public suspend fun registerPush(connId: String, pushToken: String): Result<Boolean> = Result.success(false)

    public companion object {
        public val Key: ServiceKey<OpSession> = ServiceKey("openpost.session")
    }
}

@Serializable
public data class OpConnection(
    /** Stable, local: the same server with another account is another connection. */
    val id: String,
    val title: String,
    /** A colour key of the label: blue | green | violet | amber | rose | teal | slate. */
    val color: String,
    /** The base URL, `http://localhost:17280`. */
    val server: String,
    val userId: String = "",
    val userName: String = "",
    val userEmail: String = "",
    val role: String = "",
    val signedIn: Boolean = true,
    val reachable: Boolean = true,
)

@Serializable
public data class ServerAbout(
    val name: String = "",
    val version: String = "",
    val protocolVersion: Int = 0,
    val captcha: Boolean = false,
    /** The server has the assistant on. Whether this person may use it is the session's answer (403). */
    val assistant: Boolean = false,
)
