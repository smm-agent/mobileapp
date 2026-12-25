package op.assistant

import openpost.contract.AppJump
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/** The assistant's answers name the web's pages; the app opens its own screens for them, and never for anything else. */
class LinksTest {
    private val pid = "11111111-1111-4111-8111-111111111111"
    private val pubId = "22222222-2222-4222-8222-222222222222"
    private val vid = "33333333-3333-4333-8333-333333333333"
    private val taskId = "44444444-4444-4444-8444-444444444444"
    private val planId = "55555555-5555-4555-8555-555555555555"
    private val mediaId = "66666666-6666-4666-8666-666666666666"
    private val aid = "77777777-7777-4777-8777-777777777777"
    private val topicId = "88888888-8888-4888-8888-888888888888"
    private val chunkId = "99999999-9999-4999-8999-999999999999"

    private fun path(href: String, address: String = "https://post.example") = appPathOf(href, "c1", address)
    private fun jump(href: String, address: String = "https://post.example") = appJumpOf(href, "c1", address)

    @Test
    fun `the pages of the web prompt map to the screens of the app`() {
        assertEquals("c/c1/p/$pid/home", path("/project/$pid"))
        assertEquals("c/c1/p/$pid/review", path("/project/$pid/review"))
        assertEquals("c/c1/p/$pid/tasks?view=list", path("/project/$pid/tasks"))
        assertEquals("c/c1/p/$pid/tasks?view=board", path("/project/$pid/tasks?view=board"))
        assertEquals("c/c1/p/$pid/tasks/new", path("/project/$pid/tasks/new"))
        assertEquals("c/c1/p/$pid/tasks/$taskId", path("/project/$pid/task/$taskId"))
        assertEquals("c/c1/p/$pid/tasks", path("/project/$pid/content/board"))
        assertEquals("c/c1/p/$pid/tasks?view=calendar", path("/project/$pid/content/month"))
        assertEquals("c/c1/p/$pid/tasks?pf=out", path("/project/$pid/published"))
        assertEquals("c/c1/p/$pid/published/variant/$vid", path("/project/$pid/published/variant/$vid"))
        assertEquals("c/c1/p/$pid/plans/$planId", path("/project/$pid/plans/content-plan/$planId"))
        assertEquals("c/c1/p/$pid/media?item=$mediaId", path("/project/$pid/media/media-file/$mediaId"))
        assertEquals("c/c1/p/$pid/s/platforms/$aid", path("/project/$pid/accounts/account/$aid"))
        assertEquals("c/c1/p/$pid/s/themes/$topicId", path("/project/$pid/topics/topic/$topicId"))
        assertEquals("c/c1/p/$pid/s/chunks/$chunkId", path("/project/$pid/chunks/chunk/$chunkId"))
        assertEquals("c/c1/p/$pid/s/settings", path("/project/$pid/settings"))
        assertEquals("c/c1/p/$pid/pub/$pubId", path("/project/$pid/publication/$pubId"))
        assertEquals("c/c1/p/$pid/pub/$pubId/$vid", path("/project/$pid/publication/$pubId/variant/$vid"))
        assertEquals("c/c1/p/$pid/pub/$pubId/$vid?view=history", path("/project/$pid/publication/$pubId/variant/$vid/history"))
        assertEquals("agents?c=c1", path("/agents"))
        assertEquals("profile?c=c1", path("/profile"))
        assertEquals("projects", path("/"))
    }

    @Test
    fun `video, photo and assistant links open their dedicated apps`() {
        val video = assertIs<AppJump.VideoEditor>(jump("/project/$pid/publication/$pubId/variant/$vid?video=1&t=12.5"))
        assertEquals(12.5, video.config.t)
        val photo = assertIs<AppJump.PhotoEditor>(jump("/project/$pid/publication/$pubId/variant/$vid?tab=images&image=$mediaId"))
        assertEquals(mediaId, photo.config.media)
        val chat = assertIs<AppJump.Assistant>(jump("/assistant?c=conv-42"))
        assertEquals("conv-42", chat.config.c)
    }

    @Test
    fun `an absolute link to this server is its path, to another site nothing`() {
        assertEquals("c/c1/p/$pid/review", path("https://post.example/project/$pid/review"))
        assertEquals("c/c1/p/$pid/review", path("https://post.example/project/$pid/review", address = "https://post.example/"))
        assertNull(path("https://evil.example/project/$pid/review"))
        assertNull(path("https://post.example.evil.example/project/$pid/review"))
        assertNull(path("https://github.com/acme/repo/pull/7"))
    }

    @Test
    fun `web-only, legacy numeric and malformed links stay for the browser`() {
        assertNull(path("/project/12/publication/34"))
        assertNull(path("/project/$pid/notes"))
        assertNull(path("/project/$pid/consult"))
        assertNull(path("/profile/app"))
        assertNull(path("/project"))
        assertNull(path("/project/$pid/unknown"))
        assertNull(path("/project/$pid/publication/new"))
        assertNull(path("/project/$pid/publication"))
        assertNull(path("/project/../review"))
        assertNull(path("//evil.example/project/$pid/review"))
        assertNull(path("javascript:alert(1)"))
        assertNull(path("tasks"))
        assertNull(appPathOf("/project/$pid/review", "", "https://post.example"))
    }
}
