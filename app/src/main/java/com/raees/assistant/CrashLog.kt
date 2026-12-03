package com.raees.assistant

import androidx.appcompat.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * App crash ho to stack trace phone me save karo, taake user laptop ya bug
 * report ke baghair log share kar sake. Agli dafa app khule to share ka
 * option dikhao. v0.1.1 ke baad bhi "same issue" aaya to uski wajah isi
 * se milegi, andhere me nahi.
 */
object CrashLog {
    private const val TAG = "RaeesCrash"
    private const val FILE_NAME = "raees-crash-log.txt"
    private const val MAX_FILES = 3

    /** Har activity ke onCreate ki pehli line me lagao. */
    fun install(context: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                save(context, thread, error)
            } catch (e: Exception) {
                Log.e(TAG, "Crash log save failed", e)
            }
            previous?.uncaughtException(thread, error)
        }
    }

    private fun appVersion(context: Context): String {
        return try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            "${info.versionName} (${info.versionCode})"
        } catch (e: Exception) {
            "unknown"
        }
    }

    private fun save(context: Context, thread: Thread, error: Throwable) {
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val text = buildString {
            appendLine("Raees crash: $stamp")
            appendLine("App: ${appVersion(context)}")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Thread: ${thread.name}")
            appendLine(error.toString())
            error.stackTrace.forEach { appendLine("    at $it") }
            var cause = error.cause
            while (cause != null) {
                appendLine("Caused by: $cause")
                cause.stackTrace.forEach { appendLine("    at $it") }
                cause = cause.cause
            }
        }
        val dir = File(context.filesDir, "crash-logs")
        if (!dir.exists()) dir.mkdirs()
        File(dir, "crash-${System.currentTimeMillis()}.txt").writeText(text)
        val old = dir.listFiles()?.sortedBy { it.name } ?: emptyList()
        if (old.size > MAX_FILES) old.dropLast(MAX_FILES).forEach { it.delete() }
        File(context.filesDir, FILE_NAME).writeText(text)
    }

    private fun latestText(context: Context): String? {
        val f = File(context.filesDir, FILE_NAME)
        return if (f.exists()) f.readText() else null
    }

    private fun clear(context: Context) {
        File(context.filesDir, FILE_NAME).delete()
    }

    /** Agli launch par pichle crash ka log share karne ka option dikhao. */
    fun showIfPresent(context: Context) {
        val text = latestText(context) ?: return
        val firstLine = text.lineSequence().firstOrNull() ?: return
        DialogHelper.builder(context)
            .setTitle("Raees pichli dafa band ho gayi thi")
            .setMessage("Crash ki wajah save ho gayi hai. Log share karein taake theek ho sake?\n$firstLine")
            .setPositiveButton("Share karein") { _, _ ->
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "Raees crash log")
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                context.startActivity(Intent.createChooser(intent, "Crash log share karein"))
                clear(context)
            }
            .setNegativeButton("Rehne dein") { _, _ -> clear(context) }
            .show()
    }
}
