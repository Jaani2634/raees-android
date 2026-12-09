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
 * POST /api/chat/stream -> SSE "data: {...}" token-by-token (streamChat)
 * GET /api/health -> {status, mode}
 * Har request me X-Raees-Token header jata hai.
 */
object RaeesApi {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    /**
     * Realtime Phase 1 (v0.2.0): SSE stream ke liye alag client.
     * Server brain ka jawab poora bana kar token bhejta hai (v7
     * design), is liye "started" se pehle token tak ka gap slow
     * provider par 30 second se zyada ho sakta hai — shared client
     * ka 30s readTimeout zinda stream ko kaat deta, is liye yahan
     * 120s hai. Phir bhi bound hai, latka hua connection hamesha
     * ke liye nahi khula rehta.
     */
    private val streamClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    /**
     * Server URL saaf karo: trim karo, trailing "/" hatao, scheme na ho to
     * "https://" lagao. Khali ho to null do. Koi bhi caller kabhi khali ya
     * bina-scheme URL se request na banaye: 3 Dec ko fresh install par khali
     * default se "/api/health" bana aur OkHttp ne IllegalArgumentException
     * phenk kar app ko khulte hi maar diya tha.
     */
    private fun normalizeServer(server: String): String? {
        val s = server.trim().trimEnd('/')
        if (s.isBlank()) return null
        return if (s.startsWith("http://") || s.startsWith("https://")) s else "https://$s"
    }

    fun chat(server: String, token: String, message: String, cb: (Result<String>) -> Unit) {
        val base = normalizeServer(server)
            ?: return cb(Result.failure(IllegalArgumentException("Server URL khali hai")))
        val body = JSONObject().put("message", message).toString().toRequestBody(jsonType)
        post("$base/api/chat", token, body, cb)
    }

    fun voiceText(server: String, token: String, text: String, cb: (Result<String>) -> Unit) {
        val base = normalizeServer(server)
            ?: return cb(Result.failure(IllegalArgumentException("Server URL khali hai")))
        val body = JSONObject().put("text", text).toString().toRequestBody(jsonType)
        post("$base/api/voice/text", token, body, cb)
    }

    /**
     * Smart Router (v0.2.0): health ka sync version, chhota timeout.
     * Background thread par hi call karo (kabhi main thread par nahi):
     * 3 second mein server ne jawab na diya to false — WiFi on hone
     * ka matlab server reachable hona nahi. Shared client (15s/30s)
     * yahan nahi chalta, warna har baat par router atak jata.
     */
    fun healthSync(server: String, timeoutMs: Long = 3000L): Boolean {
        val base = normalizeServer(server) ?: return false
        val probeClient = OkHttpClient.Builder()
            .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .build()
        val req = try {
            Request.Builder().url("$base/api/health").get().build()
        } catch (e: IllegalArgumentException) {
            return false
        }
        return try {
            probeClient.newCall(req).execute().use { it.isSuccessful }
        } catch (e: Exception) {
            false
        }
    }

    fun health(server: String, cb: (Boolean) -> Unit) {
        val base = normalizeServer(server) ?: return cb(false)
        val req = try {
            Request.Builder().url("$base/api/health").get().build()
        } catch (e: IllegalArgumentException) {
            return cb(false)
        }
        client.newCall(req).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = cb(false)
            override fun onResponse(call: Call, response: Response) {
                val ok = response.isSuccessful
                response.close()
                cb(ok)
            }
        })
    }

    /**
     * Realtime Phase 1 (v0.2.0): SSE streaming chat.
     * POST /api/chat/stream -> "data: {...}" lines, token-by-token.
     * Events: started (pehla byte, jawab ban raha hai), meta, token,
     * suggestion, done, error. Callbacks OkHttp dispatcher thread par
     * aate hain (background), kabhi main thread par nahi — UI caller
     * khud runOnUiThread kare. Wapas milne wala Call cancel karne ke
     * liye hai; cancel par onError(IOException "Canceled") aata hai.
     * Single-shot chat()/voiceText() wese hi hain, ye alag rasta hai.
     */
    interface StreamListener {
        fun onStarted()
        fun onToken(text: String)
        fun onDone(fullText: String, brain: String)
        fun onError(e: Exception)
    }

    fun streamChat(server: String, token: String, message: String, listener: StreamListener): Call? {
        val base = normalizeServer(server)
            ?: run { listener.onError(IllegalArgumentException("Server URL khali hai")); return null }
        val body = JSONObject().put("message", message).toString().toRequestBody(jsonType)
        val req = try {
            Request.Builder()
                .url("$base/api/chat/stream")
                .addHeader("X-Raees-Token", token)
                .addHeader("Accept", "text/event-stream")
                .post(body)
                .build()
        } catch (e: IllegalArgumentException) {
            listener.onError(e)
            return null
        }
        val call = streamClient.newCall(req)
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                listener.onError(e)
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    if (!it.isSuccessful) {
                        listener.onError(IOException(parseErrorBody(it)))
                        return
                    }
                    readSse(it, listener)
                }
            }
        })
        return call
    }

    /** Ghalat HTTP status par server ka JSON error nikalo ("Server 401" nahi). */
    private fun parseErrorBody(response: Response): String {
        val text = try {
            response.body?.string().orEmpty()
        } catch (e: Exception) {
            ""
        }
        val err = try {
            JSONObject(text).optString("error", "")
        } catch (e: Exception) {
            ""
        }
        return if (err.isNotBlank()) err else "Server ${response.code}"
    }

    /**
     * SSE body line-by-line parho. Event khali line par khatam hota
     * hai; aik event me aik se zyada "data:" lines ho sakti hain.
     * ":" se shuru comment/heartbeat ignore. "done" ya "error" par
     * stream khatam. Adhoora band ho to jitne token aa chuke hon,
     * onDone se wapas do (aadha jawab bhi jawab hai); kuch bhi na
     * aaya ho to onError.
     */
    private fun readSse(response: Response, listener: StreamListener) {
        val source = response.body?.source()
        if (source == null) {
            listener.onError(IOException("Khali jawab"))
            return
        }
        val full = StringBuilder()
        var brain = ""
        var done = false
        fun dispatch(data: String): Boolean {
            val obj = try {
                JSONObject(data)
            } catch (e: Exception) {
                return false
            }
            when (obj.optString("type", "")) {
                "started" -> listener.onStarted()
                "meta" -> brain = obj.optString("brain", brain)
                "token" -> {
                    val text = obj.optString("text", "")
                    if (text.isNotEmpty()) {
                        full.append(text)
                        listener.onToken(text)
                    }
                }
                "suggestion" -> { /* voice rasta suggestion nahi dikhata */ }
                "done" -> {
                    if (obj.has("brain")) brain = obj.optString("brain", brain)
                    listener.onDone(full.toString(), brain)
                    return true
                }
                "error" -> {
                    listener.onError(IOException(obj.optString("error", "Server se ghalti aayi")))
                    return true
                }
                // Anjaan event type: aage ke server version se bhi
                // purana client na toote, ignore karo.
            }
            return false
        }
        try {
            val pending = StringBuilder()
            while (!source.exhausted()) {
                val line = source.readUtf8Line() ?: break
                if (line.isBlank()) {
                    if (pending.isNotEmpty()) {
                        done = dispatch(pending.toString())
                        pending.clear()
                        if (done) return
                    }
                } else if (line.startsWith("data:")) {
                    if (pending.isNotEmpty()) pending.append("\n")
                    pending.append(line.removePrefix("data:").trim())
                }
            }
            if (!done && pending.isNotEmpty()) {
                done = dispatch(pending.toString())
            }
            if (!done) {
                if (full.isEmpty()) listener.onError(IOException("Stream adhoora band hua"))
                else listener.onDone(full.toString(), brain)
            }
        } catch (e: IOException) {
            if (!done) {
                if (full.isEmpty()) listener.onError(e)
                else listener.onDone(full.toString(), brain)
            }
        }
    }

    private fun post(url: String, token: String, body: okhttp3.RequestBody, cb: (Result<String>) -> Unit) {
        val req = try {
            Request.Builder()
                .url(url)
                .addHeader("X-Raees-Token", token)
                .post(body)
                .build()
        } catch (e: IllegalArgumentException) {
            return cb(Result.failure(e))
        }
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
