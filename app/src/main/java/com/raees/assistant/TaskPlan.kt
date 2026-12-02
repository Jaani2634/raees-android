package com.raees.assistant

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import java.util.Calendar

/**
 * Multi-step tasks aur if-then logic.
 *
 * Online: complex reasoning Raees server (Gemini) se hota hai, wo
 * MainActivity ke normal server flow se jata hai. Ye planner sirf
 * saaf structure wale commands ke liye hai.
 *
 * Offline: chhota model / LiteBrain simple logic chalata hai. Steps
 * aik aik karke chalte hain, har step bol kar aur screen par bataya
 * jata hai. Shart (agar/to) ki jaanch on-device hoti hai:
 * battery kam, wifi on/off, subah/shaam/raat, online/offline.
 *
 * Examples:
 * - "pehle wifi on karo phir gaana chalao"
 * - "agar battery kam hai to torch band karo"
 * - "pehle khabrein sunao phir youtube par gaana chalao"
 */
object TaskPlan {

    data class PlanStep(val text: String)

    fun isMultiStep(text: String): Boolean {
        val lower = text.lowercase().trim()
        return lower.contains("pehle") && lower.contains("phir") ||
            lower.contains("agar") && lower.contains("to ") ||
            lower.startsWith("agar ")
    }

    /** "pehle X phir Y" ko steps me todta hai, "agar C to A" ko shart + action me. */
    fun parse(text: String): List<PlanStep> {
        val lower = text.lowercase().trim()
        if (lower.contains("agar") && lower.contains(" to ")) {
            val afterTo = lower.substringAfter(" to ").trim()
            return afterTo.split(" phir ").map { PlanStep(it.trim()) }.filter { it.text.isNotBlank() }
        }
        val withoutPehle = lower.removePrefix("pehle").trim()
        return withoutPehle.split(" phir ").map { PlanStep(it.trim()) }.filter { it.text.isNotBlank() }
    }

    fun conditionText(text: String): String? {
        val lower = text.lowercase().trim()
        if (!lower.contains("agar")) return null
        return lower.substringAfter("agar").substringBefore(" to ").trim()
    }

    /** Shart ki jaanch on-device: battery, wifi, waqt, online. */
    fun evalCondition(context: Context, condition: String): Boolean {
        val c = condition.lowercase()
        return when {
            c.contains("battery") && (c.contains("kam") || c.contains("low")) -> batteryPercent(context) < 20
            c.contains("battery") && (c.contains("zyada") || c.contains("full")) -> batteryPercent(context) >= 50
            c.contains("wifi") && c.contains("on") -> WifiHelper.isWifiEnabled(context)
            c.contains("wifi") && (c.contains("off") || c.contains("band")) -> !WifiHelper.isWifiEnabled(context)
            c.contains("subah") -> Calendar.getInstance().get(Calendar.HOUR_OF_DAY) in 5..11
            c.contains("sham") || c.contains("shaam") -> Calendar.getInstance().get(Calendar.HOUR_OF_DAY) in 17..20
            c.contains("raat") -> {
                val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                h >= 21 || h < 5
            }
            c.contains("online") -> isOnline(context)
            c.contains("offline") -> !isOnline(context)
            else -> true
        }
    }

    fun batteryPercent(context: Context): Int {
        return try {
            val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            val status = context.registerReceiver(null, filter)
            val level = status?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = status?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            if (level < 0 || scale <= 0) 100 else (level * 100 / scale)
        } catch (e: Exception) {
            100
        }
    }

    fun isOnline(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Plan chalata hai. Har step se pehle narrator bolta hai "Step 1: ...",
     * step ke baad us ka natija. Shart ghalat ho to plan ruk jata hai aur
     * saaf bataya jata hai ke shart poori nahi hui.
     */
    fun execute(
        context: Context,
        text: String,
        narrator: TaskNarrator,
        isOnline: Boolean,
        onDone: (String) -> Unit
    ) {
        Thread {
            val condition = conditionText(text)
            if (condition != null && !evalCondition(context, condition)) {
                val msg = "Shart poori nahi hui ($condition), is liye plan nahi chalaya"
                narrator.finished(msg)
                onDone(msg)
                return@Thread
            }
            val steps = parse(text)
            if (steps.isEmpty()) {
                val msg = "Plan samajh nahi aaya"
                narrator.failed(msg)
                onDone(msg)
                return@Thread
            }
            narrator.started("${steps.size} steps ka plan shuru kar raha hun")
            val results = mutableListOf<String>()
            steps.forEachIndexed { index, step ->
                narrator.progress("Step ${index + 1}: ${step.text}")
                val outcome = OfflineCommands.tryHandle(context, step.text, narrator, isOnline)
                when (outcome) {
                    is OfflineCommands.Outcome.Done -> results.add(outcome.spoken)
                    is OfflineCommands.Outcome.NeedsSmsConfirm -> {
                        results.add("SMS confirm chahiye, plan yahan ruk gaya")
                        narrator.finished("Plan ruk gaya, SMS confirm karein")
                        onDone(results.joinToString(". "))
                        return@Thread
                    }
                    is OfflineCommands.Outcome.NotACommand -> {
                        results.add("Ye step samajh nahi aaya: ${step.text}")
                    }
                }
            }
            val summary = "Plan poora hua. " + results.joinToString(". ")
            narrator.finished(summary)
            onDone(summary)
        }.start()
    }
}
