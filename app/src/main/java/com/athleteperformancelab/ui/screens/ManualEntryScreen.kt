package com.athleteperformancelab.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.athleteperformancelab.data.local.entity.TrainingSession
import com.athleteperformancelab.training.SessionType
import java.util.UUID

@Composable
fun ManualEntryScreen(
    onSave: (TrainingSession) -> Unit
) {
    var type by remember { mutableStateOf(SessionType.AEROBIC) }
    var durationMin by remember { mutableStateOf(60f) }
    var rpe by remember { mutableFloatStateOf(5f) }
    var objective by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Nueva sesión manual")

        Text("Tipo: ${type.label}")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SessionType.values().take(6).forEach { t ->
                Button(onClick = { type = t }) { Text(t.code.take(4)) }
            }
        }

        Text("Duración: ${durationMin.toInt()} min")
        Slider(value = durationMin, onValueChange = { durationMin = it }, valueRange = 5f..240f)

        Text("RPE: ${rpe.toInt()}")
        Slider(value = rpe, onValueChange = { rpe = it }, valueRange = 1f..10f, steps = 8)
        OutlinedTextField(
            value = objective,
            onValueChange = { objective = it },
            label = { Text("Objetivo") },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = notes,
            onValueChange = { notes = it },
            label = { Text("Observaciones") },
            modifier = Modifier.fillMaxWidth()
        )

        Button(onClick = {
            val now = System.currentTimeMillis()
            onSave(
                TrainingSession(
                    startUtcMs = now - (durationMin * 60_000).toLong(),
                    endUtcMs = now,
                    type = type.code,
                    objective = objective.ifBlank { null },
                    rpe = rpe.toInt(),
                    notes = notes.ifBlank { null },
                    source = "manual"
                )
            )
        }) { Text("Guardar") }
    }
}
