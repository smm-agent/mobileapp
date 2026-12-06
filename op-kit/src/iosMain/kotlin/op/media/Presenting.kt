package op.media

import platform.UIKit.UIApplication
import platform.UIKit.UIViewController

/** The controller a system sheet is presented from: the topmost one of the app's window. */
internal fun topController(): UIViewController? {
    var top = UIApplication.sharedApplication.keyWindow?.rootViewController
    while (true) top = top?.presentedViewController ?: return top
}
