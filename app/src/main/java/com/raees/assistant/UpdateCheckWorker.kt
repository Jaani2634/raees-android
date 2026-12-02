package com.raees.assistant

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters

/**
 * Raees v7 daily update check. WorkManager se roz ek dafa chalta hai,
 * app band ho to bhi. Sirf check karta hai, download khud nahi karta:
 * naya version mile to notification dikhata hai, user tap kare to
 * MainActivity update prompt dikhata hai.
 */
class UpdateCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : Worker(appContext, params) {

    override fun doWork(): Result {
        return try {
            val server = TokenStore.getServer(applicationContext)
            val token = TokenStore.getToken(applicationContext)
            if (token.isBlank()) return Result.success()
            val info = UpdateChecker.checkForUpdate(server, token) ?: return Result.success()
            UpdateChecker.markChecked(applicationContext)
            if (UpdateChecker.isUpdateAvailable(applicationContext, info)) {
                val title = if (info.forced) {
                    "Raees update required: ${info.versionName}"
                } else {
                    "Raees update available: ${info.versionName}"
                }
                NotificationHelper.show(
                    applicationContext,
                    title,
                    "Open Raees to download and install the update. Your data stays safe."
                )
            }
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
