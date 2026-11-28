package io.github.jack4b.shield.data.db

import android.content.Context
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

@Database(entities = [CallRuleEntity::class, ScreenedCallEntity::class], version = 1, exportSchema = true)
abstract class ShieldDatabase : RoomDatabase() {
    abstract fun callRules(): CallRuleDao
    abstract fun screenedCalls(): ScreenedCallDao

    companion object {
        fun create(context: Context): ShieldDatabase =
            Room.databaseBuilder(context.applicationContext, ShieldDatabase::class.java, "shield.db").build()
    }
}
