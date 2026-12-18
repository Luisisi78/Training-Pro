package com.athleteperformancelab.training

/**
 * Carga sRPE = RPE × duración_min.
 * EWMA: λ = 2 / (N + 1). Agudo N=7, Crónico N=28.
 */
object TrainingLoadCalculator {
    fun srpe(rpe: Int, durationMin: Int): Double = rpe.toDouble() * durationMin

    fun ewma(previous: Double, current: Double, days: Int): Double {
        val lambda = 2.0 / (days + 1)
        return lambda * current + (1 - lambda) * previous
    }
}
