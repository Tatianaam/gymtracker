package com.tatiana.gymtracker.timer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.tatiana.gymtracker.GymApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Handles the "Start next set" / "Finish set" buttons on the timer notification. */
class TimerActionReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_START_NEXT_SET = "com.tatiana.gymtracker.START_NEXT_SET"
        const val ACTION_FINISH_SET = "com.tatiana.gymtracker.FINISH_SET"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    override fun onReceive(context: Context, intent: Intent) {
        val workoutId = intent.getStringExtra(TimerNotifier.EXTRA_WORKOUT_ID) ?: return
        val repository = (context.applicationContext as GymApp).repository
        val pending = goAsync()
        scope.launch {
            try {
                when (intent.action) {
                    ACTION_START_NEXT_SET -> repository.startNextSet(workoutId)
                    ACTION_FINISH_SET -> repository.finishActiveSet(workoutId)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
