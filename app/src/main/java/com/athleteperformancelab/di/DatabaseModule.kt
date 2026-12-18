package com.athleteperformancelab.di

import android.content.Context
import androidx.room.Room
import com.athleteperformancelab.data.local.AthleteDatabase
import com.athleteperformancelab.data.local.dao.DeviceDao
import com.athleteperformancelab.data.local.dao.FitDao
import com.athleteperformancelab.data.local.dao.HeartRateDao
import com.athleteperformancelab.data.local.dao.HrvDao
import com.athleteperformancelab.data.local.dao.ManualSessionDao
import com.athleteperformancelab.data.local.dao.RRDao
import com.athleteperformancelab.data.local.dao.TrainingSessionDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AthleteDatabase =
        Room.databaseBuilder(
            context,
            AthleteDatabase::class.java,
            AthleteDatabase.DATABASE_NAME
        ).fallbackToDestructiveMigration().build()

    @Provides fun provideHeartRateDao(db: AthleteDatabase): HeartRateDao = db.heartRateDao()
    @Provides fun provideRRDao(db: AthleteDatabase): RRDao = db.rrDao()
    @Provides fun provideHrvDao(db: AthleteDatabase): HrvDao = db.hrvDao()
    @Provides fun provideTrainingSessionDao(db: AthleteDatabase): TrainingSessionDao = db.trainingSessionDao()
    @Provides fun provideManualSessionDao(db: AthleteDatabase): ManualSessionDao = db.manualSessionDao()
    @Provides fun provideDeviceDao(db: AthleteDatabase): DeviceDao = db.deviceDao()
    @Provides fun provideFitDao(db: AthleteDatabase): FitDao = db.fitDao()

    @Provides
    @Singleton
    fun provideFitImporter(fitDao: FitDao, @ApplicationContext ctx: Context) =
        com.athleteperformancelab.fit.FitImporter(fitDao, ctx)
}
