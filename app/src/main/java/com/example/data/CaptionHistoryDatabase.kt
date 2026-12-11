package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "caption_entries")
data class CaptionEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String,
    val originalText: String,
    val translatedText: String? = null,
    val sourceLanguage: String,
    val targetLanguage: String? = null,
    val soundCueName: String,
    val timestampMs: Long,
    val durationMs: Long = 2200L
)

@Dao
interface CaptionEntryDao {
    /**
     * Recent rows for the in-app list only. The list is intentionally small (rendering cost), so it
     * must never be used as the source for exports — use [entriesForSession] for that.
     */
    @Query("SELECT * FROM caption_entries ORDER BY timestampMs DESC LIMIT 300")
    fun observeRecentEntries(): Flow<List<CaptionEntryEntity>>

    @Query("SELECT * FROM caption_entries WHERE sessionId = :sessionId ORDER BY timestampMs ASC")
    suspend fun entriesForSession(sessionId: String): List<CaptionEntryEntity>

    @Query("SELECT sessionId FROM caption_entries ORDER BY timestampMs DESC LIMIT 1")
    suspend fun latestSessionId(): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEntry(entry: CaptionEntryEntity): Long

    @Query("UPDATE caption_entries SET translatedText = :translatedText, targetLanguage = :targetLanguage WHERE id = :id")
    suspend fun updateTranslation(id: Long, translatedText: String, targetLanguage: String)

    @Query("UPDATE caption_entries SET originalText = :originalText, translatedText = :translatedText, sourceLanguage = :sourceLanguage, targetLanguage = :targetLanguage WHERE id = :id")
    suspend fun updateCorrection(
        id: Long,
        originalText: String,
        translatedText: String?,
        sourceLanguage: String,
        targetLanguage: String?
    )

    @Query("DELETE FROM caption_entries")
    suspend fun clearAll()

    @Query("DELETE FROM caption_entries WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM caption_entries WHERE timestampMs < :cutoffMs")
    suspend fun deleteOlderThan(cutoffMs: Long): Int
}

/**
 * Schema policy: `exportSchema = true` and `app/schemas` committed, so every version bump comes with
 * a reviewed migration. Never add `fallbackToDestructiveMigration()` here — for this app the
 * database *is* the user's transcript, and wiping it silently is worse than failing to start.
 */
@Database(entities = [CaptionEntryEntity::class], version = 1, exportSchema = true)
abstract class CaptionHistoryDatabase : RoomDatabase() {
    abstract fun captionEntryDao(): CaptionEntryDao

    companion object {
        const val DATABASE_NAME = "echocap_history.db"

        @Volatile
        private var INSTANCE: CaptionHistoryDatabase? = null

        fun getInstance(context: Context): CaptionHistoryDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    CaptionHistoryDatabase::class.java,
                    DATABASE_NAME
                ).build().also { INSTANCE = it }
            }
        }
    }
}

class CaptionHistoryRepository(private val dao: CaptionEntryDao) {

    companion object {
        /** Transcripts are conversation records: keep them by default, but not forever. */
        const val RETENTION_DAYS = 90L
        private const val DAY_MS = 24L * 60L * 60L * 1000L
    }

    val recentEntries: Flow<List<CaptionEntryEntity>> = dao.observeRecentEntries()

    suspend fun insert(entry: CaptionEntryEntity): Long = dao.insertEntry(entry)

    suspend fun updateTranslation(id: Long, translatedText: String, targetLanguage: String) {
        dao.updateTranslation(id, translatedText, targetLanguage)
    }

    suspend fun updateCorrection(
        id: Long,
        originalText: String,
        translatedText: String?,
        sourceLanguage: String,
        targetLanguage: String?
    ) {
        dao.updateCorrection(id, originalText, translatedText, sourceLanguage, targetLanguage)
    }

    suspend fun deleteById(id: Long) = dao.deleteById(id)

    suspend fun clearAll() = dao.clearAll()

    /** Drops rows older than [RETENTION_DAYS]; returns how many were removed. */
    suspend fun pruneOldEntries(nowMs: Long = System.currentTimeMillis()): Int =
        dao.deleteOlderThan(nowMs - RETENTION_DAYS * DAY_MS)

    /**
     * Builds an SRT document for the most recent session only.
     *
     * Exporting every row ever stored produced unusable timings (the origin was the oldest row, so a
     * multi-day history started hours in) and interleaved unrelated recordings.
     */
    suspend fun buildSrtForLatestSession(): String {
        val sessionId = dao.latestSessionId() ?: return ""
        return SrtFormatter.format(dao.entriesForSession(sessionId))
    }

    /** Rows of one session, used by tests and by callers that already know the session. */
    suspend fun entriesForSession(sessionId: String): List<CaptionEntryEntity> =
        dao.entriesForSession(sessionId)

    fun formatAsSrt(entries: List<CaptionEntryEntity>): String = SrtFormatter.format(entries)
}
