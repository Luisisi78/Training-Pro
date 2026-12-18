package com.athleteperformancelab.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "hrv_measurement")
data class HrvMeasurement(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startUtcMs: Long,
    val endUtcMs: Long,
    val context: String, // "resting" | "post_exercise" | "during_exercise"
    val meanRrMs: Double,
    val sdnnMs: Double,
    val rmssdMs: Double,
    val lnRmssd: Double,
    val validCount: Int,
    val totalCount: Int,
    val artifactPercent: Double,
    val sourceDeviceId: String
)
