package com.raees.assistant

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * v0.2.0 in-app update: DownloadManager se APK download poora ho to
 * notification dikhao — tap par launcher khule aur install prompt aaye.
 *
 * Install intent seedha receiver se nahi chal sakta (Android 10+ par
 * background se activity start band hai), is liye notification ka rasta
 * hai: user tap kare, app foreground mein aaye, phir system install
 * dialog khule. Download Raees ka hi ho (id match) to hi notification
 * aaye, warna kuch nahi.
 */
class UpdateDownloadReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
        val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
        if (id == -1L || id != UpdateChecker.pendingDownloadId(context)) return
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val query = DownloadManager.Query().setFilterById(id)
        val cursor = try {
            manager.query(query)
        } catch (e: Exception) {
            null
        } ?: return
        var successful = false
        try {
            if (cursor.moveToFirst()) {
                val status = cursor.getInt(
                    cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
                )
                successful = status == DownloadManager.STATUS_SUCCESSFUL
            }
        } catch (e: Exception) {
            successful = false
        } finally {
            cursor.close()
        }
        if (!successful) return
        val path = UpdateChecker.pendingApkPath(context) ?: return
        if (!java.io.File(path).exists()) return
        val openIntent = Intent(context, LauncherActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra("update_install", true)
        }
        NotificationHelper.showAlert(
            context,
            "Raees update download ho gaya",
            "Tap kar ke install karein. Data mehfooz rahega, uninstall nahi hoga.",
            9002,
            openIntent
        )
    }
}
