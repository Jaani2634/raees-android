package com.raees.assistant

import android.content.Context
import android.graphics.drawable.ColorDrawable
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat

/**
 * v0.1.6 shared dark dialog: app ke HAR AlertDialog isi se banta hai.
 *
 * Wajah: app ka theme DayNight hai. Din me phone light mode par hota hai
 * to plain AlertDialog safed background par halka text dikhata tha
 * (permissions box, Organize suggestion box), jo parha nahi jata tha.
 * v0.1.5 mein sirf OnboardingActivity theek hui thi, baaki dialogs
 * waise hi reh gaye thay. Ab aik hi jagah se theme lagti hai:
 * R.style.RaeesDialog (dark background, halka text, cyan buttons).
 *
 * Rule: kahin bhi seedha AlertDialog.Builder(...) mat likho, hamesha
 * DialogHelper.builder(...) use karo. Pakra hua dialog ho to show() ke
 * baad darkWindow(dialog) bhi lagao, taake background pakka dark rahe.
 */
object DialogHelper {

    fun builder(context: Context): AlertDialog.Builder =
        AlertDialog.Builder(context, R.style.RaeesDialog)

    /** Pakre hue dialog ki window background bhi dark karo (belt and braces). */
    fun darkWindow(dialog: AlertDialog): AlertDialog {
        dialog.window?.setBackgroundDrawable(
            ColorDrawable(ContextCompat.getColor(dialog.context, R.color.jarvis_bg))
        )
        return dialog
    }
}
