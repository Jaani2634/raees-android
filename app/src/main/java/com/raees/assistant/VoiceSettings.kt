package com.raees.assistant

import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import java.util.Locale

/**
 * Raees v7 voice picker: speech language + male/female voice.
 *
 * Phone ke TTS engine ki voices me se language aur gender ke hisab se
 * behtareen voice chunta hai. Gender ka andaza voice ke naam se lagta hai
 * (female/male ya "f"/"m" markers), jo Android TTS voices me aam hai.
 * Koi matching voice na mile to language wali pehli voice, warna default.
 * Ye sirf picker hai, koi voice download ya khareedari nahi hoti.
 */
object VoiceSettings {

    fun pickVoice(tts: TextToSpeech, localeTag: String, gender: String): Voice? {
        val voices = try {
            tts.voices ?: return null
        } catch (e: Exception) {
            return null
        }
        val locale = Locale.forLanguageTag(localeTag)
        val langVoices = voices.filter { it.locale.language == locale.language }
        if (langVoices.isEmpty()) return null
        if (gender == "auto") return langVoices.firstOrNull { !it.isNetworkConnectionRequired }
            ?: langVoices.first()
        val wantFemale = gender == "female"
        val byGender = langVoices.filter { voice ->
            val n = voice.name.lowercase()
            if (wantFemale) {
                "female" in n || "fema" in n || n.contains(" woman") || n.endsWith(" f")
            } else {
                "male" in n || n.contains(" man") || n.endsWith(" m")
            }
        }
        val offline = { list: List<Voice> ->
            list.firstOrNull { !it.isNetworkConnectionRequired } ?: list.firstOrNull()
        }
        return offline(byGender) ?: offline(langVoices)
    }

    fun applyTo(tts: TextToSpeech, localeTag: String, gender: String): Boolean {
        val locale = Locale.forLanguageTag(localeTag)
        val result = tts.setLanguage(locale)
        if (result == TextToSpeech.LANG_MISSING_DATA ||
            result == TextToSpeech.LANG_NOT_SUPPORTED
        ) {
            return false
        }
        val voice = pickVoice(tts, localeTag, gender)
        if (voice != null) {
            tts.voice = voice
        }
        return true
    }
}
