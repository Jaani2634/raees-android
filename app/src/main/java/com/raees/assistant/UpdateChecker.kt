package com.raees.assistant

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Raees v7 auto-update: server ke /api/version endpoint se check karta hai.
 *
 * Flow: server versionCode compare karo, naya ho to DownloadManager se APK
 * download karo, size check karo, phir install intent fire karo. Same
 * package name aur same signing key hon to Android update install karta hai,
 * data delete nahi hota, uninstall ki zaroorat nahi. Naya versionCode
 * purane se bara hona zaroori hai.
 *
 * Update optional hai: user postpone kar sakta hai. Security fix ho to
 * server "forced" bhej sakta hai, tab bhi install se pehle user ko dikhaya
 * jata hai ke kya badla hai.
 */
object UpdateChecker {

    data class UpdateInfo(
        val versionName: String,
        val versionCode: Int,
        val apkUrl: String,
        val forced: Boolean = false,
        val changelog: String = ""
    )

    private const val PREFS = "raees_update_v7"
    private const val KEY_LAST_CHECK = "last_check_ms"
    private const val KEY_PENDING_APK = "pending_apk_path"

    fun currentVersionCode(context: Context): Int {
        return try {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionCode
        } catch (e: Exception) {
            0
        }
    }

    /** Server se version check. Network ya server fail ho to null, kabhi crash nahi. */
    fun checkForUpdate(server: String, token: String): UpdateInfo? {
        return try {
            val base = server.trimEnd('/')
            val url = URL("$base/api/version")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("X-Raees-Token", token)
                requestMethod = "GET"
            }
            if (conn.responseCode != 200) return null
            val body = conn.inputStream.bufferedReader().readText()
            val json = JSONObject(body)
            val code = json.optInt("version_code", 0)
            val apk = json.optString("apk_url", "").trim()
            if (code <= 0 || apk.isEmpty()) return null
            UpdateInfo(
                versionName = json.optString("version", ""),
                versionCode = code,
                apkUrl = apk,
                forced = json.optBoolean("forced", false),
                changelog = json.optString("changelog", "")
            )
        } catch (e: Exception) {
            null
        }
    }

    fun isUpdateAvailable(context: Context, info: UpdateInfo): Boolean =
        info.versionCode > currentVersionCode(context)

    /** DownloadManager se APK download. Progress notification system khud dikhata hai. */
    fun downloadApk(context: Context, info: UpdateInfo): Long {
        val request = DownloadManager.Request(Uri.parse(info.apkUrl)).apply {
            setTitle("Raees update ${info.versionName}")
            setDescription("Downloading Raees update, please wait")
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setDestinationInExternalPublicDir(
                Environment.DIRECTORY_DOWNLOADS,
                "raees-update-${info.versionCode}.apk"
            )
            setMimeType("application/vnd.android.package-archive")
        }
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        return manager.enqueue(request)
    }

    /** Download poora ho to install intent fire karo. FileProvider zaroori hai (Android 7+). */
    fun installDownloadedApk(context: Context, apkFile: File): Boolean {
        return try {
            val uri = FileProvider.getUriForFile(
                context, "${context.packageName}.fileprovider", apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun markChecked(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
    }

    fun lastCheckedMs(context: Context): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_CHECK, 0L)

    fun savePendingApk(context: Context, path: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_PENDING_APK, path).apply()
    }

    fun pendingApkPath(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_PENDING_APK, null)
}
