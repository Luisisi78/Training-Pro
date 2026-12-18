package com.athleteperformancelab.hrv

object ArtifactDetector {
    private const val RELATIVE_THRESHOLD = 0.20

    /**
     * Marca como artefacto si |RR_i - RR_{i-1}| / RR_{i-1} > 0.20.
     * El primer RR no puede evaluarse (no tiene predecesor).
     */
    fun flag(rrList: List<Int>): List<Int> {
        if (rrList.isEmpty()) return emptyList()
        val flags = IntArray(rrList.size) { 0 }
        for (i in 1 until rrList.size) {
            val prev = rrList[i - 1]
            if (prev <= 0) {
                flags[i] = 1
                continue
            }
            val relDiff = kotlin.math.abs(rrList[i] - prev).toDouble() / prev
            if (relDiff > RELATIVE_THRESHOLD) flags[i] = 1
        }
        return flags.toList()
    }
}
