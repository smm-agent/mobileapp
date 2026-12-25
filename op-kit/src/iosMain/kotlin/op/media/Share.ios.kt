@file:OptIn(ExperimentalForeignApi::class)

package op.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.popoverPresentationController
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

public actual fun shareLink(url: String, title: String?, onCopied: (() -> Unit)?) {
    dispatch_async(dispatch_get_main_queue()) {
        val top = topController() ?: return@dispatch_async
        val item: Any = NSURL.URLWithString(url) ?: url
        val sheet = UIActivityViewController(activityItems = listOf(item), applicationActivities = null)
        // iPadOS throws NSGenericException without a popover anchor.
        sheet.popoverPresentationController?.apply {
            sourceView = top.view
            sourceRect = top.view.bounds.useContents {
                CGRectMake(size.width / 2.0, size.height / 2.0, 1.0, 1.0)
            }
            permittedArrowDirections = 0UL
        }
        top.presentViewController(sheet, animated = true, completion = null)
    }
}

public actual fun openInExternalBrowser(url: String) {
    val nsUrl = NSURL.URLWithString(url) ?: return
    dispatch_async(dispatch_get_main_queue()) {
        UIApplication.sharedApplication.openURL(
            nsUrl,
            options = emptyMap<Any?, Any?>(),
            completionHandler = null,
        )
    }
}

@Composable
public actual fun rememberLinkSharer(onCopied: (() -> Unit)?): (url: String, title: String?) -> Unit {
    val copied = rememberUpdatedState(onCopied)
    return remember {
        { url, title -> shareLink(url, title, copied.value) }
    }
}
