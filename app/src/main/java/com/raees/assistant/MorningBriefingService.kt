package com.raees.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import java.text.SimpleDateFormat
import java.util.Date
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
    }

    private var tts: TextToSpeech? = null

    override fun onCreate() {
        super.onCreate()
        val channel = NotificationChannel(
            CHANNEL_ID, "Raees Briefing", NotificationManager.IMPORTANCE_LOW
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Subah briefing")
            .setContentText("Raees briefing bol raha hai")
            .setSmallIcon(R.drawable.ic_raees_notif)
            .setOngoing(true)
            .build()
        startForeground(NOTIFICATION_ID, notification)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val date = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date())
        val briefing = "Subah bakhair! Aaj $date hai. Raees tayyar hai. " +
            "Aaj ka idea: ${IdeaEngine.todayIdeaText(this)}"
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                // Wahi voice picker jo MainActivity use karta hai: behtareen
                // quality wali Urdu voice, warna default. Pehle seedha
                // setLanguage hota tha, is liye briefing robotic lagti thi.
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
                        stopSelf()
                    }

                    override fun onError(utteranceId: String?) {
                        stopSelf()
                    }
                })
                tts?.speak(briefing, TextToSpeech.QUEUE_FLUSH, null, "briefing")
            } else {
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
