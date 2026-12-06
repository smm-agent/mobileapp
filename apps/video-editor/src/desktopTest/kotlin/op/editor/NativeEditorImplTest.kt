package op.editor

import cx.m42.superizer.testing.FakeAppRuntime
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.Json
import openpost.contract.VideoEditorConfig
import openpost.data.MemorySessionStore
import openpost.data.MobileApi
import openpost.data.OpClient
import openpost.data.Session
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The editor iosApp's UIKit screen drives, against a server of one variant with one edit. */
class NativeEditorImplTest {
    private val json = headersOf(HttpHeaders.ContentType, "application/json")
    private val mutations = mutableListOf<String>()

    private val media = """{"id":"m1","kind":"video","mimeType":"video/mp4","av":{"durationSec":30,"width":1080,"height":1920}}"""
    private val variant = """{"id":"var1","publicationId":"pub1","publication":{"id":"pub1","name":"Весенний ролик","projectId":"p1"},
        "status":"pending_review","media":[$media],
        "revisions":[{"id":"r1","variantId":"var1","number":1,"authorType":"agent","media":[$media]},
                     {"id":"r2","variantId":"var1","number":2,"authorType":"agent","media":[$media]}]}"""
    private var notes = mutableListOf(
        """{"id":"n1","variantId":"var1","mediaId":"m1","kind":"comment","startSec":3.5,"endSec":6,"text":"Убрать логотип","props":{"x":40,"y":50,"w":20,"h":10},"status":"open"}""",
    )

    private val http = HttpClient(
        MockEngine { req ->
            val path = req.url.encodedPath
            val body = req.body.toByteArray().decodeToString()
            when {
                path == "/api/mobile/auth/challenge" -> respond("""{"result":{"task":null}}""", HttpStatusCode.OK, json)
                path == "/api/mobile/auth/login" -> respond("""{"result":{"token":"opm_t","user":{"id":"7","name":"Анна"}}}""", HttpStatusCode.OK, json)
                path == "/api/mobile/media/m1/url" -> respond("""{"result":{"path":"/media/m1.mp4?sig=1"}}""", HttpStatusCode.OK, json)
                path == "/graphql" -> {
                    val query = Json.parseToJsonElement(body).jsonObject["query"]!!.jsonPrimitive.content
                    val answer = when {
                        "addVideoNote" in query -> {
                            mutations += body
                            val note = """{"id":"n2","variantId":"var1","mediaId":"m1","kind":"comment","startSec":0,"text":"Короче","status":"open"}"""
                            notes += note
                            """{"addVideoNote":$note}"""
                        }
                        "videoNotes" in query -> """{"videoNotes":[${notes.joinToString(",")}]}"""
                        "variant(" in query -> """{"variant":$variant}"""
                        else -> "{}"
                    }
                    respond("""{"data":$answer}""", HttpStatusCode.OK, json)
                }
                // The live stream: none, it is retried later.
                else -> respond("{}", HttpStatusCode.NotFound, json)
            }
        },
    ) { expectSuccess = false }

    private fun editor(test: suspend CoroutineScope.(NativeEditorImpl, MutableList<NativeEditorSnapshot>) -> Unit) = runBlocking {
        val scope = CoroutineScope(coroutineContext + Job())
        try {
            val session = Session(MemorySessionStore(), MobileApi(http), "Test", "test")
            val conn = session.login("http://localhost:17280", "anna@example.com", "x").getOrThrow()
            val runtime = FakeAppRuntime(scope = scope)
            runtime.provide(OpClient.Key, OpClient(session, http))
            val instance = VideoEditorApp().launch(runtime, VideoEditorConfig(conn = conn.id, project = "p1", pub = "pub1", net = "var1")) as VideoEditorInstance
            val editor = NativeEditorImpl(instance)
            val seen = mutableListOf<NativeEditorSnapshot>()
            editor.observe { seen += it }
            test(editor, seen)
            editor.stop()
        } finally {
            scope.cancel()
        }
    }

    private suspend fun until(seen: List<NativeEditorSnapshot>, what: String, ok: (NativeEditorSnapshot) -> Boolean): NativeEditorSnapshot {
        runCatching { withTimeout(5_000) { while (seen.lastOrNull()?.let(ok) != true) delay(10) } }
        return seen.lastOrNull()?.takeIf(ok) ?: error("never got $what; last: ${seen.lastOrNull()}")
    }

    @Test
    fun theSnapshotAfterLoadHasTheTitleTheLinkAndTheEdits() = editor { _, seen ->
        val s = until(seen, "the loaded variant") { it.videoUrl != null && it.notes.isNotEmpty() }
        assertEquals("Весенний ролик", s.title)
        assertEquals("http://localhost:17280/media/m1.mp4?sig=1", s.videoUrl)
        assertEquals("Версия 2", s.versionLabel)
        assertEquals(30.0, s.durationSec)
        assertEquals(1080, s.videoWidth)
        assertEquals(1920, s.videoHeight)
        assertTrue(s.editable)
        assertTrue(s.canSend)
        assertEquals(1, s.openCount)
        val n = s.notes.single()
        assertEquals("n1", n.id)
        assertEquals("Убрать логотип", n.title)
        assertEquals("00:03–00:06", n.span)
        assertTrue(n.hasArea)
        assertEquals(40.0, n.x)
        assertEquals(0xFFF5A524L, n.argb)
        assertEquals(listOf(2, 1), s.versions.map { it.number })
        assertEquals("ru", s.lang)
    }

    @Test
    fun beginTextAndSaveAddTheEdit() = editor { e, seen ->
        until(seen, "the loaded variant") { it.notes.isNotEmpty() }
        e.begin("comment")
        val opened = until(seen, "the draft") { it.draft != null && it.view == "new" }
        assertEquals(false, opened.draft!!.ready)
        assertTrue(opened.draft!!.endSec.isNaN(), "a moment, not a span")
        e.setDraftText("Короче")
        assertTrue(until(seen, "a ready draft") { it.draft?.ready == true }.draft!!.text == "Короче")
        e.save()
        val saved = until(seen, "the saved edit") { it.notes.size == 2 && it.draft == null }
        assertEquals(1, mutations.size)
        assertTrue("Короче" in mutations.single(), mutations.single())
        assertEquals("n2", saved.selectedId)
        assertNull(saved.view)
        assertTrue(saved.canUndo)
        assertTrue(saved.toasts.any { it.title == "Правка добавлена" }, "the toast comes in the snapshot")
    }

    @Test
    fun viewSelectionAndPlayerReachTheObserver() = editor { e, seen ->
        until(seen, "the loaded variant") { it.notes.isNotEmpty() }
        e.setView("list")
        assertEquals("list", until(seen, "the list") { it.view == "list" }.view)
        e.select("n1")
        val chosen = until(seen, "the chosen edit") { it.selectedId == "n1" }
        assertNull(chosen.view)
        assertEquals(3.5, chosen.positionSec, "choosing an edit takes the player to it")
        e.setView(null)
        e.seek(12.0)
        until(seen, "the new position") { it.positionSec == 12.0 }
        e.playerReport(13.0, 30.0, true, null)
        until(seen, "the player's report") { it.positionSec == 13.0 && it.playing }
        assertNotNull(e.shareLink().takeIf { "note=n1" in it || "n1" in it }, e.shareLink())
    }
}
