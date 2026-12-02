package com.raees.assistant

import android.graphics.Color

/**
 * Emotion detection, offline, keyword se. Har jawab ke sath emotion
 * tag hota hai: khush, udaas, excited, serious, gussa. Is se teen
 * cheezein badalti hain: TTS ki pitch/rate, reactor ka color, aur
 * chat me emotion label.
 */
object EmotionEngine {

    enum class Emotion(val tag: String, val pitch: Float, val rate: Float, val color: Int) {
        KHUSH("khush", 1.15f, 1.05f, Color.parseColor("#00E676")),
        UDAAS("udaas", 0.85f, 0.90f, Color.parseColor("#448AFF")),
        EXCITED("excited", 1.25f, 1.15f, Color.parseColor("#FFB300")),
        SERIOUS("serious", 0.95f, 1.0f, Color.parseColor("#00E5FF")),
        GUSSA("gussa", 0.90f, 1.05f, Color.parseColor("#FF5252"))
    }

    private val khushWords = listOf("khush", "acha", "shukriya", "great", "love", "pasand", "maza", "happy", "good")
    private val udaasWords = listOf("udaas", "sad", "pareshan", "tension", "dukhi", "thak", "bore", "akela")
    private val excitedWords = listOf("wow", "zabardast", "amazing", "wah", "awesome", "kamal", "!", "bohat acha")
    private val gussaWords = listOf("gussa", "bura", "naraz", "bakwas", "angry", "nafrat")

    fun detect(text: String): Emotion {
        val lower = text.lowercase()
        var best = Emotion.SERIOUS
        var bestScore = 0
        val scores = mapOf(
            Emotion.KHUSH to khushWords.count { lower.contains(it) },
            Emotion.UDAAS to udaasWords.count { lower.contains(it) },
            Emotion.EXCITED to excitedWords.count { lower.contains(it) },
            Emotion.GUSSA to gussaWords.count { lower.contains(it) }
        )
        for ((emotion, score) in scores) {
            if (score > bestScore) {
                bestScore = score
                best = emotion
            }
        }
        if (bestScore == 0 && text.trim().endsWith("?")) return Emotion.SERIOUS
        return best
    }
}
