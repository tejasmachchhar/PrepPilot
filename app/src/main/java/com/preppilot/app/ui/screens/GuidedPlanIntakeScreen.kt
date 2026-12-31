package com.preppilot.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.preppilot.app.domain.aiplan.GuidedPlanDay
import com.preppilot.app.domain.aiplan.GuidedPlanDocument
import com.preppilot.app.domain.aiplan.GuidedPlanIntake
import com.preppilot.app.domain.aiplan.GuidedPlanMcqTarget
import com.preppilot.app.domain.aiplan.GuidedPlanMock
import com.preppilot.app.domain.aiplan.GuidedPlanStep
import com.preppilot.app.domain.aiplan.PreferredMethod
import com.preppilot.app.domain.aiplan.PreparationLevel
import com.preppilot.app.domain.aiplan.StudyHours
import com.preppilot.app.ui.components.BannerTone
import com.preppilot.app.ui.components.DateField
import com.preppilot.app.ui.components.InfoBanner
import com.preppilot.app.ui.components.KeyValueRow
import com.preppilot.app.ui.components.LoadingState
import com.preppilot.app.ui.components.PrepScreen
import com.preppilot.app.ui.components.SectionCard
import com.preppilot.app.ui.components.SelectField
import kotlinx.coroutines.launch

private const val PROMPT_HINT =
    "Paste this into your AI chat. Then paste the AI reply back here to review and import it."

@Composable
fun GuidedPlanIntakeScreen(
    vm: GuidedPlanIntakeViewModel,
    onBack: () -> Unit,
    onImported: (Long) -> Unit = {},
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    fun handleBack() {
        when (state.step) {
            GuidedPlanStep.FORM -> onBack()
            GuidedPlanStep.PROMPT -> vm.onEvent(GuidedPlanIntakeEvent.BackToEdit)
            GuidedPlanStep.PASTE -> vm.onEvent(GuidedPlanIntakeEvent.BackToPrompt)
            GuidedPlanStep.REVIEW -> vm.onEvent(GuidedPlanIntakeEvent.BackToPaste)
            GuidedPlanStep.COMMITTING -> Unit
            GuidedPlanStep.IMPORTED -> Unit
        }
    }

    BackHandler { handleBack() }

    LaunchedEffect(state.step, state.importedProjectId) {
        if (state.step == GuidedPlanStep.IMPORTED) {
            state.importedProjectId?.let(onImported)
        }
    }

    val title = when (state.step) {
        GuidedPlanStep.FORM -> "Create my AI study plan"
        GuidedPlanStep.PROMPT -> "Your AI study plan prompt"
        GuidedPlanStep.PASTE -> "Paste AI reply"
        GuidedPlanStep.REVIEW -> "Review guided plan"
        GuidedPlanStep.COMMITTING -> "Importing plan"
        GuidedPlanStep.IMPORTED -> "Plan imported"
    }

    PrepScreen(
        title = title,
        onBack = { handleBack() },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                !state.ready -> LoadingState()
                state.step == GuidedPlanStep.FORM -> FormContent(
                    state = state,
                    vm = vm,
                    onBack = onBack,
                )
                state.step == GuidedPlanStep.PROMPT -> PromptContent(
                    state = state,
                    onCopy = { prompt ->
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                            as ClipboardManager
                        clipboard.setPrimaryClip(
                            ClipData.newPlainText("PrepPilot guided plan prompt", prompt),
                        )
                        scope.launch {
                            snackbar.showSnackbar("Prompt copied to the clipboard.")
                        }
                    },
                    onShare = { prompt ->
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "PrepPilot study plan prompt")
                            putExtra(Intent.EXTRA_TEXT, prompt)
                        }
                        val chooser = Intent.createChooser(send, "Share prompt")
                        runCatching { context.startActivity(chooser) }.onFailure {
                            scope.launch {
                                snackbar.showSnackbar("No app available to share the prompt.")
                            }
                        }
                    },
                    onBackToEdit = { vm.onEvent(GuidedPlanIntakeEvent.BackToEdit) },
                    onOpenPaste = { vm.onEvent(GuidedPlanIntakeEvent.OpenPaste) },
                )
                state.step == GuidedPlanStep.PASTE -> PasteContent(
                    state = state,
                    vm = vm,
                )
                state.step == GuidedPlanStep.REVIEW -> ReviewContent(
                    state = state,
                    vm = vm,
                )
                state.step == GuidedPlanStep.COMMITTING -> LoadingState("Importing your guided plan…")
                else -> LoadingState("Plan imported")
            }
            SnackbarHost(
                snackbar,
                Modifier.align(Alignment.BottomCenter).padding(12.dp),
            )
        }
    }
}

@Composable
private fun FormContent(
    state: GuidedPlanIntakeUiState,
    vm: GuidedPlanIntakeViewModel,
    onBack: () -> Unit,
) {
    val intake = state.intake
    val startDate = intake.resolvedStartDate(state.today)
    LazyColumn(
        Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            InfoBanner(
                title = "Nothing is sent by PrepPilot",
                text = "Answer a few quick questions. PrepPilot builds a prompt you can copy " +
                    "or share into your own AI chat.",
                tone = BannerTone.INFO,
            )
        }

        item {
            SectionCard(title = "Exam details") {
                OutlinedTextField(
                    value = intake.examName,
                    onValueChange = {
                        vm.onEvent(GuidedPlanIntakeEvent.ExamNameChanged(it))
                    },
                    label = { Text("Exam / post name") },
                    placeholder = { Text("GSSSB Technical Assistant, Class-3") },
                    singleLine = true,
                    isError = state.examNameBlankError != null,
                    supportingText = state.examNameBlankError?.let { error ->
                        { Text(error) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Have you got an exam date announced?",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            if (intake.examDateKnown) {
                                "Yes — pick the exam date"
                            } else {
                                "No — use a fixed plan length"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = intake.examDateKnown,
                        onCheckedChange = {
                            vm.onEvent(GuidedPlanIntakeEvent.ExamDateKnownChanged(it))
                        },
                        modifier = Modifier.semantics {
                            contentDescription = "Exam date announced"
                        },
                    )
                }
                Spacer(Modifier.height(8.dp))
                if (intake.examDateKnown) {
                    DateField(
                        label = "Exam date",
                        date = intake.examDate,
                        onDate = { vm.onEvent(GuidedPlanIntakeEvent.ExamDateChanged(it)) },
                        minDate = startDate,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Plan covers ${state.totalDays} day(s), including both the start date " +
                            "and the exam date.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (state.longPlanHint) {
                        Spacer(Modifier.height(6.dp))
                        InfoBanner(
                            text = "That is more than 180 days. The prompt will still cover " +
                                "all ${state.totalDays} days; choose a later start date if you " +
                                "want a shorter plan.",
                            tone = BannerTone.WARNING,
                        )
                    }
                } else {
                    Text(
                        "Plan length (days)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GuidedPlanIntake.PLAN_LENGTH_OPTIONS.forEach { days ->
                            FilterChip(
                                selected = intake.planLengthDays == days,
                                onClick = {
                                    vm.onEvent(GuidedPlanIntakeEvent.PlanLengthChanged(days))
                                },
                                label = { Text("$days days") },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                DateField(
                    label = "Plan start date",
                    date = intake.startDate,
                    onDate = { vm.onEvent(GuidedPlanIntakeEvent.StartDateChanged(it)) },
                    minDate = state.today,
                )
            }
        }

        item {
            SectionCard(
                title = "Study preferences",
                subtitle = "Sensible defaults are already selected.",
            ) {
                SelectField(
                    label = "Study time per day",
                    options = StudyHours.entries,
                    selected = intake.studyHours,
                    display = { it.label },
                    onSelect = {
                        vm.onEvent(GuidedPlanIntakeEvent.StudyHoursChanged(it))
                    },
                )
                Spacer(Modifier.height(10.dp))
                SelectField(
                    label = "Current preparation level",
                    options = PreparationLevel.entries,
                    selected = intake.preparationLevel,
                    display = { it.label },
                    onSelect = {
                        vm.onEvent(GuidedPlanIntakeEvent.PreparationLevelChanged(it))
                    },
                )
                Spacer(Modifier.height(10.dp))
                SelectField(
                    label = "Preferred method",
                    options = PreferredMethod.entries,
                    selected = intake.preferredMethod,
                    display = { it.label },
                    onSelect = {
                        vm.onEvent(GuidedPlanIntakeEvent.PreferredMethodChanged(it))
                    },
                )
            }
        }

        item {
            SectionCard(
                title = "Optional details",
                subtitle = "Leave blank if you do not have them.",
            ) {
                OutlinedTextField(
                    value = intake.conductingBody,
                    onValueChange = {
                        vm.onEvent(GuidedPlanIntakeEvent.ConductingBodyChanged(it))
                    },
                    label = { Text("Conducting body / authority (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = intake.candidateBackground,
                    onValueChange = {
                        vm.onEvent(GuidedPlanIntakeEvent.CandidateBackgroundChanged(it))
                    },
                    label = { Text("Candidate background (optional)") },
                    placeholder = { Text("CSE graduate, MERN stack projects") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = intake.sourceText,
                    onValueChange = {
                        vm.onEvent(GuidedPlanIntakeEvent.SourceTextChanged(it))
                    },
                    label = { Text("Notification / syllabus source text (optional)") },
                    minLines = 5,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 150.dp, max = 260.dp),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = intake.sourceLink,
                    onValueChange = {
                        vm.onEvent(GuidedPlanIntakeEvent.SourceLinkChanged(it))
                    },
                    label = { Text("Notification / syllabus link (optional)") },
                    placeholder = { Text("https://...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "If both are blank, the prompt tells the AI to rely on official public " +
                        "sources and clearly flag unverified figures.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (state.errors.isNotEmpty()) {
            item {
                InfoBanner(
                    title = "Check these details",
                    text = state.errors.joinToString("\n"),
                    tone = BannerTone.WARNING,
                )
            }
        }

        item {
            Button(
                onClick = { vm.onEvent(GuidedPlanIntakeEvent.GeneratePrompt) },
                enabled = intake.examName.isNotBlank(),
                modifier = Modifier.fillMaxWidth().imePadding(),
            ) {
                Text("Generate prompt")
            }
        }
        item {
            OutlinedButton(
                onClick = onBack,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Back")
            }
        }
    }
}

@Composable
private fun PromptContent(
    state: GuidedPlanIntakeUiState,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
    onBackToEdit: () -> Unit,
    onOpenPaste: () -> Unit,
) {
    val prompt = state.prompt
    val templateId = state.promptTemplateId ?: "guided-plan-v1"
    val templateVersion = state.promptTemplateVersion ?: 1
    LazyColumn(
        Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            InfoBanner(
                title = "Nothing is sent by PrepPilot",
                text = PROMPT_HINT,
                tone = BannerTone.INFO,
            )
        }
        item {
            SectionCard(
                title = "Prompt for your AI chat",
                subtitle = "Template $templateId v$templateVersion · ${state.totalDays} days",
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    SelectionContainer {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 260.dp, max = 460.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp),
                        ) {
                            Text(
                                text = prompt,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                ),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onCopy(prompt) },
                        enabled = prompt.isNotBlank(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            Icons.Filled.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.height(18.dp),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text("Copy prompt")
                    }
                    OutlinedButton(
                        onClick = { onShare(prompt) },
                        enabled = prompt.isNotBlank(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            Icons.Filled.Share,
                            contentDescription = null,
                            modifier = Modifier.height(18.dp),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text("Share")
                    }
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onOpenPaste,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Paste AI reply")
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "The prompt is only text. PrepPilot never contacts a server; you paste the " +
                        "AI reply yourself on the next screen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            OutlinedButton(
                onClick = onBackToEdit,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Back to edit")
            }
        }
    }
}

@Composable
private fun PasteContent(
    state: GuidedPlanIntakeUiState,
    vm: GuidedPlanIntakeViewModel,
) {
    LazyColumn(
        Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            InfoBanner(
                title = "Paste the AI reply",
                text = "Include the complete reply. PrepPilot first looks for the " +
                    "preppilot_plan appendix, then a JSON block, then a day-wise Markdown table.",
                tone = BannerTone.INFO,
            )
        }
        item {
            SectionCard(
                title = "AI reply",
                subtitle = "Up to ${GuidedPlanIntakeViewModel.MAX_PASTED_REPLY_CHARS} characters",
            ) {
                OutlinedTextField(
                    value = state.pastedReply,
                    onValueChange = {
                        vm.onEvent(GuidedPlanIntakeEvent.ReplyChanged(it))
                    },
                    label = { Text("Paste the AI reply here") },
                    minLines = 10,
                    maxLines = 20,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 240.dp, max = 420.dp),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "${state.pastedReply.length} / ${GuidedPlanIntakeViewModel.MAX_PASTED_REPLY_CHARS} characters",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (state.parseErrors.isNotEmpty()) {
            item {
                InfoBanner(
                    title = "Could not read this reply",
                    text = state.parseErrors.joinToString("\n"),
                    tone = BannerTone.WARNING,
                )
            }
        }
        if (state.parseWarnings.isNotEmpty() && state.parseErrors.isEmpty()) {
            item {
                InfoBanner(
                    title = "Warnings",
                    text = state.parseWarnings.joinToString("\n"),
                    tone = BannerTone.WARNING,
                )
            }
        }
        item {
            Button(
                onClick = { vm.onEvent(GuidedPlanIntakeEvent.ParseReply) },
                enabled = state.pastedReply.isNotBlank() && !state.parsing,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (state.parsing) {
                    CircularProgressIndicator(
                        modifier = Modifier.height(18.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text("Reading reply…")
                } else {
                    Text("Parse reply")
                }
            }
        }
        item {
            OutlinedButton(
                onClick = { vm.onEvent(GuidedPlanIntakeEvent.BackToPrompt) },
                enabled = !state.parsing,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Back")
            }
        }
    }
}

@Composable
private fun ReviewContent(
    state: GuidedPlanIntakeUiState,
    vm: GuidedPlanIntakeViewModel,
) {
    val doc = state.reviewDocument ?: return
    LazyColumn(
        Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (state.reviewErrors.isNotEmpty()) {
            item {
                InfoBanner(
                    title = "Fix these errors before importing",
                    text = state.reviewErrors.joinToString("\n"),
                    tone = BannerTone.WARNING,
                )
            }
        }
        if (state.reviewWarnings.isNotEmpty()) {
            item {
                InfoBanner(
                    title = "Warnings",
                    text = state.reviewWarnings.joinToString("\n"),
                    tone = BannerTone.WARNING,
                )
            }
        }
        state.commitError?.let { error ->
            item {
                InfoBanner(
                    title = "Import failed",
                    text = error,
                    tone = BannerTone.WARNING,
                )
            }
        }
        item { ReviewHeaderCard(doc = doc, vm = vm) }
        item { PatternSummaryCard(doc = doc) }
        item { TopicSummaryCard(doc = doc) }
        item { RoutineSummaryCard(doc = doc) }
        item { ChecklistResourcesCard(doc = doc) }

        item {
            SectionCard(
                title = "Day-wise plan",
                subtitle = "${doc.days.size} day(s) · edit topics, dates and MCQ targets",
            ) {
                Text(
                    "Changes are saved in the draft until you import or discard.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        doc.days.forEachIndexed { index, day ->
            item(key = "review-day-$index") {
                DayEditor(
                    index = index,
                    day = day,
                    onChange = { updated ->
                        vm.onEvent(GuidedPlanIntakeEvent.ReviewDayUpdated(index, updated))
                    },
                )
            }
        }

        item {
            SectionCard(
                title = "Mock tests",
                subtitle = if (doc.mocks.isEmpty()) "No mock tests" else "${doc.mocks.size} mock(s)",
            ) {
                if (doc.mocks.isEmpty()) {
                    Text(
                        "Add a mock test if the plan includes one.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(
                    onClick = { vm.onEvent(GuidedPlanIntakeEvent.AddReviewMock) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Add mock")
                }
            }
        }
        doc.mocks.forEachIndexed { index, mock ->
            item(key = "review-mock-$index") {
                MockEditor(
                    mock = mock,
                    onChange = { updated ->
                        vm.onEvent(GuidedPlanIntakeEvent.ReviewMockUpdated(index, updated))
                    },
                    onRemove = {
                        vm.onEvent(GuidedPlanIntakeEvent.RemoveReviewMock(index))
                    },
                )
            }
        }

        item {
            Button(
                onClick = { vm.onEvent(GuidedPlanIntakeEvent.ImportGuidedPlan) },
                enabled = state.reviewErrors.isEmpty() && !state.committing,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Import plan")
            }
        }
        item {
            OutlinedButton(
                onClick = { vm.onEvent(GuidedPlanIntakeEvent.BackToPaste) },
                enabled = !state.committing,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Back")
            }
        }
        item {
            TextButton(
                onClick = { vm.onEvent(GuidedPlanIntakeEvent.DiscardReview) },
                enabled = !state.committing,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Discard", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun ReviewHeaderCard(
    doc: GuidedPlanDocument,
    vm: GuidedPlanIntakeViewModel,
) {
    SectionCard(
        title = "Plan header",
        subtitle = "Edits apply to the imported project.",
    ) {
        OutlinedTextField(
            value = doc.exam.name,
            onValueChange = {
                vm.onEvent(GuidedPlanIntakeEvent.ReviewExamNameChanged(it))
            },
            label = { Text("Exam name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = doc.exam.post.orEmpty(),
            onValueChange = {
                vm.onEvent(GuidedPlanIntakeEvent.ReviewExamPostChanged(it))
            },
            label = { Text("Post / target post") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = doc.exam.conductingBody.orEmpty(),
            onValueChange = {
                vm.onEvent(GuidedPlanIntakeEvent.ReviewExamAuthorityChanged(it))
            },
            label = { Text("Conducting body / authority") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = doc.plan.startDate,
            onValueChange = {
                vm.onEvent(GuidedPlanIntakeEvent.ReviewPlanStartDateChanged(it))
            },
            label = { Text("Plan start date (YYYY-MM-DD)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = doc.plan.examDate.orEmpty(),
            onValueChange = {
                vm.onEvent(GuidedPlanIntakeEvent.ReviewPlanExamDateChanged(it))
            },
            label = { Text("Exam date (YYYY-MM-DD, optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        KeyValueRow("Total days", doc.plan.totalDays.toString())
        KeyValueRow("Daily study hours", doc.plan.dailyStudyHours ?: "Not specified")
        KeyValueRow("Level", doc.plan.level ?: "Not specified")
        KeyValueRow("Method", doc.plan.method ?: "Not specified")
    }
}

@Composable
private fun PatternSummaryCard(doc: GuidedPlanDocument) {
    val pattern = doc.pattern
    SectionCard(
        title = "Exam pattern",
        subtitle = "Read-only summary from the AI plan",
    ) {
        KeyValueRow("Total questions", pattern.totalQuestions?.toString() ?: "Unknown")
        KeyValueRow("Total marks", pattern.totalMarks?.let(::formatNumber) ?: "Unknown")
        KeyValueRow("Duration (minutes)", pattern.durationMinutes?.toString() ?: "Unknown")
        KeyValueRow(
            "Negative marking",
            pattern.negativeMarking?.let { formatNumber(kotlin.math.abs(it)) } ?: "Unknown",
        )
        if (pattern.parts.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            pattern.parts.forEachIndexed { index, part ->
                val name = part.name.ifBlank { part.id.ifBlank { "Part ${index + 1}" } }
                Text(
                    "• $name — ${part.questions ?: "?"} questions, " +
                        "${part.marks?.let(::formatNumber) ?: "?"} marks",
                    style = MaterialTheme.typography.bodySmall,
                )
                val extra = buildList {
                    part.qualifyingPercent?.let { add("qualifying ${formatNumber(it)}%") }
                    part.qualifyingMarks?.let { add("qualifying ${formatNumber(it)} marks") }
                    part.targetMinMarks?.let { add("target min ${formatNumber(it)}") }
                    part.targetMaxMarks?.let { add("target max ${formatNumber(it)}") }
                }
                if (extra.isNotEmpty()) {
                    Text(
                        "   ${extra.joinToString(" · ")}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun TopicSummaryCard(doc: GuidedPlanDocument) {
    SectionCard(
        title = "Syllabus topics",
        subtitle = if (doc.topics.isEmpty()) "No topics were provided" else "${doc.topics.size} topic(s)",
    ) {
        if (doc.topics.isEmpty()) {
            Text(
                "No syllabus topics were extracted. You can still import the plan; " +
                    "add topics manually later.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            doc.topics.forEach { topic ->
                val group = listOfNotNull(
                    topic.part.takeIf { it.isNotBlank() }?.let { "Part ${it.uppercase()}" },
                    topic.section.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
                Text(
                    buildString {
                        append("• ${topic.name}")
                        if (group.isNotEmpty()) append(" ($group)")
                        topic.mcqTarget?.let { append(" · $it MCQs") }
                        topic.estimatedHours?.let { append(" · ${formatNumber(it)} h") }
                        topic.priority?.let { append(" · priority $it") }
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun RoutineSummaryCard(doc: GuidedPlanDocument) {
    SectionCard(
        title = "Time split & routine",
        subtitle = "Read-only summary from the AI plan",
    ) {
        if (doc.timeSplit.isEmpty() && doc.dailyRoutine.isEmpty() && doc.revisionCycle.isEmpty()) {
            Text(
                "No time split, daily routine or revision cycle was provided.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            if (doc.timeSplit.isNotEmpty()) {
                Text("Time split", style = MaterialTheme.typography.labelLarge)
                doc.timeSplit.forEach { item ->
                    Text(
                        "• ${item.area.ifBlank { "Area" }} — ${item.percent?.let { formatNumber(it) + "%" } ?: "?"}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
            if (doc.dailyRoutine.isNotEmpty()) {
                Text("Daily routine", style = MaterialTheme.typography.labelLarge)
                doc.dailyRoutine.forEach { item ->
                    Text(
                        "• ${item.activity.ifBlank { "Activity" }} — ${item.minutes?.let { "$it min" } ?: "?"}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
            if (doc.revisionCycle.isNotEmpty()) {
                Text("Revision cycle", style = MaterialTheme.typography.labelLarge)
                doc.revisionCycle.forEach { item ->
                    val offset = item.dayOffset?.let { "Day $it · " }.orEmpty()
                    Text(
                        "• $offset${item.label.ifBlank { "Revision" }} — ${item.action}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun ChecklistResourcesCard(doc: GuidedPlanDocument) {
    SectionCard(
        title = "Checklist & resources",
        subtitle = "Read-only summary from the AI plan",
    ) {
        if (doc.checklist.isEmpty() && doc.resources.isEmpty()) {
            Text(
                "No checklist or resources were provided.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            if (doc.checklist.isNotEmpty()) {
                Text("Checklist", style = MaterialTheme.typography.labelLarge)
                doc.checklist.forEach { item ->
                    Text("• $item", style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(8.dp))
            }
            if (doc.resources.isNotEmpty()) {
                Text("Resources", style = MaterialTheme.typography.labelLarge)
                doc.resources.forEach { resource ->
                    val detail = listOfNotNull(
                        resource.type?.takeIf { it.isNotBlank() },
                        resource.topicId?.takeIf { it.isNotBlank() }?.let { "topic $it" },
                    ).joinToString(" · ")
                    Text(
                        "• ${resource.title.ifBlank { "Resource" }}" +
                            if (detail.isNotEmpty()) " ($detail)" else "",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun DayEditor(
    index: Int,
    day: GuidedPlanDay,
    onChange: (GuidedPlanDay) -> Unit,
) {
    SectionCard(
        title = "Day ${day.day.takeIf { it > 0 } ?: (index + 1)}",
        subtitle = listOfNotNull(
            day.date?.takeIf { it.isNotBlank() },
            day.phase?.takeIf { it.isNotBlank() },
            day.kind.takeIf { it.isNotBlank() },
            day.mockNumber?.let { "Mock $it" },
        ).joinToString(" · ").ifBlank { "No date" },
    ) {
        OutlinedTextField(
            value = day.technicalTopic,
            onValueChange = { onChange(day.copy(technicalTopic = it)) },
            label = { Text("Technical topic") },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = day.partATopic,
            onValueChange = { onChange(day.copy(partATopic = it)) },
            label = { Text("Part A / general topic") },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = day.date.orEmpty(),
            onValueChange = { onChange(day.copy(date = it.trim().takeIf { v -> v.isNotEmpty() })) },
            label = { Text("Date (YYYY-MM-DD)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val target = day.mcqTarget ?: GuidedPlanMcqTarget()
            OutlinedTextField(
                value = target.technical?.toString().orEmpty(),
                onValueChange = { value ->
                    val updated = target.copy(technical = value.filter { it.isDigit() }.toIntOrNull())
                    onChange(day.copy(mcqTarget = updated.takeUnless { it.isEmpty }))
                },
                label = { Text("Technical MCQs") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = target.partA?.toString().orEmpty(),
                onValueChange = { value ->
                    val updated = target.copy(partA = value.filter { it.isDigit() }.toIntOrNull())
                    onChange(day.copy(mcqTarget = updated.takeUnless { it.isEmpty }))
                },
                label = { Text("Part A MCQs") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun MockEditor(
    mock: GuidedPlanMock,
    onChange: (GuidedPlanMock) -> Unit,
    onRemove: () -> Unit,
) {
    SectionCard(
        title = "Mock ${mock.number}",
        subtitle = mock.date?.takeIf { it.isNotBlank() } ?: "No date",
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = mock.number.takeIf { it > 0 }?.toString().orEmpty(),
                onValueChange = { value ->
                    onChange(mock.copy(number = value.filter { it.isDigit() }.toIntOrNull() ?: 0))
                },
                label = { Text("Number") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = mock.day?.toString().orEmpty(),
                onValueChange = { value ->
                    onChange(mock.copy(day = value.filter { it.isDigit() }.toIntOrNull()))
                },
                label = { Text("Day") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = mock.date.orEmpty(),
            onValueChange = { onChange(mock.copy(date = it.trim().takeIf { v -> v.isNotEmpty() })) },
            label = { Text("Date (YYYY-MM-DD)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = mock.purpose,
            onValueChange = { onChange(mock.copy(purpose = it)) },
            label = { Text("Purpose") },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = mock.partAMarks?.let(::formatNumber).orEmpty(),
                onValueChange = { value ->
                    onChange(mock.copy(partAMarks = value.toDoubleOrNull()))
                },
                label = { Text("Part A marks") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = mock.partBMarks?.let(::formatNumber).orEmpty(),
                onValueChange = { value ->
                    onChange(mock.copy(partBMarks = value.toDoubleOrNull()))
                },
                label = { Text("Part B marks") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onRemove) {
            Text("Remove mock", color = MaterialTheme.colorScheme.error)
        }
    }
}

private fun formatNumber(value: Double): String =
    if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()
