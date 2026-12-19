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
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.athleteperformancelab.ble.GattSniffer
import com.athleteperformancelab.ble.HuaweiClient
import com.athleteperformancelab.ble.KnownBleDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Cliente Huawei local: conectar y sincronizar el Watch Fit por BLE directo
 * (FE86/FE01/FE02), sin pasar por Huawei Health. Reutiliza la lista de
 * dispositivos conocidos del sniffer.
 */
@Composable
fun HuaweiClientSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val logs = remember { mutableStateListOf<String>() }
    val client = remember {
        HuaweiClient(context.applicationContext) { line ->
            scope.launch(Dispatchers.Main) {
                logs.add(line)
                while (logs.size > 300) logs.removeAt(0)
            }
        }
    }
    val sniffer = remember { GattSniffer(context.applicationContext) }
    val devices = remember { mutableStateListOf<KnownBleDevice>() }
    var status by remember { mutableStateOf("Actualiza y elige el reloj para sincronizar por BLE local.") }
    var accountId by remember { mutableStateOf("") }
    var rePair by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var summary by remember { mutableStateOf<String?>(null) }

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
        devices.clear()
        devices.addAll(sniffer.knownDevices())
        status = if (devices.isEmpty()) {
            "Ningún dispositivo conectado ni emparejado visible. Empareja el reloj en Ajustes Bluetooth o ábrelo en Huawei Health una vez."
        } else {
            "${devices.size} dispositivo(s) conocido(s). Elige el Huawei Watch Fit."
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result.values.all { it }) refresh() else status = "Faltan permisos Bluetooth."
    }

    LaunchedEffect(Unit) {
        accountId = client.accountId()
        summary = client.lastSummary()
        if (missing().isEmpty()) refresh()
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Huawei Watch Fit por BLE local", style = MaterialTheme.typography.titleMedium)
        Text(
            "Conexión directa FE86/FE01/FE02 con autenticación local (HiChain/HiChainLite/normal) " +
                "y descarga de fitness 7 días + entrenamientos 30 días. Antes de la primera vez: " +
                "sincroniza el reloj con Huawei Health, detén el sniffing si está activo y cierra " +
                "Huawei Health si retiene la conexión. La primera conexión puede pedir confirmar " +
                "el emparejamiento en la pantalla del reloj (30 s). Emparejar con esta app puede " +
                "romper el vínculo con Huawei Health: no desvincules el reloj sin sincronizar antes.",
            style = MaterialTheme.typography.bodySmall
        )
        Text(status, style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(
            value = accountId,
            onValueChange = { accountId = it },
            label = { Text("ID de cuenta Huawei (opcional)") },
            placeholder = { Text("Solo si lo conoces; ayuda a convivir con Huawei Health") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = rePair, onCheckedChange = { rePair = it })
            Column(Modifier.weight(1f)) {
                Text("Primera conexión / re-emparejar", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "Repite la autenticación inicial: confirma en el reloj si lo pide. " +
                        "Riesgo: puede perder el vínculo con Huawei Health. No lo marques en " +
                        "sincronizaciones normales.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                val m = missing()
                if (m.isNotEmpty()) permissionLauncher.launch(m.toTypedArray()) else refresh()
            }) { Text("Actualizar") }
            if (logs.isNotEmpty()) {
                OutlinedButton(onClick = { logs.clear() }) { Text("Limpiar log") }
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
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
                Button(
                    enabled = !busy,
                    onClick = {
                        val m = missing()
                        if (m.isNotEmpty()) {
                            permissionLauncher.launch(m.toTypedArray())
                        } else {
                            busy = true
                            status = "Sincronizando con ${device.name} (${device.address})…"
                            scope.launch {
                                try {
                                    val result = withContext(Dispatchers.IO) {
                                        client.sync(device.address, accountId, rePair)
                                    }
                                    summary = result
                                    status = "Sincronización terminada. Resumen guardado en el teléfono."
                                    rePair = false
                                } catch (e: Exception) {
                                    status = "Error: ${e.message}"
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    }
                ) { Text(if (busy) "Sincronizando…" else "Conectar y sincronizar") }
            }
            HorizontalDivider()
        }
        summary?.let {
            Text("Último resumen", style = MaterialTheme.typography.titleMedium)
            Text(it, style = MaterialTheme.typography.bodySmall)
        }
        if (logs.isNotEmpty()) {
            Text("Log en vivo", style = MaterialTheme.typography.titleMedium)
            logs.takeLast(50).reversed().forEach { line ->
                Text(line, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
