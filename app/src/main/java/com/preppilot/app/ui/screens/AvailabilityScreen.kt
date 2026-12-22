package com.preppilot.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.preppilot.app.data.db.AvailabilityProfileEntity
import com.preppilot.app.data.db.DailyAvailabilityOverrideEntity
import com.preppilot.app.data.db.ShiftPatternEntity
import com.preppilot.app.data.db.WeeklyAvailabilityEntity
import com.preppilot.app.domain.AvailabilityMode
import com.preppilot.app.domain.CapacityEngine
import com.preppilot.app.domain.Dates
import com.preppilot.app.domain.PlanningEngine
import com.preppilot.app.domain.ProjectSnapshot
import com.preppilot.app.domain.RecoveryPolicy
import com.preppilot.app.ui.AppViewModel
import com.preppilot.app.ui.components.BannerTone
import com.preppilot.app.ui.components.ConfirmDialog
import com.preppilot.app.ui.components.DateField
import com.preppilot.app.ui.components.InfoBanner
import com.preppilot.app.ui.components.LoadingState
import com.preppilot.app.ui.components.MiniBar
import com.preppilot.app.ui.components.NumberField
import com.preppilot.app.ui.components.Pill
import com.preppilot.app.ui.components.PrepScreen
import com.preppilot.app.ui.components.RecoveryWindowCard
import com.preppilot.app.ui.components.SectionCard
import com.preppilot.app.ui.components.SelectField
import com.preppilot.app.ui.components.StatTile
import com.preppilot.app.ui.viewModelFactory
import java.time.LocalDate
import kotlin.math.roundToInt

private data class DayDraft(
    val regular: String,
    val bonus: String,
    val off: Boolean,
)

private val DAY_NAMES = listOf(
    1 to "Mon",
    2 to "Tue",
    3 to "Wed",
    4 to "Thu",
    5 to "Fri",
    6 to "Sat",
    7 to "Sun",
)

@Composable
fun AvailabilityScreen(appVm: AppViewModel, projectId: Long, onBack: () -> Unit) {
    val vm: AvailabilityViewModel = viewModel(
        key = "availability-$projectId",
        factory = viewModelFactory { AvailabilityViewModel(appVm.repository, projectId) },
    )
    val snapshot by vm.snapshot.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    var showShiftDialog by remember { mutableStateOf(false) }
    var deleteShiftId by remember { mutableStateOf<Long?>(null) }
    var showOverrideDialog by remember { mutableStateOf(false) }
    var deleteOverrideTarget by remember { mutableStateOf<DailyAvailabilityOverrideEntity?>(null) }

    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            vm.clearMessage()
        }
    }

    PrepScreen(title = "Availability", onBack = onBack) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            val snap = snapshot
            if (snap == null) {
                LoadingState()
            } else {
                AvailabilityContent(
                    projectId = projectId,
                    snapshot = snap,
                    busy = busy,
                    onSaveBasic = vm::saveBasic,
                    onSaveAdvanced = vm::saveAdvanced,
                    onMode = vm::saveMode,
                    onAddShift = { showShiftDialog = true },
                    onDeleteShift = { deleteShiftId = it },
                    onAddOverride = { showOverrideDialog = true },
                    onDeleteOverride = { deleteOverrideTarget = it },
                )
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(12.dp))
        }
    }

    if (showShiftDialog && snapshot != null) {
        ShiftDialog(
            onDismiss = { showShiftDialog = false },
            onSave = {
                vm.saveShift(it)
                showShiftDialog = false
            },
        )
    }
    val shiftDelete = deleteShiftId
    if (shiftDelete != null) {
        ConfirmDialog(
            title = "Delete this shift?",
            message = "Capacity calculations will stop reserving that work block.",
            onConfirm = { vm.deleteShift(shiftDelete) },
            onDismiss = { deleteShiftId = null },
        )
    }
    if (showOverrideDialog) {
        OverrideDialog(
            date = Dates.today(),
            onDismiss = { showOverrideDialog = false },
            onSave = { date, regular, bonus, off, note ->
                vm.saveOverride(date, regular, bonus, off, note)
                showOverrideDialog = false
            },
        )
    }
    val overrideDelete = deleteOverrideTarget
    if (overrideDelete != null) {
        ConfirmDialog(
            title = "Remove this day override?",
            message = "That date will return to the normal weekly availability.",
            onConfirm = { vm.deleteOverride(overrideDelete.profileId, overrideDelete.date) },
            onDismiss = { deleteOverrideTarget = null },
        )
    }
}

@Composable
private fun AvailabilityContent(
    projectId: Long,
    snapshot: ProjectSnapshot,
    busy: Boolean,
    onSaveBasic: (Double, Boolean, RoutineDraft, RecoveryPolicy) -> Unit,
    onSaveAdvanced: (AvailabilityProfileEntity, List<WeeklyAvailabilityEntity>, RoutineDraft, RecoveryPolicy) -> Unit,
    onMode: (String) -> Unit,
    onAddShift: () -> Unit,
    onDeleteShift: (Long) -> Unit,
    onAddOverride: () -> Unit,
    onDeleteOverride: (DailyAvailabilityOverrideEntity) -> Unit,
) {
    val profile = snapshot.profile ?: AvailabilityProfileEntity(
        projectId = projectId,
        weeklyTargetHours = 20.0,
        updatedAt = System.currentTimeMillis(),
    )
    val advanced = profile.mode == AvailabilityMode.ADVANCED.name

    val weeklySum = snapshot.weeklyAvailability.sumOf { it.regularHours + it.bonusHours }
    val initialTarget = if (weeklySum > 0) weeklySum else profile.weeklyTargetHours

    var weeklyTarget by remember(profile.id, profile.updatedAt) { mutableStateOf(fmt(initialTarget)) }
    var bonusEnabled by remember(profile.id, profile.updatedAt) { mutableStateOf(profile.bonusEnabled) }
    var sleep by remember(profile.id, profile.updatedAt) { mutableStateOf(fmt(profile.sleepHours)) }
    var exercise by remember(profile.id, profile.updatedAt) { mutableStateOf(profile.exerciseMinutes.toString()) }
    var commute by remember(profile.id, profile.updatedAt) { mutableStateOf(profile.commuteMinutes.toString()) }
    var meals by remember(profile.id, profile.updatedAt) { mutableStateOf(profile.mealsChoresMinutes.toString()) }
    var other by remember(profile.id, profile.updatedAt) { mutableStateOf(profile.otherCommitmentsMinutes.toString()) }
    var deductSleep by remember(profile.id, profile.updatedAt) { mutableStateOf(profile.deductSleep) }
    var deductRoutine by remember(profile.id, profile.updatedAt) { mutableStateOf(profile.deductRoutine) }
    var deductCommute by remember(profile.id, profile.updatedAt) { mutableStateOf(profile.deductCommute) }

    var rows by remember(profile.id, profile.updatedAt) {
        mutableStateOf(
            (1..7).associateWith { dow ->
                val row = snapshot.weeklyAvailability.firstOrNull { it.dayOfWeek == dow }
                DayDraft(
                    regular = fmt(row?.regularHours ?: if (dow <= 5) 3.0 else 4.0),
                    bonus = fmt(row?.bonusHours ?: 0.0),
                    off = row?.isOff ?: false,
                )
            },
        )
    }

    val weekStart = Dates.weekStart(Dates.today(), snapshot.settings.weekStartDay)
    val week = remember(snapshot, weekStart) {
        CapacityEngine.weekCapacity(
            snapshot.profile,
            snapshot.weeklyAvailability,
            snapshot.shifts,
            snapshot.overrides,
            weekStart,
            snapshot.settings.weekStartDay,
        )
    }
    var recoveryPolicy by remember(profile.id, profile.updatedAt) {
        mutableStateOf(RecoveryPolicy.from(snapshot.profile))
    }
    val weekUsableMinutes = remember(week, snapshot.settings) {
        PlanningEngine.usableCapacity(week.days, snapshot.settings).values.sum()
    }
    val maxFree = week.days.maxOfOrNull { it.freeHours }?.coerceAtLeast(1.0) ?: 1.0
    val routine = RoutineDraft(
        weeklyTarget = weeklyTarget.toDoubleOrNull() ?: 0.0,
        sleepHours = sleep.toDoubleOrNull() ?: 0.0,
        exerciseMinutes = exercise.toIntOrNull() ?: 0,
        commuteMinutes = commute.toIntOrNull() ?: 0,
        mealsMinutes = meals.toIntOrNull() ?: 0,
        otherMinutes = other.toIntOrNull() ?: 0,
        deductSleep = deductSleep,
        deductRoutine = deductRoutine,
        deductCommute = deductCommute,
        bonusEnabled = bonusEnabled,
    )

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionCard(
                title = "Availability model",
                subtitle = "Capacity is what remains after real life",
                trailing = {
                    Icon(
                        Icons.Filled.Schedule,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.secondary,
                    )
                },
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !advanced,
                        onClick = { onMode("BASIC") },
                        label = { Text("Basic weekly") },
                    )
                    FilterChip(
                        selected = advanced,
                        onClick = { onMode("ADVANCED") },
                        label = { Text("Advanced daily") },
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    if (advanced) {
                        "Set study hours day by day, plus shifts and date overrides. Work, sleep, commute and routine are deducted inside a 24-hour budget."
                    } else {
                        "Choose a weekly study target. PrepPilot spreads it across the week using the shape of your current days."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("Weekly target", Dates.formatHours(initialTarget), modifier = Modifier.weight(1f))
                    StatTile(
                        "This week",
                        Dates.formatHours(week.totalHours),
                        accent = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.weight(1f),
                    )
                    StatTile(
                        "Today",
                        Dates.formatHours(week.days.firstOrNull { it.date == Dates.today() }?.freeHours ?: 0.0),
                        accent = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        if (!advanced) {
            item {
                SectionCard(title = "Weekly study target", subtitle = "Saved as a total; daily shape is preserved") {
                    NumberField(
                        label = "Study hours per week",
                        value = weeklyTarget,
                        onValue = { weeklyTarget = it },
                        suffix = "h",
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Allow bonus sessions", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Extra time beyond the regular target, only when it truly exists.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = bonusEnabled, onCheckedChange = { bonusEnabled = it })
                    }
                }
            }
        } else {
            item {
                SectionCard(
                    title = "Daily study hours",
                    subtitle = "Regular minutes available per day",
                ) {
                    DAY_NAMES.forEach { (dow, name) ->
                        val draft = rows[dow] ?: DayDraft("0", "0", false)
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(Modifier.width(54.dp)) {
                                Text(name, style = MaterialTheme.typography.bodyMedium)
                                if (dow == Dates.today().dayOfWeek.value) {
                                    Pill("Today", filled = true)
                                }
                            }
                            NumberField(
                                label = "Regular h",
                                value = draft.regular,
                                onValue = { value ->
                                    rows = rows + (dow to draft.copy(regular = value))
                                },
                                modifier = Modifier.weight(1f),
                            )
                            NumberField(
                                label = "Bonus h",
                                value = draft.bonus,
                                onValue = { value ->
                                    rows = rows + (dow to draft.copy(bonus = value))
                                },
                                modifier = Modifier.weight(1f),
                            )
                            Checkbox(
                                checked = draft.off,
                                onCheckedChange = { value ->
                                    rows = rows + (dow to draft.copy(off = value))
                                },
                            )
                        }
                    }
                    Text(
                        "Tick the box to mark a full day off. Bonus hours are only used when real free time allows it.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        item {
            SectionCard(title = "Daily routine and deductions", subtitle = "Protects the other 24-hour commitments") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField("Sleep hours", sleep, { sleep = it }, suffix = "h", modifier = Modifier.weight(1f))
                    NumberField("Exercise", exercise, { exercise = it }, suffix = "min", decimal = false, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField("Commute", commute, { commute = it }, suffix = "min", decimal = false, modifier = Modifier.weight(1f))
                    NumberField("Meals & chores", meals, { meals = it }, suffix = "min", decimal = false, modifier = Modifier.weight(1f))
                }
                NumberField("Other commitments", other, { other = it }, suffix = "min", decimal = false)
                CheckRow("Deduct sleep", deductSleep) { deductSleep = it }
                CheckRow("Deduct meals, chores and exercise", deductRoutine) { deductRoutine = it }
                CheckRow("Deduct commute", deductCommute) { deductCommute = it }
            }
        }
        item {
            RecoveryWindowCard(
                policy = recoveryPolicy,
                weeklyUsableMinutes = weekUsableMinutes,
                onPolicyChange = { recoveryPolicy = it.normalised() },
                enabled = !busy,
            )
        }
        item {
            SectionCard(title = "This week's capacity", subtitle = "Calculated from saved availability") {
                Text(
                    "Free study hours after work, sleep and routine. Save your edits to update this preview.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                week.days.forEach { day ->
                    MiniBar(
                        label = Dates.pretty(day.date, "EEE dd MMM") + if (day.date == Dates.today()) " · today" else "",
                        value = if (day.isOff) "Day off" else "${Dates.formatHours(day.freeHours)} free",
                        fraction = (day.freeHours / maxFree).toFloat().coerceIn(0f, 1f),
                        color = when {
                            day.isOff -> MaterialTheme.colorScheme.outline
                            day.freeHours <= 0 -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.secondary
                        },
                    )
                    if (day.warnings.isNotEmpty()) {
                        Text(
                            "  " + day.warnings.first(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        item {
            SectionCard(
                title = "Work shifts",
                subtitle = "Optional fixed blocks that reduce study time",
                trailing = {
                    IconButton(onClick = onAddShift) {
                        Icon(Icons.Filled.Add, contentDescription = "Add shift")
                    }
                },
            ) {
                if (snapshot.shifts.isEmpty()) {
                    Text(
                        "No shifts. Add one if your work pattern changes which hours are studyable.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    snapshot.shifts.forEachIndexed { index, shift ->
                        if (index > 0) HorizontalDivider()
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Filled.Schedule,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.secondary,
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(shift.name, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "${maskLabel(shift.daysMask)} · ${clock(shift.workStartMinute)}–${clock(shift.workEndMinute)}" +
                                        if (shift.commuteMinutes > 0) " · ${shift.commuteMinutes}m commute" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (!shift.isActive) Pill("Inactive")
                            IconButton(onClick = { onDeleteShift(shift.id) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Delete shift", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
        item {
            SectionCard(
                title = "Date overrides",
                subtitle = "Holidays, travel, exams and unusually free days",
                trailing = {
                    IconButton(onClick = onAddOverride) {
                        Icon(Icons.Filled.Add, contentDescription = "Add override")
                    }
                },
            ) {
                if (snapshot.overrides.isEmpty()) {
                    Text(
                        "No overrides. Add one for a day that does not follow the usual pattern.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    snapshot.overrides.sortedBy { it.date }.forEachIndexed { index, override ->
                        if (index > 0) HorizontalDivider()
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Filled.EventBusy,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.secondary,
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    Dates.parse(override.date)?.let { Dates.pretty(it, "EEE, dd MMM yyyy") } ?: override.date,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    buildString {
                                        if (override.isOff) append("Day off")
                                        else {
                                            append(if (override.regularHours != null) "${Dates.formatHours(override.regularHours)} regular" else "Usual hours")
                                            if (override.bonusHours != null) append(" + ${Dates.formatHours(override.bonusHours)} bonus")
                                        }
                                        if (override.note.isNotBlank()) append(" · ${override.note}")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = { onDeleteOverride(override) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Delete override", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
        item {
            Button(
                onClick = {
                    if (advanced) {
                        val entityRows = (1..7).map { dow ->
                            val draft = rows[dow] ?: DayDraft("0", "0", false)
                            WeeklyAvailabilityEntity(
                                profileId = profile.id,
                                dayOfWeek = dow,
                                regularHours = draft.regular.toDoubleOrNull() ?: 0.0,
                                bonusHours = draft.bonus.toDoubleOrNull() ?: 0.0,
                                isOff = draft.off,
                            )
                        }
                        onSaveAdvanced(profile, entityRows, routine, recoveryPolicy)
                    } else {
                        onSaveBasic(weeklyTarget.toDoubleOrNull() ?: -1.0, bonusEnabled, routine, recoveryPolicy)
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (busy) "Saving…" else "Save availability")
            }
        }
        item {
            InfoBanner(
                title = "Availability only changes future plans",
                text = "Sessions already logged and completed blocks stay exactly as recorded. Regenerate the plan after changing availability.",
                tone = BannerTone.INFO,
            )
        }
    }
}

@Composable
private fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun ShiftDialog(
    onDismiss: () -> Unit,
    onSave: (ShiftPatternEntity) -> Unit,
) {
    var name by remember { mutableStateOf("Work") }
    var mask by remember { mutableStateOf(0b0011111) }
    var start by remember { mutableStateOf("09:00") }
    var end by remember { mutableStateOf("17:00") }
    var commuteMin by remember { mutableStateOf("0") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a work shift") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Shift name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Days", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DAY_NAMES.forEach { (dow, day) ->
                        val bit = 1 shl (dow - 1)
                        FilterChip(
                            selected = mask and bit != 0,
                            onClick = { mask = mask xor bit },
                            label = { Text(day) },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = start,
                        onValueChange = { start = it },
                        label = { Text("Start HH:mm") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = end,
                        onValueChange = { end = it },
                        label = { Text("End HH:mm") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                NumberField(label = "Commute minutes", value = commuteMin, onValue = { commuteMin = it }, decimal = false)
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val startMin = parseClock(start)
                val endMin = parseClock(end)
                when {
                    name.isBlank() -> error = "Enter a shift name."
                    mask == 0 -> error = "Choose at least one day."
                    startMin == null || endMin == null -> error = "Use 24-hour HH:mm times."
                    endMin <= startMin -> error = "End time must be after start time."
                    else -> onSave(
                        ShiftPatternEntity(
                            profileId = 0,
                            name = name.trim(),
                            workStartMinute = startMin,
                            workEndMinute = endMin,
                            commuteMinutes = commuteMin.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                            daysMask = mask,
                            isActive = true,
                        ),
                    )
                }
            }) { Text("Save shift") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun OverrideDialog(
    date: LocalDate,
    onDismiss: () -> Unit,
    onSave: (LocalDate, Double?, Double?, Boolean, String) -> Unit,
) {
    var day by remember { mutableStateOf(date) }
    var regular by remember { mutableStateOf("") }
    var bonus by remember { mutableStateOf("") }
    var off by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Override one day") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DateField(label = "Date", date = day, onDate = { day = it })
                CheckRow("Full day off", off) { off = it }
                if (!off) {
                    NumberField(label = "Regular hours (blank = usual)", value = regular, onValue = { regular = it }, suffix = "h")
                    NumberField(label = "Bonus hours (optional)", value = bonus, onValue = { bonus = it }, suffix = "h")
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Note (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val reg = regular.takeIf { it.isNotBlank() }?.toDoubleOrNull()
                val bon = bonus.takeIf { it.isNotBlank() }?.toDoubleOrNull()
                if (regular.isNotBlank() && reg == null) error = "Enter a valid regular-hours number."
                else if (bonus.isNotBlank() && bon == null) error = "Enter a valid bonus-hours number."
                else onSave(day, reg, bon, off, note)
            }) { Text("Save override") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun fmt(value: Double): String =
    if (kotlin.math.abs(value - value.roundToInt()) < 0.01) value.roundToInt().toString()
    else String.format(java.util.Locale.US, "%.1f", value)

private fun parseClock(value: String): Int? {
    val parts = value.trim().split(":")
    if (parts.size != 2) return null
    val hour = parts[0].toIntOrNull() ?: return null
    val minute = parts[1].toIntOrNull() ?: return null
    if (hour !in 0..23 || minute !in 0..59) return null
    return hour * 60 + minute
}

private fun clock(minutes: Int): String =
    String.format(java.util.Locale.US, "%02d:%02d", (minutes / 60).coerceIn(0, 23), (minutes % 60).coerceIn(0, 59))

private fun maskLabel(mask: Int): String {
    val days = DAY_NAMES.filter { mask and (1 shl (it.first - 1)) != 0 }.map { it.second }
    return if (days.isEmpty()) "No days" else days.joinToString(", ")
}
