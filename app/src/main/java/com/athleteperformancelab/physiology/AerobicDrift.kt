package com.athleteperformancelab.physiology

data class AerobicPoint(val elapsedSeconds: Double, val heartRateBpm: Double, val speedMetersPerSecond: Double)
data class AerobicDriftResult(
    val firstHalfEfficiency: Double,
    val secondHalfEfficiency: Double,
    val decouplingPercent: Double,
    val firstHalfMeanHr: Double,
    val secondHalfMeanHr: Double,
    val firstHalfMeanSpeed: Double,
    val secondHalfMeanSpeed: Double,
    val status: String
)

object AerobicDrift {
    /**
     * Efficiency factor = speed (m/s) / HR (bpm).
     * Decoupling = (EF1 - EF2) / EF1 * 100.
     * Only valid for reasonably steady, continuous segments with synchronized HR and speed.
     */
    fun calculate(points: List<AerobicPoint>, minimumPointsPerHalf: Int = 10): AerobicDriftResult? {
        val valid = points.filter {
            it.elapsedSeconds >= 0 && it.heartRateBpm in 40.0..230.0 &&
                it.speedMetersPerSecond in 0.5..12.0
        }.sortedBy { it.elapsedSeconds }
        if (valid.size < minimumPointsPerHalf * 2) return null
        val splitTime = (valid.first().elapsedSeconds + valid.last().elapsedSeconds) / 2.0
        val first = valid.filter { it.elapsedSeconds <= splitTime }
        val second = valid.filter { it.elapsedSeconds > splitTime }
        if (first.size < minimumPointsPerHalf || second.size < minimumPointsPerHalf) return null
        val gaps = valid.zipWithNext { a, b -> b.elapsedSeconds - a.elapsedSeconds }
        if (gaps.any { it <= 0 || it > 10.0 }) return null
        val hr1 = first.map { it.heartRateBpm }.average()
        val hr2 = second.map { it.heartRateBpm }.average()
        val speed1 = first.map { it.speedMetersPerSecond }.average()
        val speed2 = second.map { it.speedMetersPerSecond }.average()
        val ef1 = speed1 / hr1
        val ef2 = speed2 / hr2
        if (ef1 <= 0) return null
        return AerobicDriftResult(
            ef1, ef2, (ef1 - ef2) / ef1 * 100.0,
            hr1, hr2, speed1, speed2,
            "Indicador descriptivo. Requiere esfuerzo estable, terreno comparable, clima y sensores sincronizados."
        )
    }
}
