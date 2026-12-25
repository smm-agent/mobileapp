package op.media

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import java.lang.ref.WeakReference

private var appContextRef: WeakReference<Context>? = null

/** Registers the host context so non-Compose callers (e.g. `OpenPostHost.deliver`) can open browsers or share sheets. */
public fun initLinkPlatform(context: Context) {
    appContextRef = WeakReference(context.applicationContext)
}

public actual fun shareLink(url: String, title: String?, onCopied: (() -> Unit)?) {
    val context = appContextRef?.get() ?: return
    shareWithContext(context, url, title)
}

public actual fun openInExternalBrowser(url: String) {
    val context = appContextRef?.get() ?: return
    openBrowserWithContext(context, url)
}

@Composable
public actual fun rememberLinkSharer(onCopied: (() -> Unit)?): (url: String, title: String?) -> Unit {
    val context = LocalContext.current
    // Keep the app context warm for non-Compose callers as well.
    initLinkPlatform(context)
    val latestContext = rememberUpdatedState(context)
    return remember {
        { url, title -> shareWithContext(latestContext.value, url, title) }
    }
}

private fun shareWithContext(context: Context, url: String, title: String?) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, url)
        if (!title.isNullOrBlank()) {
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TITLE, title)
        }
    }
    val chooser = Intent.createChooser(send, title?.takeIf { it.isNotBlank() } ?: op.i18n.tr("Поделиться")).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(chooser) }
}

private fun openBrowserWithContext(context: Context, url: String) {
    val uri = Uri.parse(url)
    val pm = context.packageManager
    val baseIntent = Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
    val matches = queryBrowsers(pm, baseIntent).filter { it.activityInfo.packageName != context.packageName }
    if (matches.isEmpty()) return

    // Prefer the user's default browser (queried via plain https:// so app-link handlers aren't favored).
    val defaultBrowserPkg = pm.resolveActivity(
        Intent(Intent.ACTION_VIEW, Uri.parse("https://")).addCategory(Intent.CATEGORY_BROWSABLE),
        PackageManager.MATCH_DEFAULT_ONLY,
    )?.activityInfo?.packageName?.takeIf { it != context.packageName }

    val chosen = matches.firstOrNull { it.activityInfo.packageName == defaultBrowserPkg } ?: matches.first()
    val target = Intent(Intent.ACTION_VIEW, uri).apply {
        addCategory(Intent.CATEGORY_BROWSABLE)
        setClassName(chosen.activityInfo.packageName, chosen.activityInfo.name)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(target) }
}

@Suppress("DEPRECATION")
private fun queryBrowsers(pm: PackageManager, intent: Intent) =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
    } else {
        pm.queryIntentActivities(intent, 0)
    }
