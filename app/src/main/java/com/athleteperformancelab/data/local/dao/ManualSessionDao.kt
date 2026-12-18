package com.athleteperformancelab.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.athleteperformancelab.data.local.entity.DailyWellness
import com.athleteperformancelab.data.local.entity.SubjectiveFeeling
import com.athleteperformancelab.data.local.entity.TrainingInterval
import kotlinx.coroutines.flow.Flow

@Dao
interface ManualSessionDao {
    @Insert
    suspend fun insertInterval(interval: TrainingInterval): Long

    @Insert
    suspend fun insertIntervals(intervals: List<TrainingInterval>)

    @Insert
    suspend fun insertFeeling(feeling: SubjectiveFeeling): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWellness(wellness: DailyWellness)

    @Query("SELECT * FROM training_interval WHERE sessionId = :sessionId ORDER BY orderIndex ASC")
    fun observeIntervals(sessionId: Long): Flow<List<TrainingInterval>>

    @Query("SELECT * FROM subjective_feeling WHERE sessionId = :sessionId LIMIT 1")
    suspend fun getFeeling(sessionId: Long): SubjectiveFeeling?

    @Query("SELECT * FROM daily_wellness ORDER BY dateUtc DESC")
    fun observeWellness(): Flow<List<DailyWellness>>

    @Transaction
    suspend fun insertSessionWithIntervals(
        intervals: List<TrainingInterval>,
        feeling: SubjectiveFeeling?
    ) {
        insertIntervals(intervals)
        if (feeling != null) insertFeeling(feeling)
    }
}
