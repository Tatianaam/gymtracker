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
        assertEquals("Squat · set 1 of 2", timerNotification()!!.extras.getString(Notification.EXTRA_TITLE))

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

    @Test
    fun restAlarmVibratesOnceAt180Seconds() = runBlocking {
        val alarms = shadowOf(app.getSystemService(android.app.AlarmManager::class.java))
        val id = repo.createWorkout("d", "t", 1L, listOf(draft("Squat", 10, 10)), start = true)
        repo.startNextSet(id)
        assertNull(alarms.nextScheduledAlarm)

        repo.finishSet(id, 0)
        val rest = load(id).workout.restStartedAt!!
        assertEquals(rest + 180_000, alarms.nextScheduledAlarm!!.triggerAtTime)
        assertTrue(repo.isResting(id, rest))

        repo.startNextSet(id)
        assertNull(alarms.nextScheduledAlarm)
        assertFalse(repo.isResting(id, rest))
    }

    @Test
    fun fixingPreviousExerciseUpdatesHistory() = runBlocking {
        val id = repo.createWorkout("d", "t", 1L, listOf(draft("Squat", 10, 10), draft("Row", 12)), start = true)
        repo.startNextSet(id); repo.finishSet(id, 0)
        repo.startNextSet(id); repo.finishSet(id, 1)
        assertEquals(1, load(id).workout.currentExerciseIndex)

        val squatSet2 = load(id).orderedExercises[0].orderedSets[1]
        repo.updatePastSetValues(id, squatSet2.id, weight = 55.0, reps = 8, notes = "fixed")

        val history = repo.observeLastExecutions(null, "Squat").first().single()
        assertEquals(listOf(10, 8), history.sets.map { it.reps })
        assertEquals(55.0, history.sets[1].weight, 0.0)
        // Still on the second exercise, still resting.
        val w = load(id).workout
        assertEquals(1, w.currentExerciseIndex)
        assertNotNull(w.restStartedAt)
    }

    @Test
    fun backupRestoresEverything() = runBlocking {
        repo.saveProfile(170, 60, 30)
        repo.importExerciseBackup("""{"exercises":[{"id":"x1","name":"Жим","url":"https://t.me/c/1/5","createdAt":1}]}""")
        finishWithWeights("Squat", 40.0, 45.0)
        val planned = repo.createWorkout("2026-12-12", "09:00:00", 5L, listOf(draftZero("Squat", 12, 10, 8)), start = false)

        val json = repo.exportBackup()

        // Wipe by restoring an empty backup, then restore the real one.
        repo.restoreBackup("""{"format":"gymtracker-backup","version":1}""")
        assertTrue(repo.exercises.first().isEmpty())
        assertNull(repo.profile.first())

        val summary = repo.restoreBackup(json)
        assertEquals(1, summary.exercises)
        assertEquals(2, summary.workouts)
        assertEquals(170, repo.profile.first()!!.height)
        assertEquals(listOf("Жим"), repo.exercises.first().map { it.name })
        assertEquals(listOf(40.0, 45.0), repo.observeLastExecutions(null, "Squat").first().single().sets.map { it.weight })
        val restoredPlan = load(planned)
        assertEquals(listOf(12, 10, 8), restoredPlan.orderedExercises.single().orderedSets.map { it.reps })
        assertEquals(planned, repo.continuableWorkout.first()!!.id)
    }

    @Test(expected = IllegalArgumentException::class)
    fun restoreRejectsOtherFiles(): Unit = runBlocking {
        repo.restoreBackup("""{"exercises":[]}""")
    }

    @Test
    fun upgradeFromVersion1KeepsData() {
        val schema = org.json.JSONObject(
            java.io.File("schemas/com.tatiana.gymtracker.data.GymDatabase/1.json").readText()
        ).getJSONObject("database")
        val name = "upgrade-test.db"
        app.deleteDatabase(name)
        val old = app.openOrCreateDatabase(name, 0, null)
        val entities = schema.getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val entity = entities.getJSONObject(i)
            val table = entity.getString("tableName")
            old.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
            val indices = entity.optJSONArray("indices") ?: org.json.JSONArray()
            for (j in 0 until indices.length()) {
                old.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
            }
        }
        val setup = schema.getJSONArray("setupQueries")
        for (i in 0 until setup.length()) old.execSQL(setup.getString(i))
        old.execSQL("INSERT INTO exercises VALUES ('x1', 'Жим', 'https://t.me/c/1/5', 1, 1)")
        old.execSQL("INSERT INTO workouts (id, date, time, createdAt, status, complete, currentExerciseIndex, activeSetIndex) VALUES ('w1', 'd', 't', 1, 'planned', 0, 0, 0)")
        old.execSQL("INSERT INTO workout_exercises (id, workoutId, position, exerciseId, name, url) VALUES (1, 'w1', 0, 'x1', 'Жим', '')")
        old.execSQL("INSERT INTO sets (workoutExerciseId, position, weight, reps, duration, notes) VALUES (1, 0, 40.0, 12, 0, 'old')")
        old.version = 1
        old.close()

        val upgraded = Room.databaseBuilder(app, GymDatabase::class.java, name).allowMainThreadQueries().build()
        runBlocking {
            assertEquals(listOf("Жим"), upgraded.dao().allExercises().map { it.name })
            val set = upgraded.dao().getWorkoutWithExercises("w1")!!.orderedExercises.single().orderedSets.single()
            assertEquals(40.0, set.weight, 0.0)
            assertEquals("old", set.notes)
            assertEquals("", set.target)
        }
        upgraded.close()
    }

    @Test
    fun deletingWorkoutRemovesItsHistory() = runBlocking {
        finishWithWeights("Squat", 40.0)
        val test = repo.createWorkout("d", "t", 9L, listOf(draft("Squat", 10, 10)), start = true)
        repo.startNextSet(test); repo.finishSet(test, 0); repo.startNextSet(test); repo.finishSet(test, 1)
        assertEquals(2, repo.observeLastExecutions(null, "Squat", 10).first().size)

        repo.deleteWorkout(test)
        assertNull(db.dao().getWorkoutWithExercises(test))
        val left = repo.observeLastExecutions(null, "Squat", 10).first()
        assertEquals(listOf(40.0), left.single().sets.map { it.weight })
    }

    @Test
    fun deletingRunningWorkoutStopsTimer() = runBlocking {
        val id = repo.createWorkout("d", "t", 1L, listOf(draft("Squat", 10, 10)), start = true)
        repo.startNextSet(id); repo.finishSet(id, 0)
        assertNotNull(timerNotification())
        repo.deleteWorkout(id)
        assertNull(timerNotification())
        assertNull(shadowOf(app.getSystemService(android.app.AlarmManager::class.java)).nextScheduledAlarm)
        assertNull(repo.continuableWorkout.first())
    }

    @Test
    fun pauseHidesNotificationAndResumeContinuesRest() = runBlocking {
        val alarms = shadowOf(app.getSystemService(android.app.AlarmManager::class.java))
        val id = repo.createWorkout("d", "t", 1L, listOf(draft("Squat", 10, 10)), start = true)
        repo.startNextSet(id); repo.finishSet(id, 0)
        // Rest has been going for 60 s.
        var w = load(id).workout
        db.dao().updateWorkout(w.copy(restStartedAt = w.restStartedAt!! - 60_000))

        repo.pauseWorkout(id)
        assertNull(timerNotification())
        assertNull(alarms.nextScheduledAlarm)
        // Paused 5 minutes ago, after 60 s of rest.
        w = load(id).workout
        val pausedAt = w.pausedAt!! - 300_000
        db.dao().updateWorkout(w.copy(pausedAt = pausedAt, restStartedAt = pausedAt - 60_000))

        repo.resumeWorkout(id)
        w = load(id).workout
        assertNull(w.pausedAt)
        val restElapsed = System.currentTimeMillis() - w.restStartedAt!!
        assertTrue("rest elapsed was $restElapsed", restElapsed in 59_000..62_000)
        assertNotNull(timerNotification())
        assertEquals(w.restStartedAt!! + 180_000, alarms.nextScheduledAlarm!!.triggerAtTime)
    }

    @Test
    fun stopKeepsOnlyFinishedSets() = runBlocking {
        val id = repo.createWorkout("d", "t", 1L,
            listOf(draft("Squat", 10, 10), draft("Row", 12, 12, 12), draft("Curl", 15)), start = true)
        repo.startNextSet(id); repo.finishSet(id, 0); repo.startNextSet(id); repo.finishSet(id, 1)
        repo.startNextSet(id); repo.finishSet(id, 0) // one of three Row sets done
        repo.stopWorkout(id)

        val w = load(id)
        assertTrue(w.workout.complete)
        assertEquals(listOf("Squat", "Row"), w.orderedExercises.map { it.exercise.name })
        assertEquals(1, w.orderedExercises[1].sets.size)
        assertEquals(1, repo.observeLastExecutions(null, "Row").first().single().sets.size)
        assertTrue(repo.observeLastExecutions(null, "Curl").first().isEmpty())
        assertNull(timerNotification())
    }

    @Test
    fun stopWithNothingFinishedDeletesWorkout() = runBlocking {
        val id = repo.createWorkout("d", "t", 1L, listOf(draft("Squat", 10, 10)), start = true)
        repo.startNextSet(id)
        repo.stopWorkout(id)
        assertNull(db.dao().getWorkoutWithExercises(id))
    }

    @Test
    fun notificationShowsRepsAndHasWeightBox() = runBlocking {
        val id = repo.createWorkout("d", "t", 1L, listOf(DraftExercise(null, "Squat", "", listOf(
            ParsedSet(weight = 40.0, reps = 12),
            ParsedSet(reps = 12, target = "10–12"),
        ))), start = true)
        repo.startNextSet(id)
        var n = timerNotification()!!
        assertEquals("Squat · set 1 of 2", n.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("12 reps · weight 40", n.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        assertEquals(listOf("Finish set", "Weight"), n.actions.map { it.title.toString() })
        assertNotNull(n.actions[1].remoteInputs?.singleOrNull())

        repo.finishSet(id, 0)
        n = timerNotification()!!
        assertEquals("Rest", n.extras.getString(Notification.EXTRA_TITLE))
        assertTrue(n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString()
            .endsWith("12 reps (10–12) · no weight yet"))
        assertEquals(listOf("Start next set", "Weight"), n.actions.map { it.title.toString() })

        // Typing 42.5 in the notification's box updates the upcoming set.
        val nextSet = load(id).orderedExercises.single().orderedSets[1]
        repo.updateSetWeight(id, nextSet.id, 42.5)
        repo.refreshNotification(id)
        assertTrue(timerNotification()!!.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString()
            .endsWith("weight 42.5"))
    }

    private suspend fun weights(id: String) = load(id).orderedExercises.single().orderedSets.map { it.weight }
    private suspend fun setIds(id: String) = load(id).orderedExercises.single().orderedSets.map { it.id }

    @Test
    fun newExercise_weightFillsLaterSets() = runBlocking {
        val id = repo.createWorkout("d", "t", 1L, listOf(draftZero("Lunge", 12, 12, 12, 12)), start = true)
        val ids = setIds(id)
        repo.updateSetValuesInWorkout(id, ids[0], 30.0, 12, "")
        assertEquals(listOf(30.0, 30.0, 30.0, 30.0), weights(id))
        repo.updateSetValuesInWorkout(id, ids[1], 35.0, 12, "")
        assertEquals(listOf(30.0, 35.0, 35.0, 35.0), weights(id))
        // Changing only reps doesn't touch weights.
        repo.updateSetValuesInWorkout(id, ids[2], 35.0, 10, "")
        assertEquals(listOf(30.0, 35.0, 35.0, 35.0), weights(id))
    }

    @Test
    fun newExercise_finishedSetsAreNotChanged() = runBlocking {
        val id = repo.createWorkout("d", "t", 1L, listOf(draftZero("Lunge", 12, 12, 12, 12)), start = true)
        val ids = setIds(id)
        repo.updateSetValuesInWorkout(id, ids[0], 30.0, 12, "")
        repo.startNextSet(id); repo.finishSet(id, 0); repo.startNextSet(id); repo.finishSet(id, 1)
        // Now on set 3. Fixing set 1 fills sets 3 and 4 but leaves finished set 2 alone.
        repo.updateSetValuesInWorkout(id, ids[0], 25.0, 12, "")
        assertEquals(listOf(25.0, 30.0, 25.0, 25.0), weights(id))
    }

    @Test
    fun notificationWeight_followsSameRule() = runBlocking {
        val id = repo.createWorkout("d", "t", 1L, listOf(draftZero("Lunge", 12, 12, 12)), start = true)
        repo.updateSetWeight(id, setIds(id)[1], 20.0)
        assertEquals(listOf(0.0, 20.0, 20.0), weights(id))
    }

    @Test
    fun exerciseWithHistory_usesHistoryAndDoesNotFill() = runBlocking {
        finishWithWeights("Squat", 40.0, 45.0, 50.0)
        assertTrue(repo.hasWeightHistory(null, "Squat"))
        assertFalse(repo.hasWeightHistory(null, "Lunge"))

        val id = repo.createWorkout("d", "t", 2L, listOf(draftZero("Squat", 10, 10, 10)), start = true)
        assertEquals(listOf(40.0, 45.0, 50.0), weights(id))
        repo.updateSetValuesInWorkout(id, setIds(id)[0], 42.5, 10, "")
        assertEquals(listOf(42.5, 45.0, 50.0), weights(id))
    }

    @Test
    fun bodyweightOnlyHistory_countsAsNoWeightHistory() = runBlocking {
        finishWithWeights("Pull-up", 0.0, 0.0)
        assertFalse(repo.hasWeightHistory(null, "Pull-up"))
        val id = repo.createWorkout("d", "t", 2L, listOf(draftZero("Pull-up", 8, 8, 8)), start = true)
        repo.updateSetValuesInWorkout(id, setIds(id)[0], 10.0, 8, "")
        assertEquals(listOf(10.0, 10.0, 10.0), weights(id))
    }

    private suspend fun names(id: String) = load(id).orderedExercises.map { it.exercise.name }
    private suspend fun exIds(id: String) = load(id).orderedExercises.map { it.exercise.id }

    @Test
    fun reorderUpcoming_keepsCurrentExercise() = runBlocking {
        val id = repo.createWorkout("d", "t", 1L,
            listOf(draft("A", 10, 10), draft("B", 10), draft("C", 10), draft("D", 10)), start = true)
        repo.startNextSet(id); repo.finishSet(id, 0) // on A, set 2, resting
        val ids = exIds(id)
        repo.reorderRemainingExercises(id, listOf(ids[0], ids[3], ids[1], ids[2]))
        assertEquals(listOf("A", "D", "B", "C"), names(id))
        val w = load(id).workout
        assertEquals(0, w.currentExerciseIndex)
        assertEquals(1, w.activeSetIndex)
        assertNotNull(w.restStartedAt)
    }

    @Test
    fun reorder_newExerciseInCurrentSpotBecomesCurrent() = runBlocking {
        val id = repo.createWorkout("d", "t", 1L,
            listOf(draft("A", 10), draft("B", 10, 10), draft("C", 10, 10, 10), draft("D", 10)), start = true)
        repo.startNextSet(id); repo.finishSet(id, 0)       // A done, now on B
        repo.startNextSet(id); repo.finishSet(id, 0)       // B set 1 done
        repo.startNextSet(id)                              // B set 2 running
        val ids = exIds(id)
        // Move C in front of B.
        repo.reorderRemainingExercises(id, listOf(ids[2], ids[1], ids[3]))
        assertEquals(listOf("A", "C", "B", "D"), names(id))
        val w = load(id).workout
        assertEquals(1, w.currentExerciseIndex)
        assertEquals(0, w.activeSetIndex)
        assertNull(w.setTimerStartedAt)
        // B keeps its sets.
        assertEquals(2, load(id).orderedExercises[2].sets.size)
        // Finished exercise A can't be moved: a list that includes it is ignored.
        repo.reorderRemainingExercises(id, listOf(ids[0], ids[2], ids[1], ids[3]))
        assertEquals(listOf("A", "C", "B", "D"), names(id))
    }

    @Test
    fun reorder_plannedWorkout() = runBlocking {
        val id = repo.createWorkout("d", "t", 1L, listOf(draft("A", 10), draft("B", 10)), start = false)
        val ids = exIds(id)
        repo.reorderRemainingExercises(id, listOf(ids[1], ids[0]))
        assertEquals(listOf("B", "A"), names(id))
    }

    @Test
    fun editingInAppUpdatesNotification() = runBlocking {
        val id = repo.createWorkout("d", "t", 1L, listOf(draftZero("Lunge", 12, 12)), start = true)
        repo.startNextSet(id)
        assertEquals("12 reps · no weight yet", timerNotification()!!.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        repo.updateSetValuesInWorkout(id, setIds(id)[0], 30.0, 10, "")
        assertEquals("10 reps · weight 30", timerNotification()!!.extras.getCharSequence(Notification.EXTRA_TEXT).toString())

        // During rest the notification shows the next set; editing it updates the notification too.
        repo.finishSet(id, 0)
        repo.updateSetValuesInWorkout(id, setIds(id)[1], 32.5, 8, "")
        assertTrue(timerNotification()!!.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString()
            .endsWith("8 reps · weight 32.5"))
    }
}
