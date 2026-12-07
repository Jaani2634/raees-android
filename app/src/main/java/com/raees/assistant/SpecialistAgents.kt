package com.raees.assistant

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log

/**
 * Step 11 (v0.1.9, Full Plan Section 2 H.36, test 77): specialist
 * handoffs full.
 *
 * Main agent ke neeche 4 specialists poore hon:
 * - Music: gaane, mood, sleep timer (MoodMusic, local).
 * - Phone: call, SMS, contacts (sirf dialer aur composer khulte
 *   hain, khud call ya SMS kabhi nahi jata).
 * - Research: web, khabar, video ideas (ToolRegistry ke key-less
 *   tools, har jawab ke sath source).
 * - Memory: yaadein, rules, routines (MemoryStore).
 *
 * Har specialist apna kaam kare, main agent handoff kare aur
 * result check kare: result khaali na ho aur specialist ne saaf
 * fail na kaha ho, tabhi checked=true. Handoff se pehle input
 * guardrail chalta hai (GuardrailEngine): paise bhejna jese kaam
 * specialist tak pahunchtay hi nahi.
 */
object SpecialistAgents {

    private const val TAG = "RaeesSpecialist"

    enum class Kind { MUSIC, PHONE, RESEARCH, MEMORY }

    data class HandoffResult(
        val kind: Kind,
        val ok: Boolean,
        val text: String,
        val checked: Boolean
    )

    /** Request kis specialist ko jaye, keywords se. Null matlab koi nahi. */
    fun route(text: String): Kind? {
        val lower = text.lowercase()
        return when {
            lower.contains("gaana") || lower.contains("gana") ||
                lower.contains("music") || lower.contains("song") ||
                lower.contains("mood") || lower.contains("sleep timer") ||
                lower.contains("neend") -> Kind.MUSIC
            lower.contains("call") || lower.contains("sms") ||
                lower.contains("message") || lower.contains("phone") ||
                lower.contains("contact") -> Kind.PHONE
            lower.contains("search") || lower.contains("wikipedia") ||
                lower.contains("wiki") || lower.contains("khabar") ||
                lower.contains("news") || lower.contains("research") ||
                lower.contains("ke baare mein") ||
                lower.contains("ke bare mein") -> Kind.RESEARCH
            lower.contains("yaad") || lower.contains("bhool") ||
                lower.contains("mera naam") || lower.contains("meri ammi") ->
                Kind.MEMORY
            else -> null
        }
    }

    /** Silent narrator: handoff ke tool calls bina bole chalte hain. */
    fun silentNarrator(): TaskNarrator =
        TaskNarrator(object : TaskNarrator.NarrationListener {
            override fun onNarrate(stage: TaskNarrator.Stage, message: String) {}
        })

    /**
     * Handoff: pehle input guardrail, phir specialist, phir main
     * agent ka result check. Sab background thread par.
     */
    fun handoff(
        context: Context,
        kind: Kind,
        request: String,
        isOnline: Boolean,
        onDone: (HandoffResult) -> Unit
    ) {
        val guard = GuardrailEngine.checkInput(request)
        if (!guard.allowed) {
            onDone(HandoffResult(kind, false, guard.message, true))
            return
        }
        Thread {
            try {
                when (kind) {
                    Kind.MUSIC -> runMusic(context, request, isOnline, onDone)
                    Kind.PHONE -> runPhone(context, request, onDone)
                    Kind.RESEARCH -> runResearch(context, request, isOnline, onDone)
                    Kind.MEMORY -> runMemory(context, request, onDone)
                }
            } catch (e: Exception) {
                Log.d(TAG, "handoff $kind failed: ${e.message}")
                onDone(HandoffResult(kind, false, "Specialist nahi chal saka", true))
            }
        }.start()
    }

    /** Main agent ka check: khaali ya saaf fail na ho. */
    fun mainCheck(text: String, specialistOk: Boolean): Boolean =
        specialistOk && text.isNotBlank() &&
            !text.startsWith("Ye baat mujhe yaad nahi hai")

    // ---------- Music ----------

    private fun runMusic(
        context: Context,
        request: String,
        isOnline: Boolean,
        onDone: (HandoffResult) -> Unit
    ) {
        val emotion = MoodMusic.moodFromText(request)
        if (emotion == null) {
            onDone(
                HandoffResult(
                    Kind.MUSIC, false,
                    "Mood samajh nahi aaya, jaise bolein: khush gaana lagao",
                    true
                )
            )
            return
        }
        val sleepMinutes = Regex("(\\d+)\\s*(minute|min)").find(request.lowercase())
            ?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        MoodMusic.playForMood(context, emotion, silentNarrator(), isOnline, sleepMinutes)
        val label = MoodMusic.label(emotion)
        val sleepText = if (sleepMinutes > 0) " $sleepMinutes minute ka sleep timer bhi lag gaya" else ""
        val text = "$label mood ka gaana laga raha hun.$sleepText"
        onDone(HandoffResult(Kind.MUSIC, true, text, mainCheck(text, true)))
    }

    // ---------- Phone ----------

    private fun runPhone(
        context: Context,
        request: String,
        onDone: (HandoffResult) -> Unit
    ) {
        val lower = request.lowercase()
        val digits = Regex("[0-9+][0-9 ]{6,14}").find(request)
            ?.value?.replace(" ", "") ?: ""
        if (lower.contains("sms") || lower.contains("message")) {
            if (digits.isBlank()) {
                onDone(
                    HandoffResult(
                        Kind.PHONE, false,
                        "Kis number par message bhejun, number bolein", true
                    )
                )
                return
            }
            val body = request
                .replace(Regex("(?i)sms|message|bhejo|bhej"), "")
                .replace(digits, "").trim()
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$digits")).apply {
                // Hook/receiver context se bhi chale (NEW_TASK lazmi).
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            intent.putExtra("sms_body", body)
            val opened = IntentHelper.safeStart(context, intent)
            val text = if (opened) "Message likhne ki screen khol di hai, aap khud bhej dein"
            else "Message ki screen nahi khul saki"
            onDone(HandoffResult(Kind.PHONE, opened, text, mainCheck(text, opened)))
            return
        }
        // Call: sirf dialer khulta hai, khud call kabhi nahi jati.
        val intent = if (digits.isNotBlank()) {
            Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digits"))
        } else {
            Intent(Intent.ACTION_DIAL)
        }.apply {
            // Hook/receiver context se bhi chale (NEW_TASK lazmi).
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val opened = IntentHelper.safeStart(context, intent)
        val text = if (opened) {
            if (digits.isNotBlank()) "Dialer khol diya hai, number lag gaya hai, call aap dabayein"
            else "Dialer khol diya hai, number bolein to main laga dunga"
        } else {
            "Dialer nahi khul saka"
        }
        onDone(HandoffResult(Kind.PHONE, opened, text, mainCheck(text, opened)))
    }

    // ---------- Research ----------

    private fun runResearch(
        context: Context,
        request: String,
        isOnline: Boolean,
        onDone: (HandoffResult) -> Unit
    ) {
        val lower = request.lowercase()
        val toolName = when {
            lower.contains("khabar") || lower.contains("news") -> "news"
            lower.contains("wikipedia") || lower.contains("wiki") ||
                lower.contains("ke baare mein") ||
                lower.contains("ke bare mein") -> "wiki"
            else -> "search"
        }
        ToolRegistry.execute(context, toolName, request, silentNarrator(), isOnline) { result ->
            val text = if (result.ok) {
                val source = result.source?.let { " (Source: $it)" } ?: ""
                result.text + source
            } else {
                result.text
            }
            onDone(HandoffResult(Kind.RESEARCH, result.ok, text, mainCheck(text, result.ok)))
        }
    }

    // ---------- Memory ----------

    private fun runMemory(
        context: Context,
        request: String,
        onDone: (HandoffResult) -> Unit
    ) {
        val text = try {
            MemoryStore.recallForPrompt(context, request)
        } catch (e: Exception) {
            ""
        }
        val ok = text.isNotBlank()
        val out = if (ok) text else "Ye baat mujhe yaad nahi hai, bata dein to yaad rakh lunga"
        onDone(HandoffResult(Kind.MEMORY, ok, out, mainCheck(out, ok)))
    }
}
