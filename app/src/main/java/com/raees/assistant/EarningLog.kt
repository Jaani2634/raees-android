package com.raees.assistant

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Step 13 (v0.1.9, merged plan Section 2 H.43, test 88): earning log.
 *
 * Roz ka total aur hafte ka total, har user ki alag file mein:
 * - File: filesDir mein earning_<userId>.txt, aik entry aik line:
 *   yyyy-MM-dd|amountPaise|source|note. Paisa Long mein hai,
 *   float nahi (paison ka hisab hamesha poora ho).
 * - Data na ho to saaf kaho ke koi earning record nahi hai, koi
 *   number invent nahi hota. Entry jorne par hi total badhta hai.
 * - Koi Room table nahi (RaeesDatabase shared file hai, usay
 *   haath nahi lagana), is liye plain file hi kaafi hai.
 *
 * Log markers: "earning add ok", "earning today total=",
 * "earning week total=".
 */
object EarningLog {

    private const val TAG = "RaeesEarning"

    /** Aik earning entry: din, raqam (paise mein), zariya, note. */
    data class EarningEntry(
        val day: String,
        val amountPaise: Long,
        val source: String,
        val note: String
    )

    /** Har dafa naya format (SimpleDateFormat thread-safe nahi hai). */
    private fun dayFormat() = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    /** Aaj ki tareekh yyyy-MM-dd mein. */
    fun todayDay(): String = dayFormat().format(Date())

    /** User id se file ka naam: sirf safe harf, baaki underscore. */
    fun fileNameFor(userId: String): String {
        val safe = userId.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "guest" }
        return "earning_$safe.txt"
    }

    /** Is user ki earning file kahan hai. */
    fun earningFile(context: Context, userId: String): File =
        File(context.filesDir, fileNameFor(userId))

    /**
     * Entry joro. Raqam 0 ya us se kam ho, ya source khaali ho,
     * to false (kuch save nahi hota). Sahi entry par file mein
     * aik line judti hai.
     */
    fun addEntry(
        context: Context,
        userId: String,
        amountPaise: Long,
        source: String,
        note: String
    ): Boolean {
        if (amountPaise <= 0 || source.isBlank()) {
            Log.d(TAG, "earning add nahi hui amount=$amountPaise source khaali")
            return false
        }
        return try {
            val cleanSource = source.trim().replace("|", "/").replace("\n", " ")
            val cleanNote = note.trim().replace("|", "/").replace("\n", " ")
            val line = todayDay() + "|" + amountPaise + "|" + cleanSource + "|" + cleanNote + "\n"
            earningFile(context, userId).appendText(line)
            Log.d(TAG, "earning add ok amount=$amountPaise source=$cleanSource")
            true
        } catch (e: Exception) {
            Log.e(TAG, "earning add nahi hui: ${e.message}")
            false
        }
    }

    /** File ki saari entries parho, kharab line chhor do. */
    fun entries(context: Context, userId: String): List<EarningEntry> {
        return try {
            val file = earningFile(context, userId)
            if (!file.exists()) return emptyList()
            file.readLines().mapNotNull { line ->
                val parts = line.split("|")
                if (parts.size < 3) return@mapNotNull null
                val amount = parts[1].toLongOrNull() ?: return@mapNotNull null
                if (amount <= 0) return@mapNotNull null
                EarningEntry(
                    day = parts[0],
                    amountPaise = amount,
                    source = parts[2],
                    note = if (parts.size > 3) parts[3] else ""
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "earning parhna nahi hua: ${e.message}")
            emptyList()
        }
    }

    /**
     * Pure function: entries se roz aur hafte ka total nikalo.
     * todayDay aur weekStartDay epoch din hain (millis / 86400000).
     * Koi Android context nahi chahiye, is liye test karna asan hai.
     */
    fun totalsFor(
        all: List<EarningEntry>,
        todayEpochDay: Long,
        weekStartEpochDay: Long
    ): Pair<Long, Long> {
        var todayTotal = 0L
        var weekTotal = 0L
        for (entry in all) {
            val entryDay = dayToEpochDay(entry.day) ?: continue
            if (entryDay == todayEpochDay) todayTotal += entry.amountPaise
            if (entryDay >= weekStartEpochDay && entryDay <= todayEpochDay) {
                weekTotal += entry.amountPaise
            }
        }
        return Pair(todayTotal, weekTotal)
    }

    /** yyyy-MM-dd ko epoch din mein badlo, ghalat tareekh par null. */
    fun dayToEpochDay(day: String): Long? {
        return try {
            val parsed = dayFormat().parse(day) ?: return null
            parsed.time / 86400000L
        } catch (e: Exception) {
            null
        }
    }

    /** Aaj ka total (paise mein). */
    fun todayTotal(context: Context, userId: String): Long {
        val now = System.currentTimeMillis() / 86400000L
        val totals = totalsFor(entries(context, userId), now, now - 6)
        Log.d(TAG, "earning today total=${totals.first}")
        return totals.first
    }

    /** Is hafte ka total (aaj + pehle 6 din, paise mein). */
    fun weekTotal(context: Context, userId: String): Long {
        val now = System.currentTimeMillis() / 86400000L
        val totals = totalsFor(entries(context, userId), now, now - 6)
        Log.d(TAG, "earning week total=${totals.second}")
        return totals.second
    }

    /** Paise ko Rs mein dikhane wali line: 150000 paise = Rs 1,500. */
    fun formatPaise(amountPaise: Long): String {
        val rupees = amountPaise / 100
        val paise = amountPaise % 100
        return if (paise == 0L) {
            "Rs $rupees"
        } else {
            "Rs $rupees.$paise"
        }
    }

    /** Khulasa: data ho to totals, na ho to saaf "koi record nahi". */
    fun summaryText(context: Context, userId: String): String {
        val all = entries(context, userId)
        if (all.isEmpty()) {
            return "Koi earning record nahi hai. Entry jorne par yahan total dikhega."
        }
        val now = System.currentTimeMillis() / 86400000L
        val totals = totalsFor(all, now, now - 6)
        val cal = Calendar.getInstance()
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        val dayOfMonth = cal.get(Calendar.DAY_OF_MONTH)
        val todayLabel = "$dayOfMonth/$month/$year"
        return "Aaj ($todayLabel): " + formatPaise(totals.first) +
            "\nIs hafte: " + formatPaise(totals.second) +
            "\nKul entries: " + all.size
    }
}
