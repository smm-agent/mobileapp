package openpost.shell.update

import android.content.Context
import androidx.compose.runtime.Composable
import app.openpost.BuildConfig
import cx.m42.superizer.HostSection
import cx.m42.superizer.updates.AndroidAppUpdates
import cx.m42.superizer.updates.GithubReleases
import cx.m42.superizer.updates.UpdateOverlay
import cx.m42.superizer.updates.UpdatesSection

/**
 * The `github` build updates itself from this repository's releases, tagged `android-<versionCode>` by
 * `.github/workflows/android.yml`. The repository has to stay public: the releases are read without a token.
 */
fun createSelfUpdate(context: Context): SelfUpdate? = GithubSelfUpdate(AndroidAppUpdates.get(context, RELEASES))

private val RELEASES = GithubReleases("smm-agent/mobileapp", tagPrefix = "android-")

private class GithubSelfUpdate(private val updates: AndroidAppUpdates) : SelfUpdate {
    override val section: HostSection =
        UpdatesSection(updates, versionLabel = BuildConfig.VERSION_NAME)

    @Composable
    override fun Overlay(langTag: String) = UpdateOverlay(updates, langTag)

    override fun onForeground() = updates.onForeground()
}
