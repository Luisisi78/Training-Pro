package com.athleteperformancelab.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import com.athleteperformancelab.ble.BleObservedDevice
import com.athleteperformancelab.ble.BluetoothLogEvent
import com.athleteperformancelab.ble.BluetoothProtocolAnalyzer
import com.athleteperformancelab.ble.GattCharacteristicInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun BluetoothAnalyzerScreen() {
    val context = LocalContext.current
    val analyzer = remember { BluetoothProtocolAnalyzer(context.applicationContext) }
    val devices = remember { mutableStateListOf<BleObservedDevice>() }
    val characteristics = remember { mutableStateListOf<GattCharacteristicInfo>() }
    val events = remember { mutableStateListOf<BluetoothLogEvent>() }
    var status by remember { mutableStateOf("Preparado. Escanea dispositivos BLE cercanos.") }
    var scanning by remember { mutableStateOf(false) }
    var connectedAddress by remember { mutableStateOf<String?>(null) }

    val requiredPermissions = remember {
        buildList {
            if (Build.VERSION.SDK_INT >= 31) {
                add(Manifest.permission.BLUETOOTH_SCAN)
                add(Manifest.permission.BLUETOOTH_CONNECT)
            } else add(Manifest.permission.ACCESS_FINE_LOCATION)
        }.toTypedArray()
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.all { it }) {
            devices.clear()
            analyzer.startScan()
            scanning = true
        } else status = "Faltan permisos Bluetooth/ubicación necesarios para el escaneo."
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            val snapshot = events.toList()
            CoroutineScope(Dispatchers.IO).launch {
                val csv = buildString {
                    append(BluetoothProtocolAnalyzer.csvHeader()).append('\n')
                    snapshot.forEach { append(it.csv()).append('\n') }
                }
                try {
                    (context.contentResolver.openOutputStream(uri) ?: error("No se pudo abrir el archivo de destino")).bufferedWriter().use { it.write(csv) }
                    withContext(Dispatchers.Main) { status = "Exportados ${snapshot.size} eventos CSV." }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) { status = "Error al exportar: ${e.message}" }
                }
            }
        }
    }

    DisposableEffect(analyzer) {
        analyzer.onDevice = { item ->
            val index = devices.indexOfFirst { it.address == item.address }
            if (index >= 0) devices[index] = item else devices.add(item)
        }
        analyzer.onStatus = { status = it }
        analyzer.onServices = { result -> characteristics.clear(); characteristics.addAll(result) }
        analyzer.onEvent = { event -> events.add(event); if (events.size > 500) events.removeAt(0) }
        onDispose { analyzer.stopScan(); analyzer.disconnect() }
    }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Bluetooth Protocol Analyzer", style = MaterialTheme.typography.titleLarge)
            Text("Captura anuncios BLE y operaciones GATT realizadas por esta aplicación. No intercepta de forma global el tráfico de otras apps.", style = MaterialTheme.typography.bodySmall)
            Text(status, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    val missing = requiredPermissions.filter {
                        ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
                    }
                    if (missing.isNotEmpty()) permissionLauncher.launch(missing.toTypedArray())
                    else { devices.clear(); analyzer.startScan(); scanning = true }
                }) { Text("Escanear BLE") }
                OutlinedButton(onClick = { analyzer.stopScan(); scanning = false; status = "Escaneo detenido." }) { Text("Detener") }
            }
            if (scanning) LinearProgressIndicator(Modifier.fillMaxWidth())
            Text("Dispositivos cercanos (${devices.size})", style = MaterialTheme.typography.titleMedium)
            devices.take(30).forEach { device ->
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text(device.name, style = MaterialTheme.typography.bodyLarge)
                            Text("${device.address} · ${device.rssi} dBm", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(onClick = {
                            connectedAddress = device.address
                            characteristics.clear()
                            analyzer.connect(device.address)
                        }) { Text(if (connectedAddress == device.address) "Conectando" else "Explorar GATT") }
                    }
                    if (device.advertisedServices.isNotEmpty()) Text("Servicios anunciados: ${device.advertisedServices.joinToString()}", style = MaterialTheme.typography.bodySmall)
                    if (device.manufacturerDataHex.isNotBlank()) Text("Manufacturer data: ${device.manufacturerDataHex}", style = MaterialTheme.typography.bodySmall)
                    HorizontalDivider()
                }
            }
            if (characteristics.isNotEmpty()) {
                Text("Características GATT (${characteristics.size})", style = MaterialTheme.typography.titleMedium)
                characteristics.forEach { item ->
                    Column(Modifier.padding(vertical = 3.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(item.characteristicUuid, style = MaterialTheme.typography.bodySmall)
                        Text("Servicio ${item.serviceUuid} · ${item.properties}", style = MaterialTheme.typography.labelSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (item.readable) OutlinedButton(onClick = { analyzer.readCharacteristic(item.serviceUuid, item.characteristicUuid) }) { Text("Leer") }
                            if (item.notifiable || item.indicatable) OutlinedButton(onClick = { analyzer.subscribe(item.serviceUuid, item.characteristicUuid) }) { Text("Suscribir") }
                        }
                    }
                    HorizontalDivider()
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { exportLauncher.launch("bluetooth-diagnostic.csv") }, enabled = events.isNotEmpty()) { Text("Exportar CSV (${events.size})") }
                OutlinedButton(onClick = { analyzer.clearEvents(); events.clear(); status = "Registro vaciado." }) { Text("Limpiar") }
            }
            Text("Registro de eventos GATT", style = MaterialTheme.typography.titleMedium)
            Text("Los eventos se muestran en memoria durante esta ejecución. El CSV permite compartirlos para analizarlos.", style = MaterialTheme.typography.bodySmall)
            events.takeLast(12).reversed().forEach { event ->
                Text("${BluetoothProtocolAnalyzer.readableTimestamp(event.timestampEpochMs)} · ${event.direction} · ${event.operation}", style = MaterialTheme.typography.labelSmall)
                Text("${event.uuid} · ${event.status}${if (event.payloadHex.isNotBlank()) " · ${event.payloadHex.take(96)}" else ""}", style = MaterialTheme.typography.bodySmall)
                HorizontalDivider()
            }
            Spacer(Modifier.height(2.dp))
            Text("Nota: la captura GATT se limita a la conexión que esta app establece. Si Huawei Health mantiene una conexión exclusiva o cifrada, este módulo no verá automáticamente sus intercambios internos.", style = MaterialTheme.typography.bodySmall)
        }
    }
}
