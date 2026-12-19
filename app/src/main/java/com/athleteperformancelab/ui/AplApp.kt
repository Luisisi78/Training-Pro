package com.athleteperformancelab.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import com.athleteperformancelab.ble.BleCandidate
import com.athleteperformancelab.ble.BleScanner
import com.athleteperformancelab.ble.HeartRateService
import com.athleteperformancelab.data.AplDatabase
import com.athleteperformancelab.data.TrainingSessionEntity
import com.athleteperformancelab.data.HuaweiSyncEntity
import com.athleteperformancelab.importer.FitImportRepository
import com.athleteperformancelab.sync.SecureSecretStore
import com.athleteperformancelab.sync.HuaweiBridgeClient
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import com.athleteperformancelab.physiology.SessionHrAnalysis

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AplApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = remember { AplDatabase.get(context).trainingDao() }
    val sessions by dao.sessions().collectAsState(initial = emptyList())
    val fitImports by dao.fitImports().collectAsState(initial = emptyList())
    val huaweiSyncs by dao.huaweiSyncs().collectAsState(initial = emptyList())
    var candidates by remember { mutableStateOf<List<BleCandidate>>(emptyList()) }
    var selected by remember { mutableStateOf<BleCandidate?>(null) }
    var scanning by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("Listo para buscar la banda cardíaca.") }
    var activeSessionId by remember { mutableStateOf<Long?>(null) }
    val activeSampleFlow = remember(activeSessionId) {
        activeSessionId?.let { dao.latestSample(it) } ?: flowOf(null)
    }
    val activeSample by activeSampleFlow.collectAsState(initial = null)
    var hrServiceStarted by remember { mutableStateOf(false) }
    var huaweiBaseUrl by remember { mutableStateOf("") }
    var huaweiApiKey by remember { mutableStateOf("") }
    var huaweiStatus by remember { mutableStateOf("Sin configurar") }
    var sessionAnalysis by remember { mutableStateOf<String?>(null) }
    val scanner = remember { BleScanner(context) }

    LaunchedEffect(Unit) {
        huaweiBaseUrl = SecureSecretStore.get(context, "huawei_base_url") ?: ""
        huaweiApiKey = SecureSecretStore.get(context, "huawei_api_key") ?: ""
        sessionAnalysis = context.getSharedPreferences("xoss_analysis", android.content.Context.MODE_PRIVATE)
            .getString("last_summary", null)
    }

    val permissions = remember {
        buildList {
            if (Build.VERSION.SDK_INT >= 31) {
                add(Manifest.permission.BLUETOOTH_SCAN)
                add(Manifest.permission.BLUETOOTH_CONNECT)
            }
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.toTypedArray()
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result -> message = if (result.values.all { it }) "Permisos concedidos." else "Faltan permisos." }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Column { Text("ATHLETE PERFORMANCE LAB"); Text("3000m SC · Sin IA", style = MaterialTheme.typography.labelSmall) } }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                ElevatedCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Centro de dispositivos", style = MaterialTheme.typography.titleLarge)
                        Text("XOSS X2 Pro U · Bluetooth Heart Rate")
                        Text(message, style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                if (permissions.any { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }) {
                                    permissionLauncher.launch(permissions)
                                } else {
                                    candidates = emptyList()
                                    scanning = true
                                    message = "Buscando sensores que anuncien Heart Rate Service..."
                                    scanner.scan(
                                        onDevice = { c -> candidates = (candidates.filterNot { it.address == c.address } + c) },
                                        onError = { message = it; scanning = false }
                                    )
                                }
                            }) { Icon(Icons.Default.Search, null); Spacer(Modifier.width(6.dp)); Text("Buscar") }
                            OutlinedButton(onClick = { scanner.stop(); scanning = false; message = "Búsqueda detenida." }) { Text("Detener") }
                        }
                        if (scanning) LinearProgressIndicator(Modifier.fillMaxWidth())
                        candidates.forEach { candidate ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(candidate.name)
                                    Text(candidate.address, style = MaterialTheme.typography.labelSmall)
                                }
                                TextButton(onClick = { selected = candidate; message = "Seleccionada: ${candidate.name}" }) { Text(if (selected?.address == candidate.address) "Elegida" else "Seleccionar") }
                            }
                        }
                        Text("Dispositivo seleccionado: ${selected?.name ?: "Ninguno"}")
                        HorizontalDivider()
                        ConnectedDevicesSniffer()
                        HorizontalDivider()
                        HuaweiClientSection()
                    }
                }
            }
            item { BluetoothAnalyzerScreen() }
            item { RunningDataRoutes() }
            item {
                ElevatedCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Entrenamiento en directo", style = MaterialTheme.typography.titleLarge)
                        Text(if (activeSessionId != null) "Sesión #$activeSessionId activa" else "Sin sesión activa")
                        Text(
                            activeSample?.let { "FC: ${it.heartRateBpm} ppm · RR: ${it.rrMilliseconds ?: "no recibido"} ms" }
                                ?: "Esperando primera muestra cardíaca…",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(enabled = activeSessionId == null && selected != null, onClick = {
                                scope.launch {
                                    val id = dao.insertSession(TrainingSessionEntity(startedAtEpochMs = System.currentTimeMillis()))
                                    activeSessionId = id
                                    val intent = Intent(context, HeartRateService::class.java).apply {
                                        action = HeartRateService.ACTION_START
                                        putExtra(HeartRateService.EXTRA_ADDRESS, selected!!.address)
                                        putExtra(HeartRateService.EXTRA_SESSION_ID, id)
                                    }
                                    ContextCompat.startForegroundService(context, intent)
                                    hrServiceStarted = true
                                    message = "Sesión iniciada. Capturando muestras BLE."
                                }
                            }) { Icon(Icons.Default.PlayArrow, null); Text("Iniciar") }
                            OutlinedButton(enabled = activeSessionId != null, onClick = {
                                val id = activeSessionId
                                context.startService(Intent(context, HeartRateService::class.java).apply { action = HeartRateService.ACTION_STOP })
                                activeSessionId = null
                                message = "Sesión finalizada. Analizando FC/RR…"
                                scope.launch {
                                    if (id != null) {
                                        dao.finishSession(id, System.currentTimeMillis())
                                        delay(600) // deja aterrizar las últimas muestras del servicio
                                        try {
                                            val samples = dao.samples(id).first()
                                            val analysis = SessionHrAnalysis.summarize(
                                                sessionId = id,
                                                timestampsMs = samples.map { it.timestampEpochMs },
                                                heartRateBpm = samples.map { it.heartRateBpm },
                                                rrCsv = samples.map { it.rrMilliseconds }
                                            )
                                            sessionAnalysis = analysis
                                            context.getSharedPreferences("xoss_analysis", android.content.Context.MODE_PRIVATE)
                                                .edit().putString("last_summary", analysis).apply()
                                            message = "Sesión finalizada y analizada (${samples.size} muestras)."
                                        } catch (e: Exception) {
                                            message = "Sesión guardada; análisis no disponible: ${e.message}"
                                        }
                                    }
                                }
                            }) { Icon(Icons.Default.Stop, null); Text("Finalizar") }
                        }
                        Text("La captura requiere permisos Bluetooth y una banda conectada. Si se interrumpe la señal, no se inventan muestras.", style = MaterialTheme.typography.bodySmall)
                        sessionAnalysis?.let { analysis ->
                            HorizontalDivider()
                            Text(analysis, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            item {
                ElevatedCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Huawei Watch Fit original", style = MaterialTheme.typography.titleLarge)
                        Text("Sincronización mediante Huawei Health Kit REST y un puente privado. No es una conexión BLE directa al reloj.")
                        OutlinedTextField(
                            value = huaweiBaseUrl,
                            onValueChange = { huaweiBaseUrl = it },
                            label = { Text("URL HTTPS del puente Huawei") },
                            placeholder = { Text("https://tu-dominio.example") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = huaweiApiKey,
                            onValueChange = { huaweiApiKey = it },
                            label = { Text("Clave privada del puente") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("Estado: $huaweiStatus", style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                SecureSecretStore.put(context, "huawei_base_url", huaweiBaseUrl.trim())
                                SecureSecretStore.put(context, "huawei_api_key", huaweiApiKey)
                                huaweiStatus = "Configuración guardada cifrada en este teléfono."
                            }, enabled = huaweiBaseUrl.startsWith("https://") && huaweiApiKey.isNotBlank()) {
                                Text("Guardar")
                            }
                            OutlinedButton(onClick = {
                                if (huaweiBaseUrl.startsWith("https://")) {
                                    try {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("${huaweiBaseUrl.trimEnd('/')}/oauth/start")))
                                    } catch (e: Exception) { huaweiStatus = "No se pudo abrir autorización: ${e.message}" }
                                }
                            }, enabled = huaweiBaseUrl.startsWith("https://")) {
                                Text("Autorizar Huawei")
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = {
                                scope.launch {
                                    try {
                                        val status = withContext(Dispatchers.IO) {
                                            HuaweiBridgeClient.status(huaweiBaseUrl, huaweiApiKey)
                                        }
                                        huaweiStatus = status
                                    } catch (e: Exception) { huaweiStatus = "Error: ${e.message}" }
                                }
                            }, enabled = huaweiBaseUrl.startsWith("https://") && huaweiApiKey.isNotBlank()) {
                                Text("Comprobar")
                            }
                            Button(onClick = {
                                scope.launch {
                                    try {
                                        val end = System.currentTimeMillis()
                                        val start = end - 30L * 24 * 60 * 60 * 1000
                                        val response = withContext(Dispatchers.IO) {
                                            HuaweiBridgeClient.activities(huaweiBaseUrl, huaweiApiKey, start, end)
                                        }
                                        val count = HuaweiBridgeClient.countActivityRecords(response)
                                        dao.insertHuaweiSync(
                                            HuaweiSyncEntity(
                                                syncedAtEpochMs = System.currentTimeMillis(),
                                                periodStartEpochMs = start,
                                                periodEndEpochMs = end,
                                                activityRecordCount = count,
                                                responseJson = response
                                            )
                                        )
                                        huaweiStatus = "Respuesta guardada. Registros: $count. ${HuaweiBridgeClient.healthAppPrivacy(response)}"
                                    } catch (e: Exception) { huaweiStatus = "Error de sincronización: ${e.message}" }
                                }
                            }, enabled = huaweiBaseUrl.startsWith("https://") && huaweiApiKey.isNotBlank()) {
                                Text("Sincronizar 30 días")
                            }
                        }
                        Text("Requiere backend HTTPS desplegado, Huawei Developer ID, Health Kit habilitado, scopes aprobados y consentimiento en Huawei Health. Las credenciales no se incluyen en el ZIP.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item {
                ElevatedCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Importación FIT", style = MaterialTheme.typography.titleLarge)
                        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                            if (uri != null) {
                                scope.launch {
                                    try {
                                        val name = uri.lastPathSegment?.substringAfterLast('/') ?: "actividad.fit"
                                        val result = FitImportRepository.import(context, uri, name)
                                        val d = result.decoded
                                        val hrSummary = d.heartRateMean?.let {
                                            "FC ${"%.1f".format(it)} media / ${d.heartRateMin} mínima / ${d.heartRateMax} máxima ppm"
                                        } ?: "Sin campo de FC utilizable"
                                        val hrvSummary = d.hrv.rmssdMs?.let {
                                            "RMSSD ${"%.1f".format(it)} ms"
                                        } ?: "Sin RR suficientes para VFC"
                                        message = "FIT #${result.importId}: ${d.totalMessageCount} mensajes; ${d.recordCount} records; ${d.lapCount} laps; ${d.sessionCount} sesiones. $hrSummary. ${d.rrIntervalsFromFitMs.size} RR. $hrvSummary. SHA-256 ${result.sha256.take(12)}…"
                                    } catch (e: Exception) {
                                        message = "No se pudo importar/decodificar FIT: ${e.message}"
                                    }
                                }
                            }
                        }
                        Button(onClick = { launcher.launch(arrayOf("*/*")) }) { Icon(Icons.Default.FileOpen, null); Text("Seleccionar archivo FIT") }
                    }
                }
            }
            item { Text("Sincronizaciones Huawei", style = MaterialTheme.typography.titleLarge) }
            items(huaweiSyncs) { sync ->
                ListItem(
                    headlineContent = { Text("Sincronización #${sync.id}") },
                    supportingContent = { Text("${sync.activityRecordCount} registros · ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(sync.syncedAtEpochMs))}") }
                )
                HorizontalDivider()
            }
            item { Text("Archivos FIT importados", style = MaterialTheme.typography.titleLarge) }
            items(fitImports) { fit ->
                ListItem(
                    headlineContent = { Text(fit.fileName) },
                    supportingContent = { Text("${fit.recordCount} records · ${fit.lapCount} laps · ${fit.sessionCount} sesiones · ${fit.messageCount} mensajes") },
                    trailingContent = { Text("#${fit.id}") }
                )
                HorizontalDivider()
            }
            item { Text("Historial local", style = MaterialTheme.typography.titleLarge) }
            items(sessions) { s ->
                ListItem(
                    headlineContent = { Text("Sesión #${s.id}") },
                    supportingContent = { Text("Inicio: ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(s.startedAtEpochMs))}") },
                    trailingContent = { Text(if (s.endedAtEpochMs == null) "Abierta" else "Guardada") }
                )
                HorizontalDivider()
            }
            item { Text("Los cálculos avanzados se habilitarán únicamente después de validar sus datos de entrada y algoritmos.", style = MaterialTheme.typography.bodySmall) }
        }
    }
}
