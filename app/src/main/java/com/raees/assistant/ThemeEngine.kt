package com.raees.assistant

import android.content.Context

/**
 * One-tap theme (Step 2, v0.1.9, Section 11.5).
 *
 * Aik tap mein poora look badle: icons ka rang, reactor ka rang,
 * font, wallpaper aur widget style. Paanch themes hain:
 * Arc Reactor (default, v1.0.0 final redesign — Video 4 red arc
 * reactor look, Junaid ka 10 Dec faisla), Royal Gold, Hybrid
 * Gold, Classic Cyan, Emerald. Theme id "raees_launcher" prefs
 * mein save hoti hai.
 *
 * applyDefaultIfNeeded pehli dafa Arc lagata hai. Purani install
 * par jo bhi theme ho, aik dafa Arc par migrate karta hai
 * (KEY_ARC_MIGRATED) kyunke v1.0.0 ka final look yahi hai; user
 * theme picker se kabhi bhi wapas ja sakta hai, us ke baad
 * migration dobara nahi chalti.
 *
 * Har theme sirf pehle se maujood valid values istemal karti hai
 * (LauncherPrefs accent keys aur wallpaper choices, ReactorSettings
 * accent keys, FontHelper fonts), is liye applyTheme kabhi ghalat
 * state nahi banata.
 */
object ThemeEngine {

    const val THEME_ARC = "arc"
    const val THEME_ROYAL = "royal"
    const val THEME_HYBRID = "hybrid"
    const val THEME_CLASSIC = "classic"
    const val THEME_EMERALD = "emerald"

    private const val PREFS = "raees_launcher"
    private const val KEY_THEME = "theme_id"
    private const val KEY_WIDGET_STYLE = "widget_style"
    private const val KEY_THEME_APPLIED = "theme_applied_once"
    private const val KEY_ROYAL_MIGRATED = "royal_migrated_once"
    private const val KEY_ARC_MIGRATED = "arc_migrated_once"

    data class Theme(
        val id: String,
        val labelRes: Int,
        val launcherAccent: String,
        val reactorAccent: String,
        val font: String,
        val wallpaper: String
    )

    val THEMES = listOf(
        Theme(THEME_ARC, R.string.arc_theme, "crimson", "red", "orbitron", "crimson"),
        Theme(THEME_ROYAL, R.string.royal_theme, "gold", "gold", "system", "royal"),
        Theme(THEME_HYBRID, R.string.hybrid_theme, "gold", "gold", "orbitron", "hud"),
        Theme(THEME_CLASSIC, R.string.classic_theme, "cyan", "cyan", "orbitron", "cyan"),
        Theme(THEME_EMERALD, R.string.emerald_theme, "emerald", "green", "rajdhani", "emerald")
    )

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun currentThemeId(context: Context): String =
        prefs(context).getString(KEY_THEME, THEME_ARC) ?: THEME_ARC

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

    /** Pehli dafa khule to Arc default lagao; purani install ko
     *  aik dafa Arc par migrate karo (v1.0.0 final look). Us ke
     *  baad user ki theme marzi wesi hi rehti hai. */
    fun applyDefaultIfNeeded(context: Context) {
        if (!prefs(context).getBoolean(KEY_THEME_APPLIED, false)) {
            applyTheme(context, THEME_ARC)
            prefs(context).edit().putBoolean(KEY_THEME_APPLIED, true).apply()
            prefs(context).edit().putBoolean(KEY_ROYAL_MIGRATED, true).apply()
            prefs(context).edit().putBoolean(KEY_ARC_MIGRATED, true).apply()
            return
        }
        if (!prefs(context).getBoolean(KEY_ARC_MIGRATED, false)) {
            applyTheme(context, THEME_ARC)
            prefs(context).edit().putBoolean(KEY_ARC_MIGRATED, true).apply()
        }
    }
}
