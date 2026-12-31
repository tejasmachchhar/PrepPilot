package com.preppilot.app.ui.screens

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.preppilot.app.domain.Dates
import com.preppilot.app.domain.aiplan.GuidedMockScoringMode
import com.preppilot.app.domain.aiplan.GuidedMockStatus
import com.preppilot.app.domain.aiplan.GuidedPlanDocument
import com.preppilot.app.domain.aiplan.GuidedRevisionStatus
import com.preppilot.app.domain.aiplan.GuidedRevisionTask
import com.preppilot.app.domain.aiplan.GuidedThresholdStatus
import com.preppilot.app.domain.aiplan.GuidedTrackerDay
import com.preppilot.app.domain.aiplan.GuidedTrackerHeader
import com.preppilot.app.domain.aiplan.GuidedTrackerPosition
import com.preppilot.app.domain.aiplan.GuidedTrackerState
import com.preppilot.app.ui.AppViewModel
import com.preppilot.app.ui.components.BannerTone
import com.preppilot.app.ui.components.ConfirmDialog
import com.preppilot.app.ui.components.DateField
import com.preppilot.app.ui.components.EmptyState
import com.preppilot.app.ui.components.InfoBanner
import com.preppilot.app.ui.components.KeyValueRow
import com.preppilot.app.ui.components.LoadingState
import com.preppilot.app.ui.components.NumberField
import com.preppilot.app.ui.components.Pill
import com.preppilot.app.ui.components.PrepScreen
import com.preppilot.app.ui.components.ProgressLine
import com.preppilot.app.ui.components.SectionCard
import com.preppilot.app.ui.components.StatTile
import com.preppilot.app.ui.theme.Semantic
import com.preppilot.app.ui.viewModelFactory
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun GuidedTrackerScreen(
    appVm: AppViewModel,
    projectId: Long,
    onBack: () -> Unit,
    onOpenPlan: () -> Unit = {},
) {
    val vm: GuidedTrackerViewModel = viewModel(
        key = "guided-tracker-$projectId",
        factory = viewModelFactory {
            GuidedTrackerViewModel(appVm.repository, projectId)
        },
    )
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        state.message?.let { message ->
            snackbar.showSnackbar(message)
            vm.consumeMessage()
        }
    }
    PrepScreen(
        title = "Guided tracker",
        onBack = onBack,
        actions = {
            TextButton(onClick = onOpenPlan) { Text("Full plan") }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                !state.ready -> LoadingState("Loading your guided plan…")
                state.planMissing || state.tracker == null || state.document == null -> {
                    Column(
                        Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        EmptyState(
                            icon = Icons.Filled.Warning,
                            title = "No guided plan yet",
                            message = "Import a guided AI plan for this project to start tracking days, revision and mocks.",
                            actionLabel = "Open guided plan",
                            onAction = onOpenPlan,
                        )
                    }
                }
                else -> TrackerContent(
                    state = state,
                    vm = vm,
                )
            }
            SnackbarHost(
                snackbar,
                Modifier.align(Alignment.BottomCenter).padding(12.dp),
            )
        }
    }

    val tracker = state.tracker
    if (state.practiceSheet != null && tracker != null) {
        PracticeSheet(
            state = state,
            vm = vm,
        )
    }
    if (state.mockSheet != null) {
        MockResultSheet(
            state = state,
            vm = vm,
        )
    }
    state.pendingDeleteMockNumber?.let { number ->
        ConfirmDialog(
            title = "Delete mock result?",
            message = "Delete the recorded result for Mock $number? If it was saved in counts mode, its linked mock in Insights is removed too. The guided plan itself is not changed.",
            confirmLabel = if (state.deletingMock) "Deleting…" else "Delete",
            onConfirm = { vm.confirmDeleteMock() },
            onDismiss = { vm.cancelDeleteMock() },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrackerContent(
    state: GuidedTrackerUiState,
    vm: GuidedTrackerViewModel,
) {
    val tracker = state.tracker ?: return
    val document = state.document ?: return
    val header = tracker.header
    val displayDay = tracker.todayDay
        ?: if (header.position == GuidedTrackerPosition.BEFORE_PLAN) {
            tracker.days.firstOrNull()
        } else {
            tracker.days.lastOrNull()
        }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "header") {
            TrackerHeaderCard(header, document)
        }

        if (displayDay != null) {
            item(key = "today-label") {
                val label = when {
                    tracker.todayDay != null -> "Today"
                    header.position == GuidedTrackerPosition.BEFORE_PLAN -> "Day 1 preview"
                    else -> "Last day summary"
                }
                Text(
                    label,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            item(key = "today-day") {
                DayCard(
                    day = displayDay,
                    tracker = tracker,
                    vm = vm,
                    showHeader = true,
                )
            }
        }

        // ------------------------------------------------------- revision
        item(key = "revision-header") {
            SectionCard(
                title = "Revision due",
                subtitle = revisionSubtitle(tracker),
            ) {
                Text(
                    "Revision tasks come from the plan's revision cycle after you mark a technical topic done. Tick done dates drive the due dates.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (tracker.revision.warnings.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    tracker.revision.warnings.forEach { warning ->
                        Text(
                            warning,
                            style = MaterialTheme.typography.bodySmall,
                            color = Semantic.warning,
                        )
                    }
                }
            }
        }
        if (tracker.revision.tasks.isEmpty()) {
            item(key = "revision-empty") {
                SectionCard {
                    Text(
                        "No revision tasks yet. Mark a technical topic done on any day and its revision cycle items will appear here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            val groups = listOf(
                "Overdue" to tracker.revision.groups.overdue,
                "Due today" to tracker.revision.groups.dueToday,
                "Next 7 days" to tracker.revision.groups.upcoming,
                "Later" to tracker.revision.groups.later,
                "Done / skipped" to tracker.revision.groups.completed,
            ).filter { it.second.isNotEmpty() }
            groups.forEach { (groupLabel, tasks) ->
                item(key = "rev-group-$groupLabel") {
                    Text(
                        "$groupLabel (${tasks.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (groupLabel == "Overdue") Semantic.overdue else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp, start = 4.dp),
                    )
                }
                items(
                    items = tasks,
                    key = { task -> "rev-${task.sourceDay}-${task.cycleIndex}" },
                ) { task ->
                    RevisionTaskCard(task = task, vm = vm)
                }
            }
        }

        // ------------------------------------------------------------ MCQ
        item(key = "mcq-header") {
            McqProgressSection(tracker)
        }
        if (tracker.mcq.topics.isNotEmpty()) {
            items(
                items = tracker.mcq.topics,
                key = { topic -> "mcq-${topic.topicId ?: topic.importedKey ?: topic.topicName}" },
            ) { topic ->
                TopicProgressCard(topic)
            }
        }

        // ----------------------------------------------------------- mocks
        item(key = "mocks-header") {
            MockProgressSection(tracker, vm)
        }
        items(
            items = tracker.mocks.items,
            key = { item -> "mock-${item.number}-${item.isExtra}" },
        ) { item ->
            MockTrackerCard(
                item = item,
                vm = vm,
            )
        }

        // -------------------------------------------------------- all days
        item(key = "all-days-header") {
            SectionCard(
                title = "All days",
                subtitle = "${tracker.days.size} day(s)",
            ) {
                Text(
                    "Tap any day to open the same controls as today.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        val grouped = tracker.days.groupBy { day -> day.phase?.takeIf { it.isNotBlank() } ?: "Plan days" }
        grouped.forEach { (phase, phaseDays) ->
            item(key = "phase-$phase") {
                Text(
                    phase,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, start = 4.dp),
                )
            }
            items(
                items = phaseDays,
                key = { day -> "all-day-${day.dayNumber}" },
            ) { day ->
                CompactDayRow(day = day, onClick = { vm.openDaySheet(day.dayNumber) })
            }
        }
    }

    val sheetDayNumber = state.daySheetNumber
    if (sheetDayNumber != null) {
        val day = tracker.day(sheetDayNumber)
        if (day != null) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { vm.closeDaySheet() },
                sheetState = sheetState,
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .imePadding()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 28.dp),
                ) {
                    Text(
                        "Day ${day.dayNumber}",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Spacer(Modifier.height(8.dp))
                    DayCard(
                        day = day,
                        tracker = tracker,
                        vm = vm,
                        showHeader = false,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = { vm.closeDaySheet() },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Close") }
                }
            }
        }
    }
}

@Composable
private fun TrackerHeaderCard(header: GuidedTrackerHeader, document: GuidedPlanDocument) {
    SectionCard(
        title = document.exam.name.ifBlank { "Guided study plan" },
        subtitle = when (header.position) {
            GuidedTrackerPosition.BEFORE_PLAN -> header.daysUntilStart?.let { start ->
                "Starts in ${start} day${if (start == 1L) "" else "s"}"
            } ?: "Before plan"
            GuidedTrackerPosition.ON_PLAN -> header.currentDayNumber?.let { current ->
                val day = current.coerceIn(1, header.totalDays.coerceAtLeast(1))
                "Day $day of ${header.totalDays} · ${Dates.pretty(header.today)}"
            } ?: "On plan"
            GuidedTrackerPosition.AFTER_PLAN -> "Plan window ended"
        },
    ) {
        val window = listOfNotNull(
            header.planStart?.let { Dates.pretty(it) },
            header.planEnd?.let { Dates.pretty(it) },
        ).joinToString(" – ")
        if (window.isNotEmpty()) KeyValueRow("Plan window", window)
        KeyValueRow("Total days", header.totalDays.toString())
        if (header.examDate != null) {
            val countdown = header.daysUntilExam?.let { days ->
                when {
                    days > 0 -> "in $days day${if (days == 1L) "" else "s"}"
                    days == 0L -> "today"
                    else -> "${-days} day${if (days == -1L) "" else "s"} ago"
                }
            }
            KeyValueRow(
                "Exam date from plan",
                listOfNotNull(Dates.pretty(header.examDate), countdown).joinToString(" · "),
            )
        } else {
            KeyValueRow("Exam date from plan", "Not announced in plan")
        }
        KeyValueRow(
            "Completed days",
            "${header.completedDays} of ${header.totalDays} (technical ${header.technicalDoneDays} · Part A ${header.partADoneDays})",
        )
        if (header.currentPhase != null || header.currentKind != null) {
            KeyValueRow(
                "Current phase",
                listOfNotNull(header.currentPhase, header.currentKind).joinToString(" · "),
            )
        }
        header.currentPlannedMock?.let { mock ->
            KeyValueRow("Planned mock today", "Mock ${mock.number}${mock.purpose.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()}")
        }
    }
}

@Composable
private fun DayCard(
    day: GuidedTrackerDay,
    tracker: GuidedTrackerState,
    vm: GuidedTrackerViewModel,
    showHeader: Boolean,
) {
    SectionCard(
        title = if (showHeader) "Day ${day.dayNumber}" else null,
        subtitle = listOfNotNull(
            day.date?.let { Dates.pretty(it) },
            day.phase?.takeIf { it.isNotBlank() },
            day.kind.takeIf { it.isNotBlank() }?.replaceFirstChar { it.uppercase() },
        ).joinToString(" · ").ifBlank { "No date" },
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (day.phase != null) Pill(day.phase, MaterialTheme.colorScheme.secondary)
            Pill(day.kind.replaceFirstChar { it.uppercase() }, MaterialTheme.colorScheme.primary)
            if (day.technicalDone) Pill("Technical done", Semantic.done)
            if (day.partADone) Pill("Part A done", Semantic.done)
        }

        Spacer(Modifier.height(12.dp))
        TaskRow(
            tag = "day-${day.dayNumber}-tech",
            title = "Technical",
            topic = day.technicalTopic.ifBlank { "—" },
            resolvedName = day.resolvedTechnicalTopic?.name,
            target = day.technicalMcqTarget,
            attemptsToday = day.technicalAttemptsToday,
            correctToday = day.technicalCorrectToday,
            minutesToday = day.technicalMinutesToday,
            done = day.technicalDone,
            doneOn = day.technicalDoneOn,
            onToggle = { vm.setTechnicalDone(day.dayNumber, !day.technicalDone) },
            onLogPractice = { vm.openPracticeSheet(day.dayNumber, com.preppilot.app.data.repo.GuidedPracticePart.TECHNICAL) },
        )

        Spacer(Modifier.height(10.dp))
        HorizontalDivider()
        Spacer(Modifier.height(10.dp))

        TaskRow(
            tag = "day-${day.dayNumber}-parta",
            title = "Part A",
            topic = day.partATopic.ifBlank { "—" },
            resolvedName = day.resolvedPartATopic?.name,
            target = day.partAMcqTarget,
            attemptsToday = day.partAAttemptsToday,
            correctToday = day.partACorrectToday,
            minutesToday = day.partAMinutesToday,
            done = day.partADone,
            doneOn = day.partADoneOn,
            onToggle = { vm.setPartADone(day.dayNumber, !day.partADone) },
            onLogPractice = { vm.openPracticeSheet(day.dayNumber, com.preppilot.app.data.repo.GuidedPracticePart.PART_A) },
        )

        if (day.plannedMock != null || day.kind.equals("mock", ignoreCase = true)) {
            Spacer(Modifier.height(10.dp))
            HorizontalDivider()
            Spacer(Modifier.height(10.dp))
            val mock = day.plannedMock
            val mockItem = mock?.let { planned ->
                tracker.mocks.items.firstOrNull { it.number == planned.number && !it.isExtra }
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        mock?.let { "Mock ${it.number}" } ?: "Mock day",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (mock?.purpose?.isNotBlank() == true) {
                        Text(
                            mock.purpose,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (mockItem != null) {
                        val result = mockItem.result
                        Text(
                            if (result != null) {
                                "Recorded · Part A ${formatMarks(result.partAMarks)} · Part B ${formatMarks(result.partBMarks)} · Total ${formatMarks(result.totalMarks)}"
                            } else {
                                "Not recorded yet"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (mock != null) {
                    OutlinedButton(onClick = { vm.openMockSheet(mock.number) }) {
                        Text(if (mockItem?.result != null) "Edit result" else "Record result")
                    }
                }
            }
        }

        if (day.checklist.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            HorizontalDivider()
            Spacer(Modifier.height(6.dp))
            Text(
                "Daily checklist",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            day.checklist.forEach { item ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            vm.setChecklistItem(
                                day.dayNumber,
                                item.index,
                                !item.checked,
                                day.checklist.size,
                            )
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = item.checked,
                        onCheckedChange = { checked ->
                            vm.setChecklistItem(
                                day.dayNumber,
                                item.index,
                                checked,
                                day.checklist.size,
                            )
                        },
                        modifier = Modifier.testTag("checklist-${day.dayNumber}-${item.index}"),
                    )
                    Text(
                        item.text,
                        style = MaterialTheme.typography.bodySmall,
                        textDecoration = if (item.checked) TextDecoration.LineThrough else null,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun TaskRow(
    tag: String,
    title: String,
    topic: String,
    resolvedName: String?,
    target: Int?,
    attemptsToday: Int,
    correctToday: Int,
    minutesToday: Int,
    done: Boolean,
    doneOn: LocalDate?,
    onToggle: () -> Unit,
    onLogPractice: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    topic,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (resolvedName != null && resolvedName != topic) {
                    Text(
                        "Syllabus topic: $resolvedName",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val targetText = if (target != null) "MCQ target $target" else "Not in plan"
                val attemptsText = if (attemptsToday > 0 || minutesToday > 0) {
                    " · $attemptsToday attempted today" + if (correctToday > 0) " ($correctToday correct)" else ""
                } else {
                    ""
                }
                Text(
                    targetText + attemptsText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (done && doneOn != null) {
                    Text(
                        "Done ${Dates.pretty(doneOn)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Semantic.done,
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (done) {
                OutlinedButton(onClick = onToggle, modifier = Modifier.testTag("$tag-toggle")) {
                    Text("Undo done")
                }
            } else {
                Button(onClick = onToggle, modifier = Modifier.testTag("$tag-toggle")) {
                    Text("Mark done")
                }
            }
            OutlinedButton(
                onClick = onLogPractice,
                modifier = Modifier.testTag("$tag-log"),
            ) { Text("Log practice") }
        }
    }
}

@Composable
private fun RevisionTaskCard(task: GuidedRevisionTask, vm: GuidedTrackerViewModel) {
    SectionCard {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    task.label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    textDecoration = if (task.status != GuidedRevisionStatus.PENDING) TextDecoration.LineThrough else null,
                )
                if (task.action.isNotBlank()) {
                    Text(task.action, style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    "Day ${task.sourceDay} · ${task.topicText.ifBlank { "—" }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Due ${Dates.pretty(task.dueDate)}" +
                        (task.completedOn?.let { " · ${task.status.name.lowercase().replaceFirstChar { c -> c.uppercase() }} ${Dates.pretty(it)}" } ?: ""),
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        task.status != GuidedRevisionStatus.PENDING -> Semantic.done
                        task.overdue -> Semantic.overdue
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            when (task.status) {
                GuidedRevisionStatus.PENDING -> Pill(
                    if (task.overdue) "Overdue" else "Pending",
                    if (task.overdue) Semantic.overdue else MaterialTheme.colorScheme.primary,
                )
                GuidedRevisionStatus.DONE -> Pill("Done", Semantic.done)
                GuidedRevisionStatus.SKIPPED -> Pill("Skipped", MaterialTheme.colorScheme.outline)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (task.status == GuidedRevisionStatus.PENDING) {
                Button(
                    onClick = {
                        vm.markRevision(task.sourceDay, task.cycleIndex, GuidedRevisionStatus.DONE)
                    },
                    modifier = Modifier.testTag("revision-${task.sourceDay}-${task.cycleIndex}-done"),
                ) { Text("Mark done") }
                OutlinedButton(
                    onClick = {
                        vm.markRevision(task.sourceDay, task.cycleIndex, GuidedRevisionStatus.SKIPPED)
                    },
                    modifier = Modifier.testTag("revision-${task.sourceDay}-${task.cycleIndex}-skip"),
                ) { Text("Skip") }
            } else {
                OutlinedButton(
                    onClick = {
                        vm.clearRevision(task.sourceDay, task.cycleIndex)
                    },
                    modifier = Modifier.testTag("revision-${task.sourceDay}-${task.cycleIndex}-undo"),
                ) { Text("Undo") }
            }
            OutlinedButton(
                onClick = { vm.openRevisionPracticeSheet(task.sourceDay) },
                modifier = Modifier.testTag("revision-${task.sourceDay}-${task.cycleIndex}-log"),
            ) {
                Text("Log study")
            }
        }
    }
}

private fun revisionSubtitle(tracker: GuidedTrackerState): String {
    val groups = tracker.revision.groups
    return buildList {
        if (groups.overdue.isNotEmpty()) add("${groups.overdue.size} overdue")
        if (groups.dueToday.isNotEmpty()) add("${groups.dueToday.size} today")
        if (groups.upcoming.isNotEmpty()) add("${groups.upcoming.size} in next 7 days")
        if (groups.later.isNotEmpty()) add("${groups.later.size} later")
        if (groups.completed.isNotEmpty()) add("${groups.completed.size} done/skipped")
    }.joinToString(" · ").ifBlank { "Nothing due" }
}

@Composable
private fun McqProgressSection(tracker: GuidedTrackerState) {
    val mcq = tracker.mcq
    SectionCard(
        title = "MCQ progress",
        subtitle = "From your logged study sessions",
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile(
                label = "Technical attempted",
                value = mcq.technicalAttempted.toString(),
                supporting = "Target ${mcq.technicalTarget ?: "—"}",
                modifier = Modifier.weight(1f),
            )
            StatTile(
                label = "Technical accuracy",
                value = formatPercent(mcq.technicalAccuracyPercent),
                supporting = "Correct / scored",
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile(
                label = "Part A attempted",
                value = mcq.partAAttempted.toString(),
                supporting = "Target ${mcq.partATarget ?: "—"}",
                modifier = Modifier.weight(1f),
            )
            StatTile(
                label = "Part A accuracy",
                value = formatPercent(mcq.partAAccuracyPercent),
                supporting = "Correct / scored",
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Question counts come only from sessions logged on guided-plan topics. Ticking a task done does not add questions, and missing targets show as —.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TopicProgressCard(topic: com.preppilot.app.domain.aiplan.GuidedTopicProgress) {
    SectionCard {
        Text(
            topic.topicName,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            listOf(
                if (topic.part == com.preppilot.app.domain.aiplan.GuidedMcqPart.PART_A) "Part A" else "Technical",
                "Target ${topic.target ?: "—"}",
                "${topic.attempted} attempted",
                "Accuracy ${formatPercent(topic.accuracyPercent)}",
            ).joinToString(" · "),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        if (topic.targetPercent != null) {
            ProgressLine(
                label = "Target progress",
                progress = topic.targetPercent,
                valueText = "${topic.attempted} / ${topic.target}",
                color = if (topic.targetPercent >= 100.0) Semantic.done else MaterialTheme.colorScheme.primary,
            )
        } else {
            Text(
                "No MCQ target in plan (—).",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MockProgressSection(tracker: GuidedTrackerState, vm: GuidedTrackerViewModel) {
    val mocks = tracker.mocks
    SectionCard(
        title = "Mock tests",
        subtitle = if (mocks.items.isEmpty()) "No mocks planned" else "${mocks.recordedCount} recorded of ${mocks.items.size}",
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile(
                label = "Avg Part A",
                value = formatMarks(mocks.averagePartA),
                modifier = Modifier.weight(1f),
            )
            StatTile(
                label = "Avg Part B",
                value = formatMarks(mocks.averagePartB),
                modifier = Modifier.weight(1f),
            )
            StatTile(
                label = "Best total",
                value = formatMarks(mocks.bestTotal),
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Average total: ${formatMarks(mocks.averageTotal)}. Counts-mode results also appear in Insights as linked mocks; manual results stay only here.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MockTrackerCard(
    item: com.preppilot.app.domain.aiplan.GuidedMockTrackerItem,
    vm: GuidedTrackerViewModel,
) {
    SectionCard(
        title = "Mock ${item.number}",
        subtitle = listOfNotNull(
            item.plannedDay?.let { "Day $it" },
            item.date?.let { Dates.pretty(it) },
            item.purpose.takeIf { it.isNotBlank() },
        ).joinToString(" · ").ifBlank { "No date" },
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val statusColor = when (item.status) {
                GuidedMockStatus.RECORDED -> Semantic.done
                GuidedMockStatus.DUE -> Semantic.overdue
                GuidedMockStatus.TODAY -> Semantic.warning
                GuidedMockStatus.UPCOMING -> MaterialTheme.colorScheme.outline
            }
            Pill(
                when (item.status) {
                    GuidedMockStatus.UPCOMING -> "Upcoming"
                    GuidedMockStatus.TODAY -> "Today"
                    GuidedMockStatus.DUE -> "Due"
                    GuidedMockStatus.RECORDED -> "Recorded"
                },
                statusColor,
            )
            if (item.isExtra) Pill("Extra", MaterialTheme.colorScheme.secondary)
        }
        Spacer(Modifier.height(8.dp))
        val result = item.result
        if (result == null) {
            Text(
                "No result recorded yet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            KeyValueRow("Part A", formatMarks(result.partAMarks))
            KeyValueRow("Part B", formatMarks(result.partBMarks))
            KeyValueRow("Total", formatMarks(result.totalMarks))
            if (result.hasCounts) {
                Text(
                    "Counts were entered; linked mock in Insights.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    "Manual marks result — counts and accuracy are not in Insights.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(6.dp))
            item.partAssessments.forEach { assessment ->
                val qual = when (assessment.qualifyingStatus) {
                    GuidedThresholdStatus.PASS -> "Pass"
                    GuidedThresholdStatus.FAIL -> "Below"
                    GuidedThresholdStatus.UNKNOWN -> "—"
                }
                val target = when (assessment.targetStatus) {
                    GuidedThresholdStatus.PASS -> "Target met"
                    GuidedThresholdStatus.FAIL -> "Below target"
                    GuidedThresholdStatus.UNKNOWN -> "—"
                }
                Text(
                    "${assessment.name}: qualifying ${formatMarks(assessment.partMarks)} / ${formatMarks(assessment.qualifyingMarks)} ($qual) · target ${formatTargetRange(assessment.targetMinMarks, assessment.targetMaxMarks)} ($target)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val overallQual = thresholdLabel(item.qualifyingStatus, "Qualifying")
            val overallTarget = thresholdLabel(item.targetStatus, "Target")
            Text(
                "$overallQual · $overallTarget",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (result.notes.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(result.notes, style = MaterialTheme.typography.bodySmall)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (result == null) {
                Button(
                    onClick = { vm.openMockSheet(item.number) },
                    modifier = Modifier.testTag("mock-${item.number}-record"),
                ) { Text("Record result") }
            } else {
                OutlinedButton(
                    onClick = { vm.openMockSheet(item.number) },
                    modifier = Modifier.testTag("mock-${item.number}-record"),
                ) { Text("Edit result") }
                TextButton(
                    onClick = { vm.requestDeleteMock(item.number) },
                    modifier = Modifier.testTag("mock-${item.number}-delete"),
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

private fun thresholdLabel(status: GuidedThresholdStatus, label: String): String = when (status) {
    GuidedThresholdStatus.PASS -> "$label: met"
    GuidedThresholdStatus.FAIL -> "$label: not met"
    GuidedThresholdStatus.UNKNOWN -> "$label: —"
}

@Composable
private fun CompactDayRow(day: GuidedTrackerDay, onClick: () -> Unit) {
    SectionCard(modifier = Modifier.testTag("day-row-${day.dayNumber}").clickable(onClick = onClick)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "Day ${day.dayNumber}" + (day.date?.let { " · ${Dates.pretty(it)}" }.orEmpty()),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    listOfNotNull(
                        day.technicalTopic.takeIf { it.isNotBlank() }?.let { "T: $it" },
                        day.partATopic.takeIf { it.isNotBlank() }?.let { "A: $it" },
                        day.plannedMock?.let { "Mock ${it.number}" },
                    ).joinToString(" · ").ifBlank { "No topics" },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
            }
            if (day.technicalDone) Text("T✓", style = MaterialTheme.typography.labelSmall, color = Semantic.done)
            if (day.partADone) Text("A✓", style = MaterialTheme.typography.labelSmall, color = Semantic.done)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PracticeSheet(
    state: GuidedTrackerUiState,
    vm: GuidedTrackerViewModel,
) {
    val sheet = state.practiceSheet ?: return
    val tracker = state.tracker ?: return
    val day = tracker.day(sheet.dayNumber)
    val target = when (sheet.part) {
        com.preppilot.app.data.repo.GuidedPracticePart.TECHNICAL -> day?.technicalMcqTarget
        com.preppilot.app.data.repo.GuidedPracticePart.PART_A -> day?.partAMcqTarget
    }
    val topicText = when (sheet.part) {
        com.preppilot.app.data.repo.GuidedPracticePart.TECHNICAL -> day?.technicalTopic
        com.preppilot.app.data.repo.GuidedPracticePart.PART_A -> day?.partATopic
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = { vm.closePracticeSheet() },
        sheetState = sheetState,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "Log practice · Day ${sheet.dayNumber} · ${sheet.partLabel}",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                "${topicText?.ifBlank { "—" } ?: "—"} · ${if (target != null) "MCQ target $target" else "Not in plan"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            when {
                sheet.resolving -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(Modifier.height(20.dp).width(20.dp))
                        Text("Preparing the syllabus topic…", style = MaterialTheme.typography.bodySmall)
                    }
                }
                sheet.resolveError != null -> {
                    InfoBanner(
                        title = "Could not prepare topic",
                        text = sheet.resolveError,
                        tone = BannerTone.WARNING,
                    )
                    OutlinedButton(onClick = { vm.retryResolvePracticeTarget() }) { Text("Retry") }
                }
                sheet.target != null -> {
                    Text(
                        "Topic: ${sheet.target.topicName}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (sheet.target.created) {
                        Text(
                            "New topic added to syllabus",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            DateField(
                label = "Date",
                date = sheet.date,
                onDate = { vm.onPracticeEvent(GuidedPracticeEvent.DateChanged(it)) },
            )
            NumberField(
                label = "Minutes studied",
                value = sheet.minutes,
                onValue = { vm.onPracticeEvent(GuidedPracticeEvent.MinutesChanged(it)) },
                suffix = "min",
                decimal = false,
                modifier = Modifier.testTag("practice-minutes"),
            )
            NumberField(
                label = "Questions attempted",
                value = sheet.attempted,
                onValue = { vm.onPracticeEvent(GuidedPracticeEvent.AttemptedChanged(it)) },
                decimal = false,
                modifier = Modifier.testTag("practice-attempted"),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(
                    label = "Correct",
                    value = sheet.correct,
                    onValue = { vm.onPracticeEvent(GuidedPracticeEvent.CorrectChanged(it)) },
                    decimal = false,
                    modifier = Modifier.weight(1f).testTag("practice-correct"),
                )
                NumberField(
                    label = "Incorrect",
                    value = sheet.incorrect,
                    onValue = { vm.onPracticeEvent(GuidedPracticeEvent.IncorrectChanged(it)) },
                    decimal = false,
                    modifier = Modifier.weight(1f).testTag("practice-incorrect"),
                )
            }
            OutlinedTextField(
                value = sheet.notes,
                onValueChange = { vm.onPracticeEvent(GuidedPracticeEvent.NotesChanged(it)) },
                label = { Text("Notes") },
                modifier = Modifier.fillMaxWidth().testTag("practice-notes"),
                enabled = !sheet.saving,
            )
            if (sheet.errors.isNotEmpty()) {
                InfoBanner(
                    title = "Check the practice details",
                    text = sheet.errors.joinToString("\n"),
                    tone = BannerTone.WARNING,
                )
            }
            Text(
                "Saving logs a study session with source MANUAL. It does not tick this day done.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { vm.onPracticeEvent(GuidedPracticeEvent.Save) },
                    enabled = !sheet.saving && !sheet.resolving && sheet.target != null && sheet.resolveError == null,
                    modifier = Modifier.testTag("practice-save"),
                ) {
                    Text(if (sheet.saving) "Saving…" else "Save practice")
                }
                OutlinedButton(
                    onClick = { vm.closePracticeSheet() },
                    enabled = !sheet.saving,
                    modifier = Modifier.testTag("practice-cancel"),
                ) { Text("Cancel") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MockResultSheet(
    state: GuidedTrackerUiState,
    vm: GuidedTrackerViewModel,
) {
    val sheet = state.mockSheet ?: return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = { vm.closeMockSheet() },
        sheetState = sheetState,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "Mock ${sheet.mockNumber} result",
                style = MaterialTheme.typography.titleMedium,
            )
            if (sheet.plannedMock?.purpose?.isNotBlank() == true) {
                Text(
                    sheet.plannedMock.purpose,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (sheet.mode == GuidedMockScoringMode.COUNTS) {
                InfoBanner(
                    title = "Counts mode",
                    text = "Part A and Part B questions and marks are in the plan pattern with negative marking. Enter correct and incorrect counts; unattempted and marks are calculated automatically.",
                    tone = BannerTone.INFO,
                )
                Text(
                    "${sheet.partAName}: ${sheet.partAQuestions ?: "—"} questions · ${formatMarks(sheet.partAMaxMarks)} marks" +
                        " · ${sheet.partAQualifyingMarks?.let { "qualifying ${formatMarks(it)}" } ?: "qualifying —"}" +
                        " · target ${formatTargetRange(sheet.partATargetMin, sheet.partATargetMax)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "${sheet.partBName}: ${sheet.partBQuestions ?: "—"} questions · ${formatMarks(sheet.partBMaxMarks)} marks" +
                        " · ${sheet.partBQualifyingMarks?.let { "qualifying ${formatMarks(it)}" } ?: "qualifying —"}" +
                        " · target ${formatTargetRange(sheet.partBTargetMin, sheet.partBTargetMax)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(
                        label = "${sheet.partAName} correct",
                        value = sheet.partACorrect,
                        onValue = { vm.onMockEvent(GuidedMockEvent.PartACorrectChanged(it)) },
                        decimal = false,
                        modifier = Modifier.weight(1f).testTag("mock-a-correct"),
                    )
                    NumberField(
                        label = "${sheet.partAName} incorrect",
                        value = sheet.partAIncorrect,
                        onValue = { vm.onMockEvent(GuidedMockEvent.PartAIncorrectChanged(it)) },
                        decimal = false,
                        modifier = Modifier.weight(1f).testTag("mock-a-incorrect"),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(
                        label = "${sheet.partBName} correct",
                        value = sheet.partBCorrect,
                        onValue = { vm.onMockEvent(GuidedMockEvent.PartBCorrectChanged(it)) },
                        decimal = false,
                        modifier = Modifier.weight(1f).testTag("mock-b-correct"),
                    )
                    NumberField(
                        label = "${sheet.partBName} incorrect",
                        value = sheet.partBIncorrect,
                        onValue = { vm.onMockEvent(GuidedMockEvent.PartBIncorrectChanged(it)) },
                        decimal = false,
                        modifier = Modifier.weight(1f).testTag("mock-b-incorrect"),
                    )
                }
                val computed = sheet.computed
                if (computed != null && computed.errors.isEmpty()) {
                    KeyValueRow(
                        "Part A",
                        "${formatMarks(computed.partAMarks)} / ${formatMarks(computed.partA?.maxMarks)} · unattempted ${computed.partA?.unattempted ?: "—"}",
                    )
                    KeyValueRow(
                        "Part B",
                        "${formatMarks(computed.partBMarks)} / ${formatMarks(computed.partB?.maxMarks)} · unattempted ${computed.partB?.unattempted ?: "—"}",
                    )
                    KeyValueRow("Total", "${formatMarks(computed.totalMarks)} / ${formatMarks(computed.maxMarks)}")
                    Text(
                        "Total unattempted: ${computed.unattempted}. Saving also creates or updates a linked mock in Insights.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                InfoBanner(
                    title = "Manual marks mode",
                    text = "${sheet.manualReason ?: "The plan pattern does not have enough details for counts mode."} Enter Part A and Part B marks directly. Question counts and accuracy from this result will not reach Insights.",
                    tone = BannerTone.WARNING,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(
                        label = "Part A marks (max ${formatMarks(sheet.partAMaxMarks)})",
                        value = sheet.partAMarks,
                        onValue = { vm.onMockEvent(GuidedMockEvent.PartAMarksChanged(it)) },
                        decimal = true,
                        modifier = Modifier.weight(1f).testTag("mock-a-marks"),
                    )
                    NumberField(
                        label = "Part B marks (max ${formatMarks(sheet.partBMaxMarks)})",
                        value = sheet.partBMarks,
                        onValue = { vm.onMockEvent(GuidedMockEvent.PartBMarksChanged(it)) },
                        decimal = true,
                        modifier = Modifier.weight(1f).testTag("mock-b-marks"),
                    )
                }
                val manual = sheet.computedManual
                if (manual != null && manual.errors.isEmpty()) {
                    KeyValueRow("Total", "${formatMarks(manual.totalMarks)} / ${formatMarks(manual.totalMaxMarks)}")
                }
                Text(
                    "Manual results are stored only in the guided tracker. No Insights mock is created.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DateField(
                label = "Date taken",
                date = sheet.date,
                onDate = { vm.onMockEvent(GuidedMockEvent.DateChanged(it)) },
            )
            OutlinedTextField(
                value = sheet.notes,
                onValueChange = { vm.onMockEvent(GuidedMockEvent.NotesChanged(it)) },
                label = { Text("Notes") },
                modifier = Modifier.fillMaxWidth().testTag("mock-notes"),
                enabled = !sheet.saving,
            )
            if (sheet.errors.isNotEmpty()) {
                InfoBanner(
                    title = "Check the mock result",
                    text = sheet.errors.joinToString("\n"),
                    tone = BannerTone.WARNING,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { vm.onMockEvent(GuidedMockEvent.Save) },
                    enabled = !sheet.saving,
                    modifier = Modifier.testTag("mock-save"),
                ) {
                    Text(if (sheet.saving) "Saving…" else "Save result")
                }
                OutlinedButton(
                    onClick = { vm.closeMockSheet() },
                    enabled = !sheet.saving,
                    modifier = Modifier.testTag("mock-cancel"),
                ) { Text("Cancel") }
                if (sheet.isEdit) {
                    TextButton(
                        onClick = { vm.requestDeleteMock(sheet.mockNumber) },
                        enabled = !sheet.saving,
                        modifier = Modifier.testTag("mock-delete"),
                    ) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

private fun formatMarks(value: Double?): String {
    if (value == null) return "—"
    return if (value == value.toLong().toDouble()) value.toLong().toString()
    else String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
}

private fun formatTargetRange(min: Double?, max: Double?): String = when {
    min == null -> "—"
    max == null -> formatMarks(min)
    else -> "${formatMarks(min)}–${formatMarks(max)}"
}

private fun formatPercent(value: Double?): String {
    if (value == null) return "—"
    return "${value.roundToInt()}%"
}
