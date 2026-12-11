package com.tatiana.gymtracker

import android.app.Application
import com.tatiana.gymtracker.data.GymDatabase
import com.tatiana.gymtracker.data.GymRepository
import com.tatiana.gymtracker.timer.TimerNotifier

class GymApp : Application() {
    lateinit var repository: GymRepository
        private set

    override fun onCreate() {
        super.onCreate()
        repository = GymRepository(this, GymDatabase.create(this))
        TimerNotifier.createChannel(this)
    }
}
