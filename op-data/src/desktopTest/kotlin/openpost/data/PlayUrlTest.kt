package openpost.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The link for watching: the light copy from a server that has it, the original from one that never heard of it. */
class PlayUrlTest {
    private val asked = mutableListOf<String>()

    private suspend fun client(play: Pair<HttpStatusCode, String>): Pair<OpClient, String> {
        val http = HttpClient(
            MockEngine { req ->
                val path = req.url.encodedPath
                val (status, text) = when {
                    path.endsWith("/auth/challenge") -> HttpStatusCode.OK to """{"result":{"task":null}}"""
                    path.endsWith("/auth/login") -> HttpStatusCode.OK to """{"result":{"token":"opm_abc","user":{"id":7,"name":"Анна"}}}"""
                    path.endsWith("/url") -> {
                        val variant = req.url.parameters["variant"]
                        asked += variant ?: "-"
                        if (variant == "play") play else HttpStatusCode.OK to """{"result":{"path":"/media/m1?sig=o","expiresAt":"2026-12-23T10:10:00.000Z"}}"""
                    }
                    else -> HttpStatusCode.NotFound to "{}"
                }
                respond(text, status, headersOf(HttpHeaders.ContentType, "application/json"))
            },
        ) { expectSuccess = false }
        val session = Session(MemorySessionStore(), MobileApi(http), "Test", "test")
        val c = session.login("https://post.example.com", "anna@example.com", "secret").getOrThrow()
        return OpClient(session, http) to c.id
    }

    @Test
    fun theLightCopyWhenTheServerHasIt() = runTest {
        val (client, conn) = client(HttpStatusCode.OK to """{"result":{"path":"/media/m1/preview?sig=p","expiresAt":"2026-12-23T11:00:00.000Z","variant":"preview"}}""")
        val link = client.playUrl(conn, "m1").getOrThrow()
        assertEquals(PlayLink("https://post.example.com/media/m1/preview?sig=p", "2026-12-23T11:00:00.000Z", light = true), link)
        assertEquals(listOf("play"), asked)
    }

    @Test
    fun anOlderServerGivesTheOriginalAndIsNotAskedTwice() = runTest {
        val (client, conn) = client(HttpStatusCode.BadRequest to """{"error":{"code":"invalid","message":"variant: original | preview | storyboard","retryable":false}}""")
        repeat(2) {
            val link = client.playUrl(conn, "m1").getOrThrow()
            assertEquals("https://post.example.com/media/m1?sig=o", link.url)
            assertFalse(link.light)
        }
        assertEquals(listOf("play", "-", "-"), asked)
    }

    @Test
    fun anotherFailureIsAFailureNotAnOlderServer() = runTest {
        val (client, conn) = client(HttpStatusCode.NotFound to """{"error":{"code":"not_found","message":"Не найдено","retryable":false}}""")
        assertTrue(client.playUrl(conn, "m1").isFailure)
        assertEquals(listOf("play"), asked)
    }
}
