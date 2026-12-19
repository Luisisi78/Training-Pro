package com.athleteperformancelab.physiology

import kotlin.math.pow
import kotlin.math.sqrt

data class DailyLoad(val dateEpochDay: Long, val load: Double)
data class LoadTrend(
    val acuteEwma: Double,
    val chronicEwma: Double,
    val monotony: Double?,
    val strain: Double?,
    val acuteChronicRatio: Double?
)

object TrainingLoadCalculator {
    fun srpeLoad(durationMinutes: Double, rpe0to10: Double): Double {
        require(durationMinutes >= 0.0)
        require(rpe0to10 in 0.0..10.0)
        return durationMinutes * rpe0to10
    }

    private fun ewma(values: List<Double>, days: Int): Double {
        if (values.isEmpty()) return 0.0
        val alpha = 2.0 / (days + 1.0)
        return values.drop(1).fold(values.first()) { previous, current ->
            alpha * current + (1.0 - alpha) * previous
        }
    }

    fun calculate(dailyLoads: List<DailyLoad>): LoadTrend {
        val sorted = dailyLoads.sortedBy { it.dateEpochDay }.takeLast(28)
        val values = sorted.map { it.load.coerceAtLeast(0.0) }
        val acute = ewma(values.takeLast(7), 7)
        val chronic = ewma(values, 28)

        val lastSeven = values.takeLast(7)
        val mean = lastSeven.average().takeIf { lastSeven.isNotEmpty() } ?: 0.0
        val sd = if (lastSeven.size > 1) {
            sqrt(lastSeven.sumOf { (it - mean).pow(2) } / (lastSeven.size - 1))
        } else 0.0
        val monotony = if (sd > 0.0) mean / sd else null
        val strain = monotony?.let { lastSeven.sum() * it }
        val ratio = if (chronic > 0.0) acute / chronic else null
        return LoadTrend(acute, chronic, monotony, strain, ratio)
    }
}
