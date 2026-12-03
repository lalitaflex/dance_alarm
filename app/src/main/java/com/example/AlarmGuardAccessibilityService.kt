package com.example

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.view.accessibility.AccessibilityEvent

class AlarmGuardAccessibilityService : AccessibilityService() {

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (event.packageName?.toString() != "com.android.systemui") return

        if (!AlarmScheduler.isRinging(this)) return

        val className = event.className?.toString().orEmpty()
        val isPowerOrSystemDialog =
            className.contains("GlobalActions", ignoreCase = true) ||
                className.contains("Power", ignoreCase = true) ||
                className.contains("Dialog", ignoreCase = true) ||
                className.contains("StatusBar", ignoreCase = true) ||
                className.contains("Shade", ignoreCase = true)

        if (isPowerOrSystemDialog) {
            performGlobalAction(GLOBAL_ACTION_BACK)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
            }
        }
    }

    override fun onInterrupt() {
        // No ongoing feedback resources to release
    }
}
