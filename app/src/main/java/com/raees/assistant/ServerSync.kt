package com.raees.assistant

import android.content.Context
import android.util.Log
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Step 12 (v0.1.9, Full Plan Section 2 H.41, test 86): server
 * sync, phone plus dashboard.
 *
 * Rules (plan):
 * - Sirf ijazat se: default OFF hai, user khud on kare.
 * - Row isolation: har row par ownerUserId hota hai, upload
 *   par sirf apni rows jati hain, download par sirf apni
 *   rows save hoti hain, doosre user ki row aaye to phenk
 *   di jati hai aur log mein likha jata hai.
 * - Per-user key: har user ki alag key hoti hai, Keystore
 *   se encrypt karke save hoti hai, kabhi log nahi hoti.
 * - Server ya token na ho to saaf kaho ke sync nahi hai,
 *   fake sync kabhi nahi dikhao. Offline ho to bhi saaf kaho.
 *
 * Server Raees dashboard hai (TokenStore ka server URL).
 * Endpoint /api/sync hai; agar server par ye endpoint nahi
 * hai to 404 aata hai aur sync saaf fail kehta hai.
 * Downloaded rows PerUserMemory mein save hoti hain, alag
 * file mein, har user ki alag (Step 10).
 */
object ServerSync {

    private const val TAG = "RaeesSync"
    private const val PREFS = "raees_sync"
    private const val KEY_ALLOWED = "allowed"
    private const val KEY_USER_ID = "user_id"
    private const val DEFAULT_USER_ID = "junaid"
    private const val SYNC_PATH = "/api/sync"

    data class SyncRow(
        val ownerUserId: String,
        val kind: String,
        val key: String,
        val value: String,
        val updatedAt: Long = System.currentTimeMillis()
    )

    data class SyncResult(
        val ok: Boolean,
        val uploaded: Int,
        val downloaded: Int,
        val message: String
    )

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Sync ki ijazat hai ya nahi, default OFF. */
    fun isAllowed(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ALLOWED, false)

    /** Sync ki ijazat on/off karo, log marker ke saath. */
    fun setAllowed(context: Context, allowed: Boolean) {
        prefs(context).edit().putBoolean(KEY_ALLOWED, allowed).apply()
        Log.d(TAG, "sync allowed=$allowed")
    }

    /** Abhi ka user id, default "junaid" (PerUserMemory wala). */
    fun currentUserId(context: Context): String =
        prefs(context).getString(KEY_USER_ID, DEFAULT_USER_ID).orEmpty()
            .ifBlank { DEFAULT_USER_ID }

    /** User id badlo (Step 13 onboarding mein kaam aayega). */
    fun setCurrentUserId(context: Context, userId: String) {
        val safe = userId.trim().ifBlank { DEFAULT_USER_ID }
        prefs(context).edit().putString(KEY_USER_ID, safe).apply()
        Log.d(TAG, "sync user id=$safe")
    }

    /**
     * Per-user key: Keystore se encrypt karke save hoti hai.
     * Keystore na chale to plain UUID save hota hai (phir bhi
     * har user ki alag key hoti hai), lekin key kabhi log
     * nahi hoti.
     */
    fun userKey(context: Context, userId: String): String {
        val keyName = "key_$userId"
        val stored = prefs(context).getString(keyName, "").orEmpty()
        if (stored.isNotBlank()) {
            val plain = try {
                KeystoreHelper.decrypt(stored)?.let { String(it) }
            } catch (e: Exception) {
                null
            }
            if (!plain.isNullOrBlank()) return plain
            if (stored.length == 36 && stored.contains("-")) return stored
        }
        val fresh = UUID.randomUUID().toString()
        val saved = try {
            KeystoreHelper.encrypt(fresh.toByteArray())
        } catch (e: Exception) {
            null
        }
        prefs(context).edit()
            .putString(keyName, saved ?: fresh).apply()
        Log.d(TAG, "sync key banayi user=$userId")
        return fresh
    }

    /** Upload ke liye sirf apni rows rakho, baqi phenko. */
    fun filterForUser(rows: List<SyncRow>, userId: String): List<SyncRow> {
        val kept = rows.filter { it.ownerUserId == userId }
        Log.d(TAG, "sync rows filtered owner=$userId total=${rows.size} kept=${kept.size}")
        return kept
    }

    /** Download mein doosre user ki rows aayein to phenk do. */
    fun filterDownloaded(rows: List<SyncRow>, userId: String): List<SyncRow> {
        val kept = rows.filter { it.ownerUserId == userId }
        val dropped = rows.size - kept.size
        if (dropped > 0) {
            Log.d(TAG, "sync foreign dropped=$dropped")
        }
        return kept
    }

    /** SyncRow ko JSON mein badlo. */
    fun rowToJson(row: SyncRow): JSONObject =
        JSONObject().apply {
            put("owner", row.ownerUserId)
            put("kind", row.kind)
            put("key", row.key)
            put("value", row.value)
            put("updatedAt", row.updatedAt)
        }

    /** JSON se SyncRow banao, kharab row par null. */
    fun rowFromJson(obj: JSONObject): SyncRow? {
        return try {
            SyncRow(
                ownerUserId = obj.optString("owner", ""),
                kind = obj.optString("kind", ""),
                key = obj.optString("key", ""),
                value = obj.optString("value", ""),
                updatedAt = obj.optLong("updatedAt", 0L)
            ).takeIf { it.ownerUserId.isNotBlank() && it.key.isNotBlank() }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Sync chalao: ijazat, server, token, internet, phir POST.
     * Sab background thread par. Koi fake success nahi.
     */
    fun sync(
        context: Context,
        rowsToUpload: List<SyncRow>,
        isOnline: Boolean,
        onDone: (SyncResult) -> Unit
    ) {
        val userId = currentUserId(context)
        if (!isAllowed(context)) {
            Log.d(TAG, "sync not allowed")
            onDone(SyncResult(false, 0, 0, "Sync band hai, ijazat dein to chalega."))
            return
        }
        val server = TokenStore.getServer(context).trimEnd('/')
        if (server.isBlank()) {
            Log.d(TAG, "sync no server")
            onDone(SyncResult(false, 0, 0, "Server connect nahi hai, sync nahi ho sakta."))
            return
        }
        val token = TokenStore.getToken(context)
        if (token.isBlank()) {
            Log.d(TAG, "sync no token")
            onDone(SyncResult(false, 0, 0, "Server token nahi hai, sync nahi ho sakta."))
            return
        }
        if (!isOnline) {
            Log.d(TAG, "sync offline")
            onDone(SyncResult(false, 0, 0, "Internet nahi hai, sync nahi ho sakta."))
            return
        }
        Thread {
            val mine = filterForUser(rowsToUpload, userId)
            val payload = JSONObject().apply {
                put("user", userId)
                val rowsArray = JSONArray()
                for (row in mine) rowsArray.put(rowToJson(row))
                put("rows", rowsArray)
            }
            val body = payload.toString()
                .toRequestBody("application/json; charset=utf-8".toMediaType())
            val request = Request.Builder()
                .url(server + SYNC_PATH)
                .header("Authorization", "Bearer $token")
                .header("X-Raees-User", userId)
                .header("X-Raees-Key", userKey(context, userId))
                .post(body)
                .build()
            try {
                httpClient.newCall(request).execute().use { response ->
                    val responseBody = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        Log.d(TAG, "sync server code=${response.code}")
                        onDone(
                            SyncResult(
                                false, 0, 0,
                                "Server ne sync nahi liya, code=${response.code}."
                            )
                        )
                        return@use
                    }
                    val downloaded = mutableListOf<SyncRow>()
                    try {
                        val rowsArray = JSONObject(responseBody).optJSONArray("rows")
                        if (rowsArray != null) {
                            for (i in 0 until rowsArray.length()) {
                                rowFromJson(rowsArray.optJSONObject(i))?.let { downloaded.add(it) }
                            }
                        }
                    } catch (e: Exception) {
                        Log.d(TAG, "sync response parse nahi hua: ${e.message}")
                    }
                    val kept = filterDownloaded(downloaded, userId)
                    var saved = 0
                    for (row in kept) {
                        if (PerUserMemory.put(context, userId, row.kind, row.key, row.value)) {
                            saved++
                        }
                    }
                    Log.d(TAG, "sync done uploaded=${mine.size} downloaded=$saved")
                    onDone(
                        SyncResult(
                            true, mine.size, saved,
                            "Sync ho gaya: ${mine.size} upar gaye, $saved neeche aaye."
                        )
                    )
                }
            } catch (e: Exception) {
                Log.d(TAG, "sync nahi ho saka: ${e.message}")
                onDone(SyncResult(false, 0, 0, "Sync nahi ho saka, server ya internet check karein."))
            }
        }.start()
    }
}
