package com.raees.assistant

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * Phone restart par hamesha sunne wali service dobara shuru karta hai,
 * sirf tab jab user ne "Hamesha suno" on kiya ho aur offline model ho.
 *
 * Android 12+ background restriction: background se foreground service
 * shuru karna mana ho sakta hai. Agar system mana kare to receiver
 * notification dikhata hai, user tap karke sunna shuru karta hai.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (!TokenStore.isAlwaysListen(context)) return
        // Fix round 6: x86_64 par Vosk native load SIGILL se process
        // maarta hai, is liye wahan hamesha sunne wali service boot par
        // shuru hi na ho (VoiceService khud bhi canListen se rukta hai).
        if (!VoskHelper(context).isVoskUsable()) return
        val serviceIntent = Intent(context, VoiceService::class.java)
        try {
            ContextCompat.startForegroundService(context, serviceIntent)
        } catch (e: Exception) {
            // Android 12+ ne background start rok diya: user ko notification do.
            showTapToStartNotification(context)
        }
    }

    private fun showTapToStartNotification(context: Context) {
        try {
            val channel = NotificationChannel(
                "raees_boot",
                "Raees",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
            val openIntent = Intent(context, MainActivity::class.java)
            val pending = PendingIntent.getActivity(
                context, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, "raees_boot")
                .setContentTitle("Raees")
                .setContentText("Sunna shuru karne ke liye tap karein")
                .setSmallIcon(R.drawable.ic_raees_notif)
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()
            manager.notify(1002, notification)
        } catch (e: Exception) {
            // Notification permission nahi hai to kuch nahi kar sakte.
        }
    }
}
