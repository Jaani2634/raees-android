package com.raees.assistant

import android.content.Context
import android.util.Log
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Step 7 (v0.1.9, Section 11.4 aur 11.8): server dashboard Key
 * Manager ki status app mein dikhao.
 *
 * Server routes (server.py, pehle se hain): GET /api/keys/status
 * (har key configured ya nahi, test ok ya fail, masked value) aur
 * POST /api/keys/delete (Step 7 mein naya, Urdu confirm ke baad).
 * App mein koi per-provider Key Manager nahi hai, app mein sirf
 * TokenStore hai (aik Raees server token aur server URL), is liye
 * ye file server se status parhti hai.
 *
 * Key ki poori value kabhi screen, log ya status mein nahi aati:
 * server sirf masked value deta hai (pehle 4 aur aakhri 2
 * characters), aur app use hi dikhata hai. Key missing ho to app
 * offline mode mein chale aur Urdu mein saaf bataye ke kaun si key
 * chahiye, error loop mein na phanse.
 *
 * Callbacks background thread par aate hain (OkHttp enqueue),
 * caller runOnUiThread se UI update kare.
 */
object KeyStatus {

    private const val TAG = "RaeesKeyStatus"

    data class KeyRow(
        val kind: String,
        val label: String,
        val configured: Boolean,
        val masked: String,
        val testOk: Boolean?,
        val testMessage: String,
        val testTime: String
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private fun baseUrl(context: Context): String? {
        val s = TokenStore.getServer(context).trim().trimEnd('/')
        if (s.isBlank()) return null
        return if (s.startsWith("http://") || s.startsWith("https://")) s else "https://$s"
    }

    /**
     * Server se /api/keys/status parho. Token na ho to fori null
     * (network call hi nahi), warna rows ya null (rabta nahi hua).
     * Kabhi exception nahi phenkta.
     */
    fun fetch(context: Context, onResult: (List<KeyRow>?) -> Unit) {
        val token = TokenStore.getToken(context)
        if (token.isBlank()) {
            Log.d(TAG, "fetch skip: no token")
            onResult(null)
            return
        }
        val base = baseUrl(context)
        if (base == null) {
            Log.d(TAG, "fetch skip: no server")
            onResult(null)
            return
        }
        Thread {
            val rows = try {
                val req = Request.Builder()
                    .url("$base/api/keys/status")
                    .addHeader("X-Raees-Token", token)
                    .get()
                    .build()
                client.newCall(req).execute().use { response ->
                    if (!response.isSuccessful) {
                        Log.d(TAG, "fetch failed: server ${response.code}")
                        null
                    } else {
                        parseRows(response.body?.string().orEmpty())
                    }
                }
            } catch (e: Exception) {
                Log.d(TAG, "fetch failed: ${e.message}")
                null
            }
            if (rows != null) {
                Log.d(TAG, "fetch ok rows=${rows.size} configured=${rows.count { it.configured }}")
            }
            onResult(rows)
        }.start()
    }

    private fun parseRows(body: String): List<KeyRow>? {
        return try {
            val arr = JSONObject(body).optJSONArray("keys") ?: return null
            val out = ArrayList<KeyRow>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val testOkRaw = o.opt("test_ok")
                out.add(
                    KeyRow(
                        kind = o.optString("kind", ""),
                        label = o.optString("label", ""),
                        configured = o.optBoolean("configured", false),
                        masked = o.optString("masked", ""),
                        testOk = if (testOkRaw is Boolean) testOkRaw else null,
                        testMessage = o.optString("test_message", ""),
                        testTime = o.optString("test_time", "")
                    )
                )
            }
            out
        } catch (e: Exception) {
            Log.d(TAG, "parse failed: ${e.message}")
            null
        }
    }

    /** Kaun si keys missing hain (labels ki list). */
    fun missingLabels(rows: List<KeyRow>): List<String> {
        return rows.filter { !it.configured }.map { it.label }
    }

    /** Key missing ho to Urdu mein batao kaun si key chahiye.
     * Sab theek hon to khaali string. */
    fun missingMessage(rows: List<KeyRow>): String {
        val missing = rows.filter { !it.configured }
        if (missing.isEmpty()) return ""
        val first = missing.first()
        val extra = if (missing.size > 1) " Aur ${missing.size - 1} key bhi nahi hai." else ""
        return "${first.label} nahi hai, dashboard Key Manager mein ${first.label} paste karein, abhi offline mode mein chal raha hun.$extra"
    }

    /**
     * Server par key delete karo (POST /api/keys/delete, confirm
     * ke sath). Callback (ok, message). Server se rabta na ho ya
     * token ghalat ho to (false, saaf message), crash nahi.
     * Key ki value is call mein kahin nahi jati, sirf kind.
     */
    fun deleteKey(context: Context, kind: String, onResult: (Boolean, String) -> Unit) {
        val token = TokenStore.getToken(context)
        val base = baseUrl(context)
        if (token.isBlank() || base == null) {
            Log.d(TAG, "delete skip: no token or server kind=$kind")
            onResult(false, "Server se rabta nahi hua, key delete nahi ho saki")
            return
        }
        Thread {
            val result: Pair<Boolean, String> = try {
                val body = JSONObject()
                    .put("kind", kind)
                    .put("confirm", true)
                    .toString()
                    .toRequestBody(jsonType)
                val req = Request.Builder()
                    .url("$base/api/keys/delete")
                    .addHeader("X-Raees-Token", token)
                    .post(body)
                    .build()
                client.newCall(req).execute().use { response ->
                    val text = response.body?.string().orEmpty()
                    val msg = try {
                        val obj = JSONObject(text)
                        obj.optString("message", obj.optString("error", ""))
                    } catch (e: Exception) {
                        ""
                    }
                    if (response.isSuccessful) {
                        Log.d(TAG, "delete ok kind=$kind")
                        true to if (msg.isNotBlank()) msg else "Key delete ho gayi"
                    } else {
                        Log.d(TAG, "delete failed kind=$kind code=${response.code}")
                        false to if (msg.isNotBlank()) msg else "Key delete nahi ho saki, server ne ${response.code} diya"
                    }
                }
            } catch (e: Exception) {
                Log.d(TAG, "delete failed kind=$kind: ${e.message}")
                false to "Server se rabta nahi hua, key delete nahi ho saki"
            }
            onResult(result.first, result.second)
        }.start()
    }

    /**
     * Emulator test ke liye demo rows (TestHookReceiver, debug
     * build hi). Koi asal key value nahi hai: masked values bhi
     * sirf misaal hain, aur groq jaan boojh kar missing hai taake
     * offline mode aur Urdu message test ho sake.
     */
    fun testModeRows(): List<KeyRow> {
        return listOf(
            KeyRow(
                kind = "gemini",
                label = "Gemini API key",
                configured = true,
                masked = "AIza****42",
                testOk = true,
                testMessage = "Gemini key theek hai, models list mil gayi.",
                testTime = ""
            ),
            KeyRow(
                kind = "groq",
                label = "Groq API key",
                configured = false,
                masked = "",
                testOk = false,
                testMessage = "Key delete kar di gayi hai.",
                testTime = ""
            ),
            KeyRow(
                kind = "openrouter",
                label = "OpenRouter API key",
                configured = true,
                masked = "sk-o****12",
                testOk = true,
                testMessage = "OpenRouter key theek hai, key verify ho gayi.",
                testTime = ""
            )
        )
    }
}
