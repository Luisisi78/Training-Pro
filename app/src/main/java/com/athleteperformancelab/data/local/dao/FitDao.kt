package com.athleteperformancelab.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.athleteperformancelab.data.local.entity.FitFile
import com.athleteperformancelab.data.local.entity.FitRecord
import kotlinx.coroutines.flow.Flow

@Dao
interface FitDao {
    @Insert
    suspend fun insertFile(file: FitFile): Long

    @Insert
    suspend fun insertRecords(records: List<FitRecord>)

    @Query("SELECT * FROM fit_file ORDER BY importedUtcMs DESC")
    fun observeFiles(): Flow<List<FitFile>>

    @Query("SELECT * FROM fit_record WHERE fitFileId = :fileId ORDER BY timestampUtcMs ASC")
    fun observeRecords(fileId: Long): Flow<List<FitRecord>>

    @Query("SELECT * FROM fit_file WHERE sha256 = :sha")
    suspend fun findBySha(sha: String): FitFile?
}
