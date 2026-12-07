package com.raees.assistant

import android.content.Context
import android.content.Intent
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Step 5 (v0.1.9): din shuru/khatam bundle (approved suggestion 6,
 * plan Section 2 E.20, test 57).
 *
 * Din shuru: briefing (BriefingBuilder) + aaj ke kaam (TodoStore) +
 * subah wali routine apps khul jayein (enabled routines jin ka
 * action "open:<AppLabel>" ho, zyada se zyada 2).
 *
 * Din khatam: backup check (aaj ki backup file ho to theek, na ho to
 * abhi export kar ke file banao — AutoBackupWorker wala naam aur
 * jagah) + kal ka schedule (kal ke todos) + Neend mode poochhna.
 *
 * Awaz se bhi chalta hai: "din shuru karo" aur "din khatam karo"
 * IntentRouter mein DayStart/DayEnd route hain, MainActivity bol kar
 * jawab deta hai.
 *
 * Sab kaam background thread par — Room aur file kaam main thread
 * par nahi. Callbacks background thread par aate hain, caller
 * runOnUiThread kare.
 */
object DayRoutines {

    private const val TAG = "RaeesDayRoutines"

    private const val PREFS = "raees_copilot"
    private const val KEY_LAST_BACKUP_CHECK = "last_backup_check"

    /** "din shuru karo" jesi baat hai ya nahi (router ke liye, lowercase text). */
    fun isStartRequest(lower: String): Boolean {
        return lower.contains("din shuru") || lower.contains("subah shuru") ||
            lower.contains("din start")
    }

    /** "din khatam karo" jesi baat hai ya nahi (router ke liye, lowercase text). */
    fun isEndRequest(lower: String): Boolean {
        return lower.contains("din khatam") || lower.contains("din end") ||
            lower.contains("raat khatam")
    }

    /** Din shuru karo: briefing + aaj ke kaam + routine apps kholo. */
    fun startDay(context: Context, isOnline: Boolean, onDone: (String) -> Unit) {
        BriefingBuilder.build(context, isOnline) { briefing ->
            TodoStore.open(context) { todos ->
                val today = todayRange()
                val todaysTodos = todos.filter { !it.done && (it.dueTime == 0L || it.dueTime in today.first until today.second) }
                    .sortedBy { if (it.dueTime == 0L) Long.MAX_VALUE else it.dueTime }
                    .take(5)
                val routines = try {
                    RaeesDatabase.get(context).routineDao().enabled()
                } catch (e: Exception) {
                    Log.e(TAG, "routines read failed: ${e.message}")
                    emptyList()
                }
                val opened = openRoutineApps(context, routines)
                val text = StringBuilder()
                text.append("Din shuru! ")
                text.append(briefing.text)
                text.append("\nAaj ke kaam: ")
                if (todaysTodos.isEmpty()) {
                    text.append("koi kaam nahi hai.")
                } else {
                    for (todo in todaysTodos) {
                        text.append("\n")
                        text.append(todo.text)
                        if (todo.dueTime > 0) {
                            text.append(" (")
                            text.append(timeText(todo.dueTime))
                            text.append(")")
                        }
                    }
                }
                text.append("\nApps: ")
                if (opened.isEmpty()) {
                    text.append("koi subah wali app routine nahi hai.")
                } else {
                    text.append(opened.joinToString(", "))
                    text.append(" khul gayi.")
                }
                Log.d(TAG, "din shuru apps=${opened.size} todos=${todaysTodos.size}")
                onDone(text.toString())
            }
        }
    }

    /**
     * Enabled routines mein "open:<AppLabel>" wali apps kholo (zyada
     * se zyada 2). Label se package dhoondho (launcher apps mein),
     * na mile to chhor do, kabhi crash nahi.
     */
    fun openRoutineApps(context: Context, routines: List<RoutineEntity>): List<String> {
        val opened = mutableListOf<String>()
        try {
            val pm = context.packageManager
            val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val apps = pm.queryIntentActivities(launchIntent, 0)
            for (routine in routines) {
                if (opened.size >= 2) break
                val action = routine.action.trim()
                if (!action.startsWith("open:")) continue
                val label = action.removePrefix("open:").trim()
                if (label.isBlank()) continue
                val match = apps.firstOrNull {
                    it.loadLabel(pm).toString().equals(label, ignoreCase = true)
                } ?: continue
                val pkg = match.activityInfo.packageName
                val intent = pm.getLaunchIntentForPackage(pkg) ?: continue
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try {
                    context.startActivity(intent)
                    opened.add(label)
                    Log.d(TAG, "app khola $label")
                } catch (e: Exception) {
                    Log.e(TAG, "app kholna failed $label: ${e.message}")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "openRoutineApps failed: ${e.message}")
        }
        return opened
    }

    /** Din khatam karo: backup check + kal ka schedule + Neend mode poochho. */
    fun endDay(context: Context, onDone: (String) -> Unit) {
        TodoStore.open(context) { todos ->
            val tomorrow = tomorrowRange()
            val tomorrowsTodos = todos.filter { !it.done && it.dueTime in tomorrow.first until tomorrow.second }
                .sortedBy { it.dueTime }
                .take(5)
            val backupText = checkBackup(context)
            val text = StringBuilder()
            text.append("Din khatam! Backup: ")
            text.append(backupText)
            text.append("\nKal ka schedule: ")
            if (tomorrowsTodos.isEmpty()) {
                text.append("kal koi kaam nahi hai.")
            } else {
                for (todo in tomorrowsTodos) {
                    text.append("\n")
                    text.append(todo.text)
                    text.append(" (")
                    text.append(timeText(todo.dueTime))
                    text.append(")")
                }
            }
            text.append("\nNeend mode on kar dun?")
            Log.d(TAG, "din khatam backup=ok kal=${tomorrowsTodos.size}")
            onDone(text.toString())
        }
    }

    /**
     * Backup check: aaj ki backup file (AutoBackupWorker wala naam)
     * ho to theek, na ho to abhi export kar ke file banao. Data
     * export ho jaye to backup tayyar hai.
     */
    fun checkBackup(context: Context): String {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
        val dir = File(context.filesDir, "backups")
        val file = File(dir, "raees-backup-$today.json")
        return try {
            if (file.exists()) {
                recordBackupCheck(context)
                Log.d(TAG, "backup check ok file=${file.name}")
                "aaj ka backup ho gaya hai."
            } else {
                if (!dir.exists()) dir.mkdirs()
                val json = BackupHelper.exportData(context)
                file.writeText(json.toString(2))
                recordBackupCheck(context)
                Log.d(TAG, "backup check ok file=${file.name}")
                "aaj ka backup abhi kar liya hai."
            }
        } catch (e: Exception) {
            Log.e(TAG, "backup check failed: ${e.message}")
            "backup check nahi ho saka."
        }
    }

    private fun recordBackupCheck(context: Context) {
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putLong(KEY_LAST_BACKUP_CHECK, System.currentTimeMillis())
                .apply()
        } catch (e: Exception) {
            Log.e(TAG, "backup check record failed: ${e.message}")
        }
    }

    /** Aaj ki tareekh ki range: aaj 00:00 se kal 00:00 tak. */
    fun todayRange(): Pair<Long, Long> {
        val start = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val end = (start.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }
        return start.timeInMillis to end.timeInMillis
    }

    /** Kal ki tareekh ki range: kal 00:00 se parson 00:00 tak. */
    fun tomorrowRange(): Pair<Long, Long> {
        val start = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val end = (start.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }
        return start.timeInMillis to end.timeInMillis
    }

    private fun timeText(millis: Long): String {
        return SimpleDateFormat("hh:mm a", Locale("en", "PK")).format(Date(millis))
    }
}
