package com.preppilot.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.preppilot.app.domain.ProjectSnapshot
import com.preppilot.app.domain.ResourceType
import com.preppilot.app.domain.syllabusimport.SyllabusCountRange
import com.preppilot.app.domain.syllabusimport.SyllabusExam
import com.preppilot.app.domain.syllabusimport.SyllabusImportDocument
import com.preppilot.app.domain.syllabusimport.SyllabusImportEditor
import com.preppilot.app.domain.syllabusimport.SyllabusMarksRange
import com.preppilot.app.domain.syllabusimport.SyllabusPlaylistItem
import com.preppilot.app.domain.syllabusimport.SyllabusResource
import com.preppilot.app.domain.syllabusimport.SyllabusSection
import com.preppilot.app.domain.syllabusimport.SyllabusSource
import com.preppilot.app.domain.syllabusimport.SyllabusStage
import com.preppilot.app.domain.syllabusimport.SyllabusSubtopic
import com.preppilot.app.domain.syllabusimport.SyllabusTopic
import com.preppilot.app.ui.components.SelectField

/** A pure edit applied to the draft by the ViewModel. */
internal data class ReviewEdit(
    val transform: (SyllabusImportDocument) -> SyllabusImportDocument,
    val structural: Boolean = true,
    /** Existing topics need an explicit hours override; new topics carry the value. */
    val hours: Pair<String, Double>? = null,
)

internal sealed interface ReviewEditorTarget {
    data object Exam : ReviewEditorTarget
    data class Source(val existing: SyllabusSource?) : ReviewEditorTarget
    data class Stage(val existing: SyllabusStage?) : ReviewEditorTarget
    data class Section(val stageId: String, val existing: SyllabusSection?) : ReviewEditorTarget
    data class Topic(val sectionId: String, val existing: SyllabusTopic?) : ReviewEditorTarget
    data class Subtopic(val topicId: String, val existing: SyllabusSubtopic?) : ReviewEditorTarget
    data class Resource(val existing: SyllabusResource?) : ReviewEditorTarget
    data class PlaylistItem(val resourceId: String, val existing: SyllabusPlaylistItem?) :
        ReviewEditorTarget
}

@Composable
internal fun ReviewEditorDialog(
    target: ReviewEditorTarget,
    document: SyllabusImportDocument,
    snapshot: ProjectSnapshot?,
    hoursOverrides: Map<String, Double>,
    onDismiss: () -> Unit,
    onApply: (ReviewEdit) -> Unit,
) {
    when (target) {
        ReviewEditorTarget.Exam -> ExamEditor(document, onDismiss, onApply)
        is ReviewEditorTarget.Source -> SourceEditor(document, target.existing, onDismiss, onApply)
        is ReviewEditorTarget.Stage -> StageEditor(document, target.existing, onDismiss, onApply)
        is ReviewEditorTarget.Section -> SectionEditor(
            document, target.stageId, target.existing, onDismiss, onApply,
        )
        is ReviewEditorTarget.Topic -> TopicEditor(
            document, target.sectionId, target.existing, onDismiss, onApply,
        )
        is ReviewEditorTarget.Subtopic -> SubtopicEditor(
            document, target.topicId, target.existing, onDismiss, onApply,
        )
        is ReviewEditorTarget.Resource -> ResourceEditor(
            document, target.existing, snapshot, onDismiss, onApply,
        )
        is ReviewEditorTarget.PlaylistItem -> PlaylistItemEditor(
            document, target.resourceId, target.existing, onDismiss, onApply,
        )
    }
}

// ----------------------------------------------------------------- exam

@Composable
private fun ExamEditor(
    document: SyllabusImportDocument,
    onDismiss: () -> Unit,
    onApply: (ReviewEdit) -> Unit,
) {
    val exam = document.exam
    var examName by remember { mutableStateOf(exam.examName) }
    var conductingBody by remember { mutableStateOf(exam.conductingBody.orEmpty()) }
    var targetPost by remember { mutableStateOf(exam.targetPost.orEmpty()) }
    var examYear by remember { mutableStateOf(exam.examYear.orEmpty()) }
    var language by remember { mutableStateOf(exam.language.orEmpty()) }
    var examDate by remember { mutableStateOf(exam.examDate.orEmpty()) }
    var notificationUrl by remember { mutableStateOf(exam.notificationUrl.orEmpty()) }
    var official by remember { mutableStateOf(exam.officialSourceAvailable) }
    var methodology by remember { mutableStateOf(exam.researchMethodology.orEmpty()) }
    var confidence by remember { mutableStateOf(exam.confidence.orEmpty()) }
    var notes by remember { mutableStateOf(exam.notes.orEmpty()) }

    EditorDialog(
        title = "Exam",
        subtitle = "Key ${exam.examId}",
        saveEnabled = examName.isNotBlank(),
        onDismiss = onDismiss,
        onSave = {
            val updated = exam.copy(
                examName = examName.trim(),
                conductingBody = conductingBody.clean(),
                targetPost = targetPost.clean(),
                examYear = examYear.clean(),
                language = language.clean(),
                examDate = examDate.clean(),
                notificationUrl = notificationUrl.clean(),
                officialSourceAvailable = official,
                researchMethodology = methodology.clean(),
                confidence = confidence.clean(),
                notes = notes.clean(),
            )
            onApply(ReviewEdit({ doc -> SyllabusImportEditor.updateExam(doc, updated) }))
        },
    ) {
        BasicField("Exam name", examName, { examName = it }, required = true)
        BasicField("Conducting body", conductingBody, { conductingBody = it })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BoxColumn(Modifier.weight(1f)) {
                BasicField("Target post", targetPost, { targetPost = it })
            }
            BoxColumn(Modifier.weight(1f)) {
                BasicField("Exam year", examYear, { examYear = it })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BoxColumn(Modifier.weight(1f)) {
                BasicField("Language", language, { language = it })
            }
            BoxColumn(Modifier.weight(1f)) {
                BasicField("Exam date", examDate, { examDate = it }, placeholder = "YYYY-MM-DD")
            }
        }
        BasicField(
            "Notification link or reference",
            notificationUrl,
            { notificationUrl = it },
            placeholder = "https://… or a document name",
        )
        ToggleRow(
            "An official source is available",
            official,
            { official = it },
            help = "The AI reports this, not PrepPilot.",
        )
        BasicField("Research methodology", methodology, { methodology = it }, multiline = true)
        ConfidencePicker(confidence) { confidence = it }
        BasicField("Notes", notes, { notes = it }, multiline = true)
        Hint("Fields left blank are treated as unknown; the commit never wipes saved data.")
    }
}

// ----------------------------------------------------------------- source

@Composable
private fun SourceEditor(
    document: SyllabusImportDocument,
    existing: SyllabusSource?,
    onDismiss: () -> Unit,
    onApply: (ReviewEdit) -> Unit,
) {
    var title by remember { mutableStateOf(existing?.title.orEmpty()) }
    var sourceType by remember { mutableStateOf(existing?.sourceType ?: "official_website") }
    var publisher by remember { mutableStateOf(existing?.publisher.orEmpty()) }
    var url by remember { mutableStateOf(existing?.url.orEmpty()) }
    var publicationDate by remember { mutableStateOf(existing?.publicationDate.orEmpty()) }
    var relevantSection by remember { mutableStateOf(existing?.relevantSection.orEmpty()) }
    var reliability by remember { mutableStateOf(existing?.reliability ?: "medium") }
    val typeOptions = remember(sourceType) {
        (sourceTypes + sourceType).distinct().filter { it.isNotBlank() }
    }

    EditorDialog(
        title = if (existing == null) "Add source" else "Edit source",
        subtitle = existing?.let { "Key ${it.sourceId}" },
        saveEnabled = title.isNotBlank() && sourceType.isNotBlank(),
        onDismiss = onDismiss,
        onSave = {
            val updated = SyllabusSource(
                sourceId = existing?.sourceId.orEmpty(),
                title = title.trim(),
                sourceType = sourceType.trim(),
                publisher = publisher.clean(),
                url = url.clean(),
                publicationDate = publicationDate.clean(),
                relevantSection = relevantSection.clean(),
                reliability = reliability.clean(),
            )
            onApply(
                ReviewEdit({ doc ->
                    if (existing == null) {
                        SyllabusImportEditor.addSource(doc, updated)
                    } else {
                        SyllabusImportEditor.updateSource(doc, updated)
                    }
                }),
            )
        },
    ) {
        BasicField("Title", title, { title = it }, required = true)
        SelectField(
            label = "Source type",
            options = typeOptions,
            selected = sourceType,
            display = { it.replace('_', ' ') },
            onSelect = { sourceType = it },
        )
        BasicField("Publisher", publisher, { publisher = it })
        BasicField("Link or reference", url, { url = it })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BoxColumn(Modifier.weight(1f)) {
                BasicField(
                    "Published",
                    publicationDate,
                    { publicationDate = it },
                    placeholder = "YYYY-MM-DD",
                )
            }
            BoxColumn(Modifier.weight(1f)) {
                SelectField(
                    label = "Reliability",
                    options = listOf("high", "medium", "low", "unknown"),
                    selected = reliability,
                    display = { it.replaceFirstChar { c -> c.uppercase() } },
                    onSelect = { reliability = it },
                )
            }
        }
        BasicField(
            "Relevant section",
            relevantSection,
            { relevantSection = it },
            placeholder = "e.g. General Studies Paper I",
        )
    }
}

// ----------------------------------------------------------------- stage

@Composable
private fun StageEditor(
    document: SyllabusImportDocument,
    existing: SyllabusStage?,
    onDismiss: () -> Unit,
    onApply: (ReviewEdit) -> Unit,
) {
    var name by remember { mutableStateOf(existing?.stageName.orEmpty()) }
    var examDate by remember { mutableStateOf(existing?.examDate.orEmpty()) }
    var deadline by remember { mutableStateOf(existing?.preparationDeadline.orEmpty()) }
    var questions by remember { mutableStateOf(existing?.totalQuestions?.toString().orEmpty()) }
    var duration by remember { mutableStateOf(existing?.durationMinutes?.toString().orEmpty()) }
    var maxMarks by remember { mutableStateOf(existing?.maxMarks?.cleanNumber().orEmpty()) }
    var perCorrect by remember { mutableStateOf(existing?.marksPerCorrect?.cleanNumber().orEmpty()) }
    var negative by remember { mutableStateOf(existing?.negativeMarking?.cleanNumber().orEmpty()) }

    EditorDialog(
        title = if (existing == null) "Add stage" else "Edit stage",
        subtitle = existing?.let { "Key ${it.stageId}" },
        saveEnabled = name.isNotBlank(),
        onDismiss = onDismiss,
        onSave = {
            val updated = (existing ?: blankStage()).copy(
                stageName = name.trim(),
                examDate = examDate.clean(),
                preparationDeadline = deadline.clean(),
                totalQuestions = questions.toIntOrNull(),
                durationMinutes = duration.toIntOrNull(),
                maxMarks = maxMarks.toDoubleOrNull(),
                marksPerCorrect = perCorrect.toDoubleOrNull(),
                negativeMarking = negative.toDoubleOrNull(),
            )
            onApply(
                ReviewEdit({ doc ->
                    if (existing == null) {
                        SyllabusImportEditor.addStage(doc, updated)
                    } else {
                        SyllabusImportEditor.updateStage(doc, updated)
                    }
                }),
            )
        },
    ) {
        BasicField("Stage name", name, { name = it }, required = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BoxColumn(Modifier.weight(1f)) {
                BasicField("Exam date", examDate, { examDate = it }, placeholder = "YYYY-MM-DD")
            }
            BoxColumn(Modifier.weight(1f)) {
                BasicField(
                    "Preparation deadline",
                    deadline,
                    { deadline = it },
                    placeholder = "YYYY-MM-DD",
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BoxColumn(Modifier.weight(1f)) {
                NumericField("Total questions", questions, { questions = it })
            }
            BoxColumn(Modifier.weight(1f)) {
                NumericField("Duration (min)", duration, { duration = it })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BoxColumn(Modifier.weight(1f)) {
                NumericField("Maximum marks", maxMarks, { maxMarks = it }, decimal = true)
            }
            BoxColumn(Modifier.weight(1f)) {
                NumericField("Marks per correct", perCorrect, { perCorrect = it }, decimal = true)
            }
        }
        NumericField("Negative marking", negative, { negative = it }, decimal = true)
        Hint("Negative marking is a positive penalty value, e.g. 0.25.")
    }
}

// ----------------------------------------------------------------- section

@Composable
private fun SectionEditor(
    document: SyllabusImportDocument,
    stageId: String,
    existing: SyllabusSection?,
    onDismiss: () -> Unit,
    onApply: (ReviewEdit) -> Unit,
) {
    var name by remember { mutableStateOf(existing?.sectionName.orEmpty()) }
    var priority by remember { mutableStateOf(existing?.priority ?: 2) }
    var mandatory by remember { mutableStateOf(existing?.mandatory ?: false) }
    var included by remember { mutableStateOf(existing?.included ?: true) }
    var questionCount by remember { mutableStateOf(existing?.questionCount) }
    var marks by remember { mutableStateOf(existing?.marks) }
    var weightage by remember {
        mutableStateOf(existing?.weightagePercent?.cleanNumber().orEmpty())
    }
    var basis by remember { mutableStateOf(existing?.weightageBasis.orEmpty()) }
    var confidence by remember { mutableStateOf(existing?.weightageConfidence.orEmpty()) }
    var notes by remember { mutableStateOf(existing?.notes.orEmpty()) }

    EditorDialog(
        title = if (existing == null) "Add subject" else "Edit subject",
        subtitle = existing?.let { "Key ${it.sectionId}" },
        saveEnabled = name.isNotBlank(),
        onDismiss = onDismiss,
        onSave = {
            val updated = (existing ?: blankSection()).copy(
                sectionName = name.trim(),
                priority = priority,
                mandatory = mandatory,
                included = included,
                questionCount = questionCount.cleaned(),
                marks = marks.cleaned(),
                weightagePercent = weightage.toDoubleOrNull(),
                weightageBasis = basis.clean(),
                weightageConfidence = confidence.clean(),
                notes = notes.clean(),
            )
            onApply(
                ReviewEdit({ doc ->
                    if (existing == null) {
                        SyllabusImportEditor.addSection(doc, stageId, updated)
                    } else {
                        SyllabusImportEditor.updateSection(doc, updated)
                    }
                }),
            )
        },
    ) {
        BasicField("Subject name", name, { name = it }, required = true)
        PriorityPicker(priority) { priority = it }
        ToggleRow("Mandatory", mandatory, { mandatory = it })
        ToggleRow(
            "Include in the plan",
            included,
            { included = it },
            help = "Excluded records are still imported, but the planner skips them.",
        )
        CountRangeFields("Questions", questionCount) { questionCount = it }
        MarksRangeFields("Marks", marks) { marks = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BoxColumn(Modifier.weight(1f)) {
                NumericField("Weightage %", weightage, { weightage = it }, decimal = true)
            }
            BoxColumn(Modifier.weight(1f)) {
                ConfidencePicker(confidence) { confidence = it }
            }
        }
        BasicField("Weightage basis", basis, { basis = it }, multiline = true)
        BasicField("Notes", notes, { notes = it }, multiline = true)
    }
}

// ----------------------------------------------------------------- topic

@Composable
private fun TopicEditor(
    document: SyllabusImportDocument,
    sectionId: String,
    existing: SyllabusTopic?,
    onDismiss: () -> Unit,
    onApply: (ReviewEdit) -> Unit,
) {
    var name by remember { mutableStateOf(existing?.topicName.orEmpty()) }
    var priority by remember { mutableStateOf(existing?.priority ?: 2) }
    var difficulty by remember { mutableStateOf(existing?.difficulty ?: "MEDIUM") }
    var mandatory by remember { mutableStateOf(existing?.mandatory ?: false) }
    var included by remember { mutableStateOf(existing?.included ?: true) }
    var description by remember { mutableStateOf(existing?.description.orEmpty()) }
    var hours by remember {
        mutableStateOf(
            (existing?.estimatedHours ?: estimatedHoursFor(existing ?: blankTopic()))
                .cleanNumber(),
        )
    }
    var targetDate by remember { mutableStateOf(existing?.targetCompletionDate.orEmpty()) }
    var questionCount by remember { mutableStateOf(existing?.questionCount) }
    var marks by remember { mutableStateOf(existing?.marks) }
    var weightage by remember {
        mutableStateOf(existing?.weightagePercent?.cleanNumber().orEmpty())
    }
    var basis by remember { mutableStateOf(existing?.weightageBasis.orEmpty()) }
    var confidence by remember { mutableStateOf(existing?.weightageConfidence.orEmpty()) }
    var objectives by remember {
        mutableStateOf(existing?.learningObjectives?.joinToString("\n").orEmpty())
    }
    var prerequisites by remember { mutableStateOf(existing?.prerequisites.orEmpty()) }
    var sourceIds by remember { mutableStateOf(existing?.sourceIds.orEmpty()) }
    var notes by remember { mutableStateOf(existing?.notes.orEmpty()) }

    val allTopics = document.stages.flatMap { stage ->
        stage.sections.flatMap { section -> section.topics }
    }.filter { it.topicId != existing?.topicId }
    val sourceOptions = document.exam.sources.map { it.sourceId to it.title.ifBlank { it.sourceId } }
    val hoursValue = hours.toDoubleOrNull()

    EditorDialog(
        title = if (existing == null) "Add topic" else "Edit topic",
        subtitle = existing?.let { "Key ${it.topicId}" },
        saveEnabled = name.isNotBlank() && (hoursValue == null || hoursValue >= 0),
        onDismiss = onDismiss,
        onSave = {
            val updated = (existing ?: blankTopic()).copy(
                topicName = name.trim(),
                priority = priority,
                difficulty = difficulty.clean(),
                mandatory = mandatory,
                included = included,
                description = description.clean(),
                estimatedHours = hoursValue,
                targetCompletionDate = targetDate.clean(),
                questionCount = questionCount.cleaned(),
                marks = marks.cleaned(),
                weightagePercent = weightage.toDoubleOrNull(),
                weightageBasis = basis.clean(),
                weightageConfidence = confidence.clean(),
                learningObjectives = objectives.toLines(),
                prerequisites = prerequisites,
                sourceIds = sourceIds,
                notes = notes.clean(),
            )
            onApply(
                ReviewEdit(
                    transform = { doc ->
                        if (existing == null) {
                            SyllabusImportEditor.addTopic(doc, sectionId, updated)
                        } else {
                            SyllabusImportEditor.updateTopic(doc, updated)
                        }
                    },
                    hours = if (existing != null && hoursValue != null && hoursValue > 0) {
                        existing.topicId to hoursValue
                    } else {
                        null
                    },
                ),
            )
        },
    ) {
        BasicField("Topic name", name, { name = it }, required = true)
        PriorityPicker(priority) { priority = it }
        SelectField(
            label = "Difficulty",
            options = listOf("EASY", "MEDIUM", "HARD"),
            selected = difficulty,
            display = { it.lowercase().replaceFirstChar { c -> c.uppercase() } },
            onSelect = { difficulty = it },
        )
        ToggleRow("Mandatory", mandatory, { mandatory = it })
        ToggleRow("Include in the plan", included, { included = it })
        BasicField("Description", description, { description = it }, multiline = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BoxColumn(Modifier.weight(1f)) {
                NumericField("Estimated hours", hours, { hours = it }, decimal = true)
            }
            BoxColumn(Modifier.weight(1f)) {
                BasicField(
                    "Target date",
                    targetDate,
                    { targetDate = it },
                    placeholder = "YYYY-MM-DD",
                )
            }
        }
        Hint(
            "Suggested by the workload estimator: %.1f h. Existing saved hours are kept " +
                "unless you change this value.".format(
                    estimatedHoursFor(existing ?: blankTopic()),
                ),
        )
        CountRangeFields("Questions", questionCount) { questionCount = it }
        MarksRangeFields("Marks", marks) { marks = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BoxColumn(Modifier.weight(1f)) {
                NumericField("Weightage %", weightage, { weightage = it }, decimal = true)
            }
            BoxColumn(Modifier.weight(1f)) {
                ConfidencePicker(confidence) { confidence = it }
            }
        }
        BasicField("Weightage basis", basis, { basis = it }, multiline = true)
        MultiSelectField(
            label = "Learning objectives",
            helper = "One per line",
            simpleLines = true,
            value = objectives,
            onValue = { objectives = it },
        )
        MultiSelectField(
            label = "Prerequisites",
            helper = "${prerequisites.size} selected",
            options = allTopics.map { it.topicId to it.topicName },
            selected = prerequisites,
            onChange = { prerequisites = it },
        )
        MultiSelectField(
            label = "Source references",
            helper = "${sourceIds.size} selected",
            options = sourceOptions,
            selected = sourceIds,
            onChange = { sourceIds = it },
        )
        BasicField("Notes", notes, { notes = it }, multiline = true)
    }
}

// ----------------------------------------------------------------- subtopic

@Composable
private fun SubtopicEditor(
    document: SyllabusImportDocument,
    topicId: String,
    existing: SyllabusSubtopic?,
    onDismiss: () -> Unit,
    onApply: (ReviewEdit) -> Unit,
) {
    var name by remember { mutableStateOf(existing?.subtopicName.orEmpty()) }
    var difficulty by remember { mutableStateOf(existing?.difficulty ?: "MEDIUM") }
    var mandatory by remember { mutableStateOf(existing?.mandatory ?: false) }
    var included by remember { mutableStateOf(existing?.included ?: true) }
    var description by remember { mutableStateOf(existing?.description.orEmpty()) }
    var hours by remember { mutableStateOf(existing?.estimatedHours?.cleanNumber().orEmpty()) }
    var questionCount by remember { mutableStateOf(existing?.questionCount) }
    var marks by remember { mutableStateOf(existing?.marks) }
    var weightage by remember {
        mutableStateOf(existing?.weightagePercent?.cleanNumber().orEmpty())
    }
    var basis by remember { mutableStateOf(existing?.weightageBasis.orEmpty()) }
    var confidence by remember { mutableStateOf(existing?.weightageConfidence.orEmpty()) }
    var sourceIds by remember { mutableStateOf(existing?.sourceIds.orEmpty()) }
    var notes by remember { mutableStateOf(existing?.notes.orEmpty()) }
    val sourceOptions = document.exam.sources.map { it.sourceId to it.title.ifBlank { it.sourceId } }

    EditorDialog(
        title = if (existing == null) "Add subtopic" else "Edit subtopic",
        subtitle = existing?.let { "Key ${it.subtopicId}" },
        saveEnabled = name.isNotBlank(),
        onDismiss = onDismiss,
        onSave = {
            val updated = (existing ?: blankSubtopic()).copy(
                subtopicName = name.trim(),
                difficulty = difficulty.clean(),
                mandatory = mandatory,
                included = included,
                description = description.clean(),
                estimatedHours = hours.toDoubleOrNull(),
                questionCount = questionCount.cleaned(),
                marks = marks.cleaned(),
                weightagePercent = weightage.toDoubleOrNull(),
                weightageBasis = basis.clean(),
                weightageConfidence = confidence.clean(),
                sourceIds = sourceIds,
                notes = notes.clean(),
            )
            onApply(
                ReviewEdit({ doc ->
                    if (existing == null) {
                        SyllabusImportEditor.addSubtopic(doc, topicId, updated)
                    } else {
                        SyllabusImportEditor.updateSubtopic(doc, updated)
                    }
                }),
            )
        },
    ) {
        BasicField("Subtopic name", name, { name = it }, required = true)
        SelectField(
            label = "Difficulty",
            options = listOf("EASY", "MEDIUM", "HARD"),
            selected = difficulty,
            display = { it.lowercase().replaceFirstChar { c -> c.uppercase() } },
            onSelect = { difficulty = it },
        )
        ToggleRow("Mandatory", mandatory, { mandatory = it })
        ToggleRow("Include in the plan", included, { included = it })
        BasicField("Description", description, { description = it }, multiline = true)
        NumericField("Estimated hours", hours, { hours = it }, decimal = true)
        CountRangeFields("Questions", questionCount) { questionCount = it }
        MarksRangeFields("Marks", marks) { marks = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BoxColumn(Modifier.weight(1f)) {
                NumericField("Weightage %", weightage, { weightage = it }, decimal = true)
            }
            BoxColumn(Modifier.weight(1f)) {
                ConfidencePicker(confidence) { confidence = it }
            }
        }
        BasicField("Weightage basis", basis, { basis = it }, multiline = true)
        MultiSelectField(
            label = "Source references",
            helper = "${sourceIds.size} selected",
            options = sourceOptions,
            selected = sourceIds,
            onChange = { sourceIds = it },
        )
        BasicField("Notes", notes, { notes = it }, multiline = true)
    }
}

// ----------------------------------------------------------------- resource

private data class ResourceParent(
    val kind: String,
    val id: String,
    val label: String,
)

@Composable
private fun ResourceEditor(
    document: SyllabusImportDocument,
    existing: SyllabusResource?,
    snapshot: ProjectSnapshot?,
    onDismiss: () -> Unit,
    onApply: (ReviewEdit) -> Unit,
) {
    var title by remember { mutableStateOf(existing?.title.orEmpty()) }
    var type by remember {
        mutableStateOf(
            ResourceType.entries.firstOrNull {
                it.name.equals(existing?.resourceType, ignoreCase = true)
            } ?: ResourceType.VIDEO,
        )
    }
    var url by remember { mutableStateOf(existing?.url.orEmpty()) }
    var author by remember { mutableStateOf(existing?.author.orEmpty()) }
    var duration by remember {
        mutableStateOf(existing?.contentDurationMinutes?.cleanNumber().orEmpty())
    }
    var pageCount by remember { mutableStateOf(existing?.pageCount?.toString().orEmpty()) }
    var pageStart by remember { mutableStateOf(existing?.pageStart?.toString().orEmpty()) }
    var pageEnd by remember { mutableStateOf(existing?.pageEnd?.toString().orEmpty()) }
    var totalUnits by remember {
        mutableStateOf(existing?.totalUnits?.cleanNumber().orEmpty())
    }
    var studyMinutes by remember {
        mutableStateOf(existing?.estimatedStudyMinutes?.cleanNumber().orEmpty())
    }
    var provenance by remember { mutableStateOf(existing?.provenance ?: "ai_generated") }
    var confidence by remember { mutableStateOf(existing?.confidence ?: "medium") }
    var sourceIds by remember { mutableStateOf(existing?.sourceIds.orEmpty()) }
    var notes by remember { mutableStateOf(existing?.notes.orEmpty()) }
    var metadata by remember { mutableStateOf(existing?.metadataJson.orEmpty()) }

    val parents = remember(document, snapshot) {
        buildList {
            val seen = mutableSetOf<String>()
            fun addOnce(option: ResourceParent) {
                if (seen.add("${option.kind}:${option.id}")) add(option)
            }
            document.stages.forEach { stage ->
                addOnce(ResourceParent("STAGE", stage.stageId, stage.stageName.ifBlank { "Stage" }))
                stage.sections.forEach { section ->
                    addOnce(
                        ResourceParent(
                            "SECTION",
                            section.sectionId,
                            "  ${section.sectionName.ifBlank { "Subject" }}",
                        ),
                    )
                    section.topics.forEach { topic ->
                        addOnce(
                            ResourceParent(
                                "TOPIC",
                                topic.topicId,
                                "    ${topic.topicName.ifBlank { "Topic" }}",
                            ),
                        )
                        topic.subtopics.forEach { subtopic ->
                            addOnce(
                                ResourceParent(
                                    "SUBTOPIC",
                                    subtopic.subtopicId,
                                    "      ${subtopic.subtopicName.ifBlank { "Subtopic" }}",
                                ),
                            )
                        }
                    }
                }
            }
            // Materials-only responses have no stages; the stored outline is what
            // their references point at, so it must be selectable for remapping.
            snapshot?.phases?.forEach { phase ->
                phase.importedKey?.let {
                    addOnce(ResourceParent("STAGE", it, phase.name.ifBlank { "Stage" }))
                }
            }
            snapshot?.subjects?.forEach { subject ->
                subject.importedKey?.let {
                    addOnce(ResourceParent("SECTION", it, "  ${subject.name.ifBlank { "Subject" }}"))
                }
            }
            snapshot?.topics?.forEach { topic ->
                topic.importedKey?.let {
                    addOnce(ResourceParent("TOPIC", it, "    ${topic.name.ifBlank { "Topic" }}"))
                }
            }
            snapshot?.subtopics?.forEach { subtopic ->
                subtopic.importedKey?.let {
                    addOnce(ResourceParent("SUBTOPIC", it, "      ${subtopic.name.ifBlank { "Subtopic" }}"))
                }
            }
        }
    }
    var parent by remember(existing?.resourceId) {
        mutableStateOf(
            parents.firstOrNull { option ->
                when (option.kind) {
                    "STAGE" -> option.id == existing?.stageId
                    "SECTION" -> option.id == existing?.sectionId
                    "TOPIC" -> option.id == existing?.topicId
                    else -> option.id == existing?.subtopicId
                }
            },
        )
    }
    val metadataError = metadata.trim().takeIf { it.isNotEmpty() }?.let { raw ->
        runCatching { org.json.JSONObject(raw) }.exceptionOrNull()?.let {
            "Not valid JSON: ${it.message ?: "check the object"}"
        }
    }
    val unitLabel = type.totalUnitLabel
    val sourceOptions = document.exam.sources.map { it.sourceId to it.title.ifBlank { it.sourceId } }

    EditorDialog(
        title = if (existing == null) "Add learning material" else "Edit material",
        subtitle = existing?.let { "Key ${it.resourceId}" },
        saveEnabled = title.isNotBlank() && parent != null && metadataError == null,
        onDismiss = onDismiss,
        onSave = {
            val updated = (existing ?: blankResource()).copy(
                title = title.trim(),
                resourceType = type.name,
                url = url.clean(),
                author = author.clean(),
                stageId = parent?.takeIf { it.kind == "STAGE" }?.id,
                sectionId = parent?.takeIf { it.kind == "SECTION" }?.id,
                topicId = parent?.takeIf { it.kind == "TOPIC" }?.id,
                subtopicId = parent?.takeIf { it.kind == "SUBTOPIC" }?.id,
                contentDurationMinutes = duration.toDoubleOrNull(),
                pageCount = pageCount.toIntOrNull(),
                pageStart = pageStart.toIntOrNull(),
                pageEnd = pageEnd.toIntOrNull(),
                totalUnits = totalUnits.toDoubleOrNull(),
                estimatedStudyMinutes = studyMinutes.toDoubleOrNull(),
                sourceIds = sourceIds,
                provenance = provenance.clean(),
                confidence = confidence.clean(),
                notes = notes.clean(),
                metadataJson = metadata.trim().takeIf { it.isNotEmpty() },
            )
            onApply(
                ReviewEdit({ doc ->
                    if (existing == null) {
                        SyllabusImportEditor.addResource(doc, updated)
                    } else {
                        SyllabusImportEditor.updateResource(doc, updated)
                    }
                }),
            )
        },
    ) {
        BasicField("Title", title, { title = it }, required = true)
        SelectField(
            label = "Material type",
            options = ResourceType.entries,
            selected = type,
            display = { it.label },
            onSelect = { type = it },
        )
        BasicField("Link or reference", url, { url = it })
        SelectField(
            label = "Attach to",
            options = parents,
            selected = parent,
            display = { it.label.trim() },
            onSelect = { parent = it },
            placeholder = "Choose a stage, subject, topic or subtopic",
        )
        if (type.isTimeBased) {
            NumericField(unitLabel, duration, { duration = it }, decimal = true)
        }
        if (type.isPageBased) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BoxColumn(Modifier.weight(1f)) {
                    NumericField("Page count", pageCount, { pageCount = it })
                }
                BoxColumn(Modifier.weight(1f)) {
                    NumericField("Page start", pageStart, { pageStart = it })
                }
                BoxColumn(Modifier.weight(1f)) {
                    NumericField("Page end", pageEnd, { pageEnd = it })
                }
            }
        }
        NumericField(unitLabel, totalUnits, { totalUnits = it }, decimal = true)
        NumericField(
            "Estimated study minutes",
            studyMinutes,
            { studyMinutes = it },
            decimal = true,
        )
        BasicField("Author", author, { author = it })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BoxColumn(Modifier.weight(1f)) {
                SelectField(
                    label = "Provenance",
                    options = listOf("official", "user_provided", "ai_generated", "unknown"),
                    selected = provenance,
                    display = { it.replace('_', ' ') },
                    onSelect = { provenance = it },
                )
            }
            BoxColumn(Modifier.weight(1f)) {
                ConfidencePicker(confidence) { confidence = it }
            }
        }
        MultiSelectField(
            label = "Source references",
            helper = "${sourceIds.size} selected",
            options = sourceOptions,
            selected = sourceIds,
            onChange = { sourceIds = it },
        )
        BasicField("Notes", notes, { notes = it }, multiline = true)
        BasicField(
            "Custom metadata (JSON object)",
            metadata,
            { metadata = it },
            multiline = true,
            placeholder = """{"edition":"3rd"}""",
            isError = metadataError != null,
        )
        metadataError?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
        }
        Hint("Materials begin at zero progress. The import never marks anything watched.")
    }
}

// ----------------------------------------------------------------- playlist item

@Composable
private fun PlaylistItemEditor(
    document: SyllabusImportDocument,
    resourceId: String,
    existing: SyllabusPlaylistItem?,
    onDismiss: () -> Unit,
    onApply: (ReviewEdit) -> Unit,
) {
    var title by remember { mutableStateOf(existing?.title.orEmpty()) }
    var url by remember { mutableStateOf(existing?.url.orEmpty()) }
    var duration by remember {
        mutableStateOf(existing?.durationMinutes?.cleanNumber().orEmpty())
    }
    var topicId by remember { mutableStateOf(existing?.topicId) }
    val topics = document.stages.flatMap { stage ->
        stage.sections.flatMap { section -> section.topics }
    }

    EditorDialog(
        title = if (existing == null) "Add video" else "Edit video",
        subtitle = existing?.let { "Key ${it.itemId}" },
        saveEnabled = title.isNotBlank(),
        onDismiss = onDismiss,
        onSave = {
            val updated = (existing ?: SyllabusPlaylistItem("", "")).copy(
                title = title.trim(),
                url = url.clean(),
                durationMinutes = duration.toDoubleOrNull(),
                topicId = topicId,
            )
            onApply(
                ReviewEdit({ doc ->
                    if (existing == null) {
                        SyllabusImportEditor.addPlaylistItem(doc, resourceId, updated)
                    } else {
                        SyllabusImportEditor.updatePlaylistItem(doc, resourceId, updated)
                    }
                }),
            )
        },
    ) {
        BasicField("Video title", title, { title = it }, required = true)
        BasicField("Link", url, { url = it })
        NumericField("Duration (minutes)", duration, { duration = it }, decimal = true)
        SelectField(
            label = "Linked topic (optional)",
            options = listOf<TopicChoice?>(null) + topics.map { TopicChoice(it.topicId, it.topicName) },
            selected = topics.firstOrNull { it.topicId == topicId }?.let {
                TopicChoice(it.topicId, it.topicName)
            },
            display = { it?.name ?: "No topic" },
            onSelect = { topicId = it?.id },
            placeholder = "No topic",
        )
    }
}

private data class TopicChoice(val id: String, val name: String)

// ----------------------------------------------------------------- shared UI

@Composable
private fun EditorDialog(
    title: String,
    subtitle: String? = null,
    saveEnabled: Boolean,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(title)
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        text = {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content,
            )
        },
        confirmButton = {
            TextButton(onClick = onSave, enabled = saveEnabled) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun BoxColumn(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier, content = content)
}

@Composable
private fun BasicField(
    label: String,
    value: String,
    onValue: (String) -> Unit,
    required: Boolean = false,
    multiline: Boolean = false,
    placeholder: String? = null,
    isError: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValue,
        label = { Text(if (required) "$label *" else label) },
        placeholder = placeholder?.let { { Text(it) } },
        singleLine = !multiline,
        minLines = if (multiline) 2 else 1,
        maxLines = if (multiline) 6 else 1,
        isError = isError,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun NumericField(
    label: String,
    value: String,
    onValue: (String) -> Unit,
    decimal: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { input ->
            val filtered = input.filter { it.isDigit() || (decimal && it == '.') }
            if (filtered.count { it == '.' } <= 1) onValue(filtered)
        },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    help: String? = null,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            if (help != null) {
                Text(
                    help,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun PriorityPicker(value: Int?, onChange: (Int) -> Unit) {
    SelectField(
        label = "Priority",
        options = listOf(1, 2, 3),
        selected = value,
        display = { "Priority $it" },
        onSelect = onChange,
    )
}

@Composable
private fun ConfidencePicker(value: String?, onChange: (String) -> Unit) {
    SelectField(
        label = "Confidence",
        options = listOf("high", "medium", "low", "unknown"),
        selected = value?.ifBlank { null },
        display = { it.replaceFirstChar { c -> c.uppercase() } },
        onSelect = onChange,
        placeholder = "Unknown",
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun CountRangeFields(
    label: String,
    value: SyllabusCountRange?,
    onChange: (SyllabusCountRange?) -> Unit,
) {
    Text("$label (min / likely / max)", style = MaterialTheme.typography.labelMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BoxColumn(Modifier.weight(1f)) {
            NumericField(
                "Min",
                value?.min?.toString().orEmpty(),
                onValue = { input ->
                    onChange(
                        (value ?: SyllabusCountRange(null, null, null, null, null))
                            .copy(min = input.toIntOrNull()),
                    )
                },
            )
        }
        BoxColumn(Modifier.weight(1f)) {
            NumericField(
                "Likely",
                value?.likely?.toString().orEmpty(),
                onValue = { input ->
                    onChange(
                        (value ?: SyllabusCountRange(null, null, null, null, null))
                            .copy(likely = input.toIntOrNull()),
                    )
                },
            )
        }
        BoxColumn(Modifier.weight(1f)) {
            NumericField(
                "Max",
                value?.max?.toString().orEmpty(),
                onValue = { input ->
                    onChange(
                        (value ?: SyllabusCountRange(null, null, null, null, null))
                            .copy(max = input.toIntOrNull()),
                    )
                },
            )
        }
    }
    BasicField(
        "Basis",
        value?.basis.orEmpty(),
        onValue = { input ->
            onChange(
                (value ?: SyllabusCountRange(null, null, null, null, null))
                    .copy(basis = input.clean()),
            )
        },
    )
}

@Composable
private fun MarksRangeFields(
    label: String,
    value: SyllabusMarksRange?,
    onChange: (SyllabusMarksRange?) -> Unit,
) {
    Text("$label (min / likely / max)", style = MaterialTheme.typography.labelMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BoxColumn(Modifier.weight(1f)) {
            NumericField(
                "Min",
                value?.min?.cleanNumber().orEmpty(),
                onValue = { input ->
                    onChange(
                        (value ?: SyllabusMarksRange(null, null, null, null, null))
                            .copy(min = input.toDoubleOrNull()),
                    )
                },
                decimal = true,
            )
        }
        BoxColumn(Modifier.weight(1f)) {
            NumericField(
                "Likely",
                value?.likely?.cleanNumber().orEmpty(),
                onValue = { input ->
                    onChange(
                        (value ?: SyllabusMarksRange(null, null, null, null, null))
                            .copy(likely = input.toDoubleOrNull()),
                    )
                },
                decimal = true,
            )
        }
        BoxColumn(Modifier.weight(1f)) {
            NumericField(
                "Max",
                value?.max?.cleanNumber().orEmpty(),
                onValue = { input ->
                    onChange(
                        (value ?: SyllabusMarksRange(null, null, null, null, null))
                            .copy(max = input.toDoubleOrNull()),
                    )
                },
                decimal = true,
            )
        }
    }
}

@Composable
private fun MultiSelectField(
    label: String,
    helper: String,
    options: List<Pair<String, String>>,
    selected: List<String>,
    onChange: (List<String>) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    var draft by remember(open) { mutableStateOf(selected.toSet()) }

    Column(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Text(
            helper,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        TextButton(onClick = { draft = selected.toSet(); open = true }) {
            Text(
                if (options.isEmpty()) {
                    "No options available"
                } else {
                    "Choose ($helper)"
                },
            )
        }
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(label) },
            text = {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(options, key = { it.first }) { (id, text) ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    draft = if (id in draft) draft - id else draft + id
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = id in draft,
                                onCheckedChange = { checked ->
                                    draft = if (checked) draft + id else draft - id
                                },
                            )
                            Text(text.ifBlank { id }, modifier = Modifier.weight(1f))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onChange(draft.toList())
                    open = false
                }) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = {
                    draft = emptySet()
                    onChange(emptyList())
                    open = false
                }) { Text("Clear") }
            },
        )
    }
}

/** A simple one-per-line text area with the same title/help treatment. */
@Composable
private fun MultiSelectField(
    label: String,
    helper: String,
    simpleLines: Boolean,
    value: String,
    onValue: (String) -> Unit,
) {
    BasicField(label, value, onValue, multiline = true)
    Hint(helper)
}

// ----------------------------------------------------------------- small helpers

private fun String.clean(): String? = trim().ifBlank { null }

private fun Double.cleanNumber(): String =
    if (this == toLong().toDouble()) toLong().toString() else toString()

private val sourceTypes = listOf(
    "official_notification",
    "official_website",
    "official_syllabus",
    "textbook",
    "study_material",
    "news",
    "other",
)

private fun SyllabusCountRange?.cleaned(): SyllabusCountRange? = this?.takeIf {
    it.min != null || it.max != null || it.likely != null ||
        !it.basis.isNullOrBlank() || !it.confidence.isNullOrBlank()
}

private fun SyllabusMarksRange?.cleaned(): SyllabusMarksRange? = this?.takeIf {
    it.min != null || it.max != null || it.likely != null ||
        !it.basis.isNullOrBlank() || !it.confidence.isNullOrBlank()
}

private fun String.toLines(): List<String> =
    split('\n', ',').map { it.trim() }.filter { it.isNotEmpty() }

private fun blankStage() = SyllabusStage(
    stageId = "",
    stageName = "",
    examDate = null,
    preparationDeadline = null,
    totalQuestions = null,
    durationMinutes = null,
    maxMarks = null,
    marksPerCorrect = null,
    negativeMarking = null,
    sections = emptyList(),
)

private fun blankSection() = SyllabusSection(
    sectionId = "",
    sectionName = "",
    priority = 2,
    mandatory = false,
    included = true,
    questionCount = null,
    marks = null,
    weightagePercent = null,
    weightageBasis = null,
    weightageConfidence = null,
    topics = emptyList(),
    notes = null,
)

private fun blankTopic() = SyllabusTopic(
    topicId = "",
    topicName = "",
    priority = 2,
    difficulty = "MEDIUM",
    mandatory = false,
    included = true,
    description = null,
    prerequisites = emptyList(),
    questionCount = null,
    marks = null,
    weightagePercent = null,
    weightageBasis = null,
    weightageConfidence = null,
    subtopics = emptyList(),
    learningObjectives = emptyList(),
    sourceIds = emptyList(),
    notes = null,
    estimatedHours = null,
    targetCompletionDate = null,
)

private fun blankSubtopic() = SyllabusSubtopic(
    subtopicId = "",
    subtopicName = "",
    difficulty = "MEDIUM",
    mandatory = false,
    included = true,
    description = null,
    questionCount = null,
    marks = null,
    weightagePercent = null,
    weightageBasis = null,
    weightageConfidence = null,
    sourceIds = emptyList(),
    notes = null,
    estimatedHours = null,
)

private fun blankResource() = SyllabusResource(
    resourceId = "",
    title = "",
    resourceType = ResourceType.VIDEO.name,
)
