package com.athleteperformancelab.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.athleteperformancelab.data.local.dao.DeviceDao
import com.athleteperformancelab.data.local.dao.FitDao
import com.athleteperformancelab.data.local.dao.HeartRateDao
import com.athleteperformancelab.data.local.dao.HrvDao
import com.athleteperformancelab.data.local.dao.ManualSessionDao
import com.athleteperformancelab.data.local.dao.RRDao
import com.athleteperformancelab.data.local.dao.TrainingSessionDao
import com.athleteperformancelab.data.local.entity.AthleteProfile
import com.athleteperformancelab.data.local.entity.DailyWellness
import com.athleteperformancelab.data.local.entity.Device
import com.athleteperformancelab.data.local.entity.FitFile
import com.athleteperformancelab.data.local.entity.FitRecord
import com.athleteperformancelab.data.local.entity.HeartRateSample
import com.athleteperformancelab.data.local.entity.HrvMeasurement
import com.athleteperformancelab.data.local.entity.RRInterval
import com.athleteperformancelab.data.local.entity.SubjectiveFeeling
import com.athleteperformancelab.data.local.entity.TrainingInterval
import com.athleteperformancelab.data.local.entity.TrainingSession

@Database(
    entities = [
        AthleteProfile::class,
        HeartRateSample::class,
        RRInterval::class,
        HrvMeasurement::class,
        TrainingSession::class,
        TrainingInterval::class,
        SubjectiveFeeling::class,
        DailyWellness::class,
        Device::class,
        FitFile::class,
        FitRecord::class
    ],
    version = 3,
    exportSchema = true
)
abstract class AthleteDatabase : RoomDatabase() {
    abstract fun heartRateDao(): HeartRateDao
    abstract fun rrDao(): RRDao
    abstract fun hrvDao(): HrvDao
    abstract fun trainingSessionDao(): TrainingSessionDao
    abstract fun manualSessionDao(): ManualSessionDao
    abstract fun deviceDao(): DeviceDao
    abstract fun fitDao(): FitDao

    companion object {
        const val DATABASE_NAME = "athlete_lab.db"
    }
}
