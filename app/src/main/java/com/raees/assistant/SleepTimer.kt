package com.raees.assistant

import android.content.Context
import android.content.Intent
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Raees ka apna sleep timer.
 *
 * Default 30 minute. Time par playback rok deta hai: pehle Raees ka
 * apna MediaPlayer band hota hai, phir system ko media pause ka
 * broadcast bheja jata hai taake Playit ya doosra player bhi ruk jaye.
 *
 * Note: Playit ke andar ka timer direct set karna Playit par depend
 * karta hai, us ka koi public API nahi hai. Is liye Raees ka timer
 * playback rokne ka tareeqa hai, Playit ke andar timer lagane ka nahi.
 */
object SleepTimer {

    const val WORK_NAME = "raees_sleep_timer"
    const val DEFAULT_MINUTES = 30L

    fun start(context: Context, minutes: Long, narrator: TaskNarrator? = null) {
        val mins = minutes.coerceIn(1, 180)
        val input = Data.Builder().putLong("minutes", mins).build()
        val request = OneTimeWorkRequestBuilder<SleepTimerWorker>()
            .setInitialDelay(mins, TimeUnit.MINUTES)
            .setInputData(input)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK_NAME, ExistingWorkPolicy.REPLACE, request
        )
        narrator?.finished("$mins minute ka sleep timer lag gaya, time par playback ruk jayega")
    }

    fun cancel(context: Context, narrator: TaskNarrator? = null) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        narrator?.finished("Sleep timer band kar diya")
    }

    fun isSet(context: Context): Boolean {
        return try {
            val infos = WorkManager.getInstance(context)
                .getWorkInfosForUniqueWork(WORK_NAME).get()
            infos.any { !it.state.isFinished }
        } catch (e: Exception) {
            false
        }
    }
}

class SleepTimerWorker(appContext: Context, params: WorkerParameters) :
    Worker(appContext, params) {

    override fun doWork(): Result {
        OfflineCommands.stopPlayback(applicationContext)
        val pause = Intent("com.android.music.musicservicecommand")
            .putExtra("command", "pause")
        applicationContext.sendBroadcast(pause)
        val stop = Intent(Intent.ACTION_MEDIA_BUTTON)
        applicationContext.sendBroadcast(stop)
        NotificationHelper.show(
            applicationContext,
            "Sleep timer",
            "Sleep timer khatam, playback rok diya"
        )
        return Result.success()
    }
}
