package com.athleteperformancelab.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.athleteperformancelab.data.local.entity.HrvMeasurement
import kotlinx.coroutines.flow.Flow

@Dao
interface HrvDao {
    @Insert
    suspend fun insert(m: HrvMeasurement): Long

    @Query("SELECT * FROM hrv_measurement WHERE context = :context ORDER BY startUtcMs DESC")
    fun observeByContext(context: String): Flow<List<HrvMeasurement>>

    @Query("SELECT * FROM hrv_measurement ORDER BY startUtcMs DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<HrvMeasurement>>
}
