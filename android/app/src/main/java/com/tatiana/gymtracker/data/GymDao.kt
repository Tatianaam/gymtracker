package com.tatiana.gymtracker.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface GymDao {
    // Exercise library
    @Query("SELECT * FROM exercises ORDER BY name COLLATE NOCASE")
    fun observeExercises(): Flow<List<ExerciseEntity>>

    @Query("SELECT * FROM exercises")
    suspend fun allExercises(): List<ExerciseEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertExercises(exercises: List<ExerciseEntity>): List<Long>

    // Profile
    @Query("SELECT * FROM profile WHERE id = 1")
    fun observeProfile(): Flow<ProfileEntity?>

    @Upsert
    suspend fun upsertProfile(profile: ProfileEntity)

    // Workouts
    @Insert
    suspend fun insertWorkout(workout: WorkoutEntity)

    @Update
    suspend fun updateWorkout(workout: WorkoutEntity)

    @Transaction
    @Query("SELECT * FROM workouts WHERE id = :id")
    suspend fun getWorkoutWithExercises(id: String): WorkoutWithExercises?

    @Transaction
    @Query("SELECT * FROM workouts WHERE id = :id")
    fun observeWorkoutWithExercises(id: String): Flow<WorkoutWithExercises?>

    @Transaction
    @Query("SELECT * FROM workouts ORDER BY createdAt DESC LIMIT :limit")
    suspend fun recentWorkouts(limit: Int): List<WorkoutWithExercises>

    @Query("SELECT * FROM workouts ORDER BY createdAt DESC LIMIT 1")
    fun observeLatestWorkout(): Flow<WorkoutEntity?>

    @Insert
    suspend fun insertWorkoutExercise(exercise: WorkoutExerciseEntity): Long

    // Sets
    @Insert
    suspend fun insertSet(set: SetEntity): Long

    @Insert
    suspend fun insertSets(sets: List<SetEntity>)

    @Query("UPDATE sets SET weight = :weight, reps = :reps, notes = :notes WHERE id = :id")
    suspend fun updateSetValues(id: Long, weight: Double, reps: Int, notes: String)

    @Query("UPDATE sets SET weight = :weight WHERE id = :id")
    suspend fun updateSetWeight(id: Long, weight: Double)

    @Query("UPDATE sets SET duration = :duration WHERE id = :id")
    suspend fun updateSetDuration(id: Long, duration: Int)

    @Query("UPDATE workout_exercises SET position = :position WHERE id = :id")
    suspend fun updateWorkoutExercisePosition(id: Long, position: Int)

    @Query("UPDATE sets SET position = :position WHERE id = :id")
    suspend fun updateSetPosition(id: Long, position: Int)

    @Query("DELETE FROM sets WHERE id = :id")
    suspend fun deleteSet(id: Long)

    // Execution history
    @Insert
    suspend fun insertExecution(execution: ExecutionEntity): Long

    @Query("SELECT * FROM executions WHERE exerciseKey = :key ORDER BY completedAt DESC, id DESC LIMIT :limit")
    fun observeExecutions(key: String, limit: Int): Flow<List<ExecutionEntity>>

    @Query("SELECT * FROM executions WHERE exerciseKey = :key ORDER BY completedAt DESC, id DESC LIMIT 1")
    suspend fun latestExecution(key: String): ExecutionEntity?

    @Query("SELECT * FROM executions WHERE exerciseKey = :key AND workoutId != :excludeWorkoutId ORDER BY completedAt DESC, id DESC LIMIT 1")
    suspend fun latestExecutionOutside(key: String, excludeWorkoutId: String): ExecutionEntity?

    /** Keeps only the newest [keep] executions of one exercise. */
    @Query(
        """DELETE FROM executions WHERE exerciseKey = :key AND id NOT IN (
               SELECT id FROM executions WHERE exerciseKey = :key
               ORDER BY completedAt DESC, id DESC LIMIT :keep)"""
    )
    suspend fun pruneExecutions(key: String, keep: Int): Int

    /** Removes finished workouts none of whose exercises still has a kept execution. */
    @Query("DELETE FROM workouts WHERE complete = 1 AND id NOT IN (SELECT DISTINCT workoutId FROM executions)")
    suspend fun deleteWorkoutsWithoutExecutions(): Int

    @Query("UPDATE executions SET setsJson = :setsJson WHERE workoutId = :workoutId AND exerciseKey = :key")
    suspend fun updateExecutionSets(workoutId: String, key: String, setsJson: String): Int

    // Backup / restore
    @Query("SELECT * FROM profile WHERE id = 1")
    suspend fun getProfile(): ProfileEntity?

    @Transaction
    @Query("SELECT * FROM workouts ORDER BY createdAt")
    suspend fun allWorkouts(): List<WorkoutWithExercises>

    @Query("SELECT * FROM executions ORDER BY completedAt")
    suspend fun allExecutions(): List<ExecutionEntity>

    @Insert
    suspend fun insertExecutions(executions: List<ExecutionEntity>)

    @Query("DELETE FROM workouts WHERE id = :id") suspend fun deleteWorkout(id: String)
    @Query("DELETE FROM workout_exercises WHERE id = :id") suspend fun deleteWorkoutExercise(id: Long)
    @Query("DELETE FROM executions WHERE workoutId = :id") suspend fun deleteExecutionsForWorkout(id: String)
    @Query("DELETE FROM workouts") suspend fun deleteAllWorkouts()
    @Query("DELETE FROM executions") suspend fun deleteAllExecutions()
    @Query("DELETE FROM exercises") suspend fun deleteAllExercises()
    @Query("DELETE FROM profile") suspend fun deleteProfile()

    @Insert
    suspend fun insertImportErrors(errors: List<ImportErrorEntity>)
}
