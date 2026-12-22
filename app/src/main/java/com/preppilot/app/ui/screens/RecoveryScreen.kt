package com.preppilot.app.ui.screens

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.preppilot.app.domain.CarryItem
import com.preppilot.app.domain.Dates
import com.preppilot.app.domain.RecoveryPlacement
import com.preppilot.app.domain.RecoveryPreview
import com.preppilot.app.domain.RecoverySettlement
import com.preppilot.app.ui.AppViewModel
import com.preppilot.app.ui.components.BannerTone
import com.preppilot.app.ui.components.ConfirmDialog
import com.preppilot.app.ui.components.EmptyState
import com.preppilot.app.ui.components.InfoBanner
import com.preppilot.app.ui.components.LoadingState
import com.preppilot.app.ui.components.Pill
import com.preppilot.app.ui.components.PrepScreen
import com.preppilot.app.ui.components.SectionCard
import com.preppilot.app.ui.components.StatTile
import com.preppilot.app.ui.theme.Semantic
import com.preppilot.app.ui.viewModelFactory
import java.time.LocalDate
import kotlin.math.roundToInt

@Composable
fun RecoveryScreen(
    appVm: AppViewModel,
    projectId: Long,
    onBack: () -> Unit,
    onOpenPlanner: () -> Unit,
) {
    val vm: RecoveryViewModel = viewModel(
        key = "recovery-$projectId",
        factory = viewModelFactory { RecoveryViewModel(appVm.repository, projectId) },
    )
    val state by vm.state.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val settlement by vm.settlement.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    var showSkipConfirm by remember { mutableStateOf(false) }
    var showNoShieldConfirm by remember { mutableStateOf(false) }
    var showRecordConfirm by remember { mutableStateOf(false) }
    val shownSettlement = settlement ?: state.preview?.existingReview
        ?.takeIf { it.status == "SETTLED" || (it.status == "DISMISSED" && it.batches > 0) }
        ?.let { RecoverySettlement.fromReview(it) }

    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            vm.clearMessage()
        }
    }

    PrepScreen(
        title = "Weekly recovery",
        onBack = onBack,
        bottomBar = {
            if (state.preview != null || shownSettlement != null) {
                RecoveryActionBar(
                    state = state,
                    settlement = settlement,
                    onAccept = {
                        if (state.preview?.needsShield == true && settlement == null) {
                            showNoShieldConfirm = true
                        } else {
                            vm.accept()
                        }
                    },
                    onSkip = { showSkipConfirm = true },
                    onLater = { vm.later(onBack) },
                    onRecord = { showRecordConfirm = true },
                    onDone = onBack,
                    onOpenPlanner = onOpenPlanner,
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            val preview = state.preview
            when {
                state.loading -> LoadingState("Reading this week's plan…")
                preview == null -> EmptyState(
                    icon = Icons.Filled.Shield,
                    title = "Weekly recovery is off",
                    message = "Turn on a weekly recovery window in Availability to catch unfinished topics " +
                        "instead of letting them pile up.",
                    actionLabel = null,
                )
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item { WeekSummaryCard(preview) }
                    item {
                        PendingCard(
                            preview = preview,
                            selected = state.selected,
                            onToggle = vm::toggleItem,
                            onSelectAll = vm::selectAll,
                            onSelectNone = vm::selectNone,
                        )
                    }
                    if (preview.hasWork) {
                        item {
                            WindowCard(
                                preview = preview,
                                placements = state.placements,
                                overflowMinutes = state.overflowMinutes,
                            )
                        }
                    }
                    if (preview.weekReviewEligible && shownSettlement == null) {
                        item { WeekReviewCard(preview) }
                    }
                    item { ShieldCard(preview) }
                    shownSettlement?.let { done ->
                        item { SettlementCard(settlement = done) }
                    }
                    if (preview.warnings.isNotEmpty()) {
                        item {
                            InfoBanner(
                                title = "What this week allows",
                                text = preview.warnings.joinToString(" "),
                                tone = BannerTone.INFO,
                            )
                        }
                    }
                    item {
                        InfoBanner(
                            title = "Recovery never rewrites history",
                            text = "Sessions and completed blocks stay exactly as recorded. Only pending, unlocked " +
                                "blocks can move, and the topics keep their place in the syllabus.",
                            tone = BannerTone.INFO,
                        )
                    }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(12.dp))
        }
    }

    if (showRecordConfirm) {
        val preview = state.preview
        val clean = preview?.cleanSourceWeek == true
        val sourceLabel = preview?.sourceWeekStart?.let { Dates.pretty(it, "dd MMM") } ?: "last week"
        ConfirmDialog(
            title = if (clean) "Record clean week?" else "Record week result?",
            message = if (clean) {
                "Records the week of $sourceLabel as clean. Your streak and shield bank update " +
                    "once and this cannot be repeated for extra rewards."
            } else {
                "Records the week of $sourceLabel as missed. Your clean-week streak resets to zero " +
                    "and no shield is earned. Pending work is not changed."
            },
            confirmLabel = "Record week",
            destructive = false,
            onConfirm = {
                showRecordConfirm = false
                vm.recordCleanWeek()
            },
            onDismiss = { showRecordConfirm = false },
        )
    }
    if (showSkipConfirm) {
        ConfirmDialog(
            title = "Skip these blocks?",
            message = "Skip closes the missed blocks. The topics stay in your syllabus and future plans.",
            confirmLabel = "Skip them",
            destructive = false,
            onConfirm = { vm.skip() },
            onDismiss = { showSkipConfirm = false },
        )
    }
    if (showNoShieldConfirm) {
        ConfirmDialog(
            title = "Recover without a shield?",
            message = "No shields left. You can still recover the unfinished work, but the clean-week streak restarts at zero.",
            confirmLabel = "Recover anyway",
            destructive = false,
            onConfirm = { vm.accept(allowWithoutShield = true) },
            onDismiss = { showNoShieldConfirm = false },
        )
    }
}

@Composable
private fun RecoveryActionBar(
    state: RecoveryUiState,
    settlement: RecoverySettlement?,
    onAccept: () -> Unit,
    onSkip: () -> Unit,
    onLater: () -> Unit,
    onRecord: () -> Unit,
    onDone: () -> Unit,
    onOpenPlanner: () -> Unit,
) {
    val preview = state.preview
    val hasWork = preview?.hasWork == true
    val reviewed = preview?.reviewCompleted == true || settlement != null
    val hasSelection = state.selected.isNotEmpty() && state.placements.isNotEmpty()
    val recordPending = preview != null && !hasWork && !reviewed && preview.weekReviewEligible
    val done = !hasWork && reviewed
    val primaryLabel = when {
        preview?.needsShield == true -> "Recover without a shield"
        reviewed -> "Fit remaining into window"
        else -> "Fit into recovery window"
    }
    Surface(tonalElevation = 3.dp) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            when {
                hasWork && preview != null -> {
                    Text(
                        when {
                            state.selected.isEmpty() -> "Select at least one unfinished block."
                            state.placements.isEmpty() -> "The window is full this week."
                            state.overflowMinutes > 0 ->
                                "${Dates.formatMinutes(state.placements.sumOf { it.minutes })} fits; " +
                                    "${Dates.formatMinutes(state.overflowMinutes)} still does not."
                            else -> "All selected work fits this week's window."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onSkip,
                            enabled = !state.busy,
                        ) { Text(if (reviewed) "Close remaining" else "Skip these") }
                        Button(
                            onClick = onAccept,
                            enabled = !state.busy && hasSelection,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(if (state.busy) "Working…" else primaryLabel)
                        }
                    }
                    if (!reviewed) {
                        TextButton(
                            onClick = onLater,
                            enabled = !state.busy,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Later") }
                    }
                }

                recordPending && preview != null -> {
                    val clean = preview.cleanSourceWeek
                    Text(
                        if (clean) {
                            "Last week was clean. Record it to update your streak and shield bank."
                        } else {
                            "Last week missed the clean-week threshold. Recording resets the streak."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = onRecord,
                        enabled = !state.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            when {
                                state.busy -> "Recording…"
                                clean -> "Record clean week"
                                else -> "Record week result"
                            },
                        )
                    }
                    TextButton(
                        onClick = onDone,
                        enabled = !state.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Not now") }
                }

                else -> {
                    if (!done) {
                        Text(
                            "Nothing to record for this week.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onDone, enabled = !state.busy) { Text("Done") }
                        Button(onClick = onOpenPlanner, modifier = Modifier.weight(1f)) {
                            Icon(
                                Icons.Filled.CalendarMonth,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Open Planner")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekSummaryCard(preview: RecoveryPreview) {
    val weekEnd = preview.sourceWeekStart.plusDays(6)
    SectionCard(
        title = "Week of ${Dates.pretty(preview.sourceWeekStart, "dd MMM")}",
        subtitle = "${Dates.pretty(preview.sourceWeekStart, "dd MMM")} – ${Dates.pretty(weekEnd, "dd MMM")}",
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("Planned", Dates.formatMinutes(preview.plannedMinutes), modifier = Modifier.weight(1f))
            StatTile(
                "Done",
                Dates.formatMinutes(preview.completedMinutes),
                accent = Semantic.done,
                modifier = Modifier.weight(1f),
            )
            StatTile(
                "Unfinished",
                Dates.formatMinutes(preview.carryMinutes),
                accent = if (preview.hasWork) Semantic.warning else Semantic.done,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            if (preview.plannedMinutes <= 0) {
                "No plan blocks were scheduled last week."
            } else {
                "Plan adherence ${preview.completionPct.roundToInt()}%."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun WeekReviewCard(preview: RecoveryPreview) {
    val clean = preview.cleanSourceWeek
    val weekEnd = preview.sourceWeekStart.plusDays(6)
    val pct = preview.completionPct.roundToInt()
    SectionCard(
        title = if (clean) "Clean week ready to record" else "Weekly result ready to record",
        subtitle = "${Dates.pretty(preview.sourceWeekStart, "dd MMM")} – ${Dates.pretty(weekEnd, "dd MMM")}",
    ) {
        Text(
            if (clean) {
                "You completed $pct% of last week's planned work with nothing left pending."
            } else {
                "You completed $pct% of last week's planned work; the clean-week threshold is 90%."
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            if (clean) {
                val nextStreak = preview.streakWeeks + 1
                val reward = when {
                    preview.shieldBalance >= 3 -> "Your shield bank is full, so no shield is added."
                    preview.shieldOutcome -> "This week's shield roll will add a shield."
                    else -> "This week's shield roll does not add a shield."
                }
                "Recording advances your streak to $nextStreak week(s). $reward"
            } else {
                "Recording resets your clean-week streak to zero and does not roll for a shield."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Nothing is recorded until you confirm.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PendingCard(
    preview: RecoveryPreview,
    selected: Set<Long>,
    onToggle: (Long) -> Unit,
    onSelectAll: () -> Unit,
    onSelectNone: () -> Unit,
) {
    SectionCard(
        title = "Pending now",
        subtitle = "Past blocks that are still real work",
        trailing = {
            if (preview.carryItems.isNotEmpty()) {
                Row {
                    TextButton(onClick = onSelectAll) { Text("All") }
                    TextButton(onClick = onSelectNone) { Text("None") }
                }
            }
        },
    ) {
        if (preview.carryItems.isEmpty()) {
            Text(
                "Nothing to recover. The source week's plan is finished or closed.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            preview.carryItems.forEachIndexed { index, item ->
                if (index > 0) HorizontalDivider(Modifier.padding(vertical = 4.dp))
                CarryRow(item = item, checked = item.sourceBlockId in selected, onToggle = onToggle)
            }
        }
        if (preview.ignoredBlocks.isNotEmpty()) {
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(
                "No longer relevant (${preview.ignoredBlocks.size})",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            preview.ignoredBlocks.forEach { (blockId, reason) ->
                Text(
                    "Block $blockId · $reason",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun CarryRow(item: CarryItem, checked: Boolean, onToggle: (Long) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle(item.sourceBlockId) })
        Column(Modifier.weight(1f)) {
            Text(item.label, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
            Text(
                "${item.kind.lowercase().replaceFirstChar { it.uppercase() }} · " +
                    "${Dates.pretty(item.originalDate, "EEE dd MMM")} · ${Dates.formatMinutes(item.minutes)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Pill(Dates.formatMinutes(item.minutes))
    }
}

@Composable
private fun WindowCard(
    preview: RecoveryPreview,
    placements: List<RecoveryPlacement>,
    overflowMinutes: Int,
) {
    val byDate = placements.groupBy { it.date }
    val targetEnd = preview.targetWeekStart.plusDays(6)
    SectionCard(
        title = "Recovery window",
        subtitle = "${Dates.pretty(preview.targetWeekStart, "dd MMM")} – ${Dates.pretty(targetEnd, "dd MMM")}",
    ) {
        if (preview.windowDates.isEmpty()) {
            Text(
                "No day in this week has free time for recovery.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@SectionCard
        }
        Text(
            "${Dates.formatMinutes(preview.usedWindowMinutes)} already placed this week · " +
                "${Dates.formatMinutes(preview.reservedMinutes)} in the window.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        preview.windowDates.sorted().forEach { date ->
            WindowDayRow(
                date = date,
                freeMinutes = preview.slots[date] ?: 0,
                placements = byDate[date].orEmpty(),
            )
        }
        if (overflowMinutes > 0) {
            Spacer(Modifier.height(8.dp))
            InfoBanner(
                "Only ${Dates.formatMinutes(placements.sumOf { it.minutes })} fits. " +
                    "${Dates.formatMinutes(overflowMinutes)} does not fit — skip or shorten part of it.",
                BannerTone.WARNING,
            )
        }
    }
}

@Composable
private fun WindowDayRow(date: LocalDate, freeMinutes: Int, placements: List<RecoveryPlacement>) {
    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                Dates.pretty(date, "EEE dd MMM"),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${Dates.formatMinutes(freeMinutes)} free",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (placements.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                placements.forEach { placement ->
                    Pill(
                        text = "${placement.label.take(18)} · ${Dates.formatMinutes(placement.minutes)}",
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }
        } else {
            Text(
                "Kept free",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ShieldCard(preview: RecoveryPreview) {
    SectionCard(
        title = "Recovery shields",
        subtitle = "Gamified protection for a clean week",
        trailing = {
            Icon(
                Icons.Filled.Shield,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(20.dp),
            )
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile(
                "Shields",
                "${preview.shieldBalance} / 3",
                accent = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.weight(1f),
            )
            StatTile(
                "Streak",
                if (preview.streakWeeks > 0) "${preview.streakWeeks} wk" else "—",
                accent = Semantic.done,
                modifier = Modifier.weight(1f),
            )
            StatTile(
                "Last week",
                if (preview.cleanSourceWeek) "Clean" else "Missed",
                accent = if (preview.cleanSourceWeek) Semantic.done else Semantic.warning,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            when {
                preview.shieldBalance > 0 ->
                    "Using a shield keeps your ${preview.streakWeeks}-week streak. " +
                        "Shields are occasional: finishing a week as planned may earn one."
                preview.shieldSpentThisWeek ->
                    "A shield was already used this week."
                preview.usedWindowMinutes > 0 ->
                    "Recovered without a shield this week. The clean-week streak restarted."
                else ->
                    "No shields left. You can still recover; your clean-week streak restarts. " +
                        "Finishing a week as planned may earn one."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (preview.usedWindowMinutes > 0) {
            Spacer(Modifier.height(6.dp))
            Text(
                "${Dates.formatMinutes(preview.usedWindowMinutes)} is already placed in this week's window.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SettlementCard(settlement: RecoverySettlement) {
    val review = settlement.review
    val skipped = review.status == "DISMISSED"
    val cleanRecord = review.status == "SETTLED" &&
        review.clean && review.carriedMinutes == 0 && review.placedMinutes == 0
    SectionCard(
        title = when {
            skipped -> "Missed blocks closed"
            cleanRecord -> "Clean week recorded"
            else -> "Recovered into the window"
        },
        trailing = {
            Icon(
                Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = if (skipped) Semantic.warning else Semantic.done,
                modifier = Modifier.size(20.dp),
            )
        },
    ) {
        Text(
            when {
                skipped -> {
                    "The missed blocks are closed. The topics stay in your syllabus and future plans."
                }
                cleanRecord -> {
                    val source = Dates.parse(review.sourceWeekStartDate)
                        ?.let { Dates.pretty(it, "dd MMM") } ?: review.sourceWeekStartDate
                    "The week of $source was completed cleanly. No overdue work needed recovery."
                }
                else -> {
                    val target = Dates.parse(review.targetWeekStartDate)
                        ?.let { Dates.pretty(it, "dd MMM") } ?: review.targetWeekStartDate
                    "Recovered ${Dates.formatMinutes(settlement.placedMinutes)} into the week of $target."
                }
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            when {
                settlement.shieldSpent ->
                    "Shield spent · streak protected (${settlement.streakAfter} week(s))."
                settlement.shieldEarned ->
                    "Clean week · shield earned. Streak ${settlement.streakAfter} week(s)."
                cleanRecord && settlement.streakAfter > 0 ->
                    "Clean week · streak ${settlement.streakAfter} week(s). No shield this week."
                settlement.streakAfter == 0 -> "Streak reset to zero."
                else -> "Streak ${settlement.streakAfter} week(s)."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (settlement.overflowMinutes > 0) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.Warning,
                    contentDescription = null,
                    tint = Semantic.warning,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    "${Dates.formatMinutes(settlement.overflowMinutes)} did not fit and stays pending.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
