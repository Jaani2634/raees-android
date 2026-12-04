package com.raees.assistant

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat

/**
 * Workers aur background kaam se chhoti notification dikhane ka aik
 * tareeqa. Notification permission na ho to notification chup chap
 * nahi dikhti, crash bhi nahi hota.
 */
object NotificationHelper {

    private const val CHANNEL_ID = "raees_status"
    private const val CHANNEL_NAME = "Raees status"

    fun show(context: Context, title: String, text: String) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_LOW
                )
                nm.createNotificationChannel(channel)
            }
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_raees_notif)
                .setContentTitle(title)
                .setContentText(text)
                .setAutoCancel(true)
                .build()
            nm.notify((System.currentTimeMillis() % 100000).toInt(), notification)
        } catch (e: Exception) {
        }
    }

    /**
     * v0.1.7 fix round 5: badge test ke liye fixed id wali notification.
     * Sirf BadgeTestActivity (debug-only) is ko bulata hai. Fixed id 9001
     * taake test ke baad cancelBadgeTest se hata sako. Channel wahi
     * raees_status hai, is liye listener is notification ko Raees ke
     * apne package (com.raees.assistant) ki notification ke tor par
     * dekhta hai aur badge chain (listener, store, grid) poori chalti hai.
     */
    fun showBadgeTest(context: Context) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_LOW
                )
                nm.createNotificationChannel(channel)
            }
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_raees_notif)
                .setContentTitle("Badge test")
                .setContentText("Raees badge check")
                .setAutoCancel(true)
                .build()
            nm.notify(9001, notification)
        } catch (e: Exception) {
        }
    }

    /** Badge test notification hatao (test ke baad safai). */
    fun cancelBadgeTest(context: Context) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(9001)
        } catch (e: Exception) {
        }
    }

    /**
     * Organize suggestion: din me aik dafa notification, tap karne par
     * MainActivity khul kar dialog dikhata hai. Fixed id 8101, taake
     * dobara aaye to purani replace ho, pile up na ho.
     */
    fun showOrganize(context: Context, title: String, text: String) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_LOW
                )
                nm.createNotificationChannel(channel)
            }
            val openIntent = Intent(context, MainActivity::class.java).apply {
                putExtra("show_organize", true)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val pending = PendingIntent.getActivity(
                context, 8101, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_raees_notif)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()
            nm.notify(8101, notification)
        } catch (e: Exception) {
        }
    }
}
