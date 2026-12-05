package com.raees.assistant

import android.content.Context
import android.provider.MediaStore

/**
 * Step 5 (v0.1.8): mood ke hisaab se music.
 *
 * Naya player nahi banaya: pehle phone ke local gaane dhoondte hain
 * (OfflineCommands.playSongByName, MediaStore), na mile aur internet
 * ho to YouTube search khulta hai (YouTubePlayer), na mile aur
 * internet bhi na ho to saaf bataya jata hai ke gaana nahi mila —
 * koi fake playlist nahi, koi crash nahi.
 *
 * Mood EmotionEngine ke 5 emotions hain (khush, udaas, excited,
 * serious, gussa). Reactor ka rang MainActivity mein
 * ReactorView.setEmotion se lagta hai, yahan nahi.
 *
 * Sleep timer: playForMood ke saath sleepMinutes > 0 ho to Raees ka
 * apna timer lagta hai (SleepTimer, default 30 minute wala), jo waqt
 * par playback rok deta hai.
 */
object MoodMusic {

    fun moods(): List<EmotionEngine.Emotion> = listOf(
        EmotionEngine.Emotion.KHUSH,
        EmotionEngine.Emotion.EXCITED,
        EmotionEngine.Emotion.UDAAS,
        EmotionEngine.Emotion.SERIOUS,
        EmotionEngine.Emotion.GUSSA
    )

    /** Mood ka Roman Urdu label (picker aur chat ke liye). */
    fun label(emotion: EmotionEngine.Emotion): String = when (emotion) {
        EmotionEngine.Emotion.KHUSH -> "Khush"
        EmotionEngine.Emotion.EXCITED -> "Joshila"
        EmotionEngine.Emotion.UDAAS -> "Udaas"
        EmotionEngine.Emotion.SERIOUS -> "Sanjeeda"
        EmotionEngine.Emotion.GUSSA -> "Gussa"
    }

    /** YouTube search query (genre, koi specific copyrighted gaana nahi). */
    fun queryFor(emotion: EmotionEngine.Emotion): String = when (emotion) {
        EmotionEngine.Emotion.KHUSH -> "happy songs"
        EmotionEngine.Emotion.EXCITED -> "party dance songs"
        EmotionEngine.Emotion.UDAAS -> "sad songs"
        EmotionEngine.Emotion.SERIOUS -> "calm relaxing music"
        EmotionEngine.Emotion.GUSSA -> "rock songs"
    }

    /** Local library mein dhoondne wale keywords (title mein milte hain). */
    private fun localKeywordsFor(emotion: EmotionEngine.Emotion): List<String> = when (emotion) {
        EmotionEngine.Emotion.KHUSH -> listOf("happy", "khush")
        EmotionEngine.Emotion.EXCITED -> listOf("party", "dance", "dj")
        EmotionEngine.Emotion.UDAAS -> listOf("sad", "udaas", "slow")
        EmotionEngine.Emotion.SERIOUS -> listOf("calm", "soft", "focus")
        EmotionEngine.Emotion.GUSSA -> listOf("rock", "angry")
    }

    private val MOOD_WORDS: Map<EmotionEngine.Emotion, List<String>> = mapOf(
        EmotionEngine.Emotion.KHUSH to listOf("khush", "happy", "acha mood", "maza aa raha"),
        EmotionEngine.Emotion.UDAAS to listOf("udaas", "sad", "dukhi", "pareshan", "thak", "bore", "akela"),
        EmotionEngine.Emotion.EXCITED to listOf("excited", "josh", "zabardast mood", "party mood", "energetic"),
        EmotionEngine.Emotion.GUSSA to listOf("gussa", "naraz", "angry", "bura mood"),
        EmotionEngine.Emotion.SERIOUS to listOf("sanjeeda", "serious", "focus", "kaam ka mood", "parhna", "study")
    )

    /** Text mein mood ka lafz ho to wo emotion, warna null. */
    fun moodFromText(text: String): EmotionEngine.Emotion? {
        val lower = TodoStore.normalizeDigits(text).lowercase()
        for ((emotion, words) in MOOD_WORDS) {
            if (words.any { lower.contains(it) }) return emotion
        }
        return null
    }

    /** Mood music wali baat hai ya nahi (router ke liye). */
    fun isMoodRequest(lowerRaw: String): Boolean {
        val t = TodoStore.normalizeDigits(lowerRaw).lowercase().trim()
        if (t.contains("mood")) return true
        // "gaana chalao" aam command hai (fast path), sirf tab mood
        // jab mood ka lafz bhi ho: "udaas hun, gaana chalao".
        if (t.contains("gaana") && moodFromText(t) != null) return true
        return false
    }

    /**
     * Mood ka gaana chalao: pehle local, phir YouTube (online ho to),
     * warna saaf mana karo. sleepMinutes > 0 ho to sleep timer bhi lagao.
     */
    fun playForMood(
        context: Context,
        emotion: EmotionEngine.Emotion,
        narrator: TaskNarrator,
        isOnline: Boolean,
        sleepMinutes: Long = 0
    ) {
        val localTitle = findLocalByKeywords(context, localKeywordsFor(emotion))
        if (localTitle != null) {
            if (OfflineCommands.playSongByName(context, localTitle, narrator)) {
                if (sleepMinutes > 0) SleepTimer.start(context, sleepMinutes, narrator)
                return
            }
        }
        if (isOnline) {
            val query = queryFor(emotion)
            YouTubePlayer.playOnYouTube(context, query, narrator)
            HabitEngine.recordEvent(context, "song", query)
            if (sleepMinutes > 0) SleepTimer.start(context, sleepMinutes, narrator)
            return
        }
        narrator.failed(
            "Mood ke hisaab se gaana nahi mila — phone mein koi ${label(emotion)} " +
                "gaana nahi hai aur internet bhi nahi hai"
        )
    }

    /** Local library mein mood keyword se pehla gaana dhoondo. */
    private fun findLocalByKeywords(context: Context, keywords: List<String>): String? {
        for (kw in keywords) {
            try {
                val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                val cursor = context.contentResolver.query(
                    uri,
                    arrayOf(MediaStore.Audio.Media.TITLE),
                    "${MediaStore.Audio.Media.TITLE} LIKE ? AND ${MediaStore.Audio.Media.IS_MUSIC} != 0",
                    arrayOf("%$kw%"),
                    "${MediaStore.Audio.Media.TITLE} ASC LIMIT 1"
                )
                cursor?.use {
                    if (it.moveToFirst()) {
                        val title = it.getString(0).orEmpty()
                        if (title.isNotBlank()) return title
                    }
                }
            } catch (e: Exception) {
                // Agla keyword try karo, crash nahi.
            }
        }
        return null
    }
}
