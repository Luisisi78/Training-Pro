package com.athleteperformancelab.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "training_session")
data class TrainingSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startUtcMs: Long,
    val endUtcMs: Long,
    val type: String, // EASY, TEMPO, INTERVAL, OBSTACLE, RACE, STRENGTH, MOBILITY, REST
    val objective: String? = null,
    val surface: String? = null, // TRACK, TRAIL, ROAD, GRASS
    val weatherTempC: Float? = null,
    val weatherCondition: String? = null,
    val rpe: Int? = null, // 1-10
    val notes: String? = null,
    val source: String // "manual" | "fit_import" | "live_ble"
)
