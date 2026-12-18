package com.athleteperformancelab.physiology

enum class HeartRateZone(val index: Int, val label: String, val fromPct: Double, val toPct: Double) {
    Z1(1, "Recuperación", 0.50, 0.60),
    Z2(2, "Aeróbica", 0.60, 0.70),
    Z3(3, "Tempo", 0.70, 0.80),
    Z4(4, "Umbral", 0.80, 0.90),
    Z5(5, "VO2max", 0.90, 1.00);

    companion object {
        fun fromHr(hr: Int, maxHr: Int): HeartRateZone? {
            if (maxHr <= 0) return null
            val pct = hr.toDouble() / maxHr
            return values().firstOrNull { pct >= it.fromPct && pct < it.toPct }
                ?: if (pct >= 1.0) Z5 else null
        }
    }
}
