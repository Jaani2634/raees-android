package com.raees.assistant

import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.util.Log
import org.json.JSONObject

/**
 * Step 4 (v0.1.9, merged plan Section 2 D.17): modes.
 *
 * Teen modes, aik on karo to kayi settings aik sath badlein:
 * - Neend: brightness kam, briefing band, DND alarms-only (sirf agar
 *   user ne Notification Policy access Settings se di ho, warna sirf
 *   flag save hota hai aur screen par hint dikhta hai).
 * - Kaam: brightness normal, sirf kaam wali apps ki notification ka
 *   flag (asal filtering NotificationListener mein Step 8+ mein
 *   aayega, yahan sirf setting save hoti hai, koi daawa nahi).
 * - Gaadi: bara text, sirf voice, chhote jawab (CarMode wala pattern).
 *
 * Modes Modes table mein save hote hain (settings JSON), current mode
 * SharedPreferences "raees_modes" mein. Aik waqt par aik hi mode on
 * hota hai. Koi mode khud call/message nahi karta, sirf settings
 * badalta hai.
 */
object ModesManager {

    private const val TAG = "RaeesModes"
    private const val PREFS = "raees_modes"
    private const val KEY_CURRENT = "current_mode"
    private const val KEY_BRIGHTNESS = "mode_brightness"
    private const val KEY_BIG_TEXT = "mode_big_text"
    private const val KEY_VOICE_ONLY = "mode_voice_only"
    private const val KEY_BRIEFING = "mode_briefing"

    const val MODE_NEEND = "Neend"
    const val MODE_KAAM = "Kaam"
    const val MODE_GAADI = "Gaadi"

    val ALL_MODES = listOf(MODE_NEEND, MODE_KAAM, MODE_GAADI)

    private fun defaultSettings(name: String): JSONObject {
        return when (name) {
            MODE_NEEND -> JSONObject().apply {
                put("brightness", 20)
                put("briefing", false)
                put("dnd", "alarms")
                put("voice_only", false)
                put("big_text", false)
            }
            MODE_KAAM -> JSONObject().apply {
                put("brightness", 80)
                put("briefing", true)
                put("dnd", "off")
                put("voice_only", false)
                put("big_text", false)
                put("work_only_notifications", true)
            }
            MODE_GAADI -> JSONObject().apply {
                put("brightness", 100)
                put("briefing", true)
                put("dnd", "off")
                put("voice_only", true)
                put("big_text", true)
            }
            else -> JSONObject()
        }
    }

    /** Pehli dafa teenon modes table mein daalo (agar khaali ho). */
    fun seedDefaults(context: Context) {
        try {
            val dao = RaeesDatabase.get(context).modeDao()
            if (dao.all().isNotEmpty()) return
            for (name in ALL_MODES) {
                dao.insert(
                    ModeEntity(
                        name = name,
                        settingsJson = defaultSettings(name).toString(),
                        enabled = false
                    )
                )
            }
            Log.d(TAG, "seeded 3 default modes")
        } catch (e: Exception) {
            Log.e(TAG, "seedDefaults failed: ${e.message}")
        }
    }

    fun listModes(context: Context): List<ModeEntity> {
        seedDefaults(context)
        return try {
            RaeesDatabase.get(context).modeDao().all()
        } catch (e: Exception) {
            Log.e(TAG, "listModes failed: ${e.message}")
            emptyList()
        }
    }

    fun currentMode(context: Context): String? {
        val name = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_CURRENT, null)
        return if (name.isNullOrBlank()) null else name
    }

    fun isModeOn(context: Context, name: String): Boolean {
        return currentMode(context) == name
    }

    /** DND ke liye user ki ijazat hai ya nahi (Settings se milti hai). */
    fun hasDndAccess(context: Context): Boolean {
        return try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.isNotificationPolicyAccessGranted
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Mode on karo: us ki row enabled, baqi disabled, current save.
     * DND sirf tab lagta hai jab ijazat ho, warna sirf log + hint.
     * Brightness activity par applyToActivity se lagti hai (window
     * attributes ke liye Activity chahiye).
     */
    fun applyMode(context: Context, name: String): Boolean {
        if (name !in ALL_MODES) return false
        return try {
            seedDefaults(context)
            val db = RaeesDatabase.get(context)
            for (mode in db.modeDao().all()) {
                db.modeDao().update(mode.copy(enabled = mode.name == name))
            }
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_CURRENT, name).apply()
            val settings = JSONObject(db.modeDao().byName(name)?.settingsJson ?: "{}")
            // Settings prefs mein bhi save karo, taake applyToActivity
            // aur isBigText jese reads main thread se DB ke baghair
            // hon (Room main thread par nahi chalta).
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(KEY_BRIGHTNESS, settings.optInt("brightness", -1))
                .putBoolean(KEY_BIG_TEXT, settings.optBoolean("big_text", false))
                .putBoolean(KEY_VOICE_ONLY, settings.optBoolean("voice_only", false))
                .putBoolean(KEY_BRIEFING, settings.optBoolean("briefing", true))
                .apply()
            val dnd = settings.optString("dnd", "off")
            if (dnd == "alarms") {
                if (hasDndAccess(context)) {
                    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALARMS)
                    Log.d(TAG, "mode on $name, DND alarms-only lag gaya")
                } else {
                    Log.d(TAG, "mode on $name, DND ijazat nahi hai, Settings se dein")
                }
            } else if (hasDndAccess(context)) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
            }
            Log.d(TAG, "mode on $name brightness=${settings.optInt("brightness", -1)} voice_only=${settings.optBoolean("voice_only", false)} big_text=${settings.optBoolean("big_text", false)}")
            true
        } catch (e: Exception) {
            Log.e(TAG, "applyMode failed: ${e.message}")
            false
        }
    }

    /** Sab modes band karo, brightness system wali wapas. */
    fun turnOff(context: Context) {
        try {
            val db = RaeesDatabase.get(context)
            for (mode in db.modeDao().all()) {
                db.modeDao().update(mode.copy(enabled = false))
            }
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().remove(KEY_CURRENT)
                .remove(KEY_BRIGHTNESS).remove(KEY_BIG_TEXT)
                .remove(KEY_VOICE_ONLY).remove(KEY_BRIEFING).apply()
            if (hasDndAccess(context)) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
            }
            Log.d(TAG, "all modes off")
        } catch (e: Exception) {
            Log.e(TAG, "turnOff failed: ${e.message}")
        }
    }

    /** Current mode ki brightness activity ki window par lagao. */
    fun applyToActivity(activity: Activity) {
        try {
            val name = currentMode(activity) ?: return
            val brightness = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(KEY_BRIGHTNESS, -1)
            if (brightness in 0..100) {
                val attrs = activity.window.attributes
                attrs.screenBrightness = brightness / 100f
                activity.window.attributes = attrs
            }
            Log.d(TAG, "activity brightness $brightness mode $name")
        } catch (e: Exception) {
            Log.e(TAG, "applyToActivity failed: ${e.message}")
        }
    }

    /** Gaadi mode on hai to bara text + sirf voice. */
    fun isBigText(context: Context): Boolean {
        if (currentMode(context) == null) return false
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_BIG_TEXT, false)
    }

    fun isVoiceOnly(context: Context): Boolean {
        if (currentMode(context) == null) return false
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_VOICE_ONLY, false)
    }

    /** Neend mode on hai to briefing band hai. */
    fun isBriefingOn(context: Context): Boolean {
        if (currentMode(context) == null) return true
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_BRIEFING, true)
    }
}
