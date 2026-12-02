package com.raees.assistant

import android.content.Context
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Memory repository: baatein save, yaadein nikalna, server se sync.
 * Sync sirf online hone par hota hai, POST /api/memory par, token ke sath.
 * Offline ho to sab local hi rehta hai.
 */
object MemoryRepository {

    fun saveChat(context: Context, who: String, text: String, emotion: String) {
        Thread {
            try {
                RaeesDatabase.get(context).chatDao().insert(
                    ChatMessageEntity(
                        who = who,
                        text = text,
                        emotion = emotion,
                        timestamp = System.currentTimeMillis()
                    )
                )
            } catch (e: Exception) {
            }
        }.start()
    }

    fun todayChats(context: Context): List<ChatMessageEntity> {
        return try {
            val startOfDay = java.util.Calendar.getInstance().apply {
                set(java.util.Calendar.HOUR_OF_DAY, 0)
                set(java.util.Calendar.MINUTE, 0)
                set(java.util.Calendar.SECOND, 0)
            }.timeInMillis
            RaeesDatabase.get(context).chatDao().since(startOfDay)
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * Din ki baaton se yaadein nikalta hai. Simple rules:
     * "mera naam X hai" -> naam, "mujhe X pasand hai" -> pasand,
     * "yaad rakhna X" -> yaad. Har raat DailySummaryWorker ye chalata hai.
     */
    fun extractFacts(context: Context, chats: List<ChatMessageEntity>): List<MemoryFactEntity> {
        val facts = mutableListOf<MemoryFactEntity>()
        val now = System.currentTimeMillis()
        for (chat in chats) {
            if (chat.who != "Aap") continue
            val text = chat.text
            val lower = text.lowercase()
            val nameMatch = Regex("mera naam ([a-zA-Z ]{2,30})").find(lower)
            if (nameMatch != null) {
                facts.add(MemoryFactEntity(key = "naam", value = nameMatch.groupValues[1].trim(), category = "personal", source = "chat", timestamp = now))
            }
            val likeMatch = Regex("mujhe (.+) pasand (hai|hain)").find(lower)
            if (likeMatch != null) {
                facts.add(MemoryFactEntity(key = "pasand", value = likeMatch.groupValues[1].trim(), category = "preference", source = "chat", timestamp = now))
            }
            val rememberMatch = Regex("yaad rakh(na|o)? (.+)").find(lower)
            if (rememberMatch != null) {
                facts.add(MemoryFactEntity(key = "yaad", value = rememberMatch.groupValues[2].trim(), category = "note", source = "chat", timestamp = now))
            }
        }
        val db = RaeesDatabase.get(context)
        for (fact in facts) {
            try {
                val existing = db.memoryDao().byKey(fact.key)
                if (existing == null) db.memoryDao().insert(fact)
            } catch (e: Exception) {
            }
        }
        return facts
    }

    /** Unsynced yaadein server par bhejta hai. Offline ho to kuch nahi hota. */
    fun syncToServer(context: Context, server: String, token: String) {
        if (token.isBlank()) return
        try {
            val db = RaeesDatabase.get(context)
            val pending = db.memoryDao().unsynced()
            if (pending.isEmpty()) return
            val client = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build()
            val jsonType = "application/json; charset=utf-8".toMediaType()
            for (fact in pending) {
                val body = JSONObject()
                    .put("key", fact.key)
                    .put("value", fact.value)
                    .put("category", fact.category)
                    .toString().toRequestBody(jsonType)
                val req = Request.Builder()
                    .url("$server/api/memory")
                    .addHeader("X-Raees-Token", token)
                    .post(body)
                    .build()
                client.newCall(req).execute().use { response ->
                    if (response.isSuccessful) {
                        db.memoryDao().update(fact.copy(synced = true))
                    }
                }
            }
        } catch (e: Exception) {
        }
    }
}
