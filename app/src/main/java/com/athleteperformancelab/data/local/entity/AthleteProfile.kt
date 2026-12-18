package com.athleteperformancelab.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "athlete_profile")
data class AthleteProfile(
    @PrimaryKey val id: Int = 1,
    val name: String,
    val weightKg: Float,
    val heightCm: Float,
    val maxHr: Int,
    val restingHr: Int,
    val maxHrSource: String, // "measured" | "estimated_208_minus_age" | "estimated_220_minus_age"
    val updatedAtUtcMs: Long
)
