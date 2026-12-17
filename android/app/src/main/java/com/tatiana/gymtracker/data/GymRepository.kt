package com.tatiana.gymtracker.data

import android.content.Context
import androidx.room.withTransaction
import com.tatiana.gymtracker.parse.LibraryExercise
import com.tatiana.gymtracker.parse.ParsedSet
import com.tatiana.gymtracker.parse.ParsedTrainerExercise
import com.tatiana.gymtracker.parse.TelegramExercise
import com.tatiana.gymtracker.timer.TimerNotifier
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** An exercise being planned in the workout editor (not saved yet). */
data class DraftExercise(
    val exerciseId: String?,
    val name: String,
    val url: String,
    val sets: List<ParsedSet>,
)

data class PastExecution(val completedAt: Long, val sets: List<ParsedSet>)

data class ImportResult(val added: Int, val skippedDuplicates: Int)

class GymRepository(
    private val context: Context,
    private val db: GymDatabase,
) {
    private val dao = db.dao()
    private val backup = Backup(db)

    companion object {
        /** How many executions of each exercise are kept; older ones are deleted. */
        const val EXECUTIONS_KEPT = 30

        fun exerciseKey(exerciseId: String?, name: String): String =
            if (!exerciseId.isNullOrBlank()) "id:$exerciseId" else "name:${name.trim().lowercase()}"
    }

    // ---------- Profile ----------

    val profile: Flow<ProfileEntity?> = dao.observeProfile()

    suspend fun saveProfile(height: Int, weight: Int, age: Int) =
        dao.upsertProfile(ProfileEntity(height = height, weight = weight, age = age))

    // ---------- Exercise library ----------

    val exercises: Flow<List<ExerciseEntity>> = dao.observeExercises()

    suspend fun libraryForMatching(): List<LibraryExercise> =
        dao.allExercises().map { LibraryExercise(it.id, it.name, it.url) }

    /** Adds exercises from a Telegram list. Names already in the library are skipped. */
    suspend fun importTelegramExercises(items: List<TelegramExercise>): ImportResult {
        val now = System.currentTimeMillis()
        return addToLibrary(items.map {
            ExerciseEntity(UUID.randomUUID().toString(), it.name, it.url, isCustom = true, createdAt = now)
        })
    }

    /**
     * Imports the JSON file made by scripts/export-firestore.cjs:
     * {"exercises": [{"id", "name", "url", "createdAt"}]}
     */
    suspend fun importExerciseBackup(json: String): ImportResult {
        val root = JSONObject(json)
        val array = root.getJSONArray("exercises")
        val now = System.currentTimeMillis()
        val items = (0 until array.length()).mapNotNull { index ->
            val item = array.getJSONObject(index)
            val name = item.optString("name").trim()
            if (name.isEmpty()) return@mapNotNull null
            ExerciseEntity(
                id = item.optString("id").ifBlank { UUID.randomUUID().toString() },
                name = name,
                url = item.optString("url"),
                isCustom = true,
                createdAt = item.optLong("createdAt", now),
            )
        }
        return addToLibrary(items)
    }

    private suspend fun addToLibrary(items: List<ExerciseEntity>): ImportResult = db.withTransaction {
        val existing = dao.allExercises()
        val seenNames = existing.map { it.name.lowercase() }.toMutableSet()
        val seenIds = existing.map { it.id }.toMutableSet()
        val toInsert = items.filter { item ->
            val fresh = item.id !in seenIds && seenNames.add(item.name.lowercase())
            if (fresh) seenIds += item.id
            fresh
        }
        dao.insertExercises(toInsert)
        ImportResult(added = toInsert.size, skippedDuplicates = items.size - toInsert.size)
    }

    suspend fun saveImportErrors(unmatched: List<ParsedTrainerExercise>) {
        if (unmatched.isEmpty()) return
        val now = System.currentTimeMillis()
        val date = dateFormat().format(Date(now))
        dao.insertImportErrors(unmatched.map {
            ImportErrorEntity(originalName = it.originalName, repsInfo = it.repsInfo, workoutDate = date, createdAt = now)
        })
    }

    // ---------- Backup ----------

    suspend fun exportBackup(): String = backup.export()

    /** Replaces all data with the backup's; any running timer is cleared. */
    suspend fun restoreBackup(json: String): Backup.Summary {
        val summary = backup.restore(json)
        TimerNotifier.update(context, null)
        return summary
    }

    // ---------- Workouts ----------

    /** Latest workout, if it can still be continued. */
    val continuableWorkout: Flow<WorkoutEntity?> = dao.observeLatestWorkout().map { latest ->
        latest?.takeIf {
            !it.complete && (it.status == WorkoutStatus.PLANNED || it.status == WorkoutStatus.IN_PROGRESS)
        }
    }

    suspend fun recentWorkouts(limit: Int = 3): List<WorkoutWithExercises> = dao.recentWorkouts(limit)

    fun observeWorkout(id: String): Flow<WorkoutWithExercises?> = dao.observeWorkoutWithExercises(id)

    fun observeLastExecutions(exerciseId: String?, name: String, limit: Int = 2): Flow<List<PastExecution>> =
        dao.observeExecutions(exerciseKey(exerciseId, name), limit).map { list ->
            list.map { PastExecution(it.completedAt, setsFromJson(it.setsJson)) }
        }

    /**
     * Fills empty weights from the last execution of the same exercise (see [alignWeights]).
     * Reps and weights already filled in are kept.
     */
    suspend fun withLastWeights(exerciseId: String?, name: String, sets: List<ParsedSet>): List<ParsedSet> {
        if (sets.isEmpty()) return sets
        val last = dao.latestExecution(exerciseKey(exerciseId, name)) ?: return sets
        val weights = alignWeights(setsFromJson(last.setsJson).map { it.weight }, sets.size)
        return sets.mapIndexed { i, set -> if (set.weight == 0.0) set.copy(weight = weights[i]) else set }
    }

    /**
     * Deletes a workout with its sets and the history it created, so a test or unfinished
     * workout doesn't affect next time's weights.
     */
    suspend fun deleteWorkout(workoutId: String) {
        val wasTiming = dao.getWorkoutWithExercises(workoutId)?.workout?.let {
            it.restStartedAt != null || it.setTimerStartedAt != null
        } ?: false
        db.withTransaction {
            dao.deleteExecutionsForWorkout(workoutId)
            dao.deleteWorkout(workoutId)
        }
        if (wasTiming) TimerNotifier.update(context, null)
    }

    /** Saves a new workout; returns its id. */
    suspend fun createWorkout(
        date: String,
        time: String,
        createdAt: Long,
        exercises: List<DraftExercise>,
        start: Boolean,
    ): String {
        val id = "workout_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}"
        db.withTransaction {
            dao.insertWorkout(
                WorkoutEntity(
                    id = id,
                    date = date,
                    time = time,
                    createdAt = createdAt,
                    status = if (start) WorkoutStatus.IN_PROGRESS else WorkoutStatus.PLANNED,
                    complete = false,
                )
            )
            exercises.forEachIndexed { position, exercise ->
                val weId = dao.insertWorkoutExercise(
                    WorkoutExerciseEntity(
                        workoutId = id,
                        position = position,
                        exerciseId = exercise.exerciseId,
                        name = exercise.name,
                        url = exercise.url,
                    )
                )
                val sets = withLastWeights(exercise.exerciseId, exercise.name, exercise.sets)
                dao.insertSets(sets.mapIndexed { setPosition, set ->
                    SetEntity(
                        workoutExerciseId = weId,
                        position = setPosition,
                        weight = set.weight,
                        reps = set.reps,
                        duration = set.duration,
                        notes = set.notes,
                        target = set.target,
                    )
                })
            }
        }
        return id
    }

    // ---------- Running a workout ----------
    // Every change re-reads the workout inside a transaction, then refreshes the timer notification.

    /**
     * Runs one change. A paused workout is resumed first (any action continues the workout),
     * unless [keepPaused].
     */
    private suspend fun mutate(
        workoutId: String,
        keepPaused: Boolean = false,
        block: suspend (WorkoutWithExercises, Long) -> Unit,
    ) {
        val now = System.currentTimeMillis()
        db.withTransaction {
            var workout = dao.getWorkoutWithExercises(workoutId) ?: return@withTransaction
            if (!keepPaused && workout.workout.pausedAt != null) {
                dao.updateWorkout(resumed(workout.workout, now))
                workout = dao.getWorkoutWithExercises(workoutId) ?: return@withTransaction
            }
            block(workout, now)
        }
        refreshNotification(workoutId)
    }

    /** Shifts the timers by the paused time, so they continue from where they stopped. */
    private fun resumed(w: WorkoutEntity, now: Long): WorkoutEntity {
        val pausedFor = now - (w.pausedAt ?: return w)
        return w.copy(
            pausedAt = null,
            restStartedAt = w.restStartedAt?.plus(pausedFor),
            setTimerStartedAt = w.setTimerStartedAt?.plus(pausedFor),
        )
    }

    /**
     * New order for the exercises that aren't finished yet ([remainingIds]: the current one
     * and those after it, in the new order). Finished exercises keep their places.
     * If another exercise lands in the current spot, it becomes current and starts at its
     * first set; the one moved away keeps the sets already done.
     */
    suspend fun reorderRemainingExercises(workoutId: String, remainingIds: List<Long>) =
        mutate(workoutId, keepPaused = true) { w, now ->
            if (w.workout.complete) return@mutate
            val ordered = w.orderedExercises
            val currentIndex = w.workout.currentExerciseIndex
            val remaining = ordered.drop(currentIndex)
            // Only a reordering of exactly the remaining exercises is accepted.
            if (remainingIds.toSet() != remaining.map { it.exercise.id }.toSet() || remainingIds.size != remaining.size) {
                return@mutate
            }
            val oldCurrentId = remaining.firstOrNull()?.exercise?.id
            val currentChanges = oldCurrentId != null && remainingIds.first() != oldCurrentId
            if (currentChanges) commitSetTimer(w, now)

            ordered.take(currentIndex).forEachIndexed { i, ex -> dao.updateWorkoutExercisePosition(ex.exercise.id, i) }
            remainingIds.forEachIndexed { i, id -> dao.updateWorkoutExercisePosition(id, currentIndex + i) }

            if (currentChanges) {
                dao.updateWorkout(w.workout.copy(activeSetIndex = 0, setTimerStartedAt = null))
            }
        }

    /** Freezes the timers; the notification and the rest vibration go away until resumed. */
    suspend fun pauseWorkout(workoutId: String) = mutate(workoutId, keepPaused = true) { w, now ->
        if (w.workout.pausedAt == null && !w.workout.complete) dao.updateWorkout(w.workout.copy(pausedAt = now))
    }

    suspend fun resumeWorkout(workoutId: String) = mutate(workoutId) { _, _ -> }

    /**
     * Ends the workout now, keeping only finished sets: the unfinished sets of the current
     * exercise and all later exercises are removed. A workout with nothing finished is deleted.
     */
    suspend fun stopWorkout(workoutId: String) = mutate(workoutId, keepPaused = true) { w, now ->
        if (w.workout.complete) return@mutate
        val exercises = w.orderedExercises
        val currentIndex = w.workout.currentExerciseIndex
        val current = exercises.getOrNull(currentIndex)
        if (current != null) {
            val finished = current.orderedSets.take(w.workout.activeSetIndex)
            current.orderedSets.drop(w.workout.activeSetIndex).forEach { dao.deleteSet(it.id) }
            if (finished.isEmpty()) dao.deleteWorkoutExercise(current.exercise.id)
            else saveExecution(w.workout.id, current.exercise, finished.map { it.toParsed() }, now)
        }
        exercises.drop(currentIndex + 1).forEach { dao.deleteWorkoutExercise(it.exercise.id) }
        dao.updateWorkout(
            w.workout.copy(
                restStartedAt = null,
                setTimerStartedAt = null,
                pausedAt = null,
                status = WorkoutStatus.COMPLETED,
                complete = true,
                completedAt = now,
            )
        )
        dao.deleteWorkoutsWithoutExecutions()
    }

    suspend fun refreshNotification(workoutId: String) {
        TimerNotifier.update(context, dao.getWorkoutWithExercises(workoutId))
    }

    /** Ends the rest and starts the active set's timer. */
    suspend fun startNextSet(workoutId: String) = mutate(workoutId) { w, now ->
        dao.updateWorkout(
            w.workout.copy(
                restStartedAt = null,
                setTimerStartedAt = w.workout.setTimerStartedAt ?: now,
                status = WorkoutStatus.IN_PROGRESS,
            )
        )
    }

    /** Pauses or resumes the active set's timer. */
    suspend fun toggleSetTimer(workoutId: String) = mutate(workoutId) { w, now ->
        val started = w.workout.setTimerStartedAt
        if (started != null) {
            commitSetTimer(w, now)
            dao.updateWorkout(w.workout.copy(setTimerStartedAt = null))
        } else {
            dao.updateWorkout(
                w.workout.copy(setTimerStartedAt = now, restStartedAt = null, status = WorkoutStatus.IN_PROGRESS)
            )
        }
    }

    suspend fun updateSetValues(setId: Long, weight: Double, reps: Int, notes: String) =
        dao.updateSetValues(setId, weight, reps, notes)

    suspend fun updateSetDuration(setId: Long, duration: Int) = dao.updateSetDuration(setId, duration)

    /** Weight typed into the notification; follows the same fill-in rule as the app. */
    suspend fun updateSetWeight(workoutId: String, setId: Long, weight: Double) = db.withTransaction {
        val old = dao.getWorkoutWithExercises(workoutId)
            ?.exercises?.flatMap { it.sets }?.firstOrNull { it.id == setId } ?: return@withTransaction
        dao.updateSetWeight(setId, weight)
        if (old.weight != weight) fillLaterWeights(workoutId, setId, weight)
    }

    /**
     * True when the exercise has been done before with some weight (in another workout).
     * Then its weights come from that history; otherwise weights you type fill the later sets.
     */
    suspend fun hasWeightHistory(exerciseId: String?, name: String, excludeWorkoutId: String? = null): Boolean {
        val key = exerciseKey(exerciseId, name)
        val last = if (excludeWorkoutId != null) dao.latestExecutionOutside(key, excludeWorkoutId)
        else dao.latestExecution(key)
        return last != null && setsFromJson(last.setsJson).any { it.weight > 0 }
    }

    /** Weight, reps or notes of a set during a workout. A new weight may fill later sets. */
    suspend fun updateSetValuesInWorkout(workoutId: String, setId: Long, weight: Double, reps: Int, notes: String) {
        val changed = db.withTransaction {
            val old = dao.getWorkoutWithExercises(workoutId)
                ?.exercises?.flatMap { it.sets }?.firstOrNull { it.id == setId } ?: return@withTransaction false
            dao.updateSetValues(setId, weight, reps, notes)
            if (old.weight != weight) fillLaterWeights(workoutId, setId, weight)
            old.weight != weight || old.reps != reps
        }
        // Keep the notification's "12 reps · weight 40" in step with the app.
        if (changed) refreshNotification(workoutId)
    }

    /**
     * For an exercise with no weight history: copies [weight] to the sets after [setId] that
     * aren't finished yet. Earlier and finished sets are never changed.
     */
    private suspend fun fillLaterWeights(workoutId: String, setId: Long, weight: Double) {
        val workout = dao.getWorkoutWithExercises(workoutId) ?: return
        val exercises = workout.orderedExercises
        val exIndex = exercises.indexOfFirst { ex -> ex.sets.any { it.id == setId } }
        if (exIndex < 0) return
        val exercise = exercises[exIndex]
        if (hasWeightHistory(exercise.exercise.exerciseId, exercise.exercise.name, workoutId)) return
        val sets = exercise.orderedSets
        val position = sets.indexOfFirst { it.id == setId }
        val firstUnfinished = when {
            !workout.workout.status.equals(WorkoutStatus.IN_PROGRESS) && !workout.workout.complete -> 0
            exIndex < workout.workout.currentExerciseIndex || workout.workout.complete -> sets.size
            exIndex == workout.workout.currentExerciseIndex -> workout.workout.activeSetIndex
            else -> 0
        }
        sets.forEachIndexed { i, set ->
            if (i > position && i >= firstUnfinished) dao.updateSetWeight(set.id, weight)
        }
    }

    suspend fun addSet(workoutId: String) = mutate(workoutId) { w, _ ->
        val current = w.orderedExercises.getOrNull(w.workout.currentExerciseIndex) ?: return@mutate
        dao.insertSet(SetEntity(workoutExerciseId = current.exercise.id, position = current.sets.size))
    }

    suspend fun finishSet(workoutId: String, setIndex: Int) = mutate(workoutId) { w, now ->
        if (setIndex != w.workout.activeSetIndex) return@mutate
        val current = w.orderedExercises.getOrNull(w.workout.currentExerciseIndex) ?: return@mutate
        val sets = commitSetTimer(w, now)
        if (setIndex < current.sets.size - 1) {
            dao.updateWorkout(
                w.workout.copy(
                    activeSetIndex = setIndex + 1,
                    restStartedAt = now,
                    setTimerStartedAt = null,
                    status = WorkoutStatus.IN_PROGRESS,
                )
            )
        } else {
            saveExecution(w.workout.id, current.exercise, sets, now)
            advanceExercise(w, now)
        }
    }

    /** "Finish set" from the notification. */
    suspend fun finishActiveSet(workoutId: String) {
        val workout = dao.getWorkoutWithExercises(workoutId)?.workout ?: return
        finishSet(workoutId, workout.activeSetIndex)
    }

    /** Moves on when the current exercise has no sets. */
    suspend fun skipExercise(workoutId: String) = mutate(workoutId) { w, now ->
        advanceExercise(w, now)
    }

    suspend fun deleteSet(workoutId: String, setIndex: Int) = mutate(workoutId) { w, now ->
        val current = w.orderedExercises.getOrNull(w.workout.currentExerciseIndex) ?: return@mutate
        val sets = current.orderedSets
        val target = sets.getOrNull(setIndex) ?: return@mutate
        val active = w.workout.activeSetIndex

        dao.deleteSet(target.id)
        val remaining = sets.filterIndexed { index, _ -> index != setIndex }
        remaining.forEachIndexed { position, set -> dao.updateSetPosition(set.id, position) }

        when {
            setIndex != active -> {
                if (setIndex < active) dao.updateWorkout(w.workout.copy(activeSetIndex = active - 1))
            }
            // The active set was deleted: behave like the web app.
            setIndex < sets.size - 1 -> dao.updateWorkout(
                w.workout.copy(restStartedAt = now, setTimerStartedAt = null)
            )
            else -> {
                if (remaining.isNotEmpty()) {
                    saveExecution(w.workout.id, current.exercise, remaining.map { it.toParsed() }, now)
                }
                advanceExercise(w, now)
            }
        }
    }

    /** True while this workout is still resting in the rest that started at [restStartedAt]. */
    suspend fun isResting(workoutId: String, restStartedAt: Long): Boolean {
        val workout = dao.getWorkoutWithExercises(workoutId)?.workout ?: return false
        return !workout.complete && workout.pausedAt == null && workout.restStartedAt == restStartedAt
    }

    // ---------- Fixing a previous exercise ----------
    // Edits to an exercise that is already finished also rewrite its saved execution,
    // so the history and next time's weights use the corrected numbers.

    suspend fun updatePastSetValues(workoutId: String, setId: Long, weight: Double, reps: Int, notes: String) =
        db.withTransaction {
            dao.updateSetValues(setId, weight, reps, notes)
            refreshExecutionForSet(workoutId, setId)
        }

    suspend fun updatePastSetDuration(workoutId: String, setId: Long, duration: Int) = db.withTransaction {
        dao.updateSetDuration(setId, duration)
        refreshExecutionForSet(workoutId, setId)
    }

    private suspend fun refreshExecutionForSet(workoutId: String, setId: Long) {
        val workout = dao.getWorkoutWithExercises(workoutId) ?: return
        val exercise = workout.exercises.firstOrNull { ex -> ex.sets.any { it.id == setId } } ?: return
        dao.updateExecutionSets(
            workoutId,
            exerciseKey(exercise.exercise.exerciseId, exercise.exercise.name),
            setsToJson(exercise.orderedSets.map { it.toParsed() }),
        )
    }

    /** Goes to the next exercise (with a rest), or completes the workout after the last one. */
    private suspend fun advanceExercise(w: WorkoutWithExercises, now: Long) {
        val next = w.workout.currentExerciseIndex + 1
        if (next < w.exercises.size) {
            dao.updateWorkout(
                w.workout.copy(
                    currentExerciseIndex = next,
                    activeSetIndex = 0,
                    restStartedAt = now,
                    setTimerStartedAt = null,
                    status = WorkoutStatus.IN_PROGRESS,
                    complete = false,
                )
            )
        } else {
            dao.updateWorkout(
                w.workout.copy(
                    restStartedAt = null,
                    setTimerStartedAt = null,
                    status = WorkoutStatus.COMPLETED,
                    complete = true,
                    completedAt = now,
                )
            )
            dao.deleteWorkoutsWithoutExecutions()
        }
    }

    /**
     * Adds the running set timer's time to the active set's duration.
     * Returns the current exercise's sets with that duration applied.
     */
    private suspend fun commitSetTimer(w: WorkoutWithExercises, now: Long): List<ParsedSet> {
        val current = w.orderedExercises.getOrNull(w.workout.currentExerciseIndex) ?: return emptyList()
        val sets = current.orderedSets
        val started = w.workout.setTimerStartedAt
        val active = sets.getOrNull(w.workout.activeSetIndex)
        if (started == null || active == null) return sets.map { it.toParsed() }
        val elapsed = ((now - started) / 1000).toInt().coerceAtLeast(0)
        val newDuration = active.duration + elapsed
        dao.updateSetDuration(active.id, newDuration)
        return sets.map { if (it.id == active.id) it.copy(duration = newDuration).toParsed() else it.toParsed() }
    }

    private suspend fun saveExecution(
        workoutId: String,
        exercise: WorkoutExerciseEntity,
        sets: List<ParsedSet>,
        now: Long,
    ) {
        if (sets.isEmpty()) return
        val key = exerciseKey(exercise.exerciseId, exercise.name)
        dao.insertExecution(
            ExecutionEntity(
                workoutId = workoutId,
                exerciseKey = key,
                exerciseId = exercise.exerciseId,
                exerciseName = exercise.name.trim(),
                completedAt = now,
                setsJson = setsToJson(sets),
            )
        )
        dao.pruneExecutions(key, EXECUTIONS_KEPT)
        dao.deleteWorkoutsWithoutExecutions()
    }

    private fun SetEntity.toParsed() = ParsedSet(weight, reps, duration, notes, target)

    private fun setsToJson(sets: List<ParsedSet>): String = JSONArray().apply {
        sets.forEach {
            put(JSONObject().put("weight", it.weight).put("reps", it.reps).put("duration", it.duration).put("notes", it.notes).put("target", it.target))
        }
    }.toString()

    private fun setsFromJson(json: String): List<ParsedSet> {
        val array = JSONArray(json)
        return (0 until array.length()).map {
            val o = array.getJSONObject(it)
            ParsedSet(o.optDouble("weight", 0.0), o.optInt("reps"), o.optInt("duration"), o.optString("notes"), o.optString("target"))
        }
    }

    private fun dateFormat() = SimpleDateFormat("yyyy-MM-dd", Locale.US)
}
