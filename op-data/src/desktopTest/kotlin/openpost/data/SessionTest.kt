package openpost.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SessionTest {
    private val json = headersOf(HttpHeaders.ContentType, "application/json")
    val calls = mutableListOf<String>()

    private fun http(handler: (path: String, body: String, auth: String?) -> Pair<HttpStatusCode, String>) = HttpClient(
        MockEngine { req ->
            val body = req.body.toByteArray().decodeToString()
            calls += req.method.value + " " + req.url.encodedPath
            val (status, text) = handler(req.url.encodedPath, body, req.headers[HttpHeaders.Authorization])
            respond(text, status, json)
        },
    ) { expectSuccess = false }

    private val server = http { path, body, auth ->
        when (path) {
            "/api/mobile/auth/challenge" -> HttpStatusCode.OK to """{"result":{"task":null}}"""
            "/api/mobile/auth/login" ->
                if ("secret" in body) HttpStatusCode.OK to """{"result":{"token":"opm_abc","user":{"id":7,"name":"Анна","email":"anna@example.com","isAdministrator":true}}}"""
                else HttpStatusCode.Unauthorized to """{"error":{"code":"invalid_credentials","message":"Неверная почта или пароль","retryable":false}}"""
            "/api/mobile/auth/logout" -> HttpStatusCode.OK to """{"result":{"ok":true}}"""
            "/graphql" -> if (auth == "Bearer opm_abc") HttpStatusCode.OK to """{"data":{"projects":[{"id":"p1","name":"RestoApp","counters":{"pendingReview":3}}]}}"""
                else HttpStatusCode.Unauthorized to """{"errors":[{"message":"Unauthorized"}]}"""
            else -> HttpStatusCode.NotFound to "{}"
        }
    }

    @Test
    fun aPasswordGivesAConnectionAndTheTokenStaysInTheStore() = runTest {
        val store = MemorySessionStore()
        val s = Session(store, MobileApi(server), "Test", "test")
        val c = s.login("localhost:17280/", "anna@example.com", "secret").getOrThrow()
        assertEquals("https://localhost:17280", c.server, "a bare host gets https and loses the slash")
        assertEquals("Анна", c.userName)
        assertEquals("admin", c.role)
        assertEquals("7", c.userId)
        assertEquals("opm_abc", store.tokens[c.id])
        assertTrue(store.list!!.contains(c.id))
        assertFalse(store.list!!.contains("opm_abc"), "the token is never in the list")
    }

    @Test
    fun aWrongPasswordIsTheServersMessage() = runTest {
        val s = Session(MemorySessionStore(), MobileApi(server), "Test", "test")
        val e = s.login("http://localhost:17280", "anna@example.com", "nope").exceptionOrNull() as OpError
        assertEquals("invalid_credentials", e.code)
        assertEquals("Неверная почта или пароль", e.message)
        assertTrue(s.connections.value.isEmpty())
    }

    @Test
    fun theSameAccountAgainIsTheSameConnection() = runTest {
        val s = Session(MemorySessionStore(), MobileApi(server), "Test", "test")
        val a = s.login("http://localhost:17280", "anna@example.com", "secret", title = "Основной").getOrThrow()
        val b = s.login("http://localhost:17280", "anna@example.com", "secret").getOrThrow()
        assertEquals(a.id, b.id)
        assertEquals("Основной", b.title)
        assertEquals(1, s.connections.value.size)
    }

    @Test
    fun removingSignsOutOnTheServerAndForgets() = runTest {
        val store = MemorySessionStore()
        val s = Session(store, MobileApi(server), "Test", "test")
        val c = s.login("http://localhost:17280", "anna@example.com", "secret").getOrThrow()
        s.remove(c.id)
        assertTrue("POST /api/mobile/auth/logout" in calls)
        assertNull(store.tokens[c.id])
        assertTrue(s.connections.value.isEmpty())
    }

    @Test
    fun aRefusedTokenMarksTheConnectionNotTheApp() = runTest {
        val store = MemorySessionStore()
        val s = Session(store, MobileApi(server), "Test", "test")
        val c = s.login("http://localhost:17280", "anna@example.com", "secret").getOrThrow()
        val client = OpClient(s, server)
        val ok = client.query(c.id, "query { projects { id } }").getOrThrow()
        assertTrue("projects" in ok)
        store.tokens[c.id] = "opm_revoked"
        val e = client.query(c.id, "query { projects { id } }").exceptionOrNull() as OpError
        assertTrue(e.unauthorized)
        assertFalse(s.connections.value.single().signedIn, "shown as «Нужен вход»")
    }

    @Test
    fun anUnreachableServerIsMarkedAndComesBack() = runTest {
        val store = MemorySessionStore()
        var down = false
        val flaky = HttpClient(MockEngine { req ->
            if (down) throw java.net.ConnectException("refused")
            val path = req.url.encodedPath
            if (path.endsWith("/challenge")) respond("""{"result":{"task":null}}""", HttpStatusCode.OK, json)
            else if (path.endsWith("/login")) respond("""{"result":{"token":"opm_abc","user":{"id":"7"}}}""", HttpStatusCode.OK, json)
            else respond("""{"data":{"projects":[]}}""", HttpStatusCode.OK, json)
        }) { expectSuccess = false }
        val s = Session(store, MobileApi(flaky), "Test", "test")
        val c = s.login("http://localhost:17280", "a", "b").getOrThrow()
        val client = OpClient(s, flaky)
        down = true
        assertTrue((client.query(c.id, "query { projects { id } }").exceptionOrNull() as OpError).unreachable)
        assertFalse(s.connections.value.single().reachable)
        down = false
        client.query(c.id, "query { projects { id } }").getOrThrow()
        assertTrue(s.connections.value.single().reachable)
    }
}
