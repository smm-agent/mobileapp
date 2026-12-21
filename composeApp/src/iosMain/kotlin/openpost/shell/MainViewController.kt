package openpost.shell

import androidx.compose.ui.window.ComposeUIViewController
import kotlin.experimental.ExperimentalNativeApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import platform.UIKit.UIDevice
import platform.UIKit.UIViewController

/** One host per process, not per controller: SwiftUI may make a second controller on a scene reconnect. */
@OptIn(ExperimentalNativeApi::class)
internal val host: OpenPostHost by lazy {
    OpenPostHost(
        CoroutineScope(SupervisorJob() + Dispatchers.Main),
        IosSessionStore(),
        // `name` is just «iPhone» since iOS 16 without a special entitlement, so the model says as much.
        "iOS · " + UIDevice.currentDevice.model,
        "ios",
        debug = Platform.isDebugBinary,
    )
}

/** The whole app as one UIKit controller, which `iosApp/ContentView.swift` wraps for SwiftUI. */
fun MainViewController(): UIViewController = ComposeUIViewController { OpenPostShell(host) }

/** An `openpost://` link the system handed to the app. */
fun deliverLink(link: String) = host.deliver(link)
