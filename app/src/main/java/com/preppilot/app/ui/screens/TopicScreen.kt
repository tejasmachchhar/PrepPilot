package com.preppilot.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Article
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.preppilot.app.data.db.StudyResourceEntity
import com.preppilot.app.data.db.SubtopicEntity
import com.preppilot.app.data.db.TopicEntity
import com.preppilot.app.data.db.VideoItemEntity
import com.preppilot.app.domain.Dates
import com.preppilot.app.domain.MasteryStatus
import com.preppilot.app.domain.MasterySummary
import com.preppilot.app.domain.Priority
import com.preppilot.app.domain.ProjectSnapshot
import com.preppilot.app.domain.ProgressEngine
import com.preppilot.app.domain.ResourceType
import com.preppilot.app.domain.ScheduleStatus
import com.preppilot.app.domain.TopicProgress
import com.preppilot.app.ui.AppViewModel
import com.preppilot.app.ui.components.BannerTone
import com.preppilot.app.ui.components.ConfirmDialog
import com.preppilot.app.ui.components.DateField
import com.preppilot.app.ui.components.EmptyState
import com.preppilot.app.ui.components.InfoBanner
import com.preppilot.app.ui.components.KeyValueRow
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

@Composable
fun TopicScreen(
    appVm: AppViewModel,
    projectId: Long,
    topicId: Long,
    onBack: () -> Unit,
    onDeleted: () -> Unit,
) {
    val vm: TopicViewModel = viewModel(
        key = "topic-$topicId",
        factory = viewModelFactory { TopicViewModel(appVm.repository, projectId, topicId) },
    )
    val snapshot by vm.snapshot.collectAsStateWithLifecycle()
    val topic by vm.topic.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()

    var showEdit by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var showAddSubtopic by remember { mutableStateOf(false) }
    var showAddResource by remember { mutableStateOf(false) }
    var updateTarget by remember { mutableStateOf<StudyResourceEntity?>(null) }
    var videoEditTarget by remember { mutableStateOf<VideoItemEntity?>(null) }
    var deleteVideoTarget by remember { mutableStateOf<VideoItemEntity?>(null) }
    var attachTarget by remember { mutableStateOf<StudyResourceEntity?>(null) }
    var pdfReader by remember { mutableStateOf<Pair<String, String>?>(null) }
    var resourceMenuId by remember { mutableStateOf<Long?>(null) }
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }

    val attachPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = attachTarget
        if (uri != null && target != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            vm.attachFile(target, uri.toString())
        }
        attachTarget = null
    }

    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            vm.clearMessage()
        }
    }

    PrepScreen(
        title = topic?.name ?: "Topic",
        onBack = onBack,
        actions = {
            if (topic != null) {
                IconButton(onClick = { showEdit = true }) {
                    Icon(Icons.Filled.Edit, contentDescription = "Edit topic")
                }
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Topic actions")
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Delete topic") },
                            leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                            onClick = {
                                menu = false
                                showDelete = true
                            },
                        )
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            val snap = snapshot
            val current = topic
            if (snap == null) {
                LoadingState()
            } else if (current == null) {
                EmptyState(
                    icon = Icons.Filled.Article,
                    title = "Topic not found",
                    message = "It may have been deleted or belongs to another project.",
                    actionLabel = "Go back",
                    onAction = onBack,
                )
            } else {
                val progress = remember(snap, current) { ProgressEngine.topicProgress(current, snap) }
                val mastery = remember(snap, current) { ProgressEngine.masteryFor(current, snap) }
                val subject = snap.subject(current.subjectId)
                val resources = remember(snap, current) {
                    snap.resources.filter { it.topicId == current.id }.sortedByDescending { it.lastAccessAt ?: 0L }
                }
                val topicVideos = remember(snap, current) {
                    snap.videos.filter { it.topicId == current.id }.sortedWith(
                        compareBy<VideoItemEntity> { it.orderIndex }.thenBy { it.id },
                    )
                }
                val subtopics = remember(snap, current) {
                    snap.subtopics.filter { it.topicId == current.id }.sortedBy { it.orderIndex }
                }
                val sessions = remember(snap, current) {
                    snap.sessions.filter { it.topicId == current.id }
                        .sortedWith(compareByDescending<com.preppilot.app.data.db.StudySessionEntity> { it.date }.thenByDescending { it.createdAt })
                }

                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        TopicHeaderCard(
                            topic = current,
                            subjectName = subject?.name ?: "Subject",
                            progress = progress,
                            mastery = mastery,
                        )
                    }
                    if (resources.isNotEmpty()) {
                        item {
                            ResumeCard(
                                snapshot = snap,
                                resources = resources,
                                onUpdate = { updateTarget = it },
                            )
                        }
                    }
                    if (topicVideos.isNotEmpty()) {
                        item {
                            TopicVideosCard(
                                snapshot = snap,
                                videos = topicVideos,
                                onEdit = { videoEditTarget = it },
                                onDelete = { deleteVideoTarget = it },
                                onOpen = { url ->
                                    val opened = runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                    }.isSuccess
                                    if (!opened) {
                                        Toast.makeText(context, "No app can open this link.", Toast.LENGTH_SHORT).show()
                                    }
                                },
                            )
                        }
                    }
                    item {
                        MasteryCard(
                            mastery = mastery,
                            onStatus = vm::setMastery,
                        )
                    }
                    item {
                        ResourcesCard(
                            snapshot = snap,
                            resources = resources,
                            menuId = resourceMenuId,
                            onMenu = { resourceMenuId = it },
                            onAdd = { showAddResource = true },
                            onUpdate = { updateTarget = it },
                            onOpen = { resource ->
                                val url = resource.url
                                if (resource.type == "PDF" && url != null && (url.startsWith("content://") || url.startsWith("file://"))) {
                                    pdfReader = url to resource.title
                                } else if (url != null) {
                                    val opened = runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                    }.isSuccess
                                    if (!opened) {
                                        Toast.makeText(context, "No app can open this link.", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            onAttach = { resource ->
                                attachTarget = resource
                                attachPicker.launch(arrayOf("application/pdf"))
                            },
                            onDelete = { vm.deleteResource(it) },
                        )
                    }
                    item {
                        SubtopicsCard(
                            subtopics = subtopics,
                            onToggle = vm::toggleSubtopic,
                            onDelete = vm::deleteSubtopic,
                            onAdd = { showAddSubtopic = true },
                        )
                    }
                    item {
                        SessionsCard(snapshot = snap, sessions = sessions)
                    }
                    if (current.notes.isNotBlank()) {
                        item {
                            SectionCard(title = "Notes") {
                                Text(current.notes, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    item {
                        InfoBanner(
                            title = "Time and mastery are separate",
                            text = "Resource progress only stores where you reached. Actual study minutes come from logged sessions, and mastery is marked by you per cycle step.",
                            tone = BannerTone.INFO,
                        )
                    }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(12.dp))
        }
    }

    if (showEdit && topic != null) {
        EditTopicDialog(
            topic = topic!!,
            onDismiss = { showEdit = false },
            onSave = { name, hours, priority, target, notes ->
                vm.updateTopic(name, hours, priority, target, notes)
                showEdit = false
            },
        )
    }
    if (showAddSubtopic) {
        AddSubtopicDialog(
            onDismiss = { showAddSubtopic = false },
            onSave = { name, hours ->
                vm.addSubtopic(name, hours)
                showAddSubtopic = false
            },
        )
    }
    if (showAddResource && topic != null && snapshot != null) {
        AddResourceDialog(
            snapshot = snapshot!!,
            topic = topic!!,
            onDismiss = { showAddResource = false },
            onSave = { type, title, url, units, estimated ->
                vm.addResource(type, title, url, units, estimated) { showAddResource = false }
            },
        )
    }
    val update = updateTarget
    if (update != null) {
        UpdateResourceDialog(
            resource = update,
            onDismiss = { updateTarget = null },
            onSave = { position, minutes, note ->
                vm.updateResourcePosition(update, position, minutes, note)
                updateTarget = null
            },
        )
    }
    val videoEdit = videoEditTarget
    if (videoEdit != null) {
        EditVideoDialog(
            video = videoEdit,
            onDismiss = { videoEditTarget = null },
            onSave = { title, duration, watched, completed ->
                vm.updateVideo(videoEdit, title, duration, watched, completed)
                videoEditTarget = null
            },
        )
    }
    val videoDelete = deleteVideoTarget
    if (videoDelete != null) {
        ConfirmDialog(
            title = "Remove video?",
            message = "${videoDelete.title} will be removed from the playlist. Logged study time and mastery are not changed.",
            onConfirm = {
                vm.deleteVideo(videoDelete)
                deleteVideoTarget = null
            },
            onDismiss = { deleteVideoTarget = null },
        )
    }
    if (showDelete && topic != null) {
        ConfirmDialog(
            title = "Delete ${topic!!.name}?",
            message = "The topic is removed from the active syllabus and future plans. Logged sessions and resources stay in the backup data.",
            onConfirm = { vm.deleteTopic(onDeleted) },
            onDismiss = { showDelete = false },
        )
    }
    val reader = pdfReader
    if (reader != null) {
        PdfReaderDialog(uri = reader.first, title = reader.second, onClose = { pdfReader = null })
    }
}

@Composable
private fun TopicHeaderCard(
    topic: TopicEntity,
    subjectName: String,
    progress: TopicProgress,
    mastery: MasterySummary,
) {
    SectionCard(
        title = subjectName,
        subtitle = "Target ${Dates.parse(topic.targetCompletionDate)?.let { Dates.pretty(it) } ?: "by the end of the project"}",
        trailing = { Pill(Priority.from(topic.priority).label, color = if (topic.priority == 1) Semantic.overdue else MaterialTheme.colorScheme.secondary) },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusPill(progress.status)
            if (mastery.isMastered) Pill("Mastered", Semantic.done, filled = true)
            if (progress.inactivityWarning) Pill("Check-in due", Semantic.warning)
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("Planned", Dates.formatHours(progress.plannedHours), modifier = Modifier.weight(1f))
            StatTile("Logged", Dates.formatHours(progress.actualHours), accent = Semantic.done, modifier = Modifier.weight(1f))
            StatTile("Left", Dates.formatHours(progress.remainingHours), accent = Semantic.warning, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        ProgressLine(
            label = "Total hours",
            progress = progress.completionPct,
            valueText = "${progress.completionPct.roundToInt()}%",
        )
        Spacer(Modifier.height(8.dp))
        ProgressLine(
            label = "Learning",
            progress = if (progress.learningTarget > 0) (progress.actualLearningHours / progress.learningTarget * 100.0).coerceAtMost(100.0) else 0.0,
            valueText = "${Dates.formatHours(progress.actualLearningHours)} / ${Dates.formatHours(progress.learningTarget)}",
            color = MaterialTheme.colorScheme.secondary,
        )
        Spacer(Modifier.height(8.dp))
        ProgressLine(
            label = "Practice",
            progress = if (progress.practiceTarget > 0) (progress.actualPracticeHours / progress.practiceTarget * 100.0).coerceAtMost(100.0) else 0.0,
            valueText = "${Dates.formatHours(progress.actualPracticeHours)} / ${Dates.formatHours(progress.practiceTarget)}",
            color = MaterialTheme.colorScheme.tertiary,
        )
        Spacer(Modifier.height(8.dp))
        ProgressLine(
            label = "Revision",
            progress = if (progress.revisionTarget > 0) (progress.actualRevisionHours / progress.revisionTarget * 100.0).coerceAtMost(100.0) else 0.0,
            valueText = "${Dates.formatHours(progress.actualRevisionHours)} / ${Dates.formatHours(progress.revisionTarget)}",
            color = Semantic.warning,
        )
        Spacer(Modifier.height(10.dp))
        KeyValueRow("Question accuracy", progress.accuracyPct?.let { "${it.roundToInt()}%" } ?: "No questions logged")
        KeyValueRow("Last studied", progress.lastStudiedDate?.let { "${Dates.pretty(it)} (${progress.daysSinceLastStudy}d ago)" } ?: "Not started")
        KeyValueRow("Resource position", progress.resourceCompletionPct?.let { "${it.roundToInt()}%" } ?: "No tracked resource")
    }
}

@Composable
private fun ResumeCard(
    snapshot: ProjectSnapshot,
    resources: List<StudyResourceEntity>,
    onUpdate: (StudyResourceEntity) -> Unit,
) {
    val resume = resources.filter { !it.isCompleted }
        .maxByOrNull { it.lastAccessAt ?: 0L }
        ?: resources.firstOrNull { !it.isCompleted }
        ?: resources.first()
    val fraction = resourceFraction(resume)
    SectionCard(
        title = "Continue where you left off",
        subtitle = resume.title,
    ) {
        MiniBar(
            label = resume.type.lowercase().replaceFirstChar { it.uppercase() },
            value = resourcePositionText(resume),
            fraction = fraction,
            color = MaterialTheme.colorScheme.secondary,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            if (resume.isCompleted) "Completed. Revisit it for revision if useful."
            else "About ${((1.0 - fraction) * 100).roundToInt()}% of this resource remains.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onUpdate(resume) }) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Update position")
            }
        }
    }
}

@Composable
private fun TopicVideosCard(
    snapshot: ProjectSnapshot,
    videos: List<VideoItemEntity>,
    onEdit: (VideoItemEntity) -> Unit,
    onDelete: (VideoItemEntity) -> Unit,
    onOpen: (String) -> Unit,
) {
    val completedCount = videos.count { it.isCompleted }
    val totalMinutes = videos.sumOf { it.durationMinutes }
    val watchedMinutes = videos.sumOf { it.watchedMinutes }
    val nextVideo = videos.firstOrNull { !it.isCompleted }
    SectionCard(
        title = "Topic videos",
        subtitle = if (totalMinutes > 0) {
            "${Dates.formatMinutes(watchedMinutes.roundToInt())} / ${Dates.formatMinutes(totalMinutes.roundToInt())} watched"
        } else {
            "${videos.size} item(s)"
        },
    ) {
        ProgressLine(
            label = "Content progress",
            progress = if (totalMinutes > 0) watchedMinutes / totalMinutes * 100.0 else 0.0,
            valueText = "$completedCount/${videos.size}",
        )
        if (nextVideo != null) {
            Spacer(Modifier.height(8.dp))
            InfoBanner(
                title = "Next video",
                text = "${nextVideo.title} — resume at ${formatVideoPosition(nextVideo)}",
                tone = BannerTone.INFO,
            )
        }
        Spacer(Modifier.height(8.dp))
        videos.forEach { video ->
            if (video != videos.first()) HorizontalDivider()
            val playlist = snapshot.resource(video.resourceId)
            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.PlayCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(video.title, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            buildString {
                                append(playlist?.title ?: "Playlist")
                                append(" · ${formatVideoPosition(video)}")
                                if (video.isCompleted) append(" · completed")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (video.durationMinutes > 0) {
                    Spacer(Modifier.height(4.dp))
                    MiniBar(
                        label = "",
                        value = videoProgressText(video),
                        fraction = (video.watchedMinutes / video.durationMinutes).toFloat().coerceIn(0f, 1f),
                        color = if (video.isCompleted) Semantic.done else MaterialTheme.colorScheme.secondary,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { onEdit(video) }) { Text("Edit") }
                    if (!video.url.isNullOrBlank()) {
                        TextButton(onClick = { onOpen(video.url!!) }) { Text("Open") }
                    }
                    IconButton(onClick = { onDelete(video) }) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = "Remove ${video.title}",
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditVideoDialog(
    video: VideoItemEntity,
    onDismiss: () -> Unit,
    onSave: (String, Double, Double, Boolean) -> Unit,
) {
    var title by remember(video) { mutableStateOf(video.title) }
    var duration by remember(video) { mutableStateOf(formatNumber(video.durationMinutes)) }
    var watched by remember(video) { mutableStateOf(formatNumber(video.watchedMinutes)) }
    var completed by remember(video) { mutableStateOf(video.isCompleted) }
    var error by remember { mutableStateOf<String?>(null) }
    val parsedDuration = duration.toDoubleOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit video progress") },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Video title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                NumberField(
                    label = "Duration (minutes)",
                    value = duration,
                    onValue = {
                        duration = it
                        completed = false
                    },
                    suffix = "min",
                )
                NumberField(
                    label = "Watched position (minutes)",
                    value = watched,
                    onValue = { watched = it },
                    suffix = "min",
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = completed, onCheckedChange = { completed = it })
                    Text("Mark video completed", style = MaterialTheme.typography.bodySmall)
                }
                if (parsedDuration != null && parsedDuration > 0) {
                    TextButton(onClick = {
                        watched = formatNumber(parsedDuration)
                        completed = true
                    }) { Text("Mark as complete") }
                }
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                InfoBanner(
                    "This records where you reached in the video. Actual study minutes still come from logged sessions.",
                    tone = BannerTone.INFO,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val durationValue = duration.toDoubleOrNull()
                val watchedValue = watched.toDoubleOrNull() ?: 0.0
                when {
                    title.isBlank() -> error = "Enter a video title."
                    durationValue == null || durationValue < 0 -> error = "Enter a valid duration."
                    durationValue > 0 && watchedValue > durationValue + 0.001 -> error = "Watched minutes cannot exceed duration."
                    else -> onSave(title, durationValue, watchedValue, completed)
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun MasteryCard(
    mastery: MasterySummary,
    onStatus: (Long, MasteryStatus) -> Unit,
) {
    SectionCard(
        title = "Mastery cycles",
        subtitle = mastery.templateName,
        trailing = { Pill("${mastery.completedRequired}/${mastery.requiredCount}") },
    ) {
        if (mastery.steps.isEmpty()) {
            Text(
                "No mastery steps are configured. Add a template in setup or settings.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            ProgressLine(
                label = "Required steps",
                progress = if (mastery.requiredCount > 0) mastery.completedRequired.toDouble() / mastery.requiredCount * 100.0 else 0.0,
                valueText = if (mastery.isMastered) "Mastered" else "${mastery.completedRequired}/${mastery.requiredCount}",
                color = if (mastery.isMastered) Semantic.done else MaterialTheme.colorScheme.secondary,
            )
            Spacer(Modifier.height(10.dp))
            mastery.steps.forEachIndexed { index, step ->
                if (index > 0) HorizontalDivider(Modifier.padding(vertical = 6.dp))
                val current = MasteryStatus.from(
                    mastery.progressByStep[step.id]?.status ?: MasteryStatus.NOT_STARTED.name,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(step.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    if (!step.isRequired) Pill("Optional")
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    MasteryStatus.entries.forEach { status ->
                        FilterChip(
                            selected = current == status,
                            onClick = { onStatus(step.id, status) },
                            label = { Text(status.label) },
                        )
                    }
                }
            }
            if (mastery.progressByStep.values.any { it.questionsAttempted > 0 }) {
                Spacer(Modifier.height(8.dp))
                val attempted = mastery.progressByStep.values.sumOf { it.questionsAttempted }
                val correct = mastery.progressByStep.values.sumOf { it.questionsCorrect }
                Text(
                    "Mastery questions: $correct/$attempted correct",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ResourcesCard(
    snapshot: ProjectSnapshot,
    resources: List<StudyResourceEntity>,
    menuId: Long?,
    onMenu: (Long?) -> Unit,
    onAdd: () -> Unit,
    onUpdate: (StudyResourceEntity) -> Unit,
    onOpen: (StudyResourceEntity) -> Unit,
    onAttach: (StudyResourceEntity) -> Unit,
    onDelete: (StudyResourceEntity) -> Unit,
) {
    SectionCard(
        title = "Resources",
        subtitle = if (resources.isEmpty()) "None linked" else "${resources.size} linked",
        trailing = {
            IconButton(onClick = onAdd) {
                Icon(Icons.Filled.Add, contentDescription = "Add resource")
            }
        },
    ) {
        if (resources.isEmpty()) {
            Text(
                "Add a video, playlist, book, PDF or notes to track where you reached.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                resources.forEachIndexed { index, resource ->
                    if (index > 0) HorizontalDivider()
                    val fraction = resourceFraction(resource)
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                resourceIcon(resource.type),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.secondary,
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    resource.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${resource.type.lowercase().replaceFirstChar { it.uppercase() }} · ${resourcePositionText(resource)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (resource.isCompleted) {
                                Pill("Done", Semantic.done)
                            }
                            Box {
                                IconButton(onClick = { onMenu(resource.id) }) {
                                    Icon(Icons.Filled.MoreVert, contentDescription = "Resource actions", modifier = Modifier.size(18.dp))
                                }
                                DropdownMenu(
                                    expanded = menuId == resource.id,
                                    onDismissRequest = { onMenu(null) },
                                ) {
                                    if (resource.type == "PDF") {
                                        DropdownMenuItem(
                                            text = { Text(if (resource.url == null) "Attach PDF file" else "Replace PDF file") },
                                            onClick = {
                                                onMenu(null)
                                                onAttach(resource)
                                            },
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("Delete resource") },
                                        leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                                        onClick = {
                                            onMenu(null)
                                            onDelete(resource)
                                        },
                                    )
                                }
                            }
                        }
                        if (resource.totalUnits > 0) {
                            MiniBar(
                                label = "",
                                value = "${(fraction * 100).roundToInt()}%",
                                fraction = fraction,
                                color = if (resource.isCompleted) Semantic.done else MaterialTheme.colorScheme.secondary,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { onUpdate(resource) }) { Text("Update") }
                            val openable = !resource.url.isNullOrBlank()
                            val readable = resource.type == "PDF" && openable &&
                                (resource.url!!.startsWith("content://") || resource.url!!.startsWith("file://"))
                            if (readable) {
                                TextButton(onClick = { onOpen(resource) }) { Text("Read PDF") }
                            } else if (openable) {
                                TextButton(onClick = { onOpen(resource) }) { Text("Open") }
                            }
                            if (resource.type == "PDF" && resource.url == null) {
                                TextButton(onClick = { onAttach(resource) }) { Text("Attach file") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubtopicsCard(
    subtopics: List<SubtopicEntity>,
    onToggle: (SubtopicEntity) -> Unit,
    onDelete: (SubtopicEntity) -> Unit,
    onAdd: () -> Unit,
) {
    val done = subtopics.count { it.isCompleted }
    SectionCard(
        title = "Subtopics",
        subtitle = if (subtopics.isEmpty()) "None yet" else "$done of ${subtopics.size} complete",
        trailing = {
            IconButton(onClick = onAdd) {
                Icon(Icons.Filled.Add, contentDescription = "Add subtopic")
            }
        },
    ) {
        if (subtopics.isEmpty()) {
            Text(
                "Break this topic into smaller pieces if it helps you track progress.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            subtopics.forEach { subtopic ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = subtopic.isCompleted, onCheckedChange = { onToggle(subtopic) })
                    Text(
                        subtopic.name,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    if (subtopic.estimatedHours > 0) {
                        Text(
                            Dates.formatHours(subtopic.estimatedHours),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { onDelete(subtopic) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete subtopic", modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SessionsCard(snapshot: ProjectSnapshot, sessions: List<com.preppilot.app.data.db.StudySessionEntity>) {
    SectionCard(
        title = "Session history",
        subtitle = "${sessions.size} session(s) for this topic",
    ) {
        if (sessions.isEmpty()) {
            Text(
                "No study time logged yet. Use the Study tab or a plan block to record a session.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            sessions.take(10).forEachIndexed { index, session ->
                if (index > 0) HorizontalDivider()
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            Dates.parse(session.date)?.let { Dates.pretty(it) } ?: session.date,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            buildString {
                                append(snapshot.activityType(session.activityTypeId)?.name ?: "Study")
                                if (session.questionsAttempted > 0) {
                                    append(" · ${session.questionsCorrect}/${session.questionsAttempted} correct")
                                }
                                if (session.notes.isNotBlank()) append(" · ${session.notes}")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        Dates.formatMinutes(session.actualMinutes),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (session.status == "SKIPPED") MaterialTheme.colorScheme.onSurfaceVariant else Semantic.done,
                    )
                }
            }
        }
    }
}

@Composable
private fun EditTopicDialog(
    topic: TopicEntity,
    onDismiss: () -> Unit,
    onSave: (String, Double, Int, LocalDate?, String) -> Unit,
) {
    var name by remember(topic) { mutableStateOf(topic.name) }
    var hours by remember(topic) { mutableStateOf(topic.estimatedHours.toString()) }
    var priority by remember(topic) { mutableStateOf(Priority.from(topic.priority)) }
    var target by remember(topic) { mutableStateOf(Dates.parse(topic.targetCompletionDate)) }
    var notes by remember(topic) { mutableStateOf(topic.notes) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit topic") },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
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
                DateField(label = "Target completion (optional)", date = target, onDate = { target = it })
                if (target != null) {
                    TextButton(onClick = { target = null }) { Text("Clear target date") }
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
                val parsed = hours.toDoubleOrNull()
                if (name.isBlank()) error = "Enter a topic name."
                else if (parsed == null || parsed <= 0) error = "Enter hours greater than zero."
                else onSave(name, parsed, priority.value, target, notes)
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun AddSubtopicDialog(
    onDismiss: () -> Unit,
    onSave: (String, Double) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var hours by remember { mutableStateOf("0.5") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a subtopic") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Subtopic name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                NumberField(
                    label = "Estimated hours (optional)",
                    value = hours,
                    onValue = { hours = it },
                    suffix = "h",
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isNotBlank()) onSave(name, hours.toDoubleOrNull() ?: 0.0)
            }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun AddResourceDialog(
    snapshot: ProjectSnapshot,
    topic: TopicEntity,
    onDismiss: () -> Unit,
    onSave: (String, String, String?, Double, Double?) -> Unit,
) {
    val context = LocalContext.current
    var type by remember { mutableStateOf(ResourceType.VIDEO) }
    var title by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var units by remember { mutableStateOf("0") }
    var estimated by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            type = ResourceType.PDF
            url = uri.toString()
            if (title.isBlank()) {
                title = uri.lastPathSegment?.substringAfterLast('/') ?: "PDF resource"
            }
        }
    }

    val unitLabel = type.totalUnitLabel

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a resource") },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SelectField(
                    label = "Type",
                    options = ResourceType.entries,
                    selected = type,
                    display = { it.label },
                    onSelect = { type = it },
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Link or file URI (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (type == ResourceType.PDF) {
                    OutlinedButton(onClick = { picker.launch(arrayOf("application/pdf")) }) {
                        Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Choose PDF file")
                    }
                }
                NumberField(
                    label = unitLabel,
                    value = units,
                    onValue = { units = it },
                    suffix = if (type.isTimeBased) "min" else null,
                )
                NumberField(
                    label = "Estimated study minutes (optional)",
                    value = estimated,
                    onValue = { estimated = it },
                    suffix = "min",
                    decimal = false,
                )
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                InfoBanner(
                    "Use the setup resource step for whole-subject playlists with per-topic videos. Position is tracked separately from study time.",
                    tone = BannerTone.INFO,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val parsedUnits = units.toDoubleOrNull() ?: 0.0
                if (title.isBlank()) error = "Enter a resource title."
                else if (parsedUnits < 0) error = "Units cannot be negative."
                else onSave(
                    type.name,
                    title,
                    url.takeIf { it.isNotBlank() },
                    parsedUnits,
                    estimated.toDoubleOrNull(),
                )
            }) { Text("Add resource") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun UpdateResourceDialog(
    resource: StudyResourceEntity,
    onDismiss: () -> Unit,
    onSave: (Double, Int, String) -> Unit,
) {
    var position by remember(resource) { mutableStateOf(formatNumber(resource.currentUnit)) }
    var minutes by remember(resource) { mutableStateOf("0") }
    var note by remember(resource) { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val unit = ResourceType.from(resource.type).progressUnit

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Update position") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "${resource.title} · reached ${formatNumber(resource.currentUnit)} of ${formatNumber(resource.totalUnits)} $unit",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                NumberField(
                    label = "New position ($unit)",
                    value = position,
                    onValue = { position = it },
                )
                if (resource.totalUnits > 0) {
                    TextButton(onClick = { position = formatNumber(resource.totalUnits) }) {
                        Text("Mark as complete")
                    }
                }
                NumberField(
                    label = "Minutes spent this time (optional)",
                    value = minutes,
                    onValue = { minutes = it },
                    suffix = "min",
                    decimal = false,
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Note (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                InfoBanner(
                    "This changes only the content position. Use the Study tab to record actual study minutes.",
                    tone = BannerTone.INFO,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val parsed = position.toDoubleOrNull()
                if (parsed == null || parsed < 0) {
                    error = "Enter a valid position."
                } else {
                    onSave(parsed, minutes.toIntOrNull()?.coerceAtLeast(0) ?: 0, note)
                }
            }) { Text("Save position") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun resourceFraction(resource: StudyResourceEntity): Float {
    if (resource.isCompleted) return 1f
    if (resource.totalUnits <= 0) return 0f
    return (resource.currentUnit / resource.totalUnits).toFloat().coerceIn(0f, 1f)
}

private fun resourcePositionText(resource: StudyResourceEntity): String {
    val unit = ResourceType.from(resource.type).progressUnit
    return if (resource.totalUnits > 0) {
        "${formatNumber(resource.currentUnit)} / ${formatNumber(resource.totalUnits)} $unit"
    } else {
        if (resource.isCompleted) "Complete" else "No length set"
    }
}

private fun formatNumber(value: Double): String =
    if (kotlin.math.abs(value - value.roundToInt()) < 0.01) value.roundToInt().toString()
    else String.format(java.util.Locale.US, "%.1f", value)

private fun formatVideoPosition(video: VideoItemEntity): String {
    if (video.durationMinutes <= 0) {
        return if (video.isCompleted) "Completed" else "No duration set"
    }
    return "${Dates.formatMinutes(video.watchedMinutes.roundToInt())} / ${Dates.formatMinutes(video.durationMinutes.roundToInt())}"
}

private fun videoProgressText(video: VideoItemEntity): String {
    if (video.durationMinutes <= 0) return if (video.isCompleted) "100%" else "0%"
    return "${(video.watchedMinutes / video.durationMinutes * 100).roundToInt()}%"
}

private fun resourceIcon(type: String) = when {
    ResourceType.from(type).isTimeBased -> Icons.Filled.PlayCircle
    ResourceType.from(type) == ResourceType.PDF -> Icons.Filled.PictureAsPdf
    ResourceType.from(type) in setOf(ResourceType.TEXTBOOK, ResourceType.REFERENCE_BOOK, ResourceType.EBOOK) -> Icons.Filled.MenuBook
    else -> Icons.Filled.Article
}
