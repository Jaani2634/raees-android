package com.raees.assistant

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.util.Log
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Step 12 (v0.1.9, Full Plan Section 2 H.39, test 82-84): ADK
 * workflows engine.
 *
 * Teen workflows, aik pattern (ADK):
 * - Sequential: steps aik ke baad aik chalte hain. Builtin
 *   briefing: khabar lao, phir khulasa karo, phir sunane ke
 *   liye tayyar text do.
 * - Parallel: steps aik sath chalte hain, phir merge hote
 *   hain (ParallelAgentRunner). Builtin: mosam plus khabar
 *   plus battery aik sath.
 * - Loop: ghalat jawab par max 3 try, phir user se poochho,
 *   us se zyada try kabhi nahi. Try 3 ke baad needsUser=true.
 *
 * Har step apni thread par chalta hai aur timeout par
 * ok=false deta hai, koi thread hamesha ke liye nahi rukti.
 * Step fail ho to workflow rukta nahi, agla step chalta hai
 * aur result mein saaf likha hota hai ke kaun sa step nahi
 * chala, koi baat invent nahi hoti.
 */
object WorkflowEngine {

    private const val TAG = "RaeesWorkflow"
    private const val DEFAULT_STEP_TIMEOUT_MS = 20_000L
    const val MAX_LOOP_TRIES = 3

    /** Aik step ka kaam: khatam hone par done ko bulao. */
    fun interface StepWork {
        fun run(done: (ok: Boolean, text: String) -> Unit)
    }

    data class WorkflowStep(
        val id: String,
        val label: String,
        val work: StepWork
    )

    data class StepResult(
        val id: String,
        val label: String,
        val ok: Boolean,
        val text: String
    )

    data class WorkflowResult(
        val kind: String,
        val text: String,
        val okCount: Int,
        val total: Int,
        val steps: List<StepResult>
    )

    data class LoopResult(
        val ok: Boolean,
        val tries: Int,
        val text: String,
        val needsUser: Boolean
    )

    /** Aik step chalao, timeout par ok=false. */
    fun runStep(
        step: WorkflowStep,
        timeoutMs: Long = DEFAULT_STEP_TIMEOUT_MS,
        onDone: (StepResult) -> Unit
    ) {
        val latch = CountDownLatch(1)
        var outcome: StepResult? = null
        Thread {
            try {
                step.work.run { ok, text ->
                    outcome = StepResult(step.id, step.label, ok, text)
                    latch.countDown()
                }
            } catch (e: Exception) {
                Log.d(TAG, "step ${step.id} failed: ${e.message}")
                outcome = StepResult(step.id, step.label, false, "Step nahi chal saka")
                latch.countDown()
            }
        }.start()
        Thread {
            latch.await(timeoutMs, TimeUnit.MILLISECONDS)
            onDone(
                outcome ?: StepResult(
                    step.id, step.label, false, "Waqt par jawab nahi aaya"
                )
            )
        }.start()
    }

    /**
     * Sequential: steps aik ke baad aik. Har step khatam hone
     * par agla shuru hota hai, fail step par bhi agla chalta hai.
     */
    fun runSequential(
        steps: List<WorkflowStep>,
        onDone: (WorkflowResult) -> Unit
    ) {
        if (steps.isEmpty()) {
            onDone(WorkflowResult("sequential", "", 0, 0, emptyList()))
            return
        }
        val results = mutableListOf<StepResult>()
        Thread {
            for (step in steps) {
                val latch = CountDownLatch(1)
                var outcome: StepResult? = null
                try {
                    step.work.run { ok, text ->
                        outcome = StepResult(step.id, step.label, ok, text)
                        latch.countDown()
                    }
                } catch (e: Exception) {
                    outcome = StepResult(step.id, step.label, false, "Step nahi chal saka")
                    latch.countDown()
                }
                latch.await(DEFAULT_STEP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                val done = outcome ?: StepResult(
                    step.id, step.label, false, "Waqt par jawab nahi aaya"
                )
                results.add(done)
                Log.d(TAG, "workflow sequential step done id=${step.id} ok=${done.ok}")
            }
            onDone(mergeResults("sequential", results))
        }.start()
    }

    /** Parallel: sab steps aik sath, phir merge. */
    fun runParallel(
        steps: List<WorkflowStep>,
        onDone: (WorkflowResult) -> Unit
    ) {
        val tasks = steps.map { step ->
            ParallelAgentRunner.AgentTask(
                step.id, step.label, "Workflow",
                ParallelAgentRunner.AgentWork { done ->
                    step.work.run { ok, text -> done(ok, text) }
                }
            )
        }
        ParallelAgentRunner.runParallel(tasks) { results ->
            val merged = ParallelAgentRunner.merge(results)
            val stepResults = results.map { result ->
                StepResult(result.id, result.label, result.ok, result.text)
            }
            Log.d(TAG, "workflow parallel done ok=${merged.okCount}/${merged.total}")
            onDone(
                WorkflowResult(
                    "parallel", merged.text, merged.okCount,
                    merged.total, stepResults
                )
            )
        }
    }

    /**
     * Loop: kaam karo, validate karo, ghalat ho to dobara.
     * Max 3 try, phir needsUser=true aur user se poochho.
     */
    fun runLoop(
        task: (attempt: Int, done: (Boolean, String) -> Unit) -> Unit,
        validate: (String) -> Boolean,
        onDone: (LoopResult) -> Unit
    ) {
        Thread {
            var tries = 0
            var lastText = ""
            var valid = false
            while (tries < MAX_LOOP_TRIES && !valid) {
                tries++
                val latch = CountDownLatch(1)
                var outcomeOk = false
                var outcomeText = ""
                try {
                    task(tries) { ok, text ->
                        outcomeOk = ok
                        outcomeText = text
                        latch.countDown()
                    }
                } catch (e: Exception) {
                    Log.d(TAG, "loop try $tries failed: ${e.message}")
                    latch.countDown()
                }
                latch.await(DEFAULT_STEP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                lastText = outcomeText
                valid = outcomeOk && validate(outcomeText)
                Log.d(TAG, "workflow loop try $tries valid=$valid")
            }
            if (valid) {
                Log.d(TAG, "workflow loop done tries=$tries")
                onDone(LoopResult(true, tries, lastText, false))
            } else {
                Log.d(TAG, "workflow loop ask user tries=$tries")
                onDone(LoopResult(false, tries, lastText, true))
            }
        }.start()
    }

    /** Steps ke results ko aik text mein merge karo. */
    fun mergeResults(kind: String, results: List<StepResult>): WorkflowResult {
        val okCount = results.count { it.ok }
        val parts = StringBuilder()
        for (result in results) {
            parts.append(result.label).append(": ")
            if (result.ok && result.text.isNotBlank()) {
                parts.append(result.text)
            } else {
                parts.append("nahi mila")
            }
            parts.append("\n")
        }
        return WorkflowResult(
            kind, parts.toString().trim(), okCount, results.size, results
        )
    }

    /** Battery level sticky broadcast se, koi permission nahi. */
    fun batteryText(context: Context): String {
        return try {
            val batteryIntent = context.registerReceiver(
                null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            )
            val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            if (level < 0 || scale <= 0) {
                "Battery nahi mil saki"
            } else {
                "Battery ${level * 100 / scale}% hai"
            }
        } catch (e: Exception) {
            "Battery nahi mil saki"
        }
    }

    /** Builtin sequential briefing: khabar, khulasa, sunao. */
    fun builtinSequentialBriefing(context: Context, isOnline: Boolean): List<WorkflowStep> {
        val newsStep = WorkflowStep(
            "news", "Khabar",
            StepWork { done ->
                NewsEngine.getBriefing(context, isOnline) { result ->
                    result.onSuccess { briefing ->
                        done(true, NewsEngine.briefingText(briefing))
                    }.onFailure {
                        done(false, "Khabrein nahi mil saki")
                    }
                }
            }
        )
        val summaryStep = WorkflowStep(
            "summary", "Khulasa",
            StepWork { done ->
                Thread {
                    val summary = try {
                        LiteBrain.reply(
                            context,
                            "Aaj ki khabron ka aik line khulasa Roman Urdu mein do.",
                            emptyList()
                        )
                    } catch (e: Exception) {
                        ""
                    }
                    if (summary.isBlank()) {
                        done(false, "Khulasa nahi ban saka")
                    } else {
                        done(true, summary)
                    }
                }.start()
            }
        )
        val speakStep = WorkflowStep(
            "speak", "Sunao",
            StepWork { done ->
                done(true, "Khulasa sunane ke liye tayyar hai")
            }
        )
        return listOf(newsStep, summaryStep, speakStep)
    }

    /** Builtin parallel: mosam plus khabar plus battery aik sath. */
    fun builtinParallelBriefing(context: Context, isOnline: Boolean): List<WorkflowStep> {
        val weatherStep = WorkflowStep(
            "weather", "Mosam",
            StepWork { done ->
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
        val newsStep = WorkflowStep(
            "news", "Khabar",
            StepWork { done ->
                NewsEngine.getBriefing(context, isOnline) { result ->
                    result.onSuccess { briefing ->
                        done(true, NewsEngine.briefingText(briefing))
                    }.onFailure {
                        done(false, "Khabrein nahi mil saki")
                    }
                }
            }
        )
        val batteryStep = WorkflowStep(
            "battery", "Battery",
            StepWork { done ->
                done(true, batteryText(context))
            }
        )
        return listOf(weatherStep, newsStep, batteryStep)
    }
}
