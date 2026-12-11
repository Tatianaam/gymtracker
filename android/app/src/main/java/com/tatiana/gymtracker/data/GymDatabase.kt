package com.tatiana.gymtracker.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ExerciseEntity::class,
        WorkoutEntity::class,
        WorkoutExerciseEntity::class,
        SetEntity::class,
        ExecutionEntity::class,
        ProfileEntity::class,
        ImportErrorEntity::class,
    ],
    version = 3,
    exportSchema = true,
    // 1 → 2: sets get a "target" column (rep range or max). Existing data is kept.
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        // 2 → 3: workouts get "pausedAt".
        AutoMigration(from = 2, to = 3),
    ],
)
abstract class GymDatabase : RoomDatabase() {
    abstract fun dao(): GymDao

    companion object {
        fun create(context: Context): GymDatabase =
            Room.databaseBuilder(context, GymDatabase::class.java, "gymtracker.db").build()
    }
}
