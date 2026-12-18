package com.athleteperformancelab

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.athleteperformancelab.bluetooth.XossConnectionState
import com.athleteperformancelab.bluetooth.XossHeartRateManager
import com.athleteperformancelab.service.HeartRateMonitoringService
import com.athleteperformancelab.ui.theme.AthleteLabTheme
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestPermissionsIfNeeded()
        setContent {
            AthleteLabTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    HomeScreen()
                }
            }
        }
    }

    private fun requestPermissionsIfNeeded() {
        val perms = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            perms.add(Manifest.permission.BLUETOOTH_SCAN)
            perms.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (perms.isNotEmpty()) permissionLauncher.launch(perms.toTypedArray())
    }
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    val xossManager: XossHeartRateManager
) : ViewModel()

@Composable
private fun HomeScreen(viewModel: HomeViewModel = hiltViewModel()) {
    val state by viewModel.xossManager.state.collectAsState()
    val rrSupported by viewModel.xossManager.rrSupported.collectAsState()

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("ATHLETE PERFORMANCE LAB", style = MaterialTheme.typography.headlineMedium)
        Text("Estado: ${state::class.simpleName}", modifier = Modifier.padding(top = 8.dp))
        Text("RR soportado: $rrSupported", modifier = Modifier.padding(top = 4.dp))

        Button(
            onClick = { viewModel.xossManager.startScan() },
            modifier = Modifier.padding(top = 16.dp)
        ) { Text("Escanear XOSS") }

        val context = androidx.compose.ui.platform.LocalContext.current
        Button(
            onClick = {
                val intent = Intent(context, HeartRateMonitoringService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            },
            modifier = Modifier.padding(top = 8.dp)
        ) { Text("Iniciar servicio") }
    }
}
