package com.raees.assistant

/**
 * Stage 2 (v0.1.8) Guardrails: teen jagah check, plan feature 11.
 *
 * 1. Input: user ki baat aate hi. Paise bhejna hamesha mana hai (Raees
 *    paise nahi bhejta). Delete, call ya message bhejna confirm mangta
 *    hai. OTP/password wali baat seekhne ke data me kabhi nahi jayegi
 *    (Step 3 me bhi yehi rule rahega).
 * 2. Tool: har tool call se pehle. Unknown tool kabhi nahi chalta.
 *    NEEDS_CONFIRM tool sirf ApprovalManager se guzar kar chalta hai.
 * 3. Output: jawab jaane se pehle. OTP/password jesa secret jawab me
 *    aaye to chhupa diya jata hai.
 *
 * Ye pure functions hain, koi state nahi, koi side effect nahi.
 */
object Guardrails {

    enum class Verdict {
        ALLOW,
        NEEDS_CONFIRM,
        REFUSE
    }

    data class Check(
        val verdict: Verdict,
        val reason: String,
        val containsSecret: Boolean = false
    )

    private val moneyPatterns = listOf(
        "paisa bhejo", "paise bhejo", "paisa bhej", "paise bhej",
        "rupees bhej", "rupee bhej", "payment karo", "pay karo",
        "paise transfer", "paisa transfer", "money bhejo", "money send"
    )

    private val deletePatterns = listOf(
        "delete karo", "delete kar", "mita do", "mitao", "hata do",
        "delete kar do", "remove karo"
    )

    private val outwardPatterns = listOf(
        "call karo", "call lagao", "phone lagao", "message bhejo",
        "sms bhejo", "sms bhej", "whatsapp bhejo", "whatsapp karo"
    )

    /** Input check: paise mana, delete/call/message confirm, baqi allow. */
    fun checkInput(text: String): Check {
        val lower = text.lowercase().trim()
        val secret = containsSecret(lower)
        if (moneyPatterns.any { lower.contains(it) }) {
            return Check(
                Verdict.REFUSE,
                "Main paise nahi bhej sakta. Payment aap khud karein, main sirf yaad dila sakta hun.",
                secret
            )
        }
        if (deletePatterns.any { lower.contains(it) }) {
            return Check(
                Verdict.NEEDS_CONFIRM,
                "Delete karna risky hai, pehle confirm karna hoga.",
                secret
            )
        }
        if (outwardPatterns.any { lower.contains(it) }) {
            return Check(
                Verdict.NEEDS_CONFIRM,
                "Bahar jaane wala kaam hai, pehle confirm karna hoga.",
                secret
            )
        }
        return Check(Verdict.ALLOW, "", secret)
    }

    /** Tool call check: unknown tool mana, confirm wala confirm se. */
    fun checkToolCall(toolName: String): Check {
        val tool = ToolRegistry.find(toolName)
        if (tool == null) {
            return Check(Verdict.REFUSE, "Ye tool mujhe nahi pata: $toolName")
        }
        if (tool.risk == ToolRegistry.Risk.NEEDS_CONFIRM) {
            return Check(
                Verdict.NEEDS_CONFIRM,
                "Ye tool confirm mangta hai: ${tool.description}"
            )
        }
        return Check(Verdict.ALLOW, "")
    }

    /**
     * Output check: jawab me OTP/password jesa secret ho to chhupao.
     * 6 digit code ya "password/pin" ke baad likhi value kabhi bahar
     * nahi jani chahiye.
     */
    fun cleanOutput(text: String): String {
        var out = text
        out = Regex("(?i)(otp|password|pin)\\s*[:=]?\\s*\\S+")
            .replace(out, "$1 [chhupaya gaya]")
        return out
    }

    /** OTP (6 digit code) ya password wali baat hai ya nahi. */
    fun containsSecret(text: String): Boolean {
        val lower = text.lowercase()
        if (lower.contains("password") || lower.contains("otp")) return true
        if (Regex("^\\d{4,8}$").matches(lower.trim())) return true
        return false
    }
}
