package com.raees.assistant

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Stage 2 Step 3 (v0.1.8): Vector store, RAG ke liye.
 *
 * Design faisla (verify kar ke): sqlite-vec ki license MIT/Apache-2.0
 * dual hai (verify hua, asg017/sqlite-vec), lekin Android ke liye
 * us ka koi Gradle package ya .aar nahi hai — official page ke
 * mutabiq sirf pre-compiled loadable .so milta hai, aur .aar support
 * "future releases" mein aayega. Android ka framework SQLite
 * extension load nahi karne deta, is liye sqlite-vec ko seedha
 * istemal nahi kar sakte. Is liye VectorStore vectors ko plain
 * SQLite mein BLOB ke tor par rakhta hai aur top-K cosine search
 * Kotlin mein karta hai. Raees ki personal memory chhoti hai
 * (chand hazaar vectors, 384-dim), is liye full scan tez hai.
 * Future upgrade: sqlite-vec ka vec0 virtual table, jab prebuilt
 * .so vendored ho ya bundled SQLite aaye — tab sirf ye file
 * badlegi, baqi code wesa hi rahega.
 *
 * Vectors alag file mein hain (vectors.db), Room ke raees.db mein
 * nahi, kyun ke Room sqlite-vec ko manage nahi karta aur BLOB
 * vectors ko Room entities mein rakhna bhari hai.
 *
 * Saare calls synchronous hain: hamesha background thread se
 * call karo. VectorStore ko istemal ke baad close karo.
 */
class VectorStore(context: Context) {

    data class Hit(val id: String, val text: String, val similarity: Float)

    private val helper = object : SQLiteOpenHelper(context, "vectors.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS vectors (id TEXT PRIMARY KEY, text TEXT NOT NULL, vector BLOB NOT NULL, score REAL NOT NULL, created INTEGER NOT NULL)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            db.execSQL("DROP TABLE IF EXISTS vectors")
            onCreate(db)
        }
    }

    fun close() {
        try {
            helper.close()
        } catch (e: Exception) {
        }
    }

    /** Vector save karo (purana ho to replace). score: base score 0-1. */
    fun put(id: String, text: String, vector: FloatArray, score: Float) {
        try {
            val values = ContentValues().apply {
                put("id", id)
                put("text", text)
                put("vector", floatArrayToBytes(vector))
                put("score", score.toDouble())
                put("created", System.currentTimeMillis())
            }
            helper.writableDatabase.insertWithOnConflict(
                "vectors", null, values, SQLiteDatabase.CONFLICT_REPLACE
            )
        } catch (e: Exception) {
        }
    }

    fun delete(id: String) {
        try {
            helper.writableDatabase.delete("vectors", "id = ?", arrayOf(id))
        } catch (e: Exception) {
        }
    }

    fun clear() {
        try {
            helper.writableDatabase.delete("vectors", null, null)
        } catch (e: Exception) {
        }
    }

    fun count(): Int {
        return try {
            helper.readableDatabase.rawQuery("SELECT COUNT(*) FROM vectors", null).use { c ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }
        } catch (e: Exception) {
            0
        }
    }

    /**
     * Top-K semantic search: cosine similarity, phir score decay.
     * Purani memory ka score waqt ke sath halka hota hai: har din
     * 0.97 guna (30 din mein taqreeban 0.4). Effective score =
     * cosine * stored score * decay. Sirf wohi lo jin ka effective
     * score 0.30 se upar ho, warna ghalat yaad jawab kharab karegi.
     */
    fun search(query: FloatArray, topK: Int): List<Hit> {
        val out = mutableListOf<Hit>()
        try {
            val now = System.currentTimeMillis()
            helper.readableDatabase.rawQuery(
                "SELECT id, text, vector, score, created FROM vectors", null
            ).use { c ->
                val idIdx = c.getColumnIndex("id")
                val textIdx = c.getColumnIndex("text")
                val vecIdx = c.getColumnIndex("vector")
                val scoreIdx = c.getColumnIndex("score")
                val createdIdx = c.getColumnIndex("created")
                while (c.moveToNext()) {
                    val vec = bytesToFloatArray(c.getBlob(vecIdx)) ?: continue
                    if (vec.size != query.size) continue
                    val cosine = cosineSimilarity(query, vec)
                    if (cosine < 0.20f) continue
                    val days = ((now - c.getLong(createdIdx)) / 86_400_000L).toDouble()
                    val decay = Math.pow(0.97, days)
                    val effective = (cosine * c.getFloat(scoreIdx) * decay).toFloat()
                    if (effective < 0.30f) continue
                    out.add(Hit(c.getString(idIdx), c.getString(textIdx), effective))
                }
            }
        } catch (e: Exception) {
        }
        out.sortByDescending { it.similarity }
        return out.take(topK)
    }

    /**
     * Keyword fallback: embedding model na ho to text mein lafz
     * dhoondho. Har lafz par LIKE, nayi yaadein pehle.
     */
    fun keywordSearch(query: String, topK: Int): List<Hit> {
        val words = query.lowercase().split(Regex("[^a-zA-Z0-9\\u0600-\\u06FF]+"))
            .filter { it.length > 2 }.distinct().take(5)
        if (words.isEmpty()) return emptyList()
        val out = mutableListOf<Hit>()
        try {
            val where = words.joinToString(" OR ") { "text LIKE ?" }
            val args = words.map { "%$it%" }.toTypedArray()
            helper.readableDatabase.query(
                "vectors", arrayOf("id", "text"),
                where, args, null, null, "created DESC", topK.toString()
            ).use { c ->
                val idIdx = c.getColumnIndex("id")
                val textIdx = c.getColumnIndex("text")
                while (c.moveToNext()) {
                    out.add(Hit(c.getString(idIdx), c.getString(textIdx), 0.5f))
                }
            }
        } catch (e: Exception) {
        }
        return out
    }

    private fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        for (i in a.indices) {
            dot += a[i].toDouble() * b[i].toDouble()
            normA += a[i].toDouble() * a[i].toDouble()
            normB += b[i].toDouble() * b[i].toDouble()
        }
        if (normA == 0.0 || normB == 0.0) return 0f
        return (dot / (Math.sqrt(normA) * Math.sqrt(normB))).toFloat()
    }

    private fun floatArrayToBytes(v: FloatArray): ByteArray {
        val buf = ByteBuffer.allocate(v.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (f in v) buf.putFloat(f)
        return buf.array()
    }

    private fun bytesToFloatArray(bytes: ByteArray?): FloatArray? {
        if (bytes == null || bytes.size % 4 != 0) return null
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val out = FloatArray(bytes.size / 4)
        buf.asFloatBuffer().get(out)
        return out
    }
}
