package com.tatiana.gymtracker.data

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.tatiana.gymtracker.parse.ParsedSet
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class GymRepositoryTest {
    private lateinit var app: Application
    private lateinit var db: GymDatabase
    private lateinit var repo: GymRepository

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        db = Room.inMemoryDatabaseBuilder(app, GymDatabase::class.java).allowMainThreadQueries().build()
        repo = GymRepository(app, db)
    }

    @After
    fun tearDown() = db.close()

    private fun draft(name: String, vararg reps: Int) =
        DraftExercise(exerciseId = null, name = name, url = "", sets = reps.map { ParsedSet(weight = 20.0, reps = it) })

    private suspend fun load(id: String) = db.dao().getWorkoutWithExercises(id)!!

    private fun timerNotification(): Notification? =
        shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications.firstOrNull()

    @Test
    fun fullWorkoutFlow() = runBlocking {
        val id = repo.createWorkout("2026-12-10", "18:00:00", 1L,
            listOf(draft("Squat", 10, 8), draft("Row", 12)), start = true)

        repo.startNextSet(id)
        assertNotNull(load(id).workout.setTimerStartedAt)
        assertEquals("Squat · set 1", timerNotification()!!.extras.getString(Notification.EXTRA_TITLE))

        repo.finishSet(id, 0)
        var w = load(id).workout
        assertEquals(1, w.activeSetIndex)
        assertNotNull(w.restStartedAt)
        assertNull(w.setTimerStartedAt)
        val rest = timerNotification()!!
        assertEquals("Rest", rest.extras.getString(Notification.EXTRA_TITLE))
        assertEquals(w.restStartedAt, rest.`when`)
        assertTrue(rest.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertTrue(rest.extras.getBoolean("android.requestPromotedOngoing"))
        assertTrue(rest.flags and Notification.FLAG_ONGOING_EVENT != 0)

        // Finishing a set that is not the active one does nothing.
        repo.finishSet(id, 0)
        assertEquals(1, load(id).workout.activeSetIndex)

        repo.startNextSet(id)
        repo.finishSet(id, 1)
        w = load(id).workout
        assertEquals(1, w.currentExerciseIndex)
        assertEquals(0, w.activeSetIndex)
        assertNotNull(w.restStartedAt)

        val squatHistory = repo.observeLastExecutions(null, "squat").first()
        assertEquals(listOf(10, 8), squatHistory.single().sets.map { it.reps })

        repo.startNextSet(id)
        repo.finishSet(id, 0)
        w = load(id).workout
        assertTrue(w.complete)
        assertEquals(WorkoutStatus.COMPLETED, w.status)
        assertNull(timerNotification())
        assertNull(repo.continuableWorkout.first())
    }

    @Test
    fun keepsOnly30ExecutionsPerExercise() = runBlocking {
        repeat(32) { i ->
            val id = repo.createWorkout("d", "t", createdAt = i.toLong(), listOf(draft("Bench", 5)), start = true)
            repo.startNextSet(id)
            repo.finishSet(id, 0)
            assertTrue(load(id).workout.complete)
        }
        val history = repo.observeLastExecutions(null, "Bench", limit = 100).first()
        assertEquals(GymRepository.EXECUTIONS_KEPT, history.size)
        // The two oldest workouts lost their only execution and were removed.
        val workouts = repo.recentWorkouts(100)
        assertEquals(30, workouts.size)
        assertFalse(workouts.any { it.workout.createdAt < 2 })
    }

    @Test
    fun deletingLastActiveSetCompletesWorkout() = runBlocking {
        val id = repo.createWorkout("d", "t", 1L, listOf(draft("Curl", 10, 10)), start = true)
        repo.startNextSet(id)
        repo.finishSet(id, 0)
        repo.startNextSet(id)
        repo.deleteSet(id, 1)
        val w = load(id)
        assertTrue(w.workout.complete)
        assertEquals(1, w.orderedExercises.single().sets.size)
        assertEquals(1, repo.observeLastExecutions(null, "curl").first().single().sets.size)
    }

    @Test
    fun setTimerPauseKeepsDuration() = runBlocking {
        val id = repo.createWorkout("d", "t", 1L, listOf(draft("Plank", 1)), start = true)
        repo.toggleSetTimer(id)
        // Pretend the timer started 42 seconds ago.
        val w = load(id).workout
        db.dao().updateWorkout(w.copy(setTimerStartedAt = w.setTimerStartedAt!! - 42_000))
        repo.toggleSetTimer(id)
        val after = load(id)
        assertNull(after.workout.setTimerStartedAt)
        val duration = after.orderedExercises.single().orderedSets.single().duration
        assertTrue("duration was $duration", duration in 42..43)
    }

    @Test
    fun importsExportFileAndSkipsDuplicates() = runBlocking {
        val json = """
            {"version":1,"exercises":[
              {"id":"x1","name":"Жим лёжа","url":"https://t.me/c/1/5","createdAt":1700000000000},
              {"id":"x2","name":"жим лёжа","url":"https://t.me/c/1/6","createdAt":1700000000001},
              {"id":"x3","name":"Тяга","url":"","createdAt":1700000000002}
            ]}
        """.trimIndent()
        val result = repo.importExerciseBackup(json)
        assertEquals(2, result.added)
        assertEquals(1, result.skippedDuplicates)

        val again = repo.importExerciseBackup(json)
        assertEquals(0, again.added)
        assertEquals(listOf("Жим лёжа", "Тяга"), repo.exercises.first().map { it.name })
    }

    private suspend fun finishWithWeights(name: String, vararg weights: Double) {
        val id = repo.createWorkout("d", "t", 1L,
            listOf(DraftExercise(null, name, "", weights.map { ParsedSet(weight = it, reps = 10) })), start = true)
        repeat(weights.size) { i ->
            repo.startNextSet(id)
            repo.finishSet(id, i)
        }
        assertTrue(load(id).workout.complete)
    }

    @Test
    fun weightsComeFromLastExecution_repsFromTrainer() = runBlocking {
        finishWithWeights("Squat", 10.0, 20.0, 30.0, 40.0, 50.0)

        // Trainer now gives 4 sets: weights from last time's sets 2-5, reps as written.
        val fewer = repo.createWorkout("d", "t", 2L, listOf(draftZero("Squat", 15, 12, 10, 10)), start = false)
        val fewerSets = load(fewer).orderedExercises.single().orderedSets
        assertEquals(listOf(20.0, 30.0, 40.0, 50.0), fewerSets.map { it.weight })
        assertEquals(listOf(15, 12, 10, 10), fewerSets.map { it.reps })

        finishWithWeights("Row", 30.0, 35.0, 40.0, 45.0)
        // Trainer now gives 5 sets: the 5th repeats the 4th weight.
        val more = repo.createWorkout("d", "t", 3L, listOf(draftZero("Row", 20, 15, 12, 10, 10)), start = false)
        assertEquals(listOf(30.0, 35.0, 40.0, 45.0, 45.0),
            load(more).orderedExercises.single().orderedSets.map { it.weight })

        // No history: weights stay empty.
        val fresh = repo.createWorkout("d", "t", 4L, listOf(draftZero("Lunge", 12, 12)), start = false)
        assertEquals(listOf(0.0, 0.0), load(fresh).orderedExercises.single().orderedSets.map { it.weight })
    }

    private fun draftZero(name: String, vararg reps: Int) =
        DraftExercise(null, name, "", reps.map { ParsedSet(reps = it) })

    @Test
    fun setDurationsAreIndependent() = runBlocking {
        val id = repo.createWorkout("d", "t", 1L, listOf(draft("Plank", 1, 1)), start = true)
        repo.startNextSet(id)
        var w = load(id).workout
        db.dao().updateWorkout(w.copy(setTimerStartedAt = w.setTimerStartedAt!! - 30_000))
        repo.finishSet(id, 0)
        // Rest for a while; rest time must not count toward any set.
        w = load(id).workout
        db.dao().updateWorkout(w.copy(restStartedAt = w.restStartedAt!! - 90_000))
        repo.startNextSet(id)
        w = load(id).workout
        db.dao().updateWorkout(w.copy(setTimerStartedAt = w.setTimerStartedAt!! - 45_000))
        repo.finishSet(id, 1)
        val durations = load(id).orderedExercises.single().orderedSets.map { it.duration }
        assertTrue("durations were $durations", durations[0] in 30..31 && durations[1] in 45..46)
    }
}
