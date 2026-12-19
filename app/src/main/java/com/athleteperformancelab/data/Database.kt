package com.athleteperformancelab.data

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "sessions")
data class TrainingSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAtEpochMs: Long,
    val endedAtEpochMs: Long? = null,
    val sourceDevice: String = "XOSS",
    val notes: String = ""
)

@Entity(
    tableName = "heart_rate_samples",
    indices = [Index("sessionId"), Index("timestampEpochMs")]
)
data class HeartRateSampleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val timestampEpochMs: Long,
    val elapsedRealtimeNanos: Long,
    val heartRateBpm: Int,
    val rrMilliseconds: String? = null
)


@Entity(tableName = "fit_imports", indices = [Index("importedAtEpochMs")])
data class FitImportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fileName: String,
    val originalFilePath: String,
    val importedAtEpochMs: Long,
    val messageCount: Int,
    val recordCount: Int,
    val sessionCount: Int,
    val lapCount: Int,
    val developerFieldCount: Int,
    val decodedJson: String,
    val decodeErrors: String
)

@Entity(tableName = "huawei_syncs", indices = [Index("syncedAtEpochMs")])
data class HuaweiSyncEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val syncedAtEpochMs: Long,
    val periodStartEpochMs: Long,
    val periodEndEpochMs: Long,
    val activityRecordCount: Int,
    val responseJson: String
)

@Dao
interface TrainingDao {
    @Insert suspend fun insertSession(session: TrainingSessionEntity): Long
    @Query("UPDATE sessions SET endedAtEpochMs = :endedAt WHERE id = :id")
    suspend fun finishSession(id: Long, endedAt: Long)
    @Insert suspend fun insertSample(sample: HeartRateSampleEntity)
    @Insert suspend fun insertFitImport(file: FitImportEntity): Long
    @Query("SELECT * FROM fit_imports ORDER BY importedAtEpochMs DESC")
    fun fitImports(): Flow<List<FitImportEntity>>
    @Insert suspend fun insertHuaweiSync(sync: HuaweiSyncEntity): Long
    @Query("SELECT * FROM huawei_syncs ORDER BY syncedAtEpochMs DESC")
    fun huaweiSyncs(): Flow<List<HuaweiSyncEntity>>
    @Query("SELECT * FROM sessions ORDER BY startedAtEpochMs DESC")
    fun sessions(): Flow<List<TrainingSessionEntity>>
    @Query("SELECT * FROM heart_rate_samples WHERE sessionId = :sessionId ORDER BY timestampEpochMs")
    fun samples(sessionId: Long): Flow<List<HeartRateSampleEntity>>
    @Query("SELECT COUNT(*) FROM heart_rate_samples WHERE sessionId = :sessionId")
    suspend fun sampleCount(sessionId: Long): Int
    @Query("SELECT * FROM heart_rate_samples WHERE sessionId = :sessionId ORDER BY timestampEpochMs DESC LIMIT 1")
    fun latestSample(sessionId: Long): Flow<HeartRateSampleEntity?>
}

@Database(
    entities = [TrainingSessionEntity::class, HeartRateSampleEntity::class, FitImportEntity::class, HuaweiSyncEntity::class],
    version = 3,
    exportSchema = false
)
abstract class AplDatabase : RoomDatabase() {
    abstract fun trainingDao(): TrainingDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS fit_imports (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    fileName TEXT NOT NULL,
                    originalFilePath TEXT NOT NULL,
                    importedAtEpochMs INTEGER NOT NULL,
                    messageCount INTEGER NOT NULL,
                    recordCount INTEGER NOT NULL,
                    sessionCount INTEGER NOT NULL,
                    lapCount INTEGER NOT NULL,
                    developerFieldCount INTEGER NOT NULL,
                    decodedJson TEXT NOT NULL,
                    decodeErrors TEXT NOT NULL
                )""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_fit_imports_importedAtEpochMs ON fit_imports(importedAtEpochMs)")
            }
        }
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS huawei_syncs (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    syncedAtEpochMs INTEGER NOT NULL,
                    periodStartEpochMs INTEGER NOT NULL,
                    periodEndEpochMs INTEGER NOT NULL,
                    activityRecordCount INTEGER NOT NULL,
                    responseJson TEXT NOT NULL
                )""")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_huawei_syncs_syncedAtEpochMs ON huawei_syncs(syncedAtEpochMs)")
            }
        }
        @Volatile private var INSTANCE: AplDatabase? = null
        fun get(context: Context): AplDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext, AplDatabase::class.java, "apl.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { INSTANCE = it }
            }
    }
}
