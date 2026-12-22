package op

import kotlinx.serialization.json.Json
import op.ui.screens.freeAccounts
import op.ui.screens.languageName
import op.ui.screens.pickedAccounts
import op.ui.screens.pickedFormat
import op.ui.screens.startFormat
import openpost.data.Account
import openpost.data.AdaptPlan
import openpost.data.Publication
import openpost.data.Variant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AddPlatformTest {
    @Test
    fun onlyAccountsWithoutAVariantAreOffered() {
        val a = Account("a", socialNetwork = "telegram")
        val b = Account("b", socialNetwork = "vk")
        val p = Publication("p", variants = listOf(Variant("v1", accountId = "a")))
        assertEquals(listOf("b"), freeAccounts(listOf(a, b), p).map { it.id })
        assertTrue(freeAccounts(listOf(a), p).isEmpty())
    }

    @Test
    fun theFirstFreePlatformIsPickedUntilThePersonPicksSeveral() {
        val free = listOf(Account("a"), Account("b"), Account("c"))
        assertEquals(listOf("a"), pickedAccounts(free, null).map { it.id })
        assertEquals(listOf("a", "c"), pickedAccounts(free, setOf("c", "a")).map { it.id })
        assertTrue(pickedAccounts(free, emptySet()).isEmpty())
        assertTrue(pickedAccounts(emptyList(), null).isEmpty())
    }

    @Test
    fun severalPlatformsEachKeepTheFormatTappedUnderTheirCard() {
        val bsky = Account("b", formats = listOf("post", "thread", "video"))
        val tg = Account("t", formats = listOf("post"))
        assertEquals("video", pickedFormat(bsky, mapOf("b" to "video"), "post"))
        assertEquals("post", pickedFormat(tg, mapOf("b" to "video"), "post"))
        // A tap on a format the platform no longer has falls back to the start format.
        assertEquals("post", pickedFormat(tg, mapOf("t" to "short"), "short"))
        assertEquals("thread", pickedFormat(bsky, emptyMap(), "thread"))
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

    @Test
    fun theServersPlanDecodes() {
        val json = """{"language":"en","source":{"variantId":"7","name":"Telegram ru","language":"ru","status":"published","format":"short","approved":true},
            "items":[{"key":"chunk:1","kind":"chunk","title":"Знакомство","detail":"0:00","from":["Telegram ru"],"fromLanguage":"ru","translate":false,"include":false,"reason":"только для аудитории: ru"},
                     {"key":"edit:2","kind":"edit","title":"замечание","detail":"0:12","from":["VK ru"],"fromLanguage":"ru","translate":true,"include":true,"reason":null}]}"""
        val plan = Json { ignoreUnknownKeys = true }.decodeFromString(AdaptPlan.serializer(), json)
        assertEquals("en", plan.language)
        assertTrue(plan.source!!.approved)
        assertEquals(listOf(false, true), plan.items.map { it.include })
        assertTrue(plan.items[1].translate)
        assertEquals("только для аудитории: ru", plan.items[0].reason)
    }
}
