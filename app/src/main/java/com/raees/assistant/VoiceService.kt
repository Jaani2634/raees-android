package com.raees.assistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat

/**
 * Hamesha sunne wali foreground service.
 *
 * Sach: wake word "Raees" sirf tab sunta hai jab offline Vosk model
 * download ho chuka ho. Bina model ke service sirf notification dikhati
 * hai aur kuch nahi sunti, aur app ye saaf batata hai. Battery bachane
 * ke liye keyword spotting chhote model par chalti hai.
 */
class VoiceService : Service() {

    companion object {
        const val ACTION_WAKE_WORD = "com.raees.assistant.WAKE_WORD"
        const val CHANNEL_ID = "raees_voice"
        const val NOTIFICATION_ID = 1001
    }

    private var wakeWord: WakeWordManager? = null
    private var spotting = false

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val openIntent = Intent(this, MainActivity::class.java)
        val pending = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.voice_service_name))
            .setContentText(getString(R.string.voice_service_text))
            .setSmallIcon(R.drawable.ic_raees_notif)
            .setContentIntent(pending)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .build()
        startForeground(NOTIFICATION_ID, notification)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = WakeWordManager(this)
        if (!manager.canListen()) {
            // Bina model ke hamesha sunna mumkin nahi, service khud band hoti hai.
            stopSelf()
            return START_NOT_STICKY
        }
        wakeWord = manager
        startSpotting()
        return START_STICKY
    }

    private fun startSpotting() {
        if (spotting) return
        spotting = true
        // Wake word ka intezar: HUD STANDBY par hai.
        HudStateBus.publish(HudState.STANDBY)
        wakeWord?.start {
            sendBroadcast(Intent(ACTION_WAKE_WORD))
            val open = Intent(this@VoiceService, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra("auto_listen", true)
            }
            startActivity(open)
            stopSpotting()
            stopSelf()
        }
    }

    private fun stopSpotting() {
        spotting = false
        wakeWord?.stop()
        wakeWord = null
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.voice_service_name),
            NotificationManager.IMPORTANCE_LOW
        )
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    override fun onDestroy() {
        stopSpotting()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
