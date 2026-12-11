package com.tatiana.gymtracker.ui

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tatiana.gymtracker.data.DraftExercise
import com.tatiana.gymtracker.data.ExerciseEntity
import com.tatiana.gymtracker.data.GymRepository
import com.tatiana.gymtracker.parse.ParsedSet
import com.tatiana.gymtracker.parse.parseTrainerMessage
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class EditorSet(val key: Long, val set: ParsedSet)

private data class EditorExercise(
    val key: Long,
    val exerciseId: String?,
    val name: String,
    val url: String,
    val sets: List<EditorSet>,
    val isUnmatched: Boolean = false,
)

private var nextKey = 1L
private fun newKey() = nextKey++

@Composable
fun WorkoutEditorScreen(
    repository: GymRepository,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    onStarted: (String) -> Unit,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val createdAt = remember { System.currentTimeMillis() }
    val date = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(createdAt)) }
    val time = remember { SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(createdAt)) }
    val exercises = remember { mutableStateListOf<EditorExercise>() }
    var showPicker by remember { mutableStateOf(false) }
    var showTrainer by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    fun updateExercise(index: Int, change: (EditorExercise) -> EditorExercise) {
        exercises[index] = change(exercises[index])
    }

    fun save(start: Boolean) {
        if (exercises.isEmpty()) {
            Toast.makeText(context, "Please add at least one exercise", Toast.LENGTH_SHORT).show()
            return
        }
        saving = true
        scope.launch {
            val id = repository.createWorkout(
                date, time, createdAt,
                exercises.map { ex -> DraftExercise(ex.exerciseId, ex.name, ex.url, ex.sets.map { it.set }) },
                start,
            )
            saving = false
            if (start) {
                onStarted(id)
            } else {
                Toast.makeText(context, "Workout saved!", Toast.LENGTH_SHORT).show()
                onSaved()
            }
        }
    }

    Scaffold(
        topBar = { GymTopBar("💪 Log Workout", onBack = onBack) },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { showPicker = true }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Add, null); Text(" Exercise")
                        }
                        OutlinedButton(onClick = { showTrainer = true }, modifier = Modifier.weight(1f)) {
                            Text("📋 Trainer msg")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { save(false) }, enabled = !saving, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Save, null); Text(if (saving) " Saving..." else " Save")
                        }
                        Button(onClick = { save(true) }, enabled = !saving, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.PlayArrow, null); Text(if (saving) " Saving..." else " Start")
                        }
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier
                .padding(padding)
                .fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("📅 $date")
                    Text("⏰ $time")
                }
            }
            item { Text("Exercises", style = MaterialTheme.typography.titleLarge) }
            if (exercises.isEmpty()) {
                item { Text("No exercises added yet", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            itemsIndexed(exercises, key = { _, ex -> ex.key }) { exIndex, exercise ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(exercise.name, style = MaterialTheme.typography.titleMedium)
                                if (exercise.isUnmatched) {
                                    Text("Not in library", style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error)
                                }
                                if (exercise.url.isNotBlank()) {
                                    TextButton(onClick = { uriHandler.openUri(exercise.url) }) { Text("📹 View Video") }
                                }
                            }
                            IconButton(onClick = { exercises.removeAt(exIndex) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Remove exercise")
                            }
                        }
                        exercise.sets.forEachIndexed { setIndex, editorSet ->
                            HorizontalDivider()
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Set ${setIndex + 1}", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                IconButton(onClick = {
                                    updateExercise(exIndex) { it.copy(sets = it.sets.filterIndexed { i, _ -> i != setIndex }) }
                                }) { Icon(Icons.Default.Delete, contentDescription = "Delete set") }
                            }
                            SetValueFields(
                                key = editorSet.key,
                                weight = editorSet.set.weight,
                                reps = editorSet.set.reps,
                                notes = editorSet.set.notes,
                                notesPlaceholder = "e.g., negatives, RPE",
                                onChange = { w, r, n ->
                                    updateExercise(exIndex) { ex ->
                                        ex.copy(sets = ex.sets.map {
                                            if (it.key == editorSet.key) it.copy(set = it.set.copy(weight = w, reps = r, notes = n)) else it
                                        })
                                    }
                                },
                            )
                        }
                        TextButton(onClick = {
                            updateExercise(exIndex) { it.copy(sets = it.sets + EditorSet(newKey(), ParsedSet())) }
                        }) { Icon(Icons.Default.Add, null); Text(" Add Set") }
                    }
                }
            }
            item { Spacer(Modifier.heightIn(min = 8.dp)) }
        }
    }

    if (showPicker) {
        ExercisePickerDialog(
            repository = repository,
            onSelect = { ex ->
                exercises += EditorExercise(newKey(), ex.id, ex.name, ex.url, emptyList())
                showPicker = false
            },
            onClose = { showPicker = false },
        )
    }
    if (showTrainer) {
        TrainerMessageDialog(
            repository = repository,
            onParsed = { parsed ->
                exercises += parsed
                showTrainer = false
            },
            onClose = { showTrainer = false },
        )
    }
}

@Composable
private fun ExercisePickerDialog(
    repository: GymRepository,
    onSelect: (ExerciseEntity) -> Unit,
    onClose: () -> Unit,
) {
    val all by repository.exercises.collectAsStateWithLifecycle(initialValue = null)
    var search by remember { mutableStateOf("") }
    val filtered = all.orEmpty().filter { search.isBlank() || it.name.contains(search.trim(), ignoreCase = true) }

    FullScreenDialog(title = "Select Exercise", onClose = onClose) {
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Search exercises...") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        )
        when {
            all == null -> Box16 { CircularProgressIndicator() }
            filtered.isEmpty() -> Box16 { Text("No exercises found") }
            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(filtered, key = { it.id }) { exercise ->
                    ListItem(
                        headlineContent = { Text(exercise.name) },
                        trailingContent = { if (exercise.isCustom) AssistChip(onClick = { onSelect(exercise) }, label = { Text("Custom") }) },
                        modifier = Modifier.clickable { onSelect(exercise) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TrainerMessageDialog(
    repository: GymRepository,
    onParsed: (List<EditorExercise>) -> Unit,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    FullScreenDialog(title = "📋 Parse Trainer Message", onClose = onClose) {
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = {
                    Text("Paste trainer's message here...\n\nExample:\n1. Подтягивания с резиной 1*12, без резинки 2*макс\n2. Жим гантелей сидя 4*15,12,12,12")
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 220.dp),
            )
            Button(
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy && text.isNotBlank(),
                onClick = {
                    busy = true
                    error = ""
                    scope.launch {
                        val parsed = parseTrainerMessage(text, repository.libraryForMatching())
                        busy = false
                        if (parsed.isEmpty()) {
                            error = "Could not parse any exercises. Check the format."
                        } else {
                            val unmatched = parsed.filter { it.isUnmatched }
                            repository.saveImportErrors(unmatched)
                            if (unmatched.isNotEmpty()) {
                                Toast.makeText(
                                    context,
                                    "${unmatched.size} exercises were not found in the library",
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                            onParsed(parsed.map { p ->
                                EditorExercise(
                                    key = newKey(),
                                    exerciseId = p.exerciseId,
                                    name = p.name,
                                    url = p.url,
                                    sets = p.sets.map { EditorSet(newKey(), it) },
                                    isUnmatched = p.isUnmatched,
                                )
                            })
                        }
                    }
                },
            ) { Text(if (busy) "Parsing..." else "Parse & Add") }
            if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
            Card(Modifier.fillMaxWidth()) {
                Text(
                    "📝 Format:\n1. Exercise name 4*15,12,10,8\n2. Another exercise 3*20\n3. Exercise 1*макс, 2*8\nСет: exercise A 3*10 + exercise B 3*12",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }
    }
}

@Composable
private fun Box16(content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.Box(Modifier.padding(16.dp)) { content() }
}

@Composable
private fun FullScreenDialog(title: String, onClose: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, top = 8.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
                }
                content()
            }
        }
    }
}
