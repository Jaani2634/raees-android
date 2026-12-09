package com.raees.assistant

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat

/**
 * Workers aur background kaam se chhoti notification dikhane ka aik
 * tareeqa. Notification permission na ho to notification chup chap
 * nahi dikhti, crash bhi nahi hota.
 */
object NotificationHelper {

    // v0.1.7 fix round 6: badge test ki log lines isi tag se aati hain
    // (BadgeTestActivity bhi yehi tag use karti hai).
    private const val TAG = "RaeesBadgeTest"

    private const val CHANNEL_ID = "raees_status"
    private const val CHANNEL_NAME = "Raees status"

    /**
     * Silent notification fix (9 Dec 2026, real-phone bug): "Raat plan"
     * notification bina awaz ke aayi thi. Wajah: routine notifications
     * IMPORTANCE_DEFAULT channel par bina explicit sound/vibration ke
     * post hoti thin, aur aik dafa bana hua channel ki importance
     * code se badli nahi ja sakti (Android quirk) — purana channel
     * phone par wesa hi rehta hai. Is liye naya versioned channel:
     * IMPORTANCE_HIGH + default sound + vibration + DND bypass.
     * Purane silent channels ("raees_routines", "raees_proactive")
     * delete kar diye jate hain taake un ki frozen setting khatam ho.
     * "raees_status" (LOW) ko nahi chhera — wo status-type
     * notifications (sleep timer, remote command) ke liye hai.
     */
    const val ALERT_CHANNEL_ID = "raees_alerts_v2"
    private const val ALERT_CHANNEL_NAME = "Raees alerts"
    private val ALERT_VIBRATION = longArrayOf(0, 250, 250, 250)

    fun ensureAlertChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            // Purane silent channels hatao — un ki importance frozen hai.
            try { nm.deleteNotificationChannel("raees_routines") } catch (e: Exception) { }
            try { nm.deleteNotificationChannel("raees_proactive") } catch (e: Exception) { }
            val sound: Uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val channel = NotificationChannel(
                ALERT_CHANNEL_ID, ALERT_CHANNEL_NAME, NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Raees routine aur proactive alerts — awaz aur vibration ke sath"
                setSound(sound, null)
                enableVibration(true)
                vibrationPattern = ALERT_VIBRATION
                // Raat 23:00 wala DND (ACTION_NIGHT_SILENT) agar subah
                // 09:00 wake alarm miss ho to din bhar on reh sakta hai;
                // alerts us se bhi guzar kar bajain. DND access na ho to
                // ye setting ignore hoti hai, crash nahi hota.
                try { setBypassDnd(true) } catch (e: Exception) { }
            }
            nm.createNotificationChannel(channel)
            Log.d(TAG, "ensureAlertChannel: id=" + ALERT_CHANNEL_ID)
        } catch (e: Exception) {
            Log.e(TAG, "ensureAlertChannel failed", e)
        }
    }

    /**
     * Routine/proactive alerts: awaz + vibration + high priority wali
     * notification. Tap karne par MainActivity khulti hai (ya diya hua
     * openIntent — proactive wala auto_listen ke sath).
     */
    fun showAlert(context: Context, title: String, text: String, id: Int, openIntent: Intent? = null) {
        try {
            ensureAlertChannel(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val target = openIntent ?: Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val pending = PendingIntent.getActivity(
                context, id, target,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val sound: Uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val notification = NotificationCompat.Builder(context, ALERT_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_raees_notif)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(pending)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setSound(sound)
                .setVibrate(ALERT_VIBRATION)
                .build()
            nm.notify(id, notification)
            Log.d(TAG, "showAlert: posted id=" + id + " title=" + title)
        } catch (e: Exception) {
            Log.e(TAG, "showAlert failed", e)
        }
    }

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
        // v0.1.7 fix round 6: log lines taake Run #56 wali gumshudgi
        // (activity start hui, record dumpsys mein nahi mila) tay ho
        // sake: activity chali ya nahi, permission on hai ya nahi,
        // channel ki importance kya hai, notify hua ya exception aayi.
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            Log.d(TAG, "showBadgeTest: start, notificationsEnabled=" + nm.areNotificationsEnabled())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_LOW
                )
                nm.createNotificationChannel(channel)
                Log.d(TAG, "showBadgeTest: channel=" + CHANNEL_ID + ", importance=" + nm.getNotificationChannel(CHANNEL_ID)?.importance)
            }
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_raees_notif)
                .setContentTitle("Badge test")
                .setContentText("Raees badge check")
                .setAutoCancel(true)
                .build()
            Log.d(TAG, "showBadgeTest: calling nm.notify(9001)")
            nm.notify(9001, notification)
            Log.d(TAG, "showBadgeTest: nm.notify(9001) done")
        } catch (e: Exception) {
            Log.e(TAG, "showBadgeTest failed", e)
        }
    }

    /** Badge test notification hatao (test ke baad safai). */
    fun cancelBadgeTest(context: Context) {
        Log.d(TAG, "cancelBadgeTest: start")
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(9001)
            Log.d(TAG, "cancelBadgeTest: nm.cancel(9001) done")
        } catch (e: Exception) {
            Log.e(TAG, "cancelBadgeTest failed", e)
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
