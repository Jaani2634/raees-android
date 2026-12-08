package com.raees.assistant

import android.content.Context
import android.util.Log
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Step 11 (v0.1.9, Full Plan Section 2 H.35, test 76): parallel
 * agents runner.
 *
 * 4 agents aik sath kaam karein, phir main model merge kare,
 * sources ke saath. Misal: aik agent khabar laye, dosra mosam,
 * teesra videos ke ideas, chautha shop summary, phir merge aik
 * briefing mein aur har baat ke sath source likhe.
 *
 * Plan ki cost warning (Section 6, item 14): parallel agents
 * sirf tab chalao jab kaam bara ho, chhote kaam par aik agent
 * hi kaafi hai. Is liye builtin briefing 4 agents ki hai, aur
 * aam sawal runParallel se nahi, seedha LiteBrain se jata hai.
 *
 * Har agent apni thread par chalta hai. Jo agent waqt par jawab
 * na de ya fail ho jaye, merge mein us ke baare mein saaf likha
 * hota hai ke nahi mila, koi number ya baat invent nahi hoti.
 * Offline mein sirf pehle se tayyar agents chalte hain: khabar
 * cache se, mosam nahi to saaf kaho, video ideas offline
 * fallback se, shop hamesha saaf kahe ke data connect nahi hai.
 */
object ParallelAgentRunner {

    private const val TAG = "RaeesParallel"
    private const val DEFAULT_TIMEOUT_MS = 20_000L
    private const val PREFS = "raees_agent_runs"
    private const val KEY_KIND = "last_kind"
    private const val KEY_OK = "last_ok"
    private const val KEY_TOTAL = "last_total"
    private const val KEY_SOURCES = "last_sources"
    private const val KEY_TIME = "last_time"

    /** Aik agent run ka khulasa (backup ke liye, Step 14). */
    data class LastRun(
        val kind: String,
        val okCount: Int,
        val total: Int,
        val sources: List<String>,
        val time: Long
    )

    /**
     * Aakhri parallel run ka khulasa save karo (SharedPreferences).
     * Sirf khulasa save hota hai (kitne agents, kitne ok, sources,
     * waqt) — agent ke jawab ka poora text nahi, taake backup
     * chhota rahe aur personal data backup mein na jaye.
     */
    fun recordLastRun(context: Context, kind: String, merged: MergedResult) {
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_KIND, kind)
                .putInt(KEY_OK, merged.okCount)
                .putInt(KEY_TOTAL, merged.total)
                .putString(KEY_SOURCES, merged.sources.joinToString(","))
                .putLong(KEY_TIME, System.currentTimeMillis())
                .apply()
            Log.d(TAG, "agent run saved kind=$kind ok=${merged.okCount}/${merged.total}")
        } catch (e: Exception) {
            Log.e(TAG, "agent run save nahi hua: ${e.message}")
        }
    }

    /** Aakhri parallel run ka khulasa parho, na ho to null. */
    fun lastRunSummary(context: Context): LastRun? {
        return try {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val time = prefs.getLong(KEY_TIME, 0L)
            if (time == 0L) return null
            val sources = prefs.getString(KEY_SOURCES, "").orEmpty()
                .split(",").filter { it.isNotBlank() }
            LastRun(
                kind = prefs.getString(KEY_KIND, "parallel").orEmpty(),
                okCount = prefs.getInt(KEY_OK, 0),
                total = prefs.getInt(KEY_TOTAL, 0),
                sources = sources,
                time = time
            )
        } catch (e: Exception) {
            null
        }
    }

    /** Aik agent ka kaam: khatam hone par done ko bulao. */
    fun interface AgentWork {
        fun run(done: (ok: Boolean, text: String) -> Unit)
    }

    data class AgentTask(
        val id: String,
        val label: String,
        val source: String,
        val work: AgentWork
    )

    data class AgentResult(
        val id: String,
        val label: String,
        val ok: Boolean,
        val text: String,
        val source: String
    )

    data class MergedResult(
        val text: String,
        val okCount: Int,
        val total: Int,
        val sources: List<String>
    )

    /**
     * Sab tasks aik sath chalao, timeout tak wait karo. Jo task
     * waqt par khatam na ho, us ka result ok=false hota hai, koi
     * thread hamesha ke liye nahi rukti.
     */
    fun runParallel(
        tasks: List<AgentTask>,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        context: Context? = null,
        onDone: (List<AgentResult>) -> Unit
    ) {
        if (tasks.isEmpty()) {
            onDone(emptyList())
            return
        }
        val results = arrayOfNulls<AgentResult>(tasks.size)
        val latch = CountDownLatch(tasks.size)
        for ((index, task) in tasks.withIndex()) {
            Thread {
                try {
                    task.work.run { ok, text ->
                        results[index] = AgentResult(
                            task.id, task.label, ok, text, task.source
                        )
                        latch.countDown()
                    }
                } catch (e: Exception) {
                    Log.d(TAG, "agent ${task.id} failed: ${e.message}")
                    results[index] = AgentResult(
                        task.id, task.label, false,
                        "Agent nahi chal saka", task.source
                    )
                    latch.countDown()
                }
            }.start()
        }
        Thread {
            latch.await(timeoutMs, TimeUnit.MILLISECONDS)
            val out = tasks.mapIndexed { index, task ->
                results[index] ?: AgentResult(
                    task.id, task.label, false,
                    "Waqt par jawab nahi aaya", task.source
                )
            }
            if (context != null) {
                recordLastRun(context, "parallel", merge(out))
            }
            onDone(out)
        }.start()
    }

    /**
     * Results ko aik briefing mein merge karo. Har section ke
     * sath us ka source likha hota hai. Jo agent fail hua, us
     * ka section "nahi mila" kehta hai, khaali nahi chhorta.
     */
    fun merge(results: List<AgentResult>): MergedResult {
        val okCount = results.count { it.ok }
        val parts = StringBuilder()
        val sources = mutableListOf<String>()
        for (result in results) {
            if (result.source.isNotBlank() && result.source !in sources) {
                sources.add(result.source)
            }
            parts.append(result.label).append(": ")
            if (result.ok && result.text.isNotBlank()) {
                parts.append(result.text)
            } else {
                parts.append("nahi mila")
            }
            parts.append(" (").append(result.source).append(")\n")
        }
        return MergedResult(parts.toString().trim(), okCount, results.size, sources)
    }

    /** Merged briefing ka aik line khulasa LiteBrain se. */
    fun summarizeWithBrain(
        context: Context,
        merged: MergedResult,
        onDone: (String) -> Unit
    ) {
        Thread {
            val summary = try {
                LiteBrain.reply(
                    context,
                    "Is briefing ka aik line khulasa Roman Urdu mein do: " + merged.text,
                    emptyList()
                )
            } catch (e: Exception) {
                ""
            }
            onDone(summary.ifBlank { merged.text })
        }.start()
    }

    /**
     * Briefing ke 4 builtin agents: khabar, mosam, video ideas,
     * shop summary. Har aik apna source deta hai.
     */
    fun builtinBriefingTasks(context: Context, isOnline: Boolean): List<AgentTask> {
        val newsTask = AgentTask(
            "news", "Khabar", "Google News RSS",
            AgentWork { done ->
                NewsEngine.getBriefing(context, isOnline) { result ->
                    result.onSuccess { briefing ->
                        done(true, NewsEngine.briefingText(briefing))
                    }.onFailure {
                        done(false, "Khabrein nahi mil saki")
                    }
                }
            }
        )
        val weatherTask = AgentTask(
            "weather", "Mosam", "Open-Meteo",
            AgentWork { done ->
                val info = try {
                    OfflineUtils.weatherNow(context)
                } catch (e: Exception) {
                    null
                }
                if (info == null) {
                    done(false, "Mosam nahi mil saka, internet check karein")
                } else {
                    done(true, info.text)
                }
            }
        )
        val videoTask = AgentTask(
            "video", "Video ideas", "Video Copilot",
            AgentWork { done ->
                VideoCopilot.fetchIdeas(context) { ideas ->
                    if (ideas.isEmpty()) {
                        done(false, "Video ideas nahi mile")
                    } else {
                        done(true, ideas.take(3).joinToString("; "))
                    }
                }
            }
        )
        val shopTask = AgentTask(
            "shop", "Shop", "Shop Copilot",
            AgentWork { done ->
                ShopCopilot.summary(context) { text ->
                    done(true, text)
                }
            }
        )
        return listOf(newsTask, weatherTask, videoTask, shopTask)
    }

    /** Poori briefing aik call mein: 4 agents, phir merge. */
    fun runBriefing(
        context: Context,
        isOnline: Boolean,
        onDone: (MergedResult) -> Unit
    ) {
        runParallel(builtinBriefingTasks(context, isOnline), context = context) { results ->
            onDone(merge(results))
        }
    }
}
