package com.raees.assistant

import android.content.Context
import java.util.Calendar

/**
 * Step 4 (v0.1.8): to-do aur reminder store.
 *
 * - Todos table Step 3 mein bani thi (RaeesDatabase v5); yahan usi ko
 *   use karte hain, nayi table nahi.
 * - Roman Urdu / Urdu script waqt samajhta hai: "Kal subah 9 baje Ammi
 *   ko call yaad dilao", "10 minute baad chai yaad dilao", "2 ghante
 *   baad meeting yaad dilao".
 * - DB kaam hamesha background thread par hota hai (Room main thread
 *   par crash karta hai); result callback se milta hai.
 * - Reminder tabhi schedule hota hai jab SafetyPolicy CAT_REMINDERS on
 *   ho; band ho to to-do phir bhi save hota hai, caller ko bataya jata
 *   hai ke notification nahi aayega.
 * - OTP/password seekhne ke data mein nahi: parse sirf waqt aur kaam ka
 *   text nikalta hai, koi secret save nahi hota.
 */
object TodoStore {

    data class ParsedReminder(val dueMillis: Long, val taskText: String)

    private val URDU_DIGITS = mapOf(
        '۰' to '0', '۱' to '1', '۲' to '2', '۳' to '3', '۴' to '4',
        '۵' to '5', '۶' to '6', '۷' to '7', '۸' to '8', '۹' to '9'
    )

    fun normalizeDigits(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) sb.append(URDU_DIGITS[ch] ?: ch)
        return sb.toString()
    }

    private val REMINDER_WORDS = listOf(
        "yaad dilao", "yaad dila", "yaad dilana", "yaad dila de", "yaad dila do",
        "remind me", "remind", "reminder", "bhoolna mat"
    )
    private val TASK_WORDS = listOf(
        "list mein likh", "to-do list mein", "todo list mein",
        "todo", "to-do", "kaam likh"
    )

    /** Reminder ya to-do wali baat hai ya nahi (waqt ho ya na ho). */
    fun looksLikeTask(lower: String): Boolean {
        val t = normalizeDigits(lower).lowercase()
        return REMINDER_WORDS.any { t.contains(it) } || TASK_WORDS.any { t.contains(it) }
    }

    /** Sirf reminder wali baat (waqt zaroori nahi). */
    fun looksLikeReminder(lower: String): Boolean {
        val t = normalizeDigits(lower).lowercase()
        return REMINDER_WORDS.any { t.contains(it) }
    }

    /**
     * Waqt nikaalo. Relative ("10 minute baad", "2 ghante baad",
     * "aadhe ghante baad") ya absolute ("kal subah 9 baje", "aaj shaam
     * 7:30 baje"). Waqt na mile to null — phir parseTask se baghair
     * waqt wala to-do banta hai.
     */
    fun parseReminder(text: String): ParsedReminder? {
        val now = System.currentTimeMillis()
        val lower = normalizeDigits(text).lowercase()

        // Relative waqt pehle: "10 minute baad", "2 ghante baad".
        Regex("(\\d+)\\s*minute\\s*baad").find(lower)?.let { m ->
            val n = m.groupValues[1].toIntOrNull() ?: return null
            return ParsedReminder(now + n * 60_000L, cleanTaskText(lower))
        }
        Regex("(\\d+)\\s*ghante?\\s*baad").find(lower)?.let { m ->
            val n = m.groupValues[1].toIntOrNull() ?: return null
            return ParsedReminder(now + n * 3_600_000L, cleanTaskText(lower))
        }
        if (lower.contains("aadhe ghante baad") || lower.contains("aadha ghanta baad")) {
            return ParsedReminder(now + 30 * 60_000L, cleanTaskText(lower))
        }
        Regex("(\\d+)\\s*second\\s*baad").find(lower)?.let { m ->
            val n = m.groupValues[1].toIntOrNull() ?: return null
            return ParsedReminder(now + n * 1_000L, cleanTaskText(lower))
        }

        // Absolute waqt: din + waqt.
        val dayOffset = when {
            lower.contains("parson") -> 2
            lower.contains("kal") -> 1
            else -> 0
        }
        val period = when {
            lower.contains("subah") -> "subah"
            lower.contains("dopehar") -> "dopehar"
            lower.contains("shaam") -> "shaam"
            lower.contains("raat") -> "raat"
            else -> ""
        }
        // "9 baje", "9:30 baje", "9 baj kar 30 minute".
        val hourMinute = Regex("(\\d{1,2})(?::(\\d{2}))?\\s*baje").find(lower)
            ?: Regex("(\\d{1,2})\\s*baj kar\\s*(\\d{1,2})\\s*minute").find(lower)
            ?: return null
        val hourRaw = hourMinute.groupValues[1].toIntOrNull() ?: return null
        val minute = hourMinute.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
        val hour24 = when {
            hourRaw > 12 -> hourRaw
            period == "dopehar" || period == "shaam" -> if (hourRaw == 12) 12 else hourRaw + 12
            period == "raat" -> if (hourRaw == 12) 0 else hourRaw + 12
            period == "subah" -> if (hourRaw == 12) 0 else hourRaw
            else -> hourRaw
        }
        val cal = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, dayOffset)
            set(Calendar.HOUR_OF_DAY, hour24)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        // Guzra hua waqt ho to agle din kar do ("9 baje" subah keh kar
        // dopehar mein bola to aaj raat 9 nahi, kal subah 9).
        if (cal.timeInMillis <= now) cal.add(Calendar.DAY_OF_YEAR, 1)
        return ParsedReminder(cal.timeInMillis, cleanTaskText(lower))
    }

    /** Baghair waqt wala kaam: "ye kaam list mein likh lo". */
    fun parseTask(text: String): String? {
        val cleaned = cleanTaskText(normalizeDigits(text).lowercase())
        return if (cleaned.length >= 3) cleaned else null
    }

    /** Waqt, din, aur reminder wale lafz hata kar sirf kaam ka text. */
    fun cleanTaskText(lowerRaw: String): String {
        var t = " $lowerRaw "
        val remove = listOf(
            "parson", "kal", "aaj", "subah", "dopehar", "shaam", "raat",
            "yaad dilao", "yaad dila", "yaad dilana", "yaad dila de", "yaad dila do",
            "remind me", "remind", "reminder", "bhoolna mat",
            "list mein likh", "to-do list mein", "todo list mein",
            "todo", "to-do", "kaam likh", "likh lo", "likh le",
            "mujhe", "mujhay", "please", "zara", "lo", "le"
        )
        for (word in remove) {
            t = t.replace(Regex("\\b" + Regex.escape(word) + "\\b"), " ")
        }
        t = t.replace(Regex("\\d{1,2}(?::\\d{2})?\\s*baje"), " ")
        t = t.replace(Regex("\\d{1,2}\\s*baj kar\\s*\\d{1,2}\\s*minute"), " ")
        t = t.replace(Regex("\\d+\\s*(minute|ghante?|second)\\s*baad"), " ")
        t = t.replace(Regex("aadhe ghante baad|aadha ghanta baad"), " ")
        // Bachaa hua fazool punctuation aur double space saaf karo.
        t = t.replace(Regex("[,:;\\-()\"']"), " ")
        t = t.replace(Regex("\\s+"), " ").trim()
        return t.replaceFirstChar { it.uppercaseChar() }
    }

    /** Roman Urdu mein waqt: "kal subah 9:00 baje". */
    fun formatDue(dueMillis: Long): String {
        val now = Calendar.getInstance()
        val due = Calendar.getInstance().apply { timeInMillis = dueMillis }
        val dayDiff = ((due.timeInMillis - startOfDay(now).timeInMillis) / 86_400_000L).toInt()
        val dayWord = when (dayDiff) {
            0 -> "aaj"
            1 -> "kal"
            2 -> "parson"
            else -> "us din"
        }
        val hour = due.get(Calendar.HOUR_OF_DAY)
        val period = when (hour) {
            in 5..11 -> "subah"
            in 12..16 -> "dopehar"
            in 17..19 -> "shaam"
            else -> "raat"
        }
        val hour12 = when (val h = hour % 12) { 0 -> 12; else -> h }
        val minute = due.get(Calendar.MINUTE)
        val minuteText = if (minute == 0) "" else ":%02d".format(minute)
        return "$dayWord $period $hour12$minuteText baje"
    }

    private fun startOfDay(cal: Calendar): Calendar {
        return (cal.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }

    /**
     * To-do save karo; waqt ho aur reminders on hon to alarm bhi lagao.
     * Callback (id, scheduled): id -1 ho to save fail hua.
     */
    fun add(
        context: Context,
        text: String,
        dueMillis: Long,
        source: String,
        onDone: (Long, Boolean) -> Unit
    ) {
        Thread {
            try {
                val now = System.currentTimeMillis()
                val id = RaeesDatabase.get(context).todoDao().insert(
                    TodoEntity(text = text, dueTime = dueMillis, done = false, created = now, source = source)
                )
                var scheduled = false
                if (dueMillis > now && SafetyPolicy.isCategoryOn(context, SafetyPolicy.CAT_REMINDERS)) {
                    ReminderEngine.scheduleReminder(context, dueMillis, "Raees Reminder", text)
                    scheduled = true
                }
                onDone(id, scheduled)
            } catch (e: Exception) {
                onDone(-1L, false)
            }
        }.start()
    }

    fun open(context: Context, onResult: (List<TodoEntity>) -> Unit) {
        Thread {
            try {
                onResult(RaeesDatabase.get(context).todoDao().open())
            } catch (e: Exception) {
                onResult(emptyList())
            }
        }.start()
    }

    fun markDone(context: Context, id: Long, onDone: (Boolean) -> Unit) {
        Thread {
            try {
                val dao = RaeesDatabase.get(context).todoDao()
                val row = dao.recent(200).firstOrNull { it.id == id }
                if (row != null) {
                    dao.update(row.copy(done = true))
                    onDone(true)
                } else onDone(false)
            } catch (e: Exception) {
                onDone(false)
            }
        }.start()
    }

    fun delete(context: Context, id: Long) {
        Thread {
            try {
                RaeesDatabase.get(context).todoDao().deleteById(id)
            } catch (e: Exception) {
                // Delete fail ho to khamoshi se chhodo; list dobara parhi jayegi.
            }
        }.start()
    }

    /** Aane wale waqt mein due to-dos (Step 5 briefing ke liye). */
    fun dueSoon(context: Context, withinMillis: Long, onResult: (List<TodoEntity>) -> Unit) {
        Thread {
            try {
                val now = System.currentTimeMillis()
                val list = RaeesDatabase.get(context).todoDao().open()
                    .filter { it.dueTime > now && it.dueTime <= now + withinMillis }
                onResult(list)
            } catch (e: Exception) {
                onResult(emptyList())
            }
        }.start()
    }
}
