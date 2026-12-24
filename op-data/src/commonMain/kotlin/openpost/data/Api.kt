package openpost.data

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Lenient on purpose: a newer server adds fields, an older one leaves some out. */
public val OpJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    coerceInputValues = true
    isLenient = true
}

/** One client for the whole process; per-platform engine (OkHttp on Android, fetch in the browser). */
public fun opHttpClient(): HttpClient = HttpClient {
    expectSuccess = false
    install(HttpTimeout) {
        requestTimeoutMillis = 30_000
        connectTimeoutMillis = 10_000
    }
}

/** A failure the screens can show: what went wrong, and whether trying again may help. */
public class OpError(
    public val code: String,
    message: String,
    public val retryable: Boolean = false,
    public val status: Int = 0,
    /** The task the server points at: the still open run of a plan. */
    public val taskId: String? = null,
) : Exception(message) {
    public val unauthorized: Boolean get() = status == 401 || code == "unauthorized" || code == "UNAUTHENTICATED"
    public val unreachable: Boolean get() = code == "unreachable"

    public companion object {
        public fun unreachable(cause: Throwable?): OpError = OpError("unreachable", cause?.message ?: "server unreachable", retryable = true)
    }
}

public fun String.trimServer(): String = trim().trimEnd('/').let {
    if (it.startsWith("http://") || it.startsWith("https://")) it else "https://$it"
}

/**
 * `/api/mobile/…`: the server's door for a device. Answers are `{result}` or
 * `{error:{code,message,retryable}}` (layers/app-openpost-mobile-api/README.md).
 */
public class MobileApi(private val http: HttpClient) {

    public suspend fun get(server: String, path: String, token: String? = null): Result<JsonElement> = call {
        http.get(server.trimServer() + "/api/mobile" + path) { auth(token) }
    }

    public suspend fun post(server: String, path: String, body: JsonObject, token: String? = null): Result<JsonElement> = call {
        http.post(server.trimServer() + "/api/mobile" + path) {
            auth(token)
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }
    }

    public suspend fun put(server: String, path: String, body: JsonObject, token: String? = null): Result<JsonElement> = call {
        http.put(server.trimServer() + "/api/mobile" + path) {
            auth(token)
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }
    }

    public suspend fun delete(server: String, path: String, token: String? = null): Result<JsonElement> = call {
        http.delete(server.trimServer() + "/api/mobile" + path) { auth(token) }
    }

    private fun io.ktor.client.request.HttpRequestBuilder.auth(token: String?) {
        if (token != null) header(HttpHeaders.Authorization, "Bearer $token")
    }

    private suspend fun call(block: suspend () -> HttpResponse): Result<JsonElement> {
        val response = try {
            block()
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            return Result.failure(OpError.unreachable(e))
        }
        val text = runCatching { response.bodyAsText() }.getOrDefault("")
        val json = runCatching { OpJson.parseToJsonElement(text) }.getOrNull()
        val obj = json as? JsonObject
        val error = obj?.get("error") as? JsonObject
        if (error != null || response.status.value >= 400) {
            return Result.failure(
                OpError(
                    code = error?.get("code")?.jsonPrimitive?.content ?: "http_${response.status.value}",
                    message = error?.get("message")?.jsonPrimitive?.content ?: response.status.description,
                    retryable = error?.get("retryable")?.jsonPrimitive?.content == "true",
                    status = response.status.value,
                ),
            )
        }
        return Result.success(obj?.get("result") ?: json ?: JsonNull)
    }
}

/** GraphQL v2 at `/graphql`, with the device token as a bearer. */
public class GraphQl(private val http: HttpClient) {

    public suspend fun query(server: String, token: String, query: String, variables: JsonObject = JsonObject(emptyMap())): Result<JsonObject> {
        val response = try {
            http.post(server.trimServer() + "/graphql") {
                header(HttpHeaders.Authorization, "Bearer $token")
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject { put("query", JsonPrimitive(query)); put("variables", variables) }.toString())
            }
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            return Result.failure(OpError.unreachable(e))
        }
        val text = runCatching { response.bodyAsText() }.getOrDefault("")
        if (response.status.value == 401) return Result.failure(OpError("unauthorized", "sign in again", status = 401))
        val json = runCatching { OpJson.parseToJsonElement(text).jsonObject }.getOrNull()
            ?: return Result.failure(OpError("http_${response.status.value}", text.take(200), retryable = response.status.value >= 500, status = response.status.value))
        val errors = json["errors"]?.let { runCatching { it.jsonArray }.getOrNull() }
        if (!errors.isNullOrEmpty()) {
            val first = errors.first().jsonObject
            val code = first["extensions"]?.jsonObject?.get("code")?.jsonPrimitive?.content ?: "graphql"
            val message = first["message"]?.jsonPrimitive?.content ?: "error"
            val status = if (code == "UNAUTHENTICATED" || message.contains("Unauthorized", true) || message.contains("not authenticated", true)) 401 else response.status.value
            val details = first["extensions"]?.jsonObject?.get("details") as? JsonObject
            return Result.failure(OpError(code, message, status = status, taskId = details?.get("taskId")?.jsonPrimitive?.content))
        }
        val data = json["data"] as? JsonObject ?: return Result.failure(OpError("graphql", "no data", status = response.status.value))
        return Result.success(data)
    }
}
