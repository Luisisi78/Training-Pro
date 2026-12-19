package com.athleteperformancelab.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.athleteperformancelab.ble.GattInterpreter
import com.athleteperformancelab.ble.GattSniffer
import com.athleteperformancelab.ble.KnownBleDevice
import com.athleteperformancelab.ble.SniffEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Conectados/emparejados + sniffing GATT, dentro del Centro de dispositivos. */
@Composable
fun ConnectedDevicesSniffer() {
    val context = LocalContext.current
    val sniffer = remember { GattSniffer(context.applicationContext) }
    val devices = remember { mutableStateListOf<KnownBleDevice>() }
    val events = remember { mutableStateListOf<SniffEvent>() }
    var status by remember { mutableStateOf("Actualiza para ver los ya conectados/emparejados.") }
    var sniffingAddress by remember { mutableStateOf<String?>(null) }
    var statsLine by remember { mutableStateOf("") }

    val requiredPermissions = remember {
        buildList {
            if (Build.VERSION.SDK_INT >= 31) {
                add(Manifest.permission.BLUETOOTH_CONNECT)
                add(Manifest.permission.BLUETOOTH_SCAN)
            } else add(Manifest.permission.ACCESS_FINE_LOCATION)
        }.toTypedArray()
    }
    fun missing() = requiredPermissions.filter {
        ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
    }
    fun refresh() {
        devices.clear(); devices.addAll(sniffer.knownDevices())
        status = if (devices.isEmpty()) "Ningún dispositivo conectado ni emparejado visible."
            else "${devices.count { it.connected }} conectado(s), ${devices.size} en total."
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result.values.all { it }) refresh() else status = "Faltan permisos Bluetooth."
    }
    fun exportTo(uri: android.net.Uri?, jsonl: Boolean) {
        if (uri == null) return
        val sessionFile = if (jsonl) sniffer.sessionJsonlFile else sniffer.sessionTxtFile
        val snapshot = events.toList()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                (context.contentResolver.openOutputStream(uri)
                    ?: error("No se pudo abrir el archivo de destino")).use { out ->
                    if (sessionFile != null && sessionFile.exists() && sessionFile.length() > 0) {
                        sessionFile.inputStream().use { it.copyTo(out) }
                    } else {
                        out.bufferedWriter().use { w ->
                            snapshot.forEach {
                                w.write(if (jsonl) it.toJsonl() else it.toDeepText()); w.newLine()
                            }
                        }
                    }
                }
                withContext(Dispatchers.Main) {
                    status = "Exportada sesión ${if (jsonl) ".jsonl" else ".txt"} " +
                        "(${sniffer.stats.totalPackets} paquetes)."
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { status = "Error al exportar: ${e.message}" }
            }
        }
    }
    val exportTxtLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri -> exportTo(uri, jsonl = false) }
    val exportJsonlLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> exportTo(uri, jsonl = true) }

    DisposableEffect(sniffer) {
        sniffer.onStatus = { status = it }
        sniffer.onEvent = { event -> events.add(event); if (events.size > 1000) events.removeAt(0) }
        sniffer.onStats = { statsLine = it }
        onDispose { sniffer.disconnect() }
    }
    LaunchedEffect(Unit) { if (missing().isEmpty()) refresh() }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Ya conectados / emparejados", style = MaterialTheme.typography.titleMedium)
        Text(
            "Captura profunda byte por byte: inventario GATT completo, cada paquete con offsets, " +
                "ASCII, diff contra el anterior del mismo comando, anuncios BLE y sesión larga en " +
                "archivo (.txt + .jsonl). Solo la conexión de esta app; no intercepta otras apps " +
                "ni rompe cifrado. Mantén la app abierta durante la sesión.",
            style = MaterialTheme.typography.bodySmall
        )
        Text(status, style = MaterialTheme.typography.bodySmall)
        if (statsLine.isNotEmpty())
            Text(statsLine, style = MaterialTheme.typography.labelSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                val m = missing()
                if (m.isNotEmpty()) permissionLauncher.launch(m.toTypedArray()) else refresh()
            }) { Text("Actualizar") }
            if (sniffingAddress != null) {
                OutlinedButton(onClick = {
                    sniffer.disconnect(); sniffingAddress = null; status = "Sniffing detenido."
                }) { Text("Detener sniffing") }
            }
        }
        devices.forEach { device ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(device.name)
                    Text(
                        "${device.address} · " + listOfNotNull(
                            if (device.connected) "Conectado" else null,
                            if (device.bonded) "Emparejado" else null
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                TextButton(onClick = {
                    val m = missing()
                    if (m.isNotEmpty()) permissionLauncher.launch(m.toTypedArray())
                    else { sniffingAddress = device.address; sniffer.startSniffing(device.address) }
                }) { Text(if (sniffingAddress == device.address) "Escuchando" else "Sniffing") }
            }
            HorizontalDivider()
        }
        if (events.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { exportTxtLauncher.launch("sniffing-gatt.txt") }) {
                    Text("Exportar .txt")
                }
                OutlinedButton(onClick = { exportJsonlLauncher.launch("sniffing-gatt.jsonl") }) {
                    Text("Exportar .jsonl")
                }
                OutlinedButton(onClick = { events.clear() }) { Text("Limpiar vista") }
            }
            Text(
                "La vista guarda los últimos 1000 eventos; el archivo de sesión no tiene ese límite.",
                style = MaterialTheme.typography.labelSmall
            )
            Text("Datos recibidos", style = MaterialTheme.typography.titleMedium)
            events.takeLast(30).reversed().forEach { event ->
                Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    Text(
                        "${SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date(event.timestampEpochMs))} · ${event.operation}" +
                            if (event.characteristicUuid.isNotEmpty())
                                " · ${GattInterpreter.shortUuid(event.characteristicUuid)}" else "",
                        style = MaterialTheme.typography.labelSmall
                    )
                    if (event.payloadHex.isNotBlank()) Text(event.payloadHex, style = MaterialTheme.typography.bodySmall)
                    if (event.interpretation.isNotBlank())
                        Text(event.interpretation, style = MaterialTheme.typography.bodySmall)
                    if (event.detail.isNotBlank())
                        Text(
                            event.detail.lineSequence().take(6).joinToString("\n"),
                            style = MaterialTheme.typography.labelSmall
                        )
                }
                HorizontalDivider()
            }
        }
    }
}
