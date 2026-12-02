package com.raees.assistant

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Auto backup: har roz raat ko memory aur settings ka backup
 * phone ke andar save hota hai, bina poochhe. Token backup me nahi jata.
 */
class AutoBackupWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        return try {
            if (!SafetyPolicy.isCategoryOn(applicationContext, SafetyPolicy.CAT_BACKUP)) {
                return Result.success()
            }
            val dir = File(applicationContext.filesDir, "backups")
            if (!dir.exists()) dir.mkdirs()
            val name = "raees-backup-" +
                SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date()) + ".json"
            val file = File(dir, name)
            val json = BackupHelper.exportData(applicationContext)
            file.writeText(json.toString(2))
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
