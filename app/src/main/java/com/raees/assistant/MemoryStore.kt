package com.raees.assistant

import android.content.Context

/**
 * Stage 2 Step 3 (v0.1.8): Teen yaadein — short, long, entity.
 *
 * - Short: aaj ki baat (chat_messages, aaj ke chats).
 * - Long: routine aur pasand (memory_facts, kind = "long").
 * - Entity: log aur cheezain (memory_entities, jaise Ammi, Abu,
 *   dukaan). Entity ke sath confidence aur aakhri istemal hota hai.
 *
 * Recall do raste se: keyword search (hamesha kaam karta hai) aur
 * vector search (EmbeddingHelper + VectorStore, sirf tab jab
 * embedding model download ho). Model na ho to keyword fallback
 * chalta hai, yaadein phir bhi kaam karti hain.
 *
 * Yaadein, rules aur learning log KABHI server par nahi jate.
 * MemoryRepository.syncToServer sirf memory_facts sync karta hai,
 * wo bhi sirf user ke token se.
 *
 * Saare calls synchronous hain: hamesha background thread se
 * call karo.
 */
object MemoryStore {

    /** Entity save karo (purani ho to update). */
    fun saveEntity(
        context: Context,
        name: String,
        kind: String,
        notes: String,
        confidence: Float = 0.7f
    ): Long {
        val cleanName = name.trim().take(100)
        if (cleanName.isEmpty()) return -1L
        if (LearningLog.looksLikeSecret(cleanName) || LearningLog.looksLikeSecret(notes)) {
            return -1L
        }
        return try {
            val db = RaeesDatabase.get(context)
            val now = System.currentTimeMillis()
            val existing = db.entityDao().byName(cleanName)
            if (existing != null) {
                db.entityDao().update(
                    existing.copy(
                        notes = notes.take(500),
                        confidence = confidence.coerceIn(0f, 1f),
                        lastUsed = now
                    )
                )
                existing.id
            } else {
                val id = db.entityDao().insert(
                    MemoryEntityEntity(
                        name = cleanName,
                        kind = kind,
                        notes = notes.take(500),
                        confidence = confidence.coerceIn(0f, 1f),
                        lastUsed = now,
                        created = now
                    )
                )
                indexForSearch(context, "entity:$id", "$cleanName $notes")
                id
            }
        } catch (e: Exception) {
            -1L
        }
    }

    /** Entity dhoondho (naam ya notes mein lafz). */
    fun recallEntities(context: Context, query: String, limit: Int = 3): List<MemoryEntityEntity> {
        val words = queryWords(query)
        if (words.isEmpty()) return emptyList()
        return try {
            val db = RaeesDatabase.get(context)
            val found = LinkedHashMap<Long, MemoryEntityEntity>()
            for (word in words) {
                for (entity in db.entityDao().search(word, limit)) {
                    found[entity.id] = entity
                }
            }
            found.values.sortedByDescending { it.confidence }.take(limit)
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Long-term fact save karo (kind = "long"). */
    fun saveLongFact(
        context: Context,
        key: String,
        value: String,
        category: String,
        source: String
    ): Long {
        if (LearningLog.looksLikeSecret(value)) return -1L
        return try {
            val db = RaeesDatabase.get(context)
            val fact = MemoryFactEntity(
                key = key.trim().take(100),
                value = value.trim().take(500),
                category = category,
                source = source,
                timestamp = System.currentTimeMillis(),
                kind = "long"
            )
            val id = db.memoryDao().insert(fact)
            indexForSearch(context, "fact:$id", "${fact.key} ${fact.value}")
            id
        } catch (e: Exception) {
            -1L
        }
    }

    /**
     * Prompt ke liye yaadon ka text block: pehle keyword recall,
     * phir vector recall (model ho to), phir entities. Khaali ho
     * to khaali string — prompt mein kuch nahi judta.
     */
    fun recallForPrompt(context: Context, query: String): String {
        return try {
            val sb = StringBuilder()
            val seen = HashSet<String>()
            val facts = MemoryRepository.searchFacts(context, query, 5)
            for (fact in facts) {
                val line = "${fact.key}: ${fact.value}"
                if (seen.add(line)) sb.append("- $line\n")
            }
            val vectorHits = vectorRecall(context, query, 5)
            for (hit in vectorHits) {
                val line = hit.text
                if (seen.add(line)) sb.append("- $line\n")
            }
            if (sb.isNotEmpty()) {
                sb.insert(0, "Yaadein (in ko jawab mein istemal karo):\n")
            }
            val entities = recallEntities(context, query, 3)
            if (entities.isNotEmpty()) {
                sb.append("Log aur cheezain:\n")
                for (entity in entities) {
                    sb.append("- ${entity.name} (${entity.kind}): ${entity.notes}\n")
                }
            }
            sb.toString().trim()
        } catch (e: Exception) {
            ""
        }
    }

    /**
     * Vector recall: query embed karo, VectorStore se top 5 lo.
     * Model na ho, ya store khaali ho, to khaali list — keyword
     * recall phir bhi kaam karta hai.
     */
    fun vectorRecall(context: Context, query: String, topK: Int): List<VectorStore.Hit> {
        return try {
            val store = VectorStore(context)
            try {
                if (store.count() == 0) return emptyList()
                val vec = EmbeddingHelper.embed(context, query) ?: return emptyList()
                store.search(vec, topK)
            } finally {
                store.close()
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * Text ko search index mein daalo: embedding banao aur vector
     * store mein save karo. Background thread par, best-effort.
     * Model na ho to kuch nahi hota (keyword recall kaafi hai).
     */
    fun indexForSearch(context: Context, id: String, text: String) {
        Thread {
            try {
                if (!EmbeddingHelper.modelReady(context)) return@Thread
                val vec = EmbeddingHelper.embed(context, text) ?: return@Thread
                val store = VectorStore(context)
                try {
                    store.put(id, text.take(500), vec, 0.8f)
                } finally {
                    store.close()
                }
            } catch (e: Exception) {
            }
        }.start()
    }

    /** Text se entity nikalo: "mera naam X hai", "Ammi/Abu" ka zikr. */
    fun extractEntitiesFromText(context: Context, text: String) {
        try {
            val lower = text.lowercase()
            // Fix round 2: sawal wali baat se entity save mat karo —
            // "Meri Ammi ka naam kya hai?" se "ammi" ke notes sawal
            // se overwrite ho jate aur "Fatima" wala fact kho jata.
            // "Mera naam kya hai?" se "kya hai" naam ki bogus entity
            // bhi nahi banti.
            val isQuestion = lower.contains("?") || lower.contains("kya hai") ||
                lower.contains("kahan") || lower.contains("kaun") ||
                lower.contains("kab ") || lower.trim().startsWith("kya ")
            if (isQuestion) return
            val nameMatch = Regex("mera naam ([a-zA-Z ]{2,30})").find(lower)
            if (nameMatch != null) {
                saveEntity(context, nameMatch.groupValues[1].trim(), "person", "User ka naam", 0.9f)
            }
            val people = listOf("ammi", "abu", "ami", "bhai", "behen", "dost")
            for (person in people) {
                if (lower.contains(person)) {
                    saveEntity(context, person, "person", text.take(200), 0.6f)
                }
            }
        } catch (e: Exception) {
        }
    }

    /** Aik topic ka sab kuch bhool jao: rules, entities, facts, vectors. */
    fun forgetTopic(context: Context, topic: String): Boolean {
        val word = topic.trim()
        if (word.isEmpty()) return false
        return try {
            val db = RaeesDatabase.get(context)
            db.ruleDao().deleteMatching(word)
            db.entityDao().deleteMatching(word)
            db.memoryDao().deleteMatching(word)
            val store = VectorStore(context)
            try {
                val hits = store.keywordSearch(word, 50)
                for (hit in hits) store.delete(hit.id)
            } finally {
                store.close()
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun queryWords(query: String): List<String> {
        return query.lowercase()
            .split(Regex("[^a-zA-Z0-9\\u0600-\\u06FF]+"))
            .filter { it.length > 2 }
            .distinct()
            .take(5)
    }
}
