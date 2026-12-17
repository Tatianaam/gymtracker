package com.tatiana.gymtracker.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.ui.zIndex
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tatiana.gymtracker.data.GymRepository
import com.tatiana.gymtracker.data.PastExecution
import com.tatiana.gymtracker.data.SetEntity
import com.tatiana.gymtracker.data.WorkoutWithExercises
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private sealed interface Loadable {
    data object Loading : Loadable
    data class Loaded(val value: WorkoutWithExercises?) : Loadable
}

@Composable
fun CurrentWorkoutScreen(
    repository: GymRepository,
    workoutId: String,
    showStartPrompt: Boolean,
    onExit: () -> Unit,
) {
    val flow = remember(workoutId) {
        repository.observeWorkout(workoutId).map<WorkoutWithExercises?, Loadable> { Loadable.Loaded(it) }
    }
    val state by flow.collectAsStateWithLifecycle(initialValue = Loadable.Loading)
    var everLoaded by remember { mutableStateOf(false) }

    LaunchedEffect(workoutId) { repository.refreshNotification(workoutId) }

    when (val s = state) {
        Loadable.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        is Loadable.Loaded -> {
            val data = s.value
            if (data == null) {
                // A finished workout with nothing logged is cleaned up right away.
                if (everLoaded) LaunchedEffect(Unit) { onExit() }
                else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Workout not found.") }
            } else {
                SideEffect { everLoaded = true }
                WorkoutRunner(repository, data, showStartPrompt, onExit)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkoutRunner(
    repository: GymRepository,
    data: WorkoutWithExercises,
    showStartPrompt: Boolean,
    onExit: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    val workout = data.workout
    val exercises = data.orderedExercises
    val currentIndex = workout.currentExerciseIndex
    val current = exercises.getOrNull(currentIndex)
    val sets = current?.orderedSets.orEmpty()
    val activeSet = workout.activeSetIndex
    val restStart = workout.restStartedAt
    val setStart = workout.setTimerStartedAt
    val paused = workout.pausedAt != null
    val ticking by rememberNow(ticking = !paused && (restStart != null || setStart != null))
    // While paused, timers show the time at which they were paused.
    val now = workout.pausedAt ?: ticking
    var confirmStop by remember { mutableStateOf(false) }
    var showAllExercises by remember { mutableStateOf(false) }
    var promptVisible by rememberSaveable { mutableStateOf(showStartPrompt) }
    val showPrompt = promptVisible && restStart == null && setStart == null && !workout.complete && current != null

    val history by remember(current?.exercise?.exerciseId, current?.exercise?.name) {
        repository.observeLastExecutions(current?.exercise?.exerciseId, current?.exercise?.name.orEmpty())
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    if (workout.complete) {
        LaunchedEffect(Unit) {
            delay(1200)
            onExit()
        }
    }

    // Index of a finished exercise being fixed, or null when showing the current one.
    var pastRequest by rememberSaveable(workout.id) { mutableStateOf<Int?>(null) }
    val pastIndex = pastRequest?.takeIf { it in 0 until currentIndex && !workout.complete }
    val past = pastIndex?.let { exercises.getOrNull(it) }

    BackHandler(enabled = past != null) { pastRequest = null }

    // Sets other than the active one are shown as one row; tapping opens them.
    val openSets = remember(workout.id) { mutableStateListOf<Long>() }

    val showRest = restStart != null && !workout.complete && !showPrompt && current != null && past == null

    // Keep the rest timer, or else the active set, in view.
    val listState = rememberLazyListState()
    val exerciseItem = if (currentIndex > 0) 1 else 0
    val firstSetItem = exerciseItem + 1 + (if (showRest) 1 else 0)
    LaunchedEffect(currentIndex, activeSet, showRest, pastIndex) {
        when {
            past != null -> listState.scrollToItem(0)
            showRest -> listState.animateScrollToItem(exerciseItem)
            current != null && sets.isNotEmpty() ->
                listState.animateScrollToItem(firstSetItem + activeSet.coerceAtMost(sets.size - 1))
        }
    }

    Scaffold(
        topBar = {
            CompactTopBar(onExit)
        },
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (past != null) {
                pastExerciseItems(
                    past = past,
                    pastIndex = pastIndex!!,
                    currentName = current?.exercise?.name.orEmpty(),
                    onPrevious = { pastRequest = pastIndex!! - 1 },
                    onBackToCurrent = { pastRequest = null },
                    onValues = { setId, w, r, n -> scope.launch { repository.updatePastSetValues(workout.id, setId, w, r, n) } },
                    onDuration = { setId, d -> scope.launch { repository.updatePastSetDuration(workout.id, setId, d) } },
                )
                return@LazyColumn
            }
            if (currentIndex > 0) {
                item {
                    PreviousRow(exercises.take(currentIndex).map { it.exercise.name }) { pastRequest = it }
                }
            }
            if (current == null) {
                item { Text("No exercises in this workout.") }
            } else {
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Current exercise", style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(current.exercise.name, style = MaterialTheme.typography.headlineSmall,
                                    modifier = Modifier.weight(1f))
                                Text("${sets.size} sets", fontWeight = FontWeight.Bold)
                            }
                            Row {
                                if (current.exercise.url.isNotBlank()) {
                                    TextButton(onClick = { uriHandler.openUri(current.exercise.url) }) { Text("📹 View Video") }
                                }
                            }
                            HistoryHints(history)
                        }
                    }
                }
                if (showRest && restStart != null) {
                    item {
                        RestTimerRow(elapsedSeconds = (now - restStart) / 1000, paused = paused) {
                            scope.launch {
                                if (paused) repository.resumeWorkout(workout.id) else repository.startNextSet(workout.id)
                            }
                        }
                    }
                } else if (paused) {
                    item {
                        Card(
                            Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        ) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("Workout paused", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                Button(onClick = { scope.launch { repository.resumeWorkout(workout.id) } }) { Text("Resume") }
                            }
                        }
                    }
                }
                items(sets, key = { it.id }) { set ->
                    val index = sets.indexOf(set)
                    SetCard(
                        set = set,
                        index = index,
                        isActive = index == activeSet && !workout.complete,
                        isDone = index < activeSet || workout.complete,
                        expanded = set.id in openSets,
                        resting = restStart != null,
                        onToggleExpanded = { if (!openSets.remove(set.id)) openSets.add(set.id) },
                        runningSince = if (index == activeSet) setStart else null,
                        now = now,
                        onValues = { w, r, n -> scope.launch { repository.updateSetValuesInWorkout(workout.id, set.id, w, r, n) } },
                        onDuration = { d -> scope.launch { repository.updateSetDuration(set.id, d) } },
                        onToggleTimer = { scope.launch { repository.toggleSetTimer(workout.id) } },
                        onFinish = { scope.launch { repository.finishSet(workout.id, index) } },
                        onDelete = { scope.launch { repository.deleteSet(workout.id, index) } },
                    )
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { scope.launch { repository.addSet(workout.id) } }) {
                            Icon(Icons.Default.Add, null); Text(" Add Set")
                        }
                        if (sets.isEmpty()) {
                            Button(onClick = { scope.launch { repository.skipExercise(workout.id) } }) {
                                Text(if (currentIndex < exercises.size - 1) "Next exercise" else "Finish workout")
                            }
                        }
                    }
                }
            }
            if (current != null && !workout.complete) {
                item { UpNextLine(exercises.getOrNull(currentIndex + 1)?.exercise?.name) }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            scope.launch {
                                if (paused) repository.resumeWorkout(workout.id) else repository.pauseWorkout(workout.id)
                            }
                        }) {
                            Icon(if (paused) Icons.Default.PlayArrow else Icons.Default.Pause, null)
                            Text(if (paused) " Resume" else " Pause")
                        }
                        OutlinedButton(
                            onClick = { confirmStop = true },
                            colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error,
                            ),
                        ) {
                            Icon(Icons.Default.Stop, null); Text(" Stop")
                        }
                        OutlinedButton(onClick = { showAllExercises = true }) {
                            Icon(Icons.AutoMirrored.Filled.List, null); Text(" All")
                        }
                    }
                }
            }
        }
    }

    if (showAllExercises) {
        AllExercisesPopup(
            exercises = exercises,
            currentIndex = currentIndex,
            onReorder = { ids -> scope.launch { repository.reorderRemainingExercises(workout.id, ids) } },
            onClose = { showAllExercises = false },
        )
    }

    if (confirmStop) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text("Stop the workout?") },
            text = { Text("Only the sets you finished are saved. Unfinished sets and the exercises after this one are removed.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmStop = false
                    scope.launch { repository.stopWorkout(workout.id) }
                }) { Text("Stop workout") }
            },
            dismissButton = { TextButton(onClick = { confirmStop = false }) { Text("Cancel") } },
        )
    }

    if (showPrompt) {
        Overlay {
            Text("Ready to start?", style = MaterialTheme.typography.headlineSmall)
            Text("Your first set is ready.")
            Button(onClick = {
                promptVisible = false
                scope.launch { repository.startNextSet(workout.id) }
            }, modifier = Modifier.fillMaxWidth()) { Text("▶️ Start First Set") }
            TextButton(onClick = onExit) { Text("Back to Dashboard") }
        }
    }
    if (workout.complete) {
        Overlay {
            Text("✓ Workout Complete", style = MaterialTheme.typography.headlineSmall)
            Text("Workout saved")
            Button(onClick = onExit) { Text("Back to Dashboard") }
        }
    }
}

private val BrightRed = Color(0xFFFF1A1A)

/**
 * Popup in the middle of the screen with every exercise of the workout.
 * Closes when you tap outside it or swipe it away. Exercises not finished yet can be
 * reordered by dragging their ≡ handle.
 */
@Composable
private fun AllExercisesPopup(
    exercises: List<com.tatiana.gymtracker.data.WorkoutExerciseWithSets>,
    currentIndex: Int,
    onReorder: (remainingIds: List<Long>) -> Unit,
    onClose: () -> Unit,
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose) {
        var drag by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
        val density = androidx.compose.ui.platform.LocalDensity.current
        val closeDistance = with(density) { 120.dp.toPx() }
        val rowHeight = 48.dp
        val rowHeightPx = with(density) { rowHeight.toPx() }

        // Working copy of the order while dragging; reset whenever the saved order changes.
        val savedIds = exercises.map { it.exercise.id }
        var order by remember(savedIds) { mutableStateOf(exercises) }
        var draggingId by remember { mutableStateOf<Long?>(null) }
        var dragOffset by remember { mutableStateOf(0f) }

        Card(
            Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    translationX = drag.x
                    translationY = drag.y
                    alpha = (1f - drag.getDistance() / (closeDistance * 2)).coerceIn(0.3f, 1f)
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragEnd = {
                            if (drag.getDistance() > closeDistance) onClose() else drag = androidx.compose.ui.geometry.Offset.Zero
                        },
                        onDragCancel = { drag = androidx.compose.ui.geometry.Offset.Zero },
                    ) { change, amount ->
                        change.consume()
                        drag += amount
                    }
                },
            shape = RoundedCornerShape(24.dp),
        ) {
            Column(Modifier.padding(20.dp)) {
                Text("All exercises", style = MaterialTheme.typography.titleMedium)
                if (currentIndex < order.size - 1) {
                    Text("Drag ≡ to change the order", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(8.dp))
                order.forEachIndexed { i, ex ->
                    val id = ex.exercise.id
                    val movable = i >= currentIndex
                    val isDragging = draggingId == id
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(rowHeight)
                            .zIndex(if (isDragging) 1f else 0f)
                            .graphicsLayer { translationY = if (isDragging) dragOffset else 0f }
                            .background(
                                if (isDragging) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                                RoundedCornerShape(12.dp),
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            when {
                                i < currentIndex -> "✓"
                                i == currentIndex -> "▶"
                                else -> "${i + 1}."
                            },
                            modifier = Modifier.width(28.dp).padding(start = 4.dp),
                            color = if (i == currentIndex) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            ex.exercise.name,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (i == currentIndex) FontWeight.Bold else FontWeight.Normal,
                        )
                        Text("${ex.sets.size} sets", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (movable) {
                            Icon(
                                Icons.Default.DragHandle,
                                contentDescription = "Drag to reorder",
                                modifier = Modifier
                                    .padding(start = 8.dp)
                                    .size(32.dp)
                                    .padding(4.dp)
                                    .pointerInput(id) {
                                        detectDragGestures(
                                            onDragStart = { draggingId = id; dragOffset = 0f },
                                            onDragEnd = {
                                                draggingId = null
                                                dragOffset = 0f
                                                val newIds = order.drop(currentIndex).map { it.exercise.id }
                                                if (newIds != savedIds.drop(currentIndex)) onReorder(newIds)
                                            },
                                            onDragCancel = { draggingId = null; dragOffset = 0f; order = exercises },
                                        ) { change, amount ->
                                            change.consume()
                                            dragOffset += amount.y
                                            val from = order.indexOfFirst { it.exercise.id == id }
                                            val to = when {
                                                dragOffset > rowHeightPx / 2 && from < order.size - 1 -> from + 1
                                                dragOffset < -rowHeightPx / 2 && from > currentIndex -> from - 1
                                                else -> from
                                            }
                                            if (to != from) {
                                                order = order.toMutableList().apply { add(to, removeAt(from)) }
                                                dragOffset += if (to > from) -rowHeightPx else rowHeightPx
                                            }
                                        }
                                    },
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Spacer(Modifier.width(40.dp))
                        }
                    }
                }
            }
        }
    }
}

/** Slim top bar: the title is about the size of the Exit button. */
@Composable
private fun CompactTopBar(onExit: () -> Unit) {
    Surface {
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(44.dp)
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("▶️ Current Workout", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = onExit) { Text("Exit") }
        }
    }
}

/** Bright green for the one button to press now ("Start next set", or "Finish set" while the set runs). */
private val GoGreen = Color(0xFF00C853)

@Composable
private fun goButtonColors() = androidx.compose.material3.ButtonDefaults.buttonColors(
    containerColor = GoGreen,
    contentColor = Color.White,
)

/** Rest time (red) and "Start next set", as two boxes of the same size side by side. */
@Composable
private fun RestTimerRow(elapsedSeconds: Long, paused: Boolean, onStartNext: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val boxModifier = Modifier.height(80.dp)
    // Bright red numbers (gray while paused), the same in light and dark mode.
    val red = if (paused) MaterialTheme.colorScheme.outline else BrightRed
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            shape = shape,
            color = red.copy(alpha = 0.10f),
            contentColor = red,
            border = BorderStroke(2.dp, red),
            modifier = boxModifier.weight(1f),
        ) {
            Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(if (paused) "Rest · paused" else "Rest", style = MaterialTheme.typography.labelLarge)
                Text(formatSeconds(elapsedSeconds), fontSize = 40.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
        Button(onClick = onStartNext, shape = shape, modifier = boxModifier.weight(1f), colors = goButtonColors()) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Text(
                    if (paused) "Resume" else "Start next set",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun SetCard(
    set: SetEntity,
    index: Int,
    isActive: Boolean,
    isDone: Boolean,
    expanded: Boolean,
    onToggleExpanded: (() -> Unit)?,
    /** True during rest: "Finish set" is then pale, since "Start next set" is the next step. */
    resting: Boolean = false,
    runningSince: Long?,
    now: Long,
    onValues: (Double, Int, String) -> Unit,
    onDuration: (Int) -> Unit,
    onToggleTimer: () -> Unit,
    onFinish: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    val liveDuration = set.duration + if (runningSince != null) ((now - runningSince) / 1000).toInt().coerceAtLeast(0) else 0
    if (!isActive && !expanded && onToggleExpanded != null) {
        // Closed: one row with just the set number.
        Card(Modifier.fillMaxWidth().clickable(onClick = onToggleExpanded)) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Set ${index + 1}", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (isDone) Icon(Icons.Default.Check, "Finished", tint = MaterialTheme.colorScheme.primary)
                Icon(Icons.Default.ExpandMore, "Open")
            }
        }
        return
    }
    Card(
        Modifier.fillMaxWidth(),
        border = if (isActive) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        colors = if (isActive) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
        else CardDefaults.cardColors(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = if (!isActive && onToggleExpanded != null) Modifier.clickable(onClick = onToggleExpanded) else Modifier,
            ) {
                Text("Set ${index + 1}", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (!isActive && onToggleExpanded != null) Icon(Icons.Default.ExpandLess, "Close")
                if (isActive) {
                    FilledTonalButton(
                        onClick = onToggleTimer,
                        colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(contentColor = BrightRed),
                    ) {
                        Icon(if (runningSince != null) Icons.Default.Pause else Icons.Default.PlayArrow, null)
                        Text(" ${formatSeconds(liveDuration.toLong())}")
                    }
                }
            }
            SetValueFields(
                key = set.id,
                weight = set.weight,
                reps = set.reps,
                notes = set.notes,
                notesPlaceholder = "Notes (optional)",
                onChange = onValues,
                target = set.target,
                extra = { modifier ->
                    var durationText by remember(set.id, set.duration) { mutableStateOf(set.duration.toString()) }
                    OutlinedTextField(
                        value = if (runningSince != null) liveDuration.toString() else durationText,
                        onValueChange = { value ->
                            durationText = value.filter(Char::isDigit)
                            onDuration(durationText.toIntOrNull() ?: 0)
                        },
                        readOnly = runningSince != null,
                        label = { Text("Duration (s)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = modifier,
                    )
                },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onDelete != null) {
                    OutlinedButton(onClick = onDelete) { Icon(Icons.Default.Delete, null); Text(" Delete Set") }
                }
                when {
                    isActive && resting -> OutlinedButton(
                        onClick = onFinish,
                        modifier = Modifier.weight(1f),
                        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        ),
                    ) {
                        Icon(Icons.Default.Check, null); Text(" Finish Set")
                    }
                    isActive -> Button(
                        onClick = onFinish,
                        modifier = Modifier.weight(1f).height(52.dp),
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                            containerColor = BrightRed,
                            contentColor = Color.White,
                        ),
                    ) {
                        Icon(Icons.Default.Check, null); Text(" Finish Set", fontWeight = FontWeight.Bold)
                    }
                    isDone -> Text("✓ Finished", modifier = Modifier.align(Alignment.CenterVertically),
                        color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun HistoryHints(history: List<PastExecution>) {
    if (history.isEmpty()) {
        Text("No previous set", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    history.forEachIndexed { index, execution ->
        Column {
            Text(if (index == 0) "Latest workout" else "Previous workout",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(execution.sets.joinToString("   ") { formatSetShort(it) }, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** A finished exercise opened from the "Previous" row: its sets can be edited, nothing else changes. */
private fun androidx.compose.foundation.lazy.LazyListScope.pastExerciseItems(
    past: com.tatiana.gymtracker.data.WorkoutExerciseWithSets,
    pastIndex: Int,
    currentName: String,
    onPrevious: () -> Unit,
    onBackToCurrent: () -> Unit,
    onValues: (setId: Long, weight: Double, reps: Int, notes: String) -> Unit,
    onDuration: (setId: Long, duration: Int) -> Unit,
) {
    item {
        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Fixing a previous exercise", style = MaterialTheme.typography.labelMedium)
                Text(past.exercise.name, style = MaterialTheme.typography.headlineSmall)
                Text("Changes are saved right away. Your timers keep running.",
                    style = MaterialTheme.typography.bodySmall)
                Button(onClick = onBackToCurrent, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Text("Back to $currentName", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (pastIndex > 0) {
                    OutlinedButton(onClick = onPrevious, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, null); Text(" Earlier exercise")
                    }
                }
            }
        }
    }
    val sets = past.orderedSets
    items(sets, key = { "past-${it.id}" }) { set ->
        SetCard(
            set = set,
            index = sets.indexOf(set),
            isActive = false,
            isDone = true,
            expanded = true,
            onToggleExpanded = null,
            runningSince = null,
            now = 0L,
            onValues = { w, r, n -> onValues(set.id, w, r, n) },
            onDuration = { d -> onDuration(set.id, d) },
            onToggleTimer = {},
            onFinish = {},
            onDelete = null,
        )
    }
}

/** One line at the bottom: the next exercise, or that this is the last one. */
@Composable
private fun UpNextLine(nextName: String?) {
    Column {
        HorizontalDivider()
        Row(
            Modifier.padding(top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            if (nextName != null) {
                Text("Up next:", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(nextName, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                Text("Last exercise", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** "Previous" and the finished exercises on one line; tapping one opens it for fixing. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreviousRow(names: List<String>, onOpen: (Int) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Previous:", style = MaterialTheme.typography.titleSmall)
        names.forEachIndexed { index, name ->
            SuggestionChip(onClick = { onOpen(index) }, label = { Text(name) })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NameQueue(title: String, names: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            names.forEach { SuggestionChip(onClick = {}, label = { Text(it) }) }
        }
    }
}

@Composable
private fun Overlay(content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.5f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Card(Modifier.padding(32.dp)) {
            Column(
                Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) { content() }
        }
    }
}
