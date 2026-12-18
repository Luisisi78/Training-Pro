package com.athleteperformancelab.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.athleteperformancelab.data.local.entity.Device
import kotlinx.coroutines.flow.Flow

@Dao
interface DeviceDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(device: Device)

    @Query("SELECT * FROM device ORDER BY lastSeenUtcMs DESC")
    fun observeAll(): Flow<List<Device>>

    @Query("SELECT * FROM device WHERE address = :address")
    suspend fun getByAddress(address: String): Device?
}
