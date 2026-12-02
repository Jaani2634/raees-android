package com.raees.assistant

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update

/**
 * On-device memory: saari baatein Room database me save hoti hain.
 * Koi baat server par nahi jati jab tak user online sync on na kare.
 */
@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val who: String,
    val text: String,
    val emotion: String,
    val timestamp: Long
)

@Entity(tableName = "memory_facts")
data class MemoryFactEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val key: String,
    val value: String,
    val category: String,
    val source: String,
    val timestamp: Long,
    val synced: Boolean = false
)

@Entity(tableName = "daily_ideas")
data class DailyIdeaEntity(
    @PrimaryKey val date: String,
    val text: String,
    val source: String
)

@Entity(tableName = "habit_events")
data class HabitEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String,
    val key: String,
    val hour: Int,
    val timestamp: Long
)

@Entity(tableName = "news_cache")
data class NewsCacheEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val fetchedAt: Long
)

@Entity(tableName = "audit_log")
data class AuditLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val who: String,
    val action: String,
    val detail: String,
    val allowed: Boolean,
    val timestamp: Long
)

@Entity(tableName = "intruders")
data class IntruderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val trigger: String,
    val timestamp: Long,
    val photoPath: String?,
    val screenshotPath: String?,
    val photoHash: Long?,
    val isRepeat: Boolean = false,
    val acknowledged: Boolean = false,
    val sentToWhatsApp: Boolean = false
)

@Dao
interface ChatDao {
    @Insert
    fun insert(message: ChatMessageEntity): Long

    @Query("SELECT * FROM chat_messages WHERE timestamp >= :since ORDER BY timestamp ASC")
    fun since(since: Long): List<ChatMessageEntity>

    @Query("SELECT * FROM chat_messages ORDER BY timestamp DESC LIMIT :limit")
    fun recent(limit: Int): List<ChatMessageEntity>

    @Query("DELETE FROM chat_messages WHERE timestamp < :before")
    fun deleteOlderThan(before: Long)
}

@Dao
interface MemoryDao {
    @Insert
    fun insert(fact: MemoryFactEntity): Long

    @Query("SELECT * FROM memory_facts WHERE synced = 0")
    fun unsynced(): List<MemoryFactEntity>

    @Query("SELECT * FROM memory_facts ORDER BY timestamp DESC LIMIT :limit")
    fun recent(limit: Int): List<MemoryFactEntity>

    @Query("SELECT * FROM memory_facts WHERE key = :key LIMIT 1")
    fun byKey(key: String): MemoryFactEntity?

    @Update
    fun update(fact: MemoryFactEntity)
}

@Dao
interface IdeaDao {
    @Insert
    fun insert(idea: DailyIdeaEntity)

    @Query("SELECT * FROM daily_ideas WHERE date = :date LIMIT 1")
    fun forDate(date: String): DailyIdeaEntity?
}

@Dao
interface HabitDao {
    @Insert
    fun insert(event: HabitEventEntity)

    @Query("SELECT * FROM habit_events WHERE timestamp >= :since")
    fun since(since: Long): List<HabitEventEntity>
}

@Dao
interface NewsDao {
    @Insert
    fun insertAll(items: List<NewsCacheEntity>)

    @Query("SELECT * FROM news_cache ORDER BY fetchedAt DESC, id DESC LIMIT :limit")
    fun latest(limit: Int): List<NewsCacheEntity>

    @Query("DELETE FROM news_cache WHERE fetchedAt < :before")
    fun deleteOlderThan(before: Long)
}

@Dao
interface AuditDao {
    @Insert
    fun insert(entry: AuditLogEntity)

    @Query("SELECT * FROM audit_log ORDER BY timestamp DESC LIMIT :limit")
    fun recent(limit: Int): List<AuditLogEntity>
}

@Dao
interface IntruderDao {
    @Insert
    fun insert(entry: IntruderEntity): Long

    @Query("SELECT * FROM intruders WHERE id = :id LIMIT 1")
    fun byId(id: Long): IntruderEntity?

    @Query("SELECT * FROM intruders ORDER BY timestamp DESC LIMIT :limit")
    fun recent(limit: Int): List<IntruderEntity>

    @Query("SELECT * FROM intruders WHERE acknowledged = 0 ORDER BY timestamp DESC")
    fun unacknowledged(): List<IntruderEntity>

    @Query("SELECT COUNT(*) FROM intruders WHERE acknowledged = 0")
    fun unacknowledgedCount(): Int

    @Query("SELECT * FROM intruders WHERE photoHash IS NOT NULL ORDER BY timestamp DESC")
    fun withPhotoHash(): List<IntruderEntity>

    @Query("UPDATE intruders SET acknowledged = 1 WHERE acknowledged = 0")
    fun acknowledgeAll()

    @Query("UPDATE intruders SET sentToWhatsApp = 1 WHERE id = :id")
    fun markSent(id: Long)

    @Query("UPDATE intruders SET isRepeat = :repeat WHERE id = :id")
    fun markRepeat(id: Long, repeat: Boolean)
}

@Database(
    entities = [ChatMessageEntity::class, MemoryFactEntity::class, DailyIdeaEntity::class, HabitEventEntity::class, NewsCacheEntity::class, AuditLogEntity::class, IntruderEntity::class],
    version = 4,
    exportSchema = false
)
abstract class RaeesDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
    abstract fun memoryDao(): MemoryDao
    abstract fun ideaDao(): IdeaDao
    abstract fun habitDao(): HabitDao
    abstract fun newsDao(): NewsDao
    abstract fun auditDao(): AuditDao
    abstract fun intruderDao(): IntruderDao

    companion object {
        @Volatile
        private var instance: RaeesDatabase? = null

        fun get(context: Context): RaeesDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    RaeesDatabase::class.java,
                    "raees.db"
                ).fallbackToDestructiveMigration().build().also { instance = it }
            }
        }
    }
}
