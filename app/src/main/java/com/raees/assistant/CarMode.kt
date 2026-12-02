package com.raees.assistant

import android.app.Activity
import android.util.TypedValue
import android.view.View
import android.widget.EditText
import android.widget.TextView

/**
 * Raees v7 Car mode (Android).
 *
 * Car mode on ho to: bara text, sirf voice input/output, koi typing
 * nahi, jawab chhote hote hain (server bhi car_mode par jawab chhota
 * karta hai). Setting SettingsStore me save hoti hai.
 */
object CarMode {
    fun apply(activity: Activity, chatText: TextView?, input: EditText?, listenButton: View?) {
        if (!SettingsStore.isCarMode(activity)) return
        chatText?.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
        input?.visibility = View.GONE
        listenButton?.let {
            it.layoutParams = it.layoutParams.apply {
                width = (160 * activity.resources.displayMetrics.density).toInt()
                height = (160 * activity.resources.displayMetrics.density).toInt()
            }
        }
    }
}

/**
 * Raees v7 Battery smart lite mode (Android).
 *
 * Lite mode on ho to heavy kaam band: waveform animation, particles
 * aur frequent polling kam. Setting SettingsStore me save hoti hai.
 * Dashboard par bhi Lite toggle hai (server /api/lite).
 */
object LiteMode {
    fun isLite(activity: Activity): Boolean = SettingsStore.isLiteMode(activity)

    fun apply(activity: Activity, waveform: View?, reactor: View?) {
        if (!isLite(activity)) return
        waveform?.visibility = View.GONE
    }
}
