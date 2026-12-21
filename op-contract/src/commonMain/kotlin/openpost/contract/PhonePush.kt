package openpost.contract

import cx.m42.superizer.push.PushPermission
import cx.m42.superizer.runtime.ServiceKey
import kotlinx.coroutines.flow.StateFlow

/** Whether this phone shows OpenPost's notifications, and the way to turn them on — given by the shell. */
public interface OpPhonePush {
    public val permission: StateFlow<PushPermission>

    /** The system's question while it can be asked; otherwise the phone's settings of the app. */
    public suspend fun enable()

    public companion object {
        public val Key: ServiceKey<OpPhonePush> = ServiceKey("openpost.phone-push")
    }
}
