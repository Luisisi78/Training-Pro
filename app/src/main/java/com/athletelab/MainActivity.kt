package com.athletelab

import android.content.Intent
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.athletelab.analytics.TrainingAnalytics
import com.athletelab.data.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

private val Ink = Color(0xFF10151D)
private val Panel = Color(0xFF1B2430)
private val Mint = Color(0xFF77D7B0)
private val Muted = Color(0xFF9BA9B8)

class MainActivity : ComponentActivity() {
    private lateinit var repository: ActivityRepository
    private lateinit var importer: ActivityImporter
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = ActivityRepository(AthleteDatabase.get(this).activityDao())
        importer = ActivityImporter(this)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary=Mint, background=Ink, surface=Panel, onSurface=Color.White)) {
                AthleteLabApp(repository, importer, onExportCsv = { uri -> exportCsv(uri) }, onExportPdf = { uri -> exportPdf(uri) })
            }
        }
    }

    private fun exportCsv(uri: Uri) {
        lifecycleScope.launch {
            val all = AthleteDatabase.get(this@MainActivity).activityDao().allActivities()
            contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { w ->
                w.appendLine("name,format,device,start_epoch_ms,duration_sec,distance_m,avg_hr,min_hr,max_hr,avg_cadence,elevation_gain_m,points,warnings")
                all.forEach { a ->
                    val values=listOf(a.sourceName,a.format,a.sourceDevice.orEmpty(),a.startEpochMs?.toString().orEmpty(),a.durationSec?.toString().orEmpty(),a.distanceM?.toString().orEmpty(),a.avgHr?.toString().orEmpty(),a.minHr?.toString().orEmpty(),a.maxHr?.toString().orEmpty(),a.avgCadence?.toString().orEmpty(),a.elevationGainM?.toString().orEmpty(),a.pointCount.toString(),a.warnings)
                    w.appendLine(values.joinToString(",") { "\"${it.replace("\"","\"\"")}\"" })
                }
            }
        }
    }

    private fun exportPdf(uri: Uri) {
        lifecycleScope.launch {
            val all = AthleteDatabase.get(this@MainActivity).activityDao().allActivities()
            val pdf = PdfDocument()
            val paint = Paint().apply { textSize = 12f; isAntiAlias = true }
            val title = Paint().apply { textSize = 20f; isFakeBoldText = true; isAntiAlias = true }
            var pageNo = 1
            var page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNo).create())
            var y = 52f
            page.canvas.drawText("ATHLETELAB · REPORTE DE ENTRENAMIENTOS", 36f, y, title); y += 28f
            page.canvas.drawText("Generado localmente · ${all.size} actividades", 36f, y, paint); y += 28f
            all.forEach { a ->
                if (y > 790f) { pdf.finishPage(page); pageNo++; page=pdf.startPage(PdfDocument.PageInfo.Builder(595,842,pageNo).create()); y=48f }
                val date = a.startEpochMs?.let { java.text.SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.getDefault()).format(Date(it)) } ?: "Fecha desconocida"
                val line = "${a.sourceName.take(34)} | $date | ${a.distanceM?.let { "%.2f km".format(Locale.US,it/1000) } ?: "dist. —"} | ${a.avgHr?.toInt()?.let { "$it bpm" } ?: "FC —"}"
                page.canvas.drawText(line.take(92),36f,y,paint); y += 18f
                if (a.warnings.isNotBlank()) { page.canvas.drawText("Aviso: ${a.warnings.take(90)}",48f,y,paint); y+=16f }
            }
            pdf.finishPage(page)
            contentResolver.openOutputStream(uri)?.use { pdf.writeTo(it) }
            pdf.close()
        }
    }
}

@Composable
private fun AthleteLabApp(repository: ActivityRepository, importer: ActivityImporter, onExportCsv: (Uri)->Unit, onExportPdf: (Uri)->Unit) {
    val activities by repository.activities.collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("Importa FIT o GPX para comenzar tu historial.") }
    var importing by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var showManual by remember { mutableStateOf(false) }
    var selectedActivityId by remember { mutableStateOf<Long?>(null) }
    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                importing=true
                runCatching { importer.import(uri) }.onSuccess { parsed ->
                    runCatching { repository.save(parsed) }.onSuccess { message="Importado: ${parsed.summary.pointCount} registros · ${parsed.format}. ${parsed.summary.warnings.joinToString(" ")}" }
                        .onFailure { message=it.message ?: "No se pudo guardar la actividad." }
                }.onFailure { message=it.message ?: "Error al leer el archivo." }
                importing=false
            }
        }
    }
    val saveCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri -> if(uri!=null) onExportCsv(uri) }
    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri -> if(uri!=null) onExportPdf(uri) }

    if (showManual) ManualWorkoutDialog(onDismiss={showManual=false}, onSave={ name, km, minutes, hr, rpe ->
        scope.launch { runCatching { repository.saveManual(name,km,minutes,hr,rpe) }.onSuccess { message="Entrenamiento manual guardado." }.onFailure { message=it.message ?: "No se pudo guardar." }; showManual=false }
    })
    Scaffold(containerColor=Ink, bottomBar={
        NavigationBar(containerColor=Panel) {
            NavigationBarItem(selected=selectedTab==0,onClick={selectedTab=0},icon={Icon(Icons.Default.DirectionsRun,null)},label={Text("Inicio")})
            NavigationBarItem(selected=selectedTab==1,onClick={selectedTab=1},icon={Icon(Icons.Default.Analytics,null)},label={Text("Sesiones")})
            NavigationBarItem(selected=selectedTab==2,onClick={selectedTab=2},icon={Icon(Icons.Default.MonitorHeart,null)},label={Text("Ciencia")})
        }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal=18.dp)) {
            Row(Modifier.fillMaxWidth().padding(top=18.dp,bottom=14.dp),verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("ATHLETELAB", style=MaterialTheme.typography.headlineSmall, fontWeight=FontWeight.Black, color=Color.White)
                    Text("PERSONAL SPORTS SCIENCE", style=MaterialTheme.typography.labelSmall, color=Muted)
                }
                Icon(Icons.Default.FitnessCenter, contentDescription=null, tint=Mint, modifier=Modifier.size(30.dp))
            }
            when(selectedTab) {
                0 -> Dashboard(activities.size, activities.sumOf { (it.distanceM ?: 0.0) }/1000.0, activities.mapNotNull { it.avgHr }.average().takeIf { it.isFinite() }, message, importing, { openFile.launch(arrayOf("*/*")) }, { saveCsv.launch("athletelab-activities.csv") }, { savePdf.launch("athletelab-report.pdf") }, { showManual=true })
                1 -> if (selectedActivityId == null) ActivityList(activities) { selectedActivityId=it } else ActivityDetail(selectedActivityId!!, repository) { selectedActivityId=null }
                else -> ScienceScreen(activities)
            }
        }
    }
}

@Composable private fun Dashboard(count: Int, km: Double, avgHr: Double?, message: String, importing: Boolean, onImport:()->Unit, onExport:()->Unit, onPdf:()->Unit, onManual:()->Unit) {
    LazyColumn(verticalArrangement=Arrangement.spacedBy(12.dp), contentPadding=PaddingValues(bottom=18.dp)) {
        item {
            Text("Tu rendimiento, medido con rigor.", style=MaterialTheme.typography.titleLarge, color=Color.White, fontWeight=FontWeight.Bold)
            Text("Datos locales · Sin nube · Sin cuentas obligatorias", color=Muted, style=MaterialTheme.typography.bodySmall)
        }
        item {
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                MetricCard("ACTIVIDADES",count.toString(),Modifier.weight(1f))
                MetricCard("DISTANCIA",String.format(Locale.US,"%.1f km",km),Modifier.weight(1f))
                MetricCard("FC MEDIA",avgHr?.let { "${it.toInt()} bpm" } ?: "—",Modifier.weight(1f))
            }
        }
        item {
            Card(colors=CardDefaults.cardColors(containerColor=Panel), shape=RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    Text("CENTRO DE IMPORTACIÓN", color=Mint, style=MaterialTheme.typography.labelMedium, fontWeight=FontWeight.Bold)
                    Text("Añade entrenamientos exportados desde XOSS, Huawei, Strava u otras plataformas.", color=Color.White)
                    Button(onClick=onImport, enabled=!importing, modifier=Modifier.fillMaxWidth()) {
                        if(importing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth=2.dp) else Icon(Icons.Default.Add,null)
                        Spacer(Modifier.width(8.dp)); Text(if(importing) "Procesando archivo…" else "Importar FIT / GPX")
                    }
                    OutlinedButton(onClick=onExport, modifier=Modifier.fillMaxWidth()) { Icon(Icons.Default.FileDownload,null); Spacer(Modifier.width(8.dp)); Text("Exportar historial CSV") }
                    OutlinedButton(onClick=onPdf, modifier=Modifier.fillMaxWidth()) { Text("Generar reporte PDF") }
                    OutlinedButton(onClick=onManual, modifier=Modifier.fillMaxWidth()) { Text("Registrar entrenamiento manual") }
                    Text(message, color=Muted, style=MaterialTheme.typography.bodySmall)
                }
            }
        }
        item {
            Card(colors=CardDefaults.cardColors(containerColor=Panel), shape=RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    Text("CALIDAD CIENTÍFICA", color=Mint, fontWeight=FontWeight.Bold, style=MaterialTheme.typography.labelMedium)
                    Text("AthleteLab distingue mediciones, estimaciones y datos ausentes. No calcula HRV sin intervalos RR ni VO₂max clínico a partir de una carrera GPS.", color=Color.White, style=MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable private fun MetricCard(label:String,value:String,modifier:Modifier=Modifier) {
    Card(modifier=modifier,colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(14.dp)) {
        Column(Modifier.padding(11.dp)) { Text(label,color=Muted,style=MaterialTheme.typography.labelSmall); Text(value,color=Color.White,fontWeight=FontWeight.Bold,style=MaterialTheme.typography.titleMedium) }
    }
}

@Composable private fun ActivityList(activities: List<ActivityEntity>, onSelect:(Long)->Unit) {
    if(activities.isEmpty()) { Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) { Text("Todavía no hay entrenamientos importados.",color=Muted) }; return }
    LazyColumn(verticalArrangement=Arrangement.spacedBy(10.dp),contentPadding=PaddingValues(bottom=20.dp)) {
        item { Text("HISTORIAL DE ENTRENAMIENTOS",color=Mint,fontWeight=FontWeight.Bold,style=MaterialTheme.typography.labelMedium) }
        items(activities) { a ->
            Card(modifier=Modifier.clickable { onSelect(a.id) }, colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(16.dp)) {
                Column(Modifier.fillMaxWidth().padding(14.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                    Text(a.sourceName,color=Color.White,fontWeight=FontWeight.Bold)
                    Text("${a.format} · ${a.sourceDevice ?: "Dispositivo no identificado"}${if(a.sessionGroupId!=null) " · FUENTE SINCRONIZADA" else ""}",color=Muted,style=MaterialTheme.typography.labelSmall)
                    Row(horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                        Text(a.distanceM?.let { String.format(Locale.US,"%.2f km",it/1000) } ?: "Distancia —",color=Color.White)
                        Text(a.durationSec?.let { formatDuration(it) } ?: "Duración —",color=Color.White)
                        Text(a.avgHr?.let { "${it.toInt()} bpm" } ?: "FC —",color=Mint)
                    }
                    if(a.warnings.isNotBlank()) Text("Avisos: ${a.warnings}",color=Color(0xFFFFC66D),style=MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable private fun ActivityDetail(id: Long, repository: ActivityRepository, onBack:()->Unit) {
    var sources by remember(id) { mutableStateOf(emptyList<Pair<ActivityEntity,List<TrackPointEntity>>>()) }
    LaunchedEffect(id) { sources=repository.groupFor(id) }
    val totalPoints=sources.sumOf { it.second.size }
    val hrPoints=sources.sumOf { pair -> pair.second.count { it.heartRate in 30..240 } }
    LazyColumn(verticalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(bottom=20.dp)) {
        item { TextButton(onClick=onBack) { Text("← Volver al historial") }; Text("ANÁLISIS DE SESIÓN",color=Mint,fontWeight=FontWeight.Bold,style=MaterialTheme.typography.labelMedium) }
        item { Text(if(sources.size>1) "${sources.size} fuentes sincronizadas" else sources.firstOrNull()?.first?.sourceName ?: "Entrenamiento",color=Color.White,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold) }
        item { MetricCard("REGISTROS TOTALES",totalPoints.toString(),Modifier.fillMaxWidth()) }
        item { MetricCard("MUESTRAS DE FC",hrPoints.toString(),Modifier.fillMaxWidth()) }
        item {
            Card(colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text("FRECUENCIA CARDÍACA · FUENTES SUPERPUESTAS",color=Mint,fontWeight=FontWeight.Bold,style=MaterialTheme.typography.labelMedium)
                    HeartRateOverlay(sources)
                    sources.forEachIndexed { index, source ->
                        val colors=listOf(Mint,Color(0xFF62A6FF),Color(0xFFFFB45C),Color(0xFFCE8CFF))
                        val pts=source.second.count { it.heartRate in 30..240 }
                        Text("${source.first.format}: ${pts} muestras FC · media ${source.first.avgHr?.let { "%.1f bpm".format(Locale.US,it) } ?: "—"}",color=colors[index%colors.size],style=MaterialTheme.typography.bodySmall)
                    }
                    Text("Las series se conservan por separado. La gráfica usa sus timestamps originales; no interpola FC ausente ni promedia sensores.",color=Muted,style=MaterialTheme.typography.bodySmall)
                }
            }
        }
        items(sources) { source ->
            Card(colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Text(source.first.sourceName,color=Color.White,fontWeight=FontWeight.Bold)
                    Text("${source.first.format} · ${source.first.pointCount} registros · ${source.first.distanceM?.let { "%.3f km".format(Locale.US,it/1000) } ?: "distancia —"}",color=Muted,style=MaterialTheme.typography.bodySmall)
                    if(source.first.warnings.isNotBlank()) Text(source.first.warnings,color=Color(0xFFFFC66D),style=MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable private fun HeartRateOverlay(sources: List<Pair<ActivityEntity,List<TrackPointEntity>>>) {
    val series=sources.map { it.second.mapNotNull { p -> if(p.timestamp!=null && p.heartRate in 30..240) p.timestamp to p.heartRate!!.toFloat() else null }.sortedBy { it.first } }.filter { it.size>=2 }
    if(series.isEmpty()) { Text("No hay suficientes muestras de FC para graficar.",color=Muted); return }
    val minT=series.minOf { it.first().first }; val maxT=series.maxOf { it.last().first }.coerceAtLeast(minT+1)
    val minHr=(series.flatten().minOf { it.second }-5f).coerceAtLeast(40f); val maxHr=(series.flatten().maxOf { it.second }+5f).coerceAtMost(230f).coerceAtLeast(minHr+1f)
    val colors=listOf(Mint,Color(0xFF62A6FF),Color(0xFFFFB45C),Color(0xFFCE8CFF))
    Canvas(Modifier.fillMaxWidth().height(190.dp)) {
        repeat(4) { i -> val y=size.height*i/3f; drawLine(Color(0xFF34404D),androidx.compose.ui.geometry.Offset(0f,y),androidx.compose.ui.geometry.Offset(size.width,y),1f) }
        series.forEachIndexed { index, values ->
            val path=Path()
            values.forEachIndexed { i, pair ->
                val x=((pair.first-minT).toFloat()/(maxT-minT).toFloat())*size.width
                val y=size.height-((pair.second-minHr)/(maxHr-minHr))*size.height
                if(i==0) path.moveTo(x,y) else path.lineTo(x,y)
            }
            drawPath(path,colors[index%colors.size],style=Stroke(width=2.5f))
        }
    }
}

@Composable private fun ScienceScreen(activities: List<ActivityEntity>) {
    val total=activities.size
    val hr=activities.mapNotNull { it.avgHr }
    val distance=activities.mapNotNull { it.distanceM }.sum()/1000.0
    LazyColumn(verticalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(bottom=20.dp)) {
        item { Text("LABORATORIO DE RENDIMIENTO",color=Mint,fontWeight=FontWeight.Bold,style=MaterialTheme.typography.labelMedium); Text("Indicadores calculados con los datos que realmente existen.",color=Muted) }
        item { MetricCard("SESIONES IMPORTADAS",total.toString(),Modifier.fillMaxWidth()) }
        item { MetricCard("DISTANCIA ACUMULADA",String.format(Locale.US,"%.2f km",distance),Modifier.fillMaxWidth()) }
        item { MetricCard("FC MEDIA ENTRE SESIONES",hr.average().takeIf { it.isFinite() }?.let { "%.1f bpm".format(Locale.US,it) } ?: "No disponible",Modifier.fillMaxWidth()) }
        item {
            Card(colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text("MODELOS DISPONIBLES",color=Mint,fontWeight=FontWeight.Bold)
                    Text("• Ritmo medio: duración / distancia\n• sRPE: minutos × RPE\n• TRIMP: requiere FC reposo y máxima\n• CTL / ATL / TSB: requieren carga diaria\n• VDOT: índice de rendimiento a partir de una prueba\n• Riegel: proyección desde una competición válida\n• Zonas cardíacas: requieren FC máxima configurada",color=Color.White)
                    Text("VO₂max de laboratorio y HRV no se mostrarán como mediciones si no hay datos fisiológicos suficientes.",color=Muted,style=MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

private fun formatDuration(sec:Double):String { val s=sec.toLong().coerceAtLeast(0); return "%d:%02d:%02d".format(s/3600,(s%3600)/60,s%60) }


@Composable private fun ManualWorkoutDialog(onDismiss:()->Unit, onSave:(String,Double?,Double?,Int?,Int?)->Unit) {
    var name by remember { mutableStateOf("") }; var km by remember { mutableStateOf("") }; var minutes by remember { mutableStateOf("") }; var hr by remember { mutableStateOf("") }; var rpe by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest=onDismiss, title={Text("Registrar entrenamiento")}, text={
        Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name,{name=it},label={Text("Nombre / tipo")},singleLine=true)
            OutlinedTextField(km,{km=it},label={Text("Distancia (km)")},singleLine=true)
            OutlinedTextField(minutes,{minutes=it},label={Text("Duración (min)")},singleLine=true)
            OutlinedTextField(hr,{hr=it},label={Text("FC media (opcional)")},singleLine=true)
            OutlinedTextField(rpe,{rpe=it},label={Text("RPE 0–10 (opcional)")},singleLine=true)
        }
    }, confirmButton={ TextButton(onClick={ onSave(name,km.toDoubleOrNull(),minutes.toDoubleOrNull(),hr.toIntOrNull(),rpe.toIntOrNull()) }) { Text("Guardar") } }, dismissButton={ TextButton(onClick=onDismiss) { Text("Cancelar") } })
}
