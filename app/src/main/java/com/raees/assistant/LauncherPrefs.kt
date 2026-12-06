package com.raees.assistant

import android.content.Context

/**
 * Launcher look ki settings, aik jagah se (v0.1.7).
 * Prefs file "raees_launcher" hi hai, taake BackupHelper se bhi
 * save/restore ho sakein. Raees khud kabhi hide nahi ho sakta.
 */
object LauncherPrefs {
    private const val PREFS = "raees_launcher"
    private const val KEY_ACCENT = "accent"
    private const val KEY_GRID_COLS = "grid_cols"
    private const val KEY_ICON_SIZE = "icon_size_dp"
    private const val KEY_LABELS = "labels_on"
    private const val KEY_HIDDEN = "hidden_apps"
    private const val KEY_BADGES = "badges_on"
    private const val KEY_DOUBLE_TAP_LOCK = "double_tap_lock"
    private const val KEY_WALLPAPER = "wallpaper_choice"
    private const val KEY_WALLPAPER_TARGET = "wallpaper_target"
    private const val KEY_ICON_PACK = "icon_pack"

    const val ACCENT_CYAN = "cyan"
    const val ACCENT_AMBER = "amber"
    const val ACCENT_EMERALD = "emerald"
    const val ACCENT_CRIMSON = "crimson"
    // Step 2 (v0.1.9) Hybrid theme: gold accent.
    const val ACCENT_GOLD = "gold"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun getAccent(context: Context): String =
        prefs(context).getString(KEY_ACCENT, ACCENT_CYAN) ?: ACCENT_CYAN

    fun setAccent(context: Context, accent: String) {
        prefs(context).edit().putString(KEY_ACCENT, accent).apply()
    }

    /** Accent ka asal color int. */
    fun accentColor(context: Context): Int {
        return when (getAccent(context)) {
            ACCENT_AMBER -> android.graphics.Color.parseColor("#FFB300")
            ACCENT_EMERALD -> android.graphics.Color.parseColor("#00E676")
            ACCENT_CRIMSON -> android.graphics.Color.parseColor("#FF1744")
            ACCENT_GOLD -> android.graphics.Color.parseColor("#D4AF37")
            else -> android.graphics.Color.parseColor("#00E5FF")
        }
    }

    fun getGridCols(context: Context): Int = prefs(context).getInt(KEY_GRID_COLS, 4)
    fun setGridCols(context: Context, cols: Int) {
        prefs(context).edit().putInt(KEY_GRID_COLS, cols.coerceIn(4, 5)).apply()
    }

    fun getIconSizeDp(context: Context): Int = prefs(context).getInt(KEY_ICON_SIZE, 48)
    fun setIconSizeDp(context: Context, dp: Int) {
        prefs(context).edit().putInt(KEY_ICON_SIZE, dp.coerceIn(48, 64)).apply()
    }

    fun labelsOn(context: Context): Boolean = prefs(context).getBoolean(KEY_LABELS, true)
    fun setLabelsOn(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_LABELS, on).apply()
    }

    fun hiddenApps(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_HIDDEN, emptySet())?.toSet() ?: emptySet()

    /** Raees khud hide nahi ho sakta, is liye apna package hamesha hata do. */
    fun hideApp(context: Context, packageName: String) {
        if (packageName == context.packageName) return
        val set = hiddenApps(context).toMutableSet()
        set.add(packageName)
        prefs(context).edit().putStringSet(KEY_HIDDEN, set).apply()
    }

    fun unhideApp(context: Context, packageName: String) {
        val set = hiddenApps(context).toMutableSet()
        set.remove(packageName)
        prefs(context).edit().putStringSet(KEY_HIDDEN, set).apply()
    }

    fun isHidden(context: Context, packageName: String): Boolean =
        hiddenApps(context).contains(packageName)

    fun badgesOn(context: Context): Boolean = prefs(context).getBoolean(KEY_BADGES, true)
    fun setBadgesOn(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_BADGES, on).apply()
    }

    fun doubleTapLockOn(context: Context): Boolean =
        prefs(context).getBoolean(KEY_DOUBLE_TAP_LOCK, true)

    fun setDoubleTapLockOn(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_DOUBLE_TAP_LOCK, on).apply()
    }

    fun getWallpaperChoice(context: Context): String =
        prefs(context).getString(KEY_WALLPAPER, "hud") ?: "hud"

    fun setWallpaperChoice(context: Context, choice: String) {
        prefs(context).edit().putString(KEY_WALLPAPER, choice).apply()
    }

    fun getWallpaperTarget(context: Context): String =
        prefs(context).getString(KEY_WALLPAPER_TARGET, "both") ?: "both"

    fun setWallpaperTarget(context: Context, target: String) {
        prefs(context).edit().putString(KEY_WALLPAPER_TARGET, target).apply()
    }

    fun getIconPack(context: Context): String =
        prefs(context).getString(KEY_ICON_PACK, "") ?: ""

    fun setIconPack(context: Context, packageName: String) {
        prefs(context).edit().putString(KEY_ICON_PACK, packageName).apply()
    }
}
