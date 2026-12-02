package com.raees.assistant

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Har din ek naya idea. Local templates + pehli baaton se banta hai.
 * Online ho to server se bhi naya idea aata hai. Idea date ke hisab
 * se save hota hai, aik din me aik hi idea.
 */
object IdeaEngine {

    private val templates = listOf(
        "Aaj ek short video banao: ek chhota sa twist, pehle 3 second me hook.",
        "Aaj apne channel ke liye ek behind the scenes video ka idea likho.",
        "Aaj ek sawal jawab video banao, comments se 3 sawal uthao.",
        "Aaj ek purani video ka part 2 banao, end par cliffhanger rakho.",
        "Aaj ek trending topic par apni raye ki short video banao.",
        "Aaj ek kahani sunao, 60 second me, shuru me hi suspense.",
        "Aaj ek tutorial video banao, jo kaam aap roz karte hain us par."
    )

    fun todayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())

    fun todayIdeaText(context: Context): String {
        return try {
            val db = RaeesDatabase.get(context)
            val saved = db.ideaDao().forDate(todayKey())
            if (saved != null) return saved.text
            val dayOfYear = java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_YEAR)
            val idea = templates[dayOfYear % templates.size]
            db.ideaDao().insert(DailyIdeaEntity(date = todayKey(), text = idea, source = "local"))
            idea
        } catch (e: Exception) {
            templates[0]
        }
    }

    /** Online ho to server se naya idea mangta hai, warna local hi deta hai. */
    fun fetchServerIdea(context: Context, onDone: (String) -> Unit) {
        if (!TokenStore.hasToken(context)) {
            onDone(todayIdeaText(context))
            return
        }
        RaeesApi.chat(
            TokenStore.getServer(context),
            TokenStore.getToken(context),
            "Aaj ka ek naya video idea do, ek line me"
        ) { result ->
            result.onSuccess { reply ->
                try {
                    RaeesDatabase.get(context).ideaDao().insert(
                        DailyIdeaEntity(date = todayKey(), text = reply, source = "server")
                    )
                } catch (e: Exception) {
                }
                onDone(reply)
            }.onFailure {
                onDone(todayIdeaText(context))
            }
        }
    }
}
