package com.raees.assistant

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import java.util.Calendar

/**
 * Proactive talk: Raees din me 3 dafa khud baat shuru karta hai.
 * Subah 07:00 briefing, dopahar 13:00 yaad dilae, raat 21:00 plan poochhe.
 * Notification aati hai, tap karne par Raees khul kar bolta hai.
 * Settings se band kar sakte hain (SafetyPolicy CAT_PROACTIVE).
 * Ye sirf yaad dilae hai, koi outward kaam nahi karta.
 */
object ProactiveScheduler {
    const val ACTION_PROACTIVE = "com.raees.assistant.PROACTIVE"
    private const val REQ_MORNING = 7101
    private const val REQ_NOON = 7102
    private const val REQ_NIGHT = 7103

    fun scheduleAll(context: Context) {
        if (!SafetyPolicy.isCategoryOn(context, SafetyPolicy.CAT_PROACTIVE)) return
        schedule(context, 7, 0, "Subah briefing", "Subah bakhair! Aaj ka plan dekhne ke liye kholein.", REQ_MORNING)
        schedule(context, 13, 0, "Dopahar yaad", "Dopahar ho gayi, koi kaam reh to nahi gaya?", REQ_NOON)
        schedule(context, 21, 0, "Raat plan", "Kal ka plan bana lein?", REQ_NIGHT)
    }

    fun cancelAll(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        for (req in listOf(REQ_MORNING, REQ_NOON, REQ_NIGHT)) {
            val intent = Intent(context, ProactiveReceiver::class.java).setAction(ACTION_PROACTIVE)
            val pending = PendingIntent.getBroadcast(
                context, req, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            am.cancel(pending)
        }
    }

    private fun schedule(context: Context, hour: Int, minute: Int, title: String, text: String, req: Int) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        val intent = Intent(context, ProactiveReceiver::class.java).setAction(ACTION_PROACTIVE)
            .putExtra("title", title)
            .putExtra("text", text)
        val pending = PendingIntent.getBroadcast(
            context, req, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val canExact = android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S ||
            am.canScheduleExactAlarms()
        if (canExact) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pending)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pending)
        }
    }
}

class ProactiveReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!SafetyPolicy.isCategoryOn(context, SafetyPolicy.CAT_PROACTIVE)) return
        val title = intent.getStringExtra("title") ?: "Raees"
        val text = intent.getStringExtra("text") ?: "Main yahan hun."
        val channelId = "raees_proactive"
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            channelId, "Raees Proactive", NotificationManager.IMPORTANCE_DEFAULT
        )
        manager.createNotificationChannel(channel)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            putExtra("auto_listen", true)
            putExtra("proactive_text", text)
        }
        val pending = PendingIntent.getActivity(
            context, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, channelId)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_raees)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        manager.notify((System.currentTimeMillis() % 10000).toInt(), notification)
        ProactiveScheduler.scheduleAll(context)
    }
}
