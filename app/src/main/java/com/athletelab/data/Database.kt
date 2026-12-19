package com.athletelab.data

import android.content.Context
import androidx.room.*
import com.athletelab.domain.ParsedActivity
import com.athletelab.domain.TrackPoint
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "activities", indices = [Index("startEpochMs")])
data class ActivityEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceName: String, val format: String, val sourceDevice: String?, val startEpochMs: Long?,
    val durationSec: Double?, val distanceM: Double?, val avgHr: Double?, val minHr: Int?, val maxHr: Int?,
    val avgCadence: Double?, val elevationGainM: Double?, val pointCount: Int, val warnings: String,
    val sessionGroupId: String? = null, val importedAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "trackpoints", primaryKeys = ["activityId", "sequence"], indices = [Index("timestamp")])
data class TrackPointEntity(
    val activityId: Long, val sequence: Int, val timestamp: Long?, val latitude: Double?, val longitude: Double?,
    val altitudeM: Double?, val heartRate: Int?, val cadence: Int?, val distanceM: Double?, val speedMps: Double?,
    val powerW: Int?, val temperatureC: Int?
)

@Dao interface ActivityDao {
    @Query("SELECT * FROM activities ORDER BY COALESCE(startEpochMs, importedAtEpochMs) DESC") fun observeActivities(): Flow<List<ActivityEntity>>
    @Query("SELECT * FROM activities ORDER BY COALESCE(startEpochMs, importedAtEpochMs) DESC") suspend fun allActivities(): List<ActivityEntity>
    @Query("SELECT * FROM trackpoints WHERE activityId=:id ORDER BY sequence") suspend fun points(id: Long): List<TrackPointEntity>
    @Insert suspend fun insertActivity(activity: ActivityEntity): Long
    @Insert suspend fun insertPoints(points: List<TrackPointEntity>)
    @Query("SELECT COUNT(*) FROM activities WHERE sourceName=:name AND startEpochMs IS :start AND pointCount=:count") suspend fun duplicateCount(name: String, start: Long?, count: Int): Int
    @Query("SELECT * FROM activities WHERE startEpochMs BETWEEN :fromMs AND :toMs") suspend fun around(fromMs: Long, toMs: Long): List<ActivityEntity>
    @Query("SELECT * FROM activities WHERE id=:id LIMIT 1") suspend fun byId(id: Long): ActivityEntity?
    @Query("SELECT * FROM activities WHERE sessionGroupId=:groupId ORDER BY id") suspend fun byGroup(groupId: String): List<ActivityEntity>
    @Query("UPDATE activities SET sessionGroupId=:groupId WHERE id=:id") suspend fun setGroup(id: Long, groupId: String)
    @Query("DELETE FROM trackpoints WHERE activityId=:id") suspend fun deletePoints(id: Long)
    @Query("DELETE FROM activities WHERE id=:id") suspend fun deleteActivity(id: Long)
}

@Database(entities = [ActivityEntity::class, TrackPointEntity::class], version = 1, exportSchema = true)
abstract class AthleteDatabase : RoomDatabase() {
    abstract fun activityDao(): ActivityDao
    companion object {
        @Volatile private var INSTANCE: AthleteDatabase? = null
        fun get(context: Context): AthleteDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(context.applicationContext, AthleteDatabase::class.java, "athletelab.db").build().also { INSTANCE = it }
        }
    }
}

class ActivityRepository(private val dao: ActivityDao) {
    val activities = dao.observeActivities()
    suspend fun saveManual(name: String, distanceKm: Double?, durationMinutes: Double?, avgHr: Int?, rpe: Int?): Long {
        val id = dao.insertActivity(ActivityEntity(sourceName=name.ifBlank { "Entrenamiento manual" }, format="MANUAL", sourceDevice="Registro manual", startEpochMs=System.currentTimeMillis(), durationSec=durationMinutes?.times(60.0), distanceM=distanceKm?.times(1000.0), avgHr=avgHr?.toDouble(), minHr=null, maxHr=null, avgCadence=null, elevationGainM=null, pointCount=0, warnings="Registro manual; no hay series temporales." + (rpe?.let { " RPE=$it; sRPE=${(durationMinutes ?: 0.0)*it}." } ?: "")))
        return id
    }
    suspend fun deleteActivity(id: Long, entireSessionGroup: Boolean = false) {
        val selected = dao.byId(id) ?: return
        val targets = if (entireSessionGroup && selected.sessionGroupId != null) dao.byGroup(selected.sessionGroupId).map { it.id } else listOf(id)
        targets.forEach { target ->
            dao.deletePoints(target)
            dao.deleteActivity(target)
        }
    }

    suspend fun groupFor(id: Long): List<Pair<ActivityEntity,List<TrackPointEntity>>> {
        val selected=dao.byId(id) ?: return emptyList()
        val sources=selected.sessionGroupId?.let { dao.byGroup(it) } ?: listOf(selected)
        return sources.map { it to dao.points(it.id) }
    }
    private suspend fun startPointsMatch(existing: List<TrackPointEntity>, incoming: List<com.athletelab.domain.TrackPoint>): Boolean {
        val a=existing.firstOrNull { it.latitude!=null && it.longitude!=null } ?: return false
        val b=incoming.firstOrNull { it.latitude!=null && it.longitude!=null } ?: return false
        val lat1=Math.toRadians(a.latitude!!); val lat2=Math.toRadians(b.latitude!!); val dLat=lat2-lat1; val dLon=Math.toRadians(b.longitude!!-a.longitude!!)
        val h=kotlin.math.sin(dLat/2)*kotlin.math.sin(dLat/2)+kotlin.math.cos(lat1)*kotlin.math.cos(lat2)*kotlin.math.sin(dLon/2)*kotlin.math.sin(dLon/2)
        val meters=6371000.0*2*kotlin.math.asin(kotlin.math.sqrt(h.coerceIn(0.0,1.0)))
        return meters < 150.0
    }
    suspend fun save(parsed: ParsedActivity): Long {
        val s = parsed.summary
        require(dao.duplicateCount(s.sourceName, s.startEpochMs, s.pointCount) == 0) { "Esta actividad parece estar importada." }
        val nearby = s.startEpochMs?.let { dao.around(it-120_000L,it+120_000L) }.orEmpty()
        val matched = nearby.firstOrNull { candidate ->
            val d1=candidate.distanceM; val d2=s.distanceM
            d1 != null && d2 != null && maxOf(d1,d2)>0 && kotlin.math.abs(d1-d2)/maxOf(d1,d2) <= 0.03 &&
                startPointsMatch(dao.points(candidate.id), parsed.points)
        }
        val groupId = matched?.sessionGroupId ?: matched?.let { java.util.UUID.randomUUID().toString() }
        val id = dao.insertActivity(ActivityEntity(sourceName=s.sourceName, format=parsed.format, sourceDevice=s.sourceDevice,
            startEpochMs=s.startEpochMs, durationSec=s.durationSec, distanceM=s.distanceM, avgHr=s.avgHr,
            minHr=s.minHr, maxHr=s.maxHr, avgCadence=s.avgCadence, elevationGainM=s.elevationGainM,
            pointCount=s.pointCount, warnings=s.warnings.joinToString(" | "), sessionGroupId=groupId))
        if (matched != null && groupId != null && matched.sessionGroupId == null) dao.setGroup(matched.id, groupId)
        dao.insertPoints(parsed.points.mapIndexed { index, p -> TrackPointEntity(id,index,p.timestamp,p.latitude,p.longitude,p.altitudeM,p.heartRate,p.cadence,p.distanceM,p.speedMps,p.powerW,p.temperatureC) })
        return id
    }
}
