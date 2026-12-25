@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package op.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

public actual fun shareLink(url: String, title: String?, onCopied: (() -> Unit)?) {
    val invoked = tryWebShare(url, title ?: "")
    if (!invoked) {
        copyText(url)
        onCopied?.invoke()
    }
}

public actual fun openInExternalBrowser(url: String) {
    openTab(url)
}

@Composable
public actual fun rememberLinkSharer(onCopied: (() -> Unit)?): (url: String, title: String?) -> Unit {
    val copied = rememberUpdatedState(onCopied)
    return remember {
        { url, title -> shareLink(url, title, copied.value) }
    }
}

private fun tryWebShare(url: String, title: String): Boolean = js(
    """{
        if (typeof navigator !== 'undefined' && typeof navigator.share === 'function') {
            try {
                const p = navigator.share(title ? { url, title } : { url });
                if (p && typeof p.catch === 'function') p.catch(() => {});
                return true;
            } catch (_) {
                return false;
            }
        }
        return false;
    }""",
)

private fun copyText(text: String): Unit = js(
    """{
        if (typeof navigator !== 'undefined' && navigator.clipboard && typeof navigator.clipboard.writeText === 'function') {
            navigator.clipboard.writeText(text).catch(() => {});
        }
    }""",
)

private fun openTab(url: String): Unit = js(
    """{
        if (typeof window !== 'undefined') window.open(url, '_blank', 'noopener,noreferrer');
    }""",
)
