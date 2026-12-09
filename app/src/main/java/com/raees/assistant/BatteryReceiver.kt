package com.raees.assistant

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.BatteryManager
import androidx.core.app.NotificationCompat

/**
 * Battery low: notification deta hai, power save khud on nahi karta.
 * Power save on karna user ke haath me hai, button se settings khulti hai.
 */
class BatteryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BATTERY_LOW) return
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        // Silent audit (9 Dec 2026): battery low aik alert hai, phir bhi
        // IMPORTANCE_DEFAULT channel par bina explicit sound/vibration
        // ke post hoti thi — kuch phone par khamosh aati thi. Aik dafa
        // bana channel ki importance code se badli nahi ja sakti, is
        // liye naya versioned channel (raees_alerts_v2 wala pattern):
        // HIGH + default sound + vibration. Purana channel delete.
        val channelId = "raees_battery_v2"
        val manager = context.getSystemService(NotificationManager::class.java)
        try { manager.deleteNotificationChannel("raees_battery") } catch (e: Exception) { }
        val sound: Uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val channel = NotificationChannel(
            channelId, "Raees Battery", NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Raees battery low alert — awaz aur vibration ke sath"
            setSound(sound, null)
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 250, 250, 250)
        }
        manager.createNotificationChannel(channel)
        val settingsIntent = Intent(android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS)
        val pending = PendingIntent.getActivity(
            context, 0, settingsIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, channelId)
            .setContentTitle("Battery low hai")
            .setContentText("Battery $level% reh gayi hai, power save on kar dun? Settings kholein.")
            .setSmallIcon(R.drawable.ic_raees_notif)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setSound(sound)
            .setVibrate(longArrayOf(0, 250, 250, 250))
            .build()
        manager.notify(7301, notification)
    }
}
