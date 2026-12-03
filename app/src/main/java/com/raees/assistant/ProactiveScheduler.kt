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
 * Proactive talk: Raees din me AIK dafa khud baat shuru karta hai.
 * Sirf dopahar 13:00 yaad dilae. Subah 07:00 briefing aur raat 21:00
 * plan RoutineScheduler ke hain, yahan dobara nahi hain.
 *
 * v0.1.6 fix: pehle yahan bhi 07:00 aur 21:00 thay, is liye roz subah
 * aur raat ko DO "Subah briefing" aur DO "Raat plan" notifications
 * aati thi, aur har notification ka id random tha, is liye purani
 * notifications shade me pile up ho jati thi (3 dafa "Raat plan").
 * Ab aik scheduler, aik waqt, aik fixed id: kabhi duplicate nahi.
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
        // Purane version ke 07:00/21:00 alarms bhi cancel karo, warna wo
        // dobara kabhi nahi rukenge (un ka PendingIntent ab bhi zinda hai).
        cancelAll(context)
        schedule(context, 13, 0, "Dopahar yaad", "Dopahar ho gayi, koi kaam reh to nahi gaya?", REQ_NOON)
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
            .putExtra("req", req)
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
            .setSmallIcon(R.drawable.ic_raees_notif)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        // Fixed id: aik hi reminder ho to purani notification replace hoti
        // hai, shade me kabhi pile up nahi hota (pehle random id tha).
        val notifyId = intent.getIntExtra("req", 7102)
        manager.notify(notifyId, notification)
        ProactiveScheduler.scheduleAll(context)
    }
}
