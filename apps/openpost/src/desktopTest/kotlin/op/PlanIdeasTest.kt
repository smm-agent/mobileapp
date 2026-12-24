package op

import op.ui.screens.IdeaNumbers
import op.ui.screens.hostOf
import op.ui.screens.linksIn
import openpost.data.ContentPlan
import openpost.data.OpJson
import openpost.data.TaskQuestion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Content plans that offer ideas first: the run dialog's link, the numbers, the agent's ticked guess. */
class PlanIdeasTest {
    @Test
    fun theRunDialogHasALinkOfItsOwn() {
        val open = Route.Plans("c1", "p1", "pl", run = true)
        assertEquals("c/c1/p/p1/plans/pl?run=1", open.path())
        assertEquals(open, parseRoute(open.path(), Route.Projects()))
        assertEquals("c/c1/p/p1/plans/pl", Route.Plans("c1", "p1", "pl").path())
        // One screen: opening the dialog leaves nothing extra behind for «back».
        assertEquals(Route.Plans("c1", "p1", "pl").screen, open.screen)
    }

    @Test
    fun numbersOutOfRangeAreRefusedAsTheServerWould() {
        assertNull(IdeaNumbers(10, 3, true).error)
        assertNull(IdeaNumbers(1, 1, true).error)
        assertNotNull(IdeaNumbers(2, 3, true).error)
        assertNotNull(IdeaNumbers(31, 3, true).error)
        assertNotNull(IdeaNumbers(10, 7, true).error)
        assertNotNull(IdeaNumbers(10, 3, true).apply { picksText = "" }.error)
    }

    @Test
    fun theSourcesOfAnIdeaAreItsLinks() {
        val urls = linksIn("Доставка растёт (https://www.example.com/a?x=1). Ещё: https://news.example.org/b, и всё.")
        assertEquals(listOf("https://www.example.com/a?x=1", "https://news.example.org/b"), urls)
        assertEquals(listOf("example.com", "news.example.org"), urls.map(::hostOf))
        assertEquals(emptyList(), linksIn(null))
    }

    @Test
    fun serverAnswersWithAndWithoutTheNewFields() {
        val q = OpJson.decodeFromString(TaskQuestion.serializer(), """{"id":"q","kind":"ideas","multiSelect":true,"options":[{"label":"A","recommended":true},{"label":"B","recommended":null}]}""")
        assertEquals("ideas", q.kind)
        assertEquals(listOf("A"), q.options.filter { it.recommended == true }.map { it.label })
        val plan = OpJson.decodeFromString(ContentPlan.serializer(), """{"id":"p","ideas":10,"picks":3,"askIdeas":false,"exec":null}""")
        assertTrue(plan.ideasMode)
        assertTrue(!OpJson.decodeFromString(ContentPlan.serializer(), """{"id":"p"}""").ideasMode)
    }
}
