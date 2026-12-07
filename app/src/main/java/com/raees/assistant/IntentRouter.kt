package com.raees.assistant

import android.content.Context

/**
 * Step 4 (v0.1.8): user input ko sahi jagah route karo.
 *
 * Order:
 *  1. To-do / reminder pehle — "Kal subah 9 baje Ammi ko call yaad
 *     dilao" seedha TodoStore mein jata hai, brain ke paas nahi.
 *  1b. Step 5: briefing aur mood music — "briefing sunao" seedha
 *     BriefingBuilder, mood wali baat seedha MoodMusic.
 *  1c. Step 6: drafts — "drafts dikhao" seedha DraftStore, brain
 *     ke paas nahi.
 *  2. OfflineCommands fast path — torch, timer, call, SMS, settings
 *     waghera (Step 1–2 se kaam karta hua, yahan se guzarta hai).
 *  3. Baqi sab brain ke paas — keyword classify ke saath (greeting,
 *     question, task, memory, chat, command). LLM classify alag
 *     function hai: Qwen ho to woh bolega, na ho to keyword fallback
 *     (LiteBrain mode mein fallback hi chalta hai).
 *
 * OfflineCommands.tryHandle sirf yahan se ek dafa call hota hai —
 * MainActivity mein dobara call nahi hota, taake command do dafa na
 * chale (maslan timer do dafa na lage).
 */
object IntentRouter {

    enum class Intent { COMMAND, QUESTION, TASK, MEMORY, GREETING, CHAT }

    sealed class Route {
        data class Todo(val taskText: String, val dueMillis: Long) : Route()
        data class FastCommand(val outcome: OfflineCommands.Outcome) : Route()
        data class Brain(val intent: Intent) : Route()
        // Step 5 (v0.1.8): briefing aur mood music, fast path se pehle.
        object Briefing : Route()
        data class Mood(val emotion: EmotionEngine.Emotion?) : Route()
        // Step 6 (v0.1.8): pending drafts dikhao.
        object Drafts : Route()
        // Step 7 (v0.1.8): "Main ne kya seekha" screen, to-do list,
        // aur aik draft ko awaz se bhejna.
        object Learning : Route()
        object TodoList : Route()
        object DraftSend : Route()
        // Step 5 (v0.1.9): din shuru/khatam — "din shuru karo" aur
        // "din khatam karo" seedha DayRoutines, brain ke paas nahi.
        object DayStart : Route()
        object DayEnd : Route()
    }

    fun route(context: Context, text: String, narrator: TaskNarrator, isOnline: Boolean): Route {
        val lower = TodoStore.normalizeDigits(text).lowercase().trim()
        // Step 5 (v0.1.9): din shuru/khatam sab se pehle pakro —
        // warna TodoStore "din shuru karo" se bogus to-do bana deta
        // hai (parseTask waqt nahi dhoondta, sirf text saaf karta hai).
        if (DayRoutines.isStartRequest(lower)) return Route.DayStart
        if (DayRoutines.isEndRequest(lower)) return Route.DayEnd
        // Step 7: "to-do list dikhao" ko pehle pakro — warna TodoStore
        // is se "List dikhao" naam ka bogus to-do bana deta hai
        // (cleanTaskText "to-do" hata deta hai, baqi text bach jata hai).
        if (lower.contains("to-do list") || lower.contains("todo list")) {
            return Route.TodoList
        }
        // Step 7: "hamesha ..." hamesha ka rule hai, aik dafa ka
        // reminder nahi — is liye Todo route skip karo, brain ke paas
        // jane do (Rulebook.parseCorrection wahan rule banata hai).
        // "Hamesha mujhe subah 9 baje yaad dilao" warna to-do ban jata.
        val isAlwaysRule = lower.startsWith("hamesha")
        // 1. To-do / reminder pehle.
        if (!isAlwaysRule && TodoStore.looksLikeTask(lower)) {
            val parsed = TodoStore.parseReminder(text)
            if (parsed != null) return Route.Todo(parsed.taskText, parsed.dueMillis)
            TodoStore.parseTask(text)?.let { return Route.Todo(it, 0L) }
        }
        // 1b. Step 5: briefing aur mood music, fast path se pehle.
        // "gaana chalao" aam command hai, wo fast path par jati hai;
        // sirf mood wali baat yahan pakdi jati hai.
        if (BriefingBuilder.isBriefingRequest(lower)) return Route.Briefing
        if (MoodMusic.isMoodRequest(lower)) return Route.Mood(MoodMusic.moodFromText(text))
        // 1c. Step 6: drafts — "drafts dikhao" seedha DraftStore.
        if (DraftStore.isDraftRequest(lower)) return Route.Drafts
        // 1d. Step 7: aik draft ko awaz se bhejna ("draft bhej do").
        // "drafts dikhao" se farq hai — wahan list khulti hai, yahan
        // bheja jata hai (sirf aik pending ho to, warna list kholne
        // ko kaha jata hai).
        if (lower.contains("draft bhej")) return Route.DraftSend
        // 1e. Step 7: "Main ne kya seekha" — rules, learning log,
        // routines aik screen par.
        if (lower.contains("kya seekha") || lower.contains("seekhe hue") ||
            lower.contains("seekha hua")
        ) return Route.Learning
        // 2. OfflineCommands fast path.
        val outcome = OfflineCommands.tryHandle(context, text, narrator, isOnline)
        if (outcome !is OfflineCommands.Outcome.NotACommand) {
            return Route.FastCommand(outcome)
        }
        // 3. Brain, keyword classify ke saath.
        return Route.Brain(classify(lower))
    }

    /** Tez keyword classify — koi model nahi chahiye. */
    fun classify(lowerRaw: String): Intent {
        val t = TodoStore.normalizeDigits(lowerRaw).lowercase().trim()
        if (t.startsWith("salam") || t.startsWith("aoa") || t.startsWith("hello") ||
            t == "hi" || t.startsWith("hi ") || t.startsWith("adab") ||
            t.startsWith("namaste") || t.contains("kya haal") ||
            t.contains("kaise ho") || t.contains("kesi ho")
        ) return Intent.GREETING
        if (t.contains("mera naam") || t.contains("naam kya hai") ||
            t.contains("yaad hai") || t.contains("yaad karo") ||
            t.contains("bhool gaye") || t.contains("kaun hun") ||
            t.contains("mere baare mein") || t.contains("mere baare me")
        ) return Intent.MEMORY
        if (t.contains("yaad dilao") || t.contains("reminder") ||
            t.contains("list mein likh") || t.contains("todo") ||
            t.contains("to-do")
        ) return Intent.TASK
        if (t.contains("?") || t.startsWith("kya ") || t.startsWith("kaun ") ||
            t.startsWith("kab ") || t.startsWith("kahan ") || t.startsWith("kidhar ") ||
            t.startsWith("kitna ") || t.startsWith("kitne ") || t.startsWith("kaise ") ||
            t.startsWith("kyun ") || t.startsWith("kyon ") ||
            t.contains(" kya hai") || t.contains(" kaise karein") ||
            t.contains(" kya hota")
        ) return Intent.QUESTION
        if (t.contains("karo") || t.contains("chalao") || t.contains("kholo") ||
            t.contains("batao") || t.contains("bata ") || t.contains("sunao") ||
            t.contains("likho") || t.contains("bhejo") || t.contains("dikhao")
        ) return Intent.COMMAND
        return Intent.CHAT
    }

    /**
     * LLM classify: brain se ek lafz mangwao (greeting, command, task,
     * question, memory, ya chat). Jawab samajh na aaye to keyword
     * classify fallback — LiteBrain mode mein yahi chalta hai.
     */
    fun classifyWithLlm(
        context: Context,
        text: String,
        history: List<Pair<String, String>>,
        onResult: (Intent) -> Unit
    ) {
        val prompt = "Classify the user's message with exactly one word: " +
            "greeting, command, task, question, memory, or chat. " +
            "Reply with only that one word, nothing else."
        OfflineBrain.generateReply(context, text, history, prompt) { reply ->
            val word = reply.text.trim().lowercase()
                .split(Regex("\\s+")).firstOrNull().orEmpty()
            val intent = when (word) {
                "greeting" -> Intent.GREETING
                "command" -> Intent.COMMAND
                "task" -> Intent.TASK
                "question" -> Intent.QUESTION
                "memory" -> Intent.MEMORY
                "chat" -> Intent.CHAT
                else -> classify(text)
            }
            onResult(intent)
        }
    }
}
