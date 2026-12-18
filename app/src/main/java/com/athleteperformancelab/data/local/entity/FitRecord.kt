package com.athleteperformancelab.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "fit_record",
    foreignKeys = [
        ForeignKey(
            entity = FitFile::class,
            parentColumns = ["id"],
            childColumns = ["fitFileId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("fitFileId"), Index("timestampUtcMs")]
)
data class FitRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fitFileId: Long,
    val timestampUtcMs: Long,
    val heartRate: Int? = null,
    val speedMps: Float? = null,
    val distanceM: Float? = null,
    val cadence: Int? = null,
    val altitudeM: Float? = null,
    val lat: Double? = null,
    val lon: Double? = null,
    val temperatureC: Float? = null,
    val calories: Int? = null
)
