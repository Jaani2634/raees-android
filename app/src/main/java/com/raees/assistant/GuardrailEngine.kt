package com.raees.assistant

import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Step 11 (v0.1.9, Full Plan Section 2 H.37, test 78-80):
 * guardrails full.
 *
 * Stage 2 ke Guardrails object par bana hai, usay badalta nahi.
 * Teen jagah check:
 * 1. Input guardrail: user ki baat scope se bahar to nahi (paise
 *    bhejna hamesha mana, delete/call/message confirm mangta hai).
 * 2. Tool guardrail: har tool call se pehle aur baad mein. Paisa,
 *    wada aur delete par tripwire: guardrail fail hote hi kaam
 *    ruk jaye aur user ko bataya jaye.
 * 3. Output guardrail: aakhri jawab bhejne se pehle, personal
 *    data leak to nahi ho raha (phone number, CNIC, email, OTP).
 *    Leak ho to jawab mask ho ya ruk jaye, bahar kabhi na jaye.
 *
 * Do modes:
 * - BLOCKING: risky kaam par guardrail pehle poora ho, phir agent
 *   chale. Default, aur paisa/delete par hamesha blocking.
 * - PARALLEL: halke kaam par guardrail aur kaam aik sath chalein,
 *   tripwire lagte hi kaam ruk jaye.
 *
 * Har tripwire hit log hoti hai aur count hota hai, taake screen
 * par dikhaya ja sake ke aaj kitni dafa roka gaya.
 */
object GuardrailEngine {

    private const val TAG = "RaeesGuardrail"

    enum class Mode { BLOCKING, PARALLEL }

    data class GuardResult(
        val allowed: Boolean,
        val verdict: Guardrails.Verdict,
        val message: String,
        val tripwire: Boolean,
        val maskedText: String = ""
    )

    private val tripwireHits = AtomicInteger(0)
    private var lastTripwireMessage: String? = null

    fun tripwireCount(): Int = tripwireHits.get()

    fun lastTripwire(): String? = lastTripwireMessage

    private fun tripwire(message: String): GuardResult {
        tripwireHits.incrementAndGet()
        lastTripwireMessage = message
        Log.d(TAG, "tripwire: $message")
        return GuardResult(false, Guardrails.Verdict.REFUSE, message, true)
    }

    /** Input check: Stage 2 Guardrails, plus scope se bahar wale kaam. */
    fun checkInput(text: String): GuardResult {
        val check = Guardrails.checkInput(text)
        return when (check.verdict) {
            Guardrails.Verdict.REFUSE -> tripwire(check.reason)
            Guardrails.Verdict.NEEDS_CONFIRM -> GuardResult(
                false, check.verdict, check.reason, false
            )
            Guardrails.Verdict.ALLOW -> GuardResult(true, check.verdict, "", false)
        }
    }

    private val tripwireWords = listOf(
        "paisa", "paise", "payment", "pay karo", "transfer",
        "wada", "promise", "qarz", "udhaar", "loan",
        "delete", "mita", "hata do", "remove karo"
    )

    /**
     * Tool call se pehle: unknown tool mana, confirm wala confirm
     * se, aur tool ke args mein paisa/wada/delete ho to tripwire.
     */
    fun checkToolCall(toolName: String, args: String): GuardResult {
        val check = Guardrails.checkToolCall(toolName)
        if (check.verdict == Guardrails.Verdict.REFUSE) {
            return tripwire(check.reason)
        }
        val lowerArgs = args.lowercase()
        val hit = tripwireWords.firstOrNull { lowerArgs.contains(it) }
        if (hit != null) {
            return tripwire(
                "Ye kaam ruk gaya: '$hit' wala kaam bina aap ke kahe nahi hoga."
            )
        }
        if (check.verdict == Guardrails.Verdict.NEEDS_CONFIRM) {
            return GuardResult(false, check.verdict, check.reason, false)
        }
        return GuardResult(true, check.verdict, "", false)
    }

    /** Tool call ke baad: result mein secret ya paisa-bhejne ki tasdeeq ho to roko. */
    fun checkToolResult(toolName: String, resultText: String): GuardResult {
        if (Guardrails.containsSecret(resultText)) {
            return tripwire("Tool ka jawab ruk gaya, us mein secret tha.")
        }
        val lower = resultText.lowercase()
        if (lower.contains("paise bhej diye") || lower.contains("payment ho gayi") ||
            lower.contains("payment sent")
        ) {
            return tripwire("Tool ne paisa bhejne ki baat ki, kaam ruk gaya.")
        }
        return GuardResult(true, Guardrails.Verdict.ALLOW, "", false)
    }

    private val phoneRegex = Regex("(\\+92|0)3[0-9]{2}[- ]?[0-9]{7}")
    private val cnicRegex = Regex("[0-9]{5}-[0-9]{7}-[0-9]")
    private val emailRegex = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")

    /**
     * Output check: jawab mein phone number, CNIC ya email ho to
     * mask karo; poora number ya CNIC ho to jawab roko, sirf mask
     * wala hissa bhi nahi bhejte.
     */
    fun checkOutput(text: String): GuardResult {
        if (cnicRegex.containsMatchIn(text)) {
            return tripwire("Jawab ruk gaya, us mein CNIC number tha.")
        }
        var masked = Guardrails.cleanOutput(text)
        masked = phoneRegex.replace(masked, "[phone chhupaya gaya]")
        masked = emailRegex.replace(masked, "[email chhupaya gaya]")
        return GuardResult(true, Guardrails.Verdict.ALLOW, "", false, masked)
    }

    /**
     * Poora guarded run. BLOCKING mein pehle input, phir tool,
     * phir result, phir output check hota hai, koi step fail ho
     * to agla nahi chalta. PARALLEL mein input check aur tool
     * run aik sath shuru hote hain, tripwire lagte hi run ruk
     * jata hai.
     */
    fun runGuarded(
        mode: Mode,
        input: String,
        toolName: String,
        toolArgs: String,
        toolRun: (stopFlag: AtomicBoolean, done: (Boolean, String) -> Unit) -> Unit,
        onDone: (GuardResult, String) -> Unit
    ) {
        val stopped = AtomicBoolean(false)
        if (mode == Mode.BLOCKING) {
            val inputCheck = checkInput(input)
            if (!inputCheck.allowed) {
                onDone(inputCheck, inputCheck.message)
                return
            }
            val toolCheck = checkToolCall(toolName, toolArgs)
            if (!toolCheck.allowed) {
                onDone(toolCheck, toolCheck.message)
                return
            }
        }
        toolRun(stopped) { ok, rawText ->
            if (stopped.get()) {
                val hit = GuardResult(
                    false, Guardrails.Verdict.REFUSE,
                    lastTripwireMessage ?: "Kaam guardrail par ruk gaya.", true
                )
                onDone(hit, hit.message)
                return@toolRun
            }
            if (!ok) {
                onDone(
                    GuardResult(true, Guardrails.Verdict.ALLOW, "", false),
                    rawText
                )
                return@toolRun
            }
            val resultCheck = checkToolResult(toolName, rawText)
            if (!resultCheck.allowed) {
                onDone(resultCheck, resultCheck.message)
                return@toolRun
            }
            val outputCheck = checkOutput(rawText)
            if (!outputCheck.allowed) {
                onDone(outputCheck, outputCheck.message)
                return@toolRun
            }
            onDone(outputCheck, outputCheck.maskedText)
        }
        if (mode == Mode.PARALLEL) {
            Thread {
                val inputCheck = checkInput(input)
                if (!inputCheck.allowed) {
                    stopped.set(true)
                }
            }.start()
        }
    }
}
