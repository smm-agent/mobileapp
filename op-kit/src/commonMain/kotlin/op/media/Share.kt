package op.media

import androidx.compose.runtime.Composable

/**
 * Opens the platform's system share sheet for an HTTPS URL (iOS `UIActivityViewController`,
 * Android `Intent.ACTION_SEND` chooser, Web `navigator.share` with clipboard fallback).
 * [onCopied] is called only when a platform fell back to copying the URL to the clipboard.
 */
public expect fun shareLink(url: String, title: String? = null, onCopied: (() -> Unit)? = null)

/** Opens [url] in an external browser, bypassing this app's own App Links / Universal Links handler. */
public expect fun openInExternalBrowser(url: String)

/** Returns a function that shares a canonical HTTPS URL using the platform share sheet. */
@Composable
public expect fun rememberLinkSharer(onCopied: (() -> Unit)? = null): (url: String, title: String?) -> Unit
