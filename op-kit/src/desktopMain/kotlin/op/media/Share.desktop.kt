package op.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/** JVM test hooks for verifying share sheet invocations and external browser fallbacks. */
public object DesktopLinkHooks {
    public var lastShared: Pair<String, String?>? = null
    public var lastBrowserUrl: String? = null
    public var onShare: ((url: String, title: String?) -> Unit)? = null
    public var onOpenBrowser: ((url: String) -> Unit)? = null

    public fun reset() {
        lastShared = null
        lastBrowserUrl = null
        onShare = null
        onOpenBrowser = null
    }
}

public actual fun shareLink(url: String, title: String?, onCopied: (() -> Unit)?) {
    DesktopLinkHooks.lastShared = url to title
    val hook = DesktopLinkHooks.onShare
    if (hook != null) hook(url, title) else onCopied?.invoke()
}

public actual fun openInExternalBrowser(url: String) {
    DesktopLinkHooks.lastBrowserUrl = url
    DesktopLinkHooks.onOpenBrowser?.invoke(url)
}

@Composable
public actual fun rememberLinkSharer(onCopied: (() -> Unit)?): (url: String, title: String?) -> Unit {
    val copied = rememberUpdatedState(onCopied)
    return remember {
        { url, title -> shareLink(url, title, copied.value) }
    }
}
