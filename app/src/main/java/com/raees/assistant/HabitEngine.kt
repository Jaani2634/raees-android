package com.raees.assistant

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.Telephony
import androidx.core.app.NotificationCompat
import java.util.Calendar

/**
 * Auto learn: roz ki aadat se seekhta hai.
 *
 * - Roz shaam ko gaane sunta hai to us waqt notification deta hai,
 *   aur agar user ne "Hamesha aise hi karo" kaha ho to khud gaana chala deta hai.
 * - Roz ek hi shakhs ko message karta hai to draft bana deta hai,
 *   bhejta nahi, draft sirf tayyar hota hai.
 * - Aadat 3 din se zyada repeat ho to hi seekhta hai, aik dafa ki baat nahi.
 * - Sab kuch settings se band ho sakta hai (SafetyPolicy CAT_LEARN).
 */
object HabitEngine {

    fun recordEvent(context: Context, type: String, key: String) {
        recordEventAt(context, type, key, System.currentTimeMillis())
    }

    /**
     * Test hook ke liye: event kisi bhi waqt par record karo (pichle
     * dinon ka pattern simulate karne ke liye). Aik call ke andar
     * events 1 minute ke farq se aate hain, taake sequence miner ko
     * order mile. Sirf TestHookReceiver istemal karta hai.
     */
    fun recordEventAt(context: Context, type: String, key: String, timestampMs: Long) {
        Thread {
            try {
                val cal = Calendar.getInstance().apply { timeInMillis = timestampMs }
                RaeesDatabase.get(context).habitDao().insert(
                    HabitEventEntity(type = type, key = key, hour = cal.get(Calendar.HOUR_OF_DAY), timestamp = timestampMs)
                )
            } catch (e: Exception) {
            }
        }.start()
    }

    data class Habit(val type: String, val key: String, val hour: Int, val count: Int)

    /** Aakhri 7 din me 3 ya zyada dafa repeat hone wali aadat. */
    fun learnedHabits(context: Context): List<Habit> {
        return try {
            val since = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000
            val events = RaeesDatabase.get(context).habitDao().since(since)
            events.groupBy { Triple(it.type, it.key, it.hour) }
                .map { (k, v) -> Habit(k.first, k.second, k.third, v.size) }
                .filter { it.count >= 3 }
                .sortedByDescending { it.count }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun isAutoPlayOn(context: Context): Boolean {
        val prefs = context.getSharedPreferences("raees_launcher", Context.MODE_PRIVATE)
        return prefs.getBoolean("habit_autoplay", false)
    }

    fun setAutoPlay(context: Context, on: Boolean) {
        context.getSharedPreferences("raees_launcher", Context.MODE_PRIVATE)
            .edit().putBoolean("habit_autoplay", on).apply()
    }

    /** Kal ke liye aadat ke waqt par check schedule karta hai. */
    fun scheduleHabitChecks(context: Context) {
        if (!SafetyPolicy.isCategoryOn(context, SafetyPolicy.CAT_LEARN)) return
        val habits = learnedHabits(context)
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        for ((index, habit) in habits.withIndex()) {
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, habit.hour)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
            }
            val intent = Intent(context, HabitReceiver::class.java)
                .putExtra("type", habit.type)
                .putExtra("key", habit.key)
            val pending = PendingIntent.getBroadcast(
                context, 7200 + index, intent,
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
}

class HabitReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!SafetyPolicy.isCategoryOn(context, SafetyPolicy.CAT_LEARN)) return
        val type = intent.getStringExtra("type") ?: return
        val key = intent.getStringExtra("key") ?: return
        // Silent audit (9 Dec 2026): aadat reminder aik alert hai, phir
        // bhi IMPORTANCE_DEFAULT channel par bina explicit sound /
        // vibration ke post hoti thi — kuch phone par khamosh aati thi.
        // Aik dafa bana channel ki importance code se badli nahi ja
        // sakti, is liye naya versioned channel (raees_alerts_v2 wala
        // pattern): HIGH + default sound + vibration. Purana delete.
        val channelId = "raees_habits_v2"
        val manager = context.getSystemService(NotificationManager::class.java)
        try { manager.deleteNotificationChannel("raees_habits") } catch (e: Exception) { }
        val sound: Uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val channel = NotificationChannel(
            channelId, "Raees Habits", NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Raees aadat reminders — awaz aur vibration ke sath"
            setSound(sound, null)
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 250, 250, 250)
        }
        manager.createNotificationChannel(channel)
        when (type) {
            "song" -> {
                if (HabitEngine.isAutoPlayOn(context)) {
                    // Khud gaana chala de: andar ka kaam hai, user ne pehle haan kahi thi.
                    val narrator = TaskNarrator(object : TaskNarrator.NarrationListener {
                        override fun onNarrate(stage: TaskNarrator.Stage, message: String) {}
                    })
                    OfflineCommands.tryHandle(context, "gaana chalao", narrator, true)
                } else {
                    val openIntent = Intent(context, MainActivity::class.java)
                    val pending = PendingIntent.getActivity(
                        context, 0, openIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    val notification = NotificationCompat.Builder(context, channelId)
                        .setContentTitle("Gaane ka waqt")
                        .setContentText("Roz is waqt gaane sunte hain, chala dun?")
                        .setSmallIcon(R.drawable.ic_raees_notif)
                        .setContentIntent(pending)
                        .setAutoCancel(true)
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .setDefaults(NotificationCompat.DEFAULT_ALL)
                        .setSound(sound)
                        .setVibrate(longArrayOf(0, 250, 250, 250))
                        .build()
                    manager.notify(7201, notification)
                }
            }
            "sms" -> {
                // Draft banao, bhejo mat. Draft bhejna outward kaam hai.
                try {
                    val values = ContentValues().apply {
                        put(Telephony.Sms.ADDRESS, key)
                        put(Telephony.Sms.BODY, "Salam! ")
                        put(Telephony.Sms.DATE, System.currentTimeMillis())
                        put(Telephony.Sms.READ, 1)
                    }
                    context.contentResolver.insert(Telephony.Sms.Draft.CONTENT_URI, values)
                    val openIntent = Intent(context, MainActivity::class.java)
                    val pending = PendingIntent.getActivity(
                        context, 0, openIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    val notification = NotificationCompat.Builder(context, channelId)
                        .setContentTitle("SMS draft tayyar hai")
                        .setContentText("$key ko roz message karte hain, draft bana diya hai.")
                        .setSmallIcon(R.drawable.ic_raees_notif)
                        .setContentIntent(pending)
                        .setAutoCancel(true)
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .setDefaults(NotificationCompat.DEFAULT_ALL)
                        .setSound(sound)
                        .setVibrate(longArrayOf(0, 250, 250, 250))
                        .build()
                    manager.notify(7202, notification)
                } catch (e: Exception) {
                }
            }
        }
        HabitEngine.scheduleHabitChecks(context)
    }
}
