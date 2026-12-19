package com.bydassistantng.service

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import com.bydassistantng.selfstart.SelfStart
import com.bydassistantng.selfstart.StartedBy
import com.bydassistantng.util.AppLogger
import com.bydassistantng.util.AppUser

private const val TAG = "SelfStartService"

/**
 * An accessibility service only so that Android starts the app: the system binds it at boot, after an update and when it is
 * switched on, and BYD's "Disable background Apps" switch does not stop that. It asks for no events and cannot read the
 * screen. See [SelfStart]. It is separate from the wheel button's service, so either can be on without the other.
 */
class SelfStartService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        if (!AppUser.isMain()) return
        if (!SelfStart.isOn(this)) {
            // Switched off but still listed (the list could not be written then): it takes itself out.
            disableSelf()
            return
        }
        AppLogger.log(TAG, "Bound by Android")
        SelfStart.startStandby(this, StartedBy.SYSTEM)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit
}
