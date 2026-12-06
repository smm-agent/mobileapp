import SwiftUI
import ComposeApp

@main
struct iOSApp: App {
    var body: some Scene {
        WindowGroup {
            ContentView()
                // openpost://app/… and the web's QR, openpost://connect?…
                .onOpenURL { url in MainViewControllerKt.deliverLink(link: url.absoluteString) }
        }
    }
}
