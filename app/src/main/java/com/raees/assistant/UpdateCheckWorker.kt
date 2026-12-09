package com.raees.assistant

import android.content.Context
import android.content.Intent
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
            // Pehle GitHub releases (koi token nahi chahiye), nahi mile to
            // server /api/version fallback (token chahiye).
            val info = UpdateChecker.checkGitHubRelease()
                ?: run {
                    val server = TokenStore.getServer(applicationContext)
                    val token = TokenStore.getToken(applicationContext)
                    if (token.isBlank()) return Result.success()
                    UpdateChecker.checkForUpdate(server, token)
                }
                ?: return Result.success()
            UpdateChecker.markChecked(applicationContext)
            if (UpdateChecker.isUpdateAvailable(applicationContext, info)) {
                UpdateChecker.savePendingUpdate(
                    applicationContext, info.versionName, info.apkUrl
                )
                val title = if (info.forced) {
                    "Raees update required: ${info.versionName}"
                } else {
                    "Raees update available: ${info.versionName}"
                }
                // HIGH alert channel (awaz ke sath) — update nazar aaye,
                // silent status channel mein na kho jaye.
                val openIntent = Intent(applicationContext, LauncherActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra("update_install", false)
                }
                NotificationHelper.showAlert(
                    applicationContext,
                    title,
                    "Tap kar ke drawer se Update download karein. Data mehfooz rahega, uninstall nahi hoga.",
                    9001,
                    openIntent
                )
            }
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
