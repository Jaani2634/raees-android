package com.raees.assistant

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Haptic feedback: orb, tiles aur buttons par halki vibration.
 * User Settings se system haptics band kare to ye bhi band ho jata hai.
 */
object HapticHelper {
    fun tap(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    fun confirm(view: View) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        } else {
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
    }

    fun longPress(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }
}
