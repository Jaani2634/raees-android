package com.raees.assistant

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

/**
 * Step 10 (v0.1.9, merged plan Section 2 G.26, test 71-72):
 * Routine Level 3 — routine ab khud chalti hai.
 *
 * Faisla (earned autonomy, routine research):
 * - SAFE kaam khud ho jata hai: app kholna, alarm lagana, mode
 *   badalna. Har kaam ka log banta hai (LearningLog).
 * - RISKY kaam confirm-first hai: call, SMS ya message, aur koi
 *   bhi anjaan action. Bina Approve ke kuch nahi hota, sirf
 *   pending list mein rukta hai aur user ko dikhta hai.
 * - Anjaan action hamesha RISKY mana jata hai (safe default).
 * - Call kabhi khud nahi lagti: approve ke baad bhi sirf dialer
 *   khulta hai (ACTION_DIAL), asal call user dabata hai. SMS
 *   kabhi khud nahi jata: approve ke baad composer khulta hai.
 * - Har hafte seekhne ki summary: kitne safe chale, kitne risky
 *   ruke, kitne approve hue (asli ginati, koi number invent nahi).
 *
 * Pending approvals SettingsStore mein JSON list mein rehte hain
 * (nayi table nahi, plan ki DB tables wesi hi hain).
 */
object RoutineLevel3 {

    private const val TAG = "RaeesRoutine10"

    enum class Risk { SAFE, RISKY }

    data class PendingAction(
        val id: Long,
        val action: String,
        val routineId: Long,
        val reason: String,
        val createdAt: Long
    )

    /** Action kis darje ka hai: safe khud, risky confirm-first. */
    fun classify(action: String): Risk {
        val a = action.trim()
        return when {
            a.startsWith("open:") -> Risk.SAFE
            a.startsWith("alarm:") -> Risk.SAFE
            a.startsWith("mode:") -> Risk.SAFE
            a.startsWith("call:") -> Risk.RISKY
            a.startsWith("sms:") -> Risk.RISKY
            a.startsWith("message:") -> Risk.RISKY
            else -> Risk.RISKY
        }
    }

    /** Routine chalao: safe khud, risky pending mein ruko. */
    fun runRoutine(context: Context, routine: RoutineEntity): String {
        val action = routine.action
        return when (classify(action)) {
            Risk.SAFE -> {
                val ok = execute(context, action)
                if (ok) {
                    LearningLog.logSignal(
                        context, "routine10_safe", action,
                        "Safe routine khud chali: $action", "Khud chali"
                    )
                    Log.d(TAG, "routine10 safe done: $action")
                    "Safe kaam ho gaya: $action"
                } else {
                    Log.d(TAG, "routine10 safe nahi chala: $action")
                    "Safe kaam nahi ho saka: $action"
                }
            }
            Risk.RISKY -> {
                queuePending(context, action, routine.id, "Risky kaam, pehle approve karo")
                LearningLog.logSignal(
                    context, "routine10_risky", action,
                    "Risky routine ruki, approve ka intezar: $action", "Ruki hui"
                )
                Log.d(TAG, "routine10 risky ruka: $action")
                "Risky kaam ruka hai, approve karo: $action"
            }
        }
    }

    /** Aik action chalao (risk ka faisla pehle ho chuka ho). */
    fun execute(context: Context, action: String): Boolean {
        val a = action.trim()
        return try {
            when {
                a.startsWith("open:") -> openApp(context, a.removePrefix("open:").trim())
                a.startsWith("alarm:") -> setAlarm(context, a.removePrefix("alarm:").trim())
                a.startsWith("mode:") -> {
                    val name = a.removePrefix("mode:").trim()
                    ModesManager.applyMode(context, name)
                }
                a.startsWith("call:") -> {
                    val number = a.removePrefix("call:").trim()
                    if (number.isBlank()) return false
                    val dial = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    IntentHelper.safeStart(context, dial)
                }
                a.startsWith("sms:") -> {
                    val rest = a.removePrefix("sms:").trim()
                    val number = rest.substringBefore(":").trim()
                    val text = rest.substringAfter(":", "")
                    if (number.isBlank()) return false
                    val sms = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        putExtra("sms_body", text)
                    }
                    IntentHelper.safeStart(context, sms)
                }
                a.startsWith("message:") -> {
                    val rest = a.removePrefix("message:").trim()
                    val number = rest.substringBefore(":").trim()
                    val text = rest.substringAfter(":", "")
                    if (number.isBlank()) return false
                    val sms = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        putExtra("sms_body", text)
                    }
                    IntentHelper.safeStart(context, sms)
                }
                else -> false
            }
        } catch (e: Exception) {
            Log.e(TAG, "execute nahi hua $action: ${e.message}")
            false
        }
    }

    /** App kholo: pehle package naam se, phir label se. */
    private fun openApp(context: Context, target: String): Boolean {
        if (target.isBlank()) return false
        val pm = context.packageManager
        try {
            val launch = pm.getLaunchIntentForPackage(target)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return IntentHelper.safeStart(context, launch)
            }
        } catch (e: Exception) {
        }
        return try {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val apps = pm.queryIntentActivities(intent, 0)
            val want = target.lowercase()
            for (info in apps) {
                val label = info.loadLabel(pm).toString()
                if (label.lowercase().contains(want) || want.contains(label.lowercase())) {
                    val launch = pm.getLaunchIntentForPackage(info.activityInfo.packageName)
                        ?: continue
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (IntentHelper.safeStart(context, launch)) return true
                }
            }
            Log.d(TAG, "routine10 open nahi hua: $target")
            false
        } catch (e: Exception) {
            Log.e(TAG, "openApp nahi hua: ${e.message}")
            false
        }
    }

    /** Alarm lagao: "07:30" jesa waqt, system alarm screen khulti hai. */
    private fun setAlarm(context: Context, time: String): Boolean {
        val parts = time.split(":")
        if (parts.size != 2) return false
        val hour = parts[0].toIntOrNull() ?: return false
        val minute = parts[1].toIntOrNull() ?: return false
        if (hour !in 0..23 || minute !in 0..59) return false
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, "Raees alarm")
        }
        val ok = IntentHelper.safeStart(context, intent)
        if (ok) Log.d(TAG, "routine10 alarm lagaya: $time")
        return ok
    }

    /** Risky action pending list mein rakho (SettingsStore JSON). */
    fun queuePending(context: Context, action: String, routineId: Long, reason: String): Long {
        val list = pending(context).toMutableList()
        val id = System.currentTimeMillis()
        list.add(PendingAction(id, action, routineId, reason, System.currentTimeMillis()))
        savePending(context, list)
        return id
    }

    /** Pending approvals lao (purani pehle). */
    fun pending(context: Context): List<PendingAction> {
        return try {
            val raw = SettingsStore.getRoutine10Pending(context)
            if (raw.isBlank()) return emptyList()
            val arr = JSONArray(raw)
            val out = mutableListOf<PendingAction>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    PendingAction(
                        id = o.optLong("id"),
                        action = o.optString("action"),
                        routineId = o.optLong("routineId"),
                        reason = o.optString("reason"),
                        createdAt = o.optLong("createdAt")
                    )
                )
            }
            out
        } catch (e: Exception) {
            Log.e(TAG, "pending parhna nahi hua: ${e.message}")
            emptyList()
        }
    }

    private fun savePending(context: Context, list: List<PendingAction>) {
        try {
            val arr = JSONArray()
            for (p in list) {
                arr.put(
                    JSONObject().apply {
                        put("id", p.id)
                        put("action", p.action)
                        put("routineId", p.routineId)
                        put("reason", p.reason)
                        put("createdAt", p.createdAt)
                    }
                )
            }
            SettingsStore.setRoutine10Pending(context, arr.toString())
        } catch (e: Exception) {
            Log.e(TAG, "pending save nahi hua: ${e.message}")
        }
    }

    /** User ne approve kiya: action chalao, pending se hatao. */
    fun approve(context: Context, id: Long): Boolean {
        val list = pending(context).toMutableList()
        val item = list.firstOrNull { it.id == id } ?: return false
        val ok = execute(context, item.action)
        list.remove(item)
        savePending(context, list)
        LearningLog.logSignal(
            context, "routine10_approved", item.action,
            "User ne approve kiya, kaam chala: ${item.action}", "Approve kiya"
        )
        Log.d(TAG, "routine10 approved chala: ${item.action} ok=$ok")
        return ok
    }

    /** User ne reject kiya: pending se hatao, kabhi khud na chale. */
    fun reject(context: Context, id: Long): Boolean {
        val list = pending(context).toMutableList()
        val item = list.firstOrNull { it.id == id } ?: return false
        list.remove(item)
        savePending(context, list)
        LearningLog.logSignal(
            context, "routine10_rejected", item.action,
            "User ne reject kiya: ${item.action}", "Reject kiya"
        )
        Log.d(TAG, "routine10 rejected: ${item.action}")
        return true
    }

    /** Aaj is waqt ki routines chalao (trigger "hour:H", 12 ghante mein aik dafa). */
    fun runDueRoutines(context: Context): List<String> {
        val out = mutableListOf<String>()
        try {
            val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
            val now = System.currentTimeMillis()
            for (r in RaeesDatabase.get(context).routineDao().enabled()) {
                if (!r.trigger.startsWith("hour:")) continue
                val want = r.trigger.removePrefix("hour:").toIntOrNull() ?: continue
                if (want != hour) continue
                if (now - r.lastRun < 12L * 60 * 60 * 1000) continue
                out.add(runRoutine(context, r))
                RaeesDatabase.get(context).routineDao().update(r.copy(lastRun = now))
            }
        } catch (e: Exception) {
            Log.e(TAG, "runDueRoutines nahi hua: ${e.message}")
        }
        return out
    }

    /** Hafte ki seekhne ki summary: asli ginati, template jumle. */
    fun weeklySummary(context: Context): String {
        val summary = LearningLog.weeklySummary(context)
        val safe = summary.counts["routine10_safe"] ?: 0
        val risky = summary.counts["routine10_risky"] ?: 0
        val approved = summary.counts["routine10_approved"] ?: 0
        val rejected = summary.counts["routine10_rejected"] ?: 0
        val macroRuns = summary.counts["macro_run"] ?: 0
        val routines = try {
            RaeesDatabase.get(context).routineDao().enabled().size
        } catch (e: Exception) {
            0
        }
        val text = "Is hafte: $safe safe kaam khud chale, $risky risky kaam ruke, " +
            "$approved approve hue, $rejected reject hue, macro $macroRuns dafa chale. " +
            "Abhi $routines routines on hain."
        Log.d(TAG, "routine10 weekly: $text")
        return text
    }
}
