package op

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipeDown
import op.theme.OpTheme
import op.ui.kit.Page
import op.ui.kit.PullToRefresh
import kotlin.test.Test
import kotlin.test.assertEquals

/** A pull down on a page asks for one reload, a page shorter than the window included. */
@OptIn(ExperimentalTestApi::class)
class PullToRefreshTest {
    @Test
    fun aPullOnAShortPageRefreshesOnce() = runComposeUiTest {
        var asked = 0
        setContent {
            OpTheme(dark = false) {
                PullToRefresh(refreshing = false, onRefresh = { asked++ }, modifier = Modifier.fillMaxSize().testTag("pull")) { Page {} }
            }
        }
        onNodeWithTag("pull").performTouchInput { swipeDown() }
        waitForIdle()
        assertEquals(1, asked)
    }
}
