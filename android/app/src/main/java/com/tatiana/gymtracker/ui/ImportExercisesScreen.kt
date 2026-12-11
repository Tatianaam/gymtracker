package com.tatiana.gymtracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.tatiana.gymtracker.data.GymRepository
import com.tatiana.gymtracker.parse.parseTelegramExerciseList
import kotlinx.coroutines.launch

@Composable
fun ImportExercisesScreen(repository: GymRepository, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf("") }
    var busy by rememberSaveable { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf("") }

    Scaffold(topBar = { GymTopBar("📋 Import from Telegram", onBack = onBack) }) { padding ->
        Column(
            Modifier
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Paste your exercise list below and we'll import it.")
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text("Paste your Telegram exercises here...") },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 240.dp),
            )
            Button(
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy && text.isNotBlank(),
                onClick = {
                    error = ""
                    message = ""
                    val parsed = parseTelegramExerciseList(text)
                    if (parsed.isEmpty()) {
                        error = "No exercises found. Check your format."
                    } else scope.launch {
                        busy = true
                        val result = repository.importTelegramExercises(parsed)
                        message = "✅ Imported ${result.added} exercises" +
                            if (result.skippedDuplicates > 0) " (${result.skippedDuplicates} were already in your library)" else ""
                        if (result.added > 0) text = ""
                        busy = false
                    }
                },
            ) { Text(if (busy) "Importing..." else "Import Exercises") }
            if (message.isNotEmpty()) Text(message)
            if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("Format:", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "- Exercise Name\nhttps://t.me/c/channel/123\n\n- Another Exercise\nhttps://t.me/c/channel/124",
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}
