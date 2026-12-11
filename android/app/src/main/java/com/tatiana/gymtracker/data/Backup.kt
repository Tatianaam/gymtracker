package com.tatiana.gymtracker.data

import androidx.room.withTransaction
import org.json.JSONArray
import org.json.JSONObject

/**
 * Whole-app backup as one JSON file: profile, exercise library, workouts with their sets, and
 * execution history.
 */
class Backup(private val db: GymDatabase) {
    private val dao = db.dao()

    companion object {
        const val FORMAT = "gymtracker-backup"
        const val VERSION = 1
    }

    data class Summary(val exercises: Int, val workouts: Int, val executions: Int)

    suspend fun export(): String = db.withTransaction {
        val root = JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("exportedAt", System.currentTimeMillis())

        dao.getProfile()?.let {
            root.put("profile", JSONObject().put("height", it.height).put("weight", it.weight).put("age", it.age))
        }
        root.put("exercises", JSONArray().apply {
            dao.allExercises().forEach {
                put(JSONObject().put("id", it.id).put("name", it.name).put("url", it.url)
                    .put("isCustom", it.isCustom).put("createdAt", it.createdAt))
            }
        })
        root.put("workouts", JSONArray().apply {
            dao.allWorkouts().forEach { w ->
                val o = w.workout
                put(JSONObject()
                    .put("id", o.id).put("date", o.date).put("time", o.time).put("createdAt", o.createdAt)
                    .put("status", o.status).put("complete", o.complete)
                    .put("currentExerciseIndex", o.currentExerciseIndex).put("activeSetIndex", o.activeSetIndex)
                    .putOpt("completedAt", o.completedAt)
                    .put("exercises", JSONArray().apply {
                        w.orderedExercises.forEach { e ->
                            put(JSONObject()
                                .putOpt("exerciseId", e.exercise.exerciseId)
                                .put("name", e.exercise.name).put("url", e.exercise.url)
                                .put("sets", JSONArray().apply {
                                    e.orderedSets.forEach { s ->
                                        put(JSONObject().put("weight", s.weight).put("reps", s.reps)
                                            .put("duration", s.duration).put("notes", s.notes).put("target", s.target))
                                    }
                                }))
                        }
                    }))
            }
        })
        root.put("executions", JSONArray().apply {
            dao.allExecutions().forEach {
                put(JSONObject().put("workoutId", it.workoutId).put("exerciseKey", it.exerciseKey)
                    .putOpt("exerciseId", it.exerciseId).put("exerciseName", it.exerciseName)
                    .put("completedAt", it.completedAt).put("sets", JSONArray(it.setsJson)))
            }
        })
        root.toString(2)
    }

    /** Replaces everything in the app with the backup. Throws if the file is not a backup. */
    suspend fun restore(json: String): Summary {
        val root = JSONObject(json)
        require(root.optString("format") == FORMAT) { "This is not a Gym Tracker backup file." }
        val exercises = root.optJSONArray("exercises") ?: JSONArray()
        val workouts = root.optJSONArray("workouts") ?: JSONArray()
        val executions = root.optJSONArray("executions") ?: JSONArray()

        db.withTransaction {
            dao.deleteAllExecutions()
            dao.deleteAllWorkouts()
            dao.deleteAllExercises()
            dao.deleteProfile()

            root.optJSONObject("profile")?.let {
                dao.upsertProfile(ProfileEntity(height = it.getInt("height"), weight = it.getInt("weight"), age = it.getInt("age")))
            }
            dao.insertExercises(exercises.objects().map {
                ExerciseEntity(it.getString("id"), it.getString("name"), it.optString("url"),
                    it.optBoolean("isCustom", true), it.optLong("createdAt"))
            })
            workouts.objects().forEach { w ->
                dao.insertWorkout(WorkoutEntity(
                    id = w.getString("id"), date = w.optString("date"), time = w.optString("time"),
                    createdAt = w.optLong("createdAt"), status = w.optString("status", WorkoutStatus.COMPLETED),
                    complete = w.optBoolean("complete"),
                    currentExerciseIndex = w.optInt("currentExerciseIndex"),
                    activeSetIndex = w.optInt("activeSetIndex"),
                    completedAt = if (w.has("completedAt")) w.getLong("completedAt") else null,
                ))
                (w.optJSONArray("exercises") ?: JSONArray()).objects().forEachIndexed { position, e ->
                    val weId = dao.insertWorkoutExercise(WorkoutExerciseEntity(
                        workoutId = w.getString("id"), position = position,
                        exerciseId = e.optString("exerciseId").ifBlank { null },
                        name = e.getString("name"), url = e.optString("url"),
                    ))
                    dao.insertSets((e.optJSONArray("sets") ?: JSONArray()).objects().mapIndexed { i, s ->
                        SetEntity(workoutExerciseId = weId, position = i, weight = s.optDouble("weight", 0.0),
                            reps = s.optInt("reps"), duration = s.optInt("duration"), notes = s.optString("notes"),
                            target = s.optString("target"))
                    })
                }
            }
            dao.insertExecutions(executions.objects().map {
                ExecutionEntity(
                    workoutId = it.getString("workoutId"), exerciseKey = it.getString("exerciseKey"),
                    exerciseId = it.optString("exerciseId").ifBlank { null },
                    exerciseName = it.optString("exerciseName"), completedAt = it.getLong("completedAt"),
                    setsJson = (it.optJSONArray("sets") ?: JSONArray()).toString(),
                )
            })
        }
        return Summary(exercises.length(), workouts.length(), executions.length())
    }

    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
}
