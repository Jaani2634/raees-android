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
     * Step 3: facts ko kind milta hai (short = aaj ki baat).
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

    /** Fact save karo, kind ke sath (short, long, entity). Secret kabhi nahi. */
    fun saveFact(
        context: Context,
        key: String,
        value: String,
        category: String,
        source: String,
        kind: String = "short"
    ): Long {
        if (LearningLog.looksLikeSecret(value)) return -1L
        return try {
            RaeesDatabase.get(context).memoryDao().insert(
                MemoryFactEntity(
                    key = key.trim().take(100),
                    value = value.trim().take(500),
                    category = category,
                    source = source,
                    timestamp = System.currentTimeMillis(),
                    kind = kind
                )
            )
        } catch (e: Exception) {
            -1L
        }
    }

    /** Is kind ke facts (short, long, entity), naye pehle. */
    fun factsByKind(context: Context, kind: String, limit: Int = 20): List<MemoryFactEntity> {
        return try {
            RaeesDatabase.get(context).memoryDao().byKind(kind, limit)
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Facts mein lafz dhoondho (keyword recall, RAG ka fallback). */
    fun searchFacts(context: Context, query: String, limit: Int = 5): List<MemoryFactEntity> {
        val words = query.lowercase()
            .split(Regex("[^a-zA-Z0-9\\u0600-\\u06FF]+"))
            .filter { it.length > 2 }.distinct().take(5)
        if (words.isEmpty()) return emptyList()
        return try {
            val db = RaeesDatabase.get(context)
            val found = LinkedHashMap<Long, MemoryFactEntity>()
            for (word in words) {
                for (fact in db.memoryDao().search(word, limit)) {
                    found[fact.id] = fact
                }
            }
            found.values.sortedByDescending { it.timestamp }.take(limit)
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * Unsynced yaadein server par bhejta hai. Offline ho to kuch nahi hota.
     * NOTE (Step 3): sirf memory_facts sync hote hain. Rules, entities
     * aur learning log KABHI server par nahi jate.
     */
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
