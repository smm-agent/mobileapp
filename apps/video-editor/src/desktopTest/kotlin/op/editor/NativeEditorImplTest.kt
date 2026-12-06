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

    private val media = """{"id":"m1","kind":"video","mimeType":"video/mp4","av":{"durationSec":30,"width":1080,"height":1920,
        "storyboard":{"url":"/media/m1/storyboard.jpg","intervalSec":2,"count":15,"cols":5,"rows":3,"tileW":160,"tileH":90}},
        "waveform":{"bucketSec":0.5,"peaks":[0.1,0.8,0.4]}}"""
    /** The older cut, of version 1. */
    private val older = """{"id":"m0","kind":"video","mimeType":"video/mp4","av":{"durationSec":28}}"""
    /** The agent's edit data of version 2: stored as a string on some servers. */
    private val edit = """"{\"scenes\":[{\"start\":0,\"end\":4.5,\"label\":\"Вступление\"},{\"start\":4.5,\"end\":30,\"label\":\"Город\"}],\"subtitles\":[{\"start\":1,\"end\":3,\"text\":\"Привет\"}]}""""
    private val variant = """{"id":"var1","publicationId":"pub1","publication":{"id":"pub1","name":"Весенний ролик","projectId":"p1"},
        "status":"pending_review","media":[$media],
        "revisions":[{"id":"r1","variantId":"var1","number":1,"authorType":"agent","media":[$older]},
                     {"id":"r2","variantId":"var1","number":2,"authorType":"agent","video":$edit,"media":[$media]}]}"""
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

    @Test
    fun theTimelineHasTheSitesTracksAndEditsOfOtherCutsAsGhosts() {
        notes += """{"id":"n3","variantId":"var1","revisionId":"r1","mediaId":"m0","kind":"text","startSec":2,"text":"Заголовок","status":"open"}"""
        notes += """{"id":"n4","variantId":"var1","revisionId":"r2","mediaId":"m1","kind":"audio","startSec":20,"assetMediaId":"a1",
            "asset":{"id":"a1","name":"music.mp3","kind":"audio","mimeType":"audio/mpeg","url":"/media/a1.mp3","av":{"durationSec":4}},"status":"open"}"""
        notes += """{"id":"n5","variantId":"var1","revisionId":"r1","mediaId":"m0","kind":"chunk","startSec":8,"endSec":9,"status":"done",
            "resolvedRevisionId":"r2","newStartSec":10,"newEndSec":12,"reply":"Готово"}"""
        editor { _, seen ->
            val s = until(seen, "the loaded variant") { it.videoUrl != null && it.notes.size == 4 }
            assertEquals(listOf("n3", "n1", "n5", "n4"), s.notes.map { it.id }, "in the order of time on this cut")
            // An edit of the older cut: on the timeline, faded and not to be changed; still counted as open.
            val ghost = s.notes.first { it.id == "n3" }
            assertTrue(ghost.ghost)
            assertEquals(false, ghost.canChange)
            assertEquals(false, ghost.canDelete)
            assertEquals(0xFF0EA5E9L, ghost.kindArgb)
            assertTrue(ghost.drawEndSec.isNaN(), "a moment")
            assertEquals(3, s.openCount, "«Отправить» counts the open edits as before")
            // Settled by the agent in this revision: where it moved to, not a ghost.
            val moved = s.notes.first { it.id == "n5" }
            assertEquals(false, moved.ghost)
            assertEquals(10.0, moved.startSec)
            assertEquals(12.0, moved.endSec)
            assertEquals(12.0, moved.drawEndSec)
            assertEquals("00:10–00:12", moved.span)
            assertEquals(0xFFEC4899L, moved.kindArgb)
            // A sound without an end lasts as long as its file.
            val sound = s.notes.first { it.id == "n4" }
            assertEquals(false, sound.ghost)
            assertTrue(sound.endSec.isNaN())
            assertEquals(24.0, sound.drawEndSec)
            assertEquals(0xFFF97316L, sound.kindArgb)
            assertEquals("/media/a1.mp3", sound.assetUrl)
            assertEquals("music.mp3", sound.assetName)
            assertEquals(0xFF8B5CF6L, s.notes.first { it.id == "n1" }.kindArgb)
            // The tracks.
            assertEquals(listOf(NativeSpan(0.0, 4.5, "Вступление"), NativeSpan(4.5, 30.0, "Город")), s.scenes)
            assertEquals(listOf(NativeSpan(1.0, 3.0, "Привет")), s.subtitles)
            assertEquals(NativeStoryboard("/media/m1/storyboard.jpg", 2.0, 15, 5, 3, 160, 90), s.storyboard)
            assertEquals(listOf(0.1f, 0.8f, 0.4f), s.waveformPeaks.toList())
            assertEquals(0.5, s.waveformBucketSec)
            val arrays = seen.map { it.waveformPeaks }.filter { it.isNotEmpty() }
            assertTrue(arrays.all { it === arrays.first() }, "one array per waveform, so equal snapshots stay equal")
        }
    }

    @Test
    fun anOlderVersionShowsItsOwnEditsAndTheNewerOnesAsGhosts() {
        notes += """{"id":"n3","variantId":"var1","revisionId":"r1","mediaId":"m0","kind":"text","startSec":2,"text":"Заголовок","status":"open"}"""
        editor { e, seen ->
            until(seen, "the loaded variant") { it.notes.size == 2 }
            e.showVersion(1)
            val s = until(seen, "version 1") { it.versionLabel == "Версия 1" && it.notes.size == 2 }
            assertEquals(false, s.notes.first { it.id == "n3" }.ghost)
            assertTrue(s.notes.first { it.id == "n1" }.ghost)
            assertTrue(s.scenes.isEmpty() && s.subtitles.isEmpty() && s.storyboard == null, "version 1 has no edit data nor frames")
        }
    }
}
