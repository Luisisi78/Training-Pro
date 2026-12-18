package com.athleteperformancelab.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "daily_wellness")
data class DailyWellness(
    @PrimaryKey val dateUtc: Long,
    val sleepHours: Float? = null,
    val sleepQuality: Int? = null, // 1-10
    val stress: Int? = null,       // 1-10
    val nutritionQuality: Int? = null,
    val hydrationLiters: Float? = null,
    val bodyWeightKg: Float? = null,
    val discomforts: String? = null,
    val illness: Boolean = false,
    val injury: Boolean = false
)
