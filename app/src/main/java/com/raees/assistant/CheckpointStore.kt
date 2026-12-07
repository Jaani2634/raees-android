package com.raees.assistant

import android.content.Context
import android.util.Log
import org.json.JSONObject

/**
 * Step 11 (v0.1.9, Full Plan Section 2 H.38, test 81): checkpoint
 * resume.
 *
 * Kaam adhoora reh jaye to wahin se resume, dobara shuru nahi.
 * Approval interrupt ke waqt state save ho, app band ho jaye to
 * resume par wahin se chale. Har checkpoint par waqt, step aur
 * data save hota hai.
 *
 * Storage: checkpoints Room table, SessionManager ke save/load
 * helpers se (wahi table jo AgentLoop pehle se use karta hai).
 * Is file mein koi nayi table nahi, koi migration nahi.
 *
 * Purana checkpoint (1 ghante se zyada purana, AgentLoop wala
 * rule) resume nahi hota, delete ho jata hai aur saaf bataya
 * jata hai ke waqt guzar gaya, dobara shuru karein.
 */
object CheckpointStore {

    private const val TAG = "RaeesCheckpoint"
    const val MAX_AGE_MS = 60L * 60L * 1000L

    data class Checkpoint(
        val sessionId: Long,
        val step: Int,
        val state: Map<String, String>,
        val created: Long
    )

    /** State map ko JSON string banao (pure function, testable). */
    fun stateToJson(state: Map<String, String>): String {
        val json = JSONObject()
        for ((key, value) in state) {
            json.put(key, value)
        }
        return json.toString()
    }

    /** JSON string ko wapas state map banao, kharab JSON par khaali map. */
    fun jsonToState(json: String): Map<String, String> {
        val out = mutableMapOf<String, String>()
        if (json.isBlank()) return out
        try {
            val obj = JSONObject(json)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                out[key] = obj.optString(key, "")
            }
        } catch (e: Exception) {
            Log.d(TAG, "checkpoint json kharab: ${e.message}")
        }
        return out
    }

    /** Checkpoint save karo (background par hota hai). */
    fun save(
        context: Context,
        sessionId: Long,
        step: Int,
        state: Map<String, String>
    ) {
        SessionManager.saveCheckpoint(
            context, sessionId, step, stateToJson(state)
        )
        Log.d(TAG, "checkpoint saved session=$sessionId step=$step")
    }

    /** Approval interrupt par save karo: tool aur text state mein. */
    fun saveOnInterrupt(
        context: Context,
        sessionId: Long,
        step: Int,
        tool: String,
        text: String
    ) {
        save(
            context, sessionId, step,
            mapOf("tool" to tool, "text" to text, "kind" to "approval_interrupt")
        )
    }

    /**
     * Resume: taza checkpoint ho to wahi state wapas, warna null.
     * Purana checkpoint delete ho jata hai. Callback background
     * thread se nahi, caller ki thread par nahi aata, is liye
     * Activity mein runOnUiThread use karein.
     */
    fun resume(
        context: Context,
        sessionId: Long,
        onResult: (Checkpoint?) -> Unit
    ) {
        SessionManager.loadCheckpoint(context, sessionId) { entity ->
            if (entity == null) {
                onResult(null)
                return@loadCheckpoint
            }
            val age = System.currentTimeMillis() - entity.created
            if (age > MAX_AGE_MS) {
                SessionManager.clearCheckpoints(context, sessionId)
                Log.d(TAG, "checkpoint purana tha, delete kar diya session=$sessionId")
                onResult(null)
                return@loadCheckpoint
            }
            onResult(
                Checkpoint(
                    entity.sessionId, entity.step,
                    jsonToState(entity.toolCallsJson), entity.created
                )
            )
        }
    }

    /** Is session ke checkpoints saaf karo (kaam poora ho jaye to). */
    fun clear(context: Context, sessionId: Long) {
        SessionManager.clearCheckpoints(context, sessionId)
    }

    /** Resume ka aik line summary, screen par dikhane ke liye. */
    fun resumeSummary(checkpoint: Checkpoint?): String {
        if (checkpoint == null) {
            return "Koi adhoora kaam nahi mila, naya kaam shuru karein"
        }
        val tool = checkpoint.state["tool"].orEmpty()
        val text = checkpoint.state["text"].orEmpty()
        val toolPart = if (tool.isNotBlank()) " ($tool)" else ""
        val textPart = if (text.isNotBlank()) ": $text" else ""
        return "Adhoora kaam step ${checkpoint.step} se resume ho raha hai$toolPart$textPart"
    }
}
