package com.raees.assistant

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.CalendarContract
import androidx.core.app.NotificationCompat
import java.util.Calendar

/**
 * Auto reminders: calendar, SMS aur baaton se khud yaad dilae.
 * - Calendar: aaj ke events se 30 minute pehle notification.
 * - SMS: naye SMS me waqt ho ("kal 5 baje") to us waqt yaad dilae.
 * - Baatein: chat me "yaad dilae" wali baat ho to us waqt yaad dilae.
 * Reminder sirf batata hai, koi outward kaam nahi karta.
 */
object ReminderEngine {

    fun scheduleCalendarReminders(context: Context) {
        if (!SafetyPolicy.isCategoryOn(context, SafetyPolicy.CAT_REMINDERS)) return
        try {
            val now = System.currentTimeMillis()
            val endOfDay = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 23)
                set(Calendar.MINUTE, 59)
            }.timeInMillis
            val cursor = context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                arrayOf(
                    CalendarContract.Events.TITLE,
                    CalendarContract.Events.DTSTART
                ),
                "${CalendarContract.Events.DTSTART} >= ? AND ${CalendarContract.Events.DTSTART} <= ?",
                arrayOf(now.toString(), endOfDay.toString()),
                "${CalendarContract.Events.DTSTART} ASC"
            )
            cursor?.use {
                val titleCol = it.getColumnIndexOrThrow(CalendarContract.Events.TITLE)
                val startCol = it.getColumnIndexOrThrow(CalendarContract.Events.DTSTART)
                while (it.moveToNext()) {
                    val title = it.getString(titleCol) ?: continue
                    val start = it.getLong(startCol)
                    scheduleReminder(context, start - 30 * 60 * 1000, "Event yaad dilae", "$title 30 minute me hai")
                }
            }
        } catch (e: Exception) {
            // Calendar permission nahi hai to kuch nahi.
        }
    }

    /** SMS ya baat se mila waqt: "kal 5 baje" jese text se reminder lagata hai. */
    fun scheduleFromText(context: Context, text: String) {
        if (!SafetyPolicy.isCategoryOn(context, SafetyPolicy.CAT_REMINDERS)) return
        val lower = text.lowercase()
        val timeMatch = Regex("(\\d{1,2})\\s*baje").find(lower) ?: return
        val hour = timeMatch.groupValues[1].toIntOrNull() ?: return
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            if (lower.contains("kal")) add(Calendar.DAY_OF_YEAR, 1)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        scheduleReminder(context, cal.timeInMillis, "Yaad dilae", text)
    }

    fun scheduleReminder(context: Context, atMillis: Long, title: String, text: String) {
        if (atMillis <= System.currentTimeMillis()) return
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ReminderReceiver::class.java)
            .putExtra("title", title)
            .putExtra("text", text)
        val pending = PendingIntent.getBroadcast(
            context, (atMillis % 100000).toInt(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val canExact = android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S ||
            am.canScheduleExactAlarms()
        if (canExact) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending)
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra("title") ?: "Yaad dilae"
        val text = intent.getStringExtra("text") ?: ""
        val channelId = "raees_reminders"
        val manager = context.getSystemService(NotificationManager::class.java)
        // Silent audit (9 Dec 2026): channel pehle se HIGH hai (theek
        // hai, id nahi badla — importance frozen HIGH hi rehti hai),
        // lekin na channel par explicit sound tha na builder par
        // sound/vibration/priority. Naye install par bhi awaz pakki
        // ho, is liye explicit sound + vibration + builder defaults.
        val sound: Uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val channel = NotificationChannel(
            channelId, "Raees Reminders", NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Raees reminders — awaz aur vibration ke sath"
            setSound(sound, null)
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 250, 250, 250)
        }
        manager.createNotificationChannel(channel)
        val openIntent = Intent(context, MainActivity::class.java)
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
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setSound(sound)
            .setVibrate(longArrayOf(0, 250, 250, 250))
            .build()
        manager.notify((System.currentTimeMillis() % 10000).toInt(), notification)
    }
}

/** Naye SMS me waqt ho to reminder lagata hai. SMS parhta hai, bhejta nahi. */
class SmsReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != "android.provider.Telephony.SMS_RECEIVED") return
        try {
            val bundle = intent.extras ?: return
            val pdus = bundle.get("pdus") as? Array<*> ?: return
            val format = bundle.getString("format")
            val sb = StringBuilder()
            for (pdu in pdus) {
                val bytes = pdu as? ByteArray ?: continue
                val msg = android.telephony.SmsMessage.createFromPdu(bytes, format)
                sb.append(msg.messageBody).append(" ")
            }
            val body = sb.toString()
            if (body.isNotBlank()) ReminderEngine.scheduleFromText(context, body)
        } catch (e: Exception) {
        }
    }
}
