package op

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipeLeft
import op.theme.OpTheme
import op.ui.kit.LocalWindowClass
import op.ui.kit.WindowClass
import op.ui.screens.PictureViewer
import op.ui.screens.Zoom
import op.ui.screens.fitted
import op.ui.screens.openMarks
import openpost.data.Media
import openpost.data.VideoNote
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A picture of a post on the whole screen: its gestures, its marks, its link. */
@OptIn(ExperimentalTestApi::class)
class PictureViewerTest {
    private val screen = Size(400f, 800f)
    private val wide = fitted(Size(1920f, 1080f), screen)

    @Test
    fun aZoomedPictureKeepsThePointUnderTheFingerAndItsOwnEdges() {
        assertEquals(Size(400f, 225f), wide)
        val z = Zoom().moved(Offset(100f, 0f), Offset.Zero, 2f, screen, wide)
        assertEquals(Zoom(2f, Offset(-100f, 0f)), z)
        // Twice as large the picture is still shorter than the screen: it does not move up or down, nor past its side.
        assertEquals(Offset(200f, 0f), z.moved(Offset.Zero, Offset(900f, 900f), 1f, screen, wide).offset)
        // Back to the whole picture: it is in the middle again.
        assertEquals(Zoom(), z.moved(Offset.Zero, Offset.Zero, 0.1f, screen, wide))
        assertEquals(8f, Zoom().moved(Offset.Zero, Offset.Zero, 100f, screen, wide).scale)
    }

    @Test
    fun onlyTheOpenEditsOfThisPictureAreListed() {
        val notes = listOf(
            VideoNote("1", mediaKind = "image", mediaId = "a", status = "open"),
            VideoNote("2", mediaKind = "image", mediaId = "b", status = "open"),
            VideoNote("3", mediaKind = "video", mediaId = "a", status = "open"),
            VideoNote("4", mediaKind = "image", mediaId = "a", status = "done"),
        )
        assertEquals(listOf("1"), openMarks(notes, "a").map { it.id })
    }

    @Test
    fun thePictureHasItsOwnLink() {
        val r = Route.Pub("c1", "p1", "u1", "v1", view = "picture", media = "m1")
        assertEquals(r, parseRoute(r.path(), Route.Projects()))
        // Its own screen for «back», the same whichever picture is on it; a link from outside goes back to the post.
        assertEquals(r.screen, r.copy(media = "m2").screen)
        assertTrue(r.screen != r.copy(view = null).screen)
        assertEquals(Route.Pub("c1", "p1", "u1", "v1"), r.parent("c1", "p1"))
        val file = Route.Media("c1", "p1", item = "m1", view = "picture")
        assertEquals(file, parseRoute(file.path(), Route.Projects()))
        assertEquals(Route.Media("c1", "p1", item = "m1"), file.parent("c1", "p1"))
        assertNull((parseRoute("c/c1/p/p1/pub/u1/v1", Route.Projects()) as Route.Pub).media)
    }

    @Test
    fun doubleTapAndPinchZoomAndASwipeShowsTheNextPicture() = runComposeUiTest {
        val pictures = listOf(Media("a", kind = "image"), Media("b", kind = "image"))
        var shown = "a"
        var edited: String? = null
        var closed = false
        setContent {
            OpTheme(dark = false) {
                CompositionLocalProvider(LocalWindowClass provides WindowClass.Compact) {
                    PictureViewer("c1", pictures, "a", { shown = it.id }, { closed = true }, {}, notes = emptyList(), onEditor = { edited = it.id })
                }
            }
        }
        onNodeWithTag("op:viewer:whole").performTouchInput { doubleClick() }
        waitForIdle()
        onNodeWithTag("op:viewer:zoomed").performTouchInput { doubleClick() }
        waitForIdle()
        onNodeWithTag("op:viewer:whole").performTouchInput {
            pinch(center - Offset(40f, 0f), center - Offset(160f, 0f), center + Offset(40f, 0f), center + Offset(160f, 0f))
        }
        waitForIdle()
        // Zoomed in, a swipe moves the picture instead of leafing on.
        onNodeWithTag("op:viewer:zoomed").performTouchInput { swipeLeft() }
        waitForIdle()
        assertEquals("a", shown)
        onNodeWithTag("op:viewer:zoomed").performTouchInput { doubleClick() }
        waitForIdle()
        onNodeWithTag("op:viewer:whole").performTouchInput { swipeLeft() }
        waitForIdle()
        assertEquals("b", shown)
        onNodeWithText("2", substring = true).assertExists()
        onNodeWithTag("op:viewer:editor").performClick()
        assertEquals("b", edited)
        onNodeWithTag("op:viewer:close").performClick()
        assertTrue(closed)
    }
}
