package openpost.data

import openpost.contract.OpConnection
import openpost.contract.OpSession
import openpost.contract.ServerAbout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.random.Random

/** Where the session keeps the list and the tokens: the shell gives one per platform. */
public interface SessionStore {
    public fun loadConnections(): String?
    public fun saveConnections(json: String)
    public suspend fun saveToken(connId: String, token: String)
    public suspend fun readToken(connId: String): String?
    public suspend fun deleteToken(connId: String)
}

/** For tests and for a store that keeps nothing. */
public class MemorySessionStore : SessionStore {
    public var list: String? = null
    public val tokens: MutableMap<String, String> = mutableMapOf()
    override fun loadConnections(): String? = list
    override fun saveConnections(json: String) { list = json }
    override suspend fun saveToken(connId: String, token: String) { tokens[connId] = token }
    override suspend fun readToken(connId: String): String? = tokens[connId]
    override suspend fun deleteToken(connId: String) { tokens.remove(connId) }
}

/** What the server shows as the app's version in «Подключённые устройства». */
public const val APP_VERSION: String = "0.1.0"

/** The colours a connection's label can take, in the order new connections get them. */
public val ConnectionColors: List<String> = listOf("blue", "green", "violet", "amber", "rose", "teal", "slate")

public class Session(
    private val store: SessionStore,
    private val api: MobileApi,
    /** What the server lists in «Подключённые устройства»: «Android · Pixel 8», «Браузер». */
    private val deviceName: String,
    private val platform: String,
) : OpSession {

    private val listSerializer = ListSerializer(OpConnection.serializer())
    private val _connections = MutableStateFlow(load())
    override val connections: StateFlow<List<OpConnection>> = _connections.asStateFlow()

    private fun load(): List<OpConnection> =
        store.loadConnections()?.let { runCatching { OpJson.decodeFromString(listSerializer, it) }.getOrNull() }.orEmpty()

    private fun save(list: List<OpConnection>) {
        _connections.value = list
        store.saveConnections(OpJson.encodeToString(listSerializer, list))
    }

    override suspend fun token(connId: String): String? = store.readToken(connId)

    override suspend fun about(server: String): Result<ServerAbout> =
        api.get(server, "/about").mapCatching { OpJson.decodeFromJsonElement(ServerAbout.serializer(), it) }

    override suspend fun login(server: String, email: String, password: String, title: String?, color: String?): Result<OpConnection> {
        // The server may ask for its proof-of-work captcha first; a puzzle that does not open is asked again.
        var last: Result<OpConnection> = Result.failure(OpError("captcha_invalid", "captcha"))
        repeat(2) {
            val challenge = api.get(server, "/auth/challenge").getOrElse { return Result.failure(it) }
            val task = ((challenge as? JsonObject)?.get("task") as? JsonArray)?.map { it.jsonPrimitive.int.toByte() }?.toByteArray()
            val solution = if (task == null) null else runCatching { solveCaptcha(task) }.getOrNull() ?: return@repeat
            last = api.post(
                server, "/auth/login",
                buildJsonObject {
                    put("login", JsonPrimitive(email.trim()))
                    put("password", JsonPrimitive(password))
                    if (solution != null) put("captchaSolution", JsonPrimitive(solution))
                    put("device", device())
                },
            ).mapCatching { adopt(server, it, title, color) }
            if ((last.exceptionOrNull() as? OpError)?.code != "captcha_invalid") return last
        }
        return last
    }

    override suspend fun pair(server: String, code: String, title: String?, color: String?): Result<OpConnection> =
        api.post(
            server, "/auth/pair",
            buildJsonObject {
                put("code", JsonPrimitive(code.trim()))
                put("device", device())
            },
        ).mapCatching { adopt(server, it, title, color) }

    private fun device(): JsonObject = buildJsonObject {
        put("name", JsonPrimitive(deviceName))
        put("platform", JsonPrimitive(platform))
        put("appVersion", JsonPrimitive(APP_VERSION))
    }

    /** `{token, user:{id,name,email,isAdministrator}}` → a connection: the same server and account is refreshed, not doubled. */
    private suspend fun adopt(server: String, result: JsonElement, title: String?, color: String?): OpConnection {
        val obj = result.jsonObject
        val token = obj["token"]?.jsonPrimitive?.content ?: throw OpError("bad_answer", "no token in the answer")
        val user = obj["user"] as? JsonObject
        val userId = user?.get("id")?.jsonPrimitive?.content.orEmpty()
        val base = server.trimServer()
        val existing = _connections.value.firstOrNull { it.server == base && it.userId == userId && userId.isNotEmpty() }
        val connection = OpConnection(
            id = existing?.id ?: newId(),
            title = title?.takeIf { it.isNotBlank() } ?: existing?.title ?: defaultTitle(base),
            color = color ?: existing?.color ?: ConnectionColors[_connections.value.size % ConnectionColors.size],
            server = base,
            userId = userId,
            userName = user?.get("name")?.jsonPrimitive?.content.orEmpty(),
            userEmail = user?.get("email")?.jsonPrimitive?.content.orEmpty(),
            role = if (user?.get("isAdministrator")?.jsonPrimitive?.content == "true") "admin" else "member",
            signedIn = true,
            reachable = true,
        )
        store.saveToken(connection.id, token)
        save(if (existing != null) _connections.value.map { if (it.id == existing.id) connection else it } else _connections.value + connection)
        return connection
    }

    override suspend fun registerPush(connId: String, pushToken: String): Result<Boolean> {
        val connection = _connections.value.firstOrNull { it.id == connId }
            ?: return Result.failure(OpError("not_found", "no such connection"))
        val token = store.readToken(connId) ?: return Result.failure(OpError("unauthorized", "sign in again", status = 401))
        return api.put(connection.server, "/devices/me/push", buildJsonObject { put("token", JsonPrimitive(pushToken)) }, token)
            .onFailure { if ((it as? OpError)?.unauthorized == true) markSignedOut(connId) }
            .map { (it as? JsonObject)?.get("enabled")?.jsonPrimitive?.content == "true" }
    }

    override suspend fun rename(connId: String, title: String, color: String?) {
        save(_connections.value.map { if (it.id == connId) it.copy(title = title.ifBlank { it.title }, color = color ?: it.color) else it })
    }

    override suspend fun remove(connId: String) {
        val connection = _connections.value.firstOrNull { it.id == connId } ?: return
        val token = store.readToken(connId)
        if (token != null) api.post(connection.server, "/auth/logout", JsonObject(emptyMap()), token)
        store.deleteToken(connId)
        save(_connections.value.filterNot { it.id == connId })
    }

    override fun markSignedOut(connId: String) {
        if (_connections.value.none { it.id == connId && it.signedIn }) return
        save(_connections.value.map { if (it.id == connId) it.copy(signedIn = false) else it })
    }

    override fun markReachable(connId: String, reachable: Boolean) {
        if (_connections.value.none { it.id == connId && it.reachable != reachable }) return
        save(_connections.value.map { if (it.id == connId) it.copy(reachable = reachable) else it })
    }

    private fun defaultTitle(server: String): String = server.substringAfter("://").substringBefore('/')

    private fun newId(): String = buildString { repeat(10) { append("abcdefghijkmnpqrstuvwxyz23456789"[Random.nextInt(32)]) } }
}
