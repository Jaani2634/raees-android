package com.raees.assistant

import android.content.Context

/**
 * Step 4 (v0.1.8): sessions + checkpoints + resume.
 *
 * - Session ka id aur summary SharedPreferences mein rehta hai (main
 *   thread par safe, tez); poori row sessions table mein bhi mirror
 *   hoti hai (Step 3 mein bani thi).
 * - 4 ghante ke waqfe ke baad nayi session shuru hoti hai; us se pehle
 *   band kar ke dobara kholo to wohi session resume hoti hai.
 * - Checkpoints table AgentLoop ke loop ki durable copy hai; hot path
 *   abhi bhi AgentLoop ka SharedPreferences checkpoint hai (woh kaam
 *   karta hai, usay chhera nahi), DB mein sirf record banta hai.
 * - DB kaam hamesha background thread par; result callback se milta hai.
 */
object SessionManager {

    private const val PREFS = "raees_session"
    private const val KEY_ID = "session_id"
    private const val KEY_LAST = "last_message"
    private const val KEY_SUMMARY = "summary"

    /** 4 ghante se zyada khamoshi ho to nayi session. */
    private const val SESSION_GAP_MS = 4L * 60 * 60 * 1000

    /**
     * Maujooda session ka id. Nayi session ho to id = shuru ka waqt
     * (millis, unique), aur row background mein sessions table mein
     * daal do. Main thread par safe hai.
     */
    fun ensureSession(context: Context): Long {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val oldId = prefs.getLong(KEY_ID, 0L)
        val last = prefs.getLong(KEY_LAST, 0L)
        if (oldId != 0L && now - last < SESSION_GAP_MS) return oldId
        val id = now
        prefs.edit()
            .putLong(KEY_ID, id)
            .putLong(KEY_LAST, now)
            .putString(KEY_SUMMARY, "")
            .apply()
        Thread {
            try {
                RaeesDatabase.get(context).sessionDao().insert(
                    SessionEntity(id = id, started = now, lastMessage = now, summary = "")
                )
            } catch (e: Exception) {
                // Row na bane to recordTurn dobara koshish karega.
            }
        }.start()
        return id
    }

    /** Ek turn (user + jawab) session mein save karo. */
    fun recordTurn(context: Context, userText: String, replyText: String) {
        val id = ensureSession(context)
        val now = System.currentTimeMillis()
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val editor = prefs.edit().putLong(KEY_LAST, now)
        if (prefs.getString(KEY_SUMMARY, "").isNullOrBlank() && userText.isNotBlank()) {
            editor.putString(KEY_SUMMARY, userText.take(80))
        }
        editor.apply()
        Thread {
            try {
                val dao = RaeesDatabase.get(context).sessionDao()
                val row = dao.byId(id)
                if (row == null) {
                    dao.insert(
                        SessionEntity(
                            id = id, started = id, lastMessage = now,
                            summary = userText.take(80)
                        )
                    )
                } else {
                    dao.update(
                        row.copy(
                            lastMessage = now,
                            summary = if (row.summary.isBlank()) userText.take(80) else row.summary
                        )
                    )
                }
            } catch (e: Exception) {
                // Session row miss ho to agli turn par phir banegi.
            }
        }.start()
    }

    /** Pichli session ka khulasa (ek line), ya null agar session purani ho. */
    fun resumeSummary(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val id = prefs.getLong(KEY_ID, 0L)
        val last = prefs.getLong(KEY_LAST, 0L)
        if (id == 0L) return null
        if (System.currentTimeMillis() - last >= SESSION_GAP_MS) return null
        val summary = prefs.getString(KEY_SUMMARY, "").orEmpty()
        return summary.ifBlank { null }
    }

    /**
     * App khulte hi pichli baat-cheet (aakhri 6 messages) wapas dikhao.
     * Session purani ho to khaali list — nayi shuruaat.
     */
    fun restoreHistory(context: Context, limit: Int = 6, onResult: (List<Pair<String, String>>) -> Unit) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val id = prefs.getLong(KEY_ID, 0L)
        val last = prefs.getLong(KEY_LAST, 0L)
        if (id == 0L || System.currentTimeMillis() - last >= SESSION_GAP_MS) {
            onResult(emptyList())
            return
        }
        Thread {
            try {
                val list = RaeesDatabase.get(context).chatDao().recent(limit)
                    .reversed().map { it.who to it.text }
                onResult(list)
            } catch (e: Exception) {
                onResult(emptyList())
            }
        }.start()
    }

    /** AgentLoop ke checkpoint ki durable copy checkpoints table mein. */
    fun saveCheckpoint(context: Context, sessionId: Long, step: String, toolCallsJson: String) {
        Thread {
            try {
                RaeesDatabase.get(context).checkpointDao().insert(
                    CheckpointEntity(
                        sessionId = sessionId, step = step,
                        toolCallsJson = toolCallsJson, created = System.currentTimeMillis()
                    )
                )
            } catch (e: Exception) {
                // Checkpoint miss ho to loop ka SharedPreferences checkpoint
                // abhi bhi kaam karta hai; ye sirf durable record hai.
            }
        }.start()
    }

    fun loadCheckpoint(context: Context, sessionId: Long, onResult: (CheckpointEntity?) -> Unit) {
        Thread {
            try {
                onResult(RaeesDatabase.get(context).checkpointDao().latestForSession(sessionId))
            } catch (e: Exception) {
                onResult(null)
            }
        }.start()
    }

    fun clearCheckpoints(context: Context, sessionId: Long) {
        Thread {
            try {
                RaeesDatabase.get(context).checkpointDao().deleteForSession(sessionId)
            } catch (e: Exception) {
                // Safai fail ho to agli dafa phir hogi.
            }
        }.start()
    }
}
