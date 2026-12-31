package com.preppilot.app

import android.app.Application
import com.preppilot.app.data.db.PrepDatabase
import com.preppilot.app.data.prefs.AppPreferences
import com.preppilot.app.data.prefs.GuidedPlanIntakeStore
import com.preppilot.app.data.prefs.TimerStore
import com.preppilot.app.data.repo.PrepRepository
import com.preppilot.app.notifications.ReminderScheduler
import com.preppilot.app.notifications.ReminderWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(context: android.content.Context) {
    val database: PrepDatabase = PrepDatabase.build(context.applicationContext)
    val preferences = AppPreferences(context.applicationContext)
    val timerStore = TimerStore(context.applicationContext)
    val guidedPlanIntakeStore = GuidedPlanIntakeStore(context.applicationContext)
    val repository = PrepRepository(context.applicationContext, database, preferences)
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
}

class PrepPilotApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        ReminderWorker.ensureChannel(this)
        container.appScope.launch {
            runCatching { container.repository.ensureSeeded() }
            val settings = runCatching { container.database.settingsDao().getSettings() }.getOrNull()
            if (settings?.notificationsEnabled != false) {
                ReminderScheduler.schedule(
                    this@PrepPilotApp,
                    settings?.reminderHour ?: 7,
                    settings?.reminderMinute ?: 30,
                )
            }
        }
    }
}
