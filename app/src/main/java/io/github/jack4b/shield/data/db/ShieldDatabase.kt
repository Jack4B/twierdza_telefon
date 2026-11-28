package io.github.jack4b.shield.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

/** Reguła połączeń. `list`/`kind` to nazwy enumów z :core:engine (RuleList, RuleKind). */
@Entity(tableName = "call_rules", indices = [Index(value = ["list", "kind", "value"], unique = true)])
data class CallRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val list: String,
    val kind: String,
    val value: String,
    val createdAt: Long,
)

/**
 * Zatrzymane połączenie (odrzucone lub wyciszone). Przepuszczonych nie zapisujemy — mniej danych = lepsza prywatność.
 */
@Entity(tableName = "screened_calls", indices = [Index(value = ["number", "timestamp"])])
data class ScreenedCallEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Znormalizowany numer albo `null` (ukryty). */
    val number: String?,
    val timestamp: Long,
    /** Decision (REJECT / SILENCE). */
    val decision: String,
    /** DecisionReason. */
    val reason: String,
    val ruleKind: String? = null,
    val ruleValue: String? = null,
    val reputationSource: String? = null,
)

@Dao
interface CallRuleDao {
    @Query("SELECT * FROM call_rules ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<CallRuleEntity>>

    @Query("SELECT * FROM call_rules")
    suspend fun getAll(): List<CallRuleEntity>

    /** Zwraca -1, jeśli taka reguła już istnieje. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(rule: CallRuleEntity): Long

    @Query("DELETE FROM call_rules WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM call_rules WHERE list = :list AND kind = :kind AND value = :value LIMIT 1")
    suspend fun find(list: String, kind: String, value: String): CallRuleEntity?
}

@Dao
interface ScreenedCallDao {
    @Query("SELECT * FROM screened_calls ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecent(limit: Int = 500): Flow<List<ScreenedCallEntity>>

    @Insert
    suspend fun insert(call: ScreenedCallEntity): Long

    @Query("SELECT COUNT(*) FROM screened_calls WHERE number = :number AND timestamp >= :since")
    suspend fun countFromNumberSince(number: String, since: Long): Int

    @Query("SELECT COUNT(*) FROM screened_calls WHERE timestamp >= :since")
    fun observeCountSince(since: Long): Flow<Int>

    @Query("DELETE FROM screened_calls WHERE id = :id")
    suspend fun delete(id: Long)

    @Insert
    suspend fun restore(call: ScreenedCallEntity)

    @Query("DELETE FROM screened_calls")
    suspend fun clear()
}

/**
 * Oznaczona wiadomość (podejrzana/niebezpieczna). Bezpiecznych NIE zapisujemy.
 * [excerpt] jest `null`, gdy użytkownik wyłączył zapisywanie treści.
 */
@Entity(tableName = "screened_messages", indices = [Index(value = ["timestamp"])])
data class ScreenedMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val appPackage: String,
    val appLabel: String?,
    val sender: String?,
    val excerpt: String?,
    val timestamp: Long,
    /** Verdict (SUSPICIOUS / DANGEROUS). */
    val verdict: String,
    /** MessageSignal, po przecinku, od najważniejszego. */
    val signals: String,
    val primaryDetail: String?,
    /** Oczyszczone linki z wiadomości, po jednym w linii. */
    val links: String,
)

/** Reguła wiadomości: słowo kluczowe (KEYWORD) albo zaufany nadawca (TRUSTED_SENDER). */
@Entity(tableName = "message_rules", indices = [Index(value = ["type", "value"], unique = true)])
data class MessageRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: String,
    val value: String,
    val createdAt: Long,
)

@Dao
interface ScreenedMessageDao {
    @Query("SELECT * FROM screened_messages ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecent(limit: Int = 500): Flow<List<ScreenedMessageEntity>>

    @Insert
    suspend fun insert(message: ScreenedMessageEntity): Long

    @Insert
    suspend fun restore(message: ScreenedMessageEntity)

    @Query("SELECT COUNT(*) FROM screened_messages WHERE timestamp >= :since")
    fun observeCountSince(since: Long): Flow<Int>

    @Query("DELETE FROM screened_messages WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM screened_messages")
    suspend fun clear()
}

@Dao
interface MessageRuleDao {
    @Query("SELECT * FROM message_rules ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<MessageRuleEntity>>

    @Query("SELECT * FROM message_rules")
    suspend fun getAll(): List<MessageRuleEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(rule: MessageRuleEntity): Long

    @Query("DELETE FROM message_rules WHERE id = :id")
    suspend fun delete(id: Long)
}

@Database(
    entities = [
        CallRuleEntity::class,
        ScreenedCallEntity::class,
        ScreenedMessageEntity::class,
        MessageRuleEntity::class,
    ],
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class ShieldDatabase : RoomDatabase() {
    abstract fun callRules(): CallRuleDao
    abstract fun screenedCalls(): ScreenedCallDao
    abstract fun screenedMessages(): ScreenedMessageDao
    abstract fun messageRules(): MessageRuleDao

    companion object {
        fun create(context: Context): ShieldDatabase =
            Room.databaseBuilder(context.applicationContext, ShieldDatabase::class.java, "shield.db").build()
    }
}
