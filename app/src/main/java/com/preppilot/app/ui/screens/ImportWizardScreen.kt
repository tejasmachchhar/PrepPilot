package com.preppilot.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.preppilot.app.domain.syllabusimport.ImportMode
import com.preppilot.app.domain.syllabusimport.ImportStep
import com.preppilot.app.ui.AppViewModel
import com.preppilot.app.ui.components.LoadingState
import com.preppilot.app.ui.components.PrepScreen
import com.preppilot.app.ui.viewModelFactory
import kotlinx.coroutines.launch

/**
 * Entry point for the offline import wizard.
 *
 * Route contract (see `PrepPilotRoot`):
 * `import/{projectId}?mode={INITIAL|FULL_UPDATE|MATERIALS_ONLY}&sessionId={id}`
 */
@Composable
fun ImportWizardScreen(
    appVm: AppViewModel,
    projectId: Long,
    modeArg: String?,
    sessionIdArg: String?,
    onBack: () -> Unit,
    onOpenPlanner: () -> Unit = {},
    onAddMaterials: () -> Unit = {},
) {
    val mode = remember(modeArg) {
        runCatching { ImportMode.valueOf(modeArg ?: ImportMode.INITIAL.name) }
            .getOrDefault(ImportMode.INITIAL)
    }
    val sessionId = remember(sessionIdArg) { sessionIdArg?.toLongOrNull() ?: -1L }
    val vm: SyllabusImportViewModel = viewModel(
        key = "import-wizard-$projectId-${mode.name}-$sessionId",
        factory = viewModelFactory {
            SyllabusImportViewModel(
                repo = appVm.repository,
                projectId = projectId,
                initialMode = mode,
                requestedSessionId = sessionId,
            )
        },
    )
    val state by vm.state.collectAsStateWithLifecycle()
    val hoursOverrides by vm.hoursOverrides.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var confirmDiscard by remember { mutableStateOf(false) }
    val hasWork = state.ready && (
        state.dirty ||
            state.step != ImportStep.FORM ||
            state.raw.isNotBlank() ||
            state.document != null
        )

    fun requestExit() {
        if (hasWork && state.step != ImportStep.DONE) {
            confirmDiscard = true
        } else if (state.step == ImportStep.DONE) {
            onBack()
        } else {
            // An untouched form still has a bootstrap draft row. Discard it so
            // reopening the same import mode does not show a resume prompt for
            // work the user never started.
            val id = state.sessionId
            if (id == null) {
                onBack()
            } else {
                scope.launch {
                    runCatching { appVm.repository.discardImportSession(id) }
                    onBack()
                }
            }
        }
    }

    BackHandler { requestExit() }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            vm.clearMessage()
        }
    }

    PrepScreen(
        title = when (state.step) {
            ImportStep.FORM -> "Import syllabus"
            ImportStep.PROMPT -> "Research prompt"
            ImportStep.PASTE -> "Paste response"
            ImportStep.REVIEW -> "Review import"
            ImportStep.DONE -> "Import summary"
        },
        onBack = { requestExit() },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (state.ready) ImportStepProgress(state.step, state.mode)
            Box(Modifier.weight(1f)) {
                when {
                    !state.ready -> LoadingState()
                    state.step == ImportStep.FORM -> ImportFormStep(
                        state = state,
                        vm = vm,
                    )
                    state.step == ImportStep.PROMPT -> ImportPromptStep(
                        state = state,
                        vm = vm,
                    )
                    state.step == ImportStep.PASTE -> ImportPasteStep(
                        state = state,
                        vm = vm,
                    )
                    state.step == ImportStep.REVIEW -> ImportReviewStep(
                        state = state,
                        vm = vm,
                        hoursOverrides = hoursOverrides,
                        onAddMaterials = onAddMaterials,
                        onClose = onBack,
                    )
                    else -> ImportCommittedStep(
                        state = state,
                        onOpenPlanner = onOpenPlanner,
                        onDone = onBack,
                        onAddMaterials = onAddMaterials,
                    )
                }
            }
        }
        SnackbarHost(snackbar, Modifier.padding(12.dp))
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard this import?") },
            text = {
                Text(
                    "The form, prompt and any pasted response will be deleted. " +
                        "Nothing has been written to your syllabus yet.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDiscard = false
                        val id = state.sessionId
                        scope.launch {
                            id?.let { appVm.repository.discardImportSession(it) }
                            onBack()
                        }
                    },
                ) { Text("Discard draft") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") }
            },
        )
    }

    state.pendingResume?.let { pending ->
        AlertDialog(
            onDismissRequest = { /* a choice is required */ },
            title = { Text("Continue the unfinished import?") },
            text = {
                Text(
                    "You started ${modeLabel(pending.mode)} but did not commit it. " +
                        "Resume to keep the form, prompt and pasted response, or start over.",
                )
            },
            confirmButton = {
                TextButton(onClick = { vm.resumePending() }) { Text("Resume") }
            },
            dismissButton = {
                TextButton(onClick = { vm.discardPendingAndStartNew() }) { Text("Start over") }
            },
        )
    }
}

@Composable
private fun ImportStepProgress(step: ImportStep, mode: ImportMode) {
    val steps = listOf(ImportStep.FORM, ImportStep.PROMPT, ImportStep.PASTE, ImportStep.REVIEW)
    val currentIndex = when {
        step == ImportStep.DONE -> steps.lastIndex
        steps.indexOf(step) < 0 -> 0
        else -> steps.indexOf(step)
    }
    val action = when {
        step == ImportStep.DONE -> "Done"
        step == ImportStep.FORM -> "Exam details"
        step == ImportStep.PROMPT -> "Copy research prompt"
        step == ImportStep.PASTE -> "Paste response"
        else -> "Review and save"
    }
    val label = if (step == ImportStep.DONE) {
        "Done"
    } else {
        "Step ${currentIndex + 1} of ${steps.size} · $action"
    }
    val spoken = if (step == ImportStep.DONE) {
        "Import summary"
    } else {
        "Step ${currentIndex + 1} of ${steps.size}, $action"
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .semantics(mergeDescendants = true) { contentDescription = spoken },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            steps.forEachIndexed { index, item ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(
                            if (index <= currentIndex) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                        ),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            Text(
                modeLabel(mode.name),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

internal fun modeLabel(mode: String): String = when (mode) {
    ImportMode.FULL_UPDATE.name -> "Update existing syllabus"
    ImportMode.MATERIALS_ONLY.name -> "Add learning materials"
    else -> "First import"
}

@Composable
internal fun WizardSectionTitle(text: String) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}
