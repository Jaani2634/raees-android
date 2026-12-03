package com.raees.assistant

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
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
        val channelId = "raees_battery"
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            channelId, "Raees Battery", NotificationManager.IMPORTANCE_DEFAULT
        )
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
            .build()
        manager.notify(7301, notification)
    }
}
