package com.preppilot.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.preppilot.app.domain.ProjectSnapshot
import com.preppilot.app.domain.WorkloadEstimator
import com.preppilot.app.domain.syllabusimport.ImportMode
import com.preppilot.app.domain.syllabusimport.ImportPreview
import com.preppilot.app.domain.syllabusimport.MaterialCoverage
import com.preppilot.app.domain.syllabusimport.SyllabusImportDocument
import com.preppilot.app.domain.syllabusimport.SyllabusImportEditor
import com.preppilot.app.domain.syllabusimport.SyllabusImportIssue
import com.preppilot.app.domain.syllabusimport.SyllabusImportSerializer
import com.preppilot.app.domain.syllabusimport.SyllabusPlaylistItem
import com.preppilot.app.domain.syllabusimport.SyllabusResource
import com.preppilot.app.domain.syllabusimport.SyllabusSection
import com.preppilot.app.domain.syllabusimport.SyllabusSource
import com.preppilot.app.domain.syllabusimport.SyllabusStage
import com.preppilot.app.domain.syllabusimport.SyllabusSubtopic
import com.preppilot.app.domain.syllabusimport.SyllabusTopic
import com.preppilot.app.ui.components.BannerTone
import com.preppilot.app.ui.components.ConfirmDialog
import com.preppilot.app.ui.components.InfoBanner
import com.preppilot.app.ui.components.SectionCard
import com.preppilot.app.ui.components.StatTile

/**
 * P5 review: the authoritative pre-save model.
 *
 * Every editor writes back into the draft through the ViewModel, so the values
 * shown here are exactly what the commit engine will read. Sections are flat
 * LazyColumn rows with stable keys so expansion survives and "Go to" can scroll
 * to a validation issue.
 */
@Composable
internal fun ImportReviewStep(
    state: ImportWizardUiState,
    vm: SyllabusImportViewModel,
    hoursOverrides: Map<String, Double>,
    onAddMaterials: () -> Unit,
    onClose: () -> Unit,
) {
    val document = state.document ?: return
    val snapshot by vm.snapshot.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val listState = rememberLazyListState()

    var expandedKeys by rememberSaveable(state.sessionId) {
        mutableStateOf(
            buildList {
                if (state.mode == com.preppilot.app.domain.syllabusimport.ImportMode.MATERIALS_ONLY) {
                    add("materials")
                } else {
                    add("exam")
                    document.stages.firstOrNull()?.let { add("stage:${it.stageId}") }
                }
            },
        )
    }
    var editor by remember { mutableStateOf<ReviewEditorTarget?>(null) }
    var pendingDelete by remember { mutableStateOf<ReviewDelete?>(null) }
    var pendingFocus by remember { mutableStateOf<String?>(null) }

    val expanded = expandedKeys.toSet()
    val rows = remember(
        document,
        expanded,
        state.issues.isNotEmpty(),
        state.conflicts.isNotEmpty(),
        state.coverage.missing.size,
        state.mode,
    ) {
        buildReviewRows(
            document = document,
            expanded = expanded,
            hasIssues = state.issues.isNotEmpty(),
            hasConflicts = state.conflicts.isNotEmpty(),
            hasCoverageGap = state.coverage.missing.isNotEmpty(),
            materialsOnly = state.mode == com.preppilot.app.domain.syllabusimport.ImportMode.MATERIALS_ONLY,
        )
    }

    LaunchedEffect(pendingFocus, rows) {
        val key = pendingFocus ?: return@LaunchedEffect
        val index = rows.indexOfFirst { it.key == key }
        if (index >= 0) {
            listState.animateScrollToItem(index)
        }
        pendingFocus = null
    }

    fun toggle(key: String) {
        expandedKeys = if (key in expandedKeys) {
            expandedKeys - key
        } else {
            expandedKeys + key
        }
    }

    fun goToIssue(issue: SyllabusImportIssue) {
        val keys = issueKeys(document, issue.path)
        if (keys.isEmpty()) {
            pendingFocus = "issues"
            return
        }
        expandedKeys = (expandedKeys + keys).distinct()
        pendingFocus = keys.last()
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        state.preview?.let { preview ->
            ImportPreviewCard(
                preview = preview,
                mode = state.mode,
                onAddMaterials = onAddMaterials,
                onClose = onClose,
            )
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
        items(rows, key = { it.key }) { row ->
            when (row) {
                ReviewRow.Header -> ReviewHeader(
                    state = state,
                    document = document,
                    onCopyJson = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                            as ClipboardManager
                        clipboard.setPrimaryClip(
                            ClipData.newPlainText(
                                "PrepPilot syllabus",
                                SyllabusImportSerializer.toJson(document),
                            ),
                        )
                        vm.notify("Corrected JSON copied to the clipboard.")
                    },
                )

                ReviewRow.Issues -> ReviewIssuesCard(
                    issues = state.issues,
                    onGoTo = ::goToIssue,
                )

                ReviewRow.Coverage -> ImportCoverageCard(
                    missing = state.coverage.missing,
                    onAdd = { item -> vm.addCoverageMaterials(listOf(item)) },
                    onAddAll = { vm.addCoverageMaterials() },
                )

                ReviewRow.NewTopicsOption -> NewTopicsOptionCard(
                    checked = state.includeNewTopics,
                    topicCount = document.stages.sumOf { stage ->
                        stage.sections.sumOf { section -> section.topics.size }
                    },
                    onChange = vm::setIncludeNewTopics,
                )

                ReviewRow.Conflicts -> ImportConflictPanel(
                    conflicts = state.conflicts,
                    decisions = state.decisions,
                    expanded = "conflicts" in expanded,
                    onToggleExpanded = { toggle("conflicts") },
                    onDecision = vm::setDecision,
                    onKeepAll = {
                        vm.setAllDecisions(
                            com.preppilot.app.domain.syllabusimport.ConflictChoice.KEEP_CURRENT,
                        )
                    },
                    onUseAllIncoming = {
                        vm.setAllDecisions(
                            com.preppilot.app.domain.syllabusimport.ConflictChoice.USE_INCOMING,
                        )
                    },
                    onResetDefaults = vm::clearDecisions,
                )

                is ReviewRow.ExamHeader -> EntityRow(
                    title = "Exam & sources",
                    subtitle = listOfNotNull(
                        document.exam.examName.ifBlank { "Unnamed exam" },
                        document.exam.conductingBody,
                        document.exam.examYear,
                        "${document.exam.sources.size} source(s)",
                    ).joinToString(" • "),
                    expandable = true,
                    expanded = "exam" in expanded,
                    onToggle = { toggle("exam") },
                    onEdit = { editor = ReviewEditorTarget.Exam },
                    onReset = if (state.original != null) {
                        { vm.resetToImported("exam") }
                    } else {
                        null
                    },
                )

                is ReviewRow.SourceRow -> EntityRow(
                    title = row.source.title.ifBlank { "Untitled source" },
                    subtitle = listOfNotNull(
                        row.source.sourceType,
                        row.source.publisher,
                        row.source.url,
                    ).joinToString(" • "),
                    depth = 1,
                    onEdit = { editor = ReviewEditorTarget.Source(row.source) },
                    onDelete = {
                        pendingDelete = ReviewDelete(
                            title = "Delete source?",
                            message = "Removes \"${row.source.title}\" from this import draft. " +
                                "Nothing is saved until you commit.",
                        ) { doc ->
                            SyllabusImportEditor.removeSource(doc, row.source.sourceId)
                        }
                    },
                    onMoveUp = {
                        vm.editDocument(structural = true) { doc ->
                            SyllabusImportEditor.moveSource(doc, row.source.sourceId, -1)
                        }
                    },
                    onMoveDown = {
                        vm.editDocument(structural = true) { doc ->
                            SyllabusImportEditor.moveSource(doc, row.source.sourceId, 1)
                        }
                    },
                    canMoveUp = row.index > 0,
                    canMoveDown = row.index < row.count - 1,
                )

                is ReviewRow.AddSource -> AddRow("Add source") {
                    editor = ReviewEditorTarget.Source(null)
                }

                ReviewRow.StagesHeader -> GroupHeader(
                    title = "Stages & syllabus",
                    subtitle = "${document.stages.size} stage(s), " +
                        "${document.stages.sumOf { it.sections.size }} section(s), " +
                        "${document.stages.sumOf { stage -> stage.sections.sumOf { it.topics.size } }} topic(s)",
                )

                is ReviewRow.StageRow -> EntityRow(
                    title = row.stage.stageName.ifBlank { "Untitled stage" },
                    subtitle = listOfNotNull(
                        row.stage.examDate?.let { "Exam $it" },
                        "${row.stage.sections.size} section(s)",
                    ).joinToString(" • "),
                    expandable = true,
                    expanded = row.key in expanded,
                    onToggle = { toggle(row.key) },
                    onEdit = { editor = ReviewEditorTarget.Stage(row.stage) },
                    onDelete = {
                        pendingDelete = ReviewDelete(
                            title = "Delete stage?",
                            message = "Deletes \"${row.stage.stageName}\" and its sections and topics " +
                                "from this draft only. Materials lose this stage as their parent.",
                        ) { doc ->
                            SyllabusImportEditor.removeStage(doc, row.stage.stageId)
                        }
                    },
                    onReset = if (state.original != null) {
                        { vm.resetToImported(row.key) }
                    } else {
                        null
                    },
                    onMoveUp = {
                        vm.editDocument(structural = true) { doc ->
                            SyllabusImportEditor.moveStage(doc, row.stage.stageId, -1)
                        }
                    },
                    onMoveDown = {
                        vm.editDocument(structural = true) { doc ->
                            SyllabusImportEditor.moveStage(doc, row.stage.stageId, 1)
                        }
                    },
                    canMoveUp = row.index > 0,
                    canMoveDown = row.index < row.count - 1,
                )

                is ReviewRow.SectionRow -> EntityRow(
                    title = row.section.sectionName.ifBlank { "Untitled subject" },
                    subtitle = listOfNotNull(
                        row.section.priority?.let { "Priority $it" },
                        "${row.section.topics.size} topic(s)",
                        row.section.included.takeIf { it == false }?.let { "Excluded" },
                    ).joinToString(" • "),
                    depth = 1,
                    expandable = true,
                    expanded = row.key in expanded,
                    onToggle = { toggle(row.key) },
                    onEdit = { editor = ReviewEditorTarget.Section(row.stage.stageId, row.section) },
                    onDelete = {
                        pendingDelete = ReviewDelete(
                            title = "Delete subject?",
                            message = "Deletes \"${row.section.sectionName}\" with its topics from this " +
                                "draft. Materials lose this subject as their parent.",
                        ) { doc ->
                            SyllabusImportEditor.removeSection(doc, row.section.sectionId)
                        }
                    },
                    onReset = if (state.original != null) {
                        { vm.resetToImported(row.key) }
                    } else {
                        null
                    },
                    onMoveUp = {
                        vm.editDocument(structural = true) { doc ->
                            SyllabusImportEditor.moveSection(
                                doc, row.stage.stageId, row.section.sectionId, -1,
                            )
                        }
                    },
                    onMoveDown = {
                        vm.editDocument(structural = true) { doc ->
                            SyllabusImportEditor.moveSection(
                                doc, row.stage.stageId, row.section.sectionId, 1,
                            )
                        }
                    },
                    canMoveUp = row.index > 0,
                    canMoveDown = row.index < row.count - 1,
                )

                is ReviewRow.TopicRow -> {
                    val existing = snapshot?.topics
                        ?.firstOrNull { it.importedKey == row.topic.topicId }
                    val hours = hoursOverrides[row.topic.topicId]
                        ?: existing?.estimatedHours
                        ?: row.topic.estimatedHours
                        ?: estimatedHoursFor(row.topic)
                    val included = row.topic.included ?: true
                    EntityRow(
                        title = row.topic.topicName.ifBlank { "Untitled topic" },
                        subtitle = listOfNotNull(
                            row.topic.priority?.let { "Priority $it" },
                            row.topic.difficulty,
                            "%.1fh".format(hours),
                            existing?.let { "Existing" },
                            if (!included) "Excluded" else null,
                        ).joinToString(" • "),
                        depth = 2,
                        expandable = row.topic.subtopics.isNotEmpty(),
                        expanded = row.key in expanded,
                        onToggle = { toggle(row.key) },
                        onEdit = {
                            editor = ReviewEditorTarget.Topic(row.section.sectionId, row.topic)
                        },
                        onDelete = {
                            pendingDelete = ReviewDelete(
                                title = "Delete topic?",
                                message = "Deletes \"${row.topic.topicName}\" and its " +
                                    "${row.topic.subtopics.size} subtopic(s) from this draft. " +
                                    "Materials keep existing but lose this topic as their parent.",
                            ) { doc ->
                                SyllabusImportEditor.removeTopic(doc, row.topic.topicId)
                            }
                        },
                        onReset = if (state.original != null) {
                            { vm.resetToImported(row.key) }
                        } else {
                            null
                        },
                        onMoveUp = {
                            vm.editDocument(structural = true) { doc ->
                                SyllabusImportEditor.moveTopic(
                                    doc, row.section.sectionId, row.topic.topicId, -1,
                                )
                            }
                        },
                        onMoveDown = {
                            vm.editDocument(structural = true) { doc ->
                                SyllabusImportEditor.moveTopic(
                                    doc, row.section.sectionId, row.topic.topicId, 1,
                                )
                            }
                        },
                        canMoveUp = row.index > 0,
                        canMoveDown = row.index < row.count - 1,
                        muted = !included,
                    )
                }

                is ReviewRow.SubtopicRow -> EntityRow(
                    title = row.subtopic.subtopicName.ifBlank { "Untitled subtopic" },
                    subtitle = listOfNotNull(
                        row.subtopic.difficulty,
                        row.subtopic.estimatedHours?.let { "%.1fh".format(it) },
                        row.subtopic.included.takeIf { it == false }?.let { "Excluded" },
                    ).joinToString(" • "),
                    depth = 3,
                    onEdit = { editor = ReviewEditorTarget.Subtopic(row.topic.topicId, row.subtopic) },
                    onDelete = {
                        pendingDelete = ReviewDelete(
                            title = "Delete subtopic?",
                            message = "Deletes \"${row.subtopic.subtopicName}\" from this draft only.",
                        ) { doc ->
                            SyllabusImportEditor.removeSubtopic(doc, row.subtopic.subtopicId)
                        }
                    },
                    onReset = if (state.original != null) {
                        { vm.resetToImported(row.key) }
                    } else {
                        null
                    },
                    onMoveUp = {
                        vm.editDocument(structural = true) { doc ->
                            SyllabusImportEditor.moveSubtopic(
                                doc, row.topic.topicId, row.subtopic.subtopicId, -1,
                            )
                        }
                    },
                    onMoveDown = {
                        vm.editDocument(structural = true) { doc ->
                            SyllabusImportEditor.moveSubtopic(
                                doc, row.topic.topicId, row.subtopic.subtopicId, 1,
                            )
                        }
                    },
                    canMoveUp = row.index > 0,
                    canMoveDown = row.index < row.count - 1,
                )

                is ReviewRow.AddSubtopic -> AddRow("Add subtopic to ${row.topicName}", depth = 3) {
                    editor = ReviewEditorTarget.Subtopic(row.topicId, null)
                }

                is ReviewRow.AddSection -> AddRow("Add subject", depth = 1) {
                    editor = ReviewEditorTarget.Section(row.stageId, null)
                }

                is ReviewRow.AddTopic -> AddRow("Add topic", depth = 2) {
                    editor = ReviewEditorTarget.Topic(row.sectionId, null)
                }

                ReviewRow.AddStage -> AddRow("Add stage") {
                    editor = ReviewEditorTarget.Stage(null)
                }

                ReviewRow.MaterialsHeader -> EntityRow(
                    title = "Learning materials",
                    subtitle = "${document.resources.size} item(s)" +
                        if (snapshot != null) " • matched against the saved library" else "",
                    expandable = true,
                    expanded = "materials" in expanded,
                    onToggle = { toggle("materials") },
                )

                is ReviewRow.ResourceRow -> {
                    val type = row.resource.resourceType
                    EntityRow(
                        title = row.resource.title.ifBlank { "Untitled material" },
                        subtitle = listOfNotNull(
                            type,
                            row.resource.url,
                            row.resource.totalUnits?.let { "%.1f units".format(it) },
                            row.resource.playlistItems.takeIf { it.isNotEmpty() }
                                ?.let { "${it.size} video(s)" },
                        ).joinToString(" • "),
                        depth = 1,
                        expandable = row.resource.playlistItems.isNotEmpty(),
                        expanded = row.key in expanded,
                        onToggle = { toggle(row.key) },
                        onEdit = { editor = ReviewEditorTarget.Resource(row.resource) },
                        onDelete = {
                            pendingDelete = ReviewDelete(
                                title = "Delete material?",
                                message = "Removes \"${row.resource.title}\" from this draft only.",
                            ) { doc ->
                                SyllabusImportEditor.removeResource(doc, row.resource.resourceId)
                            }
                        },
                        onReset = if (state.original != null) {
                            { vm.resetToImported(row.key) }
                        } else {
                            null
                        },
                        onMoveUp = {
                            vm.editDocument(structural = true) { doc ->
                                SyllabusImportEditor.moveResource(doc, row.resource.resourceId, -1)
                            }
                        },
                        onMoveDown = {
                            vm.editDocument(structural = true) { doc ->
                                SyllabusImportEditor.moveResource(doc, row.resource.resourceId, 1)
                            }
                        },
                        canMoveUp = row.index > 0,
                        canMoveDown = row.index < row.count - 1,
                    )
                }

                is ReviewRow.PlaylistRow -> EntityRow(
                    title = row.item.title.ifBlank { "Untitled video" },
                    subtitle = listOfNotNull(
                        row.item.durationMinutes?.let { "%.0f min".format(it) },
                        row.item.url,
                    ).joinToString(" • "),
                    depth = 2,
                    onEdit = { editor = ReviewEditorTarget.PlaylistItem(row.resourceId, row.item) },
                    onDelete = {
                        pendingDelete = ReviewDelete(
                            title = "Delete video?",
                            message = "Removes \"${row.item.title}\" from this playlist in the draft.",
                        ) { doc ->
                            SyllabusImportEditor.removePlaylistItem(
                                doc, row.resourceId, row.item.itemId,
                            )
                        }
                    },
                    onMoveUp = {
                        vm.editDocument(structural = true) { doc ->
                            SyllabusImportEditor.movePlaylistItem(
                                doc, row.resourceId, row.item.itemId, -1,
                            )
                        }
                    },
                    onMoveDown = {
                        vm.editDocument(structural = true) { doc ->
                            SyllabusImportEditor.movePlaylistItem(
                                doc, row.resourceId, row.item.itemId, 1,
                            )
                        }
                    },
                    canMoveUp = row.index > 0,
                    canMoveDown = row.index < row.count - 1,
                )

                is ReviewRow.AddPlaylist -> AddRow("Add video to playlist", depth = 2) {
                    editor = ReviewEditorTarget.PlaylistItem(row.resourceId, null)
                }

                ReviewRow.AddResource -> AddRow("Add learning material", depth = 1) {
                    editor = ReviewEditorTarget.Resource(null)
                }

                is ReviewRow.Notice -> SectionCard(
                    title = row.title,
                    subtitle = "${row.lines.size} item(s)",
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    row.lines.forEach { line ->
                        Text("• $line", style = MaterialTheme.typography.bodySmall)
                    }
                }

                ReviewRow.Footer -> Column {
                    Spacer(Modifier.height(8.dp))
                    InfoBanner(
                        title = "Your progress is protected",
                        text = "The import writes syllabus and materials only. Sessions, mastery, " +
                            "resource progress and the generated plan are preserved.",
                        tone = BannerTone.INFO,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            vm.previousFrom(com.preppilot.app.domain.syllabusimport.ImportStep.REVIEW)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Back to the response") }
                }
                }
            }
        }
        ImportReviewActionBar(
            state = state,
            onCommit = { vm.commit() },
            onGoToFirstIssue = {
                state.blockingIssues.firstOrNull()?.let { goToIssue(it) }
            },
        )
    }

    pendingDelete?.let { delete ->
        ConfirmDialog(
            title = delete.title,
            message = delete.message,
            confirmLabel = "Delete",
            onConfirm = {
                vm.editDocument(structural = true) { doc -> delete.transform(doc) }
                vm.notify("Removed from the draft.")
            },
            onDismiss = { pendingDelete = null },
        )
    }

    editor?.let { target ->
        ReviewEditorDialog(
            target = target,
            document = document,
            snapshot = snapshot,
            hoursOverrides = hoursOverrides,
            onDismiss = { editor = null },
            onApply = { edit ->
                vm.editDocument(structural = edit.structural, estimatedHours = edit.hours) { doc ->
                    edit.transform(doc)
                }
                editor = null
            },
        )
    }
}

@Composable
private fun ImportPreviewCard(
    preview: ImportPreview,
    mode: ImportMode,
    onAddMaterials: () -> Unit,
    onClose: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        if (!preview.hasChanges) {
            InfoBanner(
                title = "No changes — this syllabus is already up to date",
                text = "Every record in the response matches what is saved. " +
                    "Re-imports never duplicate records.",
                tone = BannerTone.SUCCESS,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mode != ImportMode.MATERIALS_ONLY) {
                    TextButton(onClick = onAddMaterials) { Text("Add materials only") }
                }
                TextButton(onClick = onClose) { Text("Close") }
            }
        } else {
            SectionCard(
                title = "What this import will change",
                subtitle = "Preview; final counts appear after saving",
            ) {
                Text(
                    "${preview.created} new · ${preview.updated} updated · " +
                        "${preview.unchanged} unchanged",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (preview.archived > 0) {
                    Text(
                        "${preview.archived} imported record(s) will be archived, never deleted.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (preview.skipped > 0) {
                    Text(
                        "${preview.skipped} record(s) will be skipped" +
                            if (preview.newTopics > 0) {
                                " (${preview.newTopics} new topic(s) need the opt-in below)."
                            } else {
                                "."
                            },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (preview.conflicts > 0) {
                    Text(
                        "${preview.conflicts} field(s) differ; use the conflict panel " +
                            "to choose what wins.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (preview.warnings > 0) {
                    Text(
                        "${preview.warnings} warning(s) will be included in the import summary.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun ImportReviewActionBar(
    state: ImportWizardUiState,
    onCommit: () -> Unit,
    onGoToFirstIssue: () -> Unit,
) {
    val reason = state.commitState
    Surface(tonalElevation = 3.dp, shadowElevation = 8.dp) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            if (reason != CommitState.Ready) {
                val text = when (reason) {
                    CommitState.NoDocument -> "Paste and parse an AI reply to enable Commit."
                    CommitState.Parsing -> "Checking the response…"
                    CommitState.BlockingIssues -> {
                        if (state.issues.size > state.blockingIssues.size) {
                            "${state.blockingIssues.size} blocking issue(s) must be fixed before " +
                                "you can commit. Warnings do not block."
                        } else {
                            "${state.blockingIssues.size} blocking issue(s) must be fixed before " +
                                "you can commit."
                        }
                    }
                    CommitState.Committing -> "Importing… keep this screen open."
                    CommitState.AlreadyCommitted -> "This import is already complete."
                    CommitState.Ready -> ""
                }
                Text(
                    text,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (reason == CommitState.BlockingIssues) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                if (reason == CommitState.BlockingIssues) {
                    TextButton(
                        onClick = onGoToFirstIssue,
                        contentPadding = PaddingValues(0.dp),
                    ) { Text("Go to first issue") }
                }
                Spacer(Modifier.height(6.dp))
            } else {
                val status = if (state.issues.isEmpty()) {
                    "All checks passed."
                } else {
                    "${state.issues.size} warning(s) will not block saving."
                }
                Text(
                    status,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
            }
            Button(
                onClick = onCommit,
                enabled = state.canCommit,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(6.dp))
                Text(if (state.committing) "Importing…" else "Commit import")
            }
        }
    }
}

// ----------------------------------------------------------------- coverage

@Composable
private fun ImportCoverageCard(
    missing: List<MaterialCoverage>,
    onAdd: (MaterialCoverage) -> Unit,
    onAddAll: () -> Unit,
) {
    SectionCard(
        title = "Links the response did not cover",
        subtitle = "${missing.size} of your study materials were not returned",
    ) {
        missing.forEach { item ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        item.label,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "Add it as a material so it is not lost",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { onAdd(item) }) { Text("Add") }
            }
        }
        if (missing.size > 1) {
            Spacer(Modifier.height(4.dp))
            OutlinedButton(onClick = onAddAll, modifier = Modifier.fillMaxWidth()) {
                Text("Add all ${missing.size} as materials")
            }
        }
    }
}

@Composable
private fun NewTopicsOptionCard(
    checked: Boolean,
    topicCount: Int,
    onChange: (Boolean) -> Unit,
) {
    SectionCard(
        title = "New topics in this response",
        subtitle = "Materials-only imports do not change your syllabus",
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "Add the $topicCount new topic(s) to my syllabus",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "Off by default. When off, only learning materials are saved.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = checked, onCheckedChange = onChange)
        }
    }
}

// ----------------------------------------------------------------- summary

@Composable
private fun ReviewHeader(
    state: ImportWizardUiState,
    document: SyllabusImportDocument,
    onCopyJson: () -> Unit,
) {
    val topicCount = document.stages.sumOf { stage -> stage.sections.sumOf { it.topics.size } }
    val subtopicCount = document.stages.sumOf { stage ->
        stage.sections.sumOf { section -> section.topics.sumOf { it.subtopics.size } }
    }
    val errors = state.issues.count { it.isError }
    val warnings = state.issues.size - errors

    SectionCard(
        title = "Review before importing",
        subtitle = when (state.mode) {
            ImportMode.FULL_UPDATE -> "This updates an existing syllabus"
            ImportMode.MATERIALS_ONLY -> "This adds learning materials only"
            ImportMode.INITIAL -> "This creates a new syllabus"
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("Stages", document.stages.size.toString(), modifier = Modifier.weight(1f))
            StatTile(
                "Sections",
                document.stages.sumOf { it.sections.size }.toString(),
                modifier = Modifier.weight(1f),
            )
            StatTile("Topics", topicCount.toString(), modifier = Modifier.weight(1f))
            StatTile("Subtopics", subtopicCount.toString(), modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Sources ${document.exam.sources.size} • Materials ${document.resources.size} • " +
                "Videos ${document.resources.sumOf { it.playlistItems.size }}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (errors > 0) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.secondaryContainer
            },
        ) {
            Row(
                Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    if (errors > 0) Icons.Filled.Warning else Icons.Filled.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.size(6.dp))
                Text(
                    "$errors blocking error(s) • $warnings warning(s)",
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = onCopyJson, modifier = Modifier.weight(1f)) {
                Icon(
                    Icons.Filled.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.size(6.dp))
                Text("Copy corrected JSON")
            }
            Spacer(Modifier.size(8.dp))
            Text(
                "Draft edits autosave",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ReviewIssuesCard(
    issues: List<SyllabusImportIssue>,
    onGoTo: (SyllabusImportIssue) -> Unit,
) {
    val errors = issues.filter { it.isError }
    val warnings = issues.filterNot { it.isError }
    SectionCard(
        title = "Validation",
        subtitle = "${errors.size} blocking • ${warnings.size} warning(s)",
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (errors.isEmpty() && warnings.isEmpty()) {
            Text(
                "No problems found. Everything below is ready to commit.",
                style = MaterialTheme.typography.bodySmall,
            )
            return@SectionCard
        }
        (errors + warnings).take(12).forEach { issue ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (issue.isError) Icons.Filled.Warning else Icons.Filled.CheckCircle,
                    contentDescription = if (issue.isError) "Error" else "Warning",
                    tint = if (issue.isError) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.size(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(issue.message, style = MaterialTheme.typography.bodySmall)
                    Text(
                        issue.path,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { onGoTo(issue) }) { Text("Go to") }
            }
        }
        if (issues.size > 12) {
            Text(
                "…and ${issues.size - 12} more. Fix these first; the list refreshes live.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ----------------------------------------------------------------- row parts

@Composable
private fun GroupHeader(title: String, subtitle: String) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun EntityRow(
    title: String,
    subtitle: String?,
    depth: Int = 0,
    expandable: Boolean = false,
    expanded: Boolean = false,
    onToggle: (() -> Unit)? = null,
    onEdit: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onReset: (() -> Unit)? = null,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    canMoveUp: Boolean = true,
    canMoveDown: Boolean = true,
    muted: Boolean = false,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (depth == 0) {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        tonalElevation = if (depth == 0) 1.dp else 0.dp,
        modifier = Modifier.fillMaxWidth().padding(start = (depth * 10).dp),
    ) {
        Row(
            Modifier.padding(start = 4.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (expandable) {
                IconButton(onClick = { onToggle?.invoke() }) {
                    Icon(
                        if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                        modifier = Modifier.size(20.dp),
                    )
                }
            } else {
                Spacer(Modifier.size(8.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    textDecoration = if (muted) TextDecoration.LineThrough else null,
                    color = if (muted) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (onMoveUp != null && onMoveDown != null) {
                IconButton(onClick = onMoveUp, enabled = canMoveUp) {
                    Icon(
                        Icons.Filled.KeyboardArrowUp,
                        contentDescription = "Move $title up",
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(onClick = onMoveDown, enabled = canMoveDown) {
                    Icon(
                        Icons.Filled.KeyboardArrowDown,
                        contentDescription = "Move $title down",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            if (onReset != null) {
                TextButton(onClick = onReset, contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Text("Reset", style = MaterialTheme.typography.labelSmall)
                }
            }
            if (onEdit != null) {
                IconButton(onClick = onEdit) {
                    Icon(
                        Icons.Filled.Edit,
                        contentDescription = "Edit $title",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            if (onDelete != null) {
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = "Delete $title",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AddRow(label: String, depth: Int = 0, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(start = (depth * 10).dp),
    ) {
        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.size(6.dp))
        Text(label)
    }
}

// ----------------------------------------------------------------- rows model

private sealed interface ReviewRow {
    val key: String

    data object Header : ReviewRow {
        override val key = "header"
    }

    data object Issues : ReviewRow {
        override val key = "issues"
    }

    data object Coverage : ReviewRow {
        override val key: String get() = "coverage"
    }

    data object NewTopicsOption : ReviewRow {
        override val key: String get() = "new-topics-option"
    }

    data object Conflicts : ReviewRow {
        override val key = "conflicts"
    }

    data object ExamHeader : ReviewRow {
        override val key = "exam"
    }

    data class SourceRow(
        val source: SyllabusSource,
        val index: Int,
        val count: Int,
    ) : ReviewRow {
        override val key = "source:${source.sourceId}"
    }

    data object AddSource : ReviewRow {
        override val key = "add-source"
    }

    data object StagesHeader : ReviewRow {
        override val key = "stages-header"
    }

    data class StageRow(
        val stage: SyllabusStage,
        val index: Int,
        val count: Int,
    ) : ReviewRow {
        override val key = "stage:${stage.stageId}"
    }

    data class SectionRow(
        val stage: SyllabusStage,
        val section: SyllabusSection,
        val index: Int,
        val count: Int,
    ) : ReviewRow {
        override val key = "section:${section.sectionId}"
    }

    data class TopicRow(
        val section: SyllabusSection,
        val topic: SyllabusTopic,
        val index: Int,
        val count: Int,
    ) : ReviewRow {
        override val key = "topic:${topic.topicId}"
    }

    data class SubtopicRow(
        val topic: SyllabusTopic,
        val subtopic: SyllabusSubtopic,
        val index: Int,
        val count: Int,
    ) : ReviewRow {
        override val key = "subtopic:${subtopic.subtopicId}"
    }

    data class AddSubtopic(val topicId: String, val topicName: String) : ReviewRow {
        override val key = "add-subtopic:$topicId"
    }

    data class AddSection(val stageId: String) : ReviewRow {
        override val key = "add-section:$stageId"
    }

    data class AddTopic(val sectionId: String) : ReviewRow {
        override val key = "add-topic:$sectionId"
    }

    data object AddStage : ReviewRow {
        override val key = "add-stage"
    }

    data object MaterialsHeader : ReviewRow {
        override val key = "materials"
    }

    data class ResourceRow(
        val resource: SyllabusResource,
        val index: Int,
        val count: Int,
    ) : ReviewRow {
        override val key = "resource:${resource.resourceId}"
    }

    data class PlaylistRow(
        val resourceId: String,
        val item: SyllabusPlaylistItem,
        val index: Int,
        val count: Int,
    ) : ReviewRow {
        override val key = "video:$resourceId:${item.itemId}"
    }

    data class AddPlaylist(val resourceId: String) : ReviewRow {
        override val key = "add-video:$resourceId"
    }

    data object AddResource : ReviewRow {
        override val key = "add-resource"
    }

    data class Notice(val title: String, val lines: List<String>) : ReviewRow {
        override val key = "notice:$title"
    }

    data object Footer : ReviewRow {
        override val key = "footer"
    }
}

private fun buildReviewRows(
    document: SyllabusImportDocument,
    expanded: Set<String>,
    hasIssues: Boolean,
    hasConflicts: Boolean,
    hasCoverageGap: Boolean,
    materialsOnly: Boolean,
): List<ReviewRow> = buildList {
    add(ReviewRow.Header)
    if (hasIssues) add(ReviewRow.Issues)
    if (hasConflicts) add(ReviewRow.Conflicts)
    if (hasCoverageGap) add(ReviewRow.Coverage)
    if (materialsOnly && document.stages.isNotEmpty()) add(ReviewRow.NewTopicsOption)

    add(ReviewRow.ExamHeader)
    if ("exam" in expanded) {
        document.exam.sources.forEachIndexed { index, source ->
            add(ReviewRow.SourceRow(source, index, document.exam.sources.size))
        }
        add(ReviewRow.AddSource)
    }

    add(ReviewRow.StagesHeader)
    document.stages.forEachIndexed { stageIndex, stage ->
        add(ReviewRow.StageRow(stage, stageIndex, document.stages.size))
        val stageKey = "stage:${stage.stageId}"
        if (stageKey !in expanded) return@forEachIndexed
        stage.sections.forEachIndexed { sectionIndex, section ->
            add(ReviewRow.SectionRow(stage, section, sectionIndex, stage.sections.size))
            val sectionKey = "section:${section.sectionId}"
            if (sectionKey !in expanded) return@forEachIndexed
            section.topics.forEachIndexed { topicIndex, topic ->
                add(ReviewRow.TopicRow(section, topic, topicIndex, section.topics.size))
                val topicKey = "topic:${topic.topicId}"
                if (topicKey in expanded) {
                    topic.subtopics.forEachIndexed { subIndex, subtopic ->
                        add(
                            ReviewRow.SubtopicRow(
                                topic = topic,
                                subtopic = subtopic,
                                index = subIndex,
                                count = topic.subtopics.size,
                            ),
                        )
                    }
                    add(
                        ReviewRow.AddSubtopic(
                            topic.topicId,
                            topic.topicName.ifBlank { "this topic" },
                        ),
                    )
                }
            }
            add(ReviewRow.AddTopic(section.sectionId))
        }
        add(ReviewRow.AddSection(stage.stageId))
    }
    add(ReviewRow.AddStage)

    add(ReviewRow.MaterialsHeader)
    if ("materials" in expanded) {
        document.resources.forEachIndexed { index, resource ->
            add(ReviewRow.ResourceRow(resource, index, document.resources.size))
            val resourceKey = "resource:${resource.resourceId}"
            if (resourceKey in expanded) {
                resource.playlistItems.forEachIndexed { itemIndex, item ->
                    add(
                        ReviewRow.PlaylistRow(
                            resourceId = resource.resourceId,
                            item = item,
                            index = itemIndex,
                            count = resource.playlistItems.size,
                        ),
                    )
                }
                add(ReviewRow.AddPlaylist(resource.resourceId))
            }
        }
        add(ReviewRow.AddResource)
    }

    if (document.warnings.isNotEmpty()) {
        add(ReviewRow.Notice("Warnings from the response", document.warnings))
    }
    if (document.discrepancies.isNotEmpty()) {
        add(ReviewRow.Notice("Source discrepancies", document.discrepancies))
    }
    if (document.unresolvedReferences.isNotEmpty()) {
        add(ReviewRow.Notice("Unresolved references", document.unresolvedReferences))
    }
    add(ReviewRow.Footer)
}

private fun issueKeys(document: SyllabusImportDocument, path: String): List<String> {
    val keys = mutableListOf<String>()
    val stageIndex = Regex("""(?<![A-Za-z])stages\[(\d+)]""").find(path)?.groupValues?.get(1)?.toIntOrNull()
    val sectionIndex = Regex("""(?<![A-Za-z])sections\[(\d+)]""").find(path)?.groupValues?.get(1)?.toIntOrNull()
    val topicIndex = Regex("""(?<![A-Za-z])topics\[(\d+)]""").find(path)?.groupValues?.get(1)?.toIntOrNull()
    val subtopicIndex = Regex("""(?<![A-Za-z])subtopics\[(\d+)]""").find(path)?.groupValues?.get(1)?.toIntOrNull()

    val stage = stageIndex?.let { document.stages.getOrNull(it) }
    val section = stage?.sections?.getOrNull(sectionIndex ?: -1)
    val topic = section?.topics?.getOrNull(topicIndex ?: -1)
    val subtopic = topic?.subtopics?.getOrNull(subtopicIndex ?: -1)

    when {
        path.startsWith("sources") -> {
            keys += "exam"
            if (stage == null) {
                Regex("""(?<![A-Za-z])sources\[(\d+)]""").find(path)?.groupValues?.get(1)?.toIntOrNull()
                    ?.let { document.exam.sources.getOrNull(it) }
                    ?.let { keys += "source:${it.sourceId}" }
            }
        }

        path.startsWith("resources") -> {
            keys += "materials"
            Regex("""(?<![A-Za-z])resources\[(\d+)]""").find(path)?.groupValues?.get(1)?.toIntOrNull()
                ?.let { document.resources.getOrNull(it) }
                ?.let { keys += "resource:${it.resourceId}" }
        }

        path.startsWith("exam") -> keys += "exam"
    }

    stage?.let { keys += "stage:${it.stageId}" }
    section?.let { keys += "section:${it.sectionId}" }
    topic?.let { keys += "topic:${it.topicId}" }
    subtopic?.let { keys += "subtopic:${it.subtopicId}" }

    if (keys.isEmpty()) keys += when {
        path.startsWith("warnings") || path.startsWith("unresolved") -> "issues"
        else -> "header"
    }
    return keys
}

internal fun estimatedHoursFor(topic: SyllabusTopic): Double = WorkloadEstimator.estimate(
    WorkloadEstimator.Input(
        difficulty = topic.difficulty,
        targetQuestionCount = topic.questionCount?.likely
            ?: topic.questionCount?.max
            ?: topic.questionCount?.min,
        weightagePercent = topic.weightagePercent,
        subtopicCount = topic.subtopics.size,
        prerequisiteCount = topic.prerequisites.size,
    ),
)

private data class ReviewDelete(
    val title: String,
    val message: String,
    val transform: (SyllabusImportDocument) -> SyllabusImportDocument,
)
