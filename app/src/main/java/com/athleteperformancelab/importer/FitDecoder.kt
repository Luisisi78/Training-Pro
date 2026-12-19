package com.athleteperformancelab.importer

import com.garmin.fit.Decode
import com.garmin.fit.Mesg
import com.garmin.fit.MesgListener
import com.athleteperformancelab.physiology.HrvCalculator
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.time.Instant

data class FitFieldValue(
    val name: String,
    val units: String?,
    val values: List<String>,
    val validity: List<Boolean>
)
data class FitMessageValue(
    val messageName: String,
    val globalMessageNumber: Int,
    val fields: List<FitFieldValue>,
    val developerFields: List<FitFieldValue>
)
data class FitDecodeResult(
    val messages: List<FitMessageValue>,
    val recordCount: Int,
    val sessionCount: Int,
    val lapCount: Int,
    val developerFieldCount: Int,
    val heartRateMin: Double?,
    val heartRateMean: Double?,
    val heartRateMax: Double?,
    val maxDistanceMeters: Double?,
    val meanSpeedMetersPerSecond: Double?,
    val meanCadenceRpm: Double?,
    val rrIntervalsFromFitMs: List<Double>,
    val errors: List<String>
) {
    val totalMessageCount: Int get() = messages.size
    val hrv: HrvSummary by lazy {
        val result = HrvCalculator.calculate(rrIntervalsFromFitMs)
        HrvSummary(
            result.rmssdMs, result.lnRmssd, result.sdnnMs, result.meanRrMs,
            result.pnn50Percent, result.sd1Ms, result.sd2Ms,
            result.acceptedCount, result.rejectedCount, result.artifactPercent, result.status
        )
    }

    fun toJson(): String {
        val root = JSONObject()
        root.put("recordCount", recordCount)
        root.put("sessionCount", sessionCount)
        root.put("lapCount", lapCount)
        root.put("developerFieldCount", developerFieldCount)
        root.put("heartRateMin", heartRateMin)
        root.put("heartRateMean", heartRateMean)
        root.put("heartRateMax", heartRateMax)
        root.put("maxDistanceMeters", maxDistanceMeters)
        root.put("meanSpeedMetersPerSecond", meanSpeedMetersPerSecond)
        root.put("meanCadenceRpm", meanCadenceRpm)
        root.put("rrIntervalsFromFitMs", JSONArray(rrIntervalsFromFitMs))
        root.put("hrv", JSONObject().apply {
            put("rmssdMs", hrv.rmssdMs)
            put("lnRmssd", hrv.lnRmssd)
            put("sdnnMs", hrv.sdnnMs)
            put("meanRrMs", hrv.meanRrMs)
            put("pnn50Percent", hrv.pnn50Percent)
            put("sd1Ms", hrv.sd1Ms)
            put("sd2Ms", hrv.sd2Ms)
            put("acceptedCount", hrv.acceptedCount)
            put("rejectedCount", hrv.rejectedCount)
            put("artifactPercent", hrv.artifactPercent)
            put("status", hrv.status)
        })
        root.put("errors", JSONArray(errors))
        val all = JSONArray()
        messages.forEach { message ->
            val obj = JSONObject()
            obj.put("messageName", message.messageName)
            obj.put("globalMessageNumber", message.globalMessageNumber)
            fun fieldsJson(fields: List<FitFieldValue>): JSONArray {
                val array = JSONArray()
                fields.forEach { field ->
                    array.put(JSONObject().put("name", field.name)
                        .put("units", field.units)
                        .put("values", JSONArray(field.values))
                        .put("validity", JSONArray(field.validity)))
                }
                return array
            }
            obj.put("fields", fieldsJson(message.fields))
            obj.put("developerFields", fieldsJson(message.developerFields))
            all.put(obj)
        }
        root.put("messages", all)
        return root.toString()
    }
}
data class HrvSummary(
    val rmssdMs: Double?, val lnRmssd: Double?, val sdnnMs: Double?,
    val meanRrMs: Double?, val pnn50Percent: Double?, val sd1Ms: Double?, val sd2Ms: Double?, val acceptedCount: Int, val rejectedCount: Int,
    val artifactPercent: Double, val status: String
)

/**
 * Decodes all standard/developer messages exposed by Garmin FIT SDK.
 * Field.getValue() applies the FIT profile scale/offset; units are retained for audit.
 * Unknown fields are kept by name/value/units instead of being discarded.
 */
object FitDecoder {
    private const val FIT_EPOCH_UNIX_SECONDS = 631065600L // 1989-12-31 00:00:00 UTC

    fun decode(input: InputStream): FitDecodeResult {
        val messages = mutableListOf<FitMessageValue>()
        val errors = mutableListOf<String>()
        val heartRates = mutableListOf<Double>()
        val distances = mutableListOf<Double>()
        val speeds = mutableListOf<Double>()
        val cadences = mutableListOf<Double>()
        val rrIntervals = mutableListOf<Double>()
        var recordCount = 0
        var sessionCount = 0
        var lapCount = 0
        var developerFieldCount = 0

        val decoder = Decode()
        val listener = object : MesgListener {
            override fun onMesg(mesg: Mesg) {
                val name = mesg.getName() ?: "unknown"
                if (name.equals("record", true)) {
                    recordCount++
                    numericField(mesg, "heart_rate")?.let(heartRates::add)
                    numericField(mesg, "distance")?.let(distances::add)
                    numericField(mesg, "speed")?.let(speeds::add)
                    numericField(mesg, "cadence")?.let(cadences::add)
                }
                if (name.equals("session", true)) sessionCount++
                if (name.equals("lap", true)) lapCount++
                if (name.equals("hrv", true)) {
                    val field = mesg.getField("time")
                    if (field != null) {
                        for (i in 0 until field.getNumValues()) {
                            if (field.isValid(i)) {
                                val seconds = (field.getValue(i) as? Number)?.toDouble()
                                if (seconds != null && seconds in 0.3..2.0) rrIntervals += seconds * 1000.0
                            }
                        }
                    }
                }

                val standard = mesg.getFields().map { field ->
                    FitFieldValue(
                        name = field.getName() ?: "field_${field.getNum()}",
                        units = field.getUnits(),
                        values = (0 until field.getNumValues()).map { index ->
                            if (!field.isValid(index)) {
                                "INVALID"
                            } else {
                                val value = field.getValue(index)
                                if (name.equals("record", true) && field.getName().equals("timestamp", true)
                                    && value is Number) {
                                    Instant.ofEpochSecond(FIT_EPOCH_UNIX_SECONDS + value.toLong()).toString()
                                } else value?.toString() ?: "null"
                            }
                        },
                        validity = (0 until field.getNumValues()).map(field::isValid)
                    )
                }
                val developer = mesg.getDeveloperFields().map { field ->
                    developerFieldCount++
                    FitFieldValue(
                        name = field.getName() ?: "developer_field_${field.getNum()}",
                        units = field.getUnits(),
                        values = (0 until field.getNumValues()).map { index ->
                            if (field.isValid(index)) field.getValue(index)?.toString() ?: "null" else "INVALID"
                        },
                        validity = (0 until field.getNumValues()).map(field::isValid)
                    )
                }
                messages += FitMessageValue(name, mesg.getNum(), standard, developer)
            }
        }

        try {
            val completed = decoder.read(input, listener)
            if (!completed) errors += "El decodificador no confirmó el final del archivo."
        } catch (t: Throwable) {
            errors += (t.message ?: t.javaClass.simpleName)
        }

        return FitDecodeResult(
            messages = messages,
            recordCount = recordCount,
            sessionCount = sessionCount,
            lapCount = lapCount,
            developerFieldCount = developerFieldCount,
            heartRateMin = heartRates.minOrNull(),
            heartRateMean = heartRates.takeIf { it.isNotEmpty() }?.average(),
            heartRateMax = heartRates.maxOrNull(),
            maxDistanceMeters = distances.maxOrNull(),
            meanSpeedMetersPerSecond = speeds.takeIf { it.isNotEmpty() }?.average(),
            meanCadenceRpm = cadences.takeIf { it.isNotEmpty() }?.average(),
            rrIntervalsFromFitMs = rrIntervals,
            errors = errors
        )
    }

    private fun numericField(mesg: Mesg, name: String): Double? {
        val field = mesg.getField(name) ?: return null
        if (field.getNumValues() == 0 || !field.isValid(0)) return null
        return (field.getValue(0) as? Number)?.toDouble()
    }
}
