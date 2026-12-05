package op

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** [action] — a word the toast offers to press, usually «Отменить»; [run] does it. */
data class Toast(val id: Int, val title: String, val detail: String? = null, val tone: String = "success", val action: String? = null, val run: (() -> Unit)? = null)

/** Short confirmations of what the person just did; they leave by themselves. One holder per app. */
class Toasts(private val scope: CoroutineScope) {
    val items = mutableStateListOf<Toast>()
    private var next = 1

    fun show(title: String, detail: String? = null, tone: String = "success", action: String? = null, run: (() -> Unit)? = null) {
        val t = Toast(next++, title, detail, tone, action, run)
        if (action != null) items.removeAll { it.action != null }
        items += t
        scope.launch {
            delay(if (action != null) 5000 else 3200)
            items.remove(t)
        }
    }

    fun error(e: Throwable?, title: String = op.i18n.tr("Не получилось")) = show(title, e?.message, tone = "danger")
}

val LocalToasts = staticCompositionLocalOf<Toasts> { error("no Toasts") }

/**
 * The insets of the system's bars, in dp: [top] and [bottom]. A fullscreen app clears them itself — Superizer
 * draws no frame around it.
 */
@Immutable
data class SafeArea(val top: Dp = 0.dp, val bottom: Dp = 0.dp, val corner: Dp = 0.dp) {
    fun under(own: Dp): Dp = if (this == SafeArea()) 0.dp else max(bottom, corner + 4.dp - own).coerceAtLeast(0.dp)
}

val LocalSafeArea = staticCompositionLocalOf { SafeArea() }

@Composable
fun safeArea(): SafeArea = LocalSafeArea.current

/** A name for an element, for tests and the browser walk-throughs: a test tag `op:<key>`. */
fun Modifier.mark(key: String): Modifier = testTag("op:$key")
