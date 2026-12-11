package com.tatiana.gymtracker.data

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

object WorkoutStatus {
    const val PLANNED = "planned"
    const val IN_PROGRESS = "in-progress"
    const val COMPLETED = "completed"
}

@Entity(tableName = "exercises", indices = [Index("name")])
data class ExerciseEntity(
    @PrimaryKey val id: String,
    val name: String,
    val url: String,
    val isCustom: Boolean,
    val createdAt: Long,
)

/**
 * One workout. Timer state lives here as start timestamps, so the timers stay correct when the
 * app is in the background or gets closed by Android.
 */
@Entity(tableName = "workouts")
data class WorkoutEntity(
    @PrimaryKey val id: String,
    val date: String,
    val time: String,
    val createdAt: Long,
    val status: String,
    val complete: Boolean,
    val currentExerciseIndex: Int = 0,
    val activeSetIndex: Int = 0,
    /** When the current rest started, or null when not resting. */
    val restStartedAt: Long? = null,
    /** When the active set's timer was (re)started, or null when it is paused. */
    val setTimerStartedAt: Long? = null,
    val completedAt: Long? = null,
    /** When the workout was paused, or null. While paused, timers are frozen at this moment. */
    val pausedAt: Long? = null,
)

@Entity(
    tableName = "workout_exercises",
    foreignKeys = [ForeignKey(
        entity = WorkoutEntity::class,
        parentColumns = ["id"],
        childColumns = ["workoutId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("workoutId")],
)
data class WorkoutExerciseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workoutId: String,
    val position: Int,
    val exerciseId: String?,
    val name: String,
    val url: String,
)

@Entity(
    tableName = "sets",
    foreignKeys = [ForeignKey(
        entity = WorkoutExerciseEntity::class,
        parentColumns = ["id"],
        childColumns = ["workoutExerciseId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("workoutExerciseId")],
)
data class SetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workoutExerciseId: Long,
    val position: Int,
    val weight: Double = 0.0,
    val reps: Int = 0,
    /** Seconds. */
    val duration: Int = 0,
    val notes: String = "",
    /** Trainer's target when it isn't one number: "10–12" or "max". */
    @ColumnInfo(defaultValue = "") val target: String = "",
)

/**
 * A finished exercise with its sets, used for the "Latest / Previous workout" hints.
 * Only the newest [GymRepository.EXECUTIONS_KEPT] per exercise are kept.
 */
@Entity(tableName = "executions", indices = [Index("exerciseKey"), Index("workoutId")])
data class ExecutionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workoutId: String,
    val exerciseKey: String,
    val exerciseId: String?,
    val exerciseName: String,
    val completedAt: Long,
    /** JSON array of {weight, reps, duration, notes}. */
    val setsJson: String,
)

@Entity(tableName = "profile")
data class ProfileEntity(
    @PrimaryKey val id: Int = 1,
    val height: Int,
    val weight: Int,
    val age: Int,
)

/** Trainer-message lines whose exercise was not found in the library. */
@Entity(tableName = "import_errors")
data class ImportErrorEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val originalName: String,
    val repsInfo: String,
    val workoutDate: String,
    val createdAt: Long,
)

data class WorkoutExerciseWithSets(
    @Embedded val exercise: WorkoutExerciseEntity,
    @Relation(parentColumn = "id", entityColumn = "workoutExerciseId")
    val sets: List<SetEntity>,
) {
    val orderedSets: List<SetEntity> get() = sets.sortedBy { it.position }
}

data class WorkoutWithExercises(
    @Embedded val workout: WorkoutEntity,
    @Relation(entity = WorkoutExerciseEntity::class, parentColumn = "id", entityColumn = "workoutId")
    val exercises: List<WorkoutExerciseWithSets>,
) {
    val orderedExercises: List<WorkoutExerciseWithSets> get() = exercises.sortedBy { it.exercise.position }
}
