package openpost.shell

import cx.m42.superizer.host.push.IosMessaging
import cx.m42.superizer.host.push.PushTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * What Firebase Messaging is to the rest of the app, implemented in Swift (`iosApp/iOSApp.swift`): the SDK is a Swift
 * package in the app target, and Kotlin cannot link it. Declared here, in the framework Swift imports, as 37tool does
 * (unitool-app/client, `UnitoolIos.kt`).
 */
interface FirebaseMessagingBridge {
    fun subscribe(topic: String)
    fun unsubscribe(topic: String)

    /** `Messaging.messaging().isAutoInitEnabled = true`, once OpenPost is opened (`PushUse.Alerts`). */
    fun activate()
}

/**
 * Called once `FirebaseApp.configure()` has run. A build without `GoogleService-Info.plist` never calls it, and push
 * stays inert — `PushTransport.available` is false, as on an Android build with no `google-services.json`.
 */
fun installMessaging(bridge: FirebaseMessagingBridge) {
    PushTransport.messaging = object : IosMessaging {
        override fun subscribe(topic: String) = bridge.subscribe(topic)
        override fun unsubscribe(topic: String) = bridge.unsubscribe(topic)
        override fun activate() = bridge.activate()
    }
}

/**
 * `MessagingDelegate`'s FCM token — the first one and every rotation. `OpenPostHost` hands it to every signed-in server
 * (`PUT /devices/me/push`).
 */
fun deliverToken(token: String) = PushTransport.deliverToken(token)

/** A data message that arrived while the app was running. */
fun deliverMessage(data: Map<String, String>) = PushTransport.deliverMessage(data)

/**
 * A tapped notification's `userInfo`, as strings. The server's push carries the host's own payload (`schemaVersion`,
 * `appId`, `link`), as MainActivity reads it on Android. A tap that launched the app arrives before any view: the host
 * is started first and the tap queued behind its collectors on the main queue, so the router is listening by then.
 */
fun deliverTap(data: Map<String, String>) {
    if (data["schemaVersion"] == null) return
    host.hashCode()
    CoroutineScope(Dispatchers.Main).launch { PushTransport.deliverTap(data) }
}
