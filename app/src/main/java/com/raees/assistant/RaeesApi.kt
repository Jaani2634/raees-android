package com.raees.assistant

import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Raees Sydney server se baat karta hai.
 * POST /api/chat {message} -> {reply, emotion, mode}
 * POST /api/voice/text {text} -> {reply, emotion, mode}
 * GET /api/health -> {status, mode}
 * Har request me X-Raees-Token header jata hai.
 */
object RaeesApi {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    fun chat(server: String, token: String, message: String, cb: (Result<String>) -> Unit) {
        val body = JSONObject().put("message", message).toString().toRequestBody(jsonType)
        post("$server/api/chat", token, body, cb)
    }

    fun voiceText(server: String, token: String, text: String, cb: (Result<String>) -> Unit) {
        val body = JSONObject().put("text", text).toString().toRequestBody(jsonType)
        post("$server/api/voice/text", token, body, cb)
    }

    fun health(server: String, cb: (Boolean) -> Unit) {
        val req = Request.Builder().url("$server/api/health").get().build()
        client.newCall(req).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = cb(false)
            override fun onResponse(call: Call, response: Response) {
                val ok = response.isSuccessful
                response.close()
                cb(ok)
            }
        })
    }

    private fun post(url: String, token: String, body: okhttp3.RequestBody, cb: (Result<String>) -> Unit) {
        val req = Request.Builder()
            .url(url)
            .addHeader("X-Raees-Token", token)
            .post(body)
            .build()
        client.newCall(req).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                cb(Result.failure(e))
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    if (!it.isSuccessful) {
                        cb(Result.failure(IOException("Server ${it.code}")))
                        return
                    }
                    val text = it.body?.string().orEmpty()
                    val reply = try {
                        JSONObject(text).optString("reply", "")
                    } catch (e: Exception) {
                        ""
                    }
                    if (reply.isBlank()) cb(Result.failure(IOException("Khali jawab")))
                    else cb(Result.success(reply))
                }
            }
        })
    }
}
