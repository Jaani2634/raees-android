package com.raees.assistant

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/**
 * YouTube se song play.
 *
 * YouTube app ho to us me search khulta hai aur pehla result user ke
 * samne hota hai. YouTube app na ho to browser me YouTube search khulta
 * hai. Raees YouTube ke andar autoplay ya background play force nahi
 * karta, wo YouTube aur user ki Premium setting par depend karta hai.
 *
 * Remote command: laptop ya dashboard se bheja gaya "play_youtube"
 * command RemoteCommandPoller se yahi function chalata hai.
 */
object YouTubePlayer {

    const val YOUTUBE_PACKAGE = "com.google.android.youtube"

    fun playOnYouTube(context: Context, query: String, narrator: TaskNarrator) {
        val q = query.trim()
        if (q.isBlank()) {
            narrator.failed("YouTube par kya chalau, gaane ka naam bolein")
            return
        }
        narrator.started("YouTube par chala raha hun: $q")
        val appIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("vnd.youtube://results?search_query=" + Uri.encode(q))
        ).apply {
            setPackage(YOUTUBE_PACKAGE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val pm = context.packageManager
        if (appIntent.resolveActivity(pm) != null) {
            // Step 7 fix round 1: resolve ke baad bhi startActivity
            // try/catch ke baghair crash kar sakta hai.
            if (IntentHelper.safeStart(context, appIntent)) {
                narrator.finished("YouTube khol diya, $q search ho raha hai")
                return
            }
        }
        val webIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(q))
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        if (webIntent.resolveActivity(pm) != null) {
            if (IntentHelper.safeStart(context, webIntent)) {
                narrator.finished("YouTube app nahi hai, browser me YouTube khol diya")
            } else {
                narrator.failed("YouTube khol nahi saka")
            }
        } else {
            narrator.failed("YouTube khol nahi saka")
        }
    }

    fun openYouTube(context: Context, narrator: TaskNarrator) {
        narrator.started("YouTube khol raha hun")
        val pm: PackageManager = context.packageManager
        val launch = pm.getLaunchIntentForPackage(YOUTUBE_PACKAGE)
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            // Step 7 fix round 1: launch intent milne ke baad bhi guard zaroori hai.
            if (IntentHelper.safeStart(context, launch)) {
                narrator.finished("YouTube khol diya")
                return
            }
        }
        val web = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://www.youtube.com/")
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        // Step 7 fix round 1: web fallback par pehle koi resolve check
        // nahi tha, browser na ho to crash hota tha.
        if (IntentHelper.safeStart(context, web)) {
            narrator.finished("YouTube app nahi hai, browser me khol diya")
        } else {
            narrator.failed("YouTube khol nahi saka")
        }
    }

    fun isYouTubeInstalled(context: Context): Boolean {
        return try {
            context.packageManager.getPackageInfo(YOUTUBE_PACKAGE, 0)
            true
        } catch (e: Exception) {
            false
        }
    }
}
