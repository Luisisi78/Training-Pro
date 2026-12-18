package com.athleteperformancelab.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "hr_sample",
    indices = [Index(value = ["timestampUtcMs", "sourceDeviceId"], unique = true)]
)
data class HeartRateSample(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampUtcMs: Long,
    val bpm: Int,
    val sourceDeviceId: String,
    val qualityFlag: Int = 0 // 0=ok, 1=suspect, 2=gap_filled
)
