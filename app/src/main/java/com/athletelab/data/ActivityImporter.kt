package com.athletelab.data

import android.content.Context
import android.net.Uri
import android.util.Xml
import com.athletelab.domain.ActivitySummary
import com.athletelab.domain.ParsedActivity
import com.athletelab.domain.TrackPoint
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import kotlin.math.*

/** Offline FIT/GPX importer. FIT fields not present in a file remain null; they are never fabricated. */
class ActivityImporter(private val context: Context) {
    fun import(uri: Uri): ParsedActivity {
        val name = queryName(uri) ?: "activity"
        val stream = context.contentResolver.openInputStream(uri) ?: error("No se pudo abrir el archivo")
        stream.use {
            val bytes = it.readBytes()
            return when {
                name.lowercase().endsWith(".fit") || (bytes.size > 12 && bytes.copyOfRange(8, 12).decodeToString() == ".FIT") -> parseFit(name, bytes)
                name.lowercase().endsWith(".gpx") || bytes.toString(Charsets.UTF_8).contains("<gpx", true) -> parseGpx(name, bytes.inputStream())
                else -> error("Formato no soportado. Importa FIT o GPX.")
            }
        }
    }

    private fun queryName(uri: Uri): String? = context.contentResolver.query(uri, null, null, null, null)?.use { c ->
        val i = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
        if (i >= 0 && c.moveToFirst()) c.getString(i) else null
    }

    private data class FieldDef(val number: Int, val size: Int, val baseType: Int)
    private data class LocalDef(val bigEndian: Boolean, val global: Int, val fields: List<FieldDef>, val devSizes: List<Int>)
    private data class RawMsg(val global: Int, val fields: Map<Int, Any?>)

    private fun parseFit(name: String, b: ByteArray): ParsedActivity {
        require(b.size >= 14 && b.copyOfRange(8, 12).decodeToString() == ".FIT") { "Cabecera FIT inválida" }
        val headerSize = b[0].toInt() and 0xff
        val dataSize = ByteBuffer.wrap(b, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xffffffffL
        require(headerSize + dataSize <= b.size) { "Archivo FIT truncado" }
        val defs = mutableMapOf<Int, LocalDef>()
        val messages = mutableListOf<RawMsg>()
        var p = headerSize
        val end = (headerSize + dataSize).toInt()
        var lastTimestamp: Long? = null
        while (p < end) {
            val header = b[p++].toInt() and 0xff
            val compressed = (header and 0x80) != 0
            val local = if (compressed) (header shr 5) and 0x03 else header and 0x0f
            if (!compressed && (header and 0x40) != 0) {
                require(p + 5 <= end) { "Definición FIT incompleta" }
                val architecture = b[p + 1].toInt() and 0xff
                val order = if (architecture == 0) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
                val global = ByteBuffer.wrap(b, p + 2, 2).order(order).short.toInt() and 0xffff
                val count = b[p + 4].toInt() and 0xff
                var q = p + 5
                val fields = mutableListOf<FieldDef>()
                repeat(count) {
                    if (q + 3 > end) error("Definición de campos incompleta")
                    fields += FieldDef(b[q].toInt() and 0xff, b[q + 1].toInt() and 0xff, b[q + 2].toInt() and 0xff); q += 3
                }
                val devSizes = mutableListOf<Int>()
                if ((header and 0x20) != 0) {
                    val n = b[q++].toInt() and 0xff
                    repeat(n) { devSizes += (b[q + 1].toInt() and 0xff); q += 3 }
                }
                defs[local] = LocalDef(architecture != 0, global, fields, devSizes)
                p = q; continue
            }
            val def = defs[local] ?: error("Mensaje FIT sin definición local $local")
            val order = if (def.bigEndian) ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN
            val values = mutableMapOf<Int, Any?>()
            for (f in def.fields) {
                require(p + f.size <= end) { "Registro FIT truncado" }
                values[f.number] = decodeValue(b, p, f.size, f.baseType, order)
                p += f.size
            }
            def.devSizes.forEach { p += it }
            if (compressed) {
                val low = header and 0x1f
                val prev = lastTimestamp
                if (prev != null) {
                    var t = (prev and -32L) or low.toLong()
                    if (t < prev) t += 32L
                    values[253] = t
                }
            }
            if (def.global == 20) {
                val t = (values[253] as? Number)?.toLong()
                if (t != null) lastTimestamp = t
            }
            messages += RawMsg(def.global, values)
        }
        val fileId = messages.firstOrNull { it.global == 0 }?.fields
        val device = fileId?.get(8)?.toString()?.takeIf { it.isNotBlank() } ?: messages.firstOrNull { it.global == 23 }?.fields?.get(27)?.toString()?.takeIf { it.isNotBlank() }
        val points = messages.filter { it.global == 20 }.mapNotNull { m ->
            val f = m.fields
            val t = (f[253] as? Number)?.toLong()?.let { FIT_EPOCH + it * 1000L }
            val lat = (f[0] as? Number)?.toDouble()?.let { it * 180.0 / 2147483648.0 }
            val lon = (f[1] as? Number)?.toDouble()?.let { it * 180.0 / 2147483648.0 }
            val alt = (f[2] as? Number)?.toDouble()?.let { it / 5.0 - 500.0 }
            TrackPoint(t, lat, lon, alt, (f[3] as? Number)?.toInt(), (f[4] as? Number)?.toInt(),
                (f[5] as? Number)?.toDouble()?.div(100.0), (f[6] as? Number)?.toDouble()?.div(1000.0),
                (f[7] as? Number)?.toInt(), (f[13] as? Number)?.toInt())
        }
        val timed = points.mapNotNull { it.timestamp }.sorted()
        val recordStart = timed.minOrNull()
        val recordSpan = if (timed.size >= 2) (timed.last() - timed.first()) / 1000.0 else null
        val sessionFields = messages.firstOrNull { it.global == 18 }?.fields
        val sessionStart = (sessionFields?.get(2) as? Number)?.toLong()?.let { FIT_EPOCH + it*1000L }
        val sessionDuration = (sessionFields?.get(7) as? Number)?.toDouble()?.div(1000.0)
        val start = sessionStart?.takeIf { recordStart != null && kotlin.math.abs(it-recordStart) <= 60_000L } ?: recordStart
        val timeSpan = sessionDuration?.takeIf { recordSpan != null && kotlin.math.abs(it-recordSpan) <= 5.0 } ?: recordSpan
        val validTimes = timed.zipWithNext().count { (a, z) -> z > a && z - a < 120_000 }
        val hrs = points.mapNotNull { it.heartRate }.filter { it in 30..240 }
        val cad = points.mapNotNull { it.cadence }.filter { it in 1..250 }
        val dist = points.mapNotNull { it.distanceM }.maxOrNull() ?: gpsDistance(points)
        val gps = points.count { it.latitude != null && it.longitude != null }
        val warnings = mutableListOf<String>()
        if (points.isEmpty()) warnings += "No se encontraron registros de actividad."
        if (timeSpan == null || validTimes < max(2, timed.size / 2)) warnings += "Marcas temporales incompletas o inconsistentes; no calcular ritmos basados en tiempo sin validación."
        val duplicateTimes = timed.size - timed.distinct().size
        if (duplicateTimes > 0) warnings += "$duplicateTimes registros comparten timestamp; revisar alineación antes de análisis segundo a segundo."
        if (hrs.isEmpty()) warnings += "El archivo no contiene FC válida."
        if (cad.isEmpty()) warnings += "No hay cadencia válida en los registros."
        if (gps == 0) warnings += "No hay coordenadas GPS en este archivo."
        if (elevationsAreConstant(points)) warnings += "Altitud prácticamente constante: posible campo no calibrado o sensor sin variación."
        val elev = points.mapNotNull { it.altitudeM }
        val gain = elev.zipWithNext().sumOf { (a, z) -> if (z - a > 0.8) z - a else 0.0 }.takeIf { elev.size > 1 }
        val summary = ActivitySummary(name, device, start, timeSpan, dist, hrs.average().takeIf { hrs.isNotEmpty() }, hrs.minOrNull(), hrs.maxOrNull(), cad.average().takeIf { cad.isNotEmpty() }, gain, points.size, warnings)
        return ParsedActivity(summary, points, "FIT")
    }

    private fun decodeValue(b: ByteArray, offset: Int, size: Int, base: Int, order: ByteOrder): Any? {
        val type = base and 0x1f
        if (type == 7) return b.copyOfRange(offset, offset + size).toString(Charsets.UTF_8).trimEnd('\u0000')
        val width = when (type) { 3,4 -> 2; 5,6,10 -> 4; 11,15,16 -> 8; else -> 1 }
        if (size < width) return null
        val bb = ByteBuffer.wrap(b, offset, width).order(order)
        val value: Number = when (type) {
            1 -> bb.get().toInt()
            3 -> bb.short.toInt()
            4 -> bb.short.toInt() and 0xffff
            5 -> bb.int
            6 -> bb.int.toLong() and 0xffffffffL
            10 -> bb.float
            11 -> bb.double
            15 -> bb.long.toULong().toString().toDoubleOrNull() ?: Double.NaN
            16 -> bb.long
            else -> bb.get().toInt() and 0xff
        }
        val invalid = when (type) { 0,2,7,9,12 -> 255.0; 1 -> 127.0; 3 -> 32767.0; 4,13 -> 65535.0; 5 -> 2147483647.0; 6,14 -> 4294967295.0; else -> Double.NaN }
        if (value.toDouble() == invalid || value.toDouble().isNaN()) return null
        return value
    }

    private fun elevationsAreConstant(points: List<TrackPoint>): Boolean {
        val values = points.mapNotNull { it.altitudeM }
        return values.size > 10 && (values.maxOrNull()!! - values.minOrNull()!!) < 0.2
    }

    private fun parseGpx(name: String, input: InputStream): ParsedActivity {
        val parser = Xml.newPullParser(); parser.setInput(input, "UTF-8")
        val points = mutableListOf<TrackPoint>()
        var lat: Double? = null; var lon: Double? = null; var ele: Double? = null; var time: Long? = null
        var hr: Int? = null; var cad: Int? = null; var inTrackPoint = false; var tag = ""
        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.START_TAG -> {
                    tag = parser.name.substringAfter(':')
                    if (tag == "trkpt" || tag == "rtept") { inTrackPoint = true; lat = parser.getAttributeValue(null, "lat")?.toDoubleOrNull(); lon = parser.getAttributeValue(null, "lon")?.toDoubleOrNull(); ele = null; time = null; hr = null; cad = null }
                }
                XmlPullParser.TEXT -> if (inTrackPoint) when (tag) {
                    "ele" -> ele = parser.text.trim().toDoubleOrNull()
                    "time" -> time = runCatching { Instant.parse(parser.text.trim()).toEpochMilli() }.getOrNull()
                    "hr" -> hr = parser.text.trim().toIntOrNull()
                    "cad" -> cad = parser.text.trim().toIntOrNull()
                }
                XmlPullParser.END_TAG -> {
                    val endTag = parser.name.substringAfter(':')
                    if (inTrackPoint && (endTag == "trkpt" || endTag == "rtept")) { points += TrackPoint(time, lat, lon, ele, hr, cad); inTrackPoint = false }
                    tag = ""
                }
            }
            parser.next()
        }
        val sorted = points.mapNotNull { it.timestamp }.sorted()
        val hrs = points.mapNotNull { it.heartRate }.filter { it in 30..240 }
        val cads = points.mapNotNull { it.cadence }.filter { it in 1..250 }
        val distance = points.zipWithNext().sumOf { (a,z) -> if (a.latitude != null && a.longitude != null && z.latitude != null && z.longitude != null) haversine(a.latitude,a.longitude,z.latitude,z.longitude) else 0.0 }
        val elevations = points.mapNotNull { it.altitudeM }
        val gain = elevations.zipWithNext().sumOf { (a,z) -> if (z-a > 0.8) z-a else 0.0 }.takeIf { elevations.size > 1 }
        val warnings = mutableListOf<String>()
        if (points.isEmpty()) warnings += "GPX sin puntos de track."
        if (hrs.isEmpty()) warnings += "El GPX no contiene extensiones de FC."
        if (cads.isEmpty()) warnings += "El GPX no contiene cadencia válida."
        val duration = if (sorted.size >= 2) (sorted.last()-sorted.first())/1000.0 else null
        return ParsedActivity(ActivitySummary(name, "GPX", sorted.minOrNull(), duration, distance.takeIf { it > 0 }, hrs.average().takeIf { hrs.isNotEmpty() }, hrs.minOrNull(), hrs.maxOrNull(), cads.average().takeIf { cads.isNotEmpty() }, gain, points.size, warnings), points, "GPX")
    }

    private fun gpsDistance(points: List<TrackPoint>): Double? {
        val gps = points.filter { it.latitude != null && it.longitude != null }
        if (gps.size < 2) return null
        return gps.zipWithNext().sumOf { (a,z) -> haversine(a.latitude!!,a.longitude!!,z.latitude!!,z.longitude!!) }
    }

    private fun haversine(a: Double,b: Double,c: Double,d: Double): Double {
        val r=6371000.0; val p1=Math.toRadians(a); val p2=Math.toRadians(c); val dp=Math.toRadians(c-a); val dl=Math.toRadians(d-b)
        val x=sin(dp/2).pow(2)+cos(p1)*cos(p2)*sin(dl/2).pow(2); return 2*r*asin(sqrt(x.coerceIn(0.0,1.0)))
    }
    companion object { private const val FIT_EPOCH = 631065600000L }
}
