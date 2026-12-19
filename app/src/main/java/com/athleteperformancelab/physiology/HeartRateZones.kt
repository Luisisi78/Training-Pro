package com.athleteperformancelab.physiology

data class TimedHeartRate(val elapsedSeconds: Double, val bpm: Double)
data class ZoneTime(val zoneNumber: Int, val lowerExclusiveBpm: Double, val upperInclusiveBpm: Double?, val seconds: Double)

object HeartRateZones {
    /**
     * upperBounds must be ascending personalized zone ceilings, e.g. [120, 140, 155, 170].
     * The final zone is open-ended. Time is integrated between adjacent samples only when
     * the gap is <= maxGapSeconds; missing intervals are not imputed.
     */
    fun timeInZones(
        samples: List<TimedHeartRate>,
        upperBounds: List<Double>,
        maxGapSeconds: Double = 5.0
    ): List<ZoneTime> {
        require(upperBounds.isNotEmpty() && upperBounds.zipWithNext().all { it.first < it.second })
        val seconds = DoubleArray(upperBounds.size + 1)
        val sorted = samples.filter { it.elapsedSeconds >= 0 && it.bpm in 30.0..240.0 }
            .sortedBy { it.elapsedSeconds }
        sorted.zipWithNext().forEach { (a, b) ->
            val gap = b.elapsedSeconds - a.elapsedSeconds
            if (gap <= 0 || gap > maxGapSeconds) return@forEach
            val averageHr = (a.bpm + b.bpm) / 2.0
            val zone = upperBounds.indexOfFirst { averageHr <= it }.let { if (it < 0) upperBounds.size else it }
            seconds[zone] += gap
        }
        return seconds.mapIndexed { index, value ->
            ZoneTime(
                zoneNumber = index + 1,
                lowerExclusiveBpm = if (index == 0) 0.0 else upperBounds[index - 1],
                upperInclusiveBpm = upperBounds.getOrNull(index),
                seconds = value
            )
        }
    }
}
