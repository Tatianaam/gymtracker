package com.tatiana.gymtracker

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import com.tatiana.gymtracker.timer.TimerNotifier
import com.tatiana.gymtracker.ui.GymTheme
import com.tatiana.gymtracker.ui.GymTrackerApp

class MainActivity : ComponentActivity() {
    /** Workout to open, set when the timer notification is tapped. */
    private val openWorkoutId = mutableStateOf<String?>(null)

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
        askForNotificationPermission()

        val repository = (application as GymApp).repository
        setContent {
            GymTheme {
                GymTrackerApp(
                    repository = repository,
                    openWorkoutId = openWorkoutId.value,
                    onWorkoutOpened = { openWorkoutId.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent?.getStringExtra(TimerNotifier.EXTRA_WORKOUT_ID)?.let { openWorkoutId.value = it }
    }

    private fun askForNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
