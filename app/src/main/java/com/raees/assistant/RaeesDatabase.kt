package com.raees.assistant

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * On-device memory: saari baatein Room database me save hoti hain.
 * Koi baat server par nahi jati jab tak user online sync on na kare.
 *
 * Stage 2 Step 3 (v0.1.8): teen yaadein (short/long/entity), rulebook,
 * learning log, routines, to-do, sessions, checkpoints, drafts.
 * Rules: yaadein, rules aur learning log KABHI server par nahi jate.
 * Sirf memory_facts ka purana sync (MemoryRepository.syncToServer) hai,
 * wo bhi sirf user ke token se aur sirf wohi facts jo user ne bhejne
 * ke liye chune hon.
 *
 * Saare DAO calls synchronous hain: hamesha background thread se
 * call karo, main thread se kabhi nahi (OfflineBrain aur AgentLoop
 * pehle se background thread par chalte hain).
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
    val synced: Boolean = false,
    // Step 3: teen yaadein ka kind. short = aaj ki baat, long = routine
    // aur pasand, entity = kisi shakhs ya cheez se jura fact.
    val kind: String = "short"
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

// ---------- Step 3: teen yaadein, rulebook, learning log ----------

/**
 * Entity yaad: log aur cheezain (Ammi, Abu, dukaan, gaadi).
 * kind: person, thing, place. confidence 0 se 1 tak.
 */
@Entity(tableName = "memory_entities")
data class MemoryEntityEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val kind: String,
    val notes: String,
    val confidence: Float,
    val lastUsed: Long,
    val created: Long
)

/**
 * Learning log: har signal save hota hai (waqt, context, Raees ne
 * kya kiya, user ne kya kiya). kind: takeover, approve, reject,
 * edit, command, thumbs_up, thumbs_down, routine_fix, self_done,
 * repeat_command. OTP/password/bank wali baat yahan kabhi nahi aati.
 */
@Entity(tableName = "learning_events")
data class LearningEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val time: Long,
    val kind: String,
    val context: String,
    val raeesAction: String,
    val userAction: String,
    val source: String
)

/**
 * Rulebook: seekha hua rule. kind: always (hamesha aisa karo),
 * never (kabhi aisa mat karo), preference (pasand).
 * level: 0 = sirf suggest karo, 1 = poochh kar karo, 2 = allowlist
 * par khud karo, 3 = routine par khud karo. Naya rule hamesha
 * level 0 se shuru hota hai, autonomy earned hoti hai.
 * status: pending (user se "yaad rakhun?" ka jawab baqi),
 * active, suspended (30 din istemal na ho ya 3 ghaltiyan),
 * rejected, superseded (naya version aa gaya).
 */
@Entity(tableName = "rules")
data class RuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val kind: String,
    val source: String,
    val confidence: Float,
    val level: Int,
    val status: String,
    val approvals: Int,
    val created: Long,
    val lastUsed: Long,
    val version: Int
)

/** Rule-based routine: trigger (waqt, din, event) aur action. source
 * batata hai routine kahan se aayi: preset (pehle se), user said
 * (user ne khud kaha), miner suggest (Step 4 miner ne seekhi). */
@Entity(tableName = "routines")
data class RoutineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val trigger: String,
    val action: String,
    val confidence: Float,
    val timesSeen: Int,
    val lastRun: Long,
    val enabled: Boolean,
    val source: String = "preset"
)

/** To-do: text, waqt, done, source (user ya routine). */
@Entity(tableName = "todos")
data class TodoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val dueTime: Long,
    val done: Boolean,
    val created: Long,
    val source: String
)

/** Chat session: baat-cheet yaad rahe, resume ke liye. */
@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val started: Long,
    val lastMessage: Long,
    val summary: String
)

/** Agent loop checkpoint: adhoora kaam wahin se resume ho. */
@Entity(tableName = "checkpoints")
data class CheckpointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val step: Int,
    val toolCallsJson: String,
    val created: Long
)

/**
 * Notification draft: sender, app, text, waqt, status.
 * status: pending, approved, rejected, sent. Sirf approved
 * draft hi RemoteInput se bheja jata hai (Step 6).
 * text = bhejne wala reply draft hai; incomingText = aane wala
 * asal message hai (Step 6 mein naya column, migration 5 se 6).
 */
@Entity(tableName = "drafts")
data class DraftEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sender: String,
    val appPackage: String,
    val text: String,
    val time: Long,
    val status: String,
    val incomingText: String = ""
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

    @Query("SELECT * FROM memory_facts WHERE kind = :kind ORDER BY timestamp DESC LIMIT :limit")
    fun byKind(kind: String, limit: Int): List<MemoryFactEntity>

    @Query("SELECT * FROM memory_facts WHERE key LIKE '%' || :word || '%' OR value LIKE '%' || :word || '%' ORDER BY timestamp DESC LIMIT :limit")
    fun search(word: String, limit: Int): List<MemoryFactEntity>

    @Query("DELETE FROM memory_facts WHERE key LIKE '%' || :word || '%' OR value LIKE '%' || :word || '%'")
    fun deleteMatching(word: String)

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

@Dao
interface EntityDao {
    @Insert
    fun insert(entity: MemoryEntityEntity): Long

    @Query("SELECT * FROM memory_entities WHERE name = :name LIMIT 1")
    fun byName(name: String): MemoryEntityEntity?

    @Query("SELECT * FROM memory_entities WHERE name LIKE '%' || :word || '%' OR notes LIKE '%' || :word || '%' ORDER BY confidence DESC LIMIT :limit")
    fun search(word: String, limit: Int): List<MemoryEntityEntity>

    @Query("SELECT * FROM memory_entities ORDER BY lastUsed DESC LIMIT :limit")
    fun recent(limit: Int): List<MemoryEntityEntity>

    @Query("DELETE FROM memory_entities WHERE name LIKE '%' || :word || '%' OR notes LIKE '%' || :word || '%'")
    fun deleteMatching(word: String)

    @Update
    fun update(entity: MemoryEntityEntity)
}

@Dao
interface LearningDao {
    @Insert
    fun insert(event: LearningEventEntity): Long

    @Query("SELECT * FROM learning_events ORDER BY time DESC LIMIT :limit")
    fun recent(limit: Int): List<LearningEventEntity>

    @Query("SELECT COUNT(*) FROM learning_events WHERE kind = :kind AND time >= :since")
    fun countByKindSince(kind: String, since: Long): Int

    @Query("SELECT context, COUNT(*) AS c FROM learning_events WHERE time >= :since GROUP BY context HAVING c >= :minCount ORDER BY c DESC")
    fun repeatedContexts(since: Long, minCount: Int): List<RepeatedContext>

    @Query("SELECT kind, COUNT(*) AS c FROM learning_events WHERE time >= :since GROUP BY kind")
    fun countsByKindSince(since: Long): List<KindCount>

    @Query("DELETE FROM learning_events WHERE id = :id")
    fun deleteById(id: Long)

    @Query("DELETE FROM learning_events")
    fun deleteAll()
}

/** repeatedContexts query ka result: context aur kitni dafa aaya. */
data class RepeatedContext(val context: String, val c: Int)

/** countsByKindSince query ka result: kind aur count. */
data class KindCount(val kind: String, val c: Int)

@Dao
interface RuleDao {
    @Insert
    fun insert(rule: RuleEntity): Long

    @Query("SELECT * FROM rules WHERE status = 'active' ORDER BY lastUsed DESC")
    fun active(): List<RuleEntity>

    @Query("SELECT * FROM rules WHERE status = 'pending' ORDER BY created DESC")
    fun pending(): List<RuleEntity>

    @Query("SELECT * FROM rules WHERE id = :id LIMIT 1")
    fun byId(id: Long): RuleEntity?

    @Query("SELECT * FROM rules WHERE text = :text AND status IN ('active', 'pending') LIMIT 1")
    fun byText(text: String): RuleEntity?

    @Query("SELECT * FROM rules WHERE status = 'active' AND lastUsed < :before")
    fun staleActive(before: Long): List<RuleEntity>

    @Query("SELECT * FROM rules ORDER BY created DESC LIMIT :limit")
    fun recent(limit: Int): List<RuleEntity>

    @Update
    fun update(rule: RuleEntity)

    @Query("DELETE FROM rules WHERE id = :id")
    fun deleteById(id: Long)

    @Query("DELETE FROM rules WHERE text LIKE '%' || :word || '%'")
    fun deleteMatching(word: String)
}

@Dao
interface RoutineDao {
    @Insert
    fun insert(routine: RoutineEntity): Long

    @Query("SELECT * FROM routines WHERE enabled = 1 ORDER BY confidence DESC")
    fun enabled(): List<RoutineEntity>

    @Query("SELECT * FROM routines ORDER BY timesSeen DESC LIMIT :limit")
    fun recent(limit: Int): List<RoutineEntity>

    @Update
    fun update(routine: RoutineEntity)

    @Query("DELETE FROM routines WHERE id = :id")
    fun deleteById(id: Long)
}

@Dao
interface TodoDao {
    @Insert
    fun insert(todo: TodoEntity): Long

    @Query("SELECT * FROM todos WHERE done = 0 ORDER BY dueTime ASC")
    fun open(): List<TodoEntity>

    @Query("SELECT * FROM todos ORDER BY dueTime DESC LIMIT :limit")
    fun recent(limit: Int): List<TodoEntity>

    @Update
    fun update(todo: TodoEntity)

    @Query("DELETE FROM todos WHERE id = :id")
    fun deleteById(id: Long)
}

@Dao
interface SessionDao {
    @Insert
    fun insert(session: SessionEntity): Long

    @Query("SELECT * FROM sessions ORDER BY lastMessage DESC LIMIT 1")
    fun latest(): SessionEntity?

    @Query("SELECT * FROM sessions WHERE id = :id LIMIT 1")
    fun byId(id: Long): SessionEntity?

    @Update
    fun update(session: SessionEntity)
}

@Dao
interface CheckpointDao {
    @Insert
    fun insert(checkpoint: CheckpointEntity): Long

    @Query("SELECT * FROM checkpoints WHERE sessionId = :sessionId ORDER BY created DESC LIMIT 1")
    fun latestForSession(sessionId: Long): CheckpointEntity?

    @Query("DELETE FROM checkpoints WHERE sessionId = :sessionId")
    fun deleteForSession(sessionId: Long)
}

@Dao
interface DraftDao {
    @Insert
    fun insert(draft: DraftEntity): Long

    @Query("SELECT * FROM drafts WHERE status = 'pending' ORDER BY time DESC")
    fun pending(): List<DraftEntity>

    @Query("SELECT * FROM drafts WHERE id = :id LIMIT 1")
    fun byId(id: Long): DraftEntity?

    @Update
    fun update(draft: DraftEntity)
}

// ---------- Step 3 (v0.1.9): gol dialer + call detection ----------

/**
 * Call ka record: kis ki call thi, kab, kitni der, summary kya thi.
 * direction: in (aane wali), out (jaane wali), missed (chhooti hui).
 * Audio ya recording kabhi save nahi hoti, sirf metadata aur summary
 * text (plan section 3.4). Stage 4 mein missed-call auto text aur
 * call summary isi table par banenge.
 */
@Entity(tableName = "call_records")
data class CallRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val number: String,
    val name: String,
    val direction: String,
    val time: Long,
    val durationSec: Long,
    val summary: String
)

@Dao
interface CallRecordDao {
    @Insert
    fun insert(record: CallRecordEntity): Long

    @Query("SELECT * FROM call_records ORDER BY time DESC LIMIT :limit")
    fun recent(limit: Int): List<CallRecordEntity>

    @Query("SELECT * FROM call_records WHERE id = :id LIMIT 1")
    fun byId(id: Long): CallRecordEntity?

    @Query("SELECT * FROM call_records WHERE number = :number AND time = :time LIMIT 1")
    fun byNumberTime(number: String, time: Long): CallRecordEntity?

    @Query("SELECT COUNT(*) FROM call_records WHERE direction = 'missed' AND time >= :since")
    fun missedCountSince(since: Long): Int

    @Query("UPDATE call_records SET summary = :summary WHERE id = :id")
    fun updateSummary(id: Long, summary: String)
}

/**
 * Step 8 (v0.1.9, plan Section 2 G.31, DB 8): trusted circle.
 * level: 1 family (poora bharosa), 2 trusted (aam message par auto
 * reply, sensitive par ruk). Number jesa user ne likha wesa hi save
 * hota hai, match aakhri 10 digits se hota hai.
 */
@Entity(tableName = "trusted_contacts")
data class TrustedContactEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val number: String,
    val level: Int,
    val addedAt: Long
)

@Dao
interface TrustedContactDao {
    @Insert
    fun insert(contact: TrustedContactEntity): Long

    @Query("SELECT * FROM trusted_contacts ORDER BY level ASC, name ASC")
    fun all(): List<TrustedContactEntity>

    @Query("SELECT * FROM trusted_contacts WHERE number = :number LIMIT 1")
    fun byNumber(number: String): TrustedContactEntity?

    @Query("UPDATE trusted_contacts SET level = :level WHERE id = :id")
    fun setLevel(id: Long, level: Int)

    @Query("DELETE FROM trusted_contacts WHERE id = :id")
    fun deleteById(id: Long)

    @Query("DELETE FROM trusted_contacts WHERE number = :number")
    fun deleteByNumber(number: String)
}

/**
 * Step 8 (v0.1.9, DB 8): WhatsApp auto-reply ka har faisla.
 * decision: auto_send, draft_only, switch_off, blocked_sensitive.
 * auto_failed bhi ho sakta hai (target na mile ya send fail ho).
 */
@Entity(tableName = "wa_reply_logs")
data class WhatsAppReplyLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val senderName: String,
    val senderNumber: String,
    val incomingText: String,
    val replyText: String,
    val decision: String,
    val time: Long
)

@Dao
interface WhatsAppReplyLogDao {
    @Insert
    fun insert(log: WhatsAppReplyLogEntity): Long

    @Query("SELECT * FROM wa_reply_logs ORDER BY time DESC LIMIT :limit")
    fun recent(limit: Int): List<WhatsAppReplyLogEntity>
}

/**
 * Step 8 (v0.1.9, DB 8): missed call par kya hua.
 * action: auto_text (allowlist), draft (ajnabi).
 * status: sent, failed_no_sim, failed_no_permission,
 * failed_no_number, draft.
 */
@Entity(tableName = "missed_call_actions")
data class MissedCallActionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val number: String,
    val name: String,
    val time: Long,
    val action: String,
    val status: String,
    val text: String
)

@Dao
interface MissedCallActionDao {
    @Insert
    fun insert(action: MissedCallActionEntity): Long

    @Query("SELECT * FROM missed_call_actions ORDER BY time DESC LIMIT :limit")
    fun recent(limit: Int): List<MissedCallActionEntity>

    @Query("SELECT * FROM missed_call_actions WHERE number = :number AND time > :since LIMIT 1")
    fun recentFor(number: String, since: Long): MissedCallActionEntity?
}

/**
 * Step 10 (v0.1.9, plan Section 3.4, DB 8 baqi tables, migration
 * 8 se 9): macro recorder ke macros. stepsJson mein steps ki JSON
 * list hai (kind, target, text). lastUsed 0 ho to macro abhi kabhi
 * nahi chali.
 */
@Entity(tableName = "macros")
data class MacroEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val stepsJson: String,
    val created: Long,
    val lastUsed: Long
)

@Dao
interface MacroDao {
    @Insert
    fun insert(macro: MacroEntity): Long

    @Update
    fun update(macro: MacroEntity)

    @Query("SELECT * FROM macros ORDER BY created DESC")
    fun all(): List<MacroEntity>

    @Query("SELECT * FROM macros WHERE id = :id LIMIT 1")
    fun byId(id: Long): MacroEntity?

    @Query("DELETE FROM macros WHERE id = :id")
    fun deleteById(id: Long)
}

/**
 * Step 10 (v0.1.9, plan Section 3.4, DB 8 baqi tables, migration
 * 8 se 9): smart home pattern ke devices. server wohi Home
 * Assistant server hai jis se device jura hai. enabled 0 ho to
 * device band hai, list mein nahi aata.
 */
@Entity(tableName = "smart_home_devices")
data class SmartHomeDeviceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val kind: String,
    val server: String,
    val enabled: Boolean
)

@Dao
interface SmartHomeDeviceDao {
    @Insert
    fun insert(device: SmartHomeDeviceEntity): Long

    @Update
    fun update(device: SmartHomeDeviceEntity)

    @Query("SELECT * FROM smart_home_devices ORDER BY name ASC")
    fun all(): List<SmartHomeDeviceEntity>

    @Query("SELECT * FROM smart_home_devices WHERE id = :id LIMIT 1")
    fun byId(id: Long): SmartHomeDeviceEntity?

    @Query("SELECT * FROM smart_home_devices WHERE server = :server ORDER BY name ASC")
    fun byServer(server: String): List<SmartHomeDeviceEntity>

    @Query("DELETE FROM smart_home_devices WHERE id = :id")
    fun deleteById(id: Long)
}

/**
 * Vision v0.2.0 Step 4 (plan function 7, DB 9 se 10): Vision
 * Memory — jo dekha wo yaad rakhna. Har yaad par userId hota
 * hai (row isolation, Step 12 wala pattern). photoPath sirf
 * rasta hai, photo khud nahi. Memory sirf phone par rehti hai,
 * server par kabhi nahi jati.
 */
@Entity(tableName = "vision_memories")
data class VisionMemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: String,
    val sceneLine: String,
    val objects: String,
    val faces: Int,
    val text: String,
    val photoPath: String?,
    val time: Long
)

@Dao
interface VisionMemoryDao {
    @Insert
    fun insert(memory: VisionMemoryEntity): Long

    @Query("SELECT * FROM vision_memories ORDER BY time DESC")
    fun all(): List<VisionMemoryEntity>

    @Query("SELECT * FROM vision_memories WHERE userId = :userId ORDER BY time DESC LIMIT :limit")
    fun recent(userId: String, limit: Int): List<VisionMemoryEntity>

    @Query("SELECT * FROM vision_memories WHERE userId = :userId AND time >= :startMs AND time < :endMs ORDER BY time DESC")
    fun byDay(userId: String, startMs: Long, endMs: Long): List<VisionMemoryEntity>

    @Query("SELECT COUNT(*) FROM vision_memories WHERE userId = :userId")
    fun count(userId: String): Int

    @Query("DELETE FROM vision_memories WHERE userId = :userId")
    fun deleteAll(userId: String): Int
}

/**
 * Step 4 (v0.1.9, plan Section 3.4, DB 7): DBSCAN clusters aur
 * sequence miner ke results. kind: time (roz aik hi waqt), sequence
 * (ye kaam is ke baad hota hai), location (baad mein, jab location
 * events hon). centerJson mein cluster ka markaz hai.
 */
@Entity(tableName = "routine_clusters")
data class RoutineClusterEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val centerJson: String,
    val membersCount: Int,
    val confidence: Float,
    val created: Long
)

@Dao
interface RoutineClusterDao {
    @Insert
    fun insert(cluster: RoutineClusterEntity): Long

    @Update
    fun update(cluster: RoutineClusterEntity)

    @Query("SELECT * FROM routine_clusters ORDER BY confidence DESC")
    fun all(): List<RoutineClusterEntity>

    @Query("SELECT * FROM routine_clusters WHERE id = :id LIMIT 1")
    fun byId(id: Long): RoutineClusterEntity?

    @Query("SELECT * FROM routine_clusters WHERE kind = :kind AND centerJson = :centerJson LIMIT 1")
    fun byKindCenter(kind: String, centerJson: String): RoutineClusterEntity?
}

/**
 * Step 4 (v0.1.9, plan Section 3.4, DB 7): 7 din suggest-first.
 * status: pending (user ke faisle ka wait), approved (routine ban
 * gayi), rejected (dobara suggest nahi hogi), expired (7 din guzar
 * gaye). decidedOn 0 hai jab tak user faisla na kare.
 */
@Entity(tableName = "routine_suggestions")
data class RoutineSuggestionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val clusterId: Long,
    val text: String,
    val confidence: Float,
    val suggestedOn: Long,
    val status: String,
    val decidedOn: Long
)

@Dao
interface RoutineSuggestionDao {
    @Insert
    fun insert(suggestion: RoutineSuggestionEntity): Long

    @Update
    fun update(suggestion: RoutineSuggestionEntity)

    @Query("SELECT * FROM routine_suggestions WHERE status = 'pending' ORDER BY confidence DESC")
    fun pending(): List<RoutineSuggestionEntity>

    // Step 7 (v0.1.9): backup/restore ke liye poori list aur dedupe.
    @Query("SELECT * FROM routine_suggestions ORDER BY suggestedOn DESC")
    fun all(): List<RoutineSuggestionEntity>

    @Query("SELECT * FROM routine_suggestions WHERE clusterId = :clusterId AND text = :text LIMIT 1")
    fun byClusterText(clusterId: Long, text: String): RoutineSuggestionEntity?

    @Query("SELECT * FROM routine_suggestions WHERE clusterId = :clusterId ORDER BY suggestedOn DESC")
    fun byCluster(clusterId: Long): List<RoutineSuggestionEntity>

    @Query("SELECT * FROM routine_suggestions WHERE id = :id LIMIT 1")
    fun byId(id: Long): RoutineSuggestionEntity?
}

/**
 * Step 4 (v0.1.9, plan Section 3.4, DB 7): modes (Neend, Kaam,
 * Gaadi). settingsJson mein mode ki settings hain, enabled batata
 * hai kaun sa mode on hai (aik waqt par aik hi).
 */
@Entity(tableName = "modes")
data class ModeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val settingsJson: String,
    val enabled: Boolean
)

@Dao
interface ModeDao {
    @Insert
    fun insert(mode: ModeEntity): Long

    @Update
    fun update(mode: ModeEntity)

    @Query("SELECT * FROM modes")
    fun all(): List<ModeEntity>

    @Query("SELECT * FROM modes WHERE name = :name LIMIT 1")
    fun byName(name: String): ModeEntity?
}

/**
 * Step 5 (v0.1.9, plan Section 3.4, DB 7): copilot drafts — video
 * ideas, video scripts, shop summaries, shop customer drafts.
 * kind: video_idea, video_script, shop_summary, shop_draft.
 * status: idea, draft.
 */
@Entity(tableName = "copilot_drafts")
data class CopilotDraftEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val text: String,
    val created: Long,
    val status: String
)

@Dao
interface CopilotDraftDao {
    @Insert
    fun insert(draft: CopilotDraftEntity): Long

    @Query("SELECT * FROM copilot_drafts WHERE kind = :kind ORDER BY created DESC")
    fun byKind(kind: String): List<CopilotDraftEntity>

    // Step 7 (v0.1.9): restore mein dobara wahi draft na bane.
    @Query("SELECT * FROM copilot_drafts WHERE kind = :kind AND text = :text LIMIT 1")
    fun byKindText(kind: String, text: String): CopilotDraftEntity?

    @Query("SELECT * FROM copilot_drafts ORDER BY created DESC LIMIT :limit")
    fun recent(limit: Int): List<CopilotDraftEntity>
}

/**
 * Step 6 (v0.1.9, plan Section 3.4, DB 7): model lab downloads —
 * kaun sa model download ho raha hai, kitna hua, verify hua ya
 * nahi. modelName: PacksManager pack id (qwen-1.5b, whisper-base...).
 * kind: llm, stt, tts, embedding, knowledge. status: downloading,
 * paused, done, failed, available.
 */
@Entity(tableName = "model_downloads")
data class ModelDownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val modelName: String,
    val kind: String,
    val url: String,
    val sizeBytes: Long,
    val downloadedBytes: Long,
    val status: String,
    val sha256: String
)

@Dao
interface ModelDownloadDao {
    @Insert
    fun insert(row: ModelDownloadEntity): Long

    @Update
    fun update(row: ModelDownloadEntity)

    @Query("SELECT * FROM model_downloads WHERE modelName = :modelName LIMIT 1")
    fun byModel(modelName: String): ModelDownloadEntity?

    @Query("SELECT * FROM model_downloads ORDER BY modelName")
    fun all(): List<ModelDownloadEntity>

    @Query("DELETE FROM model_downloads WHERE modelName = :modelName")
    fun deleteByModel(modelName: String)
}

/**
 * Migration 4 se 5: Step 3 ki nayi tables banati hai, aur
 * memory_facts mein kind column jorti hai. Purana data delete
 * nahi hota: CREATE TABLE aur ALTER TABLE sirf jorte hain.
 * CREATE TABLE ke columns entity fields ke order aur types se
 * milte hain, warna Room schema check par error dega.
 */
val MIGRATION_4_5: Migration = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE memory_facts ADD COLUMN kind TEXT NOT NULL DEFAULT 'short'")
        db.execSQL("CREATE TABLE IF NOT EXISTS `memory_entities` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `kind` TEXT NOT NULL, `notes` TEXT NOT NULL, `confidence` REAL NOT NULL, `lastUsed` INTEGER NOT NULL, `created` INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `learning_events` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `time` INTEGER NOT NULL, `kind` TEXT NOT NULL, `context` TEXT NOT NULL, `raeesAction` TEXT NOT NULL, `userAction` TEXT NOT NULL, `source` TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `rules` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `text` TEXT NOT NULL, `kind` TEXT NOT NULL, `source` TEXT NOT NULL, `confidence` REAL NOT NULL, `level` INTEGER NOT NULL, `status` TEXT NOT NULL, `approvals` INTEGER NOT NULL, `created` INTEGER NOT NULL, `lastUsed` INTEGER NOT NULL, `version` INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `routines` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `trigger` TEXT NOT NULL, `action` TEXT NOT NULL, `confidence` REAL NOT NULL, `timesSeen` INTEGER NOT NULL, `lastRun` INTEGER NOT NULL, `enabled` INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `todos` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `text` TEXT NOT NULL, `dueTime` INTEGER NOT NULL, `done` INTEGER NOT NULL, `created` INTEGER NOT NULL, `source` TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `sessions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `started` INTEGER NOT NULL, `lastMessage` INTEGER NOT NULL, `summary` TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `checkpoints` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sessionId` INTEGER NOT NULL, `step` INTEGER NOT NULL, `toolCallsJson` TEXT NOT NULL, `created` INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `drafts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sender` TEXT NOT NULL, `appPackage` TEXT NOT NULL, `text` TEXT NOT NULL, `time` INTEGER NOT NULL, `status` TEXT NOT NULL)")
    }
}

/**
 * Migration 5 se 6: Step 6 ka drafts.incomingText column jorti hai
 * (aane wala asal message; text reply draft hai). Purana data
 * delete nahi hota: ALTER TABLE sirf column jorta hai, default
 * khaali string hai. Column aakhir mein judta hai, jo entity ke
 * field order (incomingText aakhir mein) se milta hai.
 */
val MIGRATION_5_6: Migration = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE drafts ADD COLUMN incomingText TEXT NOT NULL DEFAULT ''")
    }
}

/**
 * Migration 6 se 7: Step 3 ki call_records table banati hai. Purana
 * data delete nahi hota: sirf CREATE TABLE jorta hai.
 * CREATE TABLE ke columns entity fields ke order aur types se milte
 * hain, warna Room schema check par error dega.
 * NOTE: Stage 3 ke baqi steps (4, 5, 6, 7) apni tables isi migration
 * mein jorenge (DB version 7 Stage 3 baqi ka hai, plan section 3.4),
 * kyunke version 7 ke andar dobara migration nahi banti.
 * Step 4: routine_clusters, routine_suggestions, modes tables, aur
 * routines.source column (ALTER TABLE, default "preset").
 * Step 5: copilot_drafts table (video ideas/scripts, shop summaries/drafts).
 * Step 6: model_downloads table (model lab: download progress, sha256).
 */
val MIGRATION_6_7: Migration = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `call_records` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `number` TEXT NOT NULL, `name` TEXT NOT NULL, `direction` TEXT NOT NULL, `time` INTEGER NOT NULL, `durationSec` INTEGER NOT NULL, `summary` TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `routine_clusters` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `kind` TEXT NOT NULL, `centerJson` TEXT NOT NULL, `membersCount` INTEGER NOT NULL, `confidence` REAL NOT NULL, `created` INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `routine_suggestions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `clusterId` INTEGER NOT NULL, `text` TEXT NOT NULL, `confidence` REAL NOT NULL, `suggestedOn` INTEGER NOT NULL, `status` TEXT NOT NULL, `decidedOn` INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `modes` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `settingsJson` TEXT NOT NULL, `enabled` INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `copilot_drafts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `kind` TEXT NOT NULL, `text` TEXT NOT NULL, `created` INTEGER NOT NULL, `status` TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `model_downloads` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `modelName` TEXT NOT NULL, `kind` TEXT NOT NULL, `url` TEXT NOT NULL, `sizeBytes` INTEGER NOT NULL, `downloadedBytes` INTEGER NOT NULL, `status` TEXT NOT NULL, `sha256` TEXT NOT NULL)")
        db.execSQL("ALTER TABLE routines ADD COLUMN source TEXT NOT NULL DEFAULT 'preset'")
    }
}

/**
 * Step 8 (v0.1.9, Stage 4, DB 7 se 8): trusted_contacts,
 * wa_reply_logs aur missed_call_actions nayi tables. Purana data
 * chheda nahi jata, sirf nayi tables banti hain.
 */
val MIGRATION_7_8: Migration = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `trusted_contacts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `number` TEXT NOT NULL, `level` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `wa_reply_logs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `senderName` TEXT NOT NULL, `senderNumber` TEXT NOT NULL, `incomingText` TEXT NOT NULL, `replyText` TEXT NOT NULL, `decision` TEXT NOT NULL, `time` INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `missed_call_actions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `number` TEXT NOT NULL, `name` TEXT NOT NULL, `time` INTEGER NOT NULL, `action` TEXT NOT NULL, `status` TEXT NOT NULL, `text` TEXT NOT NULL)")
    }
}

/**
 * Step 10 (v0.1.9, Stage 4 baqi DB 8 tables, DB 8 se 9): macros aur
 * smart_home_devices nayi tables. Purana data chheda nahi jata,
 * sirf nayi tables banti hain.
 * NOTE: plan mein DB 9 Stage 5 final likha hai, lekin Step 8 ki
 * 7 se 8 migration mein Stage 4 ki 5 tables mein se sirf 3 aayi
 * theen (trusted_contacts, wa_reply_logs, missed_call_actions);
 * baqi 2 (macros, smart_home_devices) Step 10 ki hain, is liye
 * un ke liye aik bump aur chahiye tha. Stage 5 ke steps is ke
 * baad 9 se 10, 10 se 11 bump karenge.
 */
val MIGRATION_8_9: Migration = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `macros` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `stepsJson` TEXT NOT NULL, `created` INTEGER NOT NULL, `lastUsed` INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `smart_home_devices` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `kind` TEXT NOT NULL, `server` TEXT NOT NULL, `enabled` INTEGER NOT NULL)")
    }
}

/**
 * Vision v0.2.0 Step 4 (plan function 7, DB 9 se 10): Vision
 * Memory ki nayi table vision_memories. Purana data chheda
 * nahi jata, sirf nayi table banti hai. (Step 10 wali note:
 * Stage 5 ke steps 9 se 10 bump karte hain, ye wahi hai.)
 */
val MIGRATION_9_10: Migration = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `vision_memories` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `userId` TEXT NOT NULL, `sceneLine` TEXT NOT NULL, `objects` TEXT NOT NULL, `faces` INTEGER NOT NULL, `text` TEXT NOT NULL, `photoPath` TEXT, `time` INTEGER NOT NULL)")
    }
}

@Database(
    entities = [ChatMessageEntity::class, MemoryFactEntity::class, DailyIdeaEntity::class, HabitEventEntity::class, NewsCacheEntity::class, AuditLogEntity::class, IntruderEntity::class, MemoryEntityEntity::class, LearningEventEntity::class, RuleEntity::class, RoutineEntity::class, TodoEntity::class, SessionEntity::class, CheckpointEntity::class, DraftEntity::class, CallRecordEntity::class, RoutineClusterEntity::class, RoutineSuggestionEntity::class, ModeEntity::class, CopilotDraftEntity::class, ModelDownloadEntity::class, TrustedContactEntity::class, WhatsAppReplyLogEntity::class, MissedCallActionEntity::class, MacroEntity::class, SmartHomeDeviceEntity::class, VisionMemoryEntity::class],
    version = 10,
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
    abstract fun entityDao(): EntityDao
    abstract fun learningDao(): LearningDao
    abstract fun ruleDao(): RuleDao
    abstract fun routineDao(): RoutineDao
    abstract fun todoDao(): TodoDao
    abstract fun sessionDao(): SessionDao
    abstract fun checkpointDao(): CheckpointDao
    abstract fun draftDao(): DraftDao
    abstract fun callRecordDao(): CallRecordDao
    abstract fun routineClusterDao(): RoutineClusterDao
    abstract fun routineSuggestionDao(): RoutineSuggestionDao
    abstract fun modeDao(): ModeDao
    abstract fun copilotDraftDao(): CopilotDraftDao
    abstract fun modelDownloadDao(): ModelDownloadDao
    abstract fun trustedContactDao(): TrustedContactDao
    abstract fun waReplyLogDao(): WhatsAppReplyLogDao
    abstract fun missedCallActionDao(): MissedCallActionDao
    abstract fun macroDao(): MacroDao
    abstract fun smartHomeDeviceDao(): SmartHomeDeviceDao
    abstract fun visionMemoryDao(): VisionMemoryDao

    companion object {
        @Volatile
        private var instance: RaeesDatabase? = null

        fun get(context: Context): RaeesDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    RaeesDatabase::class.java,
                    "raees.db"
                ).addMigrations(MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10).fallbackToDestructiveMigration().build().also { instance = it }
            }
        }
    }
}
