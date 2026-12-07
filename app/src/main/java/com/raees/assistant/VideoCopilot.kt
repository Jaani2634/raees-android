package com.raees.assistant

import android.content.Context
import android.util.Log
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Step 5 (v0.1.9): video copilot — ideas, script drafts, upload
 * slots ki yaad dehani (approved suggestion 2, plan Section 2 E.18,
 * test 55).
 *
 * Ideas free RSS sources se aate hain (NewsEngine, koi key nahi):
 * TOP aur TECHNOLOGY tabs ki headlines se video ideas bante hain.
 * Internet na ho ya headlines khaali hon to 3 offline evergreen
 * ideas milte hain, taake screen kabhi khaali na rahe aur kabhi
 * crash na ho.
 *
 * Script draft: Qwen model ho to LiteBrain se, warna template
 * outline (hook + 3 points + ending) — dono CopilotDrafts mein
 * save hote hain (kind video_idea / video_script).
 *
 * Upload slots: subah 7 baje aur shaam 7 baje (drama channels ke
 * slots jese) — agle slot par ReminderEngine se yaad dehani lagti
 * hai.
 *
 * DB calls background thread par chalti hain — caller (activity ya
 * test hook) Thread mein chalaye, Room main thread par crash karta
 * hai.
 */
object VideoCopilot {

    private const val TAG = "RaeesVideoCopilot"

    const val KIND_IDEA = "video_idea"
    const val KIND_SCRIPT = "video_script"

    const val SLOT_HOUR_MORNING = 7
    const val SLOT_HOUR_EVENING = 19

    private val OFFLINE_IDEAS = listOf(
        "Video idea: Rozana ki dua aur sukoon, aik short prayer video",
        "Video idea: Aik kahani jo dil ko chhu jaye, drama short",
        "Video idea: Aaj ki sab se bari khabar, seedhe lafzon mein"
    )

    /**
     * Naye ideas lao: pehle TOP tab, phir TECHNOLOGY tab (NewsEngine
     * RSS, cache fallback ke saath). Dono se 5 ideas banao, CopilotDrafts
     * mein save karo (pehle se wesa idea ho to dobara save nahi), aur
     * onDone par list do. Khaali aaye to offline ideas do.
     */
    fun fetchIdeas(context: Context, onDone: (List<String>) -> Unit) {
        NewsEngine.getTabHeadlines(context, NewsEngine.TAB_TOP, NewsEngine.REGION_PAKISTAN, true) { top, _, _ ->
            NewsEngine.getTabHeadlines(context, NewsEngine.TAB_TECH, NewsEngine.REGION_PAKISTAN, true) { tech, _, _ ->
                val titles = (top.map { it.title } + tech.map { it.title })
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .take(5)
                val ideas = if (titles.isEmpty()) {
                    OFFLINE_IDEAS
                } else {
                    titles.map { "Video idea: $it" }
                }
                Thread {
                    try {
                        val dao = RaeesDatabase.get(context).copilotDraftDao()
                        val existing = dao.byKind(KIND_IDEA).map { it.text }.toSet()
                        for (idea in ideas) {
                            if (idea !in existing) {
                                dao.insert(
                                    CopilotDraftEntity(
                                        kind = KIND_IDEA,
                                        text = idea,
                                        created = System.currentTimeMillis(),
                                        status = "idea"
                                    )
                                )
                            }
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "ideas save failed: ${e.message}")
                    }
                    Log.d(TAG, "ideas=${ideas.size} fresh=${titles.isNotEmpty()}")
                    onDone(ideas)
                }.start()
            }
        }
    }

    /** Aik idea par script draft banao: model ho to LiteBrain, warna template. */
    fun makeDraft(context: Context, ideaText: String, onDone: (String) -> Unit) {
        Thread {
            val draft = try {
                if (OfflineBrain.modelExists(context)) {
                    val prompt = "Is video idea par aik chhota script outline likho: " +
                        "hook (pehle 30 second), 3 points, ending. Idea: $ideaText"
                    val reply = LiteBrain.reply(context, prompt, emptyList())
                    if (reply.isBlank()) templateDraft(ideaText) else "Script: $reply"
                } else {
                    templateDraft(ideaText)
                }
            } catch (e: Exception) {
                Log.e(TAG, "draft failed: ${e.message}")
                templateDraft(ideaText)
            }
            try {
                RaeesDatabase.get(context).copilotDraftDao().insert(
                    CopilotDraftEntity(
                        kind = KIND_SCRIPT,
                        text = draft,
                        created = System.currentTimeMillis(),
                        status = "draft"
                    )
                )
            } catch (e: Exception) {
                Log.e(TAG, "draft save failed: ${e.message}")
            }
            Log.d(TAG, "draft bana idea=${ideaText.take(40)}")
            onDone(draft)
        }.start()
    }

    /** Template outline — model na ho to bhi draft bane, kabhi khaali nahi. */
    fun templateDraft(ideaText: String): String {
        val topic = ideaText.removePrefix("Video idea: ").trim()
        return "Script: $topic\n" +
            "Hook (pehle 30 second): Sab se bara twist pehle batao, phir kahani shuru karo.\n" +
            "Point 1: $topic ki shuruaat, seedhe lafzon mein.\n" +
            "Point 2: Beech mein aik mod, jo dekhne wala rok na sake.\n" +
            "Point 3: Aakhri sach, jo sab kuch badal de.\n" +
            "Ending: Agle video ka ishara, cliffhanger par khatam karo."
    }

    /** Agla upload slot: aaj 7 baje, phir aaj 19 baje, warna kal 7 baje. */
    fun nextUploadSlotMillis(now: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        val morning = (cal.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, SLOT_HOUR_MORNING)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val evening = (cal.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, SLOT_HOUR_EVENING)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return when {
            now < morning.timeInMillis -> morning.timeInMillis
            now < evening.timeInMillis -> evening.timeInMillis
            else -> morning.timeInMillis + 24L * 60 * 60 * 1000
        }
    }

    /** Agle slot ki yaad dehani lagao, slot ka waqt do. */
    fun scheduleSlotReminder(context: Context): Long {
        val slot = nextUploadSlotMillis()
        val slotText = SimpleDateFormat("dd MMM, hh:mm a", Locale("en", "PK"))
            .format(Date(slot))
        try {
            ReminderEngine.scheduleReminder(
                context, slot, "Video upload slot",
                "Video upload ka waqt hai, slot $slotText"
            )
        } catch (e: Exception) {
            Log.e(TAG, "slot reminder failed: ${e.message}")
        }
        Log.d(TAG, "slot reminder $slotText")
        return slot
    }

    /** Aakhri ideas (screen ke liye), background thread par chalao. */
    fun latestIdeas(context: Context, limit: Int = 5): List<CopilotDraftEntity> {
        return try {
            RaeesDatabase.get(context).copilotDraftDao().byKind(KIND_IDEA).take(limit)
        } catch (e: Exception) {
            Log.e(TAG, "latest ideas failed: ${e.message}")
            emptyList()
        }
    }

    /** Aakhri script draft (screen ke liye), background thread par chalao. */
    fun latestDraft(context: Context): CopilotDraftEntity? {
        return try {
            RaeesDatabase.get(context).copilotDraftDao().byKind(KIND_SCRIPT).firstOrNull()
        } catch (e: Exception) {
            Log.e(TAG, "latest draft failed: ${e.message}")
            null
        }
    }
}
