package com.tatiana.gymtracker.timer

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.tatiana.gymtracker.MainActivity
import com.tatiana.gymtracker.R
import com.tatiana.gymtracker.data.WorkoutWithExercises

/**
 * Shows the rest / set timer as an ongoing notification. Android itself ticks the chronometer,
 * so nothing has to keep running in the background. On Android 16+ Pixels the notification is
 * promoted to a Live Update: a timer chip in the status bar.
 */
object TimerNotifier {
    private const val CHANNEL_ID = "workout_timer"
    private const val NOTIFICATION_ID = 1001

    /** Extra that asks Android 16+ to promote the notification to a Live Update. */
    private const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"

    const val EXTRA_WORKOUT_ID = "workoutId"

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.timer_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.timer_channel_desc)
            setSound(null, null)
            enableVibration(false)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun cancel(context: Context) = NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)

    fun update(context: Context, data: WorkoutWithExercises?) {
        val workout = data?.workout
        RestAlarm.sync(context, workout?.id, workout?.takeIf { !it.complete && it.pausedAt == null }?.restStartedAt)
        if (workout == null || workout.complete || workout.pausedAt != null) {
            cancel(context)
            return
        }
        val exercises = data.orderedExercises
        val current = exercises.getOrNull(workout.currentExerciseIndex)
        val setNumber = workout.activeSetIndex + 1
        val exerciseName = current?.exercise?.name ?: "Workout"

        val rest = workout.restStartedAt
        val setStart = workout.setTimerStartedAt
        val sets = current?.orderedSets.orEmpty()
        val activeSet = sets.getOrNull(workout.activeSetIndex)
        val setLabel = "set $setNumber of ${sets.size}"
        val setInfo = activeSet?.let(::describeSet).orEmpty()
        val title: String
        val text: String
        val chronometerBase: Long
        val action: NotificationCompat.Action
        when {
            rest != null -> {
                title = "Rest"
                text = "Next: $exerciseName · $setLabel" + if (setInfo.isNotEmpty()) "\n$setInfo" else ""
                chronometerBase = rest
                action = action(context, TimerActionReceiver.ACTION_START_NEXT_SET, workout.id, "Start next set")
            }
            setStart != null -> {
                title = "$exerciseName · $setLabel"
                text = setInfo.ifEmpty { "Set in progress" }
                // Continue from the time already logged for this set.
                chronometerBase = setStart - (activeSet?.duration ?: 0) * 1000L
                action = action(context, TimerActionReceiver.ACTION_FINISH_SET, workout.id, "Finish set")
            }
            else -> {
                cancel(context)
                return
            }
        }

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_WORKOUT_ID, workout.id)
        }
        val contentIntent = PendingIntent.getActivity(
            context, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_timer)
            .setContentTitle(title)
            .setContentText(text.substringBefore('\n'))
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setWhen(chronometerBase)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(contentIntent)
            .addAction(action)
            .apply { if (activeSet != null) addAction(weightInput(context, workout.id, activeSet.id)) }
            .addExtras(android.os.Bundle().apply { putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true) })
            .build()

        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
    }

    /** "12 reps (10–12) · weight 40" for the set shown in the notification. */
    private fun describeSet(set: com.tatiana.gymtracker.data.SetEntity): String {
        val reps = when {
            set.target == "max" && set.reps == 0 -> "max reps"
            set.target == "max" -> "${set.reps} reps (max)"
            set.target.isNotEmpty() -> "${set.reps} reps (${set.target})"
            set.reps > 0 -> "${set.reps} reps"
            else -> ""
        }
        val weight = if (set.weight > 0) "weight ${formatWeight(set.weight)}" else "no weight yet"
        return listOf(reps, weight).filter { it.isNotEmpty() }.joinToString(" · ")
    }

    private fun formatWeight(weight: Double): String =
        if (weight % 1.0 == 0.0) weight.toLong().toString() else weight.toString()

    /** "Weight" button that opens a small text box right in the notification. */
    private fun weightInput(context: Context, workoutId: String, setId: Long): NotificationCompat.Action {
        val intent = Intent(context, TimerActionReceiver::class.java).apply {
            action = TimerActionReceiver.ACTION_SET_WEIGHT
            putExtra(EXTRA_WORKOUT_ID, workoutId)
            putExtra(TimerActionReceiver.EXTRA_SET_ID, setId)
        }
        // A reply box needs a mutable PendingIntent so Android can add the typed text.
        val pending = PendingIntent.getBroadcast(
            context, 3001, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        val input = androidx.core.app.RemoteInput.Builder(TimerActionReceiver.KEY_WEIGHT)
            .setLabel("Weight")
            .build()
        return NotificationCompat.Action.Builder(0, "Weight", pending)
            .addRemoteInput(input)
            .setAllowGeneratedReplies(false)
            .build()
    }

    private fun action(context: Context, action: String, workoutId: String, label: String): NotificationCompat.Action {
        val intent = Intent(context, TimerActionReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_WORKOUT_ID, workoutId)
        }
        val pending = PendingIntent.getBroadcast(
            context, action.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Action.Builder(0, label, pending).build()
    }
}
