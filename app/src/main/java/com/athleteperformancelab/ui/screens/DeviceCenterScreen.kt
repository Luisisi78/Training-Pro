package com.athleteperformancelab.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.athleteperformancelab.bluetooth.XossConnectionState
import com.athleteperformancelab.ui.screens.DeviceViewModel

@Composable
fun DeviceCenterScreen(viewModel: DeviceViewModel = hiltViewModel()) {
    val state by viewModel.xossState.collectAsState()
    val rrSupported by viewModel.rrSupported.collectAsState()

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Dispositivos", style = MaterialTheme.typography.headlineMedium)
        Text("Estado XOSS: ${state::class.simpleName}")
        Text("RR soportado: $rrSupported")
        Button(onClick = { viewModel.scan() }) { Text("Escanear XOSS") }
        Button(onClick = { viewModel.disconnect() }) { Text("Desconectar") }

        if (state is XossConnectionState.Connected && !rrSupported) {
            Text(
                "Nota: la banda no está transmitiendo intervalos RR. " +
                    "VFC no puede calcularse desde esta fuente.",
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}
