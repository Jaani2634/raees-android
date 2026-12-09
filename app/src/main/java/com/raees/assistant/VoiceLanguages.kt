package com.raees.assistant

import android.content.Context

/**
 * Languages: online aur offline alag alag hain, aur ye farq saaf hai.
 *
 * ONLINE: Google STT + Gemini 100 se zyada languages samajhte hain.
 * Neeche wali list me wo languages hain jo app me choose ki ja sakti
 * hain: Urdu, English, Punjabi, Hindi, Arabic aur baaki. Online ho to
 * user jo language choose kare, Raees us me sune aur usi me jawab de.
 * Google STT ki poori list 100+ locales ki hai, Gemini bhi 100+
 * languages samajhta hai.
 *
 * OFFLINE: sirf wo languages jinn ka Vosk model download ho. Ek waqt
 * me ek model rehta hai, language badlo to purana model delete ho kar
 * naya download hota hai. Model names aur sizes alphacephei.com ke
 * official models page se verify kiye gaye hain.
 *
 * IMPORTANT: Urdu, Punjabi aur Saraiki ka Vosk offline model MAUJOOD
 * NAHI HAI (official list + web search se verify). Is liye:
 * - English: asal Vosk model chalta hai.
 * - Urdu/Punjabi: Farsi chhota model fallback hai (Perso-Arabic script,
 *   kareebi awazein). Roman Urdu/Punjabi commands English model ke
 *   keyword se bhi pehchane jate hain.
 * - Saraiki: apna dedicated offline STT/TTS model kahin nahi milta, is
 *   liye Saraiki ke liye Urdu model fallback hoga, aur Urdu ka model
 *   na hone ki wajah se asal me Farsi model chalega. Saraiki Urdu aur
 *   Punjabi ke bohat kareeb hai, is se zyada baat samajh aa jayegi,
 *   lekin 100% nahi.
 * TTS ke liye Android TextToSpeech ki Urdu/Punjabi/English voices
 * hain, Saraiki ke liye Urdu voice fallback hai.
 */
object VoiceLanguages {

    data class OnlineLanguage(
        val tag: String,
        val displayName: String,
        val sttLocale: String,
        val ttsLocaleTag: String
    )

    val ONLINE_LANGUAGES = listOf(
        OnlineLanguage("ur", "Urdu", "ur-PK", "ur-PK"),
        OnlineLanguage("en", "English", "en-US", "en-US"),
        OnlineLanguage("pa", "Punjabi", "pa-Guru-IN", "pa-IN"),
        OnlineLanguage("skr", "Saraiki", "ur-PK", "ur-PK"),
        OnlineLanguage("hi", "Hindi", "hi-IN", "hi-IN"),
        OnlineLanguage("ar", "Arabic", "ar-SA", "ar-SA"),
        OnlineLanguage("fa", "Farsi", "fa-IR", "fa-IR"),
        OnlineLanguage("bn", "Bengali", "bn-IN", "bn-IN"),
        OnlineLanguage("es", "Spanish", "es-ES", "es-ES"),
        OnlineLanguage("pt", "Portuguese", "pt-BR", "pt-BR"),
        OnlineLanguage("fr", "French", "fr-FR", "fr-FR"),
        OnlineLanguage("de", "German", "de-DE", "de-DE"),
        OnlineLanguage("tr", "Turkish", "tr-TR", "tr-TR")
    )

    data class OfflineModel(
        val code: String,
        val displayName: String,
        val zipName: String,
        val sizeMb: Int,
        val url: String,
        /** true ho to ye asal model nahi, kareebi language ka fallback hai. */
        val fallback: Boolean = false,
        val fallbackNote: String = ""
    )

    private const val VOSK_BASE = "https://alphacephei.com/vosk/models/"

    /**
     * Offline models. Sach ye hai (official Vosk list + web search se verify):
     * - English ka chhota Vosk model maujood hai.
     * - Urdu, Punjabi aur Saraiki ka koi Vosk model MAUJOOD NAHI HAI.
     *   Urdu/Punjabi ke ASR models sirf Whisper/wav2vec2 format me milte
     *   hain, jo vosk-android par nahi chalte.
     * - Is liye Urdu, Punjabi aur Saraiki ke liye Farsi chhota model
     *   fallback hai: Farsi bhi Perso-Arabic script hai aur Urdu/Punjabi/
     *   Saraiki ke bohat kareeb hai, is se zyada baat samajh aa jayegi,
     *   lekin 100% nahi. Ye fallback saaf likha hai, chhupaya nahi.
     * - Saraiki ka apna dedicated offline STT/TTS model kahin nahi
     *   milta, is liye Saraiki ke liye Urdu fallback hoga, aur Urdu ka
     *   model na hone ki wajah se asal me Farsi model chalega.
     */
    val OFFLINE_MODELS = listOf(
        OfflineModel("en", "English", "vosk-model-small-en-us-0.15", 40, VOSK_BASE + "vosk-model-small-en-us-0.15.zip"),
        OfflineModel(
            "ur", "Urdu (Farsi model fallback)", "vosk-model-small-fa-0.42", 53,
            VOSK_BASE + "vosk-model-small-fa-0.42.zip",
            fallback = true,
            fallbackNote = "Urdu ka Vosk model nahi milta, Farsi model fallback hai"
        ),
        OfflineModel(
            "pa", "Punjabi (Farsi model fallback)", "vosk-model-small-fa-0.42", 53,
            VOSK_BASE + "vosk-model-small-fa-0.42.zip",
            fallback = true,
            fallbackNote = "Punjabi ka Vosk model nahi milta, Farsi model fallback hai"
        ),
        OfflineModel(
            "skr", "Saraiki (Urdu fallback)", "vosk-model-small-fa-0.42", 53,
            VOSK_BASE + "vosk-model-small-fa-0.42.zip",
            fallback = true,
            fallbackNote = "Saraiki ka apna model kahin nahi milta, Urdu fallback hai, aur Urdu ka model na hone se Farsi model chalega"
        ),
        OfflineModel("hi", "Hindi", "vosk-model-small-hi-0.22", 42, VOSK_BASE + "vosk-model-small-hi-0.22.zip"),
        OfflineModel("es", "Spanish", "vosk-model-small-es-0.42", 39, VOSK_BASE + "vosk-model-small-es-0.42.zip"),
        OfflineModel("pt", "Portuguese", "vosk-model-small-pt-0.3", 31, VOSK_BASE + "vosk-model-small-pt-0.3.zip"),
        OfflineModel("fr", "French", "vosk-model-small-fr-0.22", 41, VOSK_BASE + "vosk-model-small-fr-0.22.zip"),
        OfflineModel("de", "German", "vosk-model-small-de-0.15", 45, VOSK_BASE + "vosk-model-small-de-0.15.zip"),
        OfflineModel("tr", "Turkish", "vosk-model-small-tr-0.3", 35, VOSK_BASE + "vosk-model-small-tr-0.3.zip"),
        OfflineModel("fa", "Farsi", "vosk-model-small-fa-0.42", 53, VOSK_BASE + "vosk-model-small-fa-0.42.zip"),
        OfflineModel("ar", "Arabic", "vosk-model-ar-mgb2-0.4", 318, VOSK_BASE + "vosk-model-ar-mgb2-0.4.zip")
    )

    /** Offline languages jo maujood NAHI hain: Urdu aur Punjabi. */
    val OFFLINE_UNAVAILABLE = listOf("ur" to "Urdu", "pa" to "Punjabi")

    private const val PREFS = "raees_voice_lang"
    private const val KEY_ONLINE = "online_lang"
    private const val KEY_OFFLINE = "offline_lang"

    /**
     * Smart Router / settings backend (v0.2.0): model aur language ka
     * faisla ab backend mein auto hota hai, frontend settings se
     * model/language select hata diya gaya hai. Aik hi source hai:
     * onboarding mein chuni gayi speech language (SettingsStore).
     * - Online language: speech lang se milti hai (ur -> Urdu, en ->
     *   English, pa -> Punjabi, skr -> Saraiki, waghera).
     * - Offline Vosk model: speech lang ka model — lekin Urdu /
     *   Punjabi / Saraiki ke liye auto English bundled model hai, Farsi
     *   fallback nahi. Wajah: APK mein bundled Vosk sirf en-us hai;
     *   Farsi auto karne se fresh install par Vosk bilkul na chalta
     *   (fa model download karna parta). English model se Roman Urdu
     *   commands keyword se chalte hain, aur poori baat online Whisper
     *   se sunni jati hai. Farsi model OFFLINE_MODELS mein ab bhi hai,
     *   sirf auto nahi chuna jata.
     * Purani saved choice (agar kabhi set hui ho) wese hi rehti hai,
     * taake pehle se chalta hua phone na toote; sirf nayi install /
     * kabhi na chuni gayi setting par auto faisla lagta hai.
     * setOnlineLanguage/setOfflineModel sirf compat ke liye hain
     * (VoskHelper.switchOfflineLanguage ab bhi setOfflineModel use
     * karta hai); UI se in ko koi nahi bulata.
     */
    fun autoOnlineTagForSpeechLang(tag: String): String {
        return if (ONLINE_LANGUAGES.any { it.tag == tag }) tag else "ur"
    }

    fun autoOfflineCodeForSpeechLang(tag: String): String {
        return when (tag) {
            "hi", "es", "pt", "fr", "de", "tr", "fa", "ar" -> tag
            // ur/pa/skr/bn/baqi: bundled en-us model (dekho upar).
            else -> "en"
        }
    }

    fun getOnlineLanguage(context: Context): OnlineLanguage {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_ONLINE, null)
        val tag = saved ?: autoOnlineTagForSpeechLang(
            try {
                SettingsStore.getSpeechLang(context)
            } catch (e: Exception) {
                "ur"
            }
        )
        return ONLINE_LANGUAGES.firstOrNull { it.tag == tag } ?: ONLINE_LANGUAGES[0]
    }

    fun setOnlineLanguage(context: Context, tag: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_ONLINE, tag).apply()
    }

    fun getOfflineModel(context: Context): OfflineModel {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_OFFLINE, null)
        val code = saved ?: autoOfflineCodeForSpeechLang(
            try {
                SettingsStore.getSpeechLang(context)
            } catch (e: Exception) {
                "ur"
            }
        )
        return OFFLINE_MODELS.firstOrNull { it.code == code } ?: OFFLINE_MODELS[0]
    }

    fun setOfflineModel(context: Context, code: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_OFFLINE, code).apply()
    }
}
