package op

import op.ui.screens.adaptTask
import op.ui.screens.freeAccounts
import op.ui.screens.languageName
import op.ui.screens.startFormat
import openpost.data.Account
import openpost.data.Publication
import openpost.data.Variant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AddPlatformTest {
    @Test
    fun aPlainCopyGivesTheAgentNoTask() {
        assertNull(adaptTask("Telegram", null, "", ""))
        assertNull(adaptTask("Telegram", null, "", "   "))
    }

    @Test
    fun theTaskNamesWhatToChange() {
        val language = adaptTask("Telegram", "es", "", "")
        assertNotNull(language)
        assertTrue("вариант «Telegram»" in language)
        assertTrue("Испанский (es)" in language)
        assertFalse("Переделай" in language)

        val frame = adaptTask("Telegram", null, "9:16", "")
        assertNotNull(frame)
        assertTrue("кадр 9:16" in frame)
        assertTrue("Замени медиа" in frame)
        assertFalse("Адаптируй" in frame)

        val note = adaptTask("Telegram", null, "", " Короче ")
        assertNotNull(note)
        assertTrue(note.endsWith("Пожелания человека (учесть обязательно):\nКороче"))
        assertFalse("Замени медиа" in note)
    }

    @Test
    fun onlyAccountsWithoutAVariantAreOffered() {
        val a = Account("a", socialNetwork = "telegram")
        val b = Account("b", socialNetwork = "vk")
        val p = Publication("p", variants = listOf(Variant("v1", accountId = "a")))
        assertEquals(listOf("b"), freeAccounts(listOf(a, b), p).map { it.id })
        assertTrue(freeAccounts(listOf(a), p).isEmpty())
    }

    @Test
    fun theNewVariantKeepsTheOpenFormatWhenThePlatformHasIt() {
        val both = Account("a", formats = listOf("post", "short"))
        assertEquals("short", startFormat(both, "short"))
        assertEquals("post", startFormat(Account("b", formats = listOf("post")), "short"))
        assertEquals("post", startFormat(Account("c"), "video"))
        assertEquals("post", startFormat(null, "video"))
    }

    @Test
    fun anUnknownLanguageStaysAsItIs() {
        assertEquals("Португальский", languageName("pt"))
        assertEquals("xx", languageName("xx"))
    }
}
