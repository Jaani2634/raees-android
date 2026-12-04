package com.raees.assistant

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

/**
 * Sirf notification shade kholne ke liye. Launcher ka notification tile
 * is service se shade kholta hai, kyunke Android aam apps ko khud
 * shade kholne nahi deta. Service ko user khud Accessibility settings
 * me on karta hai, app khud on nahi karti.
 */
class RaeesAccessibilityService : AccessibilityService() {

    companion object {
        var instance: RaeesAccessibilityService? = null
            private set

        fun expandNotifications(): Boolean {
            val service = instance ?: return false
            return service.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
        }

        fun expandQuickSettings(): Boolean {
            val service = instance ?: return false
            return service.performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
        }

        /** Screen lock (API 28+): pehle Accessibility se, warna device admin. */
        fun lockScreen(): Boolean {
            val service = instance ?: return false
            return try {
                service.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
            } catch (e: Exception) {
                false
            }
        }

        fun goBack(): Boolean {
            val service = instance ?: return false
            return service.performGlobalAction(GLOBAL_ACTION_BACK)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Koi event parhna nahi, sirf global actions chahiye.
    }

    override fun onInterrupt() {}

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }
}
