package com.preppilot.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.preppilot.app.data.db.ProjectEntity
import com.preppilot.app.domain.CombinedOverview
import com.preppilot.app.domain.Dates
import com.preppilot.app.domain.ProjectOverview
import com.preppilot.app.domain.ProjectSnapshot
import com.preppilot.app.domain.RecoveryPreview
import com.preppilot.app.domain.ScheduleStatus
import com.preppilot.app.ui.AppViewModel
import com.preppilot.app.ui.components.BannerTone
import com.preppilot.app.ui.components.ChartSeries
import com.preppilot.app.ui.components.DonutChart
import com.preppilot.app.ui.components.DonutSlice
import com.preppilot.app.ui.components.GroupedBarChart
import com.preppilot.app.ui.components.InfoBanner
import com.preppilot.app.ui.components.LoadErrorState
import com.preppilot.app.ui.components.LoadingState
import com.preppilot.app.ui.components.MiniBar
import com.preppilot.app.ui.components.Pill
import com.preppilot.app.ui.components.PrepScreen
import com.preppilot.app.ui.components.ProgressLine
import com.preppilot.app.ui.components.SectionCard
import com.preppilot.app.ui.components.StatTile
import com.preppilot.app.ui.components.StatusPill
import com.preppilot.app.ui.viewModelFactory
import com.preppilot.app.ui.theme.PrepBlue
import com.preppilot.app.ui.theme.PrepNavy
import com.preppilot.app.ui.theme.Semantic
import java.time.LocalDate
import kotlin.math.roundToInt

@Composable
fun HomeScreen(
    appVm: AppViewModel,
    projectId: Long,
    onOpenSettings: () -> Unit,
    onOpenPlanner: () -> Unit,
    onOpenStudy: () -> Unit,
    onOpenSyllabus: () -> Unit,
    onOpenInsights: () -> Unit,
    onOpenTopic: (Long) -> Unit,
    onContinueSetup: (Long) -> Unit,
    onNewProject: () -> Unit,
    onAddMaterials: () -> Unit = {},
    onOpenRecovery: () -> Unit = {},
    onOpenGuidedPlan: () -> Unit = {},
    onOpenGuidedTracker: () -> Unit = {},
) {
    val vm: HomeViewModel = viewModel(
        key = "home-$projectId",
        factory = viewModelFactory { HomeViewModel(appVm.repository, projectId) },
    )
    val projects by appVm.projects.collectAsStateWithLifecycle()
    val selected by appVm.selectedProject.collectAsStateWithLifecycle()
    val snapshot by vm.snapshot.collectAsStateWithLifecycle()
    val loadError by vm.loadError.collectAsStateWithLifecycle()
    val overview by vm.overview.collectAsStateWithLifecycle()
    val recovery by vm.recovery.collectAsStateWithLifecycle()
    val combined by vm.combined.collectAsStateWithLifecycle()
    val allError by vm.allError.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()

    var allMode by rememberSaveable { mutableStateOf(false) }
    var showSwitcher by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            vm.clearMessage()
        }
    }

    PrepScreen(
        title = if (allMode) "All projects" else "PrepPilot",
        actions = {
            IconButton(onClick = { showSwitcher = true }) {
                Icon(Icons.Filled.SwapHoriz, contentDescription = "Switch project")
            }
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Filled.Settings, contentDescription = "Settings")
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilterChip(
                            selected = !allMode,
                            onClick = { allMode = false },
                            label = { Text("This project") },
                        )
                        FilterChip(
                            selected = allMode,
                            onClick = {
                                vm.refreshToday()
                                allMode = true
                            },
                            label = { Text("All projects") },
                        )
                        Spacer(Modifier.weight(1f))
                        val selectedName = selected?.name
                        if (selectedName != null && !allMode) {
                            Text(
                                selectedName,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.width(110.dp),
                                textAlign = TextAlign.End,
                            )
                        }
                    }
                }

                if (allMode) {
                    if (combined == null) {
                        item {
                            if (allError != null) {
                                LoadErrorState(
                                    message = allError!!,
                                    onRetry = vm::retrySnapshot,
                                    title = "Could not load all projects",
                                )
                            } else {
                                Box(Modifier.fillMaxWidth().height(180.dp)) { LoadingState() }
                            }
                        }
                    } else {
                        combinedDashboard(
                            combined = combined!!,
                            onOpenProject = { id ->
                                appVm.selectProject(id)
                                allMode = false
                            },
                            onOpenInsights = onOpenInsights,
                            onNewProject = onNewProject,
                        )
                    }
                } else {
                    val snap = snapshot
                    val ov = overview
                    if (snap == null || ov == null) {
                        item {
                            if (loadError != null) {
                                LoadErrorState(
                                    message = loadError!!,
                                    onRetry = vm::retrySnapshot,
                                    title = "Could not load this project",
                                )
                            } else {
                                Box(Modifier.fillMaxWidth().height(180.dp)) { LoadingState() }
                            }
                        }
                    } else {
                        val rec = recovery
                        if (rec != null && rec.hasWork && !rec.dismissedToday) {
                            item {
                                RecoveryBanner(
                                    recovery = rec,
                                    today = today,
                                    onOpenRecovery = onOpenRecovery,
                                    onLater = vm::dismissRecovery,
                                )
                            }
                        }
                        if (snap.project.onboardingStep in 1..6) {
                            item {
                                InfoBanner(
                                    title = "Finish setting up this plan",
                                    text = "You are on step ${snap.project.onboardingStep} of 6. Resume to add the remaining details and generate a realistic weekly plan.",
                                    tone = BannerTone.WARNING,
                                )
                            }
                            item {
                                Button(
                                    onClick = { onContinueSetup(snap.project.id) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Continue setup")
                                    Spacer(Modifier.width(8.dp))
                                    Icon(Icons.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        item {
                            HeroCard(
                                project = snap.project,
                                overview = ov,
                                recovery = rec,
                                onOpenRecovery = onOpenRecovery,
                            )
                        }
                        if (snap.blocks.isEmpty()) {
                            item {
                                OutlinedButton(onClick = { vm.generatePlan() }, enabled = !busy) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (busy) "Generating…" else "Generate the weekly plan")
                                }
                            }
                        }
                        item { TodayCard(overview = ov, onOpenStudy = onOpenStudy, onOpenPlanner = onOpenPlanner) }
                        item {
                            WeekCard(
                                snapshot = snap,
                                overview = ov,
                                today = today,
                                recovery = rec,
                                onOpenRecovery = onOpenRecovery,
                            )
                        }
                        item { BalanceCard(overview = ov) }
                        if (ov.subjects.isNotEmpty()) {
                            item {
                                SubjectCard(
                                    overview = ov,
                                    onOpenSyllabus = onOpenSyllabus,
                                    onOpenTopic = onOpenTopic,
                                )
                            }
                            item { SubjectChart(overview = ov) }
                        } else {
                            item {
                                SectionCard(title = "Syllabus") {
                                    Text(
                                        "Add subjects and topics in setup to see progress here.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    OutlinedButton(onClick = onOpenSyllabus) { Text("Open syllabus") }
                                }
                            }
                        }
                        if (snap.guidedPlan != null) {
                            item {
                                SectionCard(
                                    title = "Guided study plan",
                                    subtitle = "Imported from your own AI reply",
                                ) {
                                    Text(
                                        "Open the read-only day-wise schedule that was imported with this project.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Button(
                                        onClick = onOpenGuidedTracker,
                                        modifier = Modifier.fillMaxWidth().testTag("home-open-tracker"),
                                    ) { Text("Open tracker") }
                                    Spacer(Modifier.height(8.dp))
                                    OutlinedButton(
                                        onClick = onOpenGuidedPlan,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) { Text("View full plan") }
                                }
                            }
                        }
                        if (snap.topics.any { !it.importedKey.isNullOrBlank() } || snap.syllabusSources.isNotEmpty()) {
                            item {
                                val importedTopics = snap.topics.filter { !it.importedKey.isNullOrBlank() }
                                val unknownTopics = importedTopics.filter {
                                    it.targetQuestionCount == null && it.targetMarks == null && it.weightagePercent == null
                                }
                                SectionCard(
                                    title = "Imported syllabus",
                                    subtitle = "AI-assisted research, reviewed and committed by you",
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        StatTile("Imported topics", importedTopics.size.toString(), modifier = Modifier.weight(1f))
                                        StatTile("Sources", snap.syllabusSources.size.toString(), modifier = Modifier.weight(1f))
                                        StatTile("Unknown data", unknownTopics.size.toString(), accent = if (unknownTopics.isNotEmpty()) Semantic.warning else Semantic.done, modifier = Modifier.weight(1f))
                                    }
                                    if (snap.syllabusImports.isNotEmpty()) {
                                        Spacer(Modifier.height(8.dp))
                                        Text(
                                            "Latest import recorded ${snap.syllabusImports.first().topicCount} topics and ${snap.syllabusImports.first().sourceCount} sources.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (unknownTopics.isNotEmpty()) {
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            "${unknownTopics.size} imported topic(s) have no question count, marks or weightage. They still use estimated workload defaults.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    OutlinedButton(
                                        onClick = onAddMaterials,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) { Text("Add learning materials") }
                                }
                            }
                        }
                        item { StatusCard(overview = ov) }
                        if (ov.countdowns.isNotEmpty()) {
                            item { CountdownCard(overview = ov) }
                        }
                        item {
                            InfoBanner(
                                title = "Time logged vs mastery",
                                text = "Logged time is history and is never rewritten by replanning. Mastery is marked separately on each topic, so you can see both effort and confidence.",
                                tone = BannerTone.INFO,
                            )
                        }
                    }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(12.dp))
        }
    }

    if (showSwitcher) {
        ProjectSwitcherDialog(
            projects = projects,
            selectedId = selected?.id,
            onSelect = {
                appVm.selectProject(it)
                vm.refreshToday()
                showSwitcher = false
            },
            onNewProject = {
                showSwitcher = false
                onNewProject()
            },
            onDismiss = { showSwitcher = false },
        )
    }
}

@Composable
private fun HeroCard(
    project: ProjectEntity,
    overview: ProjectOverview,
    recovery: RecoveryPreview? = null,
    onOpenRecovery: () -> Unit = {},
) {
    val next = overview.countdowns.firstOrNull()
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(PrepNavy, PrepBlue))),
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Pill(
                    text = project.examName,
                    color = Color.White,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "Week ${overview.currentWeek} of ${overview.totalWeeks}",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.8f),
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                project.name,
                style = MaterialTheme.typography.headlineSmall,
                color = Color.White,
            )
            if (project.description.isNotBlank()) {
                Text(
                    project.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.75f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (recovery != null) {
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.clickable(onClick = onOpenRecovery),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.Shield,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        shieldLabel(recovery),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HeroMetric(
                    value = next?.daysRemaining?.toString() ?: "—",
                    label = next?.phase?.name ?: "No exam date",
                    modifier = Modifier.weight(1f),
                )
                HeroMetric(
                    value = Dates.formatHours(overview.actualHours),
                    label = "Logged",
                    modifier = Modifier.weight(1f),
                )
                HeroMetric(
                    value = "${overview.completionPct.roundToInt()}%",
                    label = "Complete",
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .background(Color.White.copy(alpha = 0.22f), RoundedCornerShape(999.dp)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth((overview.completionPct / 100.0).toFloat().coerceIn(0f, 1f))
                        .height(8.dp)
                        .background(Color.White, RoundedCornerShape(999.dp)),
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "${Dates.formatHours(overview.actualHours)} of ${Dates.formatHours(overview.plannedHours)} planned · ${Dates.formatHours(overview.remainingHours)} remaining",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.85f),
            )
        }
    }
}

@Composable
private fun HeroMetric(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.headlineSmall, color = Color.White)
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.75f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TodayCard(overview: ProjectOverview, onOpenStudy: () -> Unit, onOpenPlanner: () -> Unit) {
    SectionCard(
        title = "Today",
        subtitle = Dates.pretty(overview.today.date, "EEEE, dd MMM"),
        trailing = {
            if (overview.today.plannedBlocks > 0) {
                Pill("${overview.today.completedBlocks}/${overview.today.plannedBlocks} blocks")
            }
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile(
                label = "Target",
                value = Dates.formatMinutes(overview.today.targetMinutes),
                modifier = Modifier.weight(1f),
            )
            StatTile(
                label = "Logged",
                value = Dates.formatMinutes(overview.today.actualMinutes),
                accent = Semantic.done,
                modifier = Modifier.weight(1f),
            )
            StatTile(
                label = "Achieved",
                value = "${overview.today.achievementPct.roundToInt()}%",
                accent = if (overview.today.achievementPct >= 80) Semantic.done else Semantic.warning,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(14.dp))
        ProgressLine(
            label = "Daily target",
            progress = overview.today.achievementPct,
            valueText = "${Dates.formatMinutes(overview.today.actualMinutes)} / ${Dates.formatMinutes(overview.today.targetMinutes)}",
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onOpenStudy, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Log study")
            }
            OutlinedButton(onClick = onOpenPlanner, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Plan")
            }
        }
        if (overview.today.completedSessions > 0) {
            Spacer(Modifier.height(8.dp))
            Text(
                "${overview.today.completedSessions} session(s) · ${overview.today.topicsStudied} topic(s) touched",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun WeekCard(
    snapshot: ProjectSnapshot,
    overview: ProjectOverview,
    today: LocalDate,
    recovery: RecoveryPreview? = null,
    onOpenRecovery: () -> Unit = {},
) {
    val week = overview.week
    val weekStart = Dates.weekStart(today, snapshot.settings.weekStartDay)
    val days = Dates.weekDays(weekStart)
    val plannedByDay = days.map { day ->
        val key = Dates.format(day)
        snapshot.blocks.filter { it.date == key && it.status != "MOVED" }.sumOf { it.plannedMinutes } / 60f
    }
    val actualByDay = days.map { day ->
        val key = Dates.format(day)
        snapshot.sessions.filter { it.date == key && it.status != "SKIPPED" }.sumOf { it.actualMinutes } / 60f
    }
    val labels = days.map { it.dayOfWeek.name.take(3) }

    SectionCard(
        title = "This week",
        subtitle = "${Dates.pretty(weekStart, "dd MMM")} – ${Dates.pretty(days.last(), "dd MMM")}",
        trailing = {
            StatusPill(
                when {
                    week.achievementPct >= 100 -> ScheduleStatus.DONE
                    week.achievementPct >= 80 -> ScheduleStatus.ON_TRACK
                    week.actualMinutes > 0 -> ScheduleStatus.BEHIND
                    else -> ScheduleStatus.NOT_YET_DUE
                },
            )
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("Planned", Dates.formatMinutes(week.plannedMinutes), modifier = Modifier.weight(1f))
            StatTile("Logged", Dates.formatMinutes(week.actualMinutes), accent = Semantic.done, modifier = Modifier.weight(1f))
            StatTile("Capacity", Dates.formatHours(week.capacityHours), accent = Semantic.warning, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(14.dp))
        GroupedBarChart(
            labels = labels,
            series = listOf(
                ChartSeries("Planned", Semantic.planned, plannedByDay),
                ChartSeries("Logged", Semantic.actual, actualByDay),
            ),
        )
        Spacer(Modifier.height(10.dp))
        ProgressLine(
            label = "Weekly achievement",
            progress = week.achievementPct,
            valueText = "${week.achievementPct.roundToInt()}%",
        )
        Text(
            if (week.achievementPct >= 100) "Target reached. Protect recovery time before adding more."
            else "${Dates.formatHours((week.plannedMinutes - week.actualMinutes).coerceAtLeast(0) / 60.0)} left in this week's plan.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        val weekKeys = days.map { Dates.format(it) }.toSet()
        val placedRecovery = snapshot.blocks.filter {
            it.isRecovery && it.date in weekKeys && it.status != "SKIPPED"
        }
        when {
            recovery == null -> Row(
                Modifier.fillMaxWidth().clickable(onClick = onOpenRecovery),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.Shield,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    "No recovery window · Set up",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            placedRecovery.isNotEmpty() -> Row(
                Modifier.fillMaxWidth().clickable(onClick = onOpenRecovery),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.Shield,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    "Recovery · ${Dates.formatMinutes(placedRecovery.sumOf { it.plannedMinutes })} planned · " +
                        "${placedRecovery.mapNotNull { it.topicId }.distinct().size} topic(s)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            recovery.windowDates.isNotEmpty() -> Row(
                Modifier.fillMaxWidth().clickable(onClick = onOpenRecovery),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.Shield,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    "Recovery window · ${windowLabel(recovery.windowDates)} · " +
                        Dates.formatMinutes(recovery.reservedMinutes),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            else -> Text(
                "No recovery window before this plan ends.",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RecoveryBanner(
    recovery: RecoveryPreview,
    today: LocalDate,
    onOpenRecovery: () -> Unit,
    onLater: () -> Unit,
) {
    val lastWindowDay = recovery.windowDates.lastOrNull()
    val urgent = lastWindowDay != null &&
        !lastWindowDay.isBefore(today) &&
        lastWindowDay.toEpochDay() - today.toEpochDay() <= 2
    SectionCard(
        title = if (urgent) "Week ends soon" else "Recovery needed",
        subtitle = "Unfinished work from earlier days",
        trailing = {
            Icon(
                Icons.Filled.Shield,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(20.dp),
            )
        },
    ) {
        Text(
            "${recovery.carryItems.size} topic(s) · ${Dates.formatMinutes(recovery.carryMinutes)} unfinished.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "This week's window: ${windowLabel(recovery.windowDates)} · " +
                Dates.formatMinutes(recovery.reservedMinutes) + ".",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onOpenRecovery, modifier = Modifier.weight(1f)) {
                Text("Review recovery")
            }
            OutlinedButton(onClick = onLater) {
                Text("Later")
            }
        }
    }
}

private fun shieldLabel(recovery: RecoveryPreview): String {
    val streak = when {
        recovery.streakWeeks <= 0 -> "no streak yet"
        recovery.streakWeeks == 1 -> "1-week streak"
        else -> "${recovery.streakWeeks}-week streak"
    }
    val shields = when (recovery.shieldBalance) {
        0 -> "No shields"
        1 -> "1 shield"
        else -> "${recovery.shieldBalance} shields"
    }
    return "$shields · $streak"
}

private fun windowLabel(dates: List<LocalDate>): String {
    if (dates.isEmpty()) return "no window"
    return dates.distinct().sorted().joinToString("–") { Dates.pretty(it, "EEE") }
}

@Composable
private fun BalanceCard(overview: ProjectOverview) {
    SectionCard(title = "Learning balance", subtitle = "Planned split from your settings, actual from logs") {
        ProgressLine(
            label = "Learning",
            progress = overview.learningCompletionPct,
            valueText = "${overview.learningCompletionPct.roundToInt()}%",
            color = PrepBlue,
        )
        Spacer(Modifier.height(10.dp))
        ProgressLine(
            label = "Practice & revision",
            progress = overview.practiceCompletionPct,
            valueText = "${overview.practiceCompletionPct.roundToInt()}%",
            color = Semantic.done,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Mastery is marked per topic and is independent of hours logged.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SubjectCard(
    overview: ProjectOverview,
    onOpenSyllabus: () -> Unit,
    onOpenTopic: (Long) -> Unit,
) {
    SectionCard(
        title = "Subjects",
        subtitle = "${overview.masteredTopics} of ${overview.topicCount} topics mastered",
        trailing = {
            TextButton(onClick = onOpenSyllabus) { Text("All") }
        },
    ) {
        overview.subjects.take(5).forEachIndexed { index, subject ->
            if (index > 0) HorizontalDivider(Modifier.padding(vertical = 8.dp))
            MiniBar(
                label = subject.subject.name,
                value = "${Dates.formatHours(subject.actualHours)} / ${Dates.formatHours(subject.plannedHours)}",
                fraction = (subject.completionPct / 100.0).toFloat(),
                color = if (subject.overdueTopics > 0) Semantic.overdue else PrepBlue,
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { subject.topics.firstOrNull()?.let { onOpenTopic(it.topicId) } }
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${subject.masteredTopics} mastered · ${subject.inProgressTopics} in progress · ${subject.notStartedTopics} not started",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (subject.overdueTopics > 0) {
                    Pill("${subject.overdueTopics} overdue", Semantic.overdue)
                } else if (subject.behindTopics > 0) {
                    Pill("${subject.behindTopics} behind", Semantic.warning)
                }
                Icon(
                    Icons.Filled.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.padding(start = 4.dp).size(14.dp),
                    tint = MaterialTheme.colorScheme.outline,
                )
            }
        }
    }
}

@Composable
private fun SubjectChart(overview: ProjectOverview) {
    val subjects = overview.subjects.take(6)
    if (subjects.isEmpty()) return
    SectionCard(title = "Hours by subject", subtitle = "Planned vs logged") {
        GroupedBarChart(
            labels = subjects.map { it.subject.name.take(7) },
            series = listOf(
                ChartSeries("Planned", Semantic.planned, subjects.map { it.plannedHours.toFloat() }),
                ChartSeries("Logged", Semantic.actual, subjects.map { it.actualHours.toFloat() }),
            ),
            height = 150.dp,
        )
    }
}

@Composable
private fun StatusCard(overview: ProjectOverview) {
    val tasks = overview.subjects.flatMap { it.topics }
    if (tasks.isEmpty()) return
    val done = tasks.count { it.status == ScheduleStatus.DONE }
    val onTrack = tasks.count { it.status == ScheduleStatus.ON_TRACK || it.status == ScheduleStatus.AHEAD }
    val notDue = tasks.count { it.status == ScheduleStatus.NOT_YET_DUE }
    val behind = tasks.count { it.status == ScheduleStatus.BEHIND }
    val overdue = tasks.count { it.status == ScheduleStatus.OVERDUE }
    SectionCard(title = "Topic status", subtitle = "${tasks.size} active topics") {
        DonutChart(
            slices = listOf(
                DonutSlice("Mastered", done.toFloat(), Semantic.done),
                DonutSlice("On track", onTrack.toFloat(), PrepBlue),
                DonutSlice("Not yet due", notDue.toFloat(), MaterialTheme.colorScheme.outline),
                DonutSlice("Behind", behind.toFloat(), Semantic.warning),
                DonutSlice("Overdue", overdue.toFloat(), Semantic.overdue),
            ),
            centerLabel = "topics",
            centerValue = tasks.size.toString(),
        )
    }
}

@Composable
private fun CountdownCard(overview: ProjectOverview) {
    SectionCard(title = "Exam countdown", subtitle = overview.project.examName) {
        overview.countdowns.take(4).forEachIndexed { index, countdown ->
            if (index > 0) HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                    Icon(
                        Icons.Filled.Event,
                        contentDescription = null,
                        modifier = Modifier.padding(8.dp).size(18.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(countdown.phase.name, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        Dates.parse(countdown.phase.examDate)?.let { Dates.pretty(it) } ?: "Date not set",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    "${countdown.daysRemaining}d",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (countdown.daysRemaining <= 14) Semantic.overdue else MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

private fun LazyListScope.combinedDashboard(
    combined: CombinedOverview,
    onOpenProject: (Long) -> Unit,
    onOpenInsights: () -> Unit,
    onNewProject: () -> Unit,
) {
    item {
        SectionCard(title = "Across ${combined.projects.size} projects") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile("Planned", Dates.formatHours(combined.plannedHours), modifier = Modifier.weight(1f))
                StatTile("Logged", Dates.formatHours(combined.actualHours), accent = Semantic.done, modifier = Modifier.weight(1f))
                StatTile("Left", Dates.formatHours(combined.remainingHours), accent = Semantic.warning, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(14.dp))
            ProgressLine(
                label = "Overall completion",
                progress = combined.completionPct,
                valueText = "${combined.completionPct.roundToInt()}%",
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Today: ${Dates.formatMinutes(combined.todayActualMinutes)} logged of ${Dates.formatMinutes(combined.todayTargetMinutes)} across all plans.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = onOpenInsights) {
                Icon(Icons.Filled.Insights, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Combined insights")
            }
        }
    }
    items(combined.projects.size) { index ->
        val p = combined.projects[index]
        SectionCard(
            title = p.project.name,
            subtitle = p.project.examName,
            trailing = {
                Pill("Week ${p.currentWeek}/${p.totalWeeks}")
            },
        ) {
            MiniBar(
                label = "Completion",
                value = "${Dates.formatHours(p.actualHours)} / ${Dates.formatHours(p.plannedHours)}",
                fraction = (p.completionPct / 100.0).toFloat(),
                color = if (p.overdueTopics > 0) Semantic.overdue else PrepBlue,
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${p.masteredTopics}/${p.topicCount} mastered · ${p.overdueTopics} overdue",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { onOpenProject(p.project.id) }) { Text("Open") }
            }
        }
    }
    if (combined.upcomingExams.isNotEmpty()) {
        item {
            SectionCard(title = "Upcoming exams") {
                combined.upcomingExams.take(6).forEachIndexed { index, (project, phase, days) ->
                    if (index > 0) HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.Event,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.secondary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(phase.name, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "${project.name} · ${Dates.parse(phase.examDate)?.let { Dates.pretty(it) } ?: "No date"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            "${days}d",
                            style = MaterialTheme.typography.titleSmall,
                            color = if (days <= 14) Semantic.overdue else MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
    item {
        OutlinedButton(onClick = onNewProject, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Start another preparation plan")
        }
    }
}

@Composable
private fun ProjectSwitcherDialog(
    projects: List<ProjectEntity>,
    selectedId: Long?,
    onSelect: (Long) -> Unit,
    onNewProject: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose a project") },
        text = {
            Column(Modifier.fillMaxWidth()) {
                if (projects.isEmpty()) {
                    Text("No projects yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                projects.forEach { project ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(project.id) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = project.id == selectedId, onClick = { onSelect(project.id) })
                        Column(Modifier.weight(1f)) {
                            Text(project.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${project.examName}${if (project.isArchived) " · archived" else ""}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onNewProject) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("New project")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
