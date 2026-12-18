package com.athleteperformancelab.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "training_interval",
    foreignKeys = [
        ForeignKey(
            entity = TrainingSession::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId")]
)
data class TrainingInterval(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val orderIndex: Int,
    val kind: String, // SERIES, REP, RECOVERY
    val plannedPaceSecPerKm: Int? = null,
    val actualPaceSecPerKm: Int? = null,
    val distanceM: Float? = null,
    val durationS: Int? = null,
    val hrAvg: Int? = null,
    val hrMax: Int? = null
)
