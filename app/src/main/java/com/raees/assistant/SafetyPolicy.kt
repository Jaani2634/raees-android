package com.raees.assistant

import android.content.Context

/**
 * SAFETY RULE: jo kaam bahar jata hai wo khudkaar nahi hoga.
 *
 * OUTWARD (bahar): SMS bhejna, call karna, paise wala kaam, kuch post
 * karna, kuch delete karna. Ye hamesha user se poochha jayega, ya user
 * ki pehle se di hui permission se hoga. Kabhi khudkaar nahi.
 *
 * INTERNAL (andar): reminder, organize suggestion, routine, backup,
 * seekhna, proactive baat. Ye khudkaar hote hain, aur user in ko
 * settings se band kar sakta hai, aik saath ya aik aik karke.
 */
object SafetyPolicy {
    enum class Kind { INTERNAL, OUTWARD }

    private const val PREFS = "raees_launcher"

    fun needsConfirmation(kind: Kind): Boolean = kind == Kind.OUTWARD

    fun isAutomationMasterOn(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getBoolean("auto_master", true)
    }

    fun setAutomationMaster(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean("auto_master", on).apply()
    }

    fun isCategoryOn(context: Context, category: String): Boolean {
        if (!isAutomationMasterOn(context)) return false
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getBoolean("auto_$category", true)
    }

    fun setCategory(context: Context, category: String, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean("auto_$category", on).apply()
    }

    const val CAT_ROUTINES = "routines"
    const val CAT_REMINDERS = "reminders"
    const val CAT_ORGANIZE = "organize"
    const val CAT_LEARN = "learn"
    const val CAT_BACKUP = "backup"
    const val CAT_PROACTIVE = "proactive"
}
