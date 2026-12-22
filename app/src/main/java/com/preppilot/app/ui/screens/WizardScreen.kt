package com.preppilot.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.preppilot.app.data.db.AvailabilityProfileEntity
import com.preppilot.app.data.db.ExamPhaseEntity
import com.preppilot.app.data.db.MasteryTemplateEntity
import com.preppilot.app.data.db.ProjectEntity
import com.preppilot.app.data.db.StudyResourceEntity
import com.preppilot.app.data.db.SubjectEntity
import com.preppilot.app.data.db.TopicEntity
import com.preppilot.app.data.db.WeeklyAvailabilityEntity
import com.preppilot.app.data.repo.NewProjectDraft
import com.preppilot.app.domain.CapacityEngine
import com.preppilot.app.domain.Dates
import com.preppilot.app.domain.PlanResult
import com.preppilot.app.domain.PlanningEngine
import com.preppilot.app.domain.Priority
import com.preppilot.app.domain.ProjectSnapshot
import com.preppilot.app.domain.RecoveryPolicy
import com.preppilot.app.domain.RecoveryWindowMode
import com.preppilot.app.domain.ResourceType
import com.preppilot.app.ui.components.BannerTone
import com.preppilot.app.ui.components.DateField
import com.preppilot.app.ui.components.InfoBanner
import com.preppilot.app.ui.components.KeyValueRow
import com.preppilot.app.ui.components.RecoveryWindowCard
import com.preppilot.app.ui.components.SectionCard
import com.preppilot.app.ui.components.NumberField
import com.preppilot.app.ui.components.Pill
import com.preppilot.app.ui.components.SelectField
import com.preppilot.app.ui.theme.PrepAmber
import com.preppilot.app.ui.theme.PrepBlue
import com.preppilot.app.ui.theme.PrepNavy
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private val STEP_TITLES = listOf(
    "Project basics",
    "Examination stages",
    "Build your syllabus",
    "Study resources",
    "Your availability",
    "Mastery cycles",
    "Review & plan",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WizardScreen(
    vm: WizardViewModel,
    startStep: Int,
    onExit: () -> Unit,
    onFinished: () -> Unit,
) {
    val snapshot by vm.snapshot.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val planResult by vm.planResult.collectAsStateWithLifecycle()
    val projectId by vm.projectId.collectAsStateWithLifecycle()

    var step by rememberSaveable {
        mutableStateOf(if (startStep <= 0) 0 else startStep.coerceIn(1, 6))
    }

    LaunchedEffect(projectId) {
        if (projectId == null && step != 0) step = 0
    }

    if (error != null) {
        AlertDialog(
            onDismissRequest = { vm.clearError() },
            title = { Text("Please check this") },
            text = { Text(error ?: "") },
            confirmButton = { TextButton(onClick = { vm.clearError() }) { Text("OK") } },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(if (step == 0) "New preparation plan" else "Set up your plan", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Step ${step.coerceAtLeast(1)} of 6 · ${STEP_TITLES.getOrElse(step) { "" }}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    if (step > 0) {
                        IconButton(onClick = { if (step > 1) step -= 1 }) {
                            Icon(Icons.Filled.ArrowBack, contentDescription = "Previous step")
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onExit) { Icon(Icons.Filled.Close, contentDescription = "Close setup") }
                },
            )
        },
        bottomBar = {
            if (step in 1..5) {
                WizardBottomBar(
                    step = step,
                    busy = busy,
                    onSkip = {
                        vm.saveStep(step + 1)
                        step += 1
                    },
                    onContinue = {
                        vm.saveStep(step + 1)
                        step += 1
                    },
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (step > 0) {
                WizardProgress(step = step, onStep = { target ->
                    if (target < step) step = target
                })
            }
            if (busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()).imePadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                when (step) {
                    0 -> ProjectBasicsStep(
                        busy = busy,
                        onCreate = { draft ->
                            vm.createProject(draft) { step = 1 }
                        },
                    )
                    1 -> ExamStagesStep(snapshot, vm)
                    2 -> SyllabusStep(snapshot, vm)
                    3 -> ResourcesStep(snapshot, vm)
                    4 -> AvailabilityStep(snapshot, vm) {
                        vm.saveStep(5)
                        step = 5
                    }
                    5 -> MasteryStep(snapshot, vm) {
                        vm.saveStep(6)
                        step = 6
                    }
                    else -> ReviewStep(
                        snapshot = snapshot,
                        planResult = planResult,
                        busy = busy,
                        onGenerate = { vm.generatePlan { } },
                        onFinish = { vm.finish(onFinished) },
                        onExit = onExit,
                    )
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun WizardProgress(step: Int, onStep: (Int) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        (1..6).forEach { i ->
            val active = i <= step
            val title = STEP_TITLES.getOrElse(i) { "Step $i" }
            Box(
                Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clickable(enabled = i < step, role = Role.Button) { onStep(i) }
                    .semantics {
                        contentDescription = "Step $i of 6: $title"
                        if (i < step) {
                            stateDescription = "Completed. Double tap to return to this step."
                        } else if (i == step) {
                            stateDescription = "Current step"
                        } else {
                            stateDescription = "Not started"
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .background(
                            if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            RoundedCornerShape(999.dp),
                        ),
                )
            }
        }
    }
}

@Composable
private fun WizardBottomBar(step: Int, busy: Boolean, onSkip: () -> Unit, onContinue: () -> Unit) {
    Surface(tonalElevation = 3.dp, modifier = Modifier.imePadding()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onSkip, enabled = !busy) {
                Text(if (step == 3) "Skip for now" else "Skip")
            }
            Spacer(Modifier.weight(1f))
            Button(onClick = onContinue, enabled = !busy) {
                Text("Continue")
                Spacer(Modifier.width(6.dp))
                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
            }
        }
    }
}

// ---------------------------------------------------------------- step 0

@Composable
private fun ProjectBasicsStep(busy: Boolean, onCreate: (NewProjectDraft) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var examName by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var start by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var end by rememberSaveable { mutableStateOf(LocalDate.now().plusDays(120).toString()) }
    var priority by rememberSaveable { mutableStateOf(2) }
    var validation by rememberSaveable { mutableStateOf<String?>(null) }

    val startDate = runCatching { LocalDate.parse(start) }.getOrNull()
    val endDate = runCatching { LocalDate.parse(end) }.getOrNull()

    Text(
        "Give this preparation its own identity. You can create as many independent projects as you need, and every project shares your real daily study capacity.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    InfoBanner(
        "Nothing here is tied to a specific examination. Subject names, stages and cycles are all yours.",
        BannerTone.INFO,
    )

    OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        label = { Text("Project name") },
        placeholder = { Text("e.g. Bank Clerk preparation") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        supportingText = { Text("A short name you will recognise.") },
    )
    OutlinedTextField(
        value = examName,
        onValueChange = { examName = it },
        label = { Text("Examination or learning goal") },
        placeholder = { Text("e.g. Preliminary + Main examination") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = description,
        onValueChange = { description = it },
        label = { Text("Description (optional)") },
        minLines = 2,
        modifier = Modifier.fillMaxWidth(),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        DateField(
            label = "Preparation start",
            date = startDate,
            onDate = { start = Dates.format(it) },
            modifier = Modifier.weight(1f),
        )
        DateField(
            label = "Target end",
            date = endDate,
            onDate = { end = Dates.format(it) },
            modifier = Modifier.weight(1f),
        )
    }
    SelectField(
        label = "Priority",
        options = Priority.entries,
        selected = Priority.from(priority),
        display = { it.label },
        onSelect = { priority = it.value },
    )
    if (validation != null) {
        InfoBanner(validation ?: "", BannerTone.WARNING)
    }
    Button(
        onClick = {
            validation = when {
                name.isBlank() -> "Enter a project name."
                examName.isBlank() -> "Enter the examination or learning goal."
                startDate == null || endDate == null -> "Choose valid dates."
                endDate.isBefore(startDate) -> "The end date cannot be before the start date."
                endDate.isAfter(startDate.plusDays(3650)) -> "That preparation window is longer than 10 years."
                else -> null
            }
            if (validation == null) {
                onCreate(
                    NewProjectDraft(
                        name = name,
                        examName = examName,
                        description = description,
                        startDate = startDate!!,
                        endDate = endDate!!,
                        priority = priority,
                    ),
                )
            }
        },
        enabled = !busy,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text("Create project & continue")
    }
}

// ---------------------------------------------------------------- step 1

@Composable
private fun ExamStagesStep(snapshot: ProjectSnapshot?, vm: WizardViewModel) {
    var showAdd by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<ExamPhaseEntity?>(null) }

    Text(
        "Add each examination stage or milestone. One stage is enough; add more for prelims, mains, interviews or practicals with different dates and marking.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    snapshot?.phases?.forEach { phase ->
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(phase.name, style = MaterialTheme.typography.titleSmall)
                    Text(
                        Dates.pretty(Dates.parse(phase.examDate) ?: LocalDate.now()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val marks = if (phase.maxMarks > 0) " · ${phase.maxMarks.roundToInt()} marks" else ""
                    val questions = if (phase.totalQuestions > 0) " · ${phase.totalQuestions} questions" else ""
                    Text(
                        "${if (phase.durationMinutes > 0) phase.durationMinutes.toString() + " min" else "Duration not set"}$questions$marks",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { deleteTarget = phase }) {
                    Icon(Icons.Filled.Delete, contentDescription = "Delete stage", tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
    if (snapshot?.phases.isNullOrEmpty()) {
        InfoBanner(
            "No exam date yet. You can still build the plan, but countdowns and milestone warnings will be unavailable until you add one.",
            BannerTone.INFO,
        )
    }
    OutlinedButton(onClick = { showAdd = true }, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Filled.Add, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text("Add examination stage")
    }

    if (showAdd) {
        AddPhaseDialog(
            onDismiss = { showAdd = false },
            onAdd = { name, date, questions, marks, duration, mpc, negative ->
                vm.addPhase(name, date, questions, marks, duration, mpc, negative)
                showAdd = false
            },
        )
    }
    deleteTarget?.let { phase ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete ${phase.name}?") },
            text = { Text("The examination stage is removed. Study history is not affected.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.deletePhase(phase.id)
                    deleteTarget = null
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun AddPhaseDialog(
    onDismiss: () -> Unit,
    onAdd: (String, LocalDate, Int, Double, Int, Double, Double) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("Preliminary examination") }
    var date by rememberSaveable { mutableStateOf(LocalDate.now().plusMonths(3).toString()) }
    var questions by rememberSaveable { mutableStateOf("100") }
    var marks by rememberSaveable { mutableStateOf("100") }
    var duration by rememberSaveable { mutableStateOf("60") }
    var mpc by rememberSaveable { mutableStateOf("1") }
    var negative by rememberSaveable { mutableStateOf("0.25") }
    val parsedDate = runCatching { LocalDate.parse(date) }.getOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Examination stage") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()).imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(name, { name = it }, label = { Text("Stage name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                DateField("Exam date", parsedDate, { date = Dates.format(it) })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField("Questions", questions, { questions = it }, modifier = Modifier.weight(1f), decimal = false)
                    NumberField("Max marks", marks, { marks = it }, modifier = Modifier.weight(1f))
                }
                NumberField("Duration", duration, { duration = it }, suffix = "min", modifier = Modifier.weight(1f), decimal = false)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField("Marks / correct", mpc, { mpc = it }, modifier = Modifier.weight(1f))
                    NumberField("Negative", negative, { negative = it }, modifier = Modifier.weight(1f))
                }
                Text(
                    "Marking values drive mock-test calculations. Leave negative as 0 if the paper has no penalty.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (name.isNotBlank() && parsedDate != null) {
                        onAdd(
                            name.trim(), parsedDate,
                            questions.toIntOrNull() ?: 0,
                            marks.toDoubleOrNull() ?: 0.0,
                            duration.toIntOrNull() ?: 0,
                            mpc.toDoubleOrNull() ?: 1.0,
                            negative.toDoubleOrNull() ?: 0.0,
                        )
                    }
                },
                enabled = name.isNotBlank() && parsedDate != null,
            ) { Text("Add stage") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ---------------------------------------------------------------- step 2

@Composable
private fun SyllabusStep(snapshot: ProjectSnapshot?, vm: WizardViewModel) {
    var showAddSubject by remember { mutableStateOf(false) }
    var deleteSubject by remember { mutableStateOf<SubjectEntity?>(null) }
    var deleteTopic by remember { mutableStateOf<TopicEntity?>(null) }

    Text(
        "Create your own Subject → Topic → Subtopic tree. Hours are your estimate for learning, practice and revision of that topic.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    InfoBanner(
        "Tip: add several topics at once. One per line. You can optionally add | hours | priority, for example: Seating arrangement | 6 | high",
        BannerTone.INFO,
    )

    snapshot?.activeSubjects?.forEach { subject ->
        SubjectEditorCard(
            subject = subject,
            topics = snapshot.activeTopics.filter { it.subjectId == subject.id },
            phases = snapshot.phases,
            onAddTopics = { text, hours -> vm.addTopics(subject.id, text, hours) },
            onDeleteSubject = { deleteSubject = subject },
            onDeleteTopic = { deleteTopic = it },
        )
    }
    if (snapshot?.activeSubjects.isNullOrEmpty()) {
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Filled.MenuBook, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.height(6.dp))
                Text("No subjects yet", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Add the first subject. Topic lists are never tied to a particular exam.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    OutlinedButton(onClick = { showAddSubject = true }, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Filled.Add, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text("Add subject")
    }

    if (showAddSubject) {
        AddSubjectDialog(
            phases = snapshot?.phases ?: emptyList(),
            onDismiss = { showAddSubject = false },
            onAdd = { name, priority, phaseId ->
                vm.addSubject(name, priority, phaseId)
                showAddSubject = false
            },
        )
    }
    deleteSubject?.let { subject ->
        AlertDialog(
            onDismissRequest = { deleteSubject = null },
            title = { Text("Remove ${subject.name}?") },
            text = { Text("Its topics leave the active plan. Historical sessions and results are preserved.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteSubject(subject.id)
                    deleteSubject = null
                }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleteSubject = null }) { Text("Cancel") } },
        )
    }
    deleteTopic?.let { topic ->
        AlertDialog(
            onDismissRequest = { deleteTopic = null },
            title = { Text("Remove ${topic.name}?") },
            text = { Text("Logged sessions stay in your history. The topic is removed from future planning.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteTopic(topic.id)
                    deleteTopic = null
                }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleteTopic = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SubjectEditorCard(
    subject: SubjectEntity,
    topics: List<TopicEntity>,
    phases: List<ExamPhaseEntity>,
    onAddTopics: (String, Double) -> Unit,
    onDeleteSubject: () -> Unit,
    onDeleteTopic: (TopicEntity) -> Unit,
) {
    var bulk by rememberSaveable(subject.id) { mutableStateOf("") }
    var defaultHours by rememberSaveable(subject.id) { mutableStateOf("4") }

    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(subject.name, style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Pill(Priority.from(subject.priority).label)
                        val phase = phases.firstOrNull { it.id == subject.phaseId }
                        if (phase != null) Pill(phase.name, PrepBlue)
                    }
                }
                IconButton(onClick = onDeleteSubject) {
                    Icon(Icons.Filled.Delete, contentDescription = "Remove subject", tint = MaterialTheme.colorScheme.error)
                }
            }
            if (topics.isEmpty()) {
                Text(
                    "No topics yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 6.dp),
                )
            }
            topics.forEach { topic ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(topic.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${Dates.formatHours(topic.estimatedHours)} · ${Priority.from(topic.priority).label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { onDeleteTopic(topic) }) {
                        Icon(Icons.Filled.Close, contentDescription = "Remove topic", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = bulk,
                onValueChange = { bulk = it },
                label = { Text("Add topics (one per line)") },
                placeholder = { Text("Seating arrangement\nSyllogism | 5 | high") },
                minLines = 2,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(
                    label = "Default hours",
                    value = defaultHours,
                    onValue = { defaultHours = it },
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = {
                        onAddTopics(bulk, defaultHours.toDoubleOrNull() ?: 4.0)
                        bulk = ""
                    },
                    enabled = bulk.isNotBlank(),
                ) { Text("Add") }
            }
        }
    }
}

@Composable
private fun AddSubjectDialog(
    phases: List<ExamPhaseEntity>,
    onDismiss: () -> Unit,
    onAdd: (String, Int, Long?) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var priority by rememberSaveable { mutableStateOf(2) }
    var phaseId by rememberSaveable { mutableStateOf<Long?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add subject") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Subject name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                SelectField(
                    label = "Priority",
                    options = Priority.entries,
                    selected = Priority.from(priority),
                    display = { it.label },
                    onSelect = { priority = it.value },
                )
                if (phases.isNotEmpty()) {
                    SelectField(
                        label = "Linked stage (optional)",
                        options = listOf<ExamPhaseEntity?>(null) + phases,
                        selected = phases.firstOrNull { it.id == phaseId },
                        display = { it?.name ?: "No stage" },
                        onSelect = { phaseId = it?.id },
                        placeholder = "No stage",
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onAdd(name, priority, phaseId) }, enabled = name.isNotBlank()) { Text("Add subject") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ---------------------------------------------------------------- step 3

@Composable
private fun ResourcesStep(snapshot: ProjectSnapshot?, vm: WizardViewModel) {
    var showAdd by remember { mutableStateOf(false) }
    var showSubjectPlaylist by remember { mutableStateOf(false) }
    var playlistEditTarget by remember { mutableStateOf<StudyResourceEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<StudyResourceEntity?>(null) }

    Text(
        "Attach videos, playlists, books and PDFs to topics. Content progress is tracked separately from the actual minutes you study.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (snapshot?.activeTopics.isNullOrEmpty()) {
        InfoBanner("Add at least one topic before attaching resources. You can skip this step and come back later.", BannerTone.WARNING)
    }
    snapshot?.resources?.forEach { resource ->
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (ResourceType.from(resource.type).isTimeBased) Icons.Filled.PlayCircle else Icons.Filled.MenuBook,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(resource.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val topic = snapshot.topic(resource.topicId)?.name
                    Text(
                        listOfNotNull(ResourceType.from(resource.type).label, topic).joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (resource.totalUnits > 0) {
                        Text(
                            "${resource.currentUnit.roundToInt()} / ${resource.totalUnits.roundToInt()} " +
                                ResourceType.from(resource.type).progressUnit,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (resource.type == "PLAYLIST" && resource.topicId == null) {
                    IconButton(onClick = { playlistEditTarget = resource }) {
                        Icon(Icons.Filled.Edit, contentDescription = "Edit ${resource.title}", tint = MaterialTheme.colorScheme.primary)
                    }
                }
                IconButton(onClick = { deleteTarget = resource }) {
                    Icon(Icons.Filled.Delete, contentDescription = "Remove ${resource.title}", tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
    if (snapshot?.resources.isNullOrEmpty()) {
        InfoBanner("No resources yet. Resources make resume-learning and page tracking possible.", BannerTone.INFO)
    }
    OutlinedButton(
        onClick = { showAdd = true },
        enabled = !snapshot?.activeTopics.isNullOrEmpty(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(Icons.Filled.Add, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text("Add resource")
    }
    OutlinedButton(
        onClick = { showSubjectPlaylist = true },
        enabled = !(snapshot?.activeSubjects.isNullOrEmpty()),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(Icons.Filled.Add, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text("Add subject playlist with topic durations")
    }

    if (showAdd) {
        AddResourceDialog(
            snapshot = snapshot,
            onDismiss = { showAdd = false },
            onAdd = { type, title, topicId, units, url, author, estimate, done ->
                vm.addResource(type, title, topicId, units, url, author, estimate, done)
                showAdd = false
            },
        )
    }
    if (showSubjectPlaylist) {
        AddSubjectPlaylistDialog(
            snapshot = snapshot,
            onDismiss = { showSubjectPlaylist = false },
            onAdd = { subjectId, title, url, durations ->
                vm.addSubjectPlaylist(subjectId, title, url, durations) {
                    showSubjectPlaylist = false
                }
            },
        )
    }
    playlistEditTarget?.let { resource ->
        EditSubjectPlaylistDialog(
            resource = resource,
            snapshot = snapshot,
            onDismiss = { playlistEditTarget = null },
            onSave = { title, url, durations ->
                vm.updateSubjectPlaylist(resource, title, url, durations) {
                    playlistEditTarget = null
                }
            },
        )
    }
    deleteTarget?.let { resource ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Remove ${resource.title}?") },
            text = { Text("Study sessions logged with this resource stay in your history.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteResource(resource.id)
                    deleteTarget = null
                }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun AddResourceDialog(
    snapshot: ProjectSnapshot?,
    onDismiss: () -> Unit,
    onAdd: (String, String, Long?, Double, String?, String?, Double?, () -> Unit) -> Unit,
) {
    var type by rememberSaveable { mutableStateOf(ResourceType.VIDEO) }
    var title by rememberSaveable { mutableStateOf("") }
    var topicId by rememberSaveable { mutableStateOf<Long?>(null) }
    var units by rememberSaveable { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf("") }
    var author by rememberSaveable { mutableStateOf("") }
    var estimate by rememberSaveable { mutableStateOf("") }
    val topics = snapshot?.activeTopics ?: emptyList()
    val unitLabel = type.totalUnitLabel

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add study resource") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()).imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SelectField(
                    label = "Type",
                    options = ResourceType.entries,
                    selected = type,
                    display = { it.label },
                    onSelect = { type = it },
                )
                OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                SelectField(
                    label = "Topic",
                    options = topics,
                    selected = topics.firstOrNull { it.id == topicId },
                    display = { it.name },
                    onSelect = { topicId = it.id },
                    placeholder = "Choose a topic",
                )
                NumberField(unitLabel, units, { units = it })
                OutlinedTextField(url, { url = it }, label = { Text("URL or reference (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (type == ResourceType.TEXTBOOK || type == ResourceType.REFERENCE_BOOK || type == ResourceType.EBOOK) {
                    OutlinedTextField(author, { author = it }, label = { Text("Author (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                NumberField("Estimated study minutes (optional)", estimate, { estimate = it })
                if (type == ResourceType.PLAYLIST) {
                    Text(
                        "For a whole-subject playlist with per-topic durations, use 'Add subject playlist with topic durations'. You can edit it from this list later.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onAdd(
                        type.name, title, topicId,
                        units.toDoubleOrNull() ?: 0.0,
                        url.takeIf { it.isNotBlank() },
                        author.takeIf { it.isNotBlank() },
                        estimate.toDoubleOrNull(),
                    ) {}
                },
                enabled = title.isNotBlank() && topicId != null,
            ) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ---------------------------------------------------------------- step 4

@Composable
private fun AvailabilityStep(snapshot: ProjectSnapshot?, vm: WizardViewModel, onSaved: () -> Unit) {
    val profile = snapshot?.profile
    val weekly = snapshot?.weeklyAvailability ?: emptyList()
    var advanced by rememberSaveable(profile?.id) { mutableStateOf(profile?.mode == "ADVANCED") }
    val hours = remember(profile?.id, weekly) {
        mutableStateMapOf<Int, String>().apply {
            (1..7).forEach { dow ->
                put(dow, (weekly.firstOrNull { it.dayOfWeek == dow }?.regularHours ?: if (dow <= 5) 3.0 else 4.0).toString())
            }
        }
    }
    var weeklyTarget by rememberSaveable(profile?.id) { mutableStateOf((profile?.weeklyTargetHours ?: 23.0).toString()) }
    var sleep by rememberSaveable(profile?.id) { mutableStateOf((profile?.sleepHours ?: 7.0).toString()) }
    var exercise by rememberSaveable(profile?.id) { mutableStateOf((profile?.exerciseMinutes ?: 30).toString()) }
    var meals by rememberSaveable(profile?.id) { mutableStateOf((profile?.mealsChoresMinutes ?: 90).toString()) }
    var other by rememberSaveable(profile?.id) { mutableStateOf((profile?.otherCommitmentsMinutes ?: 0).toString()) }
    var commute by rememberSaveable(profile?.id) { mutableStateOf((profile?.commuteMinutes ?: 0).toString()) }
    var workStart by rememberSaveable(profile?.id) { mutableStateOf(profile?.workStartMinute?.let { formatTime(it) } ?: "09:30") }
    var workEnd by rememberSaveable(profile?.id) { mutableStateOf(profile?.workEndMinute?.let { formatTime(it) } ?: "18:00") }
    var workDays by rememberSaveable(profile?.id) {
        mutableStateOf((profile?.shiftDaysMask?.takeIf { it != 0 } ?: 0b0011111).toString())
    }
    var deductSleep by rememberSaveable(profile?.id) { mutableStateOf(profile?.deductSleep ?: true) }
    var deductRoutine by rememberSaveable(profile?.id) { mutableStateOf(profile?.deductRoutine ?: true) }
    var deductCommute by rememberSaveable(profile?.id) { mutableStateOf(profile?.deductCommute ?: true) }

    val initialPolicy = profile?.let { RecoveryPolicy.from(it) } ?: RecoveryPolicy.default
    var recoveryEnabled by rememberSaveable(profile?.id) { mutableStateOf(initialPolicy.enabled) }
    var recoveryMode by rememberSaveable(profile?.id) { mutableStateOf(initialPolicy.mode.name) }
    var recoveryPct by rememberSaveable(profile?.id) { mutableStateOf(initialPolicy.pctLabel()) }
    var recoveryDay by rememberSaveable(profile?.id) { mutableStateOf(initialPolicy.dayOfWeek) }
    val recoveryPolicy = RecoveryPolicy(
        enabled = recoveryEnabled,
        mode = RecoveryWindowMode.from(recoveryMode),
        reservePct = recoveryPct.toDouble(),
        dayOfWeek = recoveryDay,
    )

    Text(
        "Tell PrepPilot how much time you realistically have. The capacity model never borrows from sleep or fixed commitments to make a plan fit.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    InfoBanner(
        "Basic mode is enough for most people: enter the study hours available on each weekday. Shift workers can switch on the detailed 24-hour budget.",
        BannerTone.INFO,
    )

    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Detailed shift / time-budget mode", style = MaterialTheme.typography.bodyMedium)
            Text(
                "Deduct work, commute, sleep and routines before planning.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = advanced, onCheckedChange = { advanced = it })
    }

    if (advanced) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = workStart,
                onValueChange = { workStart = it },
                label = { Text("Work starts") },
                placeholder = { Text("09:30") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = workEnd,
                onValueChange = { workEnd = it },
                label = { Text("Work ends") },
                placeholder = { Text("18:00") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
        NumberField("Commute minutes (one way)", commute, { commute = it }, decimal = false)
        Text("Working days", style = MaterialTheme.typography.labelMedium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val names = listOf("M", "T", "W", "T", "F", "S", "S")
            var mask by remember(workDays) { mutableStateOf(workDays.toIntOrNull() ?: 0) }
            names.forEachIndexed { index, name ->
                val bit = 1 shl index
                val selected = mask and bit != 0
                Surface(
                    shape = CircleShape,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .size(36.dp)
                        .clickable {
                            mask = mask xor bit
                            workDays = mask.toString()
                        },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(name, color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField("Sleep hours", sleep, { sleep = it }, modifier = Modifier.weight(1f))
            NumberField("Exercise min", exercise, { exercise = it }, modifier = Modifier.weight(1f), decimal = false)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField("Meals & chores min", meals, { meals = it }, modifier = Modifier.weight(1f), decimal = false)
            NumberField("Other fixed min", other, { other = it }, modifier = Modifier.weight(1f), decimal = false)
        }
        ToggleRow("Deduct sleep from free time", deductSleep) { deductSleep = it }
        ToggleRow("Deduct routines and meals", deductRoutine) { deductRoutine = it }
        ToggleRow("Deduct commute from free time", deductCommute) { deductCommute = it }
    }

    Text("Available study hours by weekday", style = MaterialTheme.typography.titleSmall)
    (1..7).forEach { dow ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(dayName(dow), modifier = Modifier.width(38.dp), style = MaterialTheme.typography.bodyMedium)
            OutlinedTextField(
                value = hours[dow] ?: "0",
                onValueChange = { input -> hours[dow] = input.filter { it.isDigit() || it == '.' } },
                suffix = { Text("h") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
            )
        }
    }
    NumberField("Weekly target hours", weeklyTarget, { weeklyTarget = it }, suffix = "h")

    val numeric = (1..7).map { hours[it]?.toDoubleOrNull() ?: 0.0 }
    val total = numeric.sum()
    val targetValue = weeklyTarget.toDoubleOrNull() ?: total
    val previewProfile = AvailabilityProfileEntity(
        projectId = 0,
        mode = if (advanced) "ADVANCED" else "BASIC",
        weeklyTargetHours = targetValue,
        sleepHours = sleep.toDoubleOrNull() ?: 7.0,
        exerciseMinutes = exercise.toIntOrNull() ?: 0,
        mealsChoresMinutes = meals.toIntOrNull() ?: 0,
        otherCommitmentsMinutes = other.toIntOrNull() ?: 0,
        commuteMinutes = commute.toIntOrNull() ?: 0,
        deductSleep = deductSleep,
        deductRoutine = deductRoutine,
        deductCommute = deductCommute,
        workStartMinute = parseTime(workStart),
        workEndMinute = parseTime(workEnd),
        shiftDaysMask = workDays.toIntOrNull() ?: 0,
    )
    val previewRows = numeric.mapIndexed { index, value ->
        WeeklyAvailabilityEntity(profileId = 0, dayOfWeek = index + 1, regularHours = value, isOff = value <= 0)
    }
    val days = previewRows.map { row ->
        CapacityEngine.dayCapacity(previewProfile, previewRows, emptyList(), null, LocalDate.now().with(java.time.DayOfWeek.of(row.dayOfWeek)))
    }
    val usableWeekMinutes = snapshot?.settings?.let { settings ->
        PlanningEngine.usableCapacity(days, settings).values.sum()
    } ?: (total * 60).toInt()

    RecoveryWindowCard(
        policy = recoveryPolicy,
        weeklyUsableMinutes = usableWeekMinutes,
        onPolicyChange = { updated ->
            val normalised = updated.normalised()
            recoveryEnabled = normalised.enabled
            recoveryMode = normalised.mode.name
            recoveryPct = normalised.pctLabel()
            recoveryDay = normalised.dayOfWeek
        },
    )
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)) {
        Column(Modifier.padding(14.dp)) {
            Text(
                "${Dates.formatHours(total)} configured across the week · target ${Dates.formatHours(targetValue)}",
                style = MaterialTheme.typography.titleSmall,
            )
            Spacer(Modifier.height(6.dp))
            days.forEach { day ->
                Text(
                    "${day.date.dayOfWeek.name.take(3)}  free ${Dates.formatHours(day.freeHours)} · planned ${Dates.formatHours(day.regularHours)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (targetValue > total + 0.25) {
                Spacer(Modifier.height(8.dp))
                InfoBanner(
                    "Your weekly target is higher than the weekdays you configured. The planner will cap each day at realistic capacity.",
                    BannerTone.WARNING,
                )
            }
            val capped = days.count { it.cappedByRealTime }
            if (capped > 0) {
                Spacer(Modifier.height(8.dp))
                InfoBanner("$capped day(s) exceed real free time and will be reduced.", BannerTone.WARNING)
            }
        }
    }

    Button(
        onClick = {
            vm.saveAvailability(
                advanced = advanced,
                hoursByDay = (1..7).associateWith { hours[it]?.toDoubleOrNull()?.coerceIn(0.0, 24.0) ?: 0.0 },
                weeklyTarget = targetValue.coerceAtLeast(0.0),
                sleepHours = sleep.toDoubleOrNull() ?: 7.0,
                exerciseMinutes = exercise.toIntOrNull() ?: 0,
                mealsMinutes = meals.toIntOrNull() ?: 0,
                otherMinutes = other.toIntOrNull() ?: 0,
                commuteMinutes = commute.toIntOrNull() ?: 0,
                workStartMinute = parseTime(workStart),
                workEndMinute = parseTime(workEnd),
                shiftDaysMask = workDays.toIntOrNull() ?: 0,
                deductSleep = deductSleep,
                deductRoutine = deductRoutine,
                deductCommute = deductCommute,
                recovery = recoveryPolicy,
                onDone = onSaved,
            )
        },
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Save availability") }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked, onCheckedChange = onChange)
    }
}

// ---------------------------------------------------------------- step 5

@Composable
private fun MasteryStep(snapshot: ProjectSnapshot?, vm: WizardViewModel, onContinue: () -> Unit) {
    val templates = snapshot?.templates ?: emptyList()
    var showCustom by remember { mutableStateOf(false) }
    val selectedId = snapshot?.settings?.defaultMasteryTemplateId
        ?: templates.firstOrNull { it.isDefault }?.id

    Text(
        "Mastery is separate from hours. A topic is mastered only when every required cycle is marked done — hours alone never complete a cycle.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    InfoBanner(
        "The workbook's three-cycle method (learning, revision 1, revision 2) is the default. You can change the template per topic later.",
        BannerTone.INFO,
    )

    templates.forEach { template ->
        val steps = snapshot?.masterySteps?.filter { it.templateId == template.id }?.sortedBy { it.orderIndex } ?: emptyList()
        val selected = template.id == selectedId
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { vm.useTemplate(template) },
        ) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = selected, onClick = { vm.useTemplate(template) })
                Column(Modifier.weight(1f)) {
                    Text(template.name, style = MaterialTheme.typography.titleSmall)
                    Text(
                        steps.joinToString(" → ") { it.name },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (template.isBuiltIn) {
                        Text("Built-in · editable by creating your own", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    OutlinedButton(onClick = { showCustom = true }, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Filled.Add, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text("Create a custom cycle template")
    }
    Button(onClick = onContinue, modifier = Modifier.fillMaxWidth()) { Text("Use this template & continue") }

    if (showCustom) {
        CreateTemplateDialog(
            onDismiss = { showCustom = false },
            onCreate = { name, steps ->
                vm.createTemplate(name, steps) { showCustom = false }
            },
        )
    }
}

@Composable
private fun CreateTemplateDialog(onDismiss: () -> Unit, onCreate: (String, List<String>) -> Unit) {
    var name by rememberSaveable { mutableStateOf("My mastery cycle") }
    var steps by rememberSaveable { mutableStateOf("First learning\nPractice\nRevision 1\nFinal revision") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom mastery template") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Template name") }, singleLine = true)
                OutlinedTextField(
                    steps,
                    { steps = it },
                    label = { Text("Cycles (one per line, in order)") },
                    minLines = 4,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onCreate(name, steps.lines().map { it.trim() }.filter { it.isNotEmpty() }) },
                enabled = name.isNotBlank() && steps.lines().any { it.isNotBlank() },
            ) { Text("Save & use") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ---------------------------------------------------------------- step 6

@Composable
private fun ReviewStep(
    snapshot: ProjectSnapshot?,
    planResult: PlanResult?,
    busy: Boolean,
    onGenerate: () -> Unit,
    onFinish: () -> Unit,
    onExit: () -> Unit,
) {
    val activeTopics = snapshot?.activeTopics ?: emptyList()
    val workload = activeTopics.sumOf { it.estimatedHours }
    val weeklyCapacity = snapshot?.let {
        val projectEnd = Dates.parse(it.project.endDate) ?: LocalDate.now()
        val projectStart = Dates.parse(it.project.startDate) ?: LocalDate.now()
        val window = com.preppilot.app.domain.DateWindow(projectStart, projectEnd)
        val days = CapacityEngine.capacitiesForWindow(it.profile, it.weeklyAvailability, it.shifts, it.overrides, window).values.toList()
        PlanningEngine.usableCapacity(days, it.settings)
    } ?: emptyMap()

    Text("Review your setup", style = MaterialTheme.typography.titleMedium)
    SectionSummary(
        rows = listOf(
            "Project" to (snapshot?.project?.name ?: "—"),
            "Examination" to (snapshot?.project?.examName ?: "—"),
            "Stages" to (snapshot?.phases?.size ?: 0).toString(),
            "Subjects" to (snapshot?.activeSubjects?.size ?: 0).toString(),
            "Topics" to activeTopics.size.toString(),
            "Estimated workload" to Dates.formatHours(workload),
            "Resources" to (snapshot?.resources?.size ?: 0).toString(),
            "Weekly capacity" to "${Dates.formatHours(weeklyCapacity.values.sum() / 60.0)} usable",
        ),
    )

    if (planResult == null) {
        InfoBanner(
            "Generate the first plan. It spreads unfinished topics across your real capacity, keeps your buffer, and lists any shortage instead of hiding it.",
            BannerTone.INFO,
        )
    } else {
        val feasibility = planResult.feasibility
        if (feasibility.isFeasible) {
            InfoBanner(
                "Plan fits: ${Dates.formatHours(feasibility.scheduledHours)} scheduled of " +
                    "${Dates.formatHours(feasibility.totalWorkloadHours)} estimated. " +
                    "${Dates.formatHours(feasibility.totalCapacityHours - feasibility.scheduledHours)} stays free as buffer.",
                BannerTone.SUCCESS,
                title = "Plan generated",
            )
        } else {
            InfoBanner(
                "Shortage of ${Dates.formatHours(feasibility.shortageHours)}. The plan schedules what fits and keeps the rest visible — nothing is silently dropped.",
                BannerTone.WARNING,
                title = "This workload does not fully fit",
            )
        }
        planResult.warnings.forEach { InfoBanner(it, BannerTone.INFO) }
        feasibility.suggestions.forEach { suggestion ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                Box(Modifier.padding(top = 6.dp).size(5.dp).background(MaterialTheme.colorScheme.secondary, CircleShape))
                Text(suggestion, style = MaterialTheme.typography.bodySmall)
            }
        }
        SectionCard(title = "Generated weeks") {
            planResult.weeks.take(6).forEach { week ->
                KeyValueRow(
                    "Week of ${Dates.pretty(week.weekStart, "dd MMM")}",
                    Dates.formatMinutes(week.plannedMinutes),
                )
            }
            if (planResult.weeks.size > 6) {
                Text(
                    "+ ${planResult.weeks.size - 6} more week(s)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(onClick = onGenerate, enabled = !busy, modifier = Modifier.weight(1f)) {
            Text(if (planResult == null) "Generate plan" else "Regenerate")
        }
        if (planResult != null) {
            Button(onClick = onFinish, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Go to dashboard") }
        }
    }
    TextButton(onClick = onExit, modifier = Modifier.fillMaxWidth()) { Text("Continue setup later") }
}

@Composable
private fun SectionSummary(rows: List<Pair<String, String>>) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(14.dp)) {
            rows.forEach { (key, value) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text(key, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- helpers
private fun dayName(dow: Int): String = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").getOrElse(dow - 1) { "?" }

private fun parseTime(value: String): Int? {
    val parts = value.split(":")
    if (parts.size != 2) return null
    val h = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    if (h !in 0..23 || m !in 0..59) return null
    return h * 60 + m
}

private fun formatTime(minutes: Int): String = "%02d:%02d".format(minutes / 60, minutes % 60)

private fun formatDurationMinutes(minutes: Double): String {
    if (minutes <= 0) return "0"
    val wholeHours = (minutes / 60).toInt()
    val remaining = minutes - wholeHours * 60
    return when {
        wholeHours > 0 && remaining < 0.01 -> "${wholeHours}h"
        wholeHours > 0 -> "${wholeHours}h ${remaining.roundToInt()}m"
        else -> "${minutes.roundToInt()}m"
    }
}

@Composable
private fun EditSubjectPlaylistDialog(
    resource: StudyResourceEntity,
    snapshot: ProjectSnapshot?,
    onDismiss: () -> Unit,
    onSave: (String, String?, String) -> Unit,
) {
    var title by rememberSaveable(resource.id) { mutableStateOf(resource.title) }
    var url by rememberSaveable(resource.id) { mutableStateOf(resource.url.orEmpty()) }
    val initialDurations = remember(resource.id, snapshot?.videos) {
        snapshot?.videos
            ?.filter { it.resourceId == resource.id && it.topicId != null }
            ?.sortedBy { it.orderIndex }
            ?.joinToString("\n") { video ->
                val topicName = snapshot.topic(video.topicId)?.name ?: video.title
                "$topicName | ${formatDurationMinutes(video.durationMinutes)}"
            }
            .orEmpty()
    }
    var durations by rememberSaveable(resource.id) { mutableStateOf(initialDurations) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit subject playlist") },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    snapshot?.subject(resource.subjectId)?.name ?: "Subject playlist",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                OutlinedTextField(title, { title = it }, label = { Text("Playlist title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(url, { url = it }, label = { Text("Playlist URL (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    durations,
                    { durations = it },
                    label = { Text("Topic durations (one per line)") },
                    placeholder = { Text("Topic name | 1h 30m") },
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Add, remove or reorder topic lines to update videos. Existing watch progress is preserved for topics that remain. Use 90, 90m, 1.5h or 1h 30m.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(title, url, durations) },
                enabled = title.isNotBlank() && durations.isNotBlank(),
            ) { Text("Save playlist") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun AddSubjectPlaylistDialog(
    snapshot: ProjectSnapshot?,
    onDismiss: () -> Unit,
    onAdd: (Long, String, String?, String) -> Unit,
) {
    val subjects = snapshot?.activeSubjects ?: emptyList()
    val topics = snapshot?.activeTopics ?: emptyList()
    var subjectId by remember { mutableStateOf(subjects.firstOrNull()?.id) }
    var title by rememberSaveable { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf("") }
    var durations by rememberSaveable(subjectId) { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add subject playlist") },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SelectField(
                    label = "Subject",
                    options = subjects,
                    selected = subjects.firstOrNull { it.id == subjectId },
                    display = { it.name },
                    onSelect = { subjectId = it.id },
                )
                OutlinedTextField(title, { title = it }, label = { Text("Playlist title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(url, { url = it }, label = { Text("Playlist URL (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    durations,
                    { durations = it },
                    label = { Text("Topic durations (one per line: Topic | 2h 15m)") },
                    placeholder = { Text("Syllogism | 2h 15m\nInequality | 1h 30m") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Durations may be written as minutes (90) or hours/minutes (1h 30m). Unknown durations can be left blank.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val id = subjectId
                if (id == null) error = "Choose a subject first."
                else if (title.isBlank()) error = "Enter a playlist title."
                else onAdd(id, title, url, durations)
            }) { Text("Add playlist") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
