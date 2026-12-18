package com.athleteperformancelab.fit

import android.content.Context
import android.net.Uri
import com.athleteperformancelab.data.local.dao.FitDao
import com.athleteperformancelab.data.local.entity.FitFile
import com.athleteperformancelab.data.local.entity.FitRecord
import com.garmin.fit.Decode
import com.garmin.fit.Fit
import com.garmin.fit.MesgBroadcaster
import com.garmin.fit.RecordMesg
import java.io.InputStream
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.MessageDigest
import javax.inject.Inject

class FitImporter @Inject constructor(
    private val fitDao: FitDao,
    @ApplicationContext private val context: Context
) {
    suspend fun importFromUri(uri: Uri, displayName: String): FitImportResult {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: return FitImportResult(false, null, 0, emptyList(), "No se pudo leer el archivo")

        val sha = sha256(bytes)
        fitDao.findBySha(sha)?.let {
            return FitImportResult(false, it.id, 0, listOf("Archivo duplicado por SHA-256"), null)
        }

        val records = mutableListOf<FitRecord>()
        val warnings = mutableListOf<String>()
        var fileId: Long = -1

        try {
            val decode = Decode()
            if (!Decode.checkIntegrity(bytes.inputStream())) {
                warnings.add("Fallo checkIntegrity; se intenta parsear igualmente")
            }

            val broadcaster = MesgBroadcaster(decode)
            broadcaster.addListener(object : MesgBroadcaster.Listener() {
                override fun onRecordMesg(mesg: RecordMesg) {
                    val ts = mesg.timestamp?.timestamp?.let { it * 1000 } ?: return
                    // timestamp de FIT está en segundos desde 1989-12-31 UTC (FIT epoch)
                    // El SDK convierte a Date; usamos millis directamente.
                    val tsUtcMs = mesg.timestamp?.date?.time ?: return
                    records.add(
                        FitRecord(
                            fitFileId = 0, // se rellena tras insertar FitFile
                            timestampUtcMs = tsUtcMs,
                            heartRate = mesg.heartRate?.toInt(),
                            speedMps = mesg.speed,
                            distanceM = mesg.distance,
                            cadence = mesg.cadence?.toInt(),
                            altitudeM = mesg.altitude,
                            lat = mesg.positionLat?.let { degToSemicirclesToDeg(it) },
                            lon = mesg.positionLong?.let { degToSemicirclesToDeg(it) },
                            temperatureC = mesg.temperature?.toFloat(),
                            calories = mesg.calories?.toInt()
                        )
                    )
                }
            })
            broadcaster.run(bytes.inputStream())
        } catch (t: Throwable) {
            val status = if (records.isEmpty()) "FAILED" else "PARTIAL"
            val fitFileId = fitDao.insertFile(
                FitFile(
                    fileName = displayName,
                    sha256 = sha,
                    sizeBytes = bytes.size.toLong(),
                    importedUtcMs = System.currentTimeMillis(),
                    parseStatus = status,
                    recordCount = records.size,
                    errorMessage = t.message
                )
            )
            if (records.isNotEmpty()) {
                fitDao.insertRecords(records.map { it.copy(fitFileId = fitFileId) })
            }
            return FitImportResult(false, fitFileId, records.size, warnings, t.message)
        }

        val status = if (records.isEmpty()) "PARTIAL" else "PARSED"
        if (records.isEmpty()) warnings.add("Sin mensajes Record: archivo sin datos de actividad")
        fileId = fitDao.insertFile(
            FitFile(
                fileName = displayName,
                sha256 = sha,
                sizeBytes = bytes.size.toLong(),
                importedUtcMs = System.currentTimeMillis(),
                parseStatus = status,
                recordCount = records.size
            )
        )
        fitDao.insertRecords(records.map { it.copy(fitFileId = fileId) })
        return FitImportResult(true, fileId, records.size, warnings)
    }

    private fun sha256(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(bytes).joinToString("") { "%02x".format(it) }
    }

    private fun degToSemicirclesToDeg(semicircles: Int): Double =
        semicircles * (180.0 / 2147483648.0)
}
