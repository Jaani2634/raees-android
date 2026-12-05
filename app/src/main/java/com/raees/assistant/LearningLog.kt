package com.raees.assistant

import android.content.Context

/**
 * Stage 2 Step 3 (v0.1.8): Learning log.
 *
 * Har signal save hota hai: waqt, context (kis kaam par), Raees ne
 * kya kiya tha, user ne kya kiya. Bina context ke signal bekaar hai.
 *
 * Signals (routine research section 2.1): takeover, approve, reject,
 * edit, command, thumbs_up, thumbs_down, routine_fix, self_done,
 * repeat_command. Sab se qeemti signal user ka edit hai. Takeover
 * aik strong negative signal hai. Thumbs down kabhi chosen example
 * nahi banta, sirf rejected side banta hai.
 *
 * Ghalat seekhne se bachao (research section 5):
 * - Aik signal se rule nahi banta, kam se kam 2-3 dafa wahi signal
 *   aaye to rule bane (Rulebook.promoteFromSignals dekho).
 * - OTP, password aur bank wali baatein kabhi seekhne ke data mein
 *   nahi aati: logSignal aisi baat ko refuse karta hai.
 * - Cool-down: aik ghante mein 3 se zyada reject aayein to seekhna
 *   ruk jata hai (gusse wala session), Rulebook tab naya rule nahi
 *   banata.
 *
 * Saare calls synchronous hain: hamesha background thread se
 * call karo.
 */
object LearningLog {

    const val TAKEOVER = "takeover"
    const val APPROVE = "approve"
    const val REJECT = "reject"
    const val EDIT = "edit"
    const val COMMAND = "command"
    const val THUMBS_UP = "thumbs_up"
    const val THUMBS_DOWN = "thumbs_down"
    const val ROUTINE_FIX = "routine_fix"
    const val SELF_DONE = "self_done"
    const val REPEAT_COMMAND = "repeat_command"

    private const val COOL_DOWN_REJECTS = 3
    private const val COOL_DOWN_WINDOW_MS = 3_600_000L

    private val secretWords = listOf(
        "bank", "account number", "account no", "card number",
        "credit card", "debit card", "cnic", "password", "otp", "pin code"
    )

    /** Text mein secret (OTP/password/bank) hai ya nahi. */
    fun looksLikeSecret(text: String): Boolean {
        val lower = text.lowercase()
        if (Guardrails.containsSecret(lower)) return true
        return secretWords.any { lower.contains(it) }
    }

    /**
     * Signal save karo. Secret wali baat ho to save nahi hoti,
     * -1 wapas aata hai. Context chhota rakho (200 chars tak).
     */
    fun logSignal(
        context: Context,
        kind: String,
        contextText: String,
        raeesAction: String,
        userAction: String
    ): Long {
        if (looksLikeSecret(contextText) || looksLikeSecret(raeesAction) ||
            looksLikeSecret(userAction)
        ) {
            return -1L
        }
        return try {
            val db = RaeesDatabase.get(context)
            db.learningDao().insert(
                LearningEventEntity(
                    time = System.currentTimeMillis(),
                    kind = kind,
                    context = Guardrails.cleanOutput(contextText).take(200),
                    raeesAction = Guardrails.cleanOutput(raeesAction).take(200),
                    userAction = Guardrails.cleanOutput(userAction).take(200),
                    source = "signal"
                )
            )
        } catch (e: Exception) {
            -1L
        }
    }

    fun recent(context: Context, limit: Int = 50): List<LearningEventEntity> {
        return try {
            RaeesDatabase.get(context).learningDao().recent(limit)
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Is kind ke kitne signals aaye, pichle waqt se ab tak. */
    fun countSince(context: Context, kind: String, sinceMs: Long): Int {
        return try {
            RaeesDatabase.get(context).learningDao().countByKindSince(kind, sinceMs)
        } catch (e: Exception) {
            0
        }
    }

    /**
     * Cool-down: pichle aik ghante mein 3 ya zyada reject aaye to
     * seekhna ruko. Gusse wale session mein har reject ko alag
     * rule mat banao.
     */
    fun isCoolingDown(context: Context): Boolean {
        val since = System.currentTimeMillis() - COOL_DOWN_WINDOW_MS
        return countSince(context, REJECT, since) >= COOL_DOWN_REJECTS
    }

    /**
     * Haftay ka summary: har kind kitni dafa aaya, aur kaunse
     * context 2-3 dafa repeat hue (rule banne ke umeedwar).
     * "Main ne kya seekha" screen ka data.
     */
    data class WeeklySummary(
        val counts: Map<String, Int>,
        val repeated: List<RepeatedContext>
    )

    fun weeklySummary(context: Context): WeeklySummary {
        return try {
            val db = RaeesDatabase.get(context)
            val since = System.currentTimeMillis() - 7 * 86_400_000L
            val counts = db.learningDao().countsByKindSince(since)
                .associate { it.kind to it.c }
            val repeated = db.learningDao().repeatedContexts(since, 2)
            WeeklySummary(counts, repeated)
        } catch (e: Exception) {
            WeeklySummary(emptyMap(), emptyList())
        }
    }

    /** Aik signal delete karo ("ye mat seekho" ke liye). */
    fun deleteSignal(context: Context, id: Long) {
        try {
            RaeesDatabase.get(context).learningDao().deleteById(id)
        } catch (e: Exception) {
        }
    }

    /** Saara learning log delete karo (user ka "sab bhool jao"). */
    fun deleteAll(context: Context) {
        try {
            RaeesDatabase.get(context).learningDao().deleteAll()
        } catch (e: Exception) {
        }
    }
}
