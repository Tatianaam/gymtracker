package com.tatiana.gymtracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tatiana.gymtracker.data.GymRepository
import com.tatiana.gymtracker.data.WorkoutWithExercises
import com.tatiana.gymtracker.parse.ParsedSet
import kotlinx.coroutines.launch

@Composable
fun DashboardScreen(
    repository: GymRepository,
    onNewWorkout: () -> Unit,
    onContinue: (String) -> Unit,
    onProfile: () -> Unit,
    onImport: () -> Unit,
) {
    val continueWorkout by repository.continuableWorkout.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()
    var history by remember { mutableStateOf<List<WorkoutWithExercises>?>(null) }
    var showHistory by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<WorkoutWithExercises?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val saveBackup = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val message = try {
                val json = repository.exportBackup()
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")!!.bufferedWriter().use { it.write(json) }
                }
                "Backup saved"
            } catch (e: Exception) {
                "Couldn't save the backup: ${e.message}"
            }
            android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    Scaffold(topBar = { GymTopBar("💪 Gym Tracker") }) { padding ->
        Column(
            Modifier
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BigButton("New Workout", Icons.Default.Add, primary = true, onClick = onNewWorkout)
            continueWorkout?.let { workout ->
                BigButton("Continue Workout", Icons.Default.PlayArrow, primary = true) { onContinue(workout.id) }
            }
            BigButton("Previous Workouts", Icons.Default.History) {
                showHistory = true
                history = null
                scope.launch { history = repository.recentWorkouts(3) }
            }
            BigButton("Profile", Icons.Default.Person, onClick = onProfile)
            BigButton("Import from Telegram", Icons.Default.ContentPaste, onClick = onImport)
            BigButton("Back up data", Icons.Default.Backup) {
                val date = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
                saveBackup.launch("gymtracker-backup-$date.json")
            }
        }
    }

    if (showHistory) {
        AlertDialog(
            onDismissRequest = { showHistory = false },
            confirmButton = { TextButton(onClick = { showHistory = false }) { Text("Close") } },
            title = { Text("Previous Workouts") },
            text = { HistoryList(history, onDelete = { toDelete = it }) },
        )
    }

    toDelete?.let { workout ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Delete this workout?") },
            text = {
                Text("${workout.workout.date} ${workout.workout.time}" +
                    (if (workout.workout.complete) "" else " (not finished)") +
                    "\n\nIts sets and history are removed too. This can't be undone.")
            },
            confirmButton = {
                TextButton(onClick = {
                    toDelete = null
                    scope.launch {
                        repository.deleteWorkout(workout.workout.id)
                        history = repository.recentWorkouts(3)
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun BigButton(label: String, icon: ImageVector, primary: Boolean = false, onClick: () -> Unit) {
    val modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 64.dp)
    val content: @Composable () -> Unit = {
        Icon(icon, contentDescription = null)
        Text("  $label", style = MaterialTheme.typography.titleMedium)
    }
    if (primary) {
        Button(onClick = onClick, modifier = modifier) { content() }
    } else {
        FilledTonalButton(onClick = onClick, modifier = modifier, colors = ButtonDefaults.filledTonalButtonColors()) {
            content()
        }
    }
}

@Composable
private fun HistoryList(workouts: List<WorkoutWithExercises>?, onDelete: (WorkoutWithExercises) -> Unit) {
    when {
        workouts == null -> CircularProgressIndicator()
        workouts.isEmpty() -> Text("No previous workouts found.")
        else -> LazyColumn(
            Modifier.heightIn(max = 480.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(workouts, key = { it.workout.id }) { item ->
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(item.workout.date, fontWeight = FontWeight.Bold)
                                Text(
                                    item.workout.time + if (item.workout.complete) "" else " · not finished",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            IconButton(onClick = { onDelete(item) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete workout")
                            }
                        }
                        item.orderedExercises.forEach { exercise ->
                            Text(exercise.exercise.name, fontWeight = FontWeight.SemiBold)
                            val sets = exercise.orderedSets.joinToString("   ") {
                                formatSetShort(ParsedSet(it.weight, it.reps))
                            }
                            if (sets.isNotEmpty()) Text(sets, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
