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
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.preppilot.app.data.db.DailyPlanBlockEntity
import com.preppilot.app.data.db.TopicEntity
import com.preppilot.app.domain.BlockStatus
import com.preppilot.app.domain.CapacityEngine
import com.preppilot.app.domain.Dates
import com.preppilot.app.domain.PlanKind
import com.preppilot.app.domain.PlanningEngine
import com.preppilot.app.domain.ProjectSnapshot
import com.preppilot.app.domain.RecoveryEngine
import com.preppilot.app.domain.RecoveryPolicy
import com.preppilot.app.domain.RecoveryWindows
import com.preppilot.app.ui.AppViewModel
import com.preppilot.app.ui.components.BannerTone
import com.preppilot.app.ui.components.ConfirmDialog
import com.preppilot.app.ui.components.DateField
import com.preppilot.app.ui.components.InfoBanner
import com.preppilot.app.ui.components.KeyValueRow
import com.preppilot.app.ui.components.LoadingState
import com.preppilot.app.ui.components.MiniBar
import com.preppilot.app.ui.components.NumberField
import com.preppilot.app.ui.components.Pill
import com.preppilot.app.ui.components.PrepScreen
import com.preppilot.app.ui.components.ProgressLine
import com.preppilot.app.ui.components.SectionCard
import com.preppilot.app.ui.components.SelectField
import com.preppilot.app.ui.components.StatTile
import com.preppilot.app.ui.components.StatusPill
import com.preppilot.app.ui.theme.Semantic
import com.preppilot.app.ui.viewModelFactory
import java.time.LocalDate
import kotlin.math.roundToInt

private data class BlockDraft(
    val blockId: Long = 0,
    val date: LocalDate,
    val topicId: Long? = null,
    val minutes: String = "60",
    val kind: PlanKind = PlanKind.LEARNING,
    val label: String = "",
    val recovery: Boolean = false,
)

@Composable
fun PlannerScreen(
    appVm: AppViewModel,
    projectId: Long,
    onOpenRecovery: () -> Unit = {},
) {
    val vm: PlannerViewModel = viewModel(
        key = "planner-$projectId",
        factory = viewModelFactory { PlannerViewModel(appVm.repository, projectId) },
    )
    val snapshot by vm.snapshot.collectAsStateWithLifecycle()
    val weekStart by vm.weekStart.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()

    var editor by remember { mutableStateOf<BlockDraft?>(null) }
    var deleteTarget by remember { mutableStateOf<DailyPlanBlockEntity?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            vm.clearMessage()
        }
    }

    val days = remember(weekStart) { Dates.weekDays(weekStart) }
    val keys = remember(days) { days.map { Dates.format(it) } }
    val weekBlocks = remember(snapshot, keys) {
        snapshot?.blocks?.filter { it.date in keys }?.sortedWith(compareBy({ it.date }, { it.id })) ?: emptyList()
    }
    val plannedByDay = remember(weekBlocks) {
        weekBlocks.filter { it.status != BlockStatus.MOVED.name }.groupBy { it.date }
            .mapValues { (_, v) -> v.sumOf { it.plannedMinutes } }
    }
    val actualByDay = remember(snapshot, keys) {
        snapshot?.sessions?.filter { it.date in keys && it.status != "SKIPPED" }
            ?.groupBy { it.date }?.mapValues { (_, v) -> v.sumOf { it.actualMinutes } } ?: emptyMap()
    }
    val weekCapacity = remember(snapshot, weekStart) {
        val snap = snapshot
        if (snap == null) null else CapacityEngine.weekCapacity(
            snap.profile,
            snap.weeklyAvailability,
            snap.shifts,
            snap.overrides,
            weekStart,
            snap.settings.weekStartDay,
        )
    }
    val pendingRecovery = remember(snapshot) {
        snapshot?.let { RecoveryEngine.preview(it)?.hasWork } == true
    }
    val recoveryWindowMinutes = remember(snapshot, weekStart) {
        val snap = snapshot ?: return@remember 0
        val policy = RecoveryPolicy.from(snap.profile)
        if (!policy.active) return@remember 0
        val capacities = CapacityEngine.capacitiesForWindow(
            snap.profile,
            snap.weeklyAvailability,
            snap.shifts,
            snap.overrides,
            com.preppilot.app.domain.DateWindow(weekStart, weekStart.plusDays(6)),
        )
        val usable = PlanningEngine.usableCapacity(capacities.values.toList(), snap.settings)
        RecoveryWindows.forWeeks(
            usableByDate = usable,
            weekStartDay = snap.settings.weekStartDay.coerceIn(1, 7),
            policy = policy,
            projectStart = Dates.parse(snap.project.startDate),
            projectEnd = Dates.parse(snap.project.endDate),
            minBlockMinutes = snap.settings.minStudyBlockMinutes,
        ).firstOrNull()?.windowMinutes ?: 0
    }
    val weekPlanned = plannedByDay.values.sum()
    val weekActual = actualByDay.values.sum()
    val allocations = remember(snapshot, weekStart) {
        val key = Dates.format(weekStart)
        snapshot?.allocations?.filter { it.weekStartDate == key }?.sortedByDescending { it.plannedHours } ?: emptyList()
    }
    val plan = remember(snapshot, weekStart) {
        val key = Dates.format(weekStart)
        snapshot?.plans?.firstOrNull { it.weekStartDate == key }
    }

    PrepScreen(
        title = "Planner",
        actions = {
            IconButton(onClick = vm::goToToday) {
                Icon(Icons.Filled.Today, contentDescription = "Go to this week")
            }
            IconButton(onClick = vm::generatePlan, enabled = !busy) {
                Icon(Icons.Filled.Refresh, contentDescription = "Generate plan")
            }
            var menu by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Plan options")
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Weekly recovery")
                                if (pendingRecovery) {
                                    Spacer(Modifier.width(6.dp))
                                    Box(
                                        Modifier
                                            .size(8.dp)
                                            .background(Semantic.warning, CircleShape),
                                    )
                                }
                            }
                        },
                        onClick = {
                            menu = false
                            onOpenRecovery()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Regenerate from today") },
                        onClick = {
                            menu = false
                            vm.generatePlan()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Clear future pending blocks") },
                        onClick = {
                            menu = false
                            showClearConfirm = true
                        },
                    )
                }
            }
        },
        floatingActionButton = {
            FloatingActionButton(onClick = {
                val start = if (Dates.today() in days) Dates.today() else weekStart
                editor = BlockDraft(date = start)
            }) {
                Icon(Icons.Filled.Add, contentDescription = "Add a block")
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            val snap = snapshot
            if (snap == null) {
                LoadingState()
            } else {
                val project = snap.project
                val projectStart = Dates.parse(project.startDate) ?: weekStart
                val projectEnd = Dates.parse(project.endDate) ?: weekStart
                val totalWeeks = Dates.weeksBetween(projectStart, projectEnd, snap.settings.weekStartDay).size.coerceAtLeast(1)
                val weekIndex = (Dates.daysBetween(
                    Dates.weekStart(projectStart, snap.settings.weekStartDay),
                    weekStart,
                ) / 7).toInt() + 1
                val isCurrentWeek = weekStart == Dates.weekStart(Dates.today(), snap.settings.weekStartDay)

                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        WeekNavigator(
                            weekStart = weekStart,
                            weekEnd = days.last(),
                            weekIndex = weekIndex.coerceIn(1, totalWeeks),
                            totalWeeks = totalWeeks,
                            isCurrentWeek = isCurrentWeek,
                            capacityHours = weekCapacity?.totalHours ?: 0.0,
                            onPrev = { vm.shiftWeek(-1) },
                            onNext = { vm.shiftWeek(1) },
                            onToday = vm::goToToday,
                            onJump = vm::jumpToWeek,
                        )
                    }
                    item {
                        CapacityCard(
                            weekPlannedMinutes = weekPlanned,
                            capacityHours = weekCapacity?.totalHours ?: 0.0,
                            planExists = plan != null,
                            planGeneratedAt = project.planGeneratedAt,
                            recoveryWindowMinutes = recoveryWindowMinutes,
                            busy = busy,
                            onGenerate = vm::generatePlan,
                        )
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatTile("Planned", Dates.formatMinutes(weekPlanned), modifier = Modifier.weight(1f))
                            StatTile("Logged", Dates.formatMinutes(weekActual), accent = Semantic.done, modifier = Modifier.weight(1f))
                            StatTile(
                                "Done",
                                "${weekBlocks.count { it.status == BlockStatus.DONE.name }}/${weekBlocks.count { it.status != BlockStatus.MOVED.name }}",
                                accent = Semantic.warning,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    if (allocations.isNotEmpty()) {
                        item {
                            AllocationsCard(snapshot = snap, allocations = allocations)
                        }
                    }
                    if (weekCapacity != null && weekCapacity.days.any { it.warnings.isNotEmpty() }) {
                        item {
                            val warning = weekCapacity.days.firstNotNullOfOrNull { it.warnings.firstOrNull() }
                            if (warning != null) {
                                InfoBanner(title = "Capacity note", text = warning, tone = BannerTone.WARNING)
                            }
                        }
                    }
                    items(days.size) { index ->
                        val day = days[index]
                        val key = Dates.format(day)
                        val capacity = weekCapacity?.days?.firstOrNull { it.date == day }
                        DayCard(
                            day = day,
                            capacityHours = capacity?.totalHours ?: 0.0,
                            capacityWarning = capacity?.warnings?.firstOrNull(),
                            plannedMinutes = plannedByDay[key] ?: 0,
                            actualMinutes = actualByDay[key] ?: 0,
                            blocks = weekBlocks.filter { it.date == key },
                            topicName = { snap.topic(it)?.name ?: "General" },
                            onAdd = { editor = BlockDraft(date = day) },
                            onEdit = { block ->
                                editor = BlockDraft(
                                    blockId = block.id,
                                    date = Dates.parse(block.date) ?: day,
                                    topicId = block.topicId,
                                    minutes = block.plannedMinutes.toString(),
                                    kind = PlanKind.from(block.kind),
                                    label = block.label,
                                    recovery = block.isRecovery,
                                )
                            },
                            onStatus = vm::setStatus,
                            onToggleLock = vm::toggleLock,
                            onMoveTomorrow = { block ->
                                val blockDate = Dates.parse(block.date) ?: day
                                vm.moveBlock(block.id, blockDate.plusDays(1))
                            },
                            onDelete = { deleteTarget = it },
                        )
                    }
                    item {
                        InfoBanner(
                            title = "Planning does not rewrite history",
                            text = "Completed blocks and logged sessions are preserved. Regenerating replaces only future pending blocks; locked blocks, including locked recovery blocks, are carried forward.",
                            tone = BannerTone.INFO,
                        )
                    }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(12.dp))
        }
    }

    val draft = editor
    if (draft != null && snapshot != null) {
        val snap = snapshot!!
        BlockEditorDialog(
            draft = draft,
            topics = snap.activeTopics,
            onDismiss = { editor = null },
            onSave = { date, topicId, minutes, kind, label ->
                if (draft.blockId == 0L) {
                    vm.addBlock(date, topicId, minutes, kind, label)
                } else {
                    vm.updateBlock(draft.blockId, date, topicId, minutes, kind, label)
                }
                editor = null
            },
        )
    }

    val target = deleteTarget
    if (target != null) {
        ConfirmDialog(
            title = "Delete this block?",
            message = "Only the plan block is removed. Any study session you logged stays in history.",
            onConfirm = { vm.deleteBlock(target.id) },
            onDismiss = { deleteTarget = null },
        )
    }

    if (showClearConfirm) {
        ConfirmDialog(
            title = "Clear future plan?",
            message = "Pending blocks from today onward will be removed. Completed sessions and locked blocks are kept.",
            confirmLabel = "Clear",
            onConfirm = { vm.clearFuturePlan() },
            onDismiss = { showClearConfirm = false },
        )
    }
}

@Composable
private fun WeekNavigator(
    weekStart: LocalDate,
    weekEnd: LocalDate,
    weekIndex: Int,
    totalWeeks: Int,
    isCurrentWeek: Boolean,
    capacityHours: Double,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onToday: () -> Unit,
    onJump: (LocalDate) -> Unit,
) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onPrev) {
                Icon(Icons.Filled.ChevronLeft, contentDescription = "Previous week")
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "${Dates.pretty(weekStart, "dd MMM")} – ${Dates.pretty(weekEnd, "dd MMM")}",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    "Week $weekIndex of $totalWeeks · ${Dates.formatHours(capacityHours)} capacity",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onNext) {
                Icon(Icons.Filled.ChevronRight, contentDescription = "Next week")
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!isCurrentWeek) {
                OutlinedButton(onClick = onToday) { Text("This week") }
            } else {
                Pill("Current week", filled = true)
            }
            Spacer(Modifier.weight(1f))
            if (weekStart.isAfter(Dates.today())) {
                Pill("Future week")
            } else if (weekEnd.isBefore(Dates.today())) {
                Pill("Past week")
            }
        }
        Spacer(Modifier.height(6.dp))
        DateField(label = "Jump to a week", date = weekStart, onDate = onJump)
    }
}

@Composable
private fun CapacityCard(
    weekPlannedMinutes: Int,
    capacityHours: Double,
    planExists: Boolean,
    planGeneratedAt: Long?,
    recoveryWindowMinutes: Int,
    busy: Boolean,
    onGenerate: () -> Unit,
) {
    val plannedHours = weekPlannedMinutes / 60.0
    val over = plannedHours > capacityHours + 0.01
    SectionCard(
        title = "Capacity check",
        subtitle = if (planExists) "Plan generated for this week" else "No generated plan for this week yet",
    ) {
        KeyValueRow("Study capacity", Dates.formatHours(capacityHours))
        if (recoveryWindowMinutes > 0) {
            KeyValueRow("Recovery window", Dates.formatMinutes(recoveryWindowMinutes))
        }
        KeyValueRow("Scheduled this week", Dates.formatHours(plannedHours))
        KeyValueRow(
            if (over) "Over capacity" else "Unused capacity",
            Dates.formatHours(if (over) plannedHours - capacityHours else (capacityHours - plannedHours).coerceAtLeast(0.0)),
            valueColor = if (over) Semantic.overdue else Semantic.done,
        )
        if (capacityHours > 0) {
            Spacer(Modifier.height(8.dp))
            ProgressLine(
                label = "Capacity used",
                progress = (plannedHours / capacityHours * 100.0).coerceAtMost(199.0),
                valueText = "${(plannedHours / capacityHours * 100.0).roundToInt()}%",
                color = if (over) Semantic.overdue else Semantic.actual,
            )
        }
        Spacer(Modifier.height(8.dp))
        if (over) {
            InfoBanner(
                title = "This week is over capacity",
                text = "The plan asks for ${Dates.formatHours(plannedHours - capacityHours)} more than your availability. Reduce scope, add availability, or accept a slower pace.",
                tone = BannerTone.WARNING,
            )
        } else if (!planExists || planGeneratedAt == null) {
            InfoBanner(
                title = "Build the plan",
                text = "PrepPilot will spread remaining topics across your real availability, prioritising high-priority and exam-critical work.",
                tone = BannerTone.INFO,
            )
        }
        Spacer(Modifier.height(10.dp))
        Button(onClick = onGenerate, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (busy) "Working…" else "Generate / regenerate plan")
        }
    }
}

@Composable
private fun AllocationsCard(
    snapshot: ProjectSnapshot,
    allocations: List<com.preppilot.app.data.db.TopicWeeklyAllocationEntity>,
) {
    val maxHours = allocations.maxOfOrNull { it.plannedHours }?.coerceAtLeast(0.1) ?: 1.0
    SectionCard(
        title = "This week's topics",
        subtitle = "${allocations.size} topic(s) allocated",
    ) {
        allocations.take(12).forEach { allocation ->
            val topic = snapshot.topic(allocation.topicId)
            MiniBar(
                label = topic?.name ?: "Removed topic",
                value = "${Dates.formatHours(allocation.plannedHours)} · L ${Dates.formatHours(allocation.learningHours)} / P ${Dates.formatHours(allocation.practiceHours)} / R ${Dates.formatHours(allocation.revisionHours)}",
                fraction = (allocation.plannedHours / maxHours).toFloat(),
                color = MaterialTheme.colorScheme.secondary,
            )
        }
        if (allocations.size > 12) {
            Text(
                "+${allocations.size - 12} more topics",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DayCard(
    day: LocalDate,
    capacityHours: Double,
    capacityWarning: String?,
    plannedMinutes: Int,
    actualMinutes: Int,
    blocks: List<DailyPlanBlockEntity>,
    topicName: (Long?) -> String,
    onAdd: () -> Unit,
    onEdit: (DailyPlanBlockEntity) -> Unit,
    onStatus: (Long, BlockStatus) -> Unit,
    onToggleLock: (Long) -> Unit,
    onMoveTomorrow: (DailyPlanBlockEntity) -> Unit,
    onDelete: (DailyPlanBlockEntity) -> Unit,
) {
    val isToday = day == Dates.today()
    SectionCard(
        title = Dates.pretty(day, "EEE, dd MMM") + if (isToday) " · today" else "",
        subtitle = "${Dates.formatHours(capacityHours)} capacity · ${Dates.formatMinutes(plannedMinutes)} planned · ${Dates.formatMinutes(actualMinutes)} logged",
        trailing = {
            IconButton(onClick = onAdd) {
                Icon(Icons.Filled.Add, contentDescription = "Add a block on this day")
            }
        },
    ) {
        if (capacityWarning != null) {
            Text(
                capacityWarning,
                style = MaterialTheme.typography.labelSmall,
                color = Semantic.warning,
            )
            Spacer(Modifier.height(6.dp))
        }
        if (blocks.isEmpty()) {
            Text(
                "No blocks planned.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                blocks.forEach { block ->
                    BlockRow(
                        block = block,
                        topicName = topicName(block.topicId),
                        onEdit = { onEdit(block) },
                        onStatus = onStatus,
                        onToggleLock = onToggleLock,
                        onMoveTomorrow = onMoveTomorrow,
                        onDelete = onDelete,
                    )
                }
            }
        }
    }
}

@Composable
private fun BlockRow(
    block: DailyPlanBlockEntity,
    topicName: String,
    onEdit: () -> Unit,
    onStatus: (Long, BlockStatus) -> Unit,
    onToggleLock: (Long) -> Unit,
    onMoveTomorrow: (DailyPlanBlockEntity) -> Unit,
    onDelete: (DailyPlanBlockEntity) -> Unit,
) {
    val kind = PlanKind.from(block.kind)
    val status = BlockStatus.from(block.status)
    val color = kindColor(kind)
    var menu by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = color.copy(alpha = 0.08f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = 0.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .width(4.dp)
                    .height(54.dp)
                    .background(color, RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp)),
            )
            Column(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        block.label.ifBlank { kind.label },
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (block.isRecovery) {
                        Spacer(Modifier.width(6.dp))
                        Pill(
                            "Recovery",
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                    if (block.isLocked) {
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            Icons.Filled.Lock,
                            contentDescription = "Locked",
                            modifier = Modifier.size(13.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    "$topicName · ${Dates.formatMinutes(block.plannedMinutes)} · ${kind.label}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Pill(
                status.label,
                color = when (status) {
                    BlockStatus.DONE -> Semantic.done
                    BlockStatus.SKIPPED -> Semantic.warning
                    BlockStatus.MOVED -> MaterialTheme.colorScheme.outline
                    BlockStatus.PENDING -> color
                },
            )
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Block actions", modifier = Modifier.size(18.dp))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("Edit block") },
                        leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                        onClick = {
                            menu = false
                            onEdit()
                        },
                    )
                    if (status != BlockStatus.DONE) {
                        DropdownMenuItem(
                            text = { Text("Mark done") },
                            onClick = {
                                menu = false
                                onStatus(block.id, BlockStatus.DONE)
                            },
                        )
                    }
                    if (status != BlockStatus.SKIPPED) {
                        DropdownMenuItem(
                            text = { Text("Mark skipped") },
                            leadingIcon = { Icon(Icons.Filled.SkipNext, contentDescription = null) },
                            onClick = {
                                menu = false
                                onStatus(block.id, BlockStatus.SKIPPED)
                            },
                        )
                    }
                    if (status != BlockStatus.PENDING) {
                        DropdownMenuItem(
                            text = { Text("Reset to pending") },
                            onClick = {
                                menu = false
                                onStatus(block.id, BlockStatus.PENDING)
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(if (block.isLocked) "Unlock block" else "Lock block") },
                        leadingIcon = {
                            Icon(
                                if (block.isLocked) Icons.Filled.LockOpen else Icons.Filled.Lock,
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            menu = false
                            onToggleLock(block.id)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Move to next day") },
                        leadingIcon = { Icon(Icons.Filled.EventBusy, contentDescription = null) },
                        onClick = {
                            menu = false
                            onMoveTomorrow(block)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Delete block") },
                        leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                        onClick = {
                            menu = false
                            onDelete(block)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun kindColor(kind: PlanKind): Color = when (kind) {
    PlanKind.LEARNING -> MaterialTheme.colorScheme.secondary
    PlanKind.PRACTICE -> MaterialTheme.colorScheme.tertiary
    PlanKind.REVISION -> Semantic.warning
    PlanKind.TEST -> MaterialTheme.colorScheme.error
    PlanKind.OTHER -> MaterialTheme.colorScheme.outline
}

@Composable
private fun BlockEditorDialog(
    draft: BlockDraft,
    topics: List<TopicEntity>,
    onDismiss: () -> Unit,
    onSave: (LocalDate, Long?, Int, PlanKind, String) -> Unit,
) {
    var date by remember(draft) { mutableStateOf(draft.date) }
    var topicId by remember(draft) { mutableStateOf(draft.topicId) }
    var minutes by remember(draft) { mutableStateOf(draft.minutes) }
    var kind by remember(draft) { mutableStateOf(draft.kind) }
    var label by remember(draft) { mutableStateOf(draft.label) }
    var error by remember { mutableStateOf<String?>(null) }

    val topicOptions: List<TopicEntity?> = remember(topics) { listOf<TopicEntity?>(null) + topics }
    val selectedTopic = topicOptions.firstOrNull { it?.id == topicId }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (draft.blockId == 0L) "Add a study block" else "Edit study block") },
        text = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()).imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                DateField(label = "Date", date = date, onDate = { date = it })
                SelectField(
                    label = "Topic",
                    options = topicOptions,
                    selected = selectedTopic,
                    display = { it?.name ?: "General (no topic)" },
                    onSelect = { topicId = it?.id },
                )
                NumberField(
                    label = "Minutes",
                    value = minutes,
                    onValue = { minutes = it },
                    suffix = "min",
                    decimal = false,
                )
                SelectField(
                    label = "Activity",
                    options = PlanKind.entries,
                    selected = kind,
                    display = { it.label },
                    onSelect = { kind = it },
                )
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Label (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (draft.recovery) {
                    InfoBanner(
                        "This block came from a weekly recovery. Unlocking lets a future regeneration replace it.",
                        tone = BannerTone.INFO,
                    )
                }
                if (topics.isEmpty()) {
                    InfoBanner(
                        "No topics yet. Add topics in the syllabus so blocks can be linked to real work.",
                        tone = BannerTone.INFO,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val parsed = minutes.toIntOrNull()
                if (parsed == null || parsed !in 1..(24 * 60)) {
                    error = "Enter a length between 1 and 1440 minutes."
                } else {
                    onSave(date, topicId, parsed, kind, label.trim())
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
