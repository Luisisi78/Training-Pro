package com.athleteperformancelab.importer

import android.content.Context
import android.net.Uri
import com.athleteperformancelab.data.AplDatabase
import com.athleteperformancelab.data.FitImportEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

data class FitImportOutcome(
    val importId: Long,
    val fileName: String,
    val decoded: FitDecodeResult,
    val sha256: String
)

object FitImportRepository {
    suspend fun import(context: Context, uri: Uri, displayName: String): FitImportOutcome =
        withContext(Dispatchers.IO) {
            val folder = File(context.filesDir, "fit-imports").apply { mkdirs() }
            val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(100).ifBlank { "activity.fit" }
            val target = File(folder, "${System.currentTimeMillis()}_$safeName")
            val digest = MessageDigest.getInstance("SHA-256")
            val source = context.contentResolver.openInputStream(uri)
                ?: error("No se pudo abrir el archivo seleccionado.")
            source.use { input ->
                target.outputStream().buffered().use { output ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        digest.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                    }
                }
            }
            val sha = digest.digest().joinToString("") { "%02x".format(it) }
            val decoded = target.inputStream().buffered().use { FitDecoder.decode(it) }
            require(decoded.totalMessageCount > 0) {
                "No se decodificaron mensajes FIT. ${decoded.errors.joinToString()}"
            }
            val entity = FitImportEntity(
                fileName = safeName,
                originalFilePath = target.absolutePath,
                importedAtEpochMs = System.currentTimeMillis(),
                messageCount = decoded.totalMessageCount,
                recordCount = decoded.recordCount,
                sessionCount = decoded.sessionCount,
                lapCount = decoded.lapCount,
                developerFieldCount = decoded.developerFieldCount,
                decodedJson = decoded.toJson(),
                decodeErrors = decoded.errors.joinToString("\n")
            )
            val id = AplDatabase.get(context).trainingDao().insertFitImport(entity)
            FitImportOutcome(id, safeName, decoded, sha)
        }
}
