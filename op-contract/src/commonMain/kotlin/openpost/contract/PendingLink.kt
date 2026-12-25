package openpost.contract

import cx.m42.superizer.runtime.ServiceKey

/**
 * Carries an incoming HTTPS universal/app link across sign-in or QR pairing
 * when the target server has no signed-in connection yet.
 */
public interface OpPendingLink {
    /** The pending HTTPS URL, if any. */
    public fun peek(): String?

    /** Saves [url] as the link to open after sign-in completes. */
    public fun save(url: String)

    /** Returns and clears the pending link. */
    public fun consume(): String?

    /** Clears the pending link (e.g. when the user cancels sign-in). */
    public fun clear()

    /** Re-delivers [url] through the host's link router. */
    public fun deliver(url: String)

    public companion object {
        public val Key: ServiceKey<OpPendingLink> = ServiceKey("openpost.pendingLink")
    }
}
