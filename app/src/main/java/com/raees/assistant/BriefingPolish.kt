package com.raees.assistant

import android.content.Context
import android.util.Log
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Step 10 (v0.1.9, merged plan Section 2 G.29, test 75): briefing
 * polish — subah aur shaam ki briefing, routine ke hisaab se.
 *
 * BriefingBuilder ko haath nahi lagaya, ye wrapper hai:
 * - Sources dikhte hain: har briefing ke neeche likha hota hai ke
 *   mosam, khabrein, aadat, to-do aur calendar kahan se aaye.
 * - Cache par saaf label: purani briefing ho to likha hota hai ke
 *   ye kal ka cache hai (ya us se purani), taaza hone ka dawa nahi.
 * - Shaam ki briefing mein din khatam ka hisaab bhi judta hai
 *   (DayRoutines endDay: backup check, kal ke kaam, Neend mode).
 */
object BriefingPolish {

    private const val TAG = "RaeesBriefing10"
    private const val PREFS = "raees_briefing"
    private const val KEY_LAST_TEXT = "last_text"
    private const val KEY_LAST_TIME = "last_time"

    const val SOURCES_FOOTER =
        "Sources: Mosam (Open-Meteo), Khabrein (Google News RSS), Aadat, To-do, Calendar."

    /** Aik briefing par polish lagao: cache label + sources. */
    fun polish(context: Context, briefing: BriefingBuilder.Briefing): String {
        val out = StringBuilder()
        out.append(briefing.text)
        if (!briefing.fresh) {
            val label = cacheLabelFor(briefing.generatedAt)
            out.append("\n\n").append(label)
            Log.d(TAG, "briefing10 $label")
        }
        out.append("\n\n").append(SOURCES_FOOTER)
        Log.d(TAG, "briefing10 sources")
        return out.toString()
    }

    /** Subah ya shaam ki briefing banao, polish ke saath. */
    fun build(context: Context, isOnline: Boolean, evening: Boolean, onDone: (String) -> Unit) {
        BriefingBuilder.build(context, isOnline) { briefing ->
            var text = polish(context, briefing)
            if (evening) {
                DayRoutines.endDay(context) { endText ->
                    text += "\n\nShaam ka hisaab:\n$endText"
                    Log.d(TAG, "briefing10 shaam")
                    onDone(text)
                }
            } else {
                onDone(text)
            }
        }
    }

    /** Cache kitna purana hai: aaj ka, kal ka, ya us se purana. */
    fun cacheLabel(context: Context): String {
        val at = try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getLong(KEY_LAST_TIME, 0L)
        } catch (e: Exception) {
            0L
        }
        if (at <= 0L) return "koi cache nahi hai"
        return cacheLabelFor(at)
    }

    private fun cacheLabelFor(at: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale("en", "PK"))
        val day = fmt.format(Date(at))
        val today = fmt.format(Date())
        val label = when {
            day == today -> "aaj ka cache hai"
            day == yesterday() -> "kal ka cache hai"
            else -> "purani briefing hai, $day ki"
        }
        if (label == "kal ka cache hai") Log.d(TAG, "briefing10 kal ka cache")
        return label
    }

    private fun yesterday(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale("en", "PK"))
        return fmt.format(Date(System.currentTimeMillis() - 24L * 60 * 60 * 1000))
    }

    /** Test ke liye: kal ki cache briefing banao. */
    fun seedCacheForTest(context: Context, text: String, timeMs: Long) {
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_LAST_TEXT, text)
                .putLong(KEY_LAST_TIME, timeMs)
                .apply()
            Log.d(TAG, "briefing10 test cache seed hui")
        } catch (e: Exception) {
            Log.e(TAG, "test cache seed nahi hui: ${e.message}")
        }
    }
}
