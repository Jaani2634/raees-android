package com.raees.assistant

import android.content.Context
import android.util.Log
import org.json.JSONObject

/**
 * Step 4 (v0.1.9, merged plan Section 2 D.15): routine suggester.
 *
 * Miner ki routine mile to Raees use 7 din sirf SUGGEST kare, chalaye
 * nahi (plan Section 5 rules, routine research earned autonomy):
 * - Har suggestion par confidence score dikhe (0 se 1).
 * - User approve kare to routine bane (Rulebook rule + RoutineEntity,
 *   source "miner suggest").
 * - User reject kare to miner use dobara suggest na kare (hamesha ke
 *   liye, us cluster ke liye).
 * - Suggest-first 7 din: suggestion suggestedOn se 7 din tak pending
 *   rehti hai, phir expire ho jati hai (dobara suggest ho sakti hai
 *   agar cluster abhi bhi ho).
 *
 * Suggest sirf confidence 0.8 ya zyada wale clusters par hota hai.
 * Koi routine khud nahi chalti, koi message/call/paise ka kaam is
 * raste se nahi hota.
 */
object RoutineSuggester {

    private const val TAG = "RaeesRoutineSuggester"

    /** Suggestion kitne din pending rahe, phir expire ho. */
    const val SUGGEST_DAYS = 7

    /** Pending suggestions lao (confidence zyada pehle). */
    fun pending(context: Context): List<RoutineSuggestionEntity> {
        return try {
            RaeesDatabase.get(context).routineSuggestionDao().pending()
        } catch (e: Exception) {
            Log.e(TAG, "pending failed: ${e.message}")
            emptyList()
        }
    }

    /**
     * Clusters se nayi suggestions banao. Jo cluster pehle se pending
     * ya approved hai use dobara suggest nahi karte; jo reject ho
     * chuka hai use kabhi dobara suggest nahi karte. Nayi suggestion
     * ki ids wapas deta hai.
     */
    fun suggestFromClusters(context: Context): List<Long> {
        val made = mutableListOf<Long>()
        try {
            val (clusters, links) = RoutineMiner.mineAll(context)
            val db = RaeesDatabase.get(context)
            val dao = db.routineSuggestionDao()
            for (c in clusters) {
                if (c.confidence < RoutineMiner.SUGGEST_MIN_CONFIDENCE) continue
                val center = RoutineMiner.timeCenter(c.type, c.key, c.hour)
                val clusterRow = db.routineClusterDao().byKindCenter("time", center) ?: continue
                val existing = dao.byCluster(clusterRow.id)
                if (existing.any { it.status == "pending" || it.status == "approved" }) continue
                if (existing.any { it.status == "rejected" }) {
                    Log.d(TAG, "skipped rejected cluster id=${clusterRow.id}")
                    continue
                }
                val text = "Lagta hai tum roz ${c.hour} baje ${c.key} kholte ho, routine bana dun?"
                val id = dao.insert(
                    RoutineSuggestionEntity(
                        clusterId = clusterRow.id,
                        text = text,
                        confidence = c.confidence,
                        suggestedOn = System.currentTimeMillis(),
                        status = "pending",
                        decidedOn = 0L
                    )
                )
                made.add(id)
                Log.d(TAG, "suggested id=$id cluster=${clusterRow.id} confidence=${c.confidence}")
            }
            for (link in links) {
                if (link.confidence < RoutineMiner.SUGGEST_MIN_CONFIDENCE) continue
                val center = RoutineMiner.sequenceCenter(link.firstType, link.firstKey, link.secondType, link.secondKey)
                val clusterRow = db.routineClusterDao().byKindCenter("sequence", center) ?: continue
                val existing = dao.byCluster(clusterRow.id)
                if (existing.any { it.status == "pending" || it.status == "approved" }) continue
                if (existing.any { it.status == "rejected" }) {
                    Log.d(TAG, "skipped rejected cluster id=${clusterRow.id}")
                    continue
                }
                val text = "Lagta hai ${link.firstKey} ke baad ${link.secondKey} khulta hai, routine bana dun?"
                val id = dao.insert(
                    RoutineSuggestionEntity(
                        clusterId = clusterRow.id,
                        text = text,
                        confidence = link.confidence,
                        suggestedOn = System.currentTimeMillis(),
                        status = "pending",
                        decidedOn = 0L
                    )
                )
                made.add(id)
                Log.d(TAG, "suggested id=$id cluster=${clusterRow.id} confidence=${link.confidence}")
            }
        } catch (e: Exception) {
            Log.e(TAG, "suggestFromClusters failed: ${e.message}")
        }
        return made
    }

    /**
     * User ne approve kiya: suggestion approved, Rulebook mein rule
     * bane, RoutineEntity bane (source "miner suggest"). Rule ka text
     * cluster se banta hai, taake routine ka matlab saaf ho.
     */
    fun approve(context: Context, id: Long): Boolean {
        return try {
            val db = RaeesDatabase.get(context)
            val suggestion = db.routineSuggestionDao().byId(id) ?: return false
            if (suggestion.status != "pending") return false
            db.routineSuggestionDao().update(
                suggestion.copy(status = "approved", decidedOn = System.currentTimeMillis())
            )
            val cluster = db.routineClusterDao().byId(suggestion.clusterId)
            var ruleId = -1L
            var routineId = -1L
            if (cluster != null) {
                val json = JSONObject(cluster.centerJson)
                val ruleText = if (cluster.kind == "time") {
                    "Roz ${json.optInt("hour")} baje ${json.optString("key")}"
                } else {
                    "${json.optString("firstKey")} ke baad ${json.optString("secondKey")}"
                }
                val proposed = Rulebook.proposeRule(context, ruleText, "routine", "miner suggest")
                if (proposed > 0) {
                    Rulebook.approveRule(context, proposed)
                    ruleId = proposed
                }
                val trigger = if (cluster.kind == "time") {
                    "hour:${json.optInt("hour")}"
                } else {
                    "after:${json.optString("firstKey")}"
                }
                val action = if (cluster.kind == "time") {
                    "open:${json.optString("key")}"
                } else {
                    "open:${json.optString("secondKey")}"
                }
                routineId = db.routineDao().insert(
                    RoutineEntity(
                        trigger = trigger,
                        action = action,
                        confidence = suggestion.confidence,
                        timesSeen = cluster.membersCount,
                        lastRun = System.currentTimeMillis(),
                        enabled = true,
                        source = "miner suggest"
                    )
                )
            }
            LearningLog.logSignal(
                context,
                "routine_approved",
                suggestion.text,
                "Routine banayi, rule id=$ruleId routine id=$routineId",
                "User ne approve kiya"
            )
            Log.d(TAG, "approved suggestion id=$id rule id=$ruleId routine id=$routineId")
            true
        } catch (e: Exception) {
            Log.e(TAG, "approve failed: ${e.message}")
            false
        }
    }

    /** User ne reject kiya: suggestion rejected, dobara suggest nahi hogi. */
    fun reject(context: Context, id: Long): Boolean {
        return try {
            val db = RaeesDatabase.get(context)
            val suggestion = db.routineSuggestionDao().byId(id) ?: return false
            if (suggestion.status != "pending") return false
            db.routineSuggestionDao().update(
                suggestion.copy(status = "rejected", decidedOn = System.currentTimeMillis())
            )
            LearningLog.logSignal(
                context,
                "routine_rejected",
                suggestion.text,
                "Tajweez hata di, dobara suggest nahi hogi",
                "User ne reject kiya"
            )
            Log.d(TAG, "rejected suggestion id=$id")
            true
        } catch (e: Exception) {
            Log.e(TAG, "reject failed: ${e.message}")
            false
        }
    }

    /** 7 din se zyada purani pending suggestions expire karo. */
    fun expireOld(context: Context): Int {
        return try {
            val db = RaeesDatabase.get(context)
            val cutoff = System.currentTimeMillis() - SUGGEST_DAYS * 24L * 60 * 60 * 1000
            var count = 0
            for (s in db.routineSuggestionDao().pending()) {
                if (s.suggestedOn < cutoff) {
                    db.routineSuggestionDao().update(s.copy(status = "expired", decidedOn = System.currentTimeMillis()))
                    count++
                }
            }
            if (count > 0) Log.d(TAG, "expired $count old suggestions")
            count
        } catch (e: Exception) {
            Log.e(TAG, "expireOld failed: ${e.message}")
            0
        }
    }
}
