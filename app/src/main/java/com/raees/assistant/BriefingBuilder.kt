package com.raees.assistant

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Step 5 (v0.1.8): subah 9 baje ki daily briefing banana.
 *
 * Sources (sirf maujooda, koi fake data nahi):
 * - Mosam: OfflineUtils.weatherNow (Open-Meteo, Rahim Yar Khan default).
 * - Khabar: NewsEngine (Google News RSS, cache fallback usi ke andar).
 * - Routine: HabitEngine.learnedHabits (7 din mein 3+ dafa wali aadat).
 * - To-do: TodoStore.dueSoon (agle 24 ghante).
 * - Calendar: aaj ke events (READ_CALENDAR ijazat ho to; na ho to
 *   saaf bataya jata hai, crash nahi).
 * - Idea: IdeaEngine.todayIdeaText.
 *
 * Shop orders, jobs aur videos ka status briefing mein NAHI aata:
 * server par us ka koi endpoint nahi hai (RaeesApi mein sirf
 * /api/chat, /api/voice/text aur /api/health hain), is liye briefing
 * mein saaf likha hota hai ke ye hissa abhi nahi hai. Koi number ya
 * order invent nahi kiya jata.
 *
 * Build background thread par chalta hai (weatherNow blocking network
 * hai); onDone bhi background thread par aata hai, caller ko UI par
 * post karna hota hai. Mosam aur khabar dono na milen to aakhri save
 * briefing (cache) bol kar saaf bataya jata hai ke ye purani hai.
 */
object BriefingBuilder {

    data class Briefing(
        val text: String,
        val sections: List<String>,
        val generatedAt: Long,
        val fresh: Boolean
    )

    private const val PREFS = "raees_briefing"
    private const val KEY_LAST_TEXT = "last_text"
    private const val KEY_LAST_TIME = "last_time"

    private val BRIEFING_WORDS = listOf(
        "briefing", "morning briefing", "subah briefing",
        "aaj ka plan", "din ka plan", "aaj ka schedule"
    )

    /** Briefing wali baat hai ya nahi (router ke liye). */
    fun isBriefingRequest(lowerRaw: String): Boolean {
        val t = TodoStore.normalizeDigits(lowerRaw).lowercase().trim()
        return BRIEFING_WORDS.any { t.contains(it) }
    }

    /** Briefing banao; onDone background thread par aata hai. */
    fun build(context: Context, isOnline: Boolean, onDone: (Briefing) -> Unit) {
        Thread {
            val weatherText = try {
                OfflineUtils.weatherNow(context)?.text
            } catch (e: Exception) {
                null
            }
            val habits = try {
                HabitEngine.learnedHabits(context)
            } catch (e: Exception) {
                emptyList()
            }
            val idea = try {
                IdeaEngine.todayIdeaText(context)
            } catch (e: Exception) {
                ""
            }
            val hasCalendarPermission = ContextCompat.checkSelfPermission(
                context, Manifest.permission.READ_CALENDAR
            ) == PackageManager.PERMISSION_GRANTED
            val todayEvents = if (hasCalendarPermission) readTodayEvents(context) else emptyList()

            var news: NewsEngine.Briefing? = null
            var todos: List<TodoEntity> = emptyList()
            val latch = CountDownLatch(2)
            NewsEngine.getBriefing(context, isOnline) { result ->
                result.onSuccess { news = it }
                latch.countDown()
            }
            TodoStore.dueSoon(context, 24L * 60 * 60 * 1000) { list ->
                todos = list
                latch.countDown()
            }
            // Dono callbacks ka intezar, zyada se zyada 25 second.
            latch.await(25, TimeUnit.SECONDS)

            val dateStr = SimpleDateFormat("EEEE, d MMMM", Locale("en", "PK")).format(Date())
            val sections = mutableListOf<String>()
            sections.add("Subah bakhair! Aaj $dateStr hai.")

            if (weatherText != null) {
                sections.add("Mosam: $weatherText")
            } else {
                sections.add("Mosam ki maloomat nahi mil saki, internet check karein.")
            }

            val newsBriefing = news
            if (newsBriefing != null && newsBriefing.items.isNotEmpty()) {
                sections.add(NewsEngine.briefingText(newsBriefing))
            } else {
                sections.add("Khabrein nahi mil saki.")
            }

            if (habits.isNotEmpty()) {
                val habitLines = habits.take(3).joinToString(" ") { h ->
                    val hour12 = when (val v = h.hour % 12) { 0 -> 12; else -> v }
                    val period = if (h.hour < 12) "subah" else if (h.hour < 17) "dopehar" else "shaam"
                    "${h.key} — roz $period $hour12 baje, 7 din mein ${h.count} dafa."
                }
                sections.add("Aaj ki aadat: $habitLines")
            } else {
                sections.add("Koi nayi aadat nahi seekhi.")
            }

            if (todos.isNotEmpty()) {
                val todoLines = todos.take(5).joinToString(" ") { t ->
                    "${TodoStore.formatDue(t.dueTime)}: ${t.text}."
                }
                sections.add("Aaj ke kaam: $todoLines")
            } else {
                sections.add("Aaj koi to-do nahi hai.")
            }

            if (!hasCalendarPermission) {
                sections.add("Calendar ki ijazat nahi hai, is liye aaj ke events nahi dikha sakta.")
            } else if (todayEvents.isNotEmpty()) {
                sections.add("Calendar mein aaj: ${todayEvents.take(5).joinToString(" ")}")
            } else {
                sections.add("Calendar mein aaj kuch nahi hai.")
            }

            if (idea.isNotBlank()) {
                sections.add("Aaj ka idea: $idea")
            }

            sections.add(
                "Shop orders, jobs aur videos ka status abhi briefing mein nahi hai, " +
                    "server endpoint nahi hai."
            )

            val fresh = weatherText != null && (newsBriefing?.fresh == true)
            val now = System.currentTimeMillis()
            val text = sections.joinToString("\n\n")

            // Mosam aur khabar dono na milen aur cache ho to purani
            // briefing do, saaf batakar ke ye purani hai.
            if (weatherText == null && newsBriefing == null) {
                val cached = lastCached(context)
                if (cached != null) {
                    val cachedDate = SimpleDateFormat("EEEE, d MMMM", Locale("en", "PK"))
                        .format(Date(cached.second))
                    val cachedText = "Internet nahi hai, ye $cachedDate ki briefing hai:\n\n${cached.first}"
                    onDone(Briefing(cachedText, sections, cached.second, fresh = false))
                    return@Thread
                }
            }

            saveCache(context, text, now)
            onDone(Briefing(text, sections, now, fresh))
        }.start()
    }

    /** Aaj ke calendar events: "title, subah 9:00 baje" jesi lines. */
    private fun readTodayEvents(context: Context): List<String> {
        return try {
            val start = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val end = start + 24L * 60 * 60 * 1000
            val cursor = context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                arrayOf(CalendarContract.Events.TITLE, CalendarContract.Events.DTSTART),
                "${CalendarContract.Events.DTSTART} >= ? AND ${CalendarContract.Events.DTSTART} < ?",
                arrayOf(start.toString(), end.toString()),
                "${CalendarContract.Events.DTSTART} ASC"
            )
            val out = mutableListOf<String>()
            cursor?.use {
                val titleIdx = it.getColumnIndex(CalendarContract.Events.TITLE)
                val startIdx = it.getColumnIndex(CalendarContract.Events.DTSTART)
                while (it.moveToNext()) {
                    val title = if (titleIdx >= 0) it.getString(titleIdx).orEmpty() else ""
                    val at = if (startIdx >= 0) it.getLong(startIdx) else 0L
                    if (title.isBlank()) continue
                    val timeStr = if (at > 0) {
                        SimpleDateFormat("hh:mm a", Locale("en", "PK")).format(Date(at))
                    } else {
                        ""
                    }
                    out.add("$title, $timeStr".trim().trimEnd(',').trim())
                }
            }
            out
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun saveCache(context: Context, text: String, at: Long) {
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_LAST_TEXT, text)
                .putLong(KEY_LAST_TIME, at)
                .apply()
        } catch (e: Exception) {
        }
    }

    private fun lastCached(context: Context): Pair<String, Long>? {
        return try {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val text = prefs.getString(KEY_LAST_TEXT, null) ?: return null
            val at = prefs.getLong(KEY_LAST_TIME, 0L)
            if (text.isBlank() || at <= 0L) null else text to at
        } catch (e: Exception) {
            null
        }
    }
}
