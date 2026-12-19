package com.athleteperformancelab.physiology

data class EdwardsTrimpResult(val score: Double, val zoneMinutes: List<Double>)

object EdwardsTrimp {
    /**
     * Edwards TRIMP = sum(minutes in each of 5 HR zones * zone weight 1..5).
     * Requires five individually defined zones and valid time-in-zone data.
     */
    fun calculate(zones: List<ZoneTime>): EdwardsTrimpResult {
        require(zones.size == 5) { "Edwards TRIMP requiere exactamente cinco zonas cardíacas." }
        val minutes = zones.map { it.seconds.coerceAtLeast(0.0) / 60.0 }
        val score = minutes.mapIndexed { index, value -> value * (index + 1) }.sum()
        return EdwardsTrimpResult(score, minutes)
    }
}
