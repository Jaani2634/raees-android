package com.raees.assistant

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.MediaStore

/**
 * Playit player (com.playit.videoplayer) ko intent se kholta hai aur
 * song ya video play karta hai.
 *
 * Playit ke andar ka sleep timer direct set karna Playit par depend
 * karta hai, us ka koi public intent API nahi hai. Is liye do tareeqe
 * hain: Playit kholo aur us ka apna timer wahan se lagao, ya Raees ka
 * apna 30 minute timer use karo jo time par playback rok deta hai.
 * Dono tareeqe README me likhe hain.
 */
object PlayitHelper {

    const val PLAYIT_PACKAGE = "com.playit.videoplayer"

    fun isInstalled(context: Context): Boolean {
        return try {
            context.packageManager.getPackageInfo(PLAYIT_PACKAGE, 0)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun openPlayit(context: Context, narrator: TaskNarrator) {
        narrator.started("Playit khol raha hun")
        val pm: PackageManager = context.packageManager
        val launch = pm.getLaunchIntentForPackage(PLAYIT_PACKAGE)
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            // Step 7 fix round 1: launch intent milne ke baad bhi guard zaroori hai.
            if (IntentHelper.safeStart(context, launch)) {
                narrator.finished("Playit khol diya")
                return
            }
        }
        openPlayStore(context, narrator)
    }

    fun playInPlayit(context: Context, query: String, narrator: TaskNarrator) {
        val q = query.trim()
        narrator.started("Playit me chala raha hun" + if (q.isBlank()) "" else ": $q")
        if (!isInstalled(context)) {
            narrator.failed("Playit install nahi hai, Play Store khol raha hun")
            openPlayStore(context, narrator)
            return
        }
        if (q.isNotBlank()) {
            val found = findLocalMedia(context, q)
            if (found != null) {
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(found.uri, found.mime)
                    setPackage(PLAYIT_PACKAGE)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                if (intent.resolveActivity(context.packageManager) != null) {
                    // Step 7 fix round 1: resolve ke baad bhi startActivity
                    // try/catch ke baghair crash kar sakta hai.
                    if (IntentHelper.safeStart(context, intent)) {
                        narrator.finished("Playit me chala diya: ${found.title}")
                        return
                    }
                }
            }
            narrator.progress("Wo file phone me nahi mili, Playit khol raha hun")
        }
        openPlayit(context, narrator)
    }

    private data class LocalMedia(val uri: Uri, val title: String, val mime: String)

    private fun findLocalMedia(context: Context, query: String): LocalMedia? {
        return try {
            val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            val cursor = context.contentResolver.query(
                uri,
                arrayOf(
                    MediaStore.Audio.Media._ID,
                    MediaStore.Audio.Media.TITLE,
                    MediaStore.Audio.Media.MIME_TYPE
                ),
                "${MediaStore.Audio.Media.TITLE} LIKE ? AND ${MediaStore.Audio.Media.IS_MUSIC} != 0",
                arrayOf("%$query%"),
                "${MediaStore.Audio.Media.TITLE} ASC LIMIT 1"
            )
            cursor?.use {
                if (it.moveToFirst()) {
                    val id = it.getLong(0)
                    val title = it.getString(1) ?: query
                    val mime = it.getString(2) ?: "audio/*"
                    val contentUri = android.content.ContentUris.withAppendedId(uri, id)
                    return LocalMedia(contentUri, title, mime)
                }
            }
            null
        } catch (e: Exception) {
            null
        }
    }

    private fun openPlayStore(context: Context, narrator: TaskNarrator) {
        val intent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://play.google.com/store/apps/details?id=$PLAYIT_PACKAGE")
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        if (intent.resolveActivity(context.packageManager) != null) {
            // Step 7 fix round 1: resolve ke baad bhi guard zaroori hai.
            if (IntentHelper.safeStart(context, intent)) {
                narrator.finished("Play Store khol diya, Playit wahan se install karein")
            } else {
                narrator.failed("Play Store bhi nahi khul saka")
            }
        } else {
            narrator.failed("Play Store bhi nahi khul saka")
        }
    }
}
