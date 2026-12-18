package com.athleteperformancelab.steeplechase

import kotlin.math.sqrt

data class RepPace(
    val repIndex: Int,
    val paceSecPerKm: Double,
    val hrAvg: Int?,
    val hrMax: Int?
)

data class SteeplechaseAnalysisResult(
    val repCount: Int,
    val meanPaceSecPerKm: Double,
    val stdPaceSecPerKm: Double,
    val consistencyPercent: Double, // menor es más consistente
    val paceLossPercent: Double,    // (última - primera) / primera * 100
    val hrDriftPercent: Double?,
    val hasEnoughReps: Boolean
)
object SteeplechaseAnalysis {
    /**
     * Consistencia: std(pace)/mean(pace) * 100. Valores bajos = repeticiones muy consistentes.
     * Pérdida de ritmo: (pace_última - pace_primera)/pace_primera * 100.
     *   Nota: pace en s/km; mayor = más lento. Positivo = pérdida de velocidad.
     * Deriva cardíaca en reps: (HR_última - HR_primera)/HR_primera * 100.
     */
    fun compute(reps: List<RepPace>): SteeplechaseAnalysisResult {
        if (reps.size < 2) {
            val p = reps.firstOrNull()?.paceSecPerKm ?: 0.0
            return SteeplechaseAnalysisResult(
                repCount = reps.size,
                meanPaceSecPerKm = p,
                stdPaceSecPerKm = 0.0,
                consistencyPercent = 0.0,
                paceLossPercent = 0.0,
                hrDriftPercent = null,
                hasEnoughReps = false
            )
        }

        val paces = reps.map { it.paceSecPerKm }
        val mean = paces.average()
        val variance = paces.sumOf { (it - mean) * (it - mean) } / paces.size
        val std = sqrt(variance)
        val consistency = if (mean > 0) std / mean * 100.0 else 0.0
        val loss = if (paces.first() > 0) (paces.last() - paces.first()) / paces.first() * 100.0 else 0.0

        val hrFirst = reps.first().hrAvg
        val hrLast = reps.last().hrAvg
        val hrDrift = if (hrFirst != null && hrLast != null && hrFirst > 0)
            (hrLast - hrFirst).toDouble() / hrFirst * 100.0 else null

        return SteeplechaseAnalysisResult(
            repCount = reps.size,
            meanPaceSecPerKm = mean,
            stdPaceSecPerKm = std,
            consistencyPercent = consistency,
            paceLossPercent = loss,
            hrDriftPercent = hrDrift,
            hasEnoughReps = reps.size >= 3
        )
    }
}
