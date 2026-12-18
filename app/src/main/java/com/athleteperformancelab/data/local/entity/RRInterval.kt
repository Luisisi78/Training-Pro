package com.athleteperformancelab.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
@Entity(
    tableName = "rr_interval",
    indices = [Index(value = ["timestampUtcMs", "sourceDeviceId"], unique = true)]
)
data class RRInterval(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampUtcMs: Long,
    val rrMs: Int,
    val sourceDeviceId: String,
    val artifactFlag: Int = 0 // 0=valid, 1=artifact
)
