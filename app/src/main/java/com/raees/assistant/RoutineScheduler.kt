package com.raees.assistant

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import java.util.Calendar

/**
 * Routines: subah briefing (09:00) aur raat plan (21:00).
 * AlarmManager se daily notification aati hai. Android 12+ par exact
 * alarm ki permission na ho to inexact alarm use hota hai, routine
 * phir bhi aati hai, sirf waqt thoda aage peeche ho sakta hai.
 * Ye reminders hain, poora AI briefing app kholne par server se milta hai.
 */
object RoutineScheduler {
    const val ACTION_MORNING = "com.raees.assistant.ROUTINE_MORNING"
    const val ACTION_NIGHT = "com.raees.assistant.ROUTINE_NIGHT"
    const val ACTION_NIGHT_SILENT = "com.raees.assistant.ROUTINE_NIGHT_SILENT"
    const val ACTION_MORNING_WAKE = "com.raees.assistant.ROUTINE_MORNING_WAKE"
    private const val REQ_MORNING = 7001
    private const val REQ_NIGHT = 7002
    private const val REQ_NIGHT_SILENT = 7003
    private const val REQ_MORNING_WAKE = 7004

    fun scheduleAll(context: Context) {
        if (!SafetyPolicy.isCategoryOn(context, SafetyPolicy.CAT_ROUTINES)) return
        // Pehle purane alarms cancel karo, phir schedule karo, taake
        // dobara schedule hone par duplicate alarm na bane.
        cancelAll(context)
        // Step 5 (v0.1.8): subah briefing 09:00 par (plan section 2 E.23),
        // pehle 07:00 thi. Raat plan 21:00 wesa hi.
        schedule(context, ACTION_MORNING, 9, 0, REQ_MORNING)
        schedule(context, ACTION_NIGHT, 21, 0, REQ_NIGHT)
        schedule(context, ACTION_NIGHT_SILENT, 23, 0, REQ_NIGHT_SILENT)
        schedule(context, ACTION_MORNING_WAKE, 9, 0, REQ_MORNING_WAKE)
    }

    fun cancelAll(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        for ((action, req) in listOf(
            ACTION_MORNING to REQ_MORNING,
            ACTION_NIGHT to REQ_NIGHT,
            ACTION_NIGHT_SILENT to REQ_NIGHT_SILENT,
            ACTION_MORNING_WAKE to REQ_MORNING_WAKE
        )) {
            val intent = Intent(context, RoutineReceiver::class.java).setAction(action)
            val pending = PendingIntent.getBroadcast(
                context, req, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            am.cancel(pending)
        }
    }

    private fun schedule(context: Context, action: String, hour: Int, minute: Int, req: Int) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        val intent = Intent(context, RoutineReceiver::class.java).setAction(action)
        val pending = PendingIntent.getBroadcast(
            context, req, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        if (canExact) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pending)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pending)
        }
    }
}

class RoutineReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            RoutineScheduler.ACTION_NIGHT_SILENT -> {
                // Raat ko phone silent: sirf tab jab user ne DND access di ho.
                try {
                    val nm = context.getSystemService(NotificationManager::class.java)
                    if (nm.isNotificationPolicyAccessGranted) {
                        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE)
                    }
                } catch (e: Exception) {
                }
                RoutineScheduler.scheduleAll(context)
                return
            }
            RoutineScheduler.ACTION_MORNING_WAKE -> {
                // Subah silent khatam + briefing bolna.
                try {
                    val nm = context.getSystemService(NotificationManager::class.java)
                    if (nm.isNotificationPolicyAccessGranted) {
                        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
                    }
                } catch (e: Exception) {
                }
                try {
                    val service = Intent(context, MorningBriefingService::class.java)
                    androidx.core.content.ContextCompat.startForegroundService(context, service)
                } catch (e: Exception) {
                }
                RoutineScheduler.scheduleAll(context)
                return
            }
        }
        val channelId = "raees_routines"
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            channelId, "Raees Routines", NotificationManager.IMPORTANCE_DEFAULT
        )
        manager.createNotificationChannel(channel)
        val openIntent = Intent(context, MainActivity::class.java)
        val pending = PendingIntent.getActivity(
            context, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val (title, text, id) = when (intent.action) {
            RoutineScheduler.ACTION_MORNING -> Triple(
                "Subah briefing",
                "Subah bakhair! Raees tayyar hai, aaj ka plan dekhne ke liye kholein.",
                7001
            )
            RoutineScheduler.ACTION_NIGHT -> Triple(
                "Raat plan",
                "Kal ke schedules aur plan check kar lein, phir araam karein.",
                7002
            )
            else -> return
        }
        val notification = NotificationCompat.Builder(context, channelId)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_raees_notif)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        manager.notify(id, notification)
        // Agle din ke liye dobara schedule.
        RoutineScheduler.scheduleAll(context)
    }
}
