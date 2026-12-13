package openpost.shell.update

import androidx.compose.runtime.Composable
import cx.m42.superizer.HostSection

/**
 * What the activity needs of a self-update, and nothing of how it is done.
 *
 * The update is Superizer's (`cx.m42.superizer:updates`), a dependency of the `github` build type only —
 * the APK published to GitHub Releases. `release` and `debug` answer [createSelfUpdate] with null from
 * their own source sets, so `androidMain` names nothing but this interface.
 */
interface SelfUpdate {
    /** «Обновления» in Settings. */
    val section: HostSection

    /** The offer and the progress, above every screen. */
    @Composable
    fun Overlay(langTag: String)

    /** The activity came to the front: the periodic check, and the return from the install permission. */
    fun onForeground()
}
