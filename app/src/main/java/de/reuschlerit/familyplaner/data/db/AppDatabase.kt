package de.reuschlerit.familyplaner.data.db

import androidx.room.*
import kotlinx.coroutines.flow.Flow

/** Lokale Kopie eines Server-Datensatzes. dirty = lokale Änderung, noch nicht beim Server. */
@Entity(tableName = "records", indices = [Index("type")])
data class RecordEntity(
    @PrimaryKey val id: String,
    val type: String,
    val ownerId: String,
    val data: String?,
    val deleted: Boolean,
    val seq: Long,
    val updatedAt: Long,
    val updatedBy: String,
    val dirty: Boolean,
)

@Entity(tableName = "members")
data class MemberEntity(
    @PrimaryKey val id: String,
    val name: String,
    val role: String,
    val color: String,
    val avatarMediaId: String?,
    val birthday: String?,
    val kidMode: Boolean,
    val sort: Int,
    val phone: String? = null,
)

@Dao
interface RecordDao {
    @Query("SELECT * FROM records WHERE type = :type AND deleted = 0")
    fun observe(type: String): Flow<List<RecordEntity>>

    @Query("SELECT * FROM records WHERE id = :id")
    suspend fun get(id: String): RecordEntity?

    @Query("SELECT * FROM records WHERE id = :id")
    fun observeOne(id: String): Flow<RecordEntity?>

    @Query("SELECT * FROM records WHERE type = :type AND deleted = 0")
    suspend fun byType(type: String): List<RecordEntity>

    /** Alle vorhandenen Datensätze (für die Sicherung). */
    @Query("SELECT * FROM records WHERE deleted = 0")
    suspend fun allActive(): List<RecordEntity>

    @Query("SELECT * FROM records WHERE dirty = 1 LIMIT 500")
    suspend fun dirty(): List<RecordEntity>

    @Upsert
    suspend fun upsert(entity: RecordEntity)

    @Query("DELETE FROM records WHERE id = :id")
    suspend fun delete(id: String)

    @Query("UPDATE records SET dirty = 0, seq = :seq WHERE id = :id")
    suspend fun markSynced(id: String, seq: Long)

    @Query("DELETE FROM records")
    suspend fun clear()

    /** Alles außer noch nicht gesendeten eigenen Änderungen löschen (vor einem vollständigen Neuabgleich). */
    @Query("DELETE FROM records WHERE dirty = 0")
    suspend fun clearSynced()
}

@Dao
interface MemberDao {
    @Query("SELECT * FROM members ORDER BY sort")
    fun observeAll(): Flow<List<MemberEntity>>

    @Query("SELECT * FROM members ORDER BY sort")
    suspend fun all(): List<MemberEntity>

    @Transaction
    suspend fun replaceAll(members: List<MemberEntity>) {
        clear()
        members.forEach { insert(it) }
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(m: MemberEntity)

    @Query("DELETE FROM members")
    suspend fun clear()
}

/** Version 2: Telefonnummer der Mitglieder (für „Anrufen“ bei SOS). */
val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE members ADD COLUMN phone TEXT")
    }
}

@Database(entities = [RecordEntity::class, MemberEntity::class], version = 2, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun records(): RecordDao
    abstract fun members(): MemberDao
}
