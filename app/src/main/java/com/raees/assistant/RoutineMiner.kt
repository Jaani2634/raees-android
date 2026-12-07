package com.raees.assistant

import android.content.Context
import android.util.Log
import org.json.JSONObject

/**
 * Step 4 (v0.1.9, merged plan Section 2 D.14-16): routine miner.
 *
 * Haftay bhar ke habit events (waqt, app, jagah) se pattern nikalta hai:
 * - Time clusters: aik hi kaam roz aik hi waqt par (DBSCAN, 1-D, hour
 *   par, eps 1 ghanta, kam se kam 4 alag din 5 din ki window mein).
 * - Sequence miner: "ye kaam is ke baad hota hai" (30 min ke andar
 *   lagatar events, kam se kam 3 dafa).
 *
 * Sab kuch phone par, offline, SQLite se. Raw events kabhi phone se
 * bahar nahi jate (plan Section 3.3). Mining WorkManager se raat ko
 * charging par chalta hai (RoutineMinerWorker), din mein battery nahi
 * khata. OTP, password aur bank wali baatein seekhne ke data mein kabhi
 * nahi aatin (LearningLog.looksLikeSecret check, Rulebook jesa).
 *
 * Confidence: time cluster ke liye alag din / 5 (4 din = 0.8, 5 din =
 * 1.0); sequence ke liye count / 4 (4 dafa = 1.0). Suggest sirf
 * confidence 0.8 ya zyada par hota hai (RoutineSuggester).
 */
object RoutineMiner {

    private const val TAG = "RaeesRoutineMiner"

    /** Kitne din peeche dekho. */
    const val WINDOW_DAYS = 5

    /** Cluster ke liye kam se kam kitne alag din chahiye. */
    const val MIN_DAYS = 4

    /** Cluster ke liye kam se kam kitne events chahiye. */
    const val MIN_COUNT = 4

    /** Sequence: do events ke beech zyada se zyada kitne minute. */
    const val SEQUENCE_WINDOW_MIN = 30

    /** Sequence ke liye kam se kam kitni dafa. */
    const val MIN_SEQUENCE_COUNT = 3

    /** Suggest ke liye kam se kam confidence. */
    const val SUGGEST_MIN_CONFIDENCE = 0.8f

    data class TimeCluster(
        val type: String,
        val key: String,
        val hour: Int,
        val daysSeen: Int,
        val count: Int,
        val confidence: Float
    )

    data class SequenceLink(
        val firstType: String,
        val firstKey: String,
        val secondType: String,
        val secondKey: String,
        val count: Int,
        val confidence: Float
    )

    /**
     * 1-D DBSCAN: ghanton ki list mein density clusters dhoondo.
     * eps ghante ka farq hai, minPts kam se kam points hain. Aik point
     * core hai agar us ke eps andar minPts points hon; cluster woh
     * points hain jo core se chain se jure hon. Wapas har cluster ke
     * ghante (sorted) deta hai. 23 aur 0 ke beech ka wrap nahi ginna
     * jata (aadhi raat ke paar wale pattern alag cluster bante hain,
     * ye jaan kar chhora hai).
     */
    fun dbscanHours(hours: List<Int>, eps: Int = 1, minPts: Int = MIN_DAYS): List<List<Int>> {
        if (hours.isEmpty()) return emptyList()
        val sorted = hours.sorted()
        val visited = BooleanArray(sorted.size)
        val clusters = mutableListOf<List<Int>>()
        fun neighbors(index: Int): List<Int> {
            val out = mutableListOf<Int>()
            for (j in sorted.indices) {
                if (kotlin.math.abs(sorted[j] - sorted[index]) <= eps) out.add(j)
            }
            return out
        }
        for (i in sorted.indices) {
            if (visited[i]) continue
            visited[i] = true
            val seed = neighbors(i)
            if (seed.size < minPts) continue
            val cluster = mutableListOf<Int>()
            cluster.add(sorted[i])
            val queue = ArrayDeque<Int>()
            queue.addAll(seed)
            while (queue.isNotEmpty()) {
                val j = queue.removeFirst()
                if (!visited[j]) {
                    visited[j] = true
                    val more = neighbors(j)
                    if (more.size >= minPts) {
                        for (k in more) if (!visited[k]) queue.addLast(k)
                    }
                }
                if (sorted[j] !in cluster) cluster.add(sorted[j])
            }
            clusters.add(cluster.sorted())
        }
        return clusters
    }

    /** Aakhri 5 din ke events se time clusters nikalo. */
    fun mineTimeClusters(context: Context): List<TimeCluster> {
        return try {
            val since = System.currentTimeMillis() - WINDOW_DAYS * 24L * 60 * 60 * 1000
            val events = RaeesDatabase.get(context).habitDao().since(since)
                .filter { !LearningLog.looksLikeSecret(it.key) && !LearningLog.looksLikeSecret(it.type) }
            val out = mutableListOf<TimeCluster>()
            for ((groupKey, group) in events.groupBy { Pair(it.type, it.key) }) {
                val hours = group.map { it.hour }
                val clusters = dbscanHours(hours)
                for (hourSet in clusters) {
                    val members = group.filter { it.hour in hourSet }
                    val days = members.map {
                        it.timestamp / (24L * 60 * 60 * 1000)
                    }.distinct().size
                    if (days < MIN_DAYS || members.size < MIN_COUNT) continue
                    val hour = hourSet.groupingBy { it }.eachCount()
                        .maxByOrNull { it.value }?.key ?: hourSet.first()
                    val confidence = (days.toFloat() / WINDOW_DAYS).coerceAtMost(1f)
                    out.add(
                        TimeCluster(
                            type = groupKey.first,
                            key = groupKey.second,
                            hour = hour,
                            daysSeen = days,
                            count = members.size,
                            confidence = confidence
                        )
                    )
                    Log.d(
                        TAG,
                        "cluster ${groupKey.first} ${groupKey.second} hour=$hour days=$days count=${members.size} confidence=$confidence"
                    )
                }
            }
            out.sortedByDescending { it.confidence }
        } catch (e: Exception) {
            Log.e(TAG, "mineTimeClusters failed: ${e.message}")
            emptyList()
        }
    }

    /** Aakhri 5 din ke events se sequence links nikalo. */
    fun mineSequences(context: Context): List<SequenceLink> {
        return try {
            val since = System.currentTimeMillis() - WINDOW_DAYS * 24L * 60 * 60 * 1000
            val events = RaeesDatabase.get(context).habitDao().since(since)
                .filter { !LearningLog.looksLikeSecret(it.key) && !LearningLog.looksLikeSecret(it.type) }
                .sortedBy { it.timestamp }
            val pairs = mutableMapOf<String, Int>()
            val pairKeys = mutableMapOf<String, Pair<Pair<String, String>, Pair<String, String>>>()
            for (i in 0 until events.size - 1) {
                val first = events[i]
                val second = events[i + 1]
                if (first.type == second.type && first.key == second.key) continue
                if (first.timestamp / (24L * 60 * 60 * 1000) != second.timestamp / (24L * 60 * 60 * 1000)) continue
                val gapMin = (second.timestamp - first.timestamp) / 60000
                if (gapMin < 0 || gapMin > SEQUENCE_WINDOW_MIN) continue
                val id = "${first.type}:${first.key}->${second.type}:${second.key}"
                pairs[id] = (pairs[id] ?: 0) + 1
                pairKeys[id] = Pair(Pair(first.type, first.key), Pair(second.type, second.key))
            }
            val out = mutableListOf<SequenceLink>()
            for ((id, count) in pairs) {
                if (count < MIN_SEQUENCE_COUNT) continue
                val (first, second) = pairKeys[id] ?: continue
                val confidence = (count.toFloat() / 4f).coerceAtMost(1f)
                out.add(
                    SequenceLink(
                        firstType = first.first,
                        firstKey = first.second,
                        secondType = second.first,
                        secondKey = second.second,
                        count = count,
                        confidence = confidence
                    )
                )
                Log.d(
                    TAG,
                    "sequence ${first.second} -> ${second.second} count=$count confidence=$confidence"
                )
            }
            out.sortedByDescending { it.confidence }
        } catch (e: Exception) {
            Log.e(TAG, "mineSequences failed: ${e.message}")
            emptyList()
        }
    }

    /**
     * Cluster ka markaz aik hi tareeqe se banao (miner aur suggester
     * dono yahi istemal karte hain, taake byKindCenter hamesha mile).
     */
    fun timeCenter(type: String, key: String, hour: Int): String {
        return JSONObject().apply {
            put("type", type)
            put("key", key)
            put("hour", hour)
        }.toString()
    }

    fun sequenceCenter(
        firstType: String,
        firstKey: String,
        secondType: String,
        secondKey: String
    ): String {
        return JSONObject().apply {
            put("firstType", firstType)
            put("firstKey", firstKey)
            put("secondType", secondType)
            put("secondKey", secondKey)
        }.toString()
    }

    /**
     * Dono miners chalao aur clusters RoutineClusters table mein save
     * karo (wahi kind + centerJson ho to update, warna insert).
     */
    fun mineAll(context: Context): Pair<List<TimeCluster>, List<SequenceLink>> {
        val clusters = mineTimeClusters(context)
        val links = mineSequences(context)
        try {
            val db = RaeesDatabase.get(context)
            for (c in clusters) {
                val center = timeCenter(c.type, c.key, c.hour)
                val existing = db.routineClusterDao().byKindCenter("time", center)
                if (existing != null) {
                    db.routineClusterDao().update(
                        existing.copy(membersCount = c.count, confidence = c.confidence, created = System.currentTimeMillis())
                    )
                } else {
                    db.routineClusterDao().insert(
                        RoutineClusterEntity(
                            kind = "time",
                            centerJson = center,
                            membersCount = c.count,
                            confidence = c.confidence,
                            created = System.currentTimeMillis()
                        )
                    )
                }
            }
            for (link in links) {
                val center = sequenceCenter(link.firstType, link.firstKey, link.secondType, link.secondKey)
                val existing = db.routineClusterDao().byKindCenter("sequence", center)
                if (existing != null) {
                    db.routineClusterDao().update(
                        existing.copy(membersCount = link.count, confidence = link.confidence, created = System.currentTimeMillis())
                    )
                } else {
                    db.routineClusterDao().insert(
                        RoutineClusterEntity(
                            kind = "sequence",
                            centerJson = center,
                            membersCount = link.count,
                            confidence = link.confidence,
                            created = System.currentTimeMillis()
                        )
                    )
                }
            }
            Log.d(TAG, "mineAll done clusters=${clusters.size} links=${links.size}")
        } catch (e: Exception) {
            Log.e(TAG, "mineAll save failed: ${e.message}")
        }
        return Pair(clusters, links)
    }

    /**
     * Hafte ki routine summary (plan Section 2 D.16): on-device Qwen
     * ho to us se likhwao, warna clusters se seedha Roman Urdu khulasa
     * banao. Raw events phone se bahar nahi jate, summary bhi phone
     * par banti hai.
     */
    fun weeklySummary(context: Context): String {
        val clusters = try {
            RaeesDatabase.get(context).routineClusterDao().all()
        } catch (e: Exception) {
            emptyList()
        }
        if (clusters.isEmpty()) {
            return "Is hafte koi routine nahi mili, aadat bane gi to bata dunga."
        }
        val lines = clusters.map { c ->
            try {
                val json = JSONObject(c.centerJson)
                if (c.kind == "time") {
                    "Roz ${json.optInt("hour")} baje ${json.optString("key")} (${(c.confidence * 100).toInt()}% yaqeen)"
                } else {
                    "${json.optString("firstKey")} ke baad ${json.optString("secondKey")} (${(c.confidence * 100).toInt()}% yaqeen)"
                }
            } catch (e: Exception) {
                "Routine (${(c.confidence * 100).toInt()}% yaqeen)"
            }
        }
        val factual = "Is hafte ki routines:\n" + lines.joinToString("\n")
        if (!OfflineBrain.modelExists(context)) return factual
        return try {
            val reply = LiteBrain.reply(
                context,
                "In routines ka aik chhota sa khulasa Roman Urdu mein likho: ${lines.joinToString("; ")}",
                emptyList()
            )
            if (reply.isBlank()) factual else reply
        } catch (e: Exception) {
            factual
        }
    }
}
