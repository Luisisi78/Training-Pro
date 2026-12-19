package com.athletelab.domain

import java.time.Instant

data class TrackPoint(
    val timestamp: Long?, val latitude: Double? = null, val longitude: Double? = null,
    val altitudeM: Double? = null, val heartRate: Int? = null, val cadence: Int? = null,
    val distanceM: Double? = null, val speedMps: Double? = null, val powerW: Int? = null,
    val temperatureC: Int? = null
)

data class ActivitySummary(
    val sourceName: String, val sourceDevice: String?, val startEpochMs: Long?, val durationSec: Double?,
    val distanceM: Double?, val avgHr: Double?, val minHr: Int?, val maxHr: Int?,
    val avgCadence: Double?, val elevationGainM: Double?, val pointCount: Int,
    val warnings: List<String> = emptyList()
)

data class ParsedActivity(val summary: ActivitySummary, val points: List<TrackPoint>, val format: String)

data class TrainingMetrics(
    val paceSecPerKm: Double?, val hrZoneSeconds: Map<Int, Double>, val sRpeLoad: Double?,
    val trimp: Double?, val aerobicDecouplingPct: Double?, val qualityFlags: List<String>
)
