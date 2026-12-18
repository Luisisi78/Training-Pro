package com.athleteperformancelab.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.athleteperformancelab.data.local.entity.HeartRateSample
import kotlinx.coroutines.flow.Flow

@Dao
interface HeartRateDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(sample: HeartRateSample): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(samples: List<HeartRateSample>)

    @Query("SELECT * FROM hr_sample WHERE timestampUtcMs BETWEEN :from AND :to ORDER BY timestampUtcMs ASC")
    fun observeRange(from: Long, to: Long): Flow<List<HeartRateSample>>

    @Query("SELECT COUNT(*) FROM hr_sample WHERE timestampUtcMs BETWEEN :from AND :to")
    suspend fun countInRange(from: Long, to: Long): Int

    @Query("SELECT MIN(timestampUtcMs) FROM hr_sample")
    suspend fun earliestTimestamp(): Long?
}
