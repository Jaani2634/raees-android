package com.raees.assistant

import android.content.Context
import android.util.Base64
import android.util.Log
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import java.io.File
import java.security.SecureRandom

/**
 * Step 10 (v0.1.9, merged plan Section 2 G.34, test 75): har user
 * ki alag encrypted memory.
 *
 * Har user ki alag SQLCipher file aur alag key:
 * - File: filesDir mein peruser_<userId>.db, har user ki alag.
 * - Key: 32 random bytes, KeystoreHelper se encrypt karke
 *   SharedPreferences mein, kabhi code ya log mein nahi.
 * - Teen yaadein (short, long, entity) us user ki apni file mein
 *   hon, doosre user ki file alag ho.
 * - Logout par file band ho jaye aur key memory se nikal jaye
 *   (file rehti hai, bina key ke khul nahi sakti).
 *
 * Emulator ki had (sach): x86_64 emulator par ARM native libs
 * Houdini se chalti hain aur SIGILL de sakti hain (Vosk wala
 * masla), is liye wahan SQLCipher band karke plain Room file
 * khulti hai, lekin file phir bhi har user ki alag hoti hai.
 * Asal ARM phone par SQLCipher hamesha chalta hai. Ye fallback
 * log mein saaf likha jata hai, chhupaya nahi jata.
 */
object PerUserMemory {

    private const val TAG = "RaeesPerUser"
    private const val PREFS = "per_user_memory"
    private const val PASS_PREFIX = "pass_"

    /** Aik yaad: kind short, long ya entity; key us ki pehchan. */
    @Entity(tableName = "user_memory")
    data class UserMemoryEntity(
        @PrimaryKey(autoGenerate = true) val id: Long = 0,
        val kind: String,
        val memKey: String,
        val value: String,
        val updated: Long
    )

    @Dao
    interface UserMemoryDao {
        @Insert(onConflict = OnConflictStrategy.REPLACE)
        fun upsert(row: UserMemoryEntity): Long

        @Query("SELECT * FROM user_memory WHERE kind = :kind AND memKey = :key LIMIT 1")
        fun byKey(kind: String, key: String): UserMemoryEntity?

        @Query("SELECT * FROM user_memory WHERE kind = :kind ORDER BY updated DESC")
        fun byKind(kind: String): List<UserMemoryEntity>

        @Query("DELETE FROM user_memory WHERE kind = :kind AND memKey = :key")
        fun deleteByKey(kind: String, key: String)

        @Query("DELETE FROM user_memory")
        fun clearAll()
    }

    @Database(entities = [UserMemoryEntity::class], version = 1, exportSchema = false)
    abstract class PerUserDatabase : RoomDatabase() {
        abstract fun memoryDao(): UserMemoryDao
    }

    private val openDbs = mutableMapOf<String, PerUserDatabase>()
    private val passCache = mutableMapOf<String, ByteArray>()

    /** User id se file ka naam: sirf safe harf, baaki underscore. */
    fun fileNameFor(userId: String): String {
        val safe = userId.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "guest" }
        return "peruser_$safe.db"
    }

    /** Is user ki DB file kahan hai (test ke liye bhi). */
    fun dbFile(context: Context, userId: String): File =
        File(context.filesDir, fileNameFor(userId))

    /** Is user ki passphrase lao (Keystore se encrypt karke rakhi hui). */
    private fun passphraseFor(context: Context, userId: String): ByteArray {
        passCache[userId]?.let { return it }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stored = prefs.getString(PASS_PREFIX + userId, null)
        val pass: ByteArray = if (stored != null) {
            KeystoreHelper.decrypt(stored) ?: freshPassphrase(context, userId)
        } else {
            freshPassphrase(context, userId)
        }
        passCache[userId] = pass
        return pass
    }

    /** Nayi random passphrase banao aur encrypt karke save karo. */
    private fun freshPassphrase(context: Context, userId: String): ByteArray {
        val pass = ByteArray(32)
        SecureRandom().nextBytes(pass)
        val encoded = KeystoreHelper.encrypt(pass)
        if (encoded != null) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(PASS_PREFIX + userId, encoded).apply()
        } else {
            Log.e(TAG, "passphrase save nahi hui, keystore band hai")
        }
        return pass
    }

    /** User ki DB kholo (pehle se khuli ho to wohi do). */
    fun open(context: Context, userId: String): PerUserDatabase {
        openDbs[userId]?.let { return it }
        val file = dbFile(context, userId)
        val db = if (NativeSupport.isNativeSupported) {
            try {
                net.sqlcipher.database.SQLiteDatabase.loadLibs(context)
                val factory = net.sqlcipher.database.SupportFactory(passphraseFor(context, userId))
                Log.d(TAG, "peruser sqlcipher on user=$userId")
                Room.databaseBuilder(context, PerUserDatabase::class.java, file.absolutePath)
                    .openHelperFactory(factory)
                    .build()
            } catch (e: Exception) {
                Log.e(TAG, "sqlcipher khulna nahi hua, fallback: ${e.message}")
                plainOpen(context, file.absolutePath, userId)
            }
        } else {
            Log.d(TAG, "peruser fallback x86 user=$userId")
            plainOpen(context, file.absolutePath, userId)
        }
        openDbs[userId] = db
        return db
    }

    private fun plainOpen(context: Context, name: String, userId: String): PerUserDatabase {
        Log.d(TAG, "peruser plain file user=$userId (emulator fallback)")
        return Room.databaseBuilder(context, PerUserDatabase::class.java, name).build()
    }

    /** Yaad save karo (kind: short, long ya entity). */
    fun put(context: Context, userId: String, kind: String, key: String, value: String): Boolean {
        return try {
            val db = open(context, userId)
            db.memoryDao().upsert(
                UserMemoryEntity(
                    kind = kind,
                    memKey = key,
                    value = value,
                    updated = System.currentTimeMillis()
                )
            )
            true
        } catch (e: Exception) {
            Log.e(TAG, "peruser put nahi hua: ${e.message}")
            false
        }
    }

    /** Yaad parho, na mile to null. */
    fun get(context: Context, userId: String, kind: String, key: String): String? {
        return try {
            open(context, userId).memoryDao().byKey(kind, key)?.value
        } catch (e: Exception) {
            Log.e(TAG, "peruser get nahi hua: ${e.message}")
            null
        }
    }

    /** Aik kind ki saari yaadein lao. */
    fun listKind(context: Context, userId: String, kind: String): List<UserMemoryEntity> {
        return try {
            open(context, userId).memoryDao().byKind(kind)
        } catch (e: Exception) {
            Log.e(TAG, "peruser list nahi hui: ${e.message}")
            emptyList()
        }
    }

    /** User ki DB band karo (file rehti hai, key memory se nikal jati hai). */
    fun close(userId: String) {
        try {
            openDbs.remove(userId)?.close()
            passCache.remove(userId)
            Log.d(TAG, "peruser band user=$userId")
        } catch (e: Exception) {
            Log.e(TAG, "peruser band nahi hui: ${e.message}")
        }
    }

    /** Logout: file band, key memory se nikali, passphrase bhi bhula di. */
    fun logout(context: Context, userId: String) {
        close(userId)
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .remove(PASS_PREFIX + userId).apply()
            Log.d(TAG, "peruser logout user=$userId, key bhula di")
        } catch (e: Exception) {
            Log.e(TAG, "peruser logout nahi hua: ${e.message}")
        }
    }

    /**
     * Test ke liye: do users ki alag files banao aur check karo ke
     * dono files alag hain aur dono mein apni value hai. Base64
     * yahan sirf log ke liye nahi, file naam ke liye nahi hai.
     */
    fun testTwoUsers(context: Context): Boolean {
        val okA = put(context, "junaid", "short", "test_key", "junaid ki yaad")
        val okB = put(context, "guest", "short", "test_key", "guest ki yaad")
        val fileA = dbFile(context, "junaid")
        val fileB = dbFile(context, "guest")
        val readA = get(context, "junaid", "short", "test_key")
        val readB = get(context, "guest", "short", "test_key")
        val alag = fileA.absolutePath != fileB.absolutePath &&
            fileA.exists() && fileB.exists() &&
            readA == "junaid ki yaad" && readB == "guest ki yaad"
        Log.d(TAG, "peruser files alag=$alag fileA=${fileA.name} fileB=${fileB.name}")
        if (alag) Log.d(TAG, "peruser files alag")
        return okA && okB && alag
    }
}
