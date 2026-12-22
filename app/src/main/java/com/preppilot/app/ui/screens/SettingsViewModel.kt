package com.preppilot.app.ui.screens

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.preppilot.app.data.db.AppSettingsEntity
import com.preppilot.app.data.repo.PrepRepository
import com.preppilot.app.domain.ActivityCategory
import com.preppilot.app.domain.ProjectSnapshot
import com.preppilot.app.domain.ThemeMode
import com.preppilot.app.notifications.ReminderScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val repo: PrepRepository,
    private val context: Context,
    private val projectId: Long,
) : ViewModel() {

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    val settings: StateFlow<AppSettingsEntity?> = repo.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val snapshot: StateFlow<ProjectSnapshot?> = repo.snapshot(projectId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun clearMessage() {
        _message.value = null
    }

    fun saveProject(
        name: String,
        examName: String,
        start: java.time.LocalDate,
        end: java.time.LocalDate,
        priority: Int,
    ) {
        val project = snapshot.value?.project
        if (project == null) {
            _message.value = "The project is not loaded yet."
            return
        }
        if (name.isBlank() || examName.isBlank()) {
            _message.value = "Project name and exam name are required."
            return
        }
        if (end.isBefore(start)) {
            _message.value = "The preparation end date must be on or after the start date."
            return
        }
        viewModelScope.launch {
            runCatching {
                repo.updateProject(
                    project.copy(
                        name = name.trim(),
                        examName = examName.trim(),
                        startDate = com.preppilot.app.domain.Dates.format(start),
                        endDate = com.preppilot.app.domain.Dates.format(end),
                        priority = priority.coerceIn(1, 3),
                    ),
                )
            }.onSuccess { _message.value = "Project details saved." }
                .onFailure { _message.value = it.message ?: "Could not save the project." }
        }
    }

    fun setTheme(mode: ThemeMode) {
        viewModelScope.launch {
            runCatching { repo.updateSettings { it.copy(themeMode = mode.name) } }
                .onFailure { _message.value = it.message ?: "Could not change the theme." }
        }
    }

    fun savePlanning(
        learningRatioPct: Double,
        revisionSharePct: Double,
        utilizationPct: Double,
        bufferPct: Double,
        behindToleranceHours: Double,
        inactivityDays: Int,
        maxDailyMinutes: Int,
        dailyTopicFocusLimit: Int,
        minStudyBlockMinutes: Int,
        accuracyWeak: Double,
        accuracyStrong: Double,
        minQuestions: Int,
        weekStartDay: Int,
        masteryTemplateId: Long?,
    ) {
        if (learningRatioPct !in 10.0..90.0) {
            _message.value = "Learning share should stay between 10% and 90%."
            return
        }
        if (revisionSharePct !in 0.0..100.0) {
            _message.value = "Revision share must be between 0% and 100%."
            return
        }
        if (utilizationPct !in 30.0..100.0) {
            _message.value = "Planning utilisation should stay between 30% and 100%."
            return
        }
        if (bufferPct !in 0.0..50.0) {
            _message.value = "Weekly buffer must be between 0% and 50%."
            return
        }
        if (behindToleranceHours !in 0.0..24.0) {
            _message.value = "Behind tolerance must be between 0 and 24 hours."
            return
        }
        if (inactivityDays !in 1..120) {
            _message.value = "Inactivity warning should be between 1 and 120 days."
            return
        }
        if (maxDailyMinutes !in 30..(24 * 60)) {
            _message.value = "Daily study cap must be between 30 minutes and 24 hours."
            return
        }
        if (dailyTopicFocusLimit !in 1..10) {
            _message.value = "Daily topic focus must be between 1 and 10 topics."
            return
        }
        if (minStudyBlockMinutes !in 15..240) {
            _message.value = "Minimum study block must be between 15 and 240 minutes."
            return
        }
        if (accuracyWeak !in 0.0..100.0 || accuracyStrong !in 0.0..100.0 || accuracyWeak >= accuracyStrong) {
            _message.value = "Weak accuracy must be lower than strong accuracy, both between 0 and 100."
            return
        }
        if (minQuestions < 1) {
            _message.value = "Minimum questions for accuracy must be at least 1."
            return
        }
        if (weekStartDay !in 1..7) {
            _message.value = "Choose a valid week start day."
            return
        }
        viewModelScope.launch {
            runCatching {
                repo.updateSettings {
                    it.copy(
                        learningRatio = learningRatioPct / 100.0,
                        revisionSharePct = revisionSharePct,
                        planningUtilization = utilizationPct / 100.0,
                        weeklyBufferPct = bufferPct / 100.0,
                        behindToleranceHours = behindToleranceHours,
                        inactivityDays = inactivityDays,
                        maxDailyMinutes = maxDailyMinutes,
                        dailyTopicFocusLimit = dailyTopicFocusLimit,
                        minStudyBlockMinutes = minStudyBlockMinutes,
                        accuracyWeak = accuracyWeak,
                        accuracyStrong = accuracyStrong,
                        minQuestionsForAccuracy = minQuestions,
                        weekStartDay = weekStartDay,
                        defaultMasteryTemplateId = masteryTemplateId,
                    )
                }
            }.onSuccess { _message.value = "Planning settings saved. New plans will use them." }
                .onFailure { _message.value = it.message ?: "Could not save settings." }
        }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            runCatching {
                repo.updateSettings { it.copy(notificationsEnabled = enabled) }
                val current = settings.value ?: AppSettingsEntity()
                if (enabled) {
                    ReminderScheduler.schedule(context, current.reminderHour, current.reminderMinute)
                } else {
                    ReminderScheduler.cancel(context)
                }
            }.onFailure { _message.value = it.message ?: "Could not update notifications." }
        }
    }

    fun setReminderTime(hour: Int, minute: Int) {
        if (hour !in 0..23 || minute !in 0..59) {
            _message.value = "Choose a valid reminder time."
            return
        }
        viewModelScope.launch {
            runCatching {
                repo.updateSettings { it.copy(reminderHour = hour, reminderMinute = minute) }
                if (settings.value?.notificationsEnabled != false) {
                    ReminderScheduler.schedule(context, hour, minute)
                }
            }.onSuccess { _message.value = "Daily reminder set for ${formatTime(hour, minute)}." }
                .onFailure { _message.value = it.message ?: "Could not update the reminder." }
        }
    }

    fun setReminderFlags(countdown: Boolean, revision: Boolean, mock: Boolean) {
        viewModelScope.launch {
            runCatching {
                repo.updateSettings {
                    it.copy(
                        countdownReminders = countdown,
                        revisionReminders = revision,
                        mockReminders = mock,
                    )
                }
            }.onFailure { _message.value = it.message ?: "Could not update reminder options." }
        }
    }

    fun addActivity(name: String, category: ActivityCategory, requiresQuestions: Boolean) {
        if (name.isBlank()) {
            _message.value = "Enter an activity name."
            return
        }
        viewModelScope.launch {
            runCatching { repo.addCustomActivityType(projectId, name, category, requiresQuestions) }
                .onSuccess { _message.value = "Activity added." }
                .onFailure { _message.value = it.message ?: "Could not add the activity." }
        }
    }

    fun deleteActivity(id: Long) {
        viewModelScope.launch {
            runCatching { repo.deleteCustomActivityType(id) }
                .onSuccess { _message.value = "Custom activity removed. Existing sessions keep their label." }
                .onFailure { _message.value = it.message ?: "Could not remove the activity." }
        }
    }

    private fun formatTime(hour: Int, minute: Int): String =
        String.format(java.util.Locale.US, "%02d:%02d", hour, minute)
}
