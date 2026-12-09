package com.raees.assistant

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

/**
 * Vision v0.2.0 Step 4: online vision (Gemini Vision, server ke
 * zariye) — plan function 12, Section 5 step 4, hard rules
 * Section 7.
 *
 * - Sirf user ki ijazat se: default OFF hai, user khud on kare
 *   (VisionActivity ka Online switch, ya hook). Ijazat na ho to
 *   server ko kuch nahi jata, offline line hi jawab hai.
 * - Server ke zariye: Gemini key server par hai, app seedha
 *   Gemini ko call nahi karti. ServerSync wala pattern: POST,
 *   Bearer token, X-Raees-User, X-Raees-Key. Endpoint
 *   /api/vision hai.
 * - Sirf us photo ke liye jo user ne dikhayi ho: photo base64
 *   JPEG ke tor par jati hai, poori gallery kabhi nahi. Face ya
 *   photo server par bina ijazat ke kabhi nahi jati.
 * - Offline pehle: offline line (VisionScene) hamesha payload
 *   mein jati hai, taake server ko pata ho phone ne kya dekha.
 *   Offline samajh na aaye aur ijazat ho to hi online jao.
 * - Honest fail: server ya token ya internet na ho, ya server
 *   401/404 de (endpoint abhi deploy nahi hai, Step 7 wali
 *   /api/keys/delete ki tarah), to saaf fail kaho, fake jawab
 *   kabhi nahi. Guess nahi, price invent nahi.
 *
 * Emulator par server endpoint nahi hai, is liye online ask ka
 * honest fail hi test hota hai (Step 12 item 86 wala precedent:
 * 401/404 honest-fail PASS). Asal online jawab real phone par
 * tab hoga jab server par /api/vision deploy ho.
 *
 * Thread rule: askOnline kabhi main thread par nahi chalana
 * (OkHttp execute block karta hai). Hook aur VisionActivity
 * dono background thread par chalate hain.
 *
 * Log markers: "vision online allowed=", "vision online not
 * allowed", "vision online no server", "vision online no token",
 * "vision online offline", "vision online server code=",
 * "vision online ok answerLen=", "vision online empty answer",
 * "vision online failed reason=".
 */
object VisionOnline {

    private const val TAG = "RaeesVisionOnline"
    private const val PREFS_NAME = "vision_online_prefs"
    private const val KEY_ONLINE_ALLOWED = "online_allowed"
    private const val VISION_PATH = "/api/vision"
    private const val MAX_SIDE_PX = 1024
    private const val JPEG_QUALITY = 80

    data class OnlineResult(
        val ok: Boolean,
        val answer: String,
        val reason: String
    )

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Online vision ki ijazat hai ya nahi, default OFF. */
    fun isOnlineAllowed(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ONLINE_ALLOWED, false)

    /** Online vision ki ijazat on/off karo, log marker ke saath. */
    fun setOnlineAllowed(context: Context, allowed: Boolean) {
        prefs(context).edit().putBoolean(KEY_ONLINE_ALLOWED, allowed).apply()
        Log.d(TAG, "vision online allowed=$allowed")
    }

    /**
     * Sawal tayyar karo (pure): khaali sawal ho to default
     * sawal, warna user ka sawal wesa hi.
     */
    fun buildQuestion(question: String): String {
        val clean = question.trim()
        return if (clean.isBlank()) {
            "Ye kya hai? Urdu mein batayo."
        } else {
            clean
        }
    }

    /** Honest-fail code hai ya nahi (401 ya 404, Step 12 wala). */
    fun isHonestFailCode(code: Int): Boolean = code == 401 || code == 404

    /**
     * Bitmap se base64 JPEG banao (pure-ish, Android API):
     * pehle chhota karo (1024 side), phir JPEG 80, phir base64.
     * Khaali bitmap ho to khaali string.
     */
    fun jpegBase64(bitmap: Bitmap?): String {
        if (bitmap == null) return ""
        return try {
            val longest = maxOf(bitmap.width, bitmap.height)
            val scaled = if (longest <= MAX_SIDE_PX) {
                bitmap
            } else {
                val scale = MAX_SIDE_PX.toFloat() / longest.toFloat()
                val width = (bitmap.width * scale).toInt().coerceAtLeast(1)
                val height = (bitmap.height * scale).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(bitmap, width, height, true)
            }
            val stream = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, stream)
            Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
        } catch (e: Exception) {
            Log.d(TAG, "vision online jpeg nahi bana: ${e.message}")
            ""
        }
    }

    /**
     * Online sawal poocho: ijazat, server, token, internet,
     * phir POST. Sab background thread par. Callback bhi
     * background thread par aata hai, UI ho to runOnUiThread
     * karo. Koi fake jawab nahi.
     */
    fun askOnline(
        context: Context,
        bitmap: Bitmap?,
        question: String,
        offlineLine: String,
        isOnline: Boolean,
        onDone: (OnlineResult) -> Unit
    ) {
        if (!isOnlineAllowed(context)) {
            Log.d(TAG, "vision online not allowed")
            onDone(
                OnlineResult(
                    false, "",
                    "Online vision band hai, ijazat dein to chalega."
                )
            )
            return
        }
        val userId = ServerSync.currentUserId(context)
        val server = TokenStore.getServer(context).trimEnd('/')
        if (server.isBlank()) {
            Log.d(TAG, "vision online no server")
            onDone(
                OnlineResult(
                    false, "",
                    "Server connect nahi hai, online vision nahi ho sakta."
                )
            )
            return
        }
        val token = TokenStore.getToken(context)
        if (token.isBlank()) {
            Log.d(TAG, "vision online no token")
            onDone(
                OnlineResult(
                    false, "",
                    "Server token nahi hai, online vision nahi ho sakta."
                )
            )
            return
        }
        if (!isOnline) {
            Log.d(TAG, "vision online offline")
            onDone(
                OnlineResult(
                    false, "",
                    "Internet nahi hai, online vision nahi ho sakta."
                )
            )
            return
        }
        val imageBase64 = jpegBase64(bitmap)
        if (imageBase64.isBlank()) {
            Log.d(TAG, "vision online no image")
            onDone(
                OnlineResult(
                    false, "",
                    "Photo nahi mili, online vision nahi ho sakta."
                )
            )
            return
        }
        Thread {
            val payload = JSONObject().apply {
                put("user", userId)
                put("question", buildQuestion(question))
                put("offlineLine", offlineLine)
                put("image", imageBase64)
            }
            val body = payload.toString()
                .toRequestBody("application/json; charset=utf-8".toMediaType())
            val request = Request.Builder()
                .url(server + VISION_PATH)
                .header("Authorization", "Bearer $token")
                .header("X-Raees-User", userId)
                .header("X-Raees-Key", ServerSync.userKey(context, userId))
                .post(body)
                .build()
            try {
                httpClient.newCall(request).execute().use { response ->
                    val responseBody = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        Log.d(TAG, "vision online server code=${response.code}")
                        onDone(
                            OnlineResult(
                                false, "",
                                "Server ne online jawab nahi diya, code=${response.code}."
                            )
                        )
                        return@use
                    }
                    val answerText = try {
                        JSONObject(responseBody).optString("answer", "").trim()
                    } catch (e: Exception) {
                        ""
                    }
                    if (answerText.isBlank()) {
                        Log.d(TAG, "vision online empty answer")
                        onDone(
                            OnlineResult(
                                false, "",
                                "Server ne khaali jawab diya."
                            )
                        )
                    } else {
                        Log.d(TAG, "vision online ok answerLen=${answerText.length}")
                        onDone(OnlineResult(true, answerText, "ok"))
                    }
                }
            } catch (e: Exception) {
                Log.d(TAG, "vision online failed reason=${e.message}")
                onDone(
                    OnlineResult(
                        false, "",
                        "Online vision nahi ho saka, server ya internet check karein."
                    )
                )
            }
        }.start()
    }
}
