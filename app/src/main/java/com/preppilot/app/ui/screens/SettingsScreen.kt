package com.preppilot.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.preppilot.app.data.db.AppSettingsEntity
import com.preppilot.app.data.db.MasteryTemplateEntity
import com.preppilot.app.domain.ActivityCategory
import com.preppilot.app.domain.Dates
import com.preppilot.app.domain.Priority
import com.preppilot.app.domain.ThemeMode
import com.preppilot.app.ui.AppViewModel
import com.preppilot.app.ui.components.BannerTone
import com.preppilot.app.ui.components.ConfirmDialog
import com.preppilot.app.ui.components.DateField
import com.preppilot.app.ui.components.InfoBanner
import com.preppilot.app.ui.components.LoadingState
import com.preppilot.app.ui.components.NumberField
import com.preppilot.app.ui.components.Pill
import com.preppilot.app.ui.components.PrepScreen
import com.preppilot.app.ui.components.SectionCard
import com.preppilot.app.ui.components.SelectField
import com.preppilot.app.ui.theme.Semantic
import com.preppilot.app.ui.viewModelFactory
import kotlin.math.roundToInt

private val WEEK_DAYS = listOf(
    1 to "Monday",
    2 to "Tuesday",
    3 to "Wednesday",
    4 to "Thursday",
    5 to "Friday",
    6 to "Saturday",
    7 to "Sunday",
)

private data class MasteryOption(val id: Long?, val label: String)

private fun formatPct(value: Double): String =
    if (kotlin.math.abs(value - value.roundToInt()) < 0.01) value.roundToInt().toString()
    else String.format(java.util.Locale.US, "%.1f", value)

@Composable
fun SettingsScreen(
    appVm: AppViewModel,
    projectId: Long,
    onBack: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenAvailability: () -> Unit,
    onOpenIntegrity: () -> Unit,
    onOpenPlanner: () -> Unit,
    onEditSetup: () -> Unit,
) {
    val context = LocalContext.current
    val vm: SettingsViewModel = viewModel(
        key = "settings-$projectId",
        factory = viewModelFactory { SettingsViewModel(appVm.repository, context.applicationContext, projectId) },
    )
    val settings by vm.settings.collectAsStateWithLifecycle()
    val snapshot by vm.snapshot.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            vm.clearMessage()
        }
    }

    PrepScreen(title = "Settings", onBack = onBack) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            val current = settings
            if (current == null) {
                LoadingState()
            } else {
                SettingsContent(
                    vm = vm,
                    settings = current,
                    snapshot = snapshot,
                    onOpenBackup = onOpenBackup,
                    onOpenAvailability = onOpenAvailability,
                    onOpenIntegrity = onOpenIntegrity,
                    onOpenPlanner = onOpenPlanner,
                    onEditSetup = onEditSetup,
                )
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(12.dp))
        }
    }
}

@Composable
private fun SettingsContent(
    vm: SettingsViewModel,
    settings: AppSettingsEntity,
    snapshot: com.preppilot.app.domain.ProjectSnapshot?,
    onOpenBackup: () -> Unit,
    onOpenAvailability: () -> Unit,
    onOpenIntegrity: () -> Unit,
    onOpenPlanner: () -> Unit,
    onEditSetup: () -> Unit,
) {
    val context = LocalContext.current
    val templates = snapshot?.templates.orEmpty()

    var learning by rememberSaveable { mutableStateOf(formatPct(settings.learningRatio * 100)) }
    var revision by rememberSaveable { mutableStateOf(formatPct(settings.revisionSharePct)) }
    var utilization by rememberSaveable { mutableStateOf(formatPct(settings.planningUtilization * 100)) }
    var buffer by rememberSaveable { mutableStateOf(formatPct(settings.weeklyBufferPct * 100)) }
    var tolerance by rememberSaveable { mutableStateOf(formatPct(settings.behindToleranceHours)) }
    var inactivity by rememberSaveable { mutableStateOf(settings.inactivityDays.toString()) }
    var maxDaily by rememberSaveable { mutableStateOf(settings.maxDailyMinutes.toString()) }
    var focusLimit by rememberSaveable { mutableStateOf(settings.dailyTopicFocusLimit.toString()) }
    var minBlock by rememberSaveable { mutableStateOf(settings.minStudyBlockMinutes.toString()) }
    var weak by rememberSaveable { mutableStateOf(formatPct(settings.accuracyWeak)) }
    var strong by rememberSaveable { mutableStateOf(formatPct(settings.accuracyStrong)) }
    var minQuestions by rememberSaveable { mutableStateOf(settings.minQuestionsForAccuracy.toString()) }
    var weekStart by rememberSaveable { mutableStateOf(settings.weekStartDay) }
    var masteryTemplateId by rememberSaveable { mutableStateOf(settings.defaultMasteryTemplateId) }

    var hour by rememberSaveable { mutableStateOf(settings.reminderHour.toString()) }
    var minute by rememberSaveable { mutableStateOf(settings.reminderMinute.toString()) }
    var showAddActivity by remember { mutableStateOf(false) }
    var deleteActivityId by remember { mutableStateOf<Long?>(null) }
    var showProjectDialog by remember { mutableStateOf(false) }

    var permissionGranted by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionGranted = granted
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionCard(
                title = "Appearance",
                subtitle = "Navy light or dark theme",
                trailing = {
                    Icon(
                        Icons.Filled.Palette,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.secondary,
                    )
                },
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.themeMode == mode.name,
                            onClick = { vm.setTheme(mode) },
                            label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) },
                        )
                    }
                }
            }
        }
        item {
            SectionCard(
                title = "Current project",
                subtitle = "Configuration is data, not code",
                trailing = {
                    Icon(
                        Icons.Filled.CalendarMonth,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.secondary,
                    )
                },
            ) {
                if (snapshot == null) {
                    Text("Loading project…", style = MaterialTheme.typography.bodySmall)
                } else {
                    val project = snapshot.project
                    Text(project.name, style = MaterialTheme.typography.titleSmall)
                    Text(
                        "${project.examName} · ${Dates.parse(project.startDate)?.let { Dates.pretty(it) } ?: project.startDate}" +
                            " → ${Dates.parse(project.endDate)?.let { Dates.pretty(it) } ?: project.endDate}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { showProjectDialog = true }, modifier = Modifier.weight(1f)) {
                            Text("Edit details")
                        }
                        OutlinedButton(onClick = onEditSetup, modifier = Modifier.weight(1f)) {
                            Text("Exams & syllabus")
                        }
                    }
                }
            }
        }
        item {
            SectionCard(
                title = "Planning defaults",
                subtitle = "Used when generating new plans; history is never recalculated",
                trailing = {
                    Icon(
                        Icons.Filled.Timer,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.secondary,
                    )
                },
            ) {
                NumberField(label = "Learning share of study time", value = learning, onValue = { learning = it }, suffix = "%")
                NumberField(label = "Revision share of non-learning time", value = revision, onValue = { revision = it }, suffix = "%")
                NumberField(label = "Planning utilisation", value = utilization, onValue = { utilization = it }, suffix = "%")
                NumberField(label = "Weekly buffer kept free", value = buffer, onValue = { buffer = it }, suffix = "%")
                NumberField(label = "Behind tolerance", value = tolerance, onValue = { tolerance = it }, suffix = "h")
                NumberField(label = "Inactivity warning after", value = inactivity, onValue = { inactivity = it }, suffix = "days", decimal = false)
                NumberField(label = "Maximum study minutes per day", value = maxDaily, onValue = { maxDaily = it }, suffix = "min", decimal = false)
                NumberField(label = "Preferred topics per day", value = focusLimit, onValue = { focusLimit = it }, suffix = "topics", decimal = false)
                NumberField(label = "Minimum meaningful block", value = minBlock, onValue = { minBlock = it }, suffix = "min", decimal = false)
                SelectField(
                    label = "Week starts on",
                    options = WEEK_DAYS,
                    selected = WEEK_DAYS.firstOrNull { it.first == weekStart },
                    display = { it.second },
                    onSelect = { weekStart = it.first },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField("Weak accuracy below", weak, { weak = it }, suffix = "%", modifier = Modifier.weight(1f))
                    NumberField("Strong accuracy from", strong, { strong = it }, suffix = "%", modifier = Modifier.weight(1f))
                }
                NumberField(
                    label = "Minimum questions before accuracy counts",
                    value = minQuestions,
                    onValue = { minQuestions = it },
                    decimal = false,
                )
                val options = remember(templates) {
                    listOf(MasteryOption(null, "Automatic (template marked default)")) +
                        templates.map { MasteryOption(it.id, it.name) }
                }
                SelectField(
                    label = "Default mastery template",
                    options = options,
                    selected = options.firstOrNull { it.id == masteryTemplateId } ?: options.first(),
                    display = { it.label },
                    onSelect = { masteryTemplateId = it.id },
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        vm.savePlanning(
                            learningRatioPct = learning.toDoubleOrNull() ?: -1.0,
                            revisionSharePct = revision.toDoubleOrNull() ?: -1.0,
                            utilizationPct = utilization.toDoubleOrNull() ?: -1.0,
                            bufferPct = buffer.toDoubleOrNull() ?: -1.0,
                            behindToleranceHours = tolerance.toDoubleOrNull() ?: -1.0,
                            inactivityDays = inactivity.toIntOrNull() ?: 0,
                            maxDailyMinutes = maxDaily.toIntOrNull() ?: 0,
                            dailyTopicFocusLimit = focusLimit.toIntOrNull() ?: 0,
                            minStudyBlockMinutes = minBlock.toIntOrNull() ?: 0,
                            accuracyWeak = weak.toDoubleOrNull() ?: -1.0,
                            accuracyStrong = strong.toDoubleOrNull() ?: -1.0,
                            minQuestions = minQuestions.toIntOrNull() ?: 0,
                            weekStartDay = weekStart,
                            masteryTemplateId = masteryTemplateId,
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Save planning defaults") }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Your saved sessions and completed blocks are untouched by these changes.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            SectionCard(
                title = "Daily reminder",
                subtitle = "Local notification only — no account, no cloud",
                trailing = {
                    Icon(
                        Icons.Filled.Notifications,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.secondary,
                    )
                },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Enable reminders", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Exam countdown, today's plan and due retests.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = settings.notificationsEnabled,
                        onCheckedChange = { vm.setNotificationsEnabled(it) },
                    )
                }
                if (!permissionGranted) {
                    Spacer(Modifier.height(8.dp))
                    InfoBanner(
                        title = "Notification permission is off",
                        text = "Android needs permission before PrepPilot can post the daily summary.",
                        tone = BannerTone.WARNING,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                        Text("Allow notifications")
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField("Hour", hour, { hour = it }, decimal = false, modifier = Modifier.weight(1f))
                    NumberField("Minute", minute, { minute = it }, decimal = false, modifier = Modifier.weight(1f))
                }
                TextButton(onClick = {
                    vm.setReminderTime(hour.toIntOrNull() ?: -1, minute.toIntOrNull() ?: -1)
                }) { Text("Save reminder time (${hour.padStart(2, '0')}:${minute.padStart(2, '0')})") }
                CheckRow(
                    label = "Exam countdown reminders",
                    checked = settings.countdownReminders,
                    onChange = { vm.setReminderFlags(it, settings.revisionReminders, settings.mockReminders) },
                )
                CheckRow(
                    label = "Revision and retest reminders",
                    checked = settings.revisionReminders,
                    onChange = { vm.setReminderFlags(settings.countdownReminders, it, settings.mockReminders) },
                )
                CheckRow(
                    label = "Mock test check-ins",
                    checked = settings.mockReminders,
                    onChange = { vm.setReminderFlags(settings.countdownReminders, settings.revisionReminders, it) },
                )
            }
        }
        item {
            SectionCard(
                title = "Study activities",
                subtitle = if (snapshot == null) "Loading…" else "${snapshot.activityTypes.size} activity types",
                trailing = {
                    IconButton(onClick = { showAddActivity = true }) {
                        Icon(Icons.Filled.Add, contentDescription = "Add activity type")
                    }
                },
            ) {
                val activities = snapshot?.activityTypes.orEmpty()
                if (activities.isEmpty()) {
                    Text("No activity types yet.", style = MaterialTheme.typography.bodySmall)
                } else {
                    activities.forEachIndexed { index, activity ->
                        if (index > 0) HorizontalDivider()
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(activity.name, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "${ActivityCategory.from(activity.category).label}${if (activity.isBuiltIn) " · built in" else " · custom"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (!activity.isBuiltIn) {
                                IconButton(onClick = { deleteActivityId = activity.id }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Delete activity", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Categories drive the learning, practice and revision split. Existing sessions keep their category.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            SectionCard(title = "Availability & planning") {
                SettingsLink(
                    icon = Icons.Filled.CalendarMonth,
                    title = "Edit availability",
                    subtitle = "Weekly hours, shifts and date overrides",
                    onClick = onOpenAvailability,
                )
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                SettingsLink(
                    icon = Icons.Filled.Shield,
                    title = "Recovery window",
                    subtitle = "Weekly gap for unfinished topics and shields",
                    onClick = onOpenAvailability,
                )
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                SettingsLink(
                    icon = Icons.Filled.EventAvailable,
                    title = "Open Planner",
                    subtitle = "Generate a plan or adjust future weeks",
                    onClick = onOpenPlanner,
                )
            }
        }
        item {
            SectionCard(title = "Data & safety") {
                SettingsLink(
                    icon = Icons.Filled.Backup,
                    title = "Backup & restore",
                    subtitle = "Full JSON backup plus sessions and syllabus CSV",
                    onClick = onOpenBackup,
                )
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                SettingsLink(
                    icon = Icons.Filled.HealthAndSafety,
                    title = "Data integrity check",
                    subtitle = "Read-only audit of totals, mastery, plans and mocks",
                    onClick = onOpenIntegrity,
                )
            }
        }
        item {
            SectionCard(title = "About PrepPilot") {
                Text("PrepPilot 1.0", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Offline-first preparation planner. All data stays in a local Room database; backups are files you control. No exam, subject or activity is hardcoded.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Pill("Local only · no account")
            }
        }
    }

    if (showProjectDialog && snapshot != null) {
        ProjectEditDialog(
            project = snapshot.project,
            onDismiss = { showProjectDialog = false },
            onSave = { name, exam, start, end, priority ->
                vm.saveProject(name, exam, start, end, priority)
                showProjectDialog = false
            },
        )
    }
    if (showAddActivity) {
        AddActivityDialog(
            onDismiss = { showAddActivity = false },
            onSave = { name, category, questions ->
                vm.addActivity(name, category, questions)
                showAddActivity = false
            },
        )
    }
    val del = deleteActivityId
    if (del != null) {
        ConfirmDialog(
            title = "Remove this activity type?",
            message = "It disappears from new logging options. Existing sessions keep the recorded activity label.",
            confirmLabel = "Remove",
            onConfirm = { vm.deleteActivity(del) },
            onDismiss = { deleteActivityId = null },
        )
    }
}

@Composable
private fun ProjectEditDialog(
    project: com.preppilot.app.data.db.ProjectEntity,
    onDismiss: () -> Unit,
    onSave: (String, String, java.time.LocalDate, java.time.LocalDate, Int) -> Unit,
) {
    var name by remember { mutableStateOf(project.name) }
    var exam by remember { mutableStateOf(project.examName) }
    var start by remember { mutableStateOf(Dates.parse(project.startDate) ?: Dates.today()) }
    var end by remember { mutableStateOf(Dates.parse(project.endDate) ?: Dates.today()) }
    var priority by remember { mutableStateOf(Priority.from(project.priority)) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Project details") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Project name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = exam,
                    onValueChange = { exam = it },
                    label = { Text("Exam name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                DateField(label = "Start date", date = start, onDate = { start = it })
                DateField(label = "End date", date = end, onDate = { end = it })
                SelectField(
                    label = "Priority",
                    options = Priority.entries,
                    selected = priority,
                    display = { it.label },
                    onSelect = { priority = it },
                )
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when {
                    name.isBlank() || exam.isBlank() -> error = "Enter both names."
                    end.isBefore(start) -> error = "The end date must be on or after the start date."
                    else -> onSave(name, exam, start, end, priority.value)
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun SettingsLink(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.padding(8.dp).size(18.dp),
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AddActivityDialog(
    onDismiss: () -> Unit,
    onSave: (String, ActivityCategory, Boolean) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(ActivityCategory.PRACTICE) }
    var requiresQuestions by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add an activity type") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Activity name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                SelectField(
                    label = "Category",
                    options = ActivityCategory.entries,
                    selected = category,
                    display = { it.label },
                    onSelect = { category = it },
                )
                CheckRow(
                    label = "This activity usually records question stats",
                    checked = requiresQuestions,
                    onChange = { requiresQuestions = it },
                )
                InfoBanner(
                    "Category decides how time counts toward learning, practice and revision totals.",
                    tone = BannerTone.INFO,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isNotBlank()) onSave(name, category, requiresQuestions)
            }) { Text("Add activity") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
