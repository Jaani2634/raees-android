package com.raees.assistant

import android.content.Context
import android.graphics.Color

/**
 * Reactor settings (Stage 3 Step 1, Full Plan feature 42).
 *
 * User reactor ka style badal sake: core ka rang (cyan, amber, green),
 * size (chhota, normal, bara), pulse rings ki tadad (1 se 3) aur raftaar
 * (dheemi, normal, tez). Setting SharedPreferences mein save hoti hai
 * aur home (OrbitalRingView + ReactorView), HUD (MainActivity ka
 * ReactorView) aur live wallpaper (RaeesWallpaperService) teeno par
 * lagti hai, kyunke teeno yahi parhte hain.
 *
 * Prefs file "raees_reactor_settings" alag hai, taake launcher ki baqi
 * settings (LauncherPrefs) se alag rahe. Backup Step 7 mein judenga.
 */
object ReactorSettings {
    private const val PREFS = "raees_reactor_settings"
    private const val KEY_ACCENT = "reactor_accent"
    private const val KEY_SIZE = "reactor_size"
    private const val KEY_PULSE_RINGS = "reactor_pulse_rings"
    private const val KEY_PULSE_SPEED = "reactor_pulse_speed"

    const val ACCENT_CYAN = "cyan"
    const val ACCENT_AMBER = "amber"
    const val ACCENT_GREEN = "green"
    // Step 2 (v0.1.9) Hybrid theme: gold accent.
    const val ACCENT_GOLD = "gold"
    // v1.0.0 Arc theme: red arc reactor accent (Video 4 look).
    const val ACCENT_RED = "red"

    const val SIZE_SMALL = "small"
    const val SIZE_NORMAL = "normal"
    const val SIZE_LARGE = "large"

    const val SPEED_SLOW = "slow"
    const val SPEED_NORMAL = "normal"
    const val SPEED_FAST = "fast"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun getAccent(context: Context): String =
        prefs(context).getString(KEY_ACCENT, ACCENT_CYAN) ?: ACCENT_CYAN

    fun setAccent(context: Context, accent: String) {
        val safe = if (accent in listOf(ACCENT_CYAN, ACCENT_AMBER, ACCENT_GREEN, ACCENT_GOLD, ACCENT_RED)) accent else ACCENT_CYAN
        prefs(context).edit().putString(KEY_ACCENT, safe).apply()
    }

    /** Accent ka asal color int. */
    fun accentColor(context: Context): Int {
        return when (getAccent(context)) {
            ACCENT_AMBER -> Color.parseColor("#FFB300")
            ACCENT_GREEN -> Color.parseColor("#00E676")
            ACCENT_GOLD -> Color.parseColor("#D4AF37")
            ACCENT_RED -> Color.parseColor("#FF2A2A")
            else -> Color.parseColor("#00E5FF")
        }
    }

    fun getSize(context: Context): String =
        prefs(context).getString(KEY_SIZE, SIZE_NORMAL) ?: SIZE_NORMAL

    fun setSize(context: Context, size: String) {
        val safe = if (size in listOf(SIZE_SMALL, SIZE_NORMAL, SIZE_LARGE)) size else SIZE_NORMAL
        prefs(context).edit().putString(KEY_SIZE, safe).apply()
    }

    /** Size ka scale: chhota 0.8, normal 1.0, bara 1.2. */
    fun sizeScale(context: Context): Float {
        return when (getSize(context)) {
            SIZE_SMALL -> 0.8f
            SIZE_LARGE -> 1.2f
            else -> 1.0f
        }
    }

    /** Pulse rings ki tadad, 1 se 3. */
    fun getPulseRings(context: Context): Int =
        prefs(context).getInt(KEY_PULSE_RINGS, 2).coerceIn(1, 3)

    fun setPulseRings(context: Context, count: Int) {
        prefs(context).edit().putInt(KEY_PULSE_RINGS, count.coerceIn(1, 3)).apply()
    }

    fun getPulseSpeed(context: Context): String =
        prefs(context).getString(KEY_PULSE_SPEED, SPEED_NORMAL) ?: SPEED_NORMAL

    fun setPulseSpeed(context: Context, speed: String) {
        val safe = if (speed in listOf(SPEED_SLOW, SPEED_NORMAL, SPEED_FAST)) speed else SPEED_NORMAL
        prefs(context).edit().putString(KEY_PULSE_SPEED, safe).apply()
    }

    /**
     * Animation duration ka factor: dheemi 1.5 (der se ghoome),
     * normal 1.0, tez 0.6 (jaldi ghoome). Duration ko is se multiply karo.
     */
    fun speedFactor(context: Context): Float {
        return when (getPulseSpeed(context)) {
            SPEED_SLOW -> 1.5f
            SPEED_FAST -> 0.6f
            else -> 1.0f
        }
    }
}
