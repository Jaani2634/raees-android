package com.raees.assistant

import android.content.Context
import org.json.JSONObject

/**
 * Roman Urdu -> Urdu script transliteration (v0.1.7, item K).
 *
 * Piper Urdu voice ko Urdu script chahiye: Roman Urdu seedha do to
 * wo English phonemes me parhta hai (galat awaz). Is liye bolne se
 * pehle har lafz dict (738 entries, assets me) se Urdu script me
 * badalta hai. Na mile to digraph fallback, English lafz wese hi
 * rehte hain (keep-list).
 *
 * Dict: files/raees-v0.1.7/transliteration/transliteration-dict.json.
 * Gaps: naye lafz fallback se kabhi ghalat aa sakte hain, dict waqt
 * ke sath barhegi. Poora English jumla English hi rehta hai, us ke
 * liye system TTS ka rasta hai (MainActivity dekho).
 */
object Transliteration {

    private var dict: Map<String, String>? = null

    private val keepList = setOf(
        "the", "and", "is", "are", "you", "your", "my", "me", "we", "this",
        "that", "it", "in", "on", "to", "of", "for", "with", "from", "please",
        "ok", "okay", "yes", "no", "hello", "hi", "google", "youtube",
        "whatsapp", "facebook", "instagram", "tiktok", "raees", "email",
        "app", "phone", "wifi", "video", "link", "play", "store", "ai"
    )

    private val digraphs = listOf(
        "kh" to "خ", "gh" to "غ", "ch" to "چ", "sh" to "ش",
        "th" to "تھ", "dh" to "دھ", "bh" to "بھ", "ph" to "ف",
        "zh" to "ژ", "ng" to "ں", "aa" to "ا", "ee" to "ی",
        "oo" to "و", "ai" to "ے", "au" to "و", "ou" to "و"
    )

    private val single = mapOf(
        'a' to "ا", 'b' to "ب", 'c' to "ک", 'd' to "د", 'e' to "ے",
        'f' to "ف", 'g' to "گ", 'h' to "ہ", 'i' to "ی", 'j' to "ج",
        'k' to "ک", 'l' to "ل", 'm' to "م", 'n' to "ن", 'o' to "و",
        'p' to "پ", 'q' to "ق", 'r' to "ر", 's' to "س", 't' to "ت",
        'u' to "و", 'v' to "و", 'w' to "و", 'x' to "کس", 'y' to "ی",
        'z' to "ز"
    )

    fun load(context: Context): Map<String, String> {
        dict?.let { return it }
        val map = HashMap<String, String>()
        try {
            val text = context.assets.open("transliteration/transliteration-dict.json")
                .bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(text)
            val keys = json.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                map[k] = json.optString(k, "")
            }
        } catch (e: Exception) {
        }
        dict = map
        return map
    }

    /** Roman Urdu jumla -> Urdu script jumla. */
    fun romanToUrdu(context: Context, text: String): String {
        val d = load(context)
        val out = StringBuilder()
        val words = text.split(" ")
        for ((wi, raw) in words.withIndex()) {
            if (wi > 0) out.append(" ")
            if (raw.isEmpty()) continue
            // Aakhir ki punctuation alag karo.
            var core = raw
            var punct = ""
            while (core.isNotEmpty() && core.last() in ".,!?،؟۔") {
                punct = core.last() + punct
                core = core.dropLast(1)
            }
            val lower = core.lowercase()
            val urdu = when {
                lower.isEmpty() -> ""
                d.containsKey(lower) -> d[lower] ?: core
                keepList.contains(lower) -> core
                core.all { it.isDigit() } -> core
                else -> fallback(lower)
            }
            out.append(urdu)
            out.append(
                punct.replace(",", "،").replace("?", "؟").replace(".", "۔")
            )
        }
        return out.toString()
    }

    /** Dict me na ho to digraph fallback (taqreebi, kabhi ghalat ho sakta hai). */
    private fun fallback(word: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < word.length) {
            var matched = false
            for ((dig, ur) in digraphs) {
                if (word.startsWith(dig, i)) {
                    sb.append(ur)
                    i += dig.length
                    matched = true
                    break
                }
            }
            if (!matched) {
                sb.append(single[word[i]] ?: word[i].toString())
                i++
            }
        }
        return sb.toString()
    }

    /** Jumla Roman Urdu hai ya nahi (dict coverage se andaza). */
    fun isRomanUrdu(context: Context, text: String): Boolean {
        val d = load(context)
        val words = text.split(" ").filter { it.isNotBlank() }
        if (words.isEmpty()) return false
        var hits = 0
        for (w in words) {
            val core = w.trim().trimEnd('.', ',', '!', '?').lowercase()
            if (d.containsKey(core)) hits++
        }
        return hits * 2 >= words.size
    }

    /** Text me Urdu script hai ya nahi. */
    fun hasUrduScript(text: String): Boolean {
        for (c in text) {
            if (c in '\u0600'..'\u06FF') return true
        }
        return false
    }
}
