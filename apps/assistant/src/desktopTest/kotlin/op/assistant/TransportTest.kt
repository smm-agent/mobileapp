package op.assistant

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.client.plugins.HttpTimeout
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The shipped transport against a stand-in for the server's door (`/api/mobile/assistant/agent`): what goes on the
 * wire — the device's token and nothing else — and how the door's answers become the chat's.
 */
class TransportTest {
    private val json = headersOf(HttpHeaders.ContentType, "application/json")
    private val sse = headersOf(HttpHeaders.ContentType, "text/event-stream")

    private class Door(val requests: MutableList<HttpRequestData> = mutableListOf())

    private fun transport(
        token: String? = "opm_abc",
        lang: String? = "ru",
        address: String = "https://post.example/",
        door: Door = Door(),
        handler: MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): Pair<AdminizerAgentTransport, Door> {
        val engine = MockEngine { request -> door.requests += request; handler(request) }
        val client = HttpClient(engine) { install(HttpTimeout) }
        return AdminizerAgentTransport(address = { address }, client = client, token = { token }, lang = lang) to door
    }

    @Test
    fun `every call carries the device token and no cookie, on the door's path`() = runTest {
        val (t, door) = transport { respond("""{"state":"ready","schema":{"title":"A"}}""", HttpStatusCode.OK, json) }
        assertTrue(t.status().ready)
        t.conversations().also { }
        val first = door.requests.first()
        assertEquals("https://post.example/api/mobile/assistant/agent/status", first.url.toString())
        assertEquals("Bearer opm_abc", first.headers[HttpHeaders.Authorization])
        assertNull(first.headers[HttpHeaders.Cookie], "a browser could not send one")
        assertEquals("ru", first.headers[HttpHeaders.AcceptLanguage])
        assertTrue(door.requests.all { it.headers[HttpHeaders.Cookie] == null && it.headers[HttpHeaders.Authorization] == "Bearer opm_abc" })
    }

    @Test
    fun `a run starts with the message and follows the stream the door names, with the token`() = runTest {
        val (t, door) = transport { request ->
            when {
                request.url.encodedPath.endsWith("/runs") -> respond(
                    """{"runId":"r1","stream":"/api/mobile/assistant/agent/runs/r1/stream"}""", HttpStatusCode.Accepted, json,
                )
                else -> respond(
                    "retry: 3000\n\nevent: connected\ndata: {\"runId\":\"r1\"}\n\n" +
                        "id: 0\nevent: agent\ndata: {\"type\":\"text.delta\",\"text\":\"При\"}\n\n" +
                        "id: 1\nevent: agent\ndata: {\"type\":\"done\",\"result\":\"Привет\"}\n\n" +
                        "id: 2\nevent: agent\ndata: {\"type\":\"done\"}\n\n",
                    HttpStatusCode.OK, sse,
                )
            }
        }
        val events = t.run("привет").toList()
        assertEquals(listOf(AgentEvent.TextDelta("При"), AgentEvent.AgentDone("Привет"), AgentEvent.RunDone), events)
        val start = door.requests[0]
        assertEquals("https://post.example/api/mobile/assistant/agent/runs", start.url.toString())
        assertTrue(start.body.toString().isNotEmpty())
        val stream = door.requests[1]
        assertEquals("https://post.example/api/mobile/assistant/agent/runs/r1/stream", stream.url.toString())
        assertEquals("Bearer opm_abc", stream.headers[HttpHeaders.Authorization])
        assertEquals("text/event-stream", stream.headers[HttpHeaders.Accept])
        assertNull(stream.headers[HttpHeaders.Cookie])
    }

    @Test
    fun `a stream given as a path of the agent's base is read under the door`() = runTest {
        val (t, door) = transport { request ->
            if (request.url.encodedPath.endsWith("/runs")) respond("""{"runId":"r2","stream":"/runs/r2/stream"}""", HttpStatusCode.Accepted, json)
            else respond("id: 0\nevent: agent\ndata: {\"type\":\"done\"}\n\n", HttpStatusCode.OK, sse)
        }
        assertEquals(listOf(AgentEvent.RunDone), t.run("x").toList())
        assertEquals("https://post.example/api/mobile/assistant/agent/runs/r2/stream", door.requests[1].url.toString())
    }

    @Test
    fun `the door's refusals keep their status and the server's words`() = runTest {
        fun refusing(status: HttpStatusCode, body: String) = transport { respond(body, status, json) }.first
        val signedOut = assertFailsWith<AssistantException> {
            refusing(HttpStatusCode.Unauthorized, """{"error":{"code":"unauthorized","message":"Войдите снова","retryable":false}}""").status()
        }
        assertEquals(401, signedOut.status)
        assertTrue(signedOut.signedOut)
        val forbidden = assertFailsWith<AssistantException> {
            refusing(HttpStatusCode.Forbidden, """{"error":{"code":"forbidden","message":"Попросите администратора добавить вас в группу «OpenPost users»","retryable":false}}""").status()
        }
        assertEquals(403, forbidden.status)
        assertEquals("Попросите администратора добавить вас в группу «OpenPost users»", forbidden.message)
        // The agent's own refusals are `{error: "words"}`.
        val agent = assertFailsWith<AssistantException> {
            refusing(HttpStatusCode.BadRequest, """{"error":"Create or select another conversation before deleting this one"}""").delete("c1")
        }
        assertEquals("Create or select another conversation before deleting this one", agent.message)
        // A server that predates the door: its catch-all.
        assertEquals(404, assertFailsWith<AssistantException> { refusing(HttpStatusCode.NotFound, "{}").status() }.status)
    }

    @Test
    fun `without a token nothing is sent and the call is a sign-out`() = runTest {
        val (t, door) = transport(token = null) { respond("{}", HttpStatusCode.OK, json) }
        val e = assertFailsWith<AssistantException> { t.status() }
        assertEquals(401, e.status)
        assertTrue(door.requests.isEmpty())
    }

    @Test
    fun `a refusal on the stream is the same refusal`() = runTest {
        val (t, _) = transport { request ->
            if (request.url.encodedPath.endsWith("/runs")) respond("""{"runId":"r3","stream":"/api/mobile/assistant/agent/runs/r3/stream"}""", HttpStatusCode.Accepted, json)
            else respond("""{"error":{"code":"unauthorized","message":"Войдите снова"}}""", HttpStatusCode.Unauthorized, json)
        }
        assertEquals(401, assertFailsWith<AssistantException> { t.run("x").toList() }.status)
    }
}
