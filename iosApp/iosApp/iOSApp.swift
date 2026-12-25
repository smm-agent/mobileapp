import SwiftUI
import UIKit
import UserNotifications
import ComposeApp
import FirebaseCore
import FirebaseMessaging

/**
 * Push on iOS through Firebase Cloud Messaging — the route Android takes (layers/app-openpost-mobile-api/PUSH.md):
 * the app registers an *FCM* token and Google talks to APNs for it, so the server never has to know which APNs
 * environment a build is in. As 37tool does it (unitool-app/client, iosApp/iosApp/iOSApp.swift).
 *
 * Firebase is optional, as `google-services.json` is on Android: `GoogleService-Info.plist` is a per-deployment
 * secret, copied into the bundle only when it is present (the "Copy Firebase Config" build phase). Without it
 * `FirebaseApp.configure()` would trap, so it is not called, and push stays inert.
 *
 * The delegate only hands things to the shared Kotlin side (composeApp/src/iosMain/kotlin/openpost/shell/IosPush.kt):
 * the token, a data message, a tapped notification.
 */
class AppDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {

    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        UNUserNotificationCenter.current().delegate = self
        if Bundle.main.path(forResource: "GoogleService-Info", ofType: "plist") != nil {
            FirebaseApp.configure()
            Messaging.messaging().delegate = self
            // No APNs registration and no token here: Info.plist turns Firebase's auto-init off, and Superizer's
            // PushTransport.activate() registers with APNs and calls `activate()` below once OpenPost is opened.
            IosPushKt.installMessaging(bridge: FirebaseTopics())
        }
        // Launched *by* a notification: the tap has no callback of its own then, only this.
        if let userInfo = launchOptions?[.remoteNotification] as? [AnyHashable: Any] {
            IosPushKt.deliverTap(data: strings(userInfo))
        }
        return true
    }

    func application(
        _ application: UIApplication,
        didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data
    ) {
        // To Firebase, not to a server: the registration is the FCM token that follows.
        Messaging.messaging().apnsToken = deviceToken
    }

    func application(
        _ application: UIApplication,
        didFailToRegisterForRemoteNotificationsWithError error: Error
    ) {
        // Almost always a missing aps-environment entitlement or a profile without Push. Only push is lost.
        print("[push] APNs registration failed: \(error.localizedDescription)")
    }

    /// A data message (`content-available`) while the app is running or woken for it.
    func application(
        _ application: UIApplication,
        didReceiveRemoteNotification userInfo: [AnyHashable: Any],
        fetchCompletionHandler completionHandler: @escaping (UIBackgroundFetchResult) -> Void
    ) {
        IosPushKt.deliverMessage(data: strings(userInfo))
        completionHandler(.newData)
    }

    /// In the foreground iOS stays silent unless asked; the server's notification should show.
    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void
    ) {
        completionHandler([.banner, .list, .sound])
    }

    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse,
        withCompletionHandler completionHandler: @escaping () -> Void
    ) {
        IosPushKt.deliverTap(data: strings(response.notification.request.content.userInfo))
        completionHandler()
    }

    /// The payload as the host reads it: FCM data is a flat map of strings; `aps` and Google's other keys are not.
    private func strings(_ userInfo: [AnyHashable: Any]) -> [String: String] {
        var out: [String: String] = [:]
        for (key, value) in userInfo {
            if let key = key as? String, let value = value as? String { out[key] = value }
        }
        return out
    }
}

extension AppDelegate: MessagingDelegate {
    /// On first registration and whenever Firebase rotates the token.
    func messaging(_ messaging: Messaging, didReceiveRegistrationToken fcmToken: String?) {
        guard let fcmToken else { return }
        IosPushKt.deliverToken(token: fcmToken)
    }
}

/// Topic subscriptions and auto-init, which only the Firebase SDK can do — handed to Kotlin at launch.
final class FirebaseTopics: NSObject, FirebaseMessagingBridge {
    func subscribe(topic: String) {
        Messaging.messaging().subscribe(toTopic: topic)
    }

    func unsubscribe(topic: String) {
        Messaging.messaging().unsubscribe(fromTopic: topic)
    }

    func activate() {
        Messaging.messaging().isAutoInitEnabled = true
    }
}

/// Suppresses duplicate Universal Link callbacks fired back-to-back on launch (short window),
/// while allowing the user to tap the same link again later after navigating inside the app.
private final class LinkDeduplicator {
    private var lastUrl: String?
    private var lastTime: CFAbsoluteTime = 0
    private let windowSec: CFAbsoluteTime = 0.5

    func accept(_ url: String) -> Bool {
        let now = CFAbsoluteTimeGetCurrent()
        if lastUrl == url && (now - lastTime) < windowSec {
            return false
        }
        lastUrl = url
        lastTime = now
        return true
    }
}

@main
struct iOSApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) var appDelegate
    private let linkDeduplicator = LinkDeduplicator()

    init() {
        // The video editor is drawn by UIKit on iOS (iosApp/VideoEditor); Android keeps the Compose one.
        NativeEditorRegistry.shared.screens = VideoEditorScreens()
    }

    private func handleIncomingLink(_ url: URL) {
        let raw = url.absoluteString
        guard linkDeduplicator.accept(raw) else { return }
        MainViewControllerKt.deliverLink(link: raw)
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
                // openpost://app/…, openpost://connect?…, and https:// Universal Links
                .onOpenURL { url in handleIncomingLink(url) }
                .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) { activity in
                    guard let url = activity.webpageURL else { return }
                    handleIncomingLink(url)
                }
        }
    }
}
