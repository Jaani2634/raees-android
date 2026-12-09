package com.raees.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import java.util.Locale

/**
 * Subah briefing bolne wali service. Alarm ke waqt shuru hoti hai,
 * briefing bolti hai, phir khud band ho jati hai. Foreground service
 * hai, taake Android 12+ par background me bol sake.
 */
class MorningBriefingService : Service() {

    companion object {
        const val CHANNEL_ID = "raees_briefing"
        const val NOTIFICATION_ID = 7401
        // Silent notification fix (9 Dec 2026): routine/proactive
        // notification post hote hi Raees bol kar bhi bataye — is
        // service ko speak_text de kar shuru karo, briefing build nahi hogi.
        const val EXTRA_SPEAK_TEXT = "speak_text"
        const val EXTRA_SPEAK_TITLE = "speak_title"
    }

    private var tts: TextToSpeech? = null

    // Aik awaaz: do onStartCommand calls (alert + briefing) aik sath
    // aayein to pehle wale ki onDone/stopSelf doosre ka bolna na roke.
    // Har naya speak seq badhata hai; sirf taaza wala service band kare.
    private var speakSeq = 0

    private fun foregroundNotification(title: String, text: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_raees_notif)
            .setOngoing(true)
            .build()
    }

    override fun onCreate() {
        super.onCreate()
        val channel = NotificationChannel(
            CHANNEL_ID, "Raees Briefing", NotificationManager.IMPORTANCE_LOW
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        startForeground(
            NOTIFICATION_ID,
            foregroundNotification("Subah briefing", "Raees briefing bol raha hai")
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Silent notification fix: agar speak_text mila to sirf wo bolo,
        // briefing build mat karo (routine/proactive alerts ke liye).
        val speakText = intent?.getStringExtra(EXTRA_SPEAK_TEXT)
        if (!speakText.isNullOrBlank()) {
            val speakTitle = intent.getStringExtra(EXTRA_SPEAK_TITLE) ?: "Raees"
            startForeground(NOTIFICATION_ID, foregroundNotification(speakTitle, speakText))
            speakAlertText(speakText)
            return START_NOT_STICKY
        }
        // Step 5 (v0.1.8): briefing BriefingBuilder se banti hai (mosam,
        // khabar, routine, to-do, calendar, idea). Build background
        // thread par hota hai, is liye bolna main thread par post karo.
        BriefingBuilder.build(this, true) { briefing ->
            Handler(Looper.getMainLooper()).post { speakBriefing(briefing.text) }
        }
        return START_NOT_STICKY
    }

    /**
     * Silent notification fix: alert ka text bolna. Pehle Piper Fasih
     * (offline, locked voice); Piper fail ho to system TTS fallback
     * (speakBriefing). Roman Urdu ko pehle Urdu script me badlo,
     * warna Piper English phonemes me parhega.
     */
    private fun speakAlertText(text: String) {
        val mySeq = ++speakSeq
        val voice = PiperTtsEngine.getVoiceChoice(this)
        if (voice == PiperTtsEngine.VOICE_SYSTEM) {
            Handler(Looper.getMainLooper()).post {
                if (mySeq == speakSeq) speakBriefing(text)
            }
            return
        }
        val urduText = if (Transliteration.hasUrduScript(text)) {
            text
        } else {
            Transliteration.romanToUrdu(this, text)
        }
        PiperTtsEngine.speak(
            this, urduText, voice,
            onAmplitude = {},
            onStart = {},
            onDone = { if (mySeq == speakSeq) stopSelf() },
            onError = {
                // Piper fail: system TTS fallback (main thread par).
                // Purana alert ho to fallback mat chalao, warna do awazein.
                Handler(Looper.getMainLooper()).post {
                    if (mySeq == speakSeq) speakBriefing(text)
                }
            }
        )
    }

    /**
     * Realtime Phase 1 (audit P2 #15): briefing ab system TTS se
     * nahi, Piper offline engine se bolti hai, taake awaz baaki
     * app jesi ho. Briefing Roman Urdu mein banti hai, Piper ko
     * Urdu script chahiye, is liye pehle transliterate karo
     * (MainActivity.speakWithEmotion wala rasta). Piper na chale
     * to purana system TTS fallback hai, briefing kabhi khamosh
     * nahi rehti. Bolna khatam ho ya ghalti ho to service khud
     * band ho jati hai.
     */
    private fun speakBriefing(briefing: String) {
        val mySeq = ++speakSeq
        // User ne khud system voice chuni ho to usi ki izzat karo.
        if (PiperTtsEngine.getVoiceChoice(this) == PiperTtsEngine.VOICE_SYSTEM) {
            speakSystemFallback(briefing)
            return
        }
        val urduText = if (Transliteration.hasUrduScript(briefing)) {
            briefing
        } else {
            Transliteration.romanToUrdu(this, briefing)
        }
        val voice = if (SettingsStore.getVoiceGender(this) == "female") {
            PiperTtsEngine.VOICE_AEGIS
        } else {
            PiperTtsEngine.VOICE_FASIH
        }
        PiperTtsEngine.speak(
            this, urduText, voice,
            onAmplitude = {},
            onStart = {},
            onDone = { if (mySeq == speakSeq) stopSelf() },
            onError = { if (mySeq == speakSeq) speakSystemFallback(briefing) }
        )
    }

    /** Purana system TTS rasta, sirf Piper fail hone par. */
    private fun speakSystemFallback(briefing: String) {
        // Taaza speak ka seq: pehle wale alert ki onDone/onError is
        // fallback ko dobara na chalaye aur service band na kare.
        val mySeq = speakSeq
        // Aik awaaz lock: naya speak aaye to ye system TTS bhi band ho.
        val gen = VoiceManager.acquire("briefing-system") {
            try { tts?.stop() } catch (e: Exception) { }
        }
        tts = TextToSpeech(this) { status ->
            if (status != TextToSpeech.SUCCESS) {
                VoiceManager.release(gen)
                if (mySeq == speakSeq) stopSelf()
                return@TextToSpeech
            }
            if (!VoiceManager.isCurrent(gen)) {
                // Init karte waqt naya speak aa gaya: mat bolo.
                VoiceManager.release(gen)
                try { tts?.shutdown() } catch (e: Exception) { }
                return@TextToSpeech
            }
            val ok = VoiceSettings.applyTo(
                    tts!!, "ur-PK", SettingsStore.getVoiceGender(this)
                )
                if (!ok) {
                    val urdu = tts?.setLanguage(Locale("ur", "PK"))
                    if (urdu == TextToSpeech.LANG_MISSING_DATA || urdu == TextToSpeech.LANG_NOT_SUPPORTED) {
                        tts?.setLanguage(Locale.US)
                    }
                }
                tts?.setSpeechRate(0.95f)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        VoiceManager.release(gen)
                        if (mySeq == speakSeq) stopSelf()
                    }

                    override fun onError(utteranceId: String?) {
                        VoiceManager.release(gen)
                        if (mySeq == speakSeq) stopSelf()
                    }
                })
                tts?.speak(briefing, TextToSpeech.QUEUE_FLUSH, null, "briefing")
        }
    }

    override fun onDestroy() {
        VoiceManager.stopAll()
        PiperTtsEngine.stop()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
