package com.raees.assistant

import android.content.Context

/**
 * One-tap theme (Step 2, v0.1.9, Section 11.5).
 *
 * Aik tap mein poora look badle: icons ka rang, reactor ka rang,
 * font, wallpaper aur widget style. Chaar themes hain:
 * Royal Gold (default, v0.2.0 se — Junaid ne Hybrid reject kar ke
 * Royal choose kiya), Hybrid Gold, Classic Cyan, Emerald.
 * Theme id "raees_launcher" prefs mein save hoti hai.
 *
 * applyDefaultIfNeeded pehli dafa Royal lagata hai. Purani install
 * par Hybrid chuna hua ho to aik dafa Royal par migrate karta hai
 * (KEY_ROYAL_MIGRATED) — user ne Classic/Emerald chuna ho to woh
 * wesa hi rehta hai, us ko zabardasti nahi badalte.
 *
 * Har theme sirf pehle se maujood valid values istemal karti hai
 * (LauncherPrefs accent keys aur wallpaper choices, ReactorSettings
 * accent keys, FontHelper fonts), is liye applyTheme kabhi ghalat
 * state nahi banata.
 */
object ThemeEngine {

    const val THEME_ROYAL = "royal"
    const val THEME_HYBRID = "hybrid"
    const val THEME_CLASSIC = "classic"
    const val THEME_EMERALD = "emerald"

    private const val PREFS = "raees_launcher"
    private const val KEY_THEME = "theme_id"
    private const val KEY_WIDGET_STYLE = "widget_style"
    private const val KEY_THEME_APPLIED = "theme_applied_once"
    private const val KEY_ROYAL_MIGRATED = "royal_migrated_once"

    data class Theme(
        val id: String,
        val labelRes: Int,
        val launcherAccent: String,
        val reactorAccent: String,
        val font: String,
        val wallpaper: String
    )

    val THEMES = listOf(
        Theme(THEME_ROYAL, R.string.royal_theme, "gold", "gold", "system", "royal"),
        Theme(THEME_HYBRID, R.string.hybrid_theme, "gold", "gold", "orbitron", "hud"),
        Theme(THEME_CLASSIC, R.string.classic_theme, "cyan", "cyan", "orbitron", "cyan"),
        Theme(THEME_EMERALD, R.string.emerald_theme, "emerald", "green", "rajdhani", "emerald")
    )

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun currentThemeId(context: Context): String =
        prefs(context).getString(KEY_THEME, THEME_ROYAL) ?: THEME_ROYAL

    fun themeById(id: String): Theme =
        THEMES.firstOrNull { it.id == id } ?: THEMES[0]

    /**
     * Theme aik tap mein lagao. Koi ghalat id ho to false, warna
     * true. Koi bhi set fail ho to bhi false, crash nahi.
     */
    fun applyTheme(context: Context, themeId: String): Boolean {
        val theme = THEMES.firstOrNull { it.id == themeId } ?: return false
        return try {
            LauncherPrefs.setAccent(context, theme.launcherAccent)
            ReactorSettings.setAccent(context, theme.reactorAccent)
            FontHelper.setFontId(context, theme.font)
            LauncherPrefs.setWallpaperChoice(context, theme.wallpaper)
            // Step 6 (v0.1.9): aik tap mein poora theme — themed icons
            // (WidgetPolish) aur widget style bhi isi theme se badalte
            // hain. Launcher + reactor + font + wallpaper pehle se isi
            // call mein badalte the; ab icons aur widgets bhi jud gaye.
            WidgetPolish.setThemedIconsOn(context, true)
            prefs(context).edit().putString(KEY_WIDGET_STYLE, theme.id).apply()
            prefs(context).edit().putString(KEY_THEME, theme.id).apply()
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Widget style: kis theme ke widgets chal rahe hain. */
    fun widgetStyle(context: Context): String =
        prefs(context).getString(KEY_WIDGET_STYLE, currentThemeId(context))
            ?: currentThemeId(context)

    /** Pehli dafa khule to Royal default lagao; purani Hybrid
     *  install aik dafa Royal par migrate karo (Classic/Emerald
     *  user ki marzi se wese hi rehte hain). */
    fun applyDefaultIfNeeded(context: Context) {
        if (!prefs(context).getBoolean(KEY_THEME_APPLIED, false)) {
            applyTheme(context, THEME_ROYAL)
            prefs(context).edit().putBoolean(KEY_THEME_APPLIED, true).apply()
            prefs(context).edit().putBoolean(KEY_ROYAL_MIGRATED, true).apply()
            return
        }
        if (!prefs(context).getBoolean(KEY_ROYAL_MIGRATED, false) &&
            currentThemeId(context) == THEME_HYBRID
        ) {
            applyTheme(context, THEME_ROYAL)
            prefs(context).edit().putBoolean(KEY_ROYAL_MIGRATED, true).apply()
        }
    }
}
