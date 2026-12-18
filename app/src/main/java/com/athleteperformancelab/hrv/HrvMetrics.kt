package com.athleteperformancelab.hrv

import kotlin.math.ln
import kotlin.math.sqrt

data class HrvResult(
    val meanRrMs: Double,
    val sdnnMs: Double,
    val rmssdMs: Double,
    val lnRmssd: Double,
    val validCount: Int,
    val totalCount: Int,
    val artifactPercent: Double
)

object HrvMetrics {
    private const val MIN_VALID_RR = 30
    private const val MAX_ARTIFACT_PERCENT = 5.0

    /**
     * Devuelve null si no hay suficientes RR válidos o si el porcentaje de artefactos > 5%.
     * No realiza interpolación; los RR marcados como artefacto se excluyen.
     */
    fun compute(rrMs: List<Int>, artifactFlags: List<Int>): HrvResult? {
        if (rrMs.size != artifactFlags.size) return null
        val valid = rrMs.filterIndexed { i, _ -> artifactFlags[i] == 0 }
        if (valid.size < MIN_VALID_RR) return null

        val artifactCount = artifactFlags.count { it != 0 }
        val artifactPct = artifactCount.toDouble() / rrMs.size * 100.0
        if (artifactPct > MAX_ARTIFACT_PERCENT) return null

        val mean = valid.average()
        val variance = valid.sumOf { (it - mean) * (it - mean) } / valid.size
        val sdnn = sqrt(variance)

        // RMSSD solo sobre diferencias consecutivas de RR válidos contiguos
        val diffs = mutableListOf<Double>()
        for (i in 1 until rrMs.size) {
            if (artifactFlags[i] == 0 && artifactFlags[i - 1] == 0) {
                diffs.add((rrMs[i] - rrMs[i - 1]).toDouble())
            }
        }
        val rmssd = if (diffs.isEmpty()) 0.0 else sqrt(diffs.sumOf { it * it } / diffs.size)
        val lnRmssd = if (rmssd > 0.0) ln(rmssd) else 0.0

        return HrvResult(
            meanRrMs = mean,
            sdnnMs = sdnn,
            rmssdMs = rmssd,
            lnRmssd = lnRmssd,
            validCount = valid.size,
            totalCount = rrMs.size,
            artifactPercent = artifactPct
        )
    }
}
