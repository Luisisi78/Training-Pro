package com.athleteperformancelab.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "subjective_feeling")
data class SubjectiveFeeling(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val fatigueGeneral: Int? = null,
    val fatigueMuscular: Int? = null,
    val fatigueCardiovascular: Int? = null,
    val motivation: Int? = null,
    val mood: Int? = null,
    val technicalQuality: Int? = null,
    val pain: Int? = null,
    val stiffness: Int? = null,
    val legSensation: Int? = null,
    val recoveryQuality: Int? = null
)
