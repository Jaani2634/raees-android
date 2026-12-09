package com.raees.assistant

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.fragment.app.FragmentActivity
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Stage 2 (v0.1.8) Agent loop: ReAct roop me kaam karna. Plan features
 * 5, 7, 8, 9, 10, 11, 12.
 *
 * Flow (background thread par, UI kabhi block nahi hota):
 * 1. Input guardrail: paise bhejna mana, delete/call/message confirm.
 * 2. Rule-based fast path: ToolRegistry match ho to tool chalao, khatam.
 * 3. LLM loop (sirf jab Qwen model ho, warna LiteBrain): brain ko tool
 *    prompt do, TOOL_CALL JSON aaye to tool chalao, result wapas do,
 *    max 3 rounds, phir final jawab.
 * 4. Risky kaam (SMS/call) sirf ApprovalManager se guzar kar hota hai.
 *    Paise aur delete hamesha mana hain.
 * 5. Har tool call ke baad checkpoint save hota hai (SharedPreferences),
 *    kaam khatam hone par clear. Adhoora kaam agle run me context
 *    banta hai.
 *
 * onFinal background thread par chalta hai, caller (MainActivity) use
 * runOnUiThread me leta hai.
 */
object AgentLoop {

    private const val TAG = "RaeesAgentLoop"
    const val MAX_ROUNDS = 3
    private const val LLM_TIMEOUT_SEC = 90L
    private const val TOOL_TIMEOUT_SEC = 30L
    private const val APPROVAL_TIMEOUT_SEC = 120L
    private const val CHECKPOINT_PREFS = "raees_loop"
    private const val CHECKPOINT_MAX_AGE_MS = 60L * 60L * 1000L

    data class LoopResult(
        val text: String,
        val fromLlm: Boolean,
        val toolsUsed: List<String>
    )

    private val toolCallRegex =
        Regex("\\{\\s*\"tool\"\\s*:\\s*\"([^\"]+)\"\\s*,\\s*\"args\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"\\s*\\}")

    private const val TOOL_SYSTEM_PROMPT =
        "You are Raees, a helpful assistant. Reply in Roman Urdu, max 3 short sentences. " +
            "Tools (use when needed, reply with exactly one JSON object and nothing else): " +
            "{\"tool\": \"<name>\", \"args\": \"<text>\"}. " +
            "weather: mosam (args: sheher, kal/aaj). wiki: Wikipedia (args: topic). " +
            "search: web search (args: query). news: khabrein. datetime: waqt/tareekh. " +
            "calc: hisaab (args: expression). convert: unit (args: \"10 km in miles\"). " +
            "torch: torch on/off. alarm: yaad dilae (args: \"kal 7 baje ...\"). " +
            "timer: timer (args: \"5 minute\"). app: app kholo (args: naam). " +
            "wifi: wifi. bluetooth: bluetooth. memory: yaad karo (args: sawal). " +
            "sms: SMS bhejna (args: \"number | message\"), sirf jab user ne saaf kaha ho. " +
            "call: call karna (args: naam ya number), sirf dialer khulega. " +
            "If no tool is needed, reply normally. Never send money, never delete anything."

    fun run(
        activity: FragmentActivity,
        userText: String,
        history: List<Pair<String, String>>,
        narrator: TaskNarrator,
        isOnline: Boolean,
        onFinal: (LoopResult) -> Unit
    ) {
        Thread {
            try {
                HudStateBus.publish(HudState.THINKING)
                runSync(activity, userText, history, narrator, isOnline, onFinal)
            } catch (e: Exception) {
                Log.e(TAG, "Agent loop failed: ${e.message}")
                clearCheckpoint(activity)
                onFinal(LoopResult("Kuch ghalat ho gaya, dobara koshish karein", false, emptyList()))
            }
        }.start()
    }

    private fun runSync(
        activity: FragmentActivity,
        userText: String,
        history: List<Pair<String, String>>,
        narrator: TaskNarrator,
        isOnline: Boolean,
        onFinal: (LoopResult) -> Unit
    ) {
        val context: Context = activity.applicationContext

        // 1. Input guardrail.
        val inputCheck = Guardrails.checkInput(userText)
        if (inputCheck.verdict == Guardrails.Verdict.REFUSE) {
            onFinal(LoopResult(Guardrails.cleanOutput(inputCheck.reason), false, emptyList()))
            return
        }

        val checkpointText = loadCheckpoint(context)
        val toolsUsed = mutableListOf<String>()

        // Fix round 2: entity pehle save karo, taake tool fast path
        // (maslan MemoryTool "meri ammi" par) bhi entity se jawab de
        // sake. generateReply mein ye dobara chalta hai, upsert hai
        // is liye do dafa chalna nuqsan nahi. Sawal wali baat se
        // entity notes overwrite nahi hote (guard andar hai).
        MemoryStore.extractEntitiesFromText(context, userText)

        // 2. Rule-based fast path: pehle tool match karo.
        val ruleTool = ToolRegistry.findTool(userText)
        if (ruleTool != null) {
            val toolCheck = Guardrails.checkToolCall(ruleTool.name)
            if (toolCheck.verdict == Guardrails.Verdict.REFUSE) {
                onFinal(LoopResult(toolCheck.reason, false, emptyList()))
                return
            }
            if (toolCheck.verdict == Guardrails.Verdict.NEEDS_CONFIRM) {
                val approved = askApproval(activity, ruleTool.name, ruleTool.description)
                if (!approved) {
                    onFinal(LoopResult("Theek hai, ye kaam nahi kiya", false, emptyList()))
                    return
                }
            }
            val result = runToolSync(context, ruleTool.name, userText, narrator, isOnline)
            toolsUsed.add(ruleTool.name)
            saveCheckpoint(context, 1, ruleTool.name, userText)
            clearCheckpoint(context)
            val finalText = result.text +
                if (result.source != null) " (${result.source})" else ""
            onFinal(LoopResult(Guardrails.cleanOutput(finalText), false, toolsUsed))
            return
        }

        // 3. LLM loop, sirf jab Qwen model ho.
        // Smart Router (v0.2.0, settings backend): brain mode ab auto
        // hai — manual Lite switch frontend se hata diya gaya hai.
        // Qwen model maujood ho to FULL_LLM, warna LiteBrain.
        // OfflineBrain.isLiteMode ki manual setting ab yahan nahi aati.
        val hasModel = SmartRouter.useFullBrain(context)
        if (!hasModel) {
            val reply = askBrainSync(context, userText, history, null)
            val text = reply?.text ?: "Samajh nahi aaya, dobara bolein"
            onFinal(LoopResult(Guardrails.cleanOutput(text), false, emptyList()))
            return
        }

        val workingHistory = history.toMutableList()
        if (checkpointText != null) {
            workingHistory.add("Raees" to checkpointText)
        }
        var lastReply: String? = null
        for (round in 1..MAX_ROUNDS) {
            val reply = askBrainSync(context, userText, workingHistory, TOOL_SYSTEM_PROMPT)
                ?: break
            lastReply = reply.text
            val match = toolCallRegex.find(reply.text)
            if (match == null) break
            val toolName = match.groupValues[1].trim().lowercase()
            val args = match.groupValues[2]
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
                .trim()
            Log.d(TAG, "Round $round: LLM wants tool $toolName")

            // Outward kaam (SMS/call) sirf approval se.
            if (toolName == "sms" || toolName == "call") {
                val approved = askApproval(
                    activity,
                    if (toolName == "sms") "SMS bhejna" else "Call karna",
                    "User ne kaha: $userText"
                )
                if (!approved) {
                    onFinal(LoopResult("Theek hai, ye kaam nahi kiya", false, toolsUsed))
                    return
                }
                val observation = if (toolName == "sms") {
                    executeSms(activity, args)
                } else {
                    executeCall(activity, args)
                }
                toolsUsed.add(toolName)
                saveCheckpoint(context, round, toolName, userText)
                workingHistory.add("Raees" to "Tool $toolName ka result: $observation")
                continue
            }
            if (toolName == "money" || toolName == "delete" || toolName == "pay") {
                onFinal(
                    LoopResult(
                        "Ye kaam main nahi kar sakta: $toolName. Aap khud karein, main sirf yaad dila sakta hun.",
                        true,
                        toolsUsed
                    )
                )
                return
            }

            val toolCheck = Guardrails.checkToolCall(toolName)
            if (toolCheck.verdict == Guardrails.Verdict.REFUSE) {
                workingHistory.add("Raees" to "Tool $toolName nahi hai, seedha jawab do")
                continue
            }
            if (toolCheck.verdict == Guardrails.Verdict.NEEDS_CONFIRM) {
                val tool = ToolRegistry.find(toolName)
                val approved = askApproval(activity, toolName, tool?.description.orEmpty())
                if (!approved) {
                    onFinal(LoopResult("Theek hai, ye kaam nahi kiya", false, toolsUsed))
                    return
                }
            }
            val result = runToolSync(context, toolName, args, narrator, isOnline)
            toolsUsed.add(toolName)
            saveCheckpoint(context, round, toolName, userText)
            workingHistory.add("Raees" to "Tool $toolName ka result: ${result.text}")
        }
        clearCheckpoint(context)

        var finalText = lastReply?.let { stripToolCall(it) }?.trim().orEmpty()
        if (finalText.isBlank()) {
            finalText = if (toolsUsed.isEmpty()) {
                "Samajh nahi aaya, dobara bolein"
            } else {
                "Kaam ho gaya: ${toolsUsed.joinToString(", ")}"
            }
        }
        onFinal(LoopResult(Guardrails.cleanOutput(finalText), true, toolsUsed))
    }

    private fun stripToolCall(text: String): String {
        return toolCallRegex.replace(text, "").trim()
    }

    /** Brain se jawab lo, latch se wait karo (max 90 second). */
    private fun askBrainSync(
        context: Context,
        userText: String,
        history: List<Pair<String, String>>,
        systemPrompt: String?
    ): OfflineBrain.BrainReply? {
        val latch = CountDownLatch(1)
        val ref = AtomicReference<OfflineBrain.BrainReply?>(null)
        OfflineBrain.generateReply(context, userText, history, systemPrompt) { reply ->
            ref.set(reply)
            latch.countDown()
        }
        latch.await(LLM_TIMEOUT_SEC, TimeUnit.SECONDS)
        return ref.get()
    }

    /** Tool chalao, latch se wait karo (max 30 second). */
    private fun runToolSync(
        context: Context,
        toolName: String,
        args: String,
        narrator: TaskNarrator,
        isOnline: Boolean
    ): ToolRegistry.ToolResult {
        val latch = CountDownLatch(1)
        val ref = AtomicReference<ToolRegistry.ToolResult?>(null)
        ToolRegistry.execute(context, toolName, args, narrator, isOnline) { result ->
            ref.set(result)
            latch.countDown()
        }
        latch.await(TOOL_TIMEOUT_SEC, TimeUnit.SECONDS)
        return ref.get()
            ?: ToolRegistry.ToolResult(false, "Tool se jawab nahi aaya: $toolName", null, toolName)
    }

    /** Approval dialog dikhao, main thread par, jawab ka wait karo. */
    private fun askApproval(activity: FragmentActivity, title: String, summary: String): Boolean {
        val latch = CountDownLatch(1)
        val ref = AtomicReference(false)
        activity.runOnUiThread {
            ApprovalManager.request(
                activity,
                ApprovalManager.Request(
                    title = title,
                    summary = summary,
                    requiresBiometric = true,
                    onApprove = {
                        ref.set(true)
                        latch.countDown()
                    },
                    onReject = {
                        ref.set(false)
                        latch.countDown()
                    }
                )
            )
        }
        latch.await(APPROVAL_TIMEOUT_SEC, TimeUnit.SECONDS)
        return ref.get()
    }

    private fun executeSms(activity: FragmentActivity, args: String): String {
        val parts = args.split("|")
        val number: String?
        val message: String?
        if (parts.size >= 2) {
            number = parts[0].trim()
            message = parts.drop(1).joinToString("|").trim()
        } else {
            val digits = Regex("(\\+?92|0)?\\s?3\\d{2}[\\s-]?\\d{7}").find(args)?.value
            number = digits?.replace(Regex("[\\s-]"), "")
            message = if (number != null) args.replace(digits ?: "", "").trim() else null
        }
        if (number.isNullOrBlank() || message.isNullOrBlank()) {
            return "SMS nahi bheja: number ya message samajh nahi aaya"
        }
        val narrator = TaskNarrator(object : TaskNarrator.NarrationListener {
            override fun onNarrate(stage: TaskNarrator.Stage, message: String) {}
        })
        val ok = OfflineCommands.sendSmsConfirmed(activity, number, message, narrator)
        return if (ok) "SMS bhej diya: $number" else "SMS nahi bheja ja saka"
    }

    private fun executeCall(activity: FragmentActivity, args: String): String {
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${args.trim()}"))
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            activity.startActivity(intent)
            "Dialer khol diya, call aapke haath me hai"
        } catch (e: Exception) {
            "Dialer nahi khul saka"
        }
    }

    // ---------- Checkpoint: adhoora kaam yaad rahe ----------

    private fun saveCheckpoint(context: Context, step: Int, tool: String, text: String) {
        try {
            context.getSharedPreferences(CHECKPOINT_PREFS, Context.MODE_PRIVATE).edit()
                .putInt("step", step)
                .putString("tool", tool)
                .putString("text", text)
                .putLong("time", System.currentTimeMillis())
                .apply()
        } catch (e: Exception) {
        }
        // v0.1.8 Step 4: durable copy checkpoints table mein bhi.
        // Hot path yehi prefs rehta hai; DB sirf record ke liye hai.
        SessionManager.saveCheckpoint(
            context, SessionManager.ensureSession(context), step, "$tool :: $text"
        )
    }

    private fun loadCheckpoint(context: Context): String? {
        return try {
            val prefs = context.getSharedPreferences(CHECKPOINT_PREFS, Context.MODE_PRIVATE)
            val time = prefs.getLong("time", 0L)
            if (time == 0L) return null
            if (System.currentTimeMillis() - time > CHECKPOINT_MAX_AGE_MS) {
                clearCheckpoint(context)
                return null
            }
            val step = prefs.getInt("step", 0)
            val tool = prefs.getString("tool", "").orEmpty()
            val text = prefs.getString("text", "").orEmpty()
            "Pichla kaam adhoora reh gaya tha: step $step par tool $tool chal raha tha, user ne kaha tha: $text"
        } catch (e: Exception) {
            null
        }
    }

    private fun clearCheckpoint(context: Context) {
        try {
            context.getSharedPreferences(CHECKPOINT_PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        } catch (e: Exception) {
        }
    }
}
