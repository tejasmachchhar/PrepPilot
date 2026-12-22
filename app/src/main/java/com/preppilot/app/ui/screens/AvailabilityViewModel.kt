package com.preppilot.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.preppilot.app.data.db.AvailabilityProfileEntity
import com.preppilot.app.data.db.DailyAvailabilityOverrideEntity
import com.preppilot.app.data.db.ShiftPatternEntity
import com.preppilot.app.data.db.WeeklyAvailabilityEntity
import com.preppilot.app.data.repo.PrepRepository
import com.preppilot.app.domain.Dates
import com.preppilot.app.domain.ProjectSnapshot
import com.preppilot.app.domain.RecoveryPolicy
import com.preppilot.app.domain.withPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

class AvailabilityViewModel(
    private val repo: PrepRepository,
    private val projectId: Long,
) : ViewModel() {

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    val snapshot: StateFlow<ProjectSnapshot?> = repo.snapshot(projectId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun clearMessage() {
        _message.value = null
    }

    fun saveMode(mode: String) {
        val snap = snapshot.value ?: return
        viewModelScope.launch {
            runCatching {
                if (snap.profile == null) {
                    repo.saveBasicAvailability(
                        projectId = projectId,
                        weeklyTarget = weeklyTargetOf(snap),
                        rows = rowsOf(snap),
                        bonusEnabled = true,
                    )
                }
                val current = repo.loadSnapshot(projectId)?.profile
                    ?: error("Availability profile could not be created.")
                repo.saveProfile(current.copy(mode = mode, updatedAt = System.currentTimeMillis()))
            }.onSuccess { _message.value = "Availability mode changed to ${mode.lowercase()}." }
                .onFailure { _message.value = it.message ?: "Could not change the mode." }
        }
    }

    fun saveBasic(
        weeklyTarget: Double,
        bonusEnabled: Boolean,
        routine: RoutineDraft,
        recovery: RecoveryPolicy,
    ) {
        if (weeklyTarget !in 0.0..(24.0 * 7)) {
            _message.value = "Weekly target must be between 0 and 168 hours."
            return
        }
        viewModelScope.launch {
            _busy.value = true
            runCatching {
                val snap = snapshot.value
                val source = snap?.weeklyAvailability.orEmpty()
                    .associate { it.dayOfWeek to (it.regularHours + it.bonusHours) }
                    .let { map -> (1..7).map { dow -> dow to (map[dow] ?: defaultHours(dow)) } }
                val total = source.sumOf { it.second }
                val shares = if (total <= 0.0) {
                    (1..7).map { dow -> dow to defaultHours(dow) }
                } else {
                    source.map { (dow, hours) -> dow to hours / total }
                }
                repo.saveBasicAvailability(
                    projectId = projectId,
                    weeklyTarget = weeklyTarget,
                    rows = shares.map { (dow, share) -> dow to weeklyTarget * share },
                    bonusEnabled = bonusEnabled,
                    recovery = recovery,
                )
                val current = repo.loadSnapshot(projectId)?.profile
                if (current != null) {
                    repo.saveProfile(
                        current.copy(
                            mode = "BASIC",
                            sleepHours = routine.sleepHours.coerceIn(0.0, 24.0),
                            exerciseMinutes = routine.exerciseMinutes.coerceIn(0, 24 * 60),
                            commuteMinutes = routine.commuteMinutes.coerceIn(0, 24 * 60),
                            mealsChoresMinutes = routine.mealsMinutes.coerceIn(0, 24 * 60),
                            otherCommitmentsMinutes = routine.otherMinutes.coerceIn(0, 24 * 60),
                            deductSleep = routine.deductSleep,
                            deductRoutine = routine.deductRoutine,
                            deductCommute = routine.deductCommute,
                            bonusEnabled = bonusEnabled,
                            updatedAt = System.currentTimeMillis(),
                        ),
                    )
                }
            }.onSuccess { _message.value = "Weekly availability saved." }
                .onFailure { _message.value = it.message ?: "Could not save availability." }
            _busy.value = false
        }
    }

    fun saveAdvanced(
        profile: AvailabilityProfileEntity,
        rows: List<WeeklyAvailabilityEntity>,
        routine: RoutineDraft,
        recovery: RecoveryPolicy,
    ) {
        if (routine.weeklyTarget !in 0.0..(24.0 * 7)) {
            _message.value = "Weekly target must be between 0 and 168 hours."
            return
        }
        if (rows.any { it.regularHours !in 0.0..24.0 || it.bonusHours !in 0.0..24.0 }) {
            _message.value = "Each day must be between 0 and 24 hours."
            return
        }
        viewModelScope.launch {
            _busy.value = true
            runCatching {
                val now = System.currentTimeMillis()
                val id = repo.saveProfile(
                    profile.withPolicy(recovery).copy(
                        mode = "ADVANCED",
                        weeklyTargetHours = routine.weeklyTarget,
                        sleepHours = routine.sleepHours.coerceIn(0.0, 24.0),
                        exerciseMinutes = routine.exerciseMinutes.coerceIn(0, 24 * 60),
                        commuteMinutes = routine.commuteMinutes.coerceIn(0, 24 * 60),
                        mealsChoresMinutes = routine.mealsMinutes.coerceIn(0, 24 * 60),
                        otherCommitmentsMinutes = routine.otherMinutes.coerceIn(0, 24 * 60),
                        deductSleep = routine.deductSleep,
                        deductRoutine = routine.deductRoutine,
                        deductCommute = routine.deductCommute,
                        bonusEnabled = routine.bonusEnabled,
                        updatedAt = now,
                    ),
                )
                repo.saveWeekly(rows.map { it.copy(profileId = id, regularHours = it.regularHours.coerceIn(0.0, 24.0), bonusHours = it.bonusHours.coerceIn(0.0, 24.0)) })
            }.onSuccess { _message.value = "Daily availability saved." }
                .onFailure { _message.value = it.message ?: "Could not save availability." }
            _busy.value = false
        }
    }

    fun saveShift(shift: ShiftPatternEntity) {
        if (shift.name.isBlank()) {
            _message.value = "Give the shift a name."
            return
        }
        if (shift.workEndMinute <= shift.workStartMinute) {
            _message.value = "Shift end must be after shift start."
            return
        }
        viewModelScope.launch {
            _busy.value = true
            runCatching {
                val id = ensureProfileId()
                repo.saveShift(shift.copy(profileId = id))
            }.onSuccess { _message.value = "Shift saved." }
                .onFailure { _message.value = it.message ?: "Could not save the shift." }
            _busy.value = false
        }
    }

    fun deleteShift(id: Long) {
        viewModelScope.launch {
            runCatching { repo.deleteShift(id) }
                .onSuccess { _message.value = "Shift removed." }
                .onFailure { _message.value = it.message ?: "Could not remove the shift." }
        }
    }

    fun saveOverride(
        date: LocalDate,
        regularHours: Double?,
        bonusHours: Double?,
        isOff: Boolean,
        note: String,
    ) {
        if (regularHours != null && regularHours !in 0.0..24.0) {
            _message.value = "Override hours must be between 0 and 24."
            return
        }
        if (bonusHours != null && bonusHours !in 0.0..24.0) {
            _message.value = "Bonus hours must be between 0 and 24."
            return
        }
        viewModelScope.launch {
            _busy.value = true
            runCatching {
                val id = ensureProfileId()
                repo.saveOverride(
                    DailyAvailabilityOverrideEntity(
                        profileId = id,
                        date = Dates.format(date),
                        regularHours = regularHours,
                        bonusHours = bonusHours,
                        isOff = isOff,
                        note = note.trim(),
                    ),
                )
            }.onSuccess { _message.value = "Day override saved." }
                .onFailure { _message.value = it.message ?: "Could not save the override." }
            _busy.value = false
        }
    }

    fun deleteOverride(profileId: Long, date: String) {
        viewModelScope.launch {
            runCatching { repo.deleteOverride(profileId, date) }
                .onSuccess { _message.value = "Override removed." }
                .onFailure { _message.value = it.message ?: "Could not remove the override." }
        }
    }

    private suspend fun ensureProfileId(): Long {
        val snap = snapshot.value
        snap?.profile?.let { return it.id }
        val id = repo.saveProfile(
            AvailabilityProfileEntity(
                projectId = projectId,
                weeklyTargetHours = 20.0,
                updatedAt = System.currentTimeMillis(),
            ),
        )
        repo.saveWeekly(
            (1..7).map { dow ->
                WeeklyAvailabilityEntity(
                    profileId = id,
                    dayOfWeek = dow,
                    regularHours = defaultHours(dow),
                )
            },
        )
        return id
    }

    private fun weeklyTargetOf(snapshot: ProjectSnapshot): Double {
        val sum = snapshot.weeklyAvailability.sumOf { it.regularHours + it.bonusHours }
        return if (sum > 0) sum else snapshot.profile?.weeklyTargetHours ?: 20.0
    }

    private fun rowsOf(snapshot: ProjectSnapshot): List<Pair<Int, Double>> {
        val map = snapshot.weeklyAvailability.associate { it.dayOfWeek to it.regularHours }
        return (1..7).map { dow -> dow to (map[dow] ?: defaultHours(dow)) }
    }

    private fun defaultHours(dow: Int): Double = if (dow <= 5) 3.0 else 4.0
}

data class RoutineDraft(
    val weeklyTarget: Double,
    val sleepHours: Double,
    val exerciseMinutes: Int,
    val commuteMinutes: Int,
    val mealsMinutes: Int,
    val otherMinutes: Int,
    val deductSleep: Boolean,
    val deductRoutine: Boolean,
    val deductCommute: Boolean,
    val bonusEnabled: Boolean,
)
