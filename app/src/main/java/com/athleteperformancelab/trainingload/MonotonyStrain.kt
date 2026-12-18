package com.athleteperformancelab.trainingload

import kotlin.math.sqrt

object MonotonyStrain {
    /**
     * Monotonía = media(carga_diaria_7d) / std(carga_diaria_7d).
     * Strain = carga_semanal * monotonía.
     * Devuelve null si std es 0 (7 días iguales, caso patológico).
     */
    data class Result(val monotony: Double?, val strain: Double?)

    fun compute(dailyLoads: List<Double>): Result {
        if (dailyLoads.size < 7) return Result(null, null)
        val window = dailyLoads.takeLast(7)
        val mean = window.average()
        val variance = window.sumOf { (it - mean) * (it - mean) } / window.size
        val std = sqrt(variance)
        if (std < 1e-6) return Result(null, null)
        val monotony = mean / std
        val weekly = window.sum()
        return Result(monotony, weekly * monotony)
    }
}
