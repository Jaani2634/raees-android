package com.raees.assistant

import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Remote command: user Raees server (laptop ya dashboard) se kahe to
 * phone par song chale, jab tak phone online ho aur app chal rahi ho.
 * Phone door ho to bhi chalega, bas phone online hona chahiye aur
 * Raees app install honi chahiye.
 *
 * Tareeqa: phone har 15 minute par server se poochta hai ke koi naya
 * command hai ya nahi (polling). Push notification (FCM) nahi use
 * hoti, kyunke us ke liye Google project aur key chahiye hoti.
 *
 * IMPORTANT, honest note: Raees server v4 me /api/phone/commands
 * endpoint ABHI NAHI HAI. Phone side poora tayyar hai, lekin jab tak
 * server par ye endpoint na bane, remote command kaam nahi karega.
 * Server 404 de to poller khamoshi se ruk jata hai, baar baar retry
 * nahi karta. Endpoint ka contract README me likha hai.
 */
object RemoteCommandPoller {

    const val WORK_NAME = "raees_remote_commands"
    const val ACTION_REMOTE_SPEAK = "com.raees.assistant.REMOTE_SPEAK"

    fun schedule(context: Context) {
        if (!TokenStore.isRemoteCommands(context)) return
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<RemoteCommandWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request
        )
    }

    fun pollNow(context: Context) {
        if (!TokenStore.isRemoteCommands(context)) return
        val request = OneTimeWorkRequestBuilder<RemoteCommandWorker>().build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "$WORK_NAME-now", ExistingWorkPolicy.REPLACE, request
        )
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }
}

class RemoteCommandWorker(appContext: Context, params: WorkerParameters) :
    Worker(appContext, params) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    override fun doWork(): Result {
        val context = applicationContext
        if (!TokenStore.isRemoteCommands(context)) return Result.success()
        val token = TokenStore.getToken(context)
        if (token.isBlank()) return Result.success()
        val server = TokenStore.getServer(context)
        val url = "$server/api/phone/commands"
        return try {
            val req = Request.Builder()
                .url(url)
                .addHeader("X-Raees-Token", token)
                .get()
                .build()
            val response = client.newCall(req).execute()
            response.use {
                if (it.code == 404 || it.code == 405) {
                    // Server par endpoint nahi hai, khamoshi se ruk jao.
                    return Result.success()
                }
                if (!it.isSuccessful) return Result.retry()
                val body = it.body?.string().orEmpty()
                val commands = parseCommands(body)
                for (cmd in commands) {
                    executeCommand(context, server, token, cmd)
                }
                Result.success()
            }
        } catch (e: Exception) {
            Result.retry()
        }
    }

    private data class RemoteCommand(val id: String, val type: String, val arg: String)

    private fun parseCommands(body: String): List<RemoteCommand> {
        val out = mutableListOf<RemoteCommand>()
        try {
            val json = JSONObject(body)
            val arr: JSONArray = when {
                json.has("commands") -> json.getJSONArray("commands")
                else -> JSONArray()
            }
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    RemoteCommand(
                        id = o.optString("id", ""),
                        type = o.optString("type", ""),
                        arg = o.optString("arg", o.optString("text", ""))
                    )
                )
            }
        } catch (e: Exception) {
            try {
                val arr = JSONArray(body)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    out.add(
                        RemoteCommand(
                            id = o.optString("id", ""),
                            type = o.optString("type", ""),
                            arg = o.optString("arg", o.optString("text", ""))
                        )
                    )
                }
            } catch (e2: Exception) {
            }
        }
        return out
    }

    private fun executeCommand(context: Context, server: String, token: String, cmd: RemoteCommand) {
        // Worker ke paas UI nahi hoti, is liye narrator notification deta hai.
        val narrator = TaskNarrator(object : TaskNarrator.NarrationListener {
            override fun onNarrate(stage: TaskNarrator.Stage, message: String) {
                if (stage == TaskNarrator.Stage.FINISHED || stage == TaskNarrator.Stage.FAILED) {
                    NotificationHelper.show(context, "Raees remote", message)
                }
            }
        })
        when (cmd.type) {
            "play_youtube" -> YouTubePlayer.playOnYouTube(context, cmd.arg, narrator)
            "play_song" -> OfflineCommands.playSongByName(context, cmd.arg, narrator)
            "stop_music" -> OfflineCommands.stopPlayback(context)
            "sleep_timer" -> SleepTimer.start(context, cmd.arg.toLongOrNull() ?: SleepTimer.DEFAULT_MINUTES, narrator)
            "speak" -> {
                val intent = Intent(RemoteCommandPoller.ACTION_REMOTE_SPEAK)
                    .putExtra("text", cmd.arg)
                context.sendBroadcast(intent)
                NotificationHelper.show(context, "Raees", cmd.arg)
            }
            "wifi" -> WifiHelper.connectToSaved(context, cmd.arg, narrator)
            "bluetooth" -> BluetoothHelper.connectToPaired(context, cmd.arg, narrator)
            else -> {
                // Unknown type: server ko batao ke nahi chala saka.
            }
        }
        acknowledge(server, token, cmd.id)
    }

    private fun acknowledge(server: String, token: String, id: String) {
        if (id.isBlank()) return
        try {
            val body = "{}".toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = Request.Builder()
                .url("$server/api/phone/commands/$id/done")
                .addHeader("X-Raees-Token", token)
                .post(body)
                .build()
            client.newCall(req).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {}
                override fun onResponse(call: Call, response: Response) {
                    response.close()
                }
            })
        } catch (e: Exception) {
        }
    }
}
