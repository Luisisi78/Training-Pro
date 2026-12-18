package com.athleteperformancelab.devices.huawei

import android.content.Context
import android.net.Uri
import com.athleteperformancelab.data.local.dao.HeartRateDao
import com.athleteperformancelab.data.local.entity.HeartRateSample
import java.text.SimpleDateFormat
import java.util.Locale

data class CsvImportResult(
    val success: Boolean,
    val rowsParsed: Int,
    val rowsInserted: Int,
    val errors: List<String>
)

class CsvImporter(
    private val heartRateDao: HeartRateDao,
    private val context: Context
) {
    /**
     * Acepta CSV con encabezado que contenga (case-insensitive):
     *   timestamp | time | date_time, y heart_rate | hr | bpm
     * Timestamp en milisegundos epoch o en formato ISO-like "yyyy-MM-dd HH:mm:ss".
     */
    suspend fun importHeartRate(uri: Uri): CsvImportResult {
        val errors = mutableListOf<String>()
        val samples = mutableListOf<HeartRateSample>()
        var rows = 0

        val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            ?: return CsvImportResult(false, 0, 0, listOf("No se pudo leer el archivo"))
        val lines = text.lines().filter { it.isNotBlank() }
        if (lines.size < 2) return CsvImportResult(false, 0, 0, listOf("CSV sin filas de datos"))

        val header = lines[0].split(",").map { it.trim().lowercase() }
        val tsIdx = header.indexOfFirst { it.contains("time") || it.contains("timestamp") }
        val hrIdx = header.indexOfFirst { it == "heart_rate" || it == "hr" || it == "bpm" }
        if (tsIdx < 0 || hrIdx < 0) {
            return CsvImportResult(false, 0, 0, listOf("Encabezado CSV no reconocido"))
        }

        val iso = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

        for ((lineNo, line) in lines.drop(1).withIndex()) {
            rows++
            val cols = line.split(",")
            if (cols.size <= maxOf(tsIdx, hrIdx)) {
                errors.add("Línea ${lineNo + 2}: columnas insuficientes")
                continue
            }
            val tsRaw = cols[tsIdx].trim()
            val hrRaw = cols[hrIdx].trim()
            val tsMs = tsRaw.toLongOrNull() ?: runCatching { iso.parse(tsRaw)?.time }.getOrNull()
            val hr = hrRaw.toIntOrNull()
            if (tsMs == null || hr == null) {
                errors.add("Línea ${lineNo + 2}: parse falló (ts=$tsRaw hr=$hrRaw)")
                continue
            }
            samples.add(HeartRateSample(timestampUtcMs = tsMs, bpm = hr, sourceDeviceId = "huawei_csv"))
        }

        heartRateDao.insertAll(samples)
        return CsvImportResult(true, rows, samples.size, errors)
    }
}
