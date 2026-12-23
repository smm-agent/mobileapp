package openpost.data

import cx.m42.superizer.runtime.ServiceKey
import io.ktor.client.HttpClient
import io.ktor.client.plugins.plugin
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import openpost.contract.OpSession

/**
 * Everything an app asks a server for, by connection id. The token is looked up per call; a 401 marks
 * the connection «Нужен вход», a failed connect marks it «Сервер недоступен» — the screens read both
 * from [OpSession.connections].
 */
public class OpClient(
    public val session: OpSession,
    public val http: HttpClient = opHttpClient(),
) {
    private val gql = GraphQl(http)
    private val api = MobileApi(http)

    public suspend fun query(conn: String, query: String, variables: JsonObject = JsonObject(emptyMap())): Result<JsonObject> {
        val server = serverOf(conn) ?: return Result.failure(OpError("no_connection", "no such connection"))
        val token = session.token(conn) ?: return Result.failure(OpError("unauthorized", "sign in", status = 401))
        return gql.query(server, token, query, variables).also { note(conn, it.exceptionOrNull()) }
    }

    public suspend fun <T> query(conn: String, query: String, field: String, decoder: DeserializationStrategy<T>, variables: JsonObject = JsonObject(emptyMap())): Result<T> =
        query(conn, query, variables).mapCatching { OpJson.decodeFromJsonElement(decoder, it[field] ?: JsonNull) }

    public suspend fun mobileGet(conn: String, path: String): Result<JsonElement> {
        val server = serverOf(conn) ?: return Result.failure(OpError("no_connection", "no such connection"))
        val token = session.token(conn) ?: return Result.failure(OpError("unauthorized", "sign in", status = 401))
        return api.get(server, path, token).also { note(conn, it.exceptionOrNull()) }
    }

    /** A short-lived signed URL the player can open without headers (`/api/mobile/media/:id/url`). */
    public suspend fun mediaUrl(conn: String, mediaId: String): Result<String> =
        mobileGet(conn, "/media/$mediaId/url").mapCatching { result ->
            val obj = result as? JsonObject ?: throw OpError("bad_answer", "no url")
            // The signed `path` against the address this device reaches the server by — the server's own
            // idea of its address (`url`) may not be reachable from here (an emulator, a LAN).
            val path = obj["path"]?.jsonPrimitive?.content ?: obj["url"]?.jsonPrimitive?.content ?: throw OpError("bad_answer", "no url")
            absolute(conn, path)
        }

    /** Connections whose server is older than `variant=play`: asked once, then straight for the original. */
    private val withoutPlay = mutableSetOf<String>()

    /**
     * A link for watching, not for marking edits: the light copy when the server has one ready, else the original.
     * Starts many times sooner than [mediaUrl] and lives longer; a server that does not know it gives the original.
     */
    public suspend fun playUrl(conn: String, mediaId: String): Result<PlayLink> {
        fun link(result: JsonElement): PlayLink {
            val obj = result as? JsonObject ?: throw OpError("bad_answer", "no url")
            val path = obj["path"]?.jsonPrimitive?.content ?: obj["url"]?.jsonPrimitive?.content ?: throw OpError("bad_answer", "no url")
            return PlayLink(absolute(conn, path), obj["expiresAt"]?.jsonPrimitive?.content, light = obj["variant"]?.jsonPrimitive?.content == "preview")
        }
        if (conn !in withoutPlay) {
            val answer = mobileGet(conn, "/media/$mediaId/url?variant=play")
            if ((answer.exceptionOrNull() as? OpError)?.status != 400) return answer.mapCatching(::link)
            withoutPlay += conn
        }
        return mobileGet(conn, "/media/$mediaId/url").mapCatching(::link)
    }

    /** `/media/…` as the server gives it, made absolute against the connection's server. */
    public fun absolute(conn: String, url: String): String =
        if (url.startsWith("http://") || url.startsWith("https://")) url else (serverOf(conn).orEmpty() + "/" + url.trimStart('/'))

    public fun serverOf(conn: String): String? = session.connections.value.firstOrNull { it.id == conn }?.server

    private fun note(conn: String, error: Throwable?) {
        val e = error as? OpError
        when {
            e == null -> session.markReachable(conn, true)
            e.unauthorized -> session.markSignedOut(conn)
            e.unreachable -> session.markReachable(conn, false)
        }
    }

    /**
     * The client pictures go through: the same engine, with the token of whichever connection's server a URL
     * points at. A URL of no connection goes without one.
     */
    public val pictureHttp: HttpClient by lazy {
        http.config {}.also { client ->
            client.plugin(io.ktor.client.plugins.HttpSend).intercept { request ->
                val url = request.url.buildString()
                val conn = session.connections.value.firstOrNull { url.startsWith(it.server + "/") }
                if (conn != null && !request.headers.contains(io.ktor.http.HttpHeaders.Authorization)) {
                    session.token(conn.id)?.let { request.headers.append(io.ktor.http.HttpHeaders.Authorization, "Bearer $it") }
                }
                execute(request)
            }
        }
    }

    public companion object {
        public val Key: ServiceKey<OpClient> = ServiceKey("openpost.client")
    }
}

/** What [OpClient.playUrl] gives: the address, until when it opens (ISO), and whether it is the light copy. */
public data class PlayLink(val url: String, val expiresAt: String?, val light: Boolean)

/** Variables for a query, without the JsonPrimitive noise: `vars("id" to id, "limit" to 20)`. */
public fun vars(vararg kv: Pair<String, Any?>): JsonObject = buildJsonObject {
    kv.forEach { (k, v) ->
        when (v) {
            null -> put(k, JsonNull)
            is JsonElement -> put(k, v)
            is String -> put(k, JsonPrimitive(v))
            is Number -> put(k, JsonPrimitive(v))
            is Boolean -> put(k, JsonPrimitive(v))
            is List<*> -> put(k, kotlinx.serialization.json.JsonArray(v.map { if (it is JsonElement) it else JsonPrimitive(it?.toString()) }))
            else -> put(k, JsonPrimitive(v.toString()))
        }
    }
}
