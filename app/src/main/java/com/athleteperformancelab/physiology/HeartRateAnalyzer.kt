package com.athleteperformancelab.physiology

import com.athleteperformancelab.data.local.entity.HeartRateSample

data class ZoneDistribution(
    val secondsPerZone: Map<HeartRateZone, Int>,
    val totalSeconds: Int
)

data class HeartRateSummary(
    val meanBpm: Double,
    val maxBpm: Int,
    val minBpm: Int,
    val sampleCount: Int,
    val durationS: Int
)

object HeartRateAnalyzer {
    fun summarize(samples: List<HeartRateSample>): HeartRateSummary? {
        if (samples.isEmpty()) return null
        val bpms = samples.map { it.bpm }
        val duration = ((samples.last().timestampUtcMs - samples.first().timestampUtcMs) / 1000).toInt()
        return HeartRateSummary(
            meanBpm = bpms.average(),
            maxBpm = bpms.maxOrNull() ?: 0,
            minBpm = bpms.minOrNull() ?: 0,
            sampleCount = samples.size,
            durationS = duration.coerceAtLeast(0)
        )
    }

    /**
     * Distribución por zonas asumiendo muestreo 1 Hz uniforme.
     * Si los timestamps no son uniformes, se aproxima por conteo de muestras.
     */
    fun zoneDistribution(samples: List<HeartRateSample>, maxHr: Int): ZoneDistribution {
        val counts = mutableMapOf<HeartRateZone, Int>()
        for (z in HeartRateZone.values()) counts[z] = 0
        for (s in samples) {
            val z = HeartRateZone.fromHr(s.bpm, maxHr) ?: continue
            counts[z] = (counts[z] ?: 0) + 1
        }
        return ZoneDistribution(counts, samples.size)
    }

    /**
     * Deriva cardíaca entre dos mitades de la sesión:
     *   (HR_segunda_mitad - HR_primera_mitad) / HR_primera_mitad * 100
     * Requiere ≥10 muestras por mitad.
     */
    fun cardiacDriftPercent(samples: List<HeartRateSample>): Double? {
        if (samples.size < 20) return null
        val mid = samples.size / 2
        val firstAvg = samples.take(mid).map { it.bpm }.average()
        val secondAvg = samples.drop(mid).map { it.bpm }.average()
        if (firstAvg <= 0.0) return null
        return (secondAvg - firstAvg) / firstAvg * 100.0
    }

    /**
     * Recuperación cardíaca: caída de HR en los 60s posteriores al final de un esfuerzo.
     * Requiere muestras con 1Hz y HR máximo reciente.
     */
    fun cardiacRecovery60s(samples: List<HeartRateSample>): Int? {
        if (samples.size < 3) return null
        val peakIdx = samples.indices.maxByOrNull { samples[it].bpm } ?: return null
        val peakTs = samples[peakIdx].timestampUtcMs
        val target = samples.drop(peakIdx + 1).firstOrNull {
            it.timestampUtcMs >= peakTs + 60_000L
        } ?: return null
        return samples[peakIdx].bpm - target.bpm
    }
}
