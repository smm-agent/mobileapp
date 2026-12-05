package openpost.data

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.readRawBytes
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Against the LOCAL dev servers of `devtools/mobile-dev/run.sh` (test data, test passwords). Runs only with
 * `OPENPOST_LIVE=1`; without it every test returns at once.
 */
class LiveServerTest {
    private val live = System.getenv("OPENPOST_LIVE") == "1"
    private val main = "http://localhost:17280"
    private val second = "http://localhost:17281"

    private val http = opHttpClient()
    private val session = Session(MemorySessionStore(), MobileApi(http), "Live test", "desktop")
    private val client = OpClient(session, http)

    private fun live(block: suspend () -> Unit) {
        if (!live) return println("skipped: set OPENPOST_LIVE=1 with the dev servers running")
        runBlocking { block() }
    }

    @Test
    fun aPasswordSignsInThroughTheCaptchaAndReadsTheProjects() = live {
        assertTrue(session.about(main).getOrThrow().captcha, "the main dev server asks for the captcha")
        val c = session.login(main, "anna@example.com", "anna-dev-2026").getOrThrow()
        val projects = client.query(c.id, "query { projects { name } }").getOrThrow().toString()
        assertTrue("RestoApp" in projects)
        assertTrue("Кофейня" !in projects, "Bob's project is not Anna's")
        session.remove(c.id)
    }

    @Test
    fun aWrongPasswordIsRefusedInTheServersWords() = live {
        val e = session.login(second, "anna@example.com", "wrong").exceptionOrNull() as OpError
        assertEquals("invalid_credentials", e.code)
    }

    @Test
    fun twoServersAreTwoConnections() = live {
        val a = session.login(main, "anna@example.com", "anna-dev-2026", title = "Основной").getOrThrow()
        val b = session.login(second, "anna@example.com", "anna-second-2026", title = "Агентство").getOrThrow()
        assertEquals(2, session.connections.value.size)
        assertTrue("RestoApp" in client.query(a.id, "query { projects { name } }").getOrThrow().toString())
        assertTrue("Пекарня" in client.query(b.id, "query { projects { name } }").getOrThrow().toString())
        session.remove(a.id)
        session.remove(b.id)
    }

    @Test
    fun theQueueReadsAndAVideoOpensByASignedLinkWithRange() = live {
        val c = session.login(main, "anna@example.com", "anna-dev-2026").getOrThrow()
        val project = client.query(c.id, "query { projects { id name } }").getOrThrow().toString()
            .let { Regex("\"id\":\"([^\"]+)\",\"name\":\"RestoApp\"").find(it)!!.groupValues[1] }
        val queue = client.reviewQueue(c.id, project).getOrThrow()
        assertTrue(queue.total > 0)
        val variant = queue.groups.flatMap { it.variants }.first { it.video != null }
        assertTrue(client.publication(c.id, variant.publicationId).getOrThrow().variants.isNotEmpty())
        assertTrue(client.variant(c.id, variant.id).getOrThrow().revisions.isNotEmpty())
        val url = client.mediaUrl(c.id, variant.video!!.id).getOrThrow()
        assertTrue(url.startsWith(main) && "sig=" in url)
        val part = http.get(url) { header(HttpHeaders.Range, "bytes=0-99") }
        assertEquals(206, part.status.value)
        assertEquals(100, part.readRawBytes().size)
        session.remove(c.id)
        assertEquals(401, http.get(url).status.value, "the link dies with the device")
    }
}
