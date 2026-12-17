package com.raees.assistant

import android.content.Context

/**
 * Raees v7 settings store.
 *
 * UI language hamesha English hai (default). Speech aur talk ki language
 * alag hai: user jo choose kare (Urdu, English, Spanish, Punjabi, Saraiki
 * ya koi aur), Raees usi me sune aur usi me jawab de.
 *
 * Assistant ka naam badla ja sakta hai (default "Raees"). Byline
 * (default "By Junaid Nazeer") CONFIG hai: user is waqt is ko change nahi
 * kar sakta, sirf future update (server /api/branding ya naya APK) se
 * change hogi. Branding.kt dekho.
 */
object SettingsStore {
    private const val PREFS = "raees_settings_v7"
    private const val KEY_ONBOARDED = "onboarded"
    private const val KEY_SPEECH_LANG = "speech_lang"
    private const val KEY_VOICE_GENDER = "voice_gender"
    private const val KEY_ASSISTANT_NAME = "assistant_name"
    private const val KEY_BRANDING_BYLINE = "branding_byline"
    private const val KEY_CAR_MODE = "car_mode"
    private const val KEY_LITE_MODE = "lite_mode"
    private const val KEY_CALL_AGENT_LIVE = "call_agent_live"
    private const val KEY_HA_URL = "ha_url"
    private const val KEY_HA_TOKEN = "ha_token"
    private const val KEY_ROUTINE10_PENDING = "routine10_pending"
    private const val KEY_MACRO_RECORDING_ID = "macro_recording_id"
    private const val KEY_SPEAK_ALERTS = "speak_alerts"
    private const val KEY_STT_PROVIDER = "stt_provider"
    private const val KEY_CONTINUOUS = "continuous_conversation"

    const val DEFAULT_SPEECH_LANG = "ur"
    const val DEFAULT_VOICE_GENDER = "auto"
    const val DEFAULT_ASSISTANT_NAME = "Raees"

    fun isOnboarded(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_ONBOARDED, false)

    fun setOnboarded(context: Context, done: Boolean = true) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ONBOARDED, done).apply()
    }

    fun getSpeechLang(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_SPEECH_LANG, DEFAULT_SPEECH_LANG) ?: DEFAULT_SPEECH_LANG

    fun setSpeechLang(context: Context, tag: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_SPEECH_LANG, tag).apply()
    }

    /** "male", "female" ya "auto". */
    fun getVoiceGender(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_VOICE_GENDER, DEFAULT_VOICE_GENDER) ?: DEFAULT_VOICE_GENDER

    fun setVoiceGender(context: Context, gender: String) {
        val safe = if (gender in listOf("male", "female", "auto")) gender else "auto"
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_VOICE_GENDER, safe).apply()
    }

    /**
     * Silent notification fix (9 Dec 2026, real-phone bug): routine aur
     * proactive notifications post hote hi Raees bol kar bhi bataye ya
     * nahi. Default ON hai; band karne ka option settings se hoga.
     */
    fun isSpeakAlerts(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_SPEAK_ALERTS, true)

    fun setSpeakAlerts(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_SPEAK_ALERTS, on).apply()
    }

    /**
     * Sunne wala provider (v1.0.0): "auto" (server order
     * Speechmatics, phir Deepgram, phir Groq Whisper),
     * "speechmatics", "deepgram", "groq" ya "vosk" (offline).
     * Keys server dashboard Key Manager mein hain, app mein nahi.
     */
    fun getSttProvider(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_STT_PROVIDER, "auto") ?: "auto"

    fun setSttProvider(context: Context, provider: String) {
        val safe = if (provider in listOf(
                "auto", "speechmatics", "deepgram", "groq", "vosk"
            )
        ) provider else "auto"
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_STT_PROVIDER, safe).apply()
    }

    /**
     * Continuous conversation (touchless): jawab ke baad Raees
     * khud dobara sunta hai, bina mic dabaye. Default OFF hai
     * (battery aur ghalat sunne se bachne ke liye); settings se
     * on hota hai. "Bas" ya "ruk jao" bolne par ruk jata hai.
     */
    fun isContinuousConversation(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_CONTINUOUS, false)

    fun setContinuousConversation(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_CONTINUOUS, on).apply()
    }

    fun getAssistantName(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ASSISTANT_NAME, DEFAULT_ASSISTANT_NAME) ?: DEFAULT_ASSISTANT_NAME

    /**
     * Sirf assistant ka naam badalta hai. Naam me "Junaid" nahi aa sakta,
     * kyunke byline me pehle se Junaid hai. Ghalat naam ho to false wapas.
     */
    fun setAssistantName(context: Context, name: String): Boolean {
        val clean = name.trim()
        if (clean.isEmpty() || clean.length > 20) return false
        if (!clean.matches(Regex("^[A-Za-z][A-Za-z ]*$"))) return false
        if ("junaid" in clean.lowercase()) return false
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_ASSISTANT_NAME, clean).apply()
        return true
    }

    /** Car mode: bara text, sirf voice, koi typing nahi, chhote jawab. */
    fun isCarMode(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_CAR_MODE, false)

    fun setCarMode(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_CAR_MODE, on).apply()
    }

    /**
     * Lite mode: waveform, particles aur frequent polling band.
     * Smart Router (v0.2.0): is ka manual switch settings dialog se
     * hata diya gaya hai — brain Lite/Full ab SmartRouter.useFullBrain()
     * se auto hai. Ye getter/setter sirf purani compat (CarMode) ke
     * liye rakhe hain, UI se in ko koi nahi bulata.
     */
    fun isLiteMode(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_LITE_MODE, false)

    fun setLiteMode(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_LITE_MODE, on).apply()
    }

    /** Step 9 (v0.1.9): Call Agent live. Default OFF hai — user khud
     * on kare (MainActivity settings menu ya test hook). ON ho to
     * allowlist wali incoming call par CallAgentLive overlay dikhata
     * hai aur agent khud jawab deta hai; OFF ho to kuch nahi hota. */
    fun isCallAgentLive(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_CALL_AGENT_LIVE, false)

    fun setCallAgentLive(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_CALL_AGENT_LIVE, on).apply()
    }

    /** Step 10 (v0.1.9): Home Assistant server ka URL (khaali ho to
     * smart home connect nahi hai). Token alag rakha jata hai. */
    fun getHaUrl(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_HA_URL, "") ?: ""

    fun setHaUrl(context: Context, url: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_HA_URL, url.trim()).apply()
    }

    /** Step 10 (v0.1.9): Home Assistant long-lived access token. */
    fun getHaToken(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_HA_TOKEN, "") ?: ""

    fun setHaToken(context: Context, token: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_HA_TOKEN, token.trim()).apply()
    }

    /** Step 10 (v0.1.9): Routine Level 3 ki pending approvals, JSON
     * list (RoutineLevel3.PendingAction). */
    fun getRoutine10Pending(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ROUTINE10_PENDING, "") ?: ""

    fun setRoutine10Pending(context: Context, json: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_ROUTINE10_PENDING, json).apply()
    }

    /** Step 10 (v0.1.9): abhi record hoti macro ki id, na ho to -1. */
    fun getMacroRecordingId(context: Context): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong(KEY_MACRO_RECORDING_ID, -1L)

    fun setMacroRecordingId(context: Context, id: Long) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putLong(KEY_MACRO_RECORDING_ID, id).apply()
    }

    /** Byline config hai. Sirf server sync ya future update se badalta hai, UI se nahi. */
    fun getBrandingByline(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_BRANDING_BYLINE, Branding.DEFAULT_BYLINE) ?: Branding.DEFAULT_BYLINE

    fun setBrandingByline(context: Context, byline: String) {
        val clean = byline.trim()
        if (clean.isEmpty() || clean.length > 40) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_BRANDING_BYLINE, clean).apply()
    }
}
