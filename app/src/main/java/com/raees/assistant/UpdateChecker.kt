package com.raees.assistant

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Raees v7 auto-update: server ke /api/version endpoint se check karta hai,
 * aur v0.2.0 se GitHub releases se bhi (koi token nahi chahiye — releases
 * public hain, wahi asal source hain).
 *
 * Flow: naya version mile to DownloadManager se APK download karo, size
 * check karo, phir install intent fire karo. Same package name aur same
 * signing key hon to Android update install karta hai, data delete nahi
 * hota, uninstall ki zaroorat nahi. Naya versionCode purane se bara hona
 * zaroori hai.
 *
 * Imanadari se yaad rakho: Play Store ke baghair bilkul zero-tap
 * auto-update nahi hota — system ka install dialog aik dafa tap karna
 * parega (aur pehli dafa unknown-sources ki ijazat bhi). Lekin
 * uninstall/reinstall nahi hota aur data nahi jata.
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
        val changelog: String = "",
        // GitHub release ka tag (jese "v0.2.0"); server info mein khaali.
        val tag: String = ""
    )

    // Is build ka release tag — har release par badlo (v0.2.0 = version 0.4.0).
    // GitHub check isi se compare karta hai.
    const val CURRENT_RELEASE_TAG = "v0.2.0"
    private const val GITHUB_LATEST_URL =
        "https://api.github.com/repos/Jaani2634/raees-android/releases/latest"

    private const val PREFS = "raees_update_v7"
    private const val KEY_LAST_CHECK = "last_check_ms"
    private const val KEY_PENDING_APK = "pending_apk_path"
    private const val KEY_DOWNLOAD_ID = "pending_download_id"
    private const val KEY_PENDING_TAG = "pending_update_tag"
    private const val KEY_PENDING_URL = "pending_update_url"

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

    /** Naya version hai ya nahi: GitHub info ho to tag compare,
     *  server info ho to versionCode compare. */
    fun isUpdateAvailable(context: Context, info: UpdateInfo): Boolean =
        if (info.tag.isNotBlank()) {
            compareTag(info.tag, CURRENT_RELEASE_TAG) > 0
        } else {
            info.versionCode > currentVersionCode(context)
        }

    /** Tag compare: "v0.2.0" jesi tags ko number se compare karo.
     *  1 = a naya hai, 0 = barabar, -1 = a purana hai. */
    fun compareTag(a: String, b: String): Int {
        fun parts(tag: String): List<Int> {
            return tag.trim().trimStart('v', 'V').split(".")
                .map { it.filter { c -> c.isDigit() }.toIntOrNull() ?: 0 }
        }
        val pa = parts(a)
        val pb = parts(b)
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val x = pa.getOrNull(i) ?: 0
            val y = pb.getOrNull(i) ?: 0
            if (x != y) return if (x > y) 1 else -1
        }
        return 0
    }

    /** GitHub latest release check (public repo, koi token nahi).
     *  Tag CURRENT_RELEASE_TAG se naya ho aur .apk asset ho to UpdateInfo,
     *  warna null. Network fail ho to null, kabhi crash nahi. */
    fun checkGitHubRelease(): UpdateInfo? {
        return try {
            val conn = (URL(GITHUB_LATEST_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Raees-UpdateChecker")
                requestMethod = "GET"
            }
            if (conn.responseCode != 200) return null
            val json = JSONObject(conn.inputStream.bufferedReader().readText())
            val tag = json.optString("tag_name", "").trim()
            if (tag.isEmpty() || compareTag(tag, CURRENT_RELEASE_TAG) <= 0) return null
            val assets = json.optJSONArray("assets") ?: return null
            var apkUrl = ""
            for (i in 0 until assets.length()) {
                val asset = assets.getJSONObject(i)
                val name = asset.optString("name", "")
                if (name.endsWith(".apk", ignoreCase = true)) {
                    apkUrl = asset.optString("browser_download_url", "")
                    break
                }
            }
            if (apkUrl.isEmpty()) return null
            UpdateInfo(
                versionName = tag,
                versionCode = 0,
                apkUrl = apkUrl,
                forced = false,
                changelog = json.optString("body", ""),
                tag = tag
            )
        } catch (e: Exception) {
            null
        }
    }

    /** DownloadManager se APK download. Progress notification system khud dikhata hai.
     *  Pending APK ka path fori save hota hai, taake download poora hone par
     *  install prompt aa sake. */
    fun downloadApk(context: Context, info: UpdateInfo): Long {
        val fileName = if (info.versionName.isNotBlank()) {
            "raees-update-${info.versionName}.apk"
        } else {
            "raees-update-${info.versionCode}.apk"
        }
        val request = DownloadManager.Request(Uri.parse(info.apkUrl)).apply {
            setTitle("Raees update ${info.versionName}")
            setDescription("Downloading Raees update, please wait")
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setDestinationInExternalPublicDir(
                Environment.DIRECTORY_DOWNLOADS,
                fileName
            )
            setMimeType("application/vnd.android.package-archive")
        }
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val id = manager.enqueue(request)
        val path = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            fileName
        ).absolutePath
        savePendingApk(context, path)
        saveDownloadId(context, id)
        return id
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

    /** Install ho gaya to pending APK ka rasta saaf karo. */
    fun clearPendingApk(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove(KEY_PENDING_APK).remove(KEY_DOWNLOAD_ID)
            .remove(KEY_PENDING_TAG).remove(KEY_PENDING_URL).apply()
    }

    /** DownloadManager ki id save karo, taake download-complete receiver
     *  pehchan sake ke ye Raees ka update hai. */
    fun saveDownloadId(context: Context, id: Long) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putLong(KEY_DOWNLOAD_ID, id).apply()
    }

    fun pendingDownloadId(context: Context): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong(KEY_DOWNLOAD_ID, -1L)

    /** Naya version mila to us ka tag + URL save karo (drawer mein dikhe). */
    fun savePendingUpdate(context: Context, tag: String, apkUrl: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_PENDING_TAG, tag).putString(KEY_PENDING_URL, apkUrl).apply()
    }

    fun pendingUpdateTag(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_PENDING_TAG, null)

    fun pendingUpdateUrl(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_PENDING_URL, null)

    /** Android 8+: unknown sources se install ki ijazat hai ya nahi. */
    fun canInstall(context: Context): Boolean {
        return try {
            context.packageManager.canRequestPackageInstalls()
        } catch (e: Exception) {
            false
        }
    }

    /** Ijazat na ho to system settings kholo (is app ke liye). */
    fun openInstallPermissionSettings(context: Context) {
        try {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            context.startActivity(intent)
        } catch (e: Exception) {
        }
    }
}
