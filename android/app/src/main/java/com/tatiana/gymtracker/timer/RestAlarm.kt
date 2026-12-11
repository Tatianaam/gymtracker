package com.tatiana.gymtracker.timer

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.tatiana.gymtracker.GymApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * One vibration when a rest reaches [REST_ALERT_MS]. Uses an exact alarm, so it also fires while
 * you are in another app or the app has been closed.
 */
object RestAlarm {
    const val REST_ALERT_MS = 180_000L
    private const val REQUEST_CODE = 2001
    const val EXTRA_REST_STARTED_AT = "restStartedAt"

    /** Schedules the vibration for this rest, or cancels it when [restStartedAt] is null. */
    fun sync(context: Context, workoutId: String?, restStartedAt: Long?) {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val fireAt = restStartedAt?.plus(REST_ALERT_MS)
        if (workoutId == null || fireAt == null || fireAt <= System.currentTimeMillis()) {
            alarmManager.cancel(pendingIntent(context, null, null))
            return
        }
        val pending = pendingIntent(context, workoutId, restStartedAt)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, fireAt, pending)
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, fireAt, pending)
        }
    }

    private fun pendingIntent(context: Context, workoutId: String?, restStartedAt: Long?): PendingIntent {
        val intent = Intent(context, RestAlarmReceiver::class.java).apply {
            putExtra(TimerNotifier.EXTRA_WORKOUT_ID, workoutId)
            putExtra(EXTRA_REST_STARTED_AT, restStartedAt ?: 0L)
        }
        return PendingIntent.getBroadcast(
            context, REQUEST_CODE, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun vibrateOnce(context: Context) {
        val vibrator: Vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }
        val effect = VibrationEffect.createOneShot(600, VibrationEffect.DEFAULT_AMPLITUDE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        }
    }
}

/** Vibrates once if the same rest is still running. */
class RestAlarmReceiver : BroadcastReceiver() {
    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    override fun onReceive(context: Context, intent: Intent) {
        val workoutId = intent.getStringExtra(TimerNotifier.EXTRA_WORKOUT_ID) ?: return
        val restStartedAt = intent.getLongExtra(RestAlarm.EXTRA_REST_STARTED_AT, 0L)
        val repository = (context.applicationContext as GymApp).repository
        val pending = goAsync()
        scope.launch {
            try {
                if (repository.isResting(workoutId, restStartedAt)) RestAlarm.vibrateOnce(context)
            } finally {
                pending.finish()
            }
        }
    }
}
