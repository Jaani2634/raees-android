package com.raees.assistant

import android.content.Context
import android.util.Log

/**
 * Step 12 (v0.1.9, Full Plan Section 2 H.42, test 87): research
 * agent full, citations ke saath.
 *
 * Step 11 ke Research specialist se farq: specialist aik tool
 * chalata tha, ye agent aik sawal par mutadid sources jodta
 * hai (web search, Wikipedia, khabar, video ideas) aur har
 * jawab mein citations deta hai. Bina source ke baat kabhi
 * nahi hoti: jis source se baat aayi, us ka naam jawab ke
 * saath likha hota hai.
 *
 * Sources (ToolRegistry ke key-less tools, koi key nahi):
 * - search: DuckDuckGo html.
 * - wiki: Wikipedia REST.
 * - news: Google News RSS (NewsEngine).
 * - video ideas: VideoCopilot (offline fallback bhi).
 *
 * Offline ho to saaf kaho ke internet nahi hai, research
 * nahi ho sakti, koi baat invent nahi hoti. LiteBrain sirf
 * khulasa banata hai, citations us ke baad bhi wese hi
 * rehte hain, kabhi nahi hataye jate.
 */
object ResearchAgentFull {

    private const val TAG = "RaeesResearch"

    data class CitedAnswer(
        val ok: Boolean,
        val text: String,
        val citations: List<String>
    )

    /** Jawab ko citations ke saath aik text mein likho. */
    fun format(answer: CitedAnswer): String {
        val parts = StringBuilder()
        parts.append(answer.text)
        if (answer.citations.isNotEmpty()) {
            parts.append("\n\nSources:\n")
            for (source in answer.citations) {
                parts.append("- ").append(source).append("\n")
            }
        }
        return parts.toString().trim()
    }

    /**
     * Research karo: sawal ke hisab se sources chuno, aik
     * sath chalao, phir LiteBrain se khulasa aur citations
     * jodo. Sab background thread par.
     */
    fun research(
        context: Context,
        query: String,
        isOnline: Boolean,
        onDone: (CitedAnswer) -> Unit
    ) {
        if (!isOnline) {
            Log.d(TAG, "research offline, source nahi mila")
            onDone(
                CitedAnswer(
                    false,
                    "Internet nahi hai, research ke liye online hona zaroori hai.",
                    emptyList()
                )
            )
            return
        }
        val lower = query.lowercase()
        val isNews = lower.contains("khabar") || lower.contains("news")
        val isVideo = lower.contains("video") || lower.contains("idea")
        Thread {
            if (isNews) {
                runTool(context, "news", query, isOnline) { result ->
                    finishWithBrain(context, query, listOf(result), onDone)
                }
            } else if (isVideo) {
                runVideoIdeas(context, query, isOnline, onDone)
            } else {
                runParallelTools(context, query, isOnline, onDone)
            }
        }.start()
    }

    /** Wiki + search aik sath, phir khulasa. */
    private fun runParallelTools(
        context: Context,
        query: String,
        isOnline: Boolean,
        onDone: (CitedAnswer) -> Unit
    ) {
        val wikiTask = ParallelAgentRunner.AgentTask(
            "wiki", "Wikipedia", "Wikipedia REST",
            ParallelAgentRunner.AgentWork { done ->
                runTool(context, "wiki", query, isOnline) { result ->
                    done(result.ok, result.text)
                }
            }
        )
        val searchTask = ParallelAgentRunner.AgentTask(
            "search", "Web search", "DuckDuckGo",
            ParallelAgentRunner.AgentWork { done ->
                runTool(context, "search", query, isOnline) { result ->
                    done(result.ok, result.text)
                }
            }
        )
        ParallelAgentRunner.runParallel(listOf(wikiTask, searchTask)) { results ->
            val toolResults = results.map { result ->
                ToolRegistry.ToolResult(
                    result.ok, result.text, result.source, result.id
                )
            }
            finishWithBrain(context, query, toolResults, onDone)
        }
    }

    /** Video ideas: VideoCopilot + web search, dono ke citations. */
    private fun runVideoIdeas(
        context: Context,
        query: String,
        isOnline: Boolean,
        onDone: (CitedAnswer) -> Unit
    ) {
        val ideasTask = ParallelAgentRunner.AgentTask(
            "video", "Video ideas", "Video Copilot",
            ParallelAgentRunner.AgentWork { done ->
                VideoCopilot.fetchIdeas(context) { ideas ->
                    if (ideas.isEmpty()) {
                        done(false, "Video ideas nahi mile")
                    } else {
                        done(true, ideas.take(3).joinToString("; "))
                    }
                }
            }
        )
        val searchTask = ParallelAgentRunner.AgentTask(
            "search", "Web search", "DuckDuckGo",
            ParallelAgentRunner.AgentWork { done ->
                runTool(context, "search", query, isOnline) { result ->
                    done(result.ok, result.text)
                }
            }
        )
        ParallelAgentRunner.runParallel(listOf(ideasTask, searchTask)) { results ->
            val toolResults = results.map { result ->
                ToolRegistry.ToolResult(
                    result.ok, result.text, result.source, result.id
                )
            }
            finishWithBrain(context, query, toolResults, onDone)
        }
    }

    /** Aik tool chalao, result wapas do. */
    private fun runTool(
        context: Context,
        toolName: String,
        query: String,
        isOnline: Boolean,
        onDone: (ToolRegistry.ToolResult) -> Unit
    ) {
        ToolRegistry.execute(
            context, toolName, query,
            SpecialistAgents.silentNarrator(), isOnline
        ) { result ->
            onDone(result)
        }
    }

    /**
     * Tool results ka LiteBrain se khulasa, citations saath.
     * Koi source fail ho to us ka hissa "nahi mila" kehta hai,
     * citations sirf un sources ki hoti hain jo mili hain.
     */
    private fun finishWithBrain(
        context: Context,
        query: String,
        results: List<ToolRegistry.ToolResult>,
        onDone: (CitedAnswer) -> Unit
    ) {
        val okResults = results.filter { it.ok && it.text.isNotBlank() }
        val citations = okResults.map { result ->
            result.source ?: result.tool
        }.distinct()
        if (okResults.isEmpty()) {
            Log.d(TAG, "research done sources=0")
            onDone(
                CitedAnswer(
                    false,
                    "Is sawal ka jawab kisi source se nahi mila.",
                    emptyList()
                )
            )
            return
        }
        val joined = okResults.joinToString("\n") { result ->
            val source = result.source ?: result.tool
            "${result.text} (Source: $source)"
        }
        Thread {
            val summary = try {
                LiteBrain.reply(
                    context,
                    "Is research ka Roman Urdu mein khulasa do, sources mat hatana: " + joined,
                    emptyList()
                )
            } catch (e: Exception) {
                ""
            }
            val text = summary.ifBlank { joined }
            Log.d(TAG, "research done sources=${citations.size}")
            Log.d(TAG, "research cited ok")
            onDone(CitedAnswer(true, text, citations))
        }.start()
    }
}
