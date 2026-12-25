package openpost.contract

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WebLinksTest {
    private val server = "https://openpost.m42.cx"
    private val pid = "11111111-1111-4111-8111-111111111111"
    private val pubId = "22222222-2222-4222-8222-222222222222"
    private val vid = "33333333-3333-4333-8333-333333333333"
    private val aid = "44444444-4444-4444-8444-444444444444"
    private val revId = "55555555-5555-4555-8555-555555555555"
    private val noteId = "66666666-6666-4666-8666-666666666666"
    private val mediaId = "77777777-7777-4777-8777-777777777777"
    private val planId = "88888888-8888-4888-8888-888888888888"
    private val taskId = "99999999-9999-4999-8999-999999999999"
    private val topicId = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
    private val chunkId = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"

    @Test
    fun roundTripsAllCanonicalTargets() {
        val targets = listOf<WebTarget>(
            WebTarget.Projects(server),
            WebTarget.Home(server, pid),
            WebTarget.Review(server, pid),
            WebTarget.Publication(server, pid, pubId),
            WebTarget.Publication(server, pid, pubId, variantId = vid),
            WebTarget.Publication(server, pid, pubId, variantId = vid, accountId = aid, revisionId = revId),
            WebTarget.Publication(server, pid, pubId, variantId = vid, revisionId = revId, view = "history"),
            WebTarget.VideoEdits(server, pid, pubId, vid, revisionId = revId, t = 12.5, noteId = noteId),
            WebTarget.ImageMarks(server, pid, pubId, vid, imageId = mediaId, noteId = noteId),
            WebTarget.Tasks(server, pid, view = "list", status = "claimed"),
            WebTarget.Tasks(server, pid, view = "board", status = "failed"),
            WebTarget.Task(server, pid, taskId),
            WebTarget.TaskNew(server, pid),
            WebTarget.ContentBoard(server, pid),
            WebTarget.ContentCalendar(server, pid, scale = "week", date = "2026-12-25"),
            WebTarget.Published(server, pid),
            WebTarget.Published(server, pid, variantId = vid),
            WebTarget.Media(server, pid),
            WebTarget.Media(server, pid, mediaId = mediaId),
            WebTarget.Plans(server, pid),
            WebTarget.Plans(server, pid, planId = planId),
            WebTarget.Accounts(server, pid),
            WebTarget.Accounts(server, pid, accountId = aid),
            WebTarget.Audiences(server, pid),
            WebTarget.PostTypes(server, pid),
            WebTarget.Topics(server, pid),
            WebTarget.Topics(server, pid, topicId = topicId),
            WebTarget.Chunks(server, pid),
            WebTarget.Chunks(server, pid, chunkId = chunkId),
            WebTarget.Settings(server, pid),
            WebTarget.Notifications(server, pid, all = true),
            WebTarget.Agents(server),
            WebTarget.Profile(server),
            WebTarget.Assistant(server, conversationId = "conv-123"),
        )
        for (target in targets) {
            val url = WebLinks.url(server, target)
            val parsed = WebLinks.parse(url)
            assertEquals(target, parsed, "round-trip failed for $url")
        }
    }

    @Test
    fun preservesFractionalTimestampAndParsesModelPairsInsideReview() {
        val videoUrl = "$server/project/$pid/review/publication/$pubId/variant/$vid/revision/$revId/note/$noteId?video=1&t=12.5"
        val video = assertIs<WebTarget.VideoEdits>(WebLinks.parse(videoUrl))
        assertEquals(12.5, video.t)
        assertEquals(revId, video.revisionId)
        assertEquals(noteId, video.noteId)

        val jump = assertIs<AppJump.VideoEditor>(WebLinks.toAppJump(video, "c1", server))
        assertEquals(12.5, jump.config.t)
        assertEquals(revId, jump.config.revId)
        assertEquals(noteId, jump.config.note)
        assertTrue(jump.config.linked)

        val reviewPub = WebLinks.parse("$server/project/$pid/review/publication/$pubId/variant/$vid")
        assertEquals(WebTarget.Publication(server, pid, pubId, variantId = vid), reviewPub)

        val revConfig = OpLinks.videoEditorConfig(mapOf("conn" to "c1", "project" to pid, "pub" to pubId, "net" to vid, "t" to "12.5", "revId" to revId))
        assertEquals(12.5, revConfig.t)
        assertEquals(revId, revConfig.revId)
        assertTrue("t=12.5" in OpLinks.edits(revConfig))
    }

    @Test
    fun classifiesWebOnlyAndLegacyNumericUrlsAsWebOnly() {
        val webOnlyUrls = listOf(
            "$server/project/$pid/notes?path=plan.md",
            "$server/project/$pid/consult?thread=abc",
            "$server/project/$pid/publication/new",
            "$server/project/12/publication/34",
            "$server/project/12/review",
            "$server/p/1/publications/12",
            "$server/profile/app",
            "$server/login?next=/",
            "$server/auth/logout",
            "$server/admin",
            "$server/api/mobile/about",
            "$server/graphql",
            "$server/mcp",
            "$server/.well-known/apple-app-site-association",
            "$server/project/$pid/unknown-screen",
        )
        for (u in webOnlyUrls) {
            val target = WebLinks.parse(u)
            assertIs<WebTarget.WebOnly>(target, "expected WebOnly for $u, got $target")
            assertNull(WebLinks.toAppJump(target, "c1", server))
        }
    }

    @Test
    fun rejectsNonHttpAndMalformedUrls() {
        assertNull(WebLinks.parse("openpost://app/openpost/open?at=projects"))
        assertNull(WebLinks.parse("javascript:alert(1)"))
        assertNull(WebLinks.parse("//evil.example/project/$pid"))
        assertNull(WebLinks.parse("tasks"))
        assertNull(WebLinks.parse(""))
    }

    @Test
    fun formatsTimestampsWithoutTrailingZero() {
        assertEquals("0", WebLinks.formatTimeParam(0.0))
        assertEquals("12", WebLinks.formatTimeParam(12.0))
        assertEquals("12.5", WebLinks.formatTimeParam(12.5))
        assertEquals("13", WebLinks.formatTimeParam(12.96))
    }
}
