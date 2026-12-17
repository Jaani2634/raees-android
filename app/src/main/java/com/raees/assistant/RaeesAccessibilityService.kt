package com.raees.assistant

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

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

        /** Touchless command: home screen par jao. */
        fun goHome(): Boolean {
            val service = instance ?: return false
            return service.performGlobalAction(GLOBAL_ACTION_HOME)
        }

        /** Touchless command: recent apps dikhao. */
        fun showRecents(): Boolean {
            val service = instance ?: return false
            return service.performGlobalAction(GLOBAL_ACTION_RECENTS)
        }

        /** Touchless command: screenshot lo (API 28+ global action). */
        fun takeScreenshot(): Boolean {
            val service = instance ?: return false
            return try {
                service.performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
            } catch (e: Exception) {
                false
            }
        }

        /** Touchless command: maujooda screen scroll karo. */
        fun scroll(forward: Boolean): Boolean {
            val service = instance ?: return false
            return service.scrollScreen(forward)
        }

        /**
         * Step 3 (v0.1.9): call ka answer button tap karo (Call Agent
         * prototype). System dialer ya WhatsApp call screen par
         * "Answer" button dhoond kar tap karta hai. Service on na ho
         ya button na mile to false, crash nahi. Is ke liye
         * accessibility_service_config mein canRetrieveWindowContent
         * true hai, warna rootInActiveWindow khaali milta hai.
         */
        fun tapAnswerButton(): Boolean {
            val service = instance ?: return false
            return service.tapNodeByText("Answer") ||
                service.tapNodeByText("Accept") ||
                service.tapNodeByText("jawab")
        }

        /** Kisi bhi screen par text wala node dhoond kar tap karo. */
        fun tapNodeByText(text: String): Boolean {
            val service = instance ?: return false
            return service.tapNodeByText(text)
        }
    }

    private fun tapNodeByText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        return try {
            val nodes = root.findAccessibilityNodeInfosByText(text)
            var tapped = false
            for (node in nodes) {
                var target: AccessibilityNodeInfo? = node
                while (target != null && !target.isClickable) {
                    target = target.parent
                }
                if (target != null &&
                    target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                ) {
                    tapped = true
                    break
                }
                node.recycle()
            }
            tapped
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Screen par scrollable node dhoond kar scroll karo. Pehle root
     * khud, phir bachon mein gehraai se. Na mile to false.
     */
    private fun scrollScreen(forward: Boolean): Boolean {
        val root = rootInActiveWindow ?: return false
        val action = if (forward) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        } else {
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        }
        return try {
            scrollNode(root, action, 0)
        } catch (e: Exception) {
            false
        }
    }

    private fun scrollNode(
        node: AccessibilityNodeInfo,
        action: Int,
        depth: Int
    ): Boolean {
        if (node.isScrollable && node.performAction(action)) return true
        if (depth >= 6) return false
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val done = scrollNode(child, action, depth + 1)
            child.recycle()
            if (done) return true
        }
        return false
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
