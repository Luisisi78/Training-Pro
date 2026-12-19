package com.athleteperformancelab.physiology

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.sqrt

data class HrvResult(
    val inputCount: Int,
    val acceptedCount: Int,
    val rejectedCount: Int,
    val artifactPercent: Double,
    val meanRrMs: Double?,
    val meanHeartRateBpm: Double?,
    val rmssdMs: Double?,
    val lnRmssd: Double?,
    val sdnnMs: Double?,
    val pnn50Percent: Double?,
    val sd1Ms: Double?,
    val sd2Ms: Double?,
    val successivePairCount: Int,
    val status: String
)

object HrvCalculator {
    /**
     * Conservative signal screening, not a clinical ectopic-beat classifier.
     * Rejects RR outside 300..2000 ms and values >20% from a local median.
     * RMSSD uses only adjacent original intervals that both passed screening;
     * it never joins across a rejected interval.
     */
    fun calculate(
        rrMilliseconds: List<Double>,
        minimumAcceptedIntervals: Int = 60
    ): HrvResult {
        val accepted = BooleanArray(rrMilliseconds.size)
        for (i in rrMilliseconds.indices) {
            val value = rrMilliseconds[i]
            if (!value.isFinite() || value !in 300.0..2000.0) continue
            val neighborhood = (maxOf(0, i - 2)..minOf(rrMilliseconds.lastIndex, i + 2))
                .map { rrMilliseconds[it] }
                .filter { it.isFinite() && it in 300.0..2000.0 }
                .sorted()
            if (neighborhood.isEmpty()) continue
            val median = neighborhood[neighborhood.size / 2]
            if (median > 0 && abs(value - median) / median <= 0.20) accepted[i] = true
        }

        val clean = rrMilliseconds.indices.filter { accepted[it] }.map { rrMilliseconds[it] }
        val pairs = (0 until rrMilliseconds.lastIndex.coerceAtLeast(0))
            .filter { accepted[it] && accepted[it + 1] }
            .map { rrMilliseconds[it + 1] - rrMilliseconds[it] }

        val rejected = rrMilliseconds.size - clean.size
        val artifactPercent = if (rrMilliseconds.isEmpty()) 100.0 else rejected * 100.0 / rrMilliseconds.size
        if (clean.size < minimumAcceptedIntervals || pairs.size < minimumAcceptedIntervals - 1) {
            return HrvResult(
                rrMilliseconds.size, clean.size, rejected, artifactPercent,
                null, null, null, null, null, null, null, null, pairs.size,
                "Datos insuficientes o demasiados intervalos rechazados para RMSSD/SDNN."
            )
        }

        val mean = clean.average()
        val sdnn = sqrt(clean.sumOf { (it - mean) * (it - mean) } / (clean.size - 1))
        val rmssd = sqrt(pairs.sumOf { it * it } / pairs.size)
        val ln = rmssd.takeIf { it > 0 }?.let(::ln)
        val pnn50 = pairs.count { abs(it) > 50.0 } * 100.0 / pairs.size
        val sd1 = rmssd / sqrt(2.0)
        val sd2 = sqrt((2.0 * sdnn * sdnn - 0.5 * rmssd * rmssd).coerceAtLeast(0.0))
        val status = if (clean.size >= 300 && artifactPercent <= 5.0) {
            "Calidad de señal razonable y >=300 intervalos. Comparar solo con protocolo de reposo estandarizado."
        } else {
            "Resultado exploratorio; no equivale a una medición estandarizada de VFC en reposo."
        }

        return HrvResult(
            inputCount = rrMilliseconds.size,
            acceptedCount = clean.size,
            rejectedCount = rejected,
            artifactPercent = artifactPercent,
            meanRrMs = mean,
            meanHeartRateBpm = 60000.0 / mean,
            rmssdMs = rmssd,
            lnRmssd = ln,
            sdnnMs = sdnn,
            pnn50Percent = pnn50,
            sd1Ms = sd1,
            sd2Ms = sd2,
            successivePairCount = pairs.size,
            status = status
        )
    }
}
