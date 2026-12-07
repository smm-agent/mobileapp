package openpost.data

import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertTrue

/** Every query the screens use, against the local dev server: a field the schema does not have fails here. */
class LiveQueriesTest {
    private val live = System.getenv("OPENPOST_LIVE") == "1"
    private val http = opHttpClient()
    private val session = Session(MemorySessionStore(), MobileApi(http), "Live test", "desktop")
    private val client = OpClient(session, http)

    private fun live(block: suspend (conn: String, project: String) -> Unit) {
        if (!live) return println("skipped: set OPENPOST_LIVE=1 with the dev servers running")
        runBlocking {
            val c = session.login("http://localhost:17280", "anna@example.com", "anna-dev-2026").getOrThrow()
            val project = client.query(c.id, "query { projects { id name } }").getOrThrow().toString()
                .let { Regex("\"id\":\"([^\"]+)\",\"name\":\"RestoApp\"").find(it)!!.groupValues[1] }
            try {
                block(c.id, project)
            } finally {
                session.remove(c.id)
            }
        }
    }

    @Test
    fun tasksQuestionsAndNotifications() = live { conn, p ->
        val tasks = client.tasks(conn, p).getOrThrow()
        assertTrue(tasks.items.isNotEmpty())
        client.task(conn, tasks.items.first().id).getOrThrow()
        assertTrue(client.openQuestions(conn).getOrThrow().isNotEmpty())
        assertTrue(client.notifications(conn).getOrThrow().isNotEmpty())
    }

    @Test
    fun contentPlansMediaAndNotes() = live { conn, p ->
        client.calendar(conn, p, "2026-11-01T00:00:00Z", "2027-01-01T00:00:00Z").getOrThrow()
        assertTrue(client.publications(conn, p).getOrThrow().items.isNotEmpty())
        assertTrue(client.variants(conn, p, listOf("published")).getOrThrow().items.isNotEmpty())
        assertTrue(client.contentPlans(conn, p).getOrThrow().isNotEmpty())
        assertTrue(client.media(conn, p).getOrThrow().items.isNotEmpty())
        val video = client.reviewQueue(conn, p).getOrThrow().groups.flatMap { it.variants }.first { it.video != null }
        assertTrue(client.videoNotes(conn, video.id).getOrThrow().isNotEmpty())
        // The editor's variant: frames, sound and the agent's edit data of every revision.
        val editing = client.variantForEditing(conn, video.id).getOrThrow()
        assertTrue(editing.revisions.isNotEmpty())
        editing.revisions.forEach { it.edit }
    }

    @Test
    fun directories() = live { conn, p ->
        assertTrue(client.accounts(conn, p).getOrThrow().isNotEmpty())
        assertTrue(client.topics(conn, p).getOrThrow().isNotEmpty())
        assertTrue(client.audiences(conn, p).getOrThrow().isNotEmpty())
        assertTrue(client.postTypes(conn, p).getOrThrow().isNotEmpty())
        val chunks = client.chunks(conn, p).getOrThrow()
        client.chunk(conn, chunks.first().id).getOrThrow()
        assertTrue(client.workers(conn).getOrThrow().isNotEmpty())
    }

    @Test
    fun editingTheTextKeepsTheFiles() = live { conn, p ->
        val v = client.reviewQueue(conn, p).getOrThrow().groups.flatMap { it.variants }.first { it.mediaIds.isNotEmpty() }
        val saved = client.saveRevision(conn, v.id, v.content + " ", v.mediaIds, null, "test").getOrThrow()
        assertTrue(saved.revision.mediaIds == v.mediaIds && saved.variant.mediaIds == v.mediaIds, "the files went along")
    }

    @Test
    fun aChangeOnTheServerArrivesOnTheLiveStream() = live { conn, p ->
        val video = client.reviewQueue(conn, p).getOrThrow().groups.flatMap { it.variants }.first()
        kotlinx.coroutines.coroutineScope {
            val heard = async { withTimeout(20_000) { client.live(conn).first() } }
            delay(1_500)
            client.comment(conn, video.id, "проверка живых обновлений").getOrThrow()
            heard.await()
        }
    }
}
