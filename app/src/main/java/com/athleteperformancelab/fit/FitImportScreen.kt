package com.athleteperformancelab.fit

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel

@Composable
fun FitImportScreen(viewModel: FitImportViewModel = hiltViewModel()) {
    val result by viewModel.result.collectAsState()
    val context = LocalContext.current

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.import(uri, uri.lastPathSegment ?: "archivo.fit")
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Importar FIT", style = MaterialTheme.typography.headlineMedium)
        Button(onClick = {
            picker.launch(arrayOf("*/*"))
        }) { Text("Seleccionar archivo FIT") }

        result?.let { r ->
            Text("Éxito: ${r.success}")
            Text("Registros: ${r.recordsInserted}")
            r.error?.let { Text("Error: $it") }
            if (r.warnings.isNotEmpty()) {
                Text("Avisos:")
                r.warnings.forEach { Text(" · $it") }
            }
        }
    }
}
