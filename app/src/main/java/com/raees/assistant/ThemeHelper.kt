package com.raees.assistant

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate

/**
 * Dark / Light / System theme. Default System hai, user badal sakta hai.
 * Branding is se nahi badalti, sirf background aur panels badalte hain.
 */
object ThemeHelper {
    private const val PREFS = "raees_launcher"
    private const val KEY_THEME = "theme"

    const val MODE_SYSTEM = 0
    const val MODE_DARK = 1
    const val MODE_LIGHT = 2

    fun getMode(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getInt(KEY_THEME, MODE_SYSTEM)
    }

    fun setMode(context: Context, mode: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt(KEY_THEME, mode).apply()
        applyMode(mode)
    }

    fun applyMode(mode: Int) {
        val nightMode = when (mode) {
            MODE_DARK -> AppCompatDelegate.MODE_NIGHT_YES
            MODE_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
        AppCompatDelegate.setDefaultNightMode(nightMode)
    }
}
