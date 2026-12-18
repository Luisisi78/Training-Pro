package com.athleteperformancelab.trainingload

import com.athleteperformancelab.data.local.dao.TrainingSessionDao
import com.athleteperformancelab.data.local.entity.TrainingSession
import com.athleteperformancelab.training.TrainingLoadCalculator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Calendar
import java.util.TimeZone
import javax.inject.Inject

data class DailyLoadPoint(
    val dateUtcMs: Long,
    val load: Double,
    val ewmaAcute: Double,
    val ewmaChronic: Double
)

class TrainingLoadRepository @Inject constructor(
    private val sessionDao: TrainingSessionDao
) {
    fun observeDailyLoads(daysBack: Int = 120): Flow<List<DailyLoadPoint>> =
        sessionDao.observeAll().map { sessions ->
            buildDailyLoads(sessions, daysBack)
        }

    private fun buildDailyLoads(sessions: List<TrainingSession>, daysBack: Int): List<DailyLoadPoint> {
        val now = System.currentTimeMillis()
        val dayMs = 86_400_000L
        val start = now - daysBack * dayMs

        val byDay = sessions
            .filter { it.startUtcMs >= start }
            .groupBy { dayKey(it.startUtcMs) }
            .mapValues { (_, list) ->
                list.sumOf { session ->
                    val durMin = ((session.endUtcMs - session.startUtcMs) / 60_000L).toInt()
                    val rpe = session.rpe ?: 0
                    TrainingLoadCalculator.srpe(rpe, durMin)
                }
            }

        var ewmaA = 0.0
        var ewmaC = 0.0
        val out = mutableListOf<DailyLoadPoint>()
        var cursor = start
        while (cursor <= now) {
            val key = dayKey(cursor)
            val load = byDay[key] ?: 0.0
            ewmaA = TrainingLoadCalculator.ewma(ewmaA, load, 7)
            ewmaC = TrainingLoadCalculator.ewma(ewmaC, load, 28)
            out.add(DailyLoadPoint(cursor, load, ewmaA, ewmaC))
            cursor += dayMs
        }
        return out
    }

    private fun dayKey(ts: Long): Long {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        cal.timeInMillis = ts
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }
}
