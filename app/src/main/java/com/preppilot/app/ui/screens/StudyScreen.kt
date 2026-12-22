package com.preppilot.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.preppilot.app.data.db.ActivityTypeEntity
import com.preppilot.app.data.db.DailyPlanBlockEntity
import com.preppilot.app.data.db.StudySessionEntity
import com.preppilot.app.data.db.TopicEntity
import com.preppilot.app.data.prefs.TimerState
import com.preppilot.app.domain.ActivityCategory
import com.preppilot.app.domain.BlockStatus
import com.preppilot.app.domain.Dates
import com.preppilot.app.domain.PlanKind
import com.preppilot.app.domain.ProjectSnapshot
import com.preppilot.app.domain.SessionStatus
import com.preppilot.app.ui.AppViewModel
import com.preppilot.app.ui.components.BannerTone
import com.preppilot.app.ui.components.ConfirmDialog
import com.preppilot.app.ui.components.EmptyState
import com.preppilot.app.ui.components.InfoBanner
import com.preppilot.app.ui.components.LoadingState
import com.preppilot.app.ui.components.MiniBar
import com.preppilot.app.ui.components.NumberField
import com.preppilot.app.ui.components.Pill
import com.preppilot.app.ui.components.PrepScreen
import com.preppilot.app.ui.components.ProgressLine
import com.preppilot.app.ui.components.SectionCard
import com.preppilot.app.ui.components.SelectField
import com.preppilot.app.ui.components.StatTile
import com.preppilot.app.ui.theme.Semantic
import com.preppilot.app.ui.viewModelFactory
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.max
import kotlin.math.roundToInt

private data class LogRequest(
    val block: DailyPlanBlockEntity? = null,
    val topicId: Long? = null,
    val activityTypeId: Long? = null,
    val minutes: String = "60",
)

@Composable
fun StudyScreen(
    appVm: AppViewModel,
    projectId: Long,
    onOpenPlanner: () -> Unit,
) {
    val vm: StudyViewModel = viewModel(
        key = "study-$projectId",
        factory = viewModelFactory { StudyViewModel(appVm.repository, appVm.timerStore, projectId) },
    )
    val snapshot by vm.snapshot.collectAsStateWithLifecycle()
    val timer by vm.timer.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()

    var logRequest by remember { mutableStateOf<LogRequest?>(null) }
    var showFinish by remember { mutableStateOf(false) }
    var showDiscard by remember { mutableStateOf(false) }
    var deleteSessionId by remember { mutableStateOf<Long?>(null) }
    val snackbar = remember { SnackbarHostState() }

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(timer?.isRunning, timer?.startedAtMillis) {
        while (timer?.isRunning == true) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }

    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            vm.clearMessage()
        }
    }

    val todayKey = Dates.format(today)
    val snap = snapshot
    val ownTimer = timer?.takeIf { it.projectId == projectId }

    val todayBlocks = remember(snap, todayKey) {
        snap?.blocks?.filter { it.date == todayKey }?.sortedBy { it.id } ?: emptyList()
    }
    val todaySessions = remember(snap, todayKey) {
        snap?.sessions?.filter { it.date == todayKey }?.sortedByDescending { it.createdAt } ?: emptyList()
    }
    val targetMinutes = todayBlocks.filter { it.status != BlockStatus.SKIPPED.name && it.status != BlockStatus.MOVED.name }
        .sumOf { it.plannedMinutes }
    val actualMinutes = todaySessions.filter { it.status != SessionStatus.SKIPPED.name }.sumOf { it.actualMinutes }
    val achievement = if (targetMinutes > 0) (actualMinutes.toDouble() / targetMinutes * 100.0).coerceAtMost(199.0)
    else if (actualMinutes > 0) 100.0 else 0.0

    PrepScreen(
        title = "Study",
        actions = {
            IconButton(onClick = {
                vm.refreshToday()
                now = System.currentTimeMillis()
            }) { Icon(Icons.Filled.Refresh, contentDescription = "Refresh today") }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (snap == null) {
                LoadingState()
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (timer != null && timer!!.projectId != projectId) {
                        item {
                            InfoBanner(
                                title = "A timer is running in another project",
                                text = "Switch to that project from Home to finish or discard it. Starting a timer here would replace it.",
                                tone = BannerTone.WARNING,
                            )
                        }
                    }
                    item {
                        if (ownTimer == null) {
                            TimerSetupCard(
                                snapshot = snap,
                                onStart = { topicId, activityId -> vm.startTimer(topicId, activityId) },
                                onManual = {
                                    logRequest = LogRequest(
                                        topicId = snap.activeTopics.firstOrNull()?.id,
                                        activityTypeId = snap.activityTypes
                                            .firstOrNull { ActivityCategory.from(it.category) == ActivityCategory.LEARNING }?.id,
                                    )
                                },
                                hasTopics = snap.activeTopics.isNotEmpty(),
                            )
                        } else {
                            ActiveTimerCard(
                                timer = ownTimer,
                                snapshot = snap,
                                now = now,
                                busy = busy,
                                onPause = vm::pauseTimer,
                                onResume = vm::resumeTimer,
                                onFinish = { showFinish = true },
                                onDiscard = { showDiscard = true },
                            )
                        }
                    }
                    item {
                        TodaySummaryCard(
                            targetMinutes = targetMinutes,
                            actualMinutes = actualMinutes,
                            achievement = achievement,
                            sessions = todaySessions.count { it.status != SessionStatus.SKIPPED.name },
                            onManual = {
                                logRequest = LogRequest(
                                    topicId = snap.activeTopics.firstOrNull()?.id,
                                    activityTypeId = snap.activityTypes
                                        .firstOrNull { ActivityCategory.from(it.category) == ActivityCategory.LEARNING }?.id,
                                )
                            },
                            onOpenPlanner = onOpenPlanner,
                        )
                    }
                    item {
                        TodayPlanCard(
                            snapshot = snap,
                            blocks = todayBlocks,
                            onStartBlock = vm::startForBlock,
                            onLogBlock = { block ->
                                val category = when (PlanKind.from(block.kind)) {
                                    PlanKind.LEARNING -> ActivityCategory.LEARNING
                                    PlanKind.PRACTICE -> ActivityCategory.PRACTICE
                                    PlanKind.REVISION -> ActivityCategory.REVISION
                                    PlanKind.TEST -> ActivityCategory.TEST
                                    PlanKind.OTHER -> ActivityCategory.OTHER
                                }
                                logRequest = LogRequest(
                                    block = block,
                                    topicId = block.topicId,
                                    activityTypeId = snap.activityTypes
                                        .firstOrNull { ActivityCategory.from(it.category) == category }?.id,
                                    minutes = block.plannedMinutes.toString(),
                                )
                            },
                            onOpenPlanner = onOpenPlanner,
                        )
                    }
                    item {
                        RecentSessionsCard(
                            snapshot = snap,
                            sessions = todaySessions,
                            onDelete = { deleteSessionId = it },
                        )
                    }
                    item {
                        InfoBanner(
                            title = "Timer safety",
                            text = "The running timer is saved on this device. If Android closes the app, reopen PrepPilot and the elapsed time is still there.",
                            tone = BannerTone.INFO,
                        )
                    }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(12.dp))
        }
    }

    val request = logRequest
    if (request != null && snapshot != null) {
        QuickLogDialog(
            draft = request,
            snapshot = snapshot!!,
            busy = busy,
            onDismiss = { logRequest = null },
            onSave = { topicId, activityId, minutes, status, notes, attempted, correct, incorrect ->
                vm.quickLog(
                    topicId = topicId,
                    activityTypeId = activityId,
                    block = request.block,
                    minutes = minutes,
                    status = status,
                    notes = notes,
                    attempted = attempted,
                    correct = correct,
                    incorrect = incorrect,
                )
                logRequest = null
            },
        )
    }

    if (showFinish && ownTimer != null) {
        FinishTimerDialog(
            timer = ownTimer,
            busy = busy,
            onDismiss = { showFinish = false },
            onSave = { minutes, status, notes ->
                vm.finishTimer(minutes, status, notes)
                showFinish = false
            },
        )
    }

    if (showDiscard) {
        ConfirmDialog(
            title = "Discard this timer?",
            message = "The elapsed time will not be logged. This cannot be undone.",
            confirmLabel = "Discard",
            onConfirm = { vm.discardTimer() },
            onDismiss = { showDiscard = false },
        )
    }

    val deleteTarget = deleteSessionId
    if (deleteTarget != null) {
        ConfirmDialog(
            title = "Delete this session?",
            message = "This removes the logged time from history. The plan block keeps its current status.",
            onConfirm = { vm.deleteSession(deleteTarget) },
            onDismiss = { deleteSessionId = null },
        )
    }
}

@Composable
private fun TimerSetupCard(
    snapshot: ProjectSnapshot,
    onStart: (Long?, Long?) -> Unit,
    onManual: () -> Unit,
    hasTopics: Boolean,
) {
    val topics = snapshot.activeTopics
    val activities = snapshot.activityTypes
    var topicId by rememberSaveable { mutableStateOf<Long?>(null) }
    var activityId by rememberSaveable { mutableStateOf<Long?>(null) }

    val topic = topics.firstOrNull { it.id == topicId } ?: topics.firstOrNull()
    val activity = activities.firstOrNull { it.id == activityId }
        ?: activities.firstOrNull { ActivityCategory.from(it.category) == ActivityCategory.LEARNING }
        ?: activities.firstOrNull()

    SectionCard(
        title = "Focus timer",
        subtitle = "Counts real study time · survives app restarts",
    ) {
        if (!hasTopics) {
            Text(
                "Add at least one topic in the syllabus before using the timer.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            SelectField(
                label = "Topic",
                options = topics,
                selected = topic,
                display = { it.name },
                onSelect = { topicId = it.id },
            )
            Spacer(Modifier.height(10.dp))
            SelectField(
                label = "Activity",
                options = activities,
                selected = activity,
                display = { it.name },
                onSelect = { activityId = it.id },
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onStart(topic?.id, activity?.id) },
                    enabled = topic != null,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Start timer")
                }
                OutlinedButton(onClick = onManual, enabled = topic != null, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Log manually")
                }
            }
        }
    }
}

@Composable
private fun ActiveTimerCard(
    timer: TimerState,
    snapshot: ProjectSnapshot,
    now: Long,
    busy: Boolean,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onFinish: () -> Unit,
    onDiscard: () -> Unit,
) {
    val elapsed = timer.elapsedMs(now)
    val elapsedMinutes = (elapsed / 60_000.0)
    val topic = snapshot.topic(timer.topicId)
    val activity = snapshot.activityType(timer.activityTypeId)
    SectionCard(
        title = "Timer running",
        subtitle = topic?.name ?: "Topic removed",
        trailing = {
            Pill(if (timer.isRunning) "Running" else "Paused", filled = true)
        },
    ) {
        Text(
            formatElapsed(elapsed),
            style = MaterialTheme.typography.displaySmall,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
        )
        Text(
            "${activity?.name ?: "Study"}${if (timer.plannedMinutes > 0) " · target ${Dates.formatMinutes(timer.plannedMinutes)}" else ""}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
        )
        if (timer.plannedMinutes > 0) {
            Spacer(Modifier.height(10.dp))
            ProgressLine(
                label = "Against block target",
                progress = (elapsedMinutes / timer.plannedMinutes * 100.0).coerceAtMost(199.0),
                valueText = "${elapsedMinutes.roundToInt()}m / ${Dates.formatMinutes(timer.plannedMinutes)}",
                color = Semantic.done,
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (timer.isRunning) {
                FilledTonalButton(onClick = onPause, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Pause, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Pause")
                }
            } else {
                FilledTonalButton(onClick = onResume, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Resume")
                }
            }
            Button(onClick = onFinish, enabled = !busy, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Finish")
            }
        }
        TextButton(onClick = onDiscard, modifier = Modifier.fillMaxWidth()) {
            Text("Discard timer", color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun TodaySummaryCard(
    targetMinutes: Int,
    actualMinutes: Int,
    achievement: Double,
    sessions: Int,
    onManual: () -> Unit,
    onOpenPlanner: () -> Unit,
) {
    SectionCard(
        title = "Today",
        subtitle = Dates.pretty(Dates.today(), "EEEE, dd MMM"),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("Target", Dates.formatMinutes(targetMinutes), modifier = Modifier.weight(1f))
            StatTile("Logged", Dates.formatMinutes(actualMinutes), accent = Semantic.done, modifier = Modifier.weight(1f))
            StatTile("Sessions", sessions.toString(), accent = Semantic.warning, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        ProgressLine(
            label = "Achievement",
            progress = achievement,
            valueText = "${achievement.roundToInt()}%",
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onManual, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Log study")
            }
            OutlinedButton(onClick = onOpenPlanner, modifier = Modifier.weight(1f)) {
                Text("View plan")
            }
        }
    }
}

@Composable
private fun TodayPlanCard(
    snapshot: ProjectSnapshot,
    blocks: List<DailyPlanBlockEntity>,
    onStartBlock: (DailyPlanBlockEntity) -> Unit,
    onLogBlock: (DailyPlanBlockEntity) -> Unit,
    onOpenPlanner: () -> Unit,
) {
    SectionCard(
        title = "Today's plan",
        subtitle = if (blocks.isEmpty()) "Nothing scheduled" else "${blocks.size} block(s)",
        trailing = {
            TextButton(onClick = onOpenPlanner) { Text("Plan") }
        },
    ) {
        if (blocks.isEmpty()) {
            EmptyState(
                icon = Icons.Filled.Timer,
                title = "No blocks today",
                message = "Open the planner to add a block or generate a weekly plan.",
                actionLabel = "Open planner",
                onAction = onOpenPlanner,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                blocks.forEach { block ->
                    val topic = snapshot.topic(block.topicId)
                    val status = BlockStatus.from(block.status)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        block.label.ifBlank { PlanKind.from(block.kind).label },
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "${topic?.name ?: "General"} · ${PlanKind.from(block.kind).label} · ${Dates.formatMinutes(block.plannedMinutes)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (block.isRecovery) {
                                        Pill("Recovery", color = MaterialTheme.colorScheme.tertiary)
                                    }
                                    Pill(
                                        status.label,
                                        color = if (status == BlockStatus.DONE) Semantic.done else MaterialTheme.colorScheme.secondary,
                                    )
                                }
                            }
                            if (status != BlockStatus.DONE) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TextButton(
                                        onClick = { onStartBlock(block) },
                                        enabled = block.topicId != null,
                                    ) {
                                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(3.dp))
                                        Text("Time")
                                    }
                                    TextButton(onClick = { onLogBlock(block) }) {
                                        Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(3.dp))
                                        Text(if (status == BlockStatus.SKIPPED) "Log anyway" else "Log done")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentSessionsCard(
    snapshot: ProjectSnapshot,
    sessions: List<StudySessionEntity>,
    onDelete: (Long) -> Unit,
) {
    SectionCard(
        title = "Today's sessions",
        subtitle = "${sessions.size} recorded",
    ) {
        if (sessions.isEmpty()) {
            Text(
                "No sessions yet. Start the timer or log a session manually.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                sessions.forEachIndexed { index, session ->
                    if (index > 0) HorizontalDivider()
                    var menu by remember { mutableStateOf(false) }
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                            Icon(
                                Icons.Filled.History,
                                contentDescription = null,
                                modifier = Modifier.padding(7.dp).size(16.dp),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                snapshot.topicName(session.topicId),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                buildString {
                                    append(Dates.formatMinutes(session.actualMinutes))
                                    append(" · ")
                                    append(snapshot.activityType(session.activityTypeId)?.name ?: "Study")
                                    append(" · ")
                                    append(
                                        Instant.ofEpochMilli(session.createdAt)
                                            .atZone(ZoneId.systemDefault())
                                            .toLocalTime()
                                            .format(DateTimeFormatter.ofPattern("HH:mm")),
                                    )
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (session.status == SessionStatus.SKIPPED.name) {
                            Pill("Skipped", Semantic.warning)
                        }
                        Box {
                            IconButton(onClick = { menu = true }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "Session actions", modifier = Modifier.size(18.dp))
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Delete session") },
                                    leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                                    onClick = {
                                        menu = false
                                        onDelete(session.id)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickLogDialog(
    draft: LogRequest,
    snapshot: ProjectSnapshot,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (Long?, Long?, Int, SessionStatus, String, Int, Int, Int) -> Unit,
) {
    val topics = snapshot.activeTopics
    val activities = snapshot.activityTypes
    var topicId by remember(draft) { mutableStateOf(draft.topicId ?: topics.firstOrNull()?.id) }
    var activityId by remember(draft) {
        mutableStateOf(
            draft.activityTypeId
                ?: activities.firstOrNull { ActivityCategory.from(it.category) == ActivityCategory.LEARNING }?.id,
        )
    }
    var minutes by remember(draft) { mutableStateOf(draft.minutes) }
    var status by remember(draft) { mutableStateOf(SessionStatus.COMPLETED) }
    var notes by remember(draft) { mutableStateOf("") }
    var attempted by remember(draft) { mutableStateOf(if (draft.block?.kind == PlanKind.TEST.name) "0" else "") }
    var correct by remember(draft) { mutableStateOf("") }
    var incorrect by remember(draft) { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val topic = topics.firstOrNull { it.id == topicId }
    val activity = activities.firstOrNull { it.id == activityId }
    val category = ActivityCategory.from(activity?.category ?: "LEARNING")
    val asksQuestions = category == ActivityCategory.PRACTICE || category == ActivityCategory.TEST

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (draft.block != null) "Log this block" else "Log study session") },
        text = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SelectField(
                    label = "Topic",
                    options = topics,
                    selected = topic,
                    display = { it.name },
                    onSelect = { topicId = it.id },
                )
                SelectField(
                    label = "Activity",
                    options = activities,
                    selected = activity,
                    display = { it.name },
                    onSelect = { activityId = it.id },
                )
                NumberField(
                    label = "Minutes studied",
                    value = minutes,
                    onValue = { minutes = it },
                    suffix = "min",
                    decimal = false,
                )
                SelectField(
                    label = "Session status",
                    options = SessionStatus.entries,
                    selected = status,
                    display = { it.label },
                    onSelect = { status = it },
                )
                if (asksQuestions && status != SessionStatus.SKIPPED) {
                    NumberField(
                        label = "Questions attempted",
                        value = attempted,
                        onValue = { attempted = it },
                        decimal = false,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberField(
                            label = "Correct",
                            value = correct,
                            onValue = { correct = it },
                            decimal = false,
                            modifier = Modifier.weight(1f),
                        )
                        NumberField(
                            label = "Incorrect",
                            value = incorrect,
                            onValue = { incorrect = it },
                            decimal = false,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                InfoBanner(
                    "Only actual study time is stored. This entry is added to today's history and never recalculated by the planner.",
                    tone = BannerTone.INFO,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (topicId == null) {
                    error = "Choose a topic."
                    return@TextButton
                }
                if (status != SessionStatus.SKIPPED && (minutes.toIntOrNull() ?: 0) <= 0) {
                    error = "Enter minutes studied, or mark the session as skipped."
                    return@TextButton
                }
                onSave(
                    topicId,
                    activityId,
                    minutes.toIntOrNull() ?: 0,
                    status,
                    notes.trim(),
                    attempted.toIntOrNull() ?: 0,
                    correct.toIntOrNull() ?: 0,
                    incorrect.toIntOrNull() ?: 0,
                )
            }, enabled = !busy) { Text("Save session") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun FinishTimerDialog(
    timer: TimerState,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (Int, SessionStatus, String) -> Unit,
) {
    val elapsedMinutes = max(1, (timer.elapsedMs() / 60_000.0).roundToInt())
    var minutes by remember(timer) { mutableStateOf(elapsedMinutes.toString()) }
    var status by remember(timer) { mutableStateOf(SessionStatus.COMPLETED) }
    var notes by remember(timer) { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Finish timer") },
        text = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                InfoBanner(
                    "Elapsed: ${Dates.formatMinutes(elapsedMinutes)}. Adjust only if you want the logged time to differ from the timer.",
                    tone = BannerTone.INFO,
                )
                NumberField(
                    label = "Minutes to log",
                    value = minutes,
                    onValue = { minutes = it },
                    suffix = "min",
                    decimal = false,
                )
                SelectField(
                    label = "How did it go?",
                    options = listOf(SessionStatus.COMPLETED, SessionStatus.PARTIALLY_COMPLETED),
                    selected = status,
                    display = { it.label },
                    onSelect = { status = it },
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val parsed = minutes.toIntOrNull()
                if (parsed == null || parsed <= 0) {
                    error = "Enter at least one minute."
                } else {
                    onSave(parsed, status, notes.trim())
                }
            }, enabled = !busy) { Text("Save session") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun formatElapsed(ms: Long): String {
    val totalSeconds = (ms / 1_000).coerceAtLeast(0)
    val hours = totalSeconds / 3_600
    val minutes = (totalSeconds % 3_600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(java.util.Locale.US, "%02d:%02d", minutes, seconds)
    }
}
