import SwiftUI
import ComposeApp

@main
struct iOSApp: App {
    init() {
        // The video editor is drawn by UIKit on iOS (iosApp/VideoEditor); Android keeps the Compose one.
        NativeEditorRegistry.shared.screens = VideoEditorScreens()
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
                // openpost://app/… and the web's QR, openpost://connect?…
                .onOpenURL { url in MainViewControllerKt.deliverLink(link: url.absoluteString) }
        }
    }
}
