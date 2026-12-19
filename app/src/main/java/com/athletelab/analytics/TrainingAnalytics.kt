package com.athletelab.analytics

import com.athletelab.domain.TrackPoint
import kotlin.math.*

object TrainingAnalytics {
    fun paceSecondsPerKm(distanceM: Double?, durationSec: Double?): Double? = if (distanceM != null && distanceM > 0 && durationSec != null && durationSec > 0) durationSec * 1000.0 / distanceM else null
    fun sRpeLoad(durationMinutes: Double, rpe: Int): Double = durationMinutes.coerceAtLeast(0.0) * rpe.coerceIn(0,10)

    /** Banister-style TRIMP using sex-neutral exponential HR reserve approximation. Requires resting and max HR. */
    fun trimp(durationMinutes: Double, avgHr: Double?, restingHr: Double?, maxHr: Double?): Double? {
        if (avgHr == null || restingHr == null || maxHr == null || maxHr <= restingHr) return null
        val hrr = ((avgHr-restingHr)/(maxHr-restingHr)).coerceIn(0.0,1.0)
        return durationMinutes * hrr * 0.64 * exp(1.92*hrr)
    }

    fun heartRateZones(points: List<TrackPoint>, maxHr: Int): Map<Int, Double> {
        if (maxHr <= 0) return emptyMap()
        val bins = mutableMapOf(1 to 0.0,2 to 0.0,3 to 0.0,4 to 0.0,5 to 0.0)
        val valid = points.filter { it.heartRate in 30..240 && it.timestamp != null }.sortedBy { it.timestamp }
        valid.zipWithNext().forEach { (a,b) ->
            val dt = ((b.timestamp!!-a.timestamp!!)/1000.0).coerceIn(0.0,10.0)
            val pct = a.heartRate!!.toDouble()/maxHr
            val zone = when { pct < .60 -> 1; pct < .70 -> 2; pct < .80 -> 3; pct < .90 -> 4; else -> 5 }
            bins[zone] = bins.getValue(zone)+dt
        }
        return bins
    }

    /** First-half vs second-half speed/HR efficiency change. Needs time-aligned HR and speed samples. */
    fun aerobicDecoupling(points: List<TrackPoint>): Double? {
        val valid = points.filter { it.speedMps != null && it.speedMps > 1.0 && it.heartRate in 50..220 }.sortedBy { it.timestamp ?: Long.MIN_VALUE }
        if (valid.size < 20) return null
        val half=valid.size/2
        fun ratio(list: List<TrackPoint>): Double? {
            val speed=list.mapNotNull { it.speedMps }.average(); val hr=list.mapNotNull { it.heartRate?.toDouble() }.average()
            return if (speed>0 && hr>0) speed/hr else null
        }
        val first=ratio(valid.take(half)) ?: return null; val second=ratio(valid.drop(half)) ?: return null
        return ((first-second)/first)*100.0
    }

    /** Riegel race-time projection. Meaningful only from a valid recent race/test result. */
    fun riegelPrediction(timeSec: Double, distanceM: Double, targetDistanceM: Double, exponent: Double = 1.06): Double? {
        if (timeSec<=0 || distanceM<=0 || targetDistanceM<=0) return null
        return timeSec * (targetDistanceM/distanceM).pow(exponent)
    }

    /** Daniels VDOT approximation from race performance; it is a performance index, not a lab VO2max measurement. */
    fun vdot(timeMinutes: Double, distanceMeters: Double): Double? {
        if (timeMinutes<=0 || distanceMeters<=0) return null
        val v=distanceMeters/timeMinutes
        val vo2=-4.60+0.182258*v+0.000104*v*v
        val pct=0.8+0.1894393*exp(-0.012778*timeMinutes)+0.2989558*exp(-0.1932605*timeMinutes)
        return vo2/pct
    }

    fun ctl(previous: Double, load: Double, days: Double = 42.0): Double = previous+(load-previous)/days
    fun atl(previous: Double, load: Double, days: Double = 7.0): Double = previous+(load-previous)/days
    fun tsb(ctl: Double, atl: Double): Double = ctl-atl

    fun qualityWarnings(points: List<TrackPoint>): List<String> {
        val warnings=mutableListOf<String>()
        val times=points.mapNotNull { it.timestamp }.sorted()
        if (times.size>=2 && times.zipWithNext().any { (a,b)-> b<=a || b-a>120_000 }) warnings += "Timestamps duplicados, invertidos o con huecos mayores de 2 minutos."
        if (points.count { it.heartRate in 30..240 } < points.size*.5) warnings += "Cobertura de FC inferior al 50%."
        if (points.all { it.cadence == null || it.cadence == 0 }) warnings += "No hay cadencia utilizable."
        if (points.none { it.latitude != null && it.longitude != null }) warnings += "No hay GPS; distancia y ritmo pueden no estar disponibles."
        return warnings
    }
}
