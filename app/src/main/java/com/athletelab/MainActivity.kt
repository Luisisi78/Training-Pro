package com.athletelab

import android.content.Context
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.athletelab.analytics.TrainingAnalytics
import com.athletelab.data.*
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.*

private val Bg = Color(0xFF0B0F17)
private val CardBg = Color(0xFF131926)
private val CardHover = Color(0xFF192233)
private val Border = Color(0xFF1F2937)
private val Cyan = Color(0xFF06B6D4)
private val Emerald = Color(0xFF10B981)
private val Amber = Color(0xFFF59E0B)
private val Red = Color(0xFFEF4444)
private val Purple = Color(0xFFA78BFA)
private val White = Color(0xFFF1F5F9)
private val Muted = Color(0xFF94A3B8)

class MainActivity : ComponentActivity() {
    private lateinit var repository: ActivityRepository
    private lateinit var importer: ActivityImporter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().userAgentValue = packageName
        repository = ActivityRepository(AthleteDatabase.get(this).activityDao())
        importer = ActivityImporter(this)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Cyan, secondary = Emerald, background = Bg, surface = CardBg,
                onBackground = White, onSurface = White, error = Red
            )) {
                StrataRunApp(
                    repository = repository,
                    importer = importer,
                    onExportCsv = { exportCsv(it) },
                    onExportPdf = { exportPdf(it) }
                )
            }
        }
    }

    private fun exportCsv(uri: Uri) {
        lifecycleScope.launch {
            val dao = AthleteDatabase.get(this@MainActivity).activityDao()
            val all = dao.allActivities()
            contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { w ->
                w.appendLine("id,name,format,device,start_epoch_ms,duration_sec,distance_m,avg_hr,min_hr,max_hr,avg_cadence,elevation_gain_m,points,warnings")
                all.forEach { a ->
                    val values = listOf(a.id.toString(), a.sourceName, a.format, a.sourceDevice.orEmpty(),
                        a.startEpochMs?.toString().orEmpty(), a.durationSec?.toString().orEmpty(),
                        a.distanceM?.toString().orEmpty(), a.avgHr?.toString().orEmpty(),
                        a.minHr?.toString().orEmpty(), a.maxHr?.toString().orEmpty(),
                        a.avgCadence?.toString().orEmpty(), a.elevationGainM?.toString().orEmpty(),
                        a.pointCount.toString(), a.warnings)
                    w.appendLine(values.joinToString(",") { "\"${it.replace("\"", "\"\"")}\"" })
                }
            }
        }
    }

    private fun exportPdf(uri: Uri) {
        lifecycleScope.launch {
            val all = AthleteDatabase.get(this@MainActivity).activityDao().allActivities()
            val pdf = PdfDocument()
            val paint = Paint().apply { textSize = 11f; isAntiAlias = true }
            val title = Paint().apply { textSize = 19f; isFakeBoldText = true; isAntiAlias = true }
            var pageNo = 1
            var page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNo).create())
            var y = 48f
            page.canvas.drawText("STRATARUN LAB · REPORTE DE ENTRENAMIENTO", 34f, y, title); y += 26f
            page.canvas.drawText("Generado localmente · ${all.size} actividades", 34f, y, paint); y += 26f
            all.forEach { a ->
                if (y > 790f) {
                    pdf.finishPage(page); pageNo++
                    page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNo).create()); y = 48f
                }
                val date = a.startEpochMs?.let { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(it)) } ?: "Fecha desconocida"
                val line = "${a.sourceName.take(32)} | $date | ${a.distanceM?.let { "%.2f km".format(Locale.US, it / 1000) } ?: "dist. —"} | ${a.avgHr?.toInt()?.let { "$it bpm" } ?: "FC —"}"
                page.canvas.drawText(line.take(95), 34f, y, paint); y += 17f
                if (a.warnings.isNotBlank()) { page.canvas.drawText("Calidad: ${a.warnings.take(95)}", 44f, y, paint); y += 15f }
            }
            pdf.finishPage(page)
            contentResolver.openOutputStream(uri)?.use { pdf.writeTo(it) }
            pdf.close()
        }
    }
}

@Composable
private fun StrataRunApp(
    repository: ActivityRepository,
    importer: ActivityImporter,
    onExportCsv: (Uri) -> Unit,
    onExportPdf: (Uri) -> Unit
) {
    val activities by repository.activities.collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) }
    var selectedId by remember { mutableStateOf<Long?>(null) }
    var notice by remember { mutableStateOf("Almacenamiento local · listo para importar") }
    var busy by remember { mutableStateOf(false) }
    var manualDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var maxHr by remember { mutableIntStateOf(context.getSharedPreferences("profile", Context.MODE_PRIVATE).getInt("maxHr", 202)) }
    var restHr by remember { mutableIntStateOf(context.getSharedPreferences("profile", Context.MODE_PRIVATE).getInt("restHr", 48)) }

    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            runCatching { importer.import(uri) }
                .onSuccess { parsed ->
                    runCatching { repository.save(parsed) }
                        .onSuccess { notice = "Importada: ${parsed.summary.pointCount} muestras · ${parsed.format}. ${parsed.summary.warnings.joinToString(" ")}" }
                        .onFailure { notice = it.message ?: "No se pudo guardar." }
                }
                .onFailure { notice = it.message ?: "Error de importación." }
            busy = false
        }
    }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { if (it != null) onExportCsv(it) }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { if (it != null) onExportPdf(it) }

    if (manualDialog) ManualWorkoutDialog(
        onDismiss = { manualDialog = false },
        onSave = { name, km, minutes, hr, rpe ->
            scope.launch {
                runCatching { repository.saveManual(name, km, minutes, hr, rpe) }
                    .onSuccess { notice = "Entrenamiento manual guardado." }
                    .onFailure { notice = it.message ?: "No se pudo guardar." }
                manualDialog = false
            }
        }
    )

    Scaffold(
        containerColor = Bg,
        bottomBar = {
            NavigationBar(containerColor = CardBg, contentColor = White) {
                NavigationBarItem(tab == 0, { tab = 0; selectedId = null }, icon = { Icon(Icons.Default.DirectionsRun, null) }, label = { Text("Resumen") })
                NavigationBarItem(tab == 1, { tab = 1; selectedId = null }, icon = { Icon(Icons.Default.UploadFile, null) }, label = { Text("Registro") })
                NavigationBarItem(tab == 2, { tab = 2 }, icon = { Icon(Icons.Default.Map, null) }, label = { Text("Sesión") })
                NavigationBarItem(tab == 3, { tab = 3; selectedId = null }, icon = { Icon(Icons.Default.Analytics, null) }, label = { Text("Ciencia") })
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Header(tab)
            when (tab) {
                0 -> DashboardScreen(
                    activities = activities, notice = notice, busy = busy, maxHr = maxHr, restHr = restHr,
                    onImport = { openFile.launch(arrayOf("*/*")) },
                    onOpen = { selectedId = it; tab = 2 },
                    onDelete = { id, group -> scope.launch { repository.deleteActivity(id, group); if (selectedId == id) selectedId = null } },
                    onExportCsv = { csv.launch("stratarun-activities.csv") },
                    onExportPdf = { pdf.launch("stratarun-report.pdf") }
                )
                1 -> RegistryScreen(
                    activities = activities, notice = notice, busy = busy,
                    onImport = { openFile.launch(arrayOf("*/*")) },
                    onManual = { manualDialog = true },
                    onOpen = { selectedId = it; tab = 2 },
                    onDelete = { id, group -> scope.launch { repository.deleteActivity(id, group) } }
                )
                2 -> {
                    val id = selectedId
                    if (id == null) EmptyDetailScreen(activities) { selectedId = it }
                    else ActivityDetailScreen(
                        id = id, repository = repository, maxHr = maxHr,
                        onBack = { selectedId = null; tab = 1 },
                        onDelete = { deleteGroup ->
                            scope.launch { repository.deleteActivity(id, deleteGroup); selectedId = null; tab = 1 }
                        }
                    )
                }
                else -> ScienceScreen(
                    activities = activities, maxHr = maxHr, restHr = restHr,
                    onProfileChange = { maxValue, restValue ->
                        maxHr = maxValue; restHr = restValue
                        context.getSharedPreferences("profile", Context.MODE_PRIVATE).edit().putInt("maxHr", maxValue).putInt("restHr", restValue).apply()
                    }
                )
            }
        }
    }
}

@Composable private fun Header(tab: Int) {
    val titles = listOf("Resumen Científico", "Registro de Actividades", "Análisis de Sesión", "Fisiología & Zonas")
    val subtitles = listOf(
        "Carga, volumen, eficiencia aeróbica y estado de forma",
        "Importación FIT / GPX · historial local · gestión de sesiones",
        "Telemetría GPS · frecuencia cardíaca · altimetría · parciales",
        "Zonas cardíacas · rendimiento · modelos y parámetros"
    )
    Row(
        Modifier.fillMaxWidth().background(Bg).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("STRATARUN LAB", color = White, fontWeight = FontWeight.Black, style = MaterialTheme.typography.titleLarge)
            Text("${titles[tab]} · ${subtitles[tab]}", color = Muted, style = MaterialTheme.typography.labelSmall)
        }
        Box(Modifier.size(38.dp).background(Cyan.copy(alpha = .14f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.FitnessCenter, null, tint = Cyan)
        }
    }
    HorizontalDivider(color = Border)
}

@Composable private fun DashboardScreen(
    activities: List<ActivityEntity>, notice: String, busy: Boolean, maxHr: Int, restHr: Int,
    onImport: () -> Unit, onOpen: (Long) -> Unit, onDelete: (Long, Boolean) -> Unit,
    onExportCsv: () -> Unit, onExportPdf: () -> Unit
) {
    val sessions = canonicalActivities(activities)
    val now = System.currentTimeMillis()
    val weekStart = Calendar.getInstance().apply { set(Calendar.DAY_OF_WEEK, firstDayOfWeek); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
    val weekKm = sessions.filter { (it.startEpochMs ?: 0L) >= weekStart }.sumOf { (it.distanceM ?: 0.0) } / 1000.0
    val totalElev = sessions.sumOf { it.elevationGainM ?: 0.0 }
    val avgEf = activities.mapNotNull { a ->
        if (a.avgHr != null && a.avgHr > 0 && a.distanceM != null && a.durationSec != null && a.durationSec > 0)
            (a.distanceM / (a.durationSec / 60.0)) / a.avgHr else null
    }.takeIf { it.isNotEmpty() }?.average()
    val loads = dailyLoads(sessions, maxHr, restHr)
    val ctl = loads.lastOrNull()?.second?.let { it.first } 
    val atl = loads.lastOrNull()?.second?.let { it.second }
    val tsb = if (ctl != null && atl != null) ctl - atl else null
    val recent = sessions.take(5)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Telemetría y biomecánica", color = White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Tus datos reales, sin métricas inventadas ni servicios obligatorios.", color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    KpiCard("VOLUMEN SEMANAL", "%.1f km".format(Locale.US, weekKm), Cyan, Modifier.weight(1f))
                    KpiCard("CTL · 42 DÍAS", ctl?.let { "%.1f".format(Locale.US, it) } ?: "—", Cyan, Modifier.weight(1f), "TRIMP provisional")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    KpiCard("ATL · 7 DÍAS", atl?.let { "%.1f".format(Locale.US, it) } ?: "—", Amber, Modifier.weight(1f), "TRIMP provisional")
                    KpiCard("TSB · FORMA", tsb?.let { "%+.1f".format(Locale.US, it) } ?: "—", Emerald, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    KpiCard("DESNIVEL +", if (activities.any { it.elevationGainM != null }) "%.0f m".format(Locale.US, totalElev) else "—", Purple, Modifier.weight(1f))
                    KpiCard("EF · m/min/lpm", avgEf?.let { "%.2f".format(Locale.US, it) } ?: "—", Cyan, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    KpiCard("SESIONES", sessions.size.toString(), Emerald, Modifier.weight(1f))
                    val acwr = if (ctl != null && ctl > 0 && atl != null) atl / ctl else null
                    KpiCard("ACWR · DESCRIPTIVO", acwr?.let { "%.2f".format(Locale.US, it) } ?: "—", Amber, Modifier.weight(1f), "No predice lesiones")
                }
            }
        }
        item {
            val lineData = loads.takeLast(14)
            PanelCard {
                SectionTitle("Performance Management Chart", "CTL vs ATL · calculado con TRIMP estimado")
                MultiLineChart(
                    lines = listOf(
                        ChartLine("CTL", lineData.map { it.second.first.toFloat() }, Cyan),
                        ChartLine("ATL", lineData.map { it.second.second.toFloat() }, Amber)
                    ),
                    modifier = Modifier.fillMaxWidth().height(190.dp)
                )
                Text("TRIMP se estima con FC media, duración y FC máxima/reposo configuradas como valores provisionales. No es una medición directa de fatiga.", color = Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
        item {
            PanelCard {
                SectionTitle("Volumen por sesión", "Distancia de las últimas 12 actividades únicas")
                val distanceTrend = sessions.take(12).reversed().mapNotNull { it.distanceM?.div(1000.0)?.toFloat() }
                if (distanceTrend.size >= 2) SingleMetricChart(distanceTrend, Cyan, "km", Modifier.fillMaxWidth().height(150.dp))
                else EmptyState("Se necesitan al menos dos actividades con distancia.")
            }
        }
        item {
            PanelCard {
                SectionTitle("Repositorio", "${sessions.size} sesiones · ${activities.size} archivos/fuentes almacenados")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onImport, enabled = !busy, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Bg)) {
                        if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Bg) else Icon(Icons.Default.Add, null)
                        Spacer(Modifier.width(6.dp)); Text(if (busy) "Importando" else "Importar FIT / GPX")
                    }
                    OutlinedButton(onClick = onExportCsv, modifier = Modifier.weight(1f)) { Icon(Icons.Default.FileDownload, null); Text("CSV") }
                }
                OutlinedButton(onClick = onExportPdf, modifier = Modifier.fillMaxWidth()) { Text("Generar reporte PDF") }
                Text(notice, color = Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        item { SectionTitle("Actividades recientes", "Abre una sesión para ver mapa, curvas y parciales") }
        if (recent.isEmpty()) item { EmptyState("Todavía no hay entrenamientos. Importa un FIT o GPX para comenzar.") }
        items(recent, key = { it.id }) { activity ->
            ActivityRow(activity, onOpen, onDelete)
        }
    }
}

@Composable private fun RegistryScreen(
    activities: List<ActivityEntity>, notice: String, busy: Boolean,
    onImport: () -> Unit, onManual: () -> Unit, onOpen: (Long) -> Unit, onDelete: (Long, Boolean) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = activities.filter { it.sourceName.contains(query, true) || it.format.contains(query, true) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
        item {
            PanelCard {
                SectionTitle("Importación de datos", "FIT / GPX · XOSS · Huawei · Strava")
                Text("Los archivos originales se procesan localmente. Los campos ausentes permanecen vacíos y se señalan los problemas de calidad.", color = Muted, style = MaterialTheme.typography.bodySmall)
                Button(onClick = onImport, enabled = !busy, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Bg)) {
                    if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Bg) else Icon(Icons.Default.UploadFile, null)
                    Spacer(Modifier.width(8.dp)); Text(if (busy) "Procesando archivo…" else "Seleccionar archivo FIT / GPX")
                }
                OutlinedButton(onClick = onManual, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Add, null); Text("Registro manual") }
                Text(notice, color = Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        item {
            OutlinedTextField(
                value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
                label = { Text("Buscar actividad") }, singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Cyan, unfocusedBorderColor = Border)
            )
        }
        item { SectionTitle("Actividades (${filtered.size})", "Toca una actividad para abrir su expediente") }
        if (filtered.isEmpty()) item { EmptyState("No hay actividades que coincidan con la búsqueda.") }
        items(filtered, key = { it.id }) { ActivityRow(it, onOpen, onDelete) }
    }
}

@Composable private fun ActivityRow(a: ActivityEntity, onOpen: (Long) -> Unit, onDelete: (Long, Boolean) -> Unit) {
    var confirm by remember(a.id) { mutableStateOf(false) }
    PanelCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clickable { onOpen(a.id) }, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(a.sourceName, color = White, fontWeight = FontWeight.Bold)
                Text("${a.format} · ${a.sourceDevice ?: "Dispositivo no identificado"}${if (a.sessionGroupId != null) " · SESIÓN VINCULADA" else ""}", color = Muted, style = MaterialTheme.typography.labelSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(a.distanceM?.let { "%.2f km".format(Locale.US, it / 1000) } ?: "Distancia —", color = White, style = MaterialTheme.typography.bodySmall)
                    Text(a.durationSec?.let { duration(it) } ?: "Tiempo —", color = White, style = MaterialTheme.typography.bodySmall)
                    Text(a.avgHr?.let { "${it.toInt()} bpm" } ?: "FC —", color = Emerald, style = MaterialTheme.typography.bodySmall)
                }
                a.startEpochMs?.let { Text(SimpleDateFormat("dd MMM yyyy · HH:mm", Locale.getDefault()).format(Date(it)), color = Muted, style = MaterialTheme.typography.labelSmall) }
                if (a.warnings.isNotBlank()) Text("⚠ ${a.warnings}", color = Amber, style = MaterialTheme.typography.labelSmall)
            }
            IconButton(onClick = { confirm = true }) { Icon(Icons.Default.DeleteOutline, "Eliminar actividad", tint = Red) }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Eliminar actividad") },
        text = { Text(if (a.sessionGroupId != null) "Esta actividad está vinculada a otra fuente. ¿Eliminar solo este archivo o toda la sesión sincronizada?" else "Se eliminará la actividad y todos sus puntos de telemetría. Esta acción no se puede deshacer.") },
        confirmButton = {
            if (a.sessionGroupId != null) {
                TextButton(onClick = { onDelete(a.id, false); confirm = false }) { Text("Solo esta fuente") }
                TextButton(onClick = { onDelete(a.id, true); confirm = false }, colors = ButtonDefaults.textButtonColors(contentColor = Red)) { Text("Toda la sesión") }
            } else TextButton(onClick = { onDelete(a.id, false); confirm = false }, colors = ButtonDefaults.textButtonColors(contentColor = Red)) { Text("Eliminar") }
        },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } }
    )
}

@Composable private fun ActivityDetailScreen(
    id: Long, repository: ActivityRepository, maxHr: Int, onBack: () -> Unit, onDelete: (Boolean) -> Unit
) {
    var sources by remember(id) { mutableStateOf(emptyList<Pair<ActivityEntity, List<TrackPointEntity>>>()) }
    var confirmDelete by remember(id) { mutableStateOf(false) }
    LaunchedEffect(id) { sources = repository.groupFor(id) }
    val primary = sources.maxByOrNull { (_, pts) ->
        (if (pts.any { it.latitude != null && it.longitude != null }) 3 else 0) +
        (if (pts.any { it.distanceM != null }) 2 else 0) +
        (if (pts.any { it.altitudeM != null }) 1 else 0) +
        (if (pts.any { it.heartRate in 30..240 }) 1 else 0) +
        (if (pts.any { it.cadence in 1..250 }) 1 else 0)
    }
    val points = primary?.second.orEmpty()
    val routePoints = sources.firstOrNull { src -> src.second.count { it.latitude != null && it.longitude != null } >= 2 }?.second.orEmpty()
    val elevationPoints = sources.firstOrNull { src -> src.second.count { it.altitudeM != null } >= 2 }?.second ?: points
    val cadencePoints = sources.firstOrNull { src -> src.second.count { it.cadence in 1..250 } >= 2 }?.second ?: points
    val pacePoints = sources.firstOrNull { src -> derivePace(src.second).size >= 2 }?.second ?: points
    val splitPoints = sources.firstOrNull { src -> computeSplits(src.second).isNotEmpty() }?.second ?: points
    val hrSourcePoints = sources.maxByOrNull { src -> src.second.count { it.heartRate in 30..240 } }?.second ?: points
    val validHr = hrSourcePoints.mapNotNull { it.heartRate?.takeIf { hr -> hr in 30..240 } }
    val gps = routePoints.filter { it.latitude != null && it.longitude != null }
    val elevation = elevationPoints.mapNotNull { it.altitudeM }
    val cadence = cadencePoints.mapNotNull { it.cadence?.takeIf { c -> c in 1..250 } }
    val paceSeries = derivePace(pacePoints)
    val splitRows = computeSplits(splitPoints)
    val durationSec = primary?.first?.durationSec
    val distanceKm = primary?.first?.distanceM?.div(1000.0)
    val avgPace = if (durationSec != null && distanceKm != null && distanceKm > 0) durationSec / distanceKm else null
    val avgElev = elevation.average().takeIf { elevation.isNotEmpty() }
    val zoneBins = hrZones(hrSourcePoints, maxHr)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("← Historial") }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.DeleteOutline, "Eliminar", tint = Red) }
            }
            Text("ANÁLISIS CIENTÍFICO DE SESIÓN", color = Cyan, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            Text(if (sources.size > 1) "${sources.size} fuentes sincronizadas" else primary?.first?.sourceName ?: "Entrenamiento", color = White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            primary?.first?.startEpochMs?.let { Text(SimpleDateFormat("EEEE dd MMM yyyy · HH:mm", Locale.getDefault()).format(Date(it)), color = Muted, style = MaterialTheme.typography.bodySmall) }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KpiCard("DISTANCIA", distanceKm?.let { "%.2f km".format(Locale.US, it) } ?: "—", Cyan, Modifier.weight(1f))
                    KpiCard("DURACIÓN", durationSec?.let { duration(it) } ?: "—", Emerald, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KpiCard("RITMO MEDIO", avgPace?.let { pace(it) } ?: "—", Cyan, Modifier.weight(1f))
                    KpiCard("FC MEDIA / MÁX", primary?.first?.let { a -> a.avgHr?.let { "%.0f / %s".format(Locale.US, it, a.maxHr?.toString() ?: "—") } } ?: "—", Red, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KpiCard("DESNIVEL +", primary?.first?.elevationGainM?.let { "%.0f m".format(Locale.US, it) } ?: "—", Purple, Modifier.weight(1f))
                    KpiCard("CADENCIA", primary?.first?.avgCadence?.let { "%.0f spm".format(Locale.US, it) } ?: "—", Amber, Modifier.weight(1f))
                }
            }
        }
        item {
            PanelCard {
                SectionTitle("Mapa GPS", "${gps.size} puntos · ${if (gps.size >= 2) "ruta disponible" else "sin coordenadas suficientes"}")
                if (gps.size >= 2) RouteMap(gps) else EmptyState("Este archivo no contiene coordenadas GPS utilizables.")
            }
        }
        item {
            PanelCard {
                SectionTitle("Frecuencia cardíaca", "${validHr.size} muestras válidas · fuentes originales superpuestas cuando están vinculadas")
                if (sources.any { src -> src.second.count { it.heartRate in 30..240 } >= 2 }) {
                    val timed = sources.map { src -> src.second.mapNotNull { p -> if (p.timestamp != null && p.heartRate in 30..240) p.timestamp to p.heartRate!!.toFloat() else null }.sortedBy { it.first } }
                    val origin = timed.flatten().minOfOrNull { it.first } ?: 0L
                    MultiLineChart(
                        lines = sources.mapIndexedNotNull { index, src ->
                            val samples = timed[index]
                            if (samples.size < 2) null else ChartLine(
                                src.first.format, samples.map { it.second }, listOf(Red, Cyan, Amber, Purple)[index % 4],
                                samples.map { (it.first - origin) / 1000f }
                            )
                        },
                        modifier = Modifier.fillMaxWidth().height(190.dp),
                        valueUnit = "bpm"
                    )
                } else EmptyState("No hay suficientes muestras de frecuencia cardíaca.")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Media ${hrSourcePoints.mapNotNull { it.heartRate?.takeIf { v -> v in 30..240 } }.average().takeIf { it.isFinite() }?.let { "%.0f".format(Locale.US, it) } ?: "—"} bpm", color = White, style = MaterialTheme.typography.bodySmall)
                    Text("Mín ${validHr.minOrNull() ?: "—"}", color = Muted, style = MaterialTheme.typography.bodySmall)
                    Text("Máx ${validHr.maxOrNull() ?: "—"}", color = Muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item {
            PanelCard {
                SectionTitle("Perfil de altitud", if (elevation.isNotEmpty()) "Altitud media ${"%.0f m".format(Locale.US, avgElev)} · ganancia positiva filtrada" else "Sin datos de elevación")
                if (elevation.size >= 2) SingleMetricChart(elevation.map { it.toFloat() }, Purple, "m", Modifier.fillMaxWidth().height(170.dp))
                else EmptyState("No se registró altitud suficiente.")
            }
        }
        item {
            PanelCard {
                SectionTitle("Ritmo / velocidad", "Ritmo derivado de velocidad o distancia y timestamps válidos")
                if (paceSeries.size >= 2) {
                    SingleMetricChart(paceSeries, Emerald, "min/km", Modifier.fillMaxWidth().height(170.dp), invert = true)
                    val speedSeries = paceSeries.map { if (it > 0f) 3600f / it else 0f }
                    SingleMetricChart(speedSeries, Cyan, "km/h", Modifier.fillMaxWidth().height(150.dp))
                } else EmptyState("No hay velocidad o timestamps suficientes para calcular el ritmo.")
            }
        }
        item {
            PanelCard {
                SectionTitle("Cadencia", "${cadence.size} muestras válidas")
                if (cadence.size >= 2) SingleMetricChart(cadence.map { it.toFloat() }, Amber, "spm", Modifier.fillMaxWidth().height(150.dp))
                else EmptyState("No hay cadencia registrada en esta fuente.")
            }
        }
        item {
            PanelCard {
                SectionTitle("Zonas de frecuencia cardíaca", "Porcentaje de FC máxima configurada: $maxHr bpm")
                if (zoneBins.values.sum() > 0) ZoneBars(zoneBins) else EmptyState("No hay timestamps y FC suficientes para distribuir zonas.")
                Text("Zonas relativas a FC máxima. Ajusta tu perfil en Fisiología; no equivalen a umbrales de lactato medidos.", color = Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
        item {
            PanelCard {
                SectionTitle("Parciales por kilómetro", "Derivados de distancia acumulada o GPS")
                if (splitRows.isEmpty()) EmptyState("No se pueden reconstruir parciales con los datos disponibles.")
                else splitRows.forEachIndexed { i, split ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Km ${i + 1}", color = White, fontWeight = FontWeight.SemiBold)
                        Text(pace(split.second), color = Cyan)
                        Text(split.third?.let { "${it.toInt()} bpm" } ?: "FC —", color = Muted)
                    }
                    HorizontalDivider(color = Border)
                }
            }
        }
        item {
            PanelCard {
                SectionTitle("Calidad y procedencia", "No se fabrican campos ausentes")
                sources.forEach { src ->
                    Text("${src.first.format} · ${src.first.sourceName} · ${src.second.size} registros", color = White, style = MaterialTheme.typography.bodySmall)
                    if (src.first.warnings.isNotBlank()) Text("⚠ ${src.first.warnings}", color = Amber, style = MaterialTheme.typography.bodySmall)
                }
                Text("Las fuentes vinculadas se conservan separadas. No se promedian automáticamente sensores distintos.", color = Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
    if (confirmDelete) {
        val grouped = primary?.first?.sessionGroupId != null
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Eliminar entrenamiento") },
            text = { Text(if (grouped) "¿Eliminar solamente esta fuente o toda la sesión sincronizada?" else "Se eliminará la actividad y todos sus registros de telemetría. No se puede deshacer.") },
            confirmButton = {
                if (grouped) {
                    TextButton(onClick = { onDelete(false); confirmDelete = false }) { Text("Solo esta fuente") }
                    TextButton(onClick = { onDelete(true); confirmDelete = false }, colors = ButtonDefaults.textButtonColors(contentColor = Red)) { Text("Toda la sesión") }
                } else TextButton(onClick = { onDelete(false); confirmDelete = false }, colors = ButtonDefaults.textButtonColors(contentColor = Red)) { Text("Eliminar") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } }
        )
    }
}

@Composable private fun EmptyDetailScreen(activities: List<ActivityEntity>, onChoose: (Long) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { EmptyState("Selecciona una actividad desde Registro para abrir su mapa, altimetría y telemetría.") }
        items(activities.take(10), key = { it.id }) { a ->
            TextButton(onClick = { onChoose(a.id) }) { Text("${a.sourceName} · ${a.distanceM?.let { "%.2f km".format(Locale.US, it / 1000) } ?: "sin distancia"}") }
        }
    }
}

@Composable private fun RouteMap(points: List<TrackPointEntity>) {
    val context = LocalContext.current
    val valid = points.mapNotNull { p ->
        if (p.latitude != null && p.longitude != null && p.latitude in -90.0..90.0 && p.longitude in -180.0..180.0) GeoPoint(p.latitude, p.longitude) else null
    }
    AndroidView(
        modifier = Modifier.fillMaxWidth().height(300.dp),
        factory = { ctx ->
            MapView(ctx).apply {
                setTileSource(TileSourceFactory.MAPNIK)
                setMultiTouchControls(true)
                controller.setZoom(15.0)
                if (valid.isNotEmpty()) controller.setCenter(valid.first())
            }
        },
        update = { map ->
            map.overlays.clear()
            if (valid.size >= 2) {
                val line = Polyline(map).apply {
                    setPoints(valid)
                    outlinePaint.color = android.graphics.Color.rgb(6, 182, 212)
                    outlinePaint.strokeWidth = 7f
                }
                map.overlays.add(line)
                map.overlays.add(Marker(map).apply { position = valid.first(); title = "Inicio"; setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM) })
                map.overlays.add(Marker(map).apply { position = valid.last(); title = "Fin"; setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM) })
                map.controller.setCenter(valid[valid.size / 2])
                map.zoomToBoundingBox(org.osmdroid.util.BoundingBox(
                    valid.maxOf { it.latitude }, valid.maxOf { it.longitude },
                    valid.minOf { it.latitude }, valid.minOf { it.longitude }
                ), true)
            }
            map.invalidate()
        }
    )
}

@Composable private fun ScienceScreen(
    activities: List<ActivityEntity>, maxHr: Int, restHr: Int,
    onProfileChange: (Int, Int) -> Unit
) {
    var maxText by remember(maxHr) { mutableStateOf(maxHr.toString()) }
    var restText by remember(restHr) { mutableStateOf(restHr.toString()) }
    val sessions = canonicalActivities(activities)
    val hrs = sessions.mapNotNull { it.avgHr }
    val totalKm = sessions.sumOf { it.distanceM ?: 0.0 } / 1000.0
    val maxObserved = activities.mapNotNull { it.maxHr }.maxOrNull()
    val vdotNote = "VDOT requiere una marca válida de carrera; VO₂max clínico requiere medición de gases."
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            PanelCard {
                SectionTitle("Perfil fisiológico", "Parámetros personales para cálculos de FC")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(maxText, { maxText = it }, modifier = Modifier.weight(1f), label = { Text("FC máxima") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(restText, { restText = it }, modifier = Modifier.weight(1f), label = { Text("FC reposo") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
                Button(onClick = {
                    val max = maxText.toIntOrNull(); val rest = restText.toIntOrNull()
                    if (max != null && rest != null && max in 120..240 && rest in 30 until max) onProfileChange(max, rest)
                }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Bg)) { Text("Guardar parámetros") }
                Text("Máxima observada en archivos: ${maxObserved ?: "—"} bpm. No se adopta automáticamente como FC máxima fisiológica.", color = Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KpiCard("SESIONES", sessions.size.toString(), Cyan, Modifier.weight(1f))
                KpiCard("VOLUMEN TOTAL", "%.1f km".format(Locale.US, totalKm), Emerald, Modifier.weight(1f))
            }
        }
        item {
            PanelCard {
                SectionTitle("Zonas cardíacas · Karvonen", "Basadas en FC de reserva")
                val reserve = maxHr - restHr
                val zones = listOf(.50 to .60, .60 to .70, .70 to .80, .80 to .90, .90 to 1.0)
                zones.forEachIndexed { i, z ->
                    val lo = restHr + reserve * z.first
                    val hi = restHr + reserve * z.second
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Z${i + 1}", color = listOf(Emerald, Cyan, Amber, Red, Purple)[i], fontWeight = FontWeight.Bold)
                        Text("${lo.roundToInt()}–${hi.roundToInt()} bpm", color = White)
                    }
                }
            }
        }
        item {
            PanelCard {
                SectionTitle("Evolución de FC media", "Cada punto representa una actividad importada")
                val values = sessions.reversed().mapNotNull { it.avgHr?.toFloat() }
                if (values.size >= 2) SingleMetricChart(values, Red, "bpm", Modifier.fillMaxWidth().height(170.dp))
                else EmptyState("Se necesitan al menos dos actividades con FC.")
            }
        }
        item {
            PanelCard {
                SectionTitle("Modelos científicos", "Qué se puede calcular con los datos disponibles")
                Text(
                    "• Ritmo: duración / distancia validada.\n" +
                    "• sRPE: duración × RPE, cuando se registra.\n" +
                    "• TRIMP: aproximación con FC media, máxima y reposo.\n" +
                    "• CTL / ATL / TSB: suavizado de carga diaria estimada.\n" +
                    "• VDOT: índice de rendimiento a partir de una carrera válida.\n" +
                    "• Riegel: proyección desde una marca competitiva.\n" +
                    "• HRV: requiere intervalos RR/IBI; no se deduce de FC media.\n" +
                    "• VO₂max: estimación de campo con incertidumbre; no es medición de laboratorio.",
                    color = White, style = MaterialTheme.typography.bodySmall
                )
                Text(vdotNote, color = Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable private fun ManualWorkoutDialog(
    onDismiss: () -> Unit,
    onSave: (String, Double?, Double?, Int?, Int?) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var km by remember { mutableStateOf("") }
    var minutes by remember { mutableStateOf("") }
    var hr by remember { mutableStateOf("") }
    var rpe by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Registrar entrenamiento") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Nombre / tipo") }, singleLine = true)
                OutlinedTextField(km, { km = it }, label = { Text("Distancia (km)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(minutes, { minutes = it }, label = { Text("Duración (min)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(hr, { hr = it }, label = { Text("FC media (opcional)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(rpe, { rpe = it }, label = { Text("RPE 0–10 (opcional)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name, km.toDoubleOrNull(), minutes.toDoubleOrNull(), hr.toIntOrNull(), rpe.toIntOrNull()) }) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

private data class ChartLine(val label: String, val values: List<Float>, val color: Color, val xValues: List<Float>? = null)

@Composable private fun MultiLineChart(lines: List<ChartLine>, modifier: Modifier = Modifier, valueUnit: String = "") {
    val all = lines.flatMap { it.values }.filter { it.isFinite() }
    if (all.isEmpty()) { EmptyState("Sin datos suficientes para graficar."); return }
    val minV = all.minOrNull() ?: 0f
    val maxV = all.maxOrNull()?.let { if (it == minV) it + 1f else it } ?: 1f
    val useTimeAxis = lines.all { it.xValues != null && it.xValues.size == it.values.size }
    val minX = if (useTimeAxis) lines.flatMap { it.xValues.orEmpty() }.minOrNull() ?: 0f else 0f
    val maxX = if (useTimeAxis) (lines.flatMap { it.xValues.orEmpty() }.maxOrNull() ?: 1f).let { if (it == minX) minX + 1f else it } else 1f
    var selectedFraction by remember(lines) { mutableStateOf<Float?>(null) }
    Column(modifier) {
        selectedFraction?.let { fraction ->
            val rows = lines.mapNotNull { line ->
                if (line.values.isEmpty()) null else {
                    val idx = if (useTimeAxis) {
                        val targetX = minX + (maxX - minX) * fraction
                        line.xValues!!.indices.minByOrNull { abs(line.xValues[it] - targetX) } ?: 0
                    } else (fraction * (line.values.size - 1)).roundToInt().coerceIn(line.values.indices)
                    "${line.label}: ${"%.1f".format(Locale.US, line.values[idx])}${if (valueUnit.isNotBlank()) " $valueUnit" else ""}"
                }
            }
            Text(rows.joinToString("   ·   "), color = White, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
            if (useTimeAxis) Text("Tiempo: ${"%.0f".format(Locale.US, minX + (maxX - minX) * fraction)} s", color = Muted, style = MaterialTheme.typography.labelSmall)
        } ?: Text("Toca o desliza sobre la gráfica para consultar cada muestra", color = Muted, style = MaterialTheme.typography.labelSmall)
        Canvas(Modifier.fillMaxWidth().weight(1f)
            .pointerInput(lines) { detectTapGestures { selectedFraction = (it.x / size.width).coerceIn(0f, 1f) } }
            .pointerInput(lines) { detectDragGestures(onDragStart = { selectedFraction = (it.x / size.width).coerceIn(0f, 1f) }) { change, _ -> selectedFraction = (change.position.x / size.width).coerceIn(0f, 1f); change.consume() } }
        ) {
            repeat(4) { i -> drawLine(Border, Offset(0f, size.height * i / 3f), Offset(size.width, size.height * i / 3f), 1f) }
            lines.forEach { line ->
                if (line.values.size >= 2) {
                    val path = Path()
                    line.values.forEachIndexed { index, v ->
                        val x = if (useTimeAxis) size.width * ((line.xValues!![index] - minX) / (maxX - minX)) else size.width * index / (line.values.size - 1)
                        val y = size.height - ((v - minV) / (maxV - minV)) * size.height
                        if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, line.color, style = Stroke(width = 3f))
                }
            }
            selectedFraction?.let { fraction ->
                val x = size.width * fraction
                drawLine(Cyan, Offset(x, 0f), Offset(x, size.height), 2f)
                lines.forEach { line -> if (line.values.isNotEmpty()) {
                    val idx = if (useTimeAxis) {
                        val targetX = minX + (maxX - minX) * fraction
                        line.xValues!!.indices.minByOrNull { abs(line.xValues[it] - targetX) } ?: 0
                    } else (fraction * (line.values.size - 1)).roundToInt().coerceIn(line.values.indices)
                    val xPoint = if (useTimeAxis) size.width * ((line.xValues!![idx] - minX) / (maxX - minX)) else size.width * idx / (line.values.size - 1).coerceAtLeast(1)
                    val y = size.height - ((line.values[idx] - minV) / (maxV - minV)) * size.height
                    drawCircle(line.color, 7f, Offset(xPoint, y)); drawCircle(White, 3f, Offset(xPoint, y))
                } }
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            lines.forEach { line -> Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(line.color, RoundedCornerShape(50)))
                Spacer(Modifier.width(5.dp)); Text(line.label, color = Muted, style = MaterialTheme.typography.labelSmall)
            } }
        }
    }
}

@Composable private fun SingleMetricChart(
    values: List<Float>, color: Color, unit: String, modifier: Modifier = Modifier, invert: Boolean = false
) {
    if (values.size < 2) { EmptyState("Datos insuficientes."); return }
    val minV = values.minOrNull() ?: 0f
    val maxV = values.maxOrNull()?.let { if (it == minV) it + 1f else it } ?: 1f
    var selectedIndex by remember(values) { mutableStateOf<Int?>(null) }
    fun valueLabel(v: Float): String = when (unit) {
        "min/km" -> pace(v.toDouble())
        "km/h" -> "${"%.2f".format(Locale.US, v)} km/h"
        "bpm" -> "${"%.0f".format(Locale.US, v)} bpm"
        "m" -> "${"%.1f".format(Locale.US, v)} m"
        "spm" -> "${"%.0f".format(Locale.US, v)} spm"
        else -> "${"%.2f".format(Locale.US, v)} $unit"
    }
    Column(modifier) {
        selectedIndex?.let { idx ->
            Text("Muestra ${idx + 1} / ${values.size}     ${valueLabel(values[idx])}", color = White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
        } ?: Text("Toca o desliza sobre la gráfica para consultar cada muestra", color = Muted, style = MaterialTheme.typography.labelSmall)
        Canvas(Modifier.fillMaxWidth().weight(1f)
            .pointerInput(values) { detectTapGestures { selectedIndex = ((it.x / size.width) * (values.size - 1)).roundToInt().coerceIn(values.indices) } }
            .pointerInput(values) { detectDragGestures(onDragStart = { selectedIndex = ((it.x / size.width) * (values.size - 1)).roundToInt().coerceIn(values.indices) }) { change, _ -> selectedIndex = ((change.position.x / size.width) * (values.size - 1)).roundToInt().coerceIn(values.indices); change.consume() } }
        ) {
            repeat(4) { i -> drawLine(Border, Offset(0f, size.height * i / 3f), Offset(size.width, size.height * i / 3f), 1f) }
            val path = Path()
            values.forEachIndexed { i, value ->
                val x = size.width * i / (values.size - 1)
                var fraction = (value - minV) / (maxV - minV)
                if (invert) fraction = 1f - fraction
                val y = size.height - fraction * size.height
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color, style = Stroke(width = 3f))
            selectedIndex?.let { idx ->
                val x = size.width * idx / (values.size - 1)
                var fraction = (values[idx] - minV) / (maxV - minV)
                if (invert) fraction = 1f - fraction
                val y = size.height - fraction * size.height
                drawLine(Cyan, Offset(x, 0f), Offset(x, size.height), 2f)
                drawCircle(color, 8f, Offset(x, y)); drawCircle(White, 3f, Offset(x, y))
            }
        }
        Text("$unit · mín ${"%.1f".format(Locale.US, minV)} · máx ${"%.1f".format(Locale.US, maxV)}", color = Muted, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable private fun ZoneBars(zones: Map<Int, Double>) {
    val colors = listOf(Emerald, Cyan, Amber, Red, Purple)
    val total = zones.values.sum().coerceAtLeast(1.0)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        (1..5).forEach { zone ->
            val sec = zones[zone] ?: 0.0
            val fraction = (sec / total).toFloat().coerceIn(0f, 1f)
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Z$zone", color = colors[zone - 1], fontWeight = FontWeight.Bold)
                    Text("${duration(sec)} · ${"%.0f".format(Locale.US, fraction * 100)}%", color = White, style = MaterialTheme.typography.bodySmall)
                }
                Box(Modifier.fillMaxWidth().height(7.dp).background(Border, RoundedCornerShape(10.dp))) {
                    Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(colors[zone - 1], RoundedCornerShape(10.dp)))
                }
            }
        }
    }
}

@Composable private fun KpiCard(label: String, value: String, accent: Color, modifier: Modifier = Modifier, foot: String? = null) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = CardBg), shape = RoundedCornerShape(13.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(label, color = Muted, style = MaterialTheme.typography.labelSmall)
            Text(value, color = accent, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
            if (foot != null) Text(foot, color = Muted, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable private fun PanelCard(content: @Composable ColumnScope.() -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = CardBg), shape = RoundedCornerShape(14.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Border)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp), content = content)
    }
}

@Composable private fun SectionTitle(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, color = White, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
        Text(subtitle, color = Muted, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable private fun EmptyState(text: String) {
    Box(Modifier.fillMaxWidth().background(Bg.copy(alpha = .55f), RoundedCornerShape(10.dp)).padding(14.dp), contentAlignment = Alignment.Center) {
        Text(text, color = Muted, style = MaterialTheme.typography.bodySmall)
    }
}

private fun canonicalActivities(activities: List<ActivityEntity>): List<ActivityEntity> {
    return activities.groupBy { it.sessionGroupId ?: "activity-${it.id}" }.values.map { group ->
        group.maxBy { a ->
            (if (a.distanceM != null) 3 else 0) +
            (if (a.durationSec != null) 2 else 0) +
            (if (a.avgHr != null) 1 else 0) +
            (if (a.elevationGainM != null) 1 else 0) +
            (if (a.avgCadence != null) 1 else 0) +
            (a.pointCount.coerceAtMost(10000) / 10000.0)
        }
    }.sortedByDescending { it.startEpochMs ?: it.importedAtEpochMs }
}

private fun dailyLoads(activities: List<ActivityEntity>, maxHr: Int, restHr: Int): List<Pair<Long, Pair<Double, Double>>> {
    val grouped = activities.groupBy { a ->
        val c = Calendar.getInstance().apply { timeInMillis = a.startEpochMs ?: a.importedAtEpochMs }
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        c.timeInMillis
    }.mapValues { (_, list) ->
        list.sumOf { a ->
            val durationMin = (a.durationSec ?: 0.0) / 60.0
            val hr = a.avgHr
            if (durationMin > 0 && hr != null && maxHr > restHr) {
                val hrr = ((hr - restHr) / (maxHr - restHr)).coerceIn(0.0, 1.0)
                durationMin * hrr * .64 * exp(1.92 * hrr)
            } else 0.0
        }
    }
    if (grouped.isEmpty() || activities.none { it.avgHr != null && it.durationSec != null && it.durationSec > 0 }) return emptyList()
    val start = grouped.keys.minOrNull()!!
    val end = grouped.keys.maxOrNull()!!
    val days = ((end - start) / 86_400_000L).toInt().coerceAtMost(365) + 1
    var ctl = 0.0; var atl = 0.0
    return (0 until days).map { index ->
        val day = start + index * 86_400_000L
        val load = grouped[day] ?: 0.0
        ctl += (load - ctl) / 42.0
        atl += (load - atl) / 7.0
        day to (ctl to atl)
    }
}

private fun hrZones(points: List<TrackPointEntity>, maxHr: Int): Map<Int, Double> {
    val bins = (1..5).associateWith { 0.0 }.toMutableMap()
    val valid = points.filter { it.timestamp != null && it.heartRate in 30..240 }.sortedBy { it.timestamp }
    valid.zipWithNext().forEach { (a, b) ->
        val dt = ((b.timestamp!! - a.timestamp!!) / 1000.0).coerceIn(0.0, 10.0)
        val pct = a.heartRate!!.toDouble() / maxHr.coerceAtLeast(1)
        val z = when { pct < .60 -> 1; pct < .70 -> 2; pct < .80 -> 3; pct < .90 -> 4; else -> 5 }
        bins[z] = (bins[z] ?: 0.0) + dt
    }
    return bins
}

private fun derivePace(points: List<TrackPointEntity>): List<Float> {
    val sorted = points.sortedBy { it.timestamp ?: Long.MIN_VALUE }
    val result = mutableListOf<Float>()
    sorted.zipWithNext().forEach { (a, b) ->
        val dt = if (a.timestamp != null && b.timestamp != null) (b.timestamp - a.timestamp) / 1000.0 else 0.0
        val dist = if (a.distanceM != null && b.distanceM != null && b.distanceM > a.distanceM) b.distanceM - a.distanceM
        else if (a.latitude != null && a.longitude != null && b.latitude != null && b.longitude != null) haversine(a.latitude, a.longitude, b.latitude, b.longitude) else 0.0
        if (dt in 0.5..30.0 && dist in 0.5..30.0) {
            val speed = dist / dt
            if (speed in 1.0..8.0) result += (1000.0 / speed / 60.0).toFloat()
        } else if (b.speedMps != null && b.speedMps in 1.0..8.0) result += (1000.0 / b.speedMps / 60.0).toFloat()
    }
    return result
}

private fun computeSplits(points: List<TrackPointEntity>): List<Triple<Int, Double, Double?>> {
    val sorted = points.sortedBy { it.timestamp ?: Long.MIN_VALUE }
    if (sorted.size < 2) return emptyList()
    var cumulative = 0.0
    var splitStartDist = 0.0
    var splitStartTime: Long? = sorted.first().timestamp
    var hrSum = 0.0; var hrN = 0
    var splitNo = 1
    val out = mutableListOf<Triple<Int, Double, Double?>>()
    var prev = sorted.first()
    sorted.drop(1).forEach { p ->
        val delta = if (prev.distanceM != null && p.distanceM != null && p.distanceM > prev.distanceM) p.distanceM - prev.distanceM
        else if (prev.latitude != null && prev.longitude != null && p.latitude != null && p.longitude != null) haversine(prev.latitude, prev.longitude, p.latitude, p.longitude) else 0.0
        cumulative += delta.coerceAtMost(100.0)
        p.heartRate?.takeIf { it in 30..240 }?.let { hrSum += it; hrN++ }
        val startTime = splitStartTime
        val dt = if (startTime != null && p.timestamp != null) (p.timestamp - startTime) / 1000.0 else 0.0
        if (cumulative - splitStartDist >= 1000.0 && dt > 0) {
            out += Triple(splitNo, dt * 1000.0 / (cumulative - splitStartDist), if (hrN > 0) hrSum / hrN else null)
            splitNo++; splitStartDist = cumulative; splitStartTime = p.timestamp; hrSum = 0.0; hrN = 0
        }
        prev = p
    }
    return out
}

private fun haversine(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6371000.0
    val p1 = Math.toRadians(lat1); val p2 = Math.toRadians(lat2)
    val dp = Math.toRadians(lat2 - lat1); val dl = Math.toRadians(lon2 - lon1)
    val a = sin(dp / 2).pow(2) + cos(p1) * cos(p2) * sin(dl / 2).pow(2)
    return 2 * r * asin(sqrt(a.coerceIn(0.0, 1.0)))
}

private fun duration(seconds: Double): String {
    val s = seconds.toLong().coerceAtLeast(0)
    return "%d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60)
}
private fun pace(secPerKm: Double): String {
    if (!secPerKm.isFinite() || secPerKm <= 0) return "—"
    val sec = secPerKm.roundToInt()
    return "%d:%02d /km".format(sec / 60, sec % 60)
}
