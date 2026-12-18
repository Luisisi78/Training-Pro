package com.athleteperformancelab.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.athleteperformancelab.data.local.entity.TrainingSession
import kotlinx.coroutines.flow.Flow

@Dao
interface TrainingSessionDao {
    @Insert
    suspend fun insert(session: TrainingSession): Long

    @Update
    suspend fun update(session: TrainingSession)

    @Delete
    suspend fun delete(session: TrainingSession)

    @Query("SELECT * FROM training_session ORDER BY startUtcMs DESC")
    fun observeAll(): Flow<List<TrainingSession>>

    @Query("SELECT * FROM training_session WHERE id = :id")
    suspend fun getById(id: Long): TrainingSession?

    @Query("SELECT * FROM training_session WHERE startUtcMs BETWEEN :from AND :to ORDER BY startUtcMs ASC")
    fun observeRange(from: Long, to: Long): Flow<List<TrainingSession>>
}
