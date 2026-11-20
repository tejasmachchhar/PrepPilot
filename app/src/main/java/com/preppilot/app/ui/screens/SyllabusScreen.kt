package com.preppilot.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.preppilot.app.domain.Dates
import com.preppilot.app.domain.Priority
import com.preppilot.app.domain.ProgressEngine
import com.preppilot.app.domain.ProjectOverview
import com.preppilot.app.domain.ScheduleStatus
import com.preppilot.app.domain.ProjectSnapshot
import com.preppilot.app.domain.SubjectProgress
import com.preppilot.app.data.db.TopicEntity
import com.preppilot.app.domain.TopicProgress
import com.preppilot.app.ui.AppViewModel
import com.preppilot.app.ui.components.ConfirmDialog
import com.preppilot.app.ui.components.DateField
import com.preppilot.app.ui.components.EmptyState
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

private enum class SyllabusFilter(val label: String) {
    ALL("All"),
    HIGH("High priority"),
    BEHIND("Needs attention"),
    NOT_STARTED("Not started"),
    MASTERED("Mastered"),
}

@Composable
fun SyllabusScreen(
    appVm: AppViewModel,
    projectId: Long,
    onOpenTopic: (Long) -> Unit,
    onImportSyllabus: () -> Unit = {},
) {
    val vm: SyllabusViewModel = viewModel(
        key = "syllabus-$projectId",
        factory = viewModelFactory { SyllabusViewModel(appVm.repository, projectId) },
    )
    val snapshot by vm.snapshot.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()

    var search by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(SyllabusFilter.ALL) }
    var showAddTopic by remember { mutableStateOf(false) }
    var showAddSubject by remember { mutableStateOf(false) }
    var showAddMenu by remember { mutableStateOf(false) }
    var archiveTarget by remember { mutableStateOf<com.preppilot.app.data.db.SubjectEntity?>(null) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            vm.clearMessage()
        }
    }

    val overview = remember(snapshot) {
        snapshot?.let { ProgressEngine.overview(it) }
    }

    PrepScreen(
        title = "Syllabus",
        actions = {
            Box {
                IconButton(onClick = { showAddMenu = true }) {
                    Icon(Icons.Filled.Add, contentDescription = "Add to syllabus")
                }
                DropdownMenu(expanded = showAddMenu, onDismissRequest = { showAddMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("Add subject") },
                        onClick = {
                            showAddMenu = false
                            showAddSubject = true
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Add topic") },
                        onClick = {
                            showAddMenu = false
                            showAddTopic = true
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Import syllabus") },
                        onClick = {
                            showAddMenu = false
                            onImportSyllabus()
                        },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            val ov = overview
            if (ov == null) {
                LoadingState()
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatTile("Topics", ov.topicCount.toString(), modifier = Modifier.weight(1f))
                            StatTile("Mastered", ov.masteredTopics.toString(), accent = Semantic.done, modifier = Modifier.weight(1f))
                            StatTile(
                                "Behind",
                                (ov.behindTopics + ov.overdueTopics).toString(),
                                accent = if (ov.overdueTopics > 0) Semantic.overdue else Semantic.warning,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    item {
                        OutlinedTextField(
                            value = search,
                            onValueChange = { search = it },
                            label = { Text("Search subject or topic") },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    item {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SyllabusFilter.entries.forEach { option ->
                                FilterChip(
                                    selected = filter == option,
                                    onClick = { filter = if (filter == option) SyllabusFilter.ALL else option },
                                    label = { Text(option.label) },
                                )
                            }
                        }
                    }
                    if (ov.subjects.isEmpty()) {
                        item {
                            SectionCard(title = "Syllabus is empty") {
                                EmptyState(
                                    icon = Icons.Filled.Add,
                                    title = "No subjects yet",
                                    message = "Add a subject, then add its topics. Everything is configurable for your exam.",
                                    actionLabel = "Add a subject",
                                    onAction = { showAddSubject = true },
                                )
                            }
                        }
                    } else {
                        val subjects = filterSubjects(ov, snapshot!!, search, filter)
                        if (subjects.isEmpty()) {
                            item {
                                SectionCard {
                                    EmptyState(
                                        icon = Icons.Filled.Search,
                                        title = "Nothing matches",
                                        message = "Try a different search or clear the filter.",
                                    )
                                }
                            }
                        } else {
                            items(subjects.size) { index ->
                                val subject = subjects[index]
                                SubjectCard(
                                    snapshot = snapshot!!,
                                    subject = subject,
                                    search = search,
                                    filter = filter,
                                    onOpenTopic = onOpenTopic,
                                    onArchive = { archiveTarget = subject.subject },
                                )
                            }
                        }
                    }
                    item {
                        OutlinedButton(
                            onClick = {
                                if (ov.subjects.isEmpty()) showAddSubject = true else showAddTopic = true
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (ov.subjects.isEmpty()) "Add your first subject" else "Add another topic")
                        }
                    }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(12.dp))
        }
    }

    if (showAddSubject) {
        AddSubjectDialog(
            onDismiss = { showAddSubject = false },
            onSave = { name, priority ->
                vm.addSubject(name, priority)
                showAddSubject = false
            },
        )
    }
    if (showAddTopic && snapshot != null) {
        AddTopicDialog(
            subjects = snapshot!!.activeSubjects,
            onDismiss = { showAddTopic = false },
            onSave = { subjectId, name, hours, priority, target ->
                vm.addTopic(subjectId, name, hours, priority, target)
                showAddTopic = false
            },
        )
    }
    val archive = archiveTarget
    if (archive != null) {
        ConfirmDialog(
            title = "Archive ${archive.name}?",
            message = "Its topics and logged sessions stay in the database but will not appear in the active syllabus or new plans.",
            confirmLabel = "Archive",
            onConfirm = { vm.archiveSubject(archive) },
            onDismiss = { archiveTarget = null },
        )
    }
}

private fun filterSubjects(
    overview: ProjectOverview,
    snapshot: ProjectSnapshot,
    search: String,
    filter: SyllabusFilter,
): List<SubjectProgress> {
    val query = search.trim().lowercase()
    return overview.subjects.mapNotNull { subject ->
        val subjectMatches = query.isNotEmpty() && subject.subject.name.lowercase().contains(query)
        val filteredTopics = subject.topics.filter { topic ->
            val name = snapshot.topic(topic.topicId)?.name.orEmpty()
            val matchesQuery = query.isEmpty() || subjectMatches || name.lowercase().contains(query)
            matchesQuery && matchesFilter(topic, snapshot.topic(topic.topicId), filter)
        }
        when {
            filteredTopics.isNotEmpty() -> subject.copy(topics = filteredTopics)
            subjectMatches && filter == SyllabusFilter.ALL -> subject
            else -> null
        }
    }
}

private fun matchesFilter(
    topic: TopicProgress,
    entity: TopicEntity?,
    filter: SyllabusFilter,
): Boolean = when (filter) {
    SyllabusFilter.ALL -> true
    SyllabusFilter.HIGH -> entity?.priority == 1
    SyllabusFilter.BEHIND -> topic.status == ScheduleStatus.BEHIND || topic.status == ScheduleStatus.OVERDUE
    SyllabusFilter.NOT_STARTED -> topic.actualHours <= 0 && topic.sessionsCount == 0 && !topic.mastery.isMastered
    SyllabusFilter.MASTERED -> topic.mastery.isMastered
}

@Composable
private fun SubjectCard(
    snapshot: ProjectSnapshot,
    subject: SubjectProgress,
    search: String,
    filter: SyllabusFilter,
    onOpenTopic: (Long) -> Unit,
    onArchive: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    SectionCard(
        title = subject.subject.name,
        subtitle = "${subject.topics.size} topic(s) · ${Dates.formatHours(subject.actualHours)} of ${Dates.formatHours(subject.plannedHours)}",
        trailing = {
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Subject actions")
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("Archive subject") },
                        onClick = {
                            menu = false
                            onArchive()
                        },
                    )
                }
            }
        },
    ) {
        if (subject.overdueTopics > 0) {
            Pill("${subject.overdueTopics} overdue", Semantic.overdue)
            Spacer(Modifier.height(6.dp))
        } else if (subject.behindTopics > 0) {
            Pill("${subject.behindTopics} behind", Semantic.warning)
            Spacer(Modifier.height(6.dp))
        }
        ProgressLine(
            label = "Completion",
            progress = subject.completionPct,
            valueText = "${subject.completionPct.roundToInt()}%",
            color = if (subject.overdueTopics > 0) Semantic.overdue else MaterialTheme.colorScheme.secondary,
        )
        Spacer(Modifier.height(8.dp))
        if (subject.topics.isEmpty()) {
            Text(
                if (search.isNotBlank() || filter != SyllabusFilter.ALL) "No topics match the filter."
                else "No topics yet. Add the first topic for this subject.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                subject.topics.forEach { topic ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onOpenTopic(topic.topicId) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                snapshot.topicName(topic.topicId),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "${Dates.formatHours(topic.actualHours)} of ${Dates.formatHours(topic.plannedHours)} · ${if (topic.mastery.isMastered) "Mastered" else "${topic.mastery.completedRequired}/${topic.mastery.requiredCount} mastery steps"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        StatusPill(topic.status)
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
    }
}

@Composable
private fun AddSubjectDialog(
    onDismiss: () -> Unit,
    onSave: (String, Int) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var priority by remember { mutableStateOf(Priority.MEDIUM) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a subject") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Subject name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                SelectField(
                    label = "Priority",
                    options = Priority.entries,
                    selected = priority,
                    display = { it.label },
                    onSelect = { priority = it },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { if (name.isNotBlank()) onSave(name, priority.value) }) { Text("Add subject") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun AddTopicDialog(
    subjects: List<com.preppilot.app.data.db.SubjectEntity>,
    onDismiss: () -> Unit,
    onSave: (Long, String, Double, Int, LocalDate?) -> Unit,
) {
    var subjectId by remember { mutableStateOf(subjects.firstOrNull()?.id) }
    var name by remember { mutableStateOf("") }
    var hours by remember { mutableStateOf("4") }
    var priority by remember { mutableStateOf(Priority.MEDIUM) }
    var targetDate by remember { mutableStateOf<LocalDate?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a topic") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SelectField(
                    label = "Subject",
                    options = subjects,
                    selected = subjects.firstOrNull { it.id == subjectId },
                    display = { it.name },
                    onSelect = { subjectId = it.id },
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Topic name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                NumberField(
                    label = "Estimated hours (learning + practice + revision)",
                    value = hours,
                    onValue = { hours = it },
                    suffix = "h",
                )
                SelectField(
                    label = "Priority",
                    options = Priority.entries,
                    selected = priority,
                    display = { it.label },
                    onSelect = { priority = it },
                )
                DateField(
                    label = "Target completion (optional)",
                    date = targetDate,
                    onDate = { targetDate = it },
                )
                if (targetDate != null) {
                    TextButton(onClick = { targetDate = null }) { Text("Clear target date") }
                }
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val id = subjectId
                val parsed = hours.toDoubleOrNull()
                if (id == null) {
                    error = "Choose a subject first."
                } else if (name.isBlank()) {
                    error = "Enter a topic name."
                } else if (parsed == null || parsed <= 0) {
                    error = "Enter estimated hours greater than zero."
                } else {
                    onSave(id, name, parsed, priority.value, targetDate)
                }
            }) { Text("Add topic") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
