package com.raees.assistant

import android.content.Context
import android.util.Log

/**
 * Step 13 (v0.1.9, merged plan Section 2 H.48, test 90): community
 * routines.
 *
 * - Shared routine templates: doosre users ki banayi hui routines
 *   ke namune (subah kaam mode, raat neend mode, subah alarm).
 *   Templates sirf SAFE actions use karte hain (mode, alarm) —
 *   koi call, sms ya message nahi, is liye lagane par koi
 *   confirm nahi chahiye aur kisi ko call nahi jati.
 * - Default OFF: ijazat ke baghair kuch nahi hota. Switch on
 *   karne par hi templates dikhte hain aur lagte hain.
 * - Template lagana: RoutineEntity banti hai (source "community"),
 *   Room ka kaam background thread par (main thread par Room
 *   nahi chalta, Step 9 fix round 3 wala lesson).
 * - Koi server nahi: templates app ke andar built-in hain, abhi
 *   koi download nahi hota. Server se templates aana baad ka kaam
 *   hai, fake download nahi dikhaya jata.
 *
 * Log markers: "community templates listed count=",
 * "community template applied id=",
 * "community routines enabled=".
 */
object CommunityRoutines {

    private const val TAG = "RaeesCommunity"
    private const val PREFS = "raees_community"
    private const val KEY_ENABLED = "enabled"

    /** Aik shared template: id, title, trigger, action, note. */
    data class CommunityRoutine(
        val id: String,
        val title: String,
        val trigger: String,
        val actionText: String,
        val note: String
    )

    /** Community on hai ya off (default OFF). */
    fun isEnabled(context: Context): Boolean {
        return try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_ENABLED, false)
        } catch (e: Exception) {
            false
        }
    }

    /** Community on/off karo. */
    fun setEnabled(context: Context, on: Boolean) {
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_ENABLED, on).apply()
            Log.d(TAG, "community routines enabled=$on")
        } catch (e: Exception) {
            Log.e(TAG, "community toggle nahi hua: ${e.message}")
        }
    }

    /** Built-in shared templates (sirf SAFE actions: mode, alarm). */
    fun templates(): List<CommunityRoutine> = listOf(
        CommunityRoutine(
            id = "subah-kaam",
            title = "Subah kaam mode",
            trigger = "hour:7",
            actionText = "mode:kaam",
            note = "Subah 7 baje Kaam mode on"
        ),
        CommunityRoutine(
            id = "raat-neend",
            title = "Raat neend mode",
            trigger = "hour:23",
            actionText = "mode:neend",
            note = "Raat 11 baje Neend mode on"
        ),
        CommunityRoutine(
            id = "subah-alarm",
            title = "Subah alarm",
            trigger = "hour:22",
            actionText = "alarm:06:30",
            note = "Raat 10 baje subah 6:30 ka alarm"
        )
    )

    /** Templates ki list text mein (ijazat na ho to saaf mana). */
    fun listText(context: Context): String {
        if (!isEnabled(context)) {
            return "Community routines band hain. On karne par templates dikhenge."
        }
        val sb = StringBuilder()
        val all = templates()
        for (item in all) {
            sb.append(item.title).append(" - ").append(item.note).append("\n")
        }
        Log.d(TAG, "community templates listed count=${all.size}")
        return sb.toString().trim()
    }

    /**
     * Template lagao: RoutineEntity banti hai (source "community").
     * Community off ho ya template na mile to false. DB kaam
     * background thread par hota hai.
     */
    fun applyTemplate(context: Context, templateId: String): Boolean {
        if (!isEnabled(context)) {
            Log.d(TAG, "community template nahi laga, community off hai")
            return false
        }
        val found = templates().firstOrNull { it.id == templateId } ?: return false
        val appContext = context.applicationContext
        Thread {
            try {
                val rowId = RaeesDatabase.get(appContext).routineDao().insert(
                    RoutineEntity(
                        trigger = found.trigger,
                        action = found.actionText,
                        confidence = 0.9f,
                        timesSeen = 3,
                        lastRun = 0L,
                        enabled = true,
                        source = "community"
                    )
                )
                Log.d(TAG, "community template applied id=${found.id} row=$rowId")
            } catch (e: Exception) {
                Log.e(TAG, "community template nahi laga: ${e.message}")
            }
        }.start()
        return true
    }
}
