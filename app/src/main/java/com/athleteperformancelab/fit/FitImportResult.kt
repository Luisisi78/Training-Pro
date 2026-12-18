package com.athleteperformancelab.fit

data class FitImportResult(
    val success: Boolean,
    val fitFileId: Long?,
    val recordsInserted: Int,
    val warnings: List<String>,
    val error: String? = null
)
