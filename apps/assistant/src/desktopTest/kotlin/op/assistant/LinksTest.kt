package op.assistant

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The assistant's answers name the web's pages; the app opens its own screens for them, and never for anything else. */
class LinksTest {
    private fun path(href: String, address: String = "https://post.example") = appPathOf(href, "c1", address)

    @Test
    fun `the pages of the web prompt map to the screens of the app`() {
        assertEquals("c/c1/p/7", path("/project/7"))
        assertEquals("c/c1/p/7/review", path("/project/7/review"))
        assertEquals("c/c1/p/7/tasks", path("/project/7/tasks"))
        assertEquals("c/c1/p/7/tasks/new", path("/project/7/tasks/new"))
        assertEquals("c/c1/p/7/tasks/42", path("/project/7/task/42"))
        assertEquals("c/c1/p/7/content/board", path("/project/7/content/board"))
        assertEquals("c/c1/p/7/content", path("/project/7/content"))
        assertEquals("c/c1/p/7/content/published", path("/project/7/published"))
        assertEquals("c/c1/p/7/plans", path("/project/7/plans"))
        assertEquals("c/c1/p/7/media", path("/project/7/media"))
        assertEquals("c/c1/p/7/s/platforms", path("/project/7/accounts"))
        assertEquals("c/c1/p/7/s/themes", path("/project/7/topics"))
        assertEquals("c/c1/p/7/s/chunks", path("/project/7/chunks"))
        assertEquals("c/c1/p/7/s/settings", path("/project/7/settings"))
        assertEquals("c/c1/p/7/pub/12", path("/project/7/publication/12"))
        assertEquals("c/c1/p/7/pub/12/30", path("/project/7/publication/12/variant/30"))
        assertEquals("c/c1/p/7/pub/12/30", path("/project/7/publication/12/variant/30/history"))
        assertEquals("projects", path("/"))
    }

    @Test
    fun `a query and a fragment of the web are dropped, they mean nothing to the app`() {
        assertEquals("c/c1/p/7/review", path("/project/7/review?f=changes#top"))
        assertEquals("c/c1/p/7/pub/12", path("/project/7/publication/12?tab=x#y"))
    }

    @Test
    fun `an absolute link to this server is its path, to another site nothing`() {
        assertEquals("c/c1/p/7/review", path("https://post.example/project/7/review"))
        assertEquals("c/c1/p/7/review", path("https://post.example/project/7/review", address = "https://post.example/"))
        assertNull(path("https://evil.example/project/7/review"))
        assertNull(path("https://post.example.evil.example/project/7/review"))
        assertNull(path("https://github.com/acme/repo/pull/7"))
    }

    @Test
    fun `what is not a page of a project stays for the browser`() {
        assertNull(path("/agents"))
        assertNull(path("/profile/app"))
        assertNull(path("/assistant?c=x"))
        assertNull(path("/project"))
        assertNull(path("/project/7/unknown"))
        assertNull(path("/project/7/publication/new"))
        assertNull(path("/project/7/publication"))
        assertNull(path("/project/../review"))
        assertNull(path("//evil.example/project/7/review"))
        assertNull(path("javascript:alert(1)"))
        assertNull(path("tasks"))
        assertNull(appPathOf("/project/7/review", "", "https://post.example"))
    }
}
