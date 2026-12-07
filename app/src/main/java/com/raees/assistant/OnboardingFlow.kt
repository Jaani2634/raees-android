package com.raees.assistant

import android.content.Context
import android.util.Log

/**
 * Step 6 (v0.1.9): per-user onboarding ka pehla hissa (routine
 * research section 7.2, test item 59).
 *
 * Naya user aaye to 5 sawal: naam, zubaan, kaam, subah ka waqt,
 * pasandida apps. Phir 6 starter routines (subah briefing, shaam
 * yaad dehani, neend mode, gaadi mode, to-do, mood music), aur
 * guest mode (bina naam ke bhi istemal ho, data sirf us phone par).
 *
 * OnboardingActivity pehle se hai (naam + zubaan wahan poochhe
 * jate hain); is flow mein kaam, subah ka waqt aur pasandida apps
 * judte hain, aur finish par starter routines banti hain.
 * RoutineEntity trigger/action wahi shapes hain jo baqi code
 * samajhta hai (hour:N, gaadi, open: jese DayRoutines mein).
 */
object OnboardingFlow {

    private const val TAG = "RaeesOnboard"
    private const val PREFS = "raees_onboarding_flow"
    private const val KEY_WORK = "work"
    private const val KEY_MORNING = "morning_time"
    private const val KEY_APPS = "favourite_apps"
    private const val KEY_GUEST = "guest"

    data class Answers(
        val name: String,
        val lang: String,
        val work: String,
        val morningTime: String,
        val favouriteApps: String,
        val guest: Boolean
    )

    /** 6 starter routines: trigger se action tak. */
    val STARTER_ROUTINES = listOf(
        "hour:7" to "briefing sunao",
        "hour:19" to "shaam ki yaad dehani",
        "hour:22" to "neend mode on karo",
        "gaadi" to "gaadi mode on karo",
        "hour:8" to "to-do banao",
        "hour:18" to "mood music chalao"
    )

    /** Jawab save karo (naam/zubaan SettingsStore mein, baqi yahan). */
    fun saveAnswers(context: Context, answers: Answers) {
        try {
            if (!answers.guest && answers.name.isNotBlank()) {
                SettingsStore.setAssistantName(context, answers.name)
            }
            SettingsStore.setSpeechLang(context, answers.lang)
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_WORK, answers.work)
                .putString(KEY_MORNING, answers.morningTime)
                .putString(KEY_APPS, answers.favouriteApps)
                .putBoolean(KEY_GUEST, answers.guest)
                .apply()
        } catch (e: Exception) {
            Log.e(TAG, "save answers failed: ${e.message}")
        }
    }

    fun isGuest(context: Context): Boolean {
        return try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_GUEST, false)
        } catch (e: Exception) {
            false
        }
    }

    /**
     * 6 starter routines banao (source "onboarding"). Pehle se
     * maujood trigger+action dobara nahi banta.
     */
    fun createStarterRoutines(context: Context): Int {
        return try {
            val dao = RaeesDatabase.get(context).routineDao()
            val existing = dao.recent(100)
                .map { it.trigger to it.action }.toSet()
            var made = 0
            for ((trigger, action) in STARTER_ROUTINES) {
                if (trigger to action in existing) continue
                dao.insert(
                    RoutineEntity(
                        trigger = trigger,
                        action = action,
                        confidence = 1.0f,
                        timesSeen = 0,
                        lastRun = 0L,
                        enabled = true,
                        source = "onboarding"
                    )
                )
                made++
            }
            Log.d(TAG, "starter routines=$made")
            made
        } catch (e: Exception) {
            Log.e(TAG, "starter routines failed: ${e.message}")
            0
        }
    }

    /**
     * Poora flow: jawab save karo, starter routines banao, log karo.
     * Background thread par, taake UI na ruke.
     */
    fun applyAnswers(context: Context, answers: Answers, onDone: (Int) -> Unit) {
        Thread {
            saveAnswers(context, answers)
            val made = createStarterRoutines(context)
            Log.d(TAG, "done routines=$made guest=${answers.guest}")
            onDone(made)
        }.start()
    }
}
