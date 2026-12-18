package com.athleteperformancelab.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.athleteperformancelab.trainingload.TrainingLoadViewModel

@Composable
fun DashboardScreen(
    viewModel: TrainingLoadViewModel = hiltViewModel()
) {
    val loads by viewModel.dailyLoads.collectAsState()

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Dashboard", style = MaterialTheme.typography.headlineMedium)

        val last = loads.lastOrNull()
        if (last == null) {
            Text("Sin datos de carga todavía")
        } else {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Hoy", style = MaterialTheme.typography.titleLarge)
                    Text("Carga diaria: ${"%.0f".format(last.load)} u.a.")
                    Text("EWMA agudo (7d): ${"%.0f".format(last.ewmaAcute)}")
                    Text("EWMA crónico (28d): ${"%.0f".format(last.ewmaChronic)}")
                    val ratio = if (last.ewmaChronic > 0) last.ewmaAcute / last.ewmaChronic else 0.0
                    Text("Ratio ACWR: ${"%.2f".format(ratio)}")
                }
            }

            Text("Últimos 14 días", style = MaterialTheme.typography.titleLarge)
            LazyColumn {
                items(loads.takeLast(14)) { p ->
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text(java.text.SimpleDateFormat("dd/MM", java.util.Locale.getDefault())
                            .format(java.util.Date(p.dateUtcMs)))
                        Text("   Carga: ${"%.0f".format(p.load)}", modifier = Modifier.padding(start = 16.dp))
                        Text("   EWMA-A: ${"%.0f".format(p.ewmaAcute)}", modifier = Modifier.padding(start = 16.dp))
                    }
                }
            }
        }
    }
}
