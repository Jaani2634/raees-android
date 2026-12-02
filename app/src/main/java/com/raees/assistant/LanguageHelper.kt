package com.raees.assistant

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

/**
 * Urdu / English language switch. AppCompatDelegate se locale badalta hai,
 * Android 13+ par per-app locale aur purane par configuration update.
 * Choice save hoti hai, restart par bhi rehti hai.
 */
object LanguageHelper {
    private const val PREFS = "raees_launcher"
    private const val KEY_LOCALE = "locale"

    fun getLocaleTag(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getString(KEY_LOCALE, "en") ?: "en"
    }

    fun setLocale(context: Context, tag: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_LOCALE, tag).apply()
        applyLocale(tag)
    }

    fun applyLocale(tag: String) {
        val locales = LocaleListCompat.forLanguageTags(tag)
        AppCompatDelegate.setApplicationLocales(locales)
    }
}
