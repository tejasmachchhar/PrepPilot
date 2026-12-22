package com.preppilot.app.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.preppilot.app.data.db.ErrorLogEntity
import com.preppilot.app.data.db.ExamPhaseEntity
import com.preppilot.app.data.db.MockTestEntity
import com.preppilot.app.data.db.TopicEntity
import com.preppilot.app.domain.Dates
import com.preppilot.app.domain.ErrorStatus
import com.preppilot.app.domain.MockEngine
import com.preppilot.app.domain.ProgressEngine
import com.preppilot.app.domain.ProjectSnapshot
import com.preppilot.app.ui.AppViewModel
import com.preppilot.app.ui.components.BannerTone
import com.preppilot.app.ui.components.ConfirmDialog
import com.preppilot.app.ui.components.DateField
import com.preppilot.app.ui.components.InfoBanner
import com.preppilot.app.ui.components.LineChart
import com.preppilot.app.ui.components.LoadingState
import com.preppilot.app.ui.components.MiniBar
import com.preppilot.app.ui.components.NumberField
import com.preppilot.app.ui.components.Pill
import com.preppilot.app.ui.components.PrepScreen
import com.preppilot.app.ui.components.SectionCard
import com.preppilot.app.ui.components.SelectField
import com.preppilot.app.ui.components.StatTile
import com.preppilot.app.ui.theme.Semantic
import com.preppilot.app.ui.viewModelFactory
import java.time.LocalDate
import kotlin.math.roundToInt

private val ERROR_CAUSES = listOf(
    "Conceptual misunderstanding",
    "Silly mistake",
    "Question misread",
    "Formula or recall gap",
    "Time pressure",
    "Incomplete syllabus",
    "Other",
)

@Composable
fun InsightsScreen(appVm: AppViewModel, projectId: Long) {
    val vm: InsightsViewModel = viewModel(
        key = "insights-$projectId",
        factory = viewModelFactory { InsightsViewModel(appVm.repository, projectId) },
    )
    val snapshot by vm.snapshot.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()

    var mockDraft by remember { mutableStateOf<MockDraft?>(null) }
    var errorDraft by remember { mutableStateOf<ErrorDraft?>(null) }
    var deleteMockId by remember { mutableStateOf<Long?>(null) }
    var deleteErrorId by remember { mutableStateOf<Long?>(null) }
    var errorFilter by remember { mutableStateOf<ErrorStatus?>(null) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            vm.clearMessage()
        }
    }

    PrepScreen(
        title = "Insights",
        actions = {
            IconButton(onClick = {
                mockDraft = MockDraft()
            }) { Icon(Icons.Filled.Add, contentDescription = "Add mock test") }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            val snap = snapshot
            if (snap == null) {
                LoadingState()
            } else {
                val mocks = remember(snap) { snap.mocks.sortedByDescending { it.date } }
                val errors = remember(snap) { snap.errors.sortedByDescending { it.date } }
                val scoreTrend = remember(mocks) {
                    MockEngine.trend(mocks).map { Dates.pretty(it.first, "dd MMM") to it.second }
                }
                val accuracyTrend = remember(mocks) {
                    MockEngine.accuracyTrend(mocks).map { Dates.pretty(it.first, "dd MMM") to it.second }
                }
                val latest = mocks.firstOrNull()
                val latestScore = latest?.let { MockEngine.score(it) }
                val avgAccuracy = MockEngine.averageAccuracy(mocks)
                val unresolved = errors.count { it.status != ErrorStatus.RESOLVED.name }
                val filteredErrors = if (errorFilter == null) errors else errors.filter { it.status == errorFilter!!.name }
                val causes = remember(errors) { MockEngine.errorCauses(errors) }
                val repeated = remember(errors) { MockEngine.repeatedErrorTopics(errors) }

                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatTile("Mocks", mocks.size.toString(), modifier = Modifier.weight(1f))
                            StatTile(
                                "Latest",
                                latestScore?.let { "${it.scorePct.roundToInt()}%" } ?: "—",
                                supporting = latestScore?.let { "/ ${formatMarks(it.netScore)} net" },
                                accent = Semantic.done,
                                modifier = Modifier.weight(1f),
                            )
                            StatTile(
                                "Accuracy",
                                avgAccuracy?.let { "${it.roundToInt()}%" } ?: "—",
                                accent = if ((avgAccuracy ?: 100.0) < 60) Semantic.warning else Semantic.done,
                                modifier = Modifier.weight(1f),
                            )
                            StatTile(
                                "Open errors",
                                unresolved.toString(),
                                accent = if (unresolved > 0) Semantic.overdue else Semantic.done,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    if (snap.topics.any { !it.importedKey.isNullOrBlank() } || snap.syllabusSources.isNotEmpty()) {
                        item {
                            val importedTopics = snap.topics.filter { !it.importedKey.isNullOrBlank() }
                            val unknownTopics = importedTopics.filter {
                                it.targetQuestionCount == null && it.targetMarks == null && it.weightagePercent == null
                            }
                            SectionCard(title = "Imported syllabus coverage", subtitle = "Research data behind this project") {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    StatTile("Imported topics", importedTopics.size.toString(), modifier = Modifier.weight(1f))
                                    StatTile("Sources", snap.syllabusSources.size.toString(), modifier = Modifier.weight(1f))
                                    StatTile("Unknown data", unknownTopics.size.toString(), accent = if (unknownTopics.isNotEmpty()) Semantic.warning else Semantic.done, modifier = Modifier.weight(1f))
                                }
                                if (snap.syllabusImports.isNotEmpty()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        "Latest import recorded ${snap.syllabusImports.first().topicCount} topics and ${snap.syllabusImports.first().sourceCount} sources.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    item {
                        SectionCard(
                            title = "Score trend",
                            subtitle = if (mocks.isEmpty()) "Log a mock test to start the trend" else "Net score as a percentage of maximum marks",
                            trailing = {
                                IconButton(onClick = { mockDraft = MockDraft() }) {
                                    Icon(Icons.Filled.Add, contentDescription = "Add mock")
                                }
                            },
                        ) {
                            if (scoreTrend.isEmpty()) {
                                Text(
                                    "No mock tests yet. Add one after your next full or sectional test.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(8.dp))
                                Button(onClick = { mockDraft = MockDraft() }) { Text("Add mock test") }
                            } else {
                                LineChart(
                                    points = scoreTrend,
                                    color = MaterialTheme.colorScheme.secondary,
                                    yLabelSuffix = "%",
                                )
                                Spacer(Modifier.height(12.dp))
                                Text("Accuracy", style = MaterialTheme.typography.labelLarge)
                                Spacer(Modifier.height(4.dp))
                                LineChart(
                                    points = accuracyTrend,
                                    color = Semantic.done,
                                    height = 100.dp,
                                    yLabelSuffix = "%",
                                )
                            }
                        }
                    }
                    item {
                        MockListCard(
                            snapshot = snap,
                            mocks = mocks,
                            onEdit = { mock ->
                                mockDraft = MockDraft(
                                    id = mock.id,
                                    name = mock.name,
                                    date = Dates.parse(mock.date) ?: Dates.today(),
                                    testType = mock.testType,
                                    phaseId = mock.phaseId,
                                    totalQuestions = mock.totalQuestions.toString(),
                                    correct = mock.correct.toString(),
                                    incorrect = mock.incorrect.toString(),
                                    unattempted = mock.unattempted.toString(),
                                    maxMarks = formatMarks(mock.maxMarks),
                                    marksPerCorrect = formatMarks(mock.marksPerCorrect),
                                    negativeMarking = formatMarks(mock.negativeMarking),
                                    durationMinutes = mock.durationMinutes.toString(),
                                    percentile = mock.percentile?.let { formatMarks(it) } ?: "",
                                    rank = mock.rank?.toString() ?: "",
                                    notes = mock.notes,
                                )
                            },
                            onDelete = { deleteMockId = it },
                        )
                    }
                    item {
                        ErrorPatternsCard(
                            causes = causes,
                            repeated = repeated,
                            topicName = { id -> snapshot?.topicName(id) ?: "Removed topic" },
                        )
                    }
                    item {
                        SectionCard(
                            title = "Error log",
                            subtitle = "$unresolved open · ${errors.size} total",
                            trailing = {
                                IconButton(onClick = {
                                    errorDraft = ErrorDraft()
                                }) { Icon(Icons.Filled.Add, contentDescription = "Log error") }
                            },
                        ) {
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FilterChip(
                                    selected = errorFilter == null,
                                    onClick = { errorFilter = null },
                                    label = { Text("All") },
                                )
                                ErrorStatus.entries.forEach { status ->
                                    FilterChip(
                                        selected = errorFilter == status,
                                        onClick = {
                                            errorFilter = if (errorFilter == status) null else status
                                        },
                                        label = { Text(status.label) },
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            if (filteredErrors.isEmpty()) {
                                Text(
                                    if (errors.isEmpty()) "No errors logged yet. Capture mistakes while they are fresh."
                                    else "Nothing matches this filter.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (errors.isEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    OutlinedButton(onClick = { errorDraft = ErrorDraft() }) { Text("Log an error") }
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    filteredErrors.take(20).forEachIndexed { index, error ->
                                        if (index > 0) HorizontalDivider()
                                        ErrorRow(
                                            snapshot = snap,
                                            error = error,
                                            onEdit = { errorDraft = error.toDraft() },
                                            onStatus = { vm.updateErrorStatus(error, it) },
                                            onDelete = { deleteErrorId = error.id },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    item {
                        InfoBanner(
                            title = "Use errors, not vibes",
                            text = "Repeated error causes and unresolved topics point to what to revise next. Log outcomes after a retest so the list stays honest.",
                            tone = BannerTone.INFO,
                        )
                    }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(12.dp))
        }
    }

    val draft = mockDraft
    if (draft != null && snapshot != null) {
        MockEntryDialog(
            draft = draft,
            phases = snapshot!!.phases,
            onDismiss = { mockDraft = null },
            onSave = {
                vm.saveMock(it)
                mockDraft = null
            },
        )
    }
    val errDraft = errorDraft
    if (errDraft != null && snapshot != null) {
        ErrorEntryDialog(
            draft = errDraft,
            topics = snapshot!!.activeTopics,
            onDismiss = { errorDraft = null },
            onSave = {
                vm.saveError(it)
                errorDraft = null
            },
        )
    }
    val mockDelete = deleteMockId
    if (mockDelete != null) {
        ConfirmDialog(
            title = "Delete this mock test?",
            message = "Its score will be removed from the trends. Error entries linked to it are kept.",
            onConfirm = { vm.deleteMock(mockDelete) },
            onDismiss = { deleteMockId = null },
        )
    }
    val errorDelete = deleteErrorId
    if (errorDelete != null) {
        ConfirmDialog(
            title = "Delete this error entry?",
            message = "The mistake will no longer appear in error analytics.",
            onConfirm = { vm.deleteError(errorDelete) },
            onDismiss = { deleteErrorId = null },
        )
    }
}

@Composable
private fun MockListCard(
    snapshot: ProjectSnapshot,
    mocks: List<MockTestEntity>,
    onEdit: (MockTestEntity) -> Unit,
    onDelete: (Long) -> Unit,
) {
    SectionCard(
        title = "Mock tests",
        subtitle = "${mocks.size} recorded",
    ) {
        if (mocks.isEmpty()) {
            Text(
                "No tests yet. Add full mocks and sectionals to see score and accuracy trends.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                mocks.take(12).forEachIndexed { index, mock ->
                    if (index > 0) HorizontalDivider()
                    val score = MockEngine.score(mock)
                    var menu by remember { mutableStateOf(false) }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onEdit(mock) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                mock.name,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "${Dates.parse(mock.date)?.let { Dates.pretty(it) } ?: mock.date} · ${mock.testType}" +
                                    (mock.phaseId?.let { id -> snapshot.phase(id)?.name?.let { " · $it" } } ?: ""),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                "${score.scorePct.roundToInt()}%",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                "${formatMarks(score.netScore)} / ${formatMarks(mock.maxMarks)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        mock.percentile?.let {
                            Spacer(Modifier.width(6.dp))
                            Pill("${formatMarks(it)}%ile")
                        }
                        Box {
                            IconButton(onClick = { menu = true }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "Mock actions", modifier = Modifier.size(18.dp))
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Edit") },
                                    leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                                    onClick = {
                                        menu = false
                                        onEdit(mock)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Delete") },
                                    leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                                    onClick = {
                                        menu = false
                                        onDelete(mock.id)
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
private fun ErrorPatternsCard(
    causes: List<Pair<String, Int>>,
    repeated: Map<Long, Int>,
    topicName: (Long) -> String,
) {
    SectionCard(title = "Error patterns", subtitle = "What to revise next") {
        if (causes.isEmpty()) {
            Text(
                "No error data yet. Log mistakes after practice or mocks.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            val max = causes.maxOf { it.second }.coerceAtLeast(1)
            causes.take(6).forEach { (cause, count) ->
                MiniBar(
                    label = cause,
                    value = count.toString(),
                    fraction = count.toFloat() / max,
                    color = if (cause == "Conceptual misunderstanding") Semantic.overdue else MaterialTheme.colorScheme.secondary,
                )
            }
            if (repeated.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("Repeated topics", style = MaterialTheme.typography.labelLarge)
                Text(
                    repeated.entries.sortedByDescending { it.value }.take(4)
                        .joinToString(" · ") { "${topicName(it.key)} ×${it.value}" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ErrorRow(
    snapshot: ProjectSnapshot,
    error: ErrorLogEntity,
    onEdit: () -> Unit,
    onStatus: (ErrorStatus) -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val status = ErrorStatus.from(error.status)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Filled.ErrorOutline,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = when (status) {
                ErrorStatus.OPEN -> Semantic.overdue
                ErrorStatus.RETEST_PENDING -> Semantic.warning
                ErrorStatus.RESOLVED -> Semantic.done
            },
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                snapshot.topicName(error.topicId),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                buildString {
                    append(Dates.parse(error.date)?.let { Dates.pretty(it) } ?: error.date)
                    append(" · ")
                    append(error.causeCategory)
                    append(" · ${error.questionsMissed} missed")
                    error.plannedRetestDate?.let { append(" · retest $it") }
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Pill(
            status.label,
            color = when (status) {
                ErrorStatus.OPEN -> Semantic.overdue
                ErrorStatus.RETEST_PENDING -> Semantic.warning
                ErrorStatus.RESOLVED -> Semantic.done
            },
        )
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = "Error actions", modifier = Modifier.size(18.dp))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("Edit") },
                    leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                    onClick = {
                        menu = false
                        onEdit()
                    },
                )
                if (status != ErrorStatus.RESOLVED) {
                    DropdownMenuItem(
                        text = { Text("Mark resolved") },
                        onClick = {
                            menu = false
                            onStatus(ErrorStatus.RESOLVED)
                        },
                    )
                }
                if (status != ErrorStatus.RETEST_PENDING) {
                    DropdownMenuItem(
                        text = { Text("Mark retest pending") },
                        onClick = {
                            menu = false
                            onStatus(ErrorStatus.RETEST_PENDING)
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text("Delete") },
                    leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                    onClick = {
                        menu = false
                        onDelete()
                    },
                )
            }
        }
    }
}

@Composable
private fun MockEntryDialog(
    draft: MockDraft,
    phases: List<ExamPhaseEntity>,
    onDismiss: () -> Unit,
    onSave: (MockDraft) -> Unit,
) {
    var name by remember(draft) { mutableStateOf(draft.name) }
    var date by remember(draft) { mutableStateOf(draft.date) }
    var type by remember(draft) { mutableStateOf(draft.testType) }
    var phaseId by remember(draft) { mutableStateOf(draft.phaseId) }
    var total by remember(draft) { mutableStateOf(draft.totalQuestions) }
    var correct by remember(draft) { mutableStateOf(draft.correct) }
    var incorrect by remember(draft) { mutableStateOf(draft.incorrect) }
    var unattempted by remember(draft) { mutableStateOf(draft.unattempted) }
    var maxMarks by remember(draft) { mutableStateOf(draft.maxMarks) }
    var marksPerCorrect by remember(draft) { mutableStateOf(draft.marksPerCorrect) }
    var negative by remember(draft) { mutableStateOf(draft.negativeMarking) }
    var duration by remember(draft) { mutableStateOf(draft.durationMinutes) }
    var percentile by remember(draft) { mutableStateOf(draft.percentile) }
    var rank by remember(draft) { mutableStateOf(draft.rank) }
    var notes by remember(draft) { mutableStateOf(draft.notes) }
    var error by remember { mutableStateOf<String?>(null) }

    val phaseOptions: List<ExamPhaseEntity?> = remember(phases) { listOf<ExamPhaseEntity?>(null) + phases }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (draft.id == 0L) "Add mock test" else "Edit mock test") },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Test name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                DateField(label = "Date", date = date, onDate = { date = it })
                OutlinedTextField(
                    value = type,
                    onValueChange = { type = it },
                    label = { Text("Type (full mock, sectional, topic test)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                SelectField(
                    label = "Exam stage",
                    options = phaseOptions,
                    selected = phaseOptions.firstOrNull { it?.id == phaseId },
                    display = { it?.name ?: "No stage" },
                    onSelect = { phase ->
                        phaseId = phase?.id
                        if (phase != null) {
                            total = phase.totalQuestions.toString()
                            maxMarks = formatMarks(phase.maxMarks)
                            marksPerCorrect = formatMarks(phase.marksPerCorrect)
                            negative = formatMarks(phase.negativeMarking)
                            duration = phase.durationMinutes.toString()
                        }
                    },
                )
                NumberField(label = "Total questions", value = total, onValue = { total = it }, decimal = false)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField("Correct", correct, { correct = it }, decimal = false, modifier = Modifier.weight(1f))
                    NumberField("Incorrect", incorrect, { incorrect = it }, decimal = false, modifier = Modifier.weight(1f))
                }
                NumberField(label = "Unattempted", value = unattempted, onValue = { unattempted = it }, decimal = false)
                TextButton(onClick = {
                    val t = total.toIntOrNull() ?: 0
                    val c = correct.toIntOrNull() ?: 0
                    val i = incorrect.toIntOrNull() ?: 0
                    unattempted = (t - c - i).coerceAtLeast(0).toString()
                }) { Text("Auto-fill unattempted") }
                NumberField(label = "Maximum marks", value = maxMarks, onValue = { maxMarks = it })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField("Marks per correct", marksPerCorrect, { marksPerCorrect = it }, modifier = Modifier.weight(1f))
                    NumberField("Negative marking", negative, { negative = it }, modifier = Modifier.weight(1f))
                }
                NumberField(label = "Duration (minutes)", value = duration, onValue = { duration = it }, decimal = false)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField("Percentile (optional)", percentile, { percentile = it }, modifier = Modifier.weight(1f))
                    NumberField("Rank (optional)", rank, { rank = it }, decimal = false, modifier = Modifier.weight(1f))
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
                    "Net score = correct × marks per correct − incorrect × negative marking. Sections can be added in a later release without losing this score.",
                    tone = BannerTone.INFO,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val t = total.toIntOrNull() ?: 0
                val c = correct.toIntOrNull() ?: 0
                val i = incorrect.toIntOrNull() ?: 0
                val u = unattempted.toIntOrNull() ?: 0
                val max = maxMarks.toDoubleOrNull() ?: 0.0
                if (name.isBlank()) {
                    error = "Give the test a name."
                } else if (t > 0 && c + i + u != t) {
                    error = "Correct + incorrect + unattempted must equal $t."
                } else if (max <= 0) {
                    error = "Maximum marks must be above zero."
                } else {
                    onSave(
                        draft.copy(
                            name = name,
                            date = date,
                            testType = type,
                            phaseId = phaseId,
                            totalQuestions = total,
                            correct = correct,
                            incorrect = incorrect,
                            unattempted = unattempted,
                            maxMarks = maxMarks,
                            marksPerCorrect = marksPerCorrect,
                            negativeMarking = negative,
                            durationMinutes = duration,
                            percentile = percentile,
                            rank = rank,
                            notes = notes,
                        ),
                    )
                }
            }) { Text("Save test") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ErrorEntryDialog(
    draft: ErrorDraft,
    topics: List<TopicEntity>,
    onDismiss: () -> Unit,
    onSave: (ErrorDraft) -> Unit,
) {
    var date by remember(draft) { mutableStateOf(draft.date) }
    var topicId by remember(draft) { mutableStateOf(draft.topicId) }
    var missed by remember(draft) { mutableStateOf(draft.questionsMissed) }
    var cause by remember(draft) { mutableStateOf(draft.cause) }
    var action by remember(draft) { mutableStateOf(draft.action) }
    var status by remember(draft) { mutableStateOf(draft.status) }
    var retest by remember(draft) { mutableStateOf(draft.retestDate) }
    var notes by remember(draft) { mutableStateOf(draft.notes) }
    var error by remember { mutableStateOf<String?>(null) }

    val topicOptions: List<TopicEntity?> = remember(topics) { listOf<TopicEntity?>(null) + topics }
    val causes = remember(draft.cause) {
        (ERROR_CAUSES + draft.cause).distinct()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (draft.id == 0L) "Log an error" else "Edit error entry") },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                DateField(label = "Date", date = date, onDate = { date = it })
                SelectField(
                    label = "Topic",
                    options = topicOptions,
                    selected = topicOptions.firstOrNull { it?.id == topicId },
                    display = { it?.name ?: "General (no topic)" },
                    onSelect = { topicId = it?.id },
                )
                NumberField(label = "Questions missed", value = missed, onValue = { missed = it }, decimal = false)
                SelectField(
                    label = "Cause",
                    options = causes,
                    selected = cause,
                    display = { it },
                    onSelect = { cause = it },
                )
                OutlinedTextField(
                    value = action,
                    onValueChange = { action = it },
                    label = { Text("Corrective action") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                SelectField(
                    label = "Status",
                    options = ErrorStatus.entries,
                    selected = status,
                    display = { it.label },
                    onSelect = { status = it },
                )
                DateField(label = "Planned retest (optional)", date = retest, onDate = { retest = it })
                if (retest != null) {
                    TextButton(onClick = { retest = null }) { Text("Clear retest date") }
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
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if ((missed.toIntOrNull() ?: 0) < 1) {
                    error = "Questions missed must be at least 1."
                } else {
                    onSave(
                        draft.copy(
                            date = date,
                            topicId = topicId,
                            questionsMissed = missed,
                            cause = cause,
                            action = action,
                            status = status,
                            retestDate = retest,
                            notes = notes,
                        ),
                    )
                }
            }) { Text("Save error") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun ErrorLogEntity.toDraft(): ErrorDraft = ErrorDraft(
    id = id,
    date = Dates.parse(date) ?: Dates.today(),
    topicId = topicId,
    questionsMissed = questionsMissed.toString(),
    cause = causeCategory,
    action = correctiveAction,
    status = ErrorStatus.from(status),
    retestDate = Dates.parse(plannedRetestDate),
    notes = notes,
)

private fun formatMarks(value: Double): String =
    if (kotlin.math.abs(value - value.roundToInt()) < 0.005) value.roundToInt().toString()
    else String.format(java.util.Locale.US, "%.2f", value)
