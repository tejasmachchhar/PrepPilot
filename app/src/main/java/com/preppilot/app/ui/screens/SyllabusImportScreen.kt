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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.preppilot.app.domain.syllabusimport.SyllabusImportResult
import com.preppilot.app.ui.AppViewModel
import com.preppilot.app.ui.components.BannerTone
import com.preppilot.app.ui.components.InfoBanner
import com.preppilot.app.ui.components.LoadingState
import com.preppilot.app.ui.components.PrepScreen
import com.preppilot.app.ui.components.SectionCard
import com.preppilot.app.ui.components.StatTile
import com.preppilot.app.ui.viewModelFactory

@Composable
fun SyllabusImportScreen(
    appVm: AppViewModel,
    projectId: Long,
    onBack: () -> Unit,
    onOpenPlanner: () -> Unit = {},
) {
    val vm: SyllabusImportViewModel = viewModel(
        key = "syllabus-import-$projectId",
        factory = viewModelFactory { SyllabusImportViewModel(appVm.repository, projectId) },
    )
    val input by vm.input.collectAsStateWithLifecycle()
    val result by vm.result.collectAsStateWithLifecycle()
    val planResult by vm.planResult.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            vm.clearMessage()
        }
    }

    var showPasteHelp by remember { mutableStateOf(false) }

    LaunchedEffect(result) {
        // Keep the screen state-driven; no side effects are required yet.
    }

    PrepScreen(title = "Import syllabus", onBack = onBack) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    SectionCard(
                        title = "Paste AI response",
                        subtitle = "Paste the full response, including the JSON code block",
                    ) {
                        OutlinedTextField(
                            value = input,
                            onValueChange = { vm.setInput(it) },
                            label = { Text("AI response") },
                            modifier = Modifier.fillMaxWidth().height(220.dp),
                            maxLines = Int.MAX_VALUE,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { vm.parse() }, enabled = !busy, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(6.dp))
                                Text(if (busy) "Parsing…" else "Parse")
                            }
                            OutlinedButton(onClick = { vm.clear() }, enabled = !busy, modifier = Modifier.weight(1f)) {
                                Text("Clear")
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = { showPasteHelp = true }) {
                            Icon(Icons.Filled.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Parsing help")
                        }
                    }
                }

                when (val current = result) {
                    null -> item {
                        InfoBanner(
                            title = "No syllabus parsed yet",
                            text = "Paste the response from your external AI assistant and tap Parse.",
                            tone = BannerTone.INFO,
                        )
                    }

                    is SyllabusImportResult.Failure -> {
                        item {
                            SectionCard(title = "Validation errors", subtitle = "${current.errors.size} issue(s)") {
                                current.errors.forEach { error ->
                                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                        Icon(Icons.Filled.Error, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.size(8.dp))
                                        Column {
                                            Text(error.code, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                            Text(error.message, style = MaterialTheme.typography.bodySmall)
                                            Text(error.path, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    is SyllabusImportResult.Success -> {
                        val doc = current.document
                        val topicCount = doc.stages.sumOf { stage -> stage.sections.sumOf { section -> section.topics.size } }
                        val subtopicCount = doc.stages.sumOf { stage ->
                            stage.sections.sumOf { section -> section.topics.sumOf { topic -> topic.subtopics.size } }
                        }
                        item {
                            SectionCard(title = "Import summary", subtitle = doc.exam.examName) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    StatTile("Stages", doc.stages.size.toString(), modifier = Modifier.weight(1f))
                                    StatTile("Sections", doc.stages.sumOf { it.sections.size }.toString(), modifier = Modifier.weight(1f))
                                    StatTile("Topics", topicCount.toString(), modifier = Modifier.weight(1f))
                                    StatTile("Subtopics", subtopicCount.toString(), modifier = Modifier.weight(1f))
                                }
                                Spacer(Modifier.height(8.dp))
                                Text("Sources: ${doc.exam.sources.size}", style = MaterialTheme.typography.bodySmall)
                                Text("Official source available: ${doc.exam.officialSourceAvailable}", style = MaterialTheme.typography.bodySmall)
                                Text("Confidence: ${doc.exam.confidence ?: "unknown"}", style = MaterialTheme.typography.bodySmall)
                            }
                        }

                        if (doc.warnings.isNotEmpty() || current.warnings.isNotEmpty()) {
                            item {
                                SectionCard(title = "Warnings", subtitle = "Non-critical issues") {
                                    (doc.warnings + current.warnings).distinct().forEach { warning ->
                                        Text("• $warning", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }

                        if (doc.discrepancies.isNotEmpty()) {
                            item {
                                SectionCard(title = "Discrepancies", subtitle = "Source conflicts") {
                                    doc.discrepancies.forEach { discrepancy ->
                                        Text("• $discrepancy", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }

                        item {
                            SectionCard(title = "Review", subtitle = "Confirm before database import") {
                                doc.stages.forEach { stage ->
                                    Text(stage.stageName, style = MaterialTheme.typography.titleSmall)
                                    stage.sections.forEach { section ->
                                        Text("  ${section.sectionName} — ${section.topics.size} topic(s)", style = MaterialTheme.typography.bodySmall)
                                        section.topics.forEach { topic ->
                                            Text(
                                                "    • ${topic.topicName}${topic.difficulty?.let { " ($it)" } ?: ""}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(6.dp))
                                }
                                Spacer(Modifier.height(8.dp))
                                Button(
                                    onClick = { vm.commit() },
                                    enabled = !busy,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(if (busy) "Importing…" else "Commit imported syllabus")
                                }
                                Spacer(Modifier.height(8.dp))
                                planResult?.let { plan ->
                                    SectionCard(title = "Generated plan", subtitle = "Automatic weekly and daily allocation") {
                                        Text("Workload: ${com.preppilot.app.domain.Dates.formatHours(plan.feasibility.totalWorkloadHours)}", style = MaterialTheme.typography.bodySmall)
                                        Text("Capacity: ${com.preppilot.app.domain.Dates.formatHours(plan.feasibility.totalCapacityHours)}", style = MaterialTheme.typography.bodySmall)
                                        Text("Scheduled: ${com.preppilot.app.domain.Dates.formatHours(plan.feasibility.scheduledHours)}", style = MaterialTheme.typography.bodySmall)
                                        Text("Shortage: ${com.preppilot.app.domain.Dates.formatHours(plan.feasibility.shortageHours)}", style = MaterialTheme.typography.bodySmall)
                                        if (plan.feasibility.suggestions.isNotEmpty()) {
                                            Spacer(Modifier.height(6.dp))
                                            plan.feasibility.suggestions.take(3).forEach { suggestion ->
                                                Text("• $suggestion", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        OutlinedButton(onClick = onOpenPlanner, modifier = Modifier.fillMaxWidth()) {
                                            Text("Open planner to review and adjust")
                                        }
                                    }
                                    Spacer(Modifier.height(8.dp))
                                }
                                InfoBanner(
                                    title = "Import is transactional",
                                    text = "Existing sessions and progress are preserved. Topics missing from the new import are deactivated rather than deleted.",
                                    tone = BannerTone.INFO,
                                )
                            }
                        }
                    }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(12.dp))
        }
    }

    if (showPasteHelp) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showPasteHelp = false },
            title = { Text("Parsing help") },
            text = {
                Text(
                    "Paste the entire external AI response, including the fenced JSON block. " +
                        "PrepPilot will extract the JSON, validate the schema and show a review " +
                        "before any data is saved.",
                )
            },
            confirmButton = {
                TextButton(onClick = { showPasteHelp = false }) { Text("OK") }
            },
        )
    }
}
