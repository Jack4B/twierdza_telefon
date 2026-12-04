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
import androidx.room.Transaction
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

/** Wpis pobranego feedu (OpenPhish, URLhaus). `path` = null → cały host. */
@Entity(tableName = "feed_entries", indices = [Index(value = ["source"]), Index(value = ["host"])])
data class FeedEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val source: String,
    val host: String,
    val path: String?,
)

@Entity(tableName = "feed_status")
data class FeedStatusEntity(
    @PrimaryKey val source: String,
    val updatedAt: Long,
    val entryCount: Int,
    /** Wersja listy po stronie serwera (synchronizacja przyrostowa, np. PhoneBlock `since`). */
    val version: Long? = null,
    /** Kiedy była ostatnia PEŁNA synchronizacja (PhoneBlock prosi: najwyżej raz w miesiącu). */
    val fullSyncAt: Long? = null,
)

/** Numer z bazy spamu (PhoneBlock) — sprawdzany lokalnie przy połączeniu. */
@Entity(tableName = "number_reputation")
data class NumberReputationEntity(
    @PrimaryKey val number: String,
    val source: String,
    val votes: Int,
    val rating: String?,
)

/** Skrót SHA-256 złośliwego pliku (MalwareBazaar, ThreatFox) — jak sygnatury .hsb w Hypatii. */
@Entity(tableName = "malware_hashes")
data class MalwareHashEntity(
    @PrimaryKey val sha256: String,
    val source: String,
    val family: String?,
)

@Dao
interface MalwareHashDao {
    @Query("SELECT * FROM malware_hashes WHERE sha256 = :sha256 LIMIT 1")
    suspend fun find(sha256: String): MalwareHashEntity?

    @Query("SELECT COUNT(*) FROM malware_hashes")
    fun observeCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<MalwareHashEntity>)

    @Query("DELETE FROM malware_hashes WHERE source = :source")
    suspend fun deleteSource(source: String)

    @Query("SELECT COUNT(*) FROM malware_hashes WHERE source = :source")
    suspend fun countSource(source: String): Int

    /** Dopisanie bez usuwania starych skrótów — baza rośnie z każdym odświeżeniem (1.1.0). */
    @Transaction
    suspend fun merge(entries: List<MalwareHashEntity>) {
        entries.chunked(FeedDao.INSERT_CHUNK).forEach { upsertAll(it) }
    }

    @Transaction
    suspend fun replace(source: String, entries: List<MalwareHashEntity>) {
        deleteSource(source)
        entries.chunked(FeedDao.INSERT_CHUNK).forEach { upsertAll(it) }
    }
}

@Dao
interface NumberReputationDao {
    /** Blokujące — wołane z usługi filtrowania (poza wątkiem głównym). */
    @Query("SELECT * FROM number_reputation WHERE number = :number LIMIT 1")
    fun find(number: String): NumberReputationEntity?

    /** Liczy inne numery spamowe z tej samej puli /1000 (do heurystyki call-center). */
    @Query("SELECT COUNT(*) FROM number_reputation WHERE number LIKE :prefix || '%' AND number != :exclude AND votes >= :minVotes")
    fun countNeighbors(prefix: String, exclude: String, minVotes: Int): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: NumberReputationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<NumberReputationEntity>)

    @Query("DELETE FROM number_reputation WHERE number IN (:numbers)")
    suspend fun deleteNumbers(numbers: List<String>)

    @Query("DELETE FROM number_reputation WHERE source = :source")
    suspend fun deleteSource(source: String)

    @Query("SELECT COUNT(*) FROM number_reputation WHERE source = :source")
    suspend fun count(source: String): Int

    @Transaction
    suspend fun replace(source: String, entries: List<NumberReputationEntity>) {
        deleteSource(source)
        entries.chunked(FeedDao.INSERT_CHUNK).forEach { upsertAll(it) }
    }

    @Transaction
    suspend fun applyDiff(upserts: List<NumberReputationEntity>, removals: List<String>) {
        upserts.chunked(FeedDao.INSERT_CHUNK).forEach { upsertAll(it) }
        removals.chunked(FeedDao.INSERT_CHUNK).forEach { deleteNumbers(it) }
    }
}

/** Link oznaczony jako podejrzany/niebezpieczny przy sprawdzaniu (bezpiecznych nie zapisujemy). */
@Entity(tableName = "checked_links", indices = [Index(value = ["timestamp"])])
data class CheckedLinkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Adres już bez trackerów. */
    val url: String,
    val host: String,
    val verdict: String,
    val primaryCode: String?,
    val primaryDetail: String?,
    /** Skąd przyszło sprawdzenie: SHARE (Udostępnij/Otwórz za pomocą) albo APP. */
    val origin: String,
    val timestamp: Long,
)

/** Wiersz do budowy indeksu w pamięci. */
data class FeedRow(val source: String, val host: String, val path: String?)

@Dao
interface FeedDao {
    /**
     * Wyszukiwanie po hostach (indeks). Celowo blokujące — wołane z analizy linku, która zawsze
     * biegnie poza wątkiem głównym (Dispatchers.Default).
     */
    @Query("SELECT source, host, path FROM feed_entries WHERE host IN (:hosts)")
    fun findByHosts(hosts: List<String>): List<FeedRow>

    /** Domeny (całe hosty) z baz bezpieczeństwa — dla blokera DNS. */
    @Query("SELECT host FROM feed_entries WHERE source IN (:sources) AND path IS NULL")
    suspend fun domainHosts(sources: List<String>): List<String>

    /** Przykładowy wpis całej domeny — do testu działania (czy baza naprawdę blokuje). */
    @Query("SELECT source, host, path FROM feed_entries WHERE source = :source AND path IS NULL LIMIT 1")
    suspend fun sample(source: String): FeedRow?

    @Insert
    suspend fun insertAll(entries: List<FeedEntryEntity>)

    @Query("DELETE FROM feed_entries WHERE source = :source")
    suspend fun deleteSource(source: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStatus(status: FeedStatusEntity)

    @Query("DELETE FROM feed_status WHERE source = :source")
    suspend fun deleteStatus(source: String)

    @Query("SELECT * FROM feed_status")
    fun observeStatus(): Flow<List<FeedStatusEntity>>

    @Query("SELECT * FROM feed_status WHERE source = :source LIMIT 1")
    suspend fun status(source: String): FeedStatusEntity?

    /** Podmiana całego feedu atomowo — w razie błędu zostaje poprzednia wersja. */
    @Transaction
    suspend fun replace(source: String, entries: List<FeedEntryEntity>, status: FeedStatusEntity) {
        deleteSource(source)
        entries.chunked(INSERT_CHUNK).forEach { insertAll(it) }
        upsertStatus(status)
    }

    @Transaction
    suspend fun clear(source: String) {
        deleteSource(source)
        deleteStatus(source)
    }

    companion object {
        const val INSERT_CHUNK = 500
    }
}

@Dao
interface CheckedLinkDao {
    @Query("SELECT * FROM checked_links ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecent(limit: Int = 500): Flow<List<CheckedLinkEntity>>

    @Insert
    suspend fun insert(link: CheckedLinkEntity): Long

    @Insert
    suspend fun restore(link: CheckedLinkEntity)

    @Query("SELECT COUNT(*) FROM checked_links WHERE timestamp >= :since")
    fun observeCountSince(since: Long): Flow<Int>

    @Query("DELETE FROM checked_links WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM checked_links")
    suspend fun clear()
}

@Database(
    entities = [
        CallRuleEntity::class,
        ScreenedCallEntity::class,
        ScreenedMessageEntity::class,
        MessageRuleEntity::class,
        FeedEntryEntity::class,
        FeedStatusEntity::class,
        CheckedLinkEntity::class,
        NumberReputationEntity::class,
        MalwareHashEntity::class,
    ],
    version = 6,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6),
    ],
)
abstract class ShieldDatabase : RoomDatabase() {
    abstract fun callRules(): CallRuleDao
    abstract fun screenedCalls(): ScreenedCallDao
    abstract fun screenedMessages(): ScreenedMessageDao
    abstract fun messageRules(): MessageRuleDao
    abstract fun feeds(): FeedDao
    abstract fun checkedLinks(): CheckedLinkDao
    abstract fun numberReputation(): NumberReputationDao
    abstract fun malwareHashes(): MalwareHashDao

    companion object {
        fun create(context: Context): ShieldDatabase =
            Room.databaseBuilder(context.applicationContext, ShieldDatabase::class.java, "shield.db").build()
    }
}
