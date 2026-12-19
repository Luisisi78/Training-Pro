package com.athleteperformancelab.ui

import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.athleteperformancelab.physiology.RunningMetricsCalculator

/**
 * Rutas reales para pulso/GPS/zancada/ritmo de una actividad de correr.
 * Lo escuchado en FE02 va cifrado (TLV 7C/7D/7E): sin autenticación completa
 * tipo Gadgetbridge no se puede interpretar, y esta sección lo dice tal cual.
 */
@Composable
fun RunningDataRoutes() {
    val context = LocalContext.current
    var healthConnectStatus by remember { mutableStateOf<String?>(null) }
    var distance by remember { mutableStateOf("") }
    var minutes by remember { mutableStateOf("") }
    var steps by remember { mutableStateOf("") }
    val metrics = RunningMetricsCalculator.calculate(
        distanceMeters = distance.toDoubleOrNull() ?: 0.0,
        durationSeconds = (minutes.toDoubleOrNull() ?: 0.0) * 60.0,
        steps = steps.toLongOrNull()
    )

    ElevatedCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Datos de correr del Huawei Watch Fit", style = MaterialTheme.typography.titleLarge)
            Text(
                "Lo que se escucha en FE02 son tramas LPv2 (5A, longitud, slice, servicio/comando, " +
                    "TLV, CRC16). El sniffing ya las decodifica y reensambla, pero el contenido útil " +
                    "(Workout 0x17, FitnessData 0x07) viaja cifrado: TLV 7C marca cifrado, 7D es el IV " +
                    "y 7E el bloque cifrado. Sin la clave de sesión de una autenticación completa, " +
                    "pulso, GPS, zancada y ritmo no se pueden leer de ahí. Rutas reales:",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                "A) Protocolo Huawei completo (tipo Gadgetbridge): autenticar la app contra el reloj " +
                    "(HiChain/bonding, clave de sesión) y pedir Workout/FitnessData descifrados. " +
                    "Gadgetbridge ya lo hace y sincroniza FC, velocidad, cadencia, longitud de zancada " +
                    "y track GPS del Watch Fit; ojo: emparejar con otra app puede romper la conexión " +
                    "con Huawei Health o exigir el ID de cuenta Huawei de 17 dígitos / reinicio.",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                "B) Importar lo ya sincronizado: Huawei Health → Health Connect o exportación, " +
                    "o el puente Health Kit REST de abajo. Health Connect guarda sesión, ruta GPS, " +
                    "FC, distancia, velocidad y cadencia de pasos; la zancada se deriva distancia/pasos " +
                    "(no hay registro propio de zancada). Depende de que Huawei Health escriba ahí.",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                "C) Sin el reloj: banda XOSS (FC/RR estándar 0x2A37) + GPS del teléfono. " +
                    "Con distancia, tiempo y pasos la app calcula ritmo y zancada:",
                style = MaterialTheme.typography.bodySmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(distance, { distance = it }, label = { Text("Distancia (m)") },
                    singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(minutes, { minutes = it }, label = { Text("Tiempo (min)") },
                    singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(steps, { steps = it }, label = { Text("Pasos") },
                    singleLine = true, modifier = Modifier.weight(1f))
            }
            Text(
                metrics?.let {
                    "Ritmo ${it.paceText()} · ${"%.1f".format(it.speedKmh)} km/h" +
                        (it.strideLengthMeters?.let { s -> " · zancada ${"%.2f".format(s)} m" } ?: " · zancada: faltan pasos") +
                        (it.cadenceStepsPerMinute?.let { c -> " · cadencia ${"%.0f".format(c)} ppm" } ?: "")
                } ?: "Mete distancia y tiempo para calcular ritmo; pasos para zancada y cadencia.",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedButton(onClick = {
                healthConnectStatus = healthConnectAvailability(context.packageManager)
            }) { Text("Comprobar Health Connect") }
            healthConnectStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            Text(
                "Health Connect aún no lee datos en esta app: falta añadir la dependencia " +
                    "androidx.health.connect:connect-client y pedir permisos de lectura " +
                    "(ejercicio, ruta, FC, distancia, velocidad, cadencia). Queda documentado en docs/HUAWEI.md.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

/** Disponibilidad sin dependencia: Android 14+ lo trae integrado; antes, la app. */
private fun healthConnectAvailability(pm: PackageManager): String {
    val installed = try {
        pm.getPackageInfo("com.google.android.apps.healthdata", 0); true
    } catch (_: PackageManager.NameNotFoundException) { false }
    return when {
        Build.VERSION.SDK_INT >= 34 -> {
            val base = "Health Connect integrado en Android ${Build.VERSION.RELEASE}"
            if (installed) "$base y app presente." else "$base."
        }
        installed -> "App de Health Connect instalada en Android ${Build.VERSION.RELEASE}."
        else -> "Health Connect no encontrado en Android ${Build.VERSION.RELEASE}: " +
            "instálalo desde Play Store para usar la ruta B."
    }
}
