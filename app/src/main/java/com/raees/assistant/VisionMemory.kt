package com.raees.assistant

import android.content.Context
import android.util.Log
import java.util.Calendar

/**
 * Vision v0.2.0 Step 4: Vision Memory (plan function 7,
 * Section 5 step 4, hard rules Section 7).
 *
 * Jo dekha wo yaad rakhna: scene line, objects, chehre aur
 * text Room table vision_memories mein save hote hain. Kal
 * poocho to bataye ke kal tum ne kya dekha tha.
 *
 * - Memory sirf phone par: Room table, server par kabhi nahi
 *   jati. Backup mein sirf is liye hai taake dobara install
 *   par yaadein wapas aa jayein (BackupHelper).
 * - Har yaad par ownerUserId hota hai (row isolation, Step 12
 *   wala pattern): apni yaadein hi dikhti hain.
 * - Photo ka rasta save hota hai, photo khud nahi (photo sirf
 *   user kahe to save hoti hai, VisionActivity wala rule).
 * - Guess nahi: kal kuch yaad na ho to saaf kaho "Kal kuch
 *   yaad nahi hai", invent nahi karna.
 *
 * Thread rule: save/recall/clear kabhi main thread par nahi
 * (Room main thread par mana hai). Hook aur VisionActivity
 * dono background thread par chalate hain.
 *
 * Log markers: "vision memory saved", "vision memory recall
 * count=", "vision memory empty", "vision memory count=",
 * "vision memory cleared".
 */
object VisionMemory {

    private const val TAG = "RaeesVisionMemory"
    private const val MAX_RECALL_SHOWN = 3
    private const val DAY_MS = 24L * 60L * 60L * 1000L

    /**
     * Detection result se memory banao (pure): objects aik
     * line mein, scene line wesi hi, waqt abhi ka.
     */
    fun buildMemory(
        userId: String,
        result: VisionDetector.VisionResult,
        sceneLine: String,
        photoPath: String?
    ): VisionMemoryEntity {
        val objectsText = result.objects.joinToString(", ") { obj ->
            "${obj.labelUrdu} (${(obj.confidence * 100).toInt()}%)"
        }
        return VisionMemoryEntity(
            userId = userId,
            sceneLine = sceneLine,
            objects = objectsText,
            faces = result.faces,
            text = result.text,
            photoPath = photoPath,
            time = System.currentTimeMillis()
        )
    }

    /** Din ki shuruaat (aadhi raat) ka waqt, pure. */
    fun dayStartMs(time: Long): Long {
        val cal = Calendar.getInstance()
        cal.timeInMillis = time
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    /** Kal ke din ki range (shuru, khatam), pure. */
    fun yesterdayRange(now: Long): Pair<Long, Long> {
        val todayStart = dayStartMs(now)
        return Pair(todayStart - DAY_MS, todayStart)
    }

    /**
     * Yaadein Urdu line mein likho (pure): zyada se zyada 3,
     * har aik scene line. Khaali hon to saaf kaho.
     */
    fun formatRecall(
        entries: List<VisionMemoryEntity>,
        dayLabel: String
    ): String {
        if (entries.isEmpty()) {
            return "$dayLabel kuch yaad nahi hai."
        }
        val shown = entries.take(MAX_RECALL_SHOWN)
        val lines = shown.joinToString("; ") { it.sceneLine }
        return "$dayLabel tum ne dekha tha: $lines"
    }

    /**
     * Memory save karo (background thread par hi): id wapas,
     * na ho to -1. Log marker ke saath.
     */
    fun save(
        context: Context,
        userId: String,
        result: VisionDetector.VisionResult,
        sceneLine: String,
        photoPath: String?
    ): Long {
        return try {
            val id = RaeesDatabase.get(context).visionMemoryDao().insert(
                buildMemory(userId, result, sceneLine, photoPath)
            )
            Log.d(TAG, "vision memory saved id=$id line=$sceneLine")
            id
        } catch (e: Exception) {
            Log.d(TAG, "vision memory save nahi hua: ${e.message}")
            -1L
        }
    }

    /**
     * Kisi din ki yaadein lao (background thread par hi):
     * time range se, nayi pehle. Log marker ke saath.
     */
    fun recallDay(
        context: Context,
        userId: String,
        startMs: Long,
        endMs: Long
    ): List<VisionMemoryEntity> {
        return try {
            val found = RaeesDatabase.get(context).visionMemoryDao()
                .byDay(userId, startMs, endMs)
            Log.d(TAG, "vision memory recall count=${found.size}")
            found
        } catch (e: Exception) {
            Log.d(TAG, "vision memory recall nahi hua: ${e.message}")
            emptyList()
        }
    }

    /**
     * Kal ki yaadein Urdu line mein (background thread par hi):
     * "Kal tum ne dekha tha: ..." ya "Kal kuch yaad nahi hai."
     */
    fun yesterdayLine(context: Context, userId: String, now: Long): String {
        val range = yesterdayRange(now)
        val found = recallDay(context, userId, range.first, range.second)
        if (found.isEmpty()) {
            Log.d(TAG, "vision memory empty day=kal")
        }
        return formatRecall(found, "Kal")
    }

    /** Aakhri yaadein lao (background thread par hi). */
    fun recent(
        context: Context,
        userId: String,
        limit: Int
    ): List<VisionMemoryEntity> {
        return try {
            RaeesDatabase.get(context).visionMemoryDao().recent(userId, limit)
        } catch (e: Exception) {
            Log.d(TAG, "vision memory recent nahi hua: ${e.message}")
            emptyList()
        }
    }

    /** Kul kitni yaadein hain (background thread par hi). */
    fun count(context: Context, userId: String): Int {
        return try {
            val total = RaeesDatabase.get(context).visionMemoryDao().count(userId)
            Log.d(TAG, "vision memory count=$total")
            total
        } catch (e: Exception) {
            Log.d(TAG, "vision memory count nahi hua: ${e.message}")
            0
        }
    }

    /** Apni saari yaadein khatam karo (background thread par hi). */
    fun clear(context: Context, userId: String): Int {
        return try {
            val gone = RaeesDatabase.get(context).visionMemoryDao().deleteAll(userId)
            Log.d(TAG, "vision memory cleared count=$gone")
            gone
        } catch (e: Exception) {
            Log.d(TAG, "vision memory clear nahi hua: ${e.message}")
            0
        }
    }
}
