package com.athleteperformancelab.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "fit_file")
data class FitFile(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fileName: String,
    val sha256: String,
    val sizeBytes: Long,
    val importedUtcMs: Long,
    val parseStatus: String, // PARSED, PARTIAL, FAILED
    val recordCount: Int,
    val errorMessage: String? = null
)
