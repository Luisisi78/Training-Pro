package com.athleteperformancelab.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.athleteperformancelab.data.local.entity.RRInterval
import kotlinx.coroutines.flow.Flow

@Dao
interface RRDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(intervals: List<RRInterval>)

    @Query("SELECT * FROM rr_interval WHERE timestampUtcMs BETWEEN :from AND :to ORDER BY timestampUtcMs ASC")
    fun observeRange(from: Long, to: Long): Flow<List<RRInterval>>

    @Query("SELECT COUNT(*) FROM rr_interval WHERE timestampUtcMs BETWEEN :from AND :to AND artifactFlag = 0")
    suspend fun countValidInRange(from: Long, to: Long): Int
}
