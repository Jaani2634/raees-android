package com.raees.assistant

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters

/**
 * Intruder reminder: koshish ke 2 ghante baad user ko yaad dilata hai,
 * sirf tab jab koi unseen intruder record ho. Seen ho gaya ho to
 * khamoshi se khatam ho jata hai.
 */
class IntruderReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : Worker(appContext, params) {

    override fun doWork(): Result {
        return try {
            val count = IntruderEngine.unacknowledgedCount(applicationContext)
            if (count > 0) {
                NotificationHelper.show(
                    applicationContext, "Raees security",
                    "Kisi ne aapke mobile ka access lene ki koshish ki thi, intruder gallery me dekhein"
                )
            }
            Result.success()
        } catch (e: Exception) {
            Result.success()
        }
    }
}
