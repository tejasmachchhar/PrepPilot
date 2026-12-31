package com.preppilot.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.preppilot.app.data.db.GuidedPlanEntity
import com.preppilot.app.domain.aiplan.GuidedPlanDocument
import com.preppilot.app.domain.aiplan.GuidedPlanDocumentCodec
import com.preppilot.app.ui.AppViewModel
import com.preppilot.app.ui.components.BannerTone
import com.preppilot.app.ui.components.InfoBanner
import com.preppilot.app.ui.components.KeyValueRow
import com.preppilot.app.ui.components.LoadingState
import com.preppilot.app.ui.components.PrepScreen
import com.preppilot.app.ui.components.SectionCard
import org.json.JSONArray

/**
 * Read-only view of a committed Guided AI Plan. Nothing on this screen edits
 * the stored plan; changes happen only in the import review step.
 */
@Composable
fun GuidedPlanScreen(
    appVm: AppViewModel,
    projectId: Long,
    onBack: () -> Unit,
    justImported: Boolean = false,
    onOpenTracker: () -> Unit = {},
) {
    val plan by appVm.repository.observeGuidedPlan(projectId)
        .collectAsStateWithLifecycle(initialValue = null)

    PrepScreen(title = "Guided study plan", onBack = onBack) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            val current = plan
            if (current == null) {
                LoadingState()
            } else {
                GuidedPlanReadOnlyContent(current, justImported, onOpenTracker)
            }
        }
    }
}

@Composable
private fun GuidedPlanReadOnlyContent(
    plan: GuidedPlanEntity,
    justImported: Boolean,
    onOpenTracker: () -> Unit,
) {
    val document = GuidedPlanDocumentCodec.decode(plan.documentJson)
    val warnings = parseWarnings(plan.warningsJson)
    if (document == null) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
        ) {
            item {
                InfoBanner(
                    title = "Plan unavailable",
                    text = "The stored guided plan could not be read.",
                    tone = BannerTone.WARNING,
                )
            }
        }
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (justImported) {
            item {
                InfoBanner(
                    title = "Plan imported",
                    text = "Your guided plan is saved with this project and ready to review.",
                    tone = BannerTone.SUCCESS,
                )
            }
        }
        item {
            InfoBanner(
                title = "Read-only guided plan",
                text = "This plan was imported from your own AI reply. It is a day-wise " +
                    "schedule stored with this project; PrepPilot did not generate it and " +
                    "does not contact any AI service.",
                tone = BannerTone.INFO,
            )
        }
        item {
            Button(
                onClick = onOpenTracker,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Open today’s tracker") }
        }
        if (warnings.isNotEmpty()) {
            item {
                InfoBanner(
                    title = "Import notes",
                    text = warnings.joinToString("\n"),
                    tone = BannerTone.WARNING,
                )
            }
        }
        item { ReadOnlyHeaderCard(document, plan) }
        item { ReadOnlyPatternCard(document) }
        item { ReadOnlyTopicsCard(document) }
        item { ReadOnlyRoutineCard(document) }
        item { ReadOnlyChecklistResourcesCard(document) }

        item {
            SectionCard(
                title = "Day-wise plan",
                subtitle = "${document.days.size} day(s)",
            ) {
                Text(
                    "The schedule below is exactly what was imported.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        document.days.forEach { day ->
            item(key = "readonly-day-${day.day}-${day.date}") {
                ReadOnlyDayCard(day)
            }
        }
        if (document.mocks.isNotEmpty()) {
            item {
                SectionCard(
                    title = "Mock tests",
                    subtitle = "${document.mocks.size} mock(s)",
                ) {
                    Text(
                        "Planned mock tests from the imported schedule.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            document.mocks.forEach { mock ->
                item(key = "readonly-mock-${mock.number}") {
                    ReadOnlyMockCard(mock)
                }
            }
        }
    }
}

@Composable
private fun ReadOnlyHeaderCard(document: GuidedPlanDocument, plan: GuidedPlanEntity) {
    val exam = document.exam
    SectionCard(
        title = "Plan header",
        subtitle = plan.sourceFormat?.let { formatLabel(it) } ?: "Imported guided plan",
    ) {
        KeyValueRow("Exam", exam.name.ifBlank { "Not specified" })
        exam.post?.takeIf { it.isNotBlank() }?.let { KeyValueRow("Post", it) }
        exam.conductingBody?.takeIf { it.isNotBlank() }?.let { KeyValueRow("Authority", it) }
        KeyValueRow("Start date", document.plan.startDate.ifBlank { "Not specified" })
        KeyValueRow("Total days", document.plan.totalDays.toString())
        document.plan.examDate?.takeIf { it.isNotBlank() }?.let { KeyValueRow("Exam date", it) }
        document.plan.dailyStudyHours?.takeIf { it.isNotBlank() }?.let {
            KeyValueRow("Daily study hours", it)
        }
        document.plan.level?.takeIf { it.isNotBlank() }?.let { KeyValueRow("Level", it) }
        document.plan.method?.takeIf { it.isNotBlank() }?.let { KeyValueRow("Method", it) }
        plan.promptTemplateId?.let { id ->
            val version = plan.promptTemplateVersion?.let { " v$it" }.orEmpty()
            KeyValueRow("Prompt template", "$id$version")
        }
    }
}

@Composable
private fun ReadOnlyPatternCard(document: GuidedPlanDocument) {
    val pattern = document.pattern
    if (
        pattern.totalQuestions == null &&
        pattern.totalMarks == null &&
        pattern.durationMinutes == null &&
        pattern.negativeMarking == null &&
        pattern.parts.isEmpty()
    ) {
        return
    }
    SectionCard(title = "Exam pattern") {
        pattern.totalQuestions?.let { KeyValueRow("Total questions", it.toString()) }
        pattern.totalMarks?.let { KeyValueRow("Total marks", formatReadOnlyNumber(it)) }
        pattern.durationMinutes?.let { KeyValueRow("Duration (minutes)", it.toString()) }
        pattern.negativeMarking?.let {
            KeyValueRow("Negative marking", formatReadOnlyNumber(kotlin.math.abs(it)))
        }
        if (pattern.parts.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            pattern.parts.forEachIndexed { index, part ->
                val name = part.name.ifBlank { part.id.ifBlank { "Part ${index + 1}" } }
                Text(
                    "• $name — ${part.questions ?: "?"} questions, " +
                        "${part.marks?.let(::formatReadOnlyNumber) ?: "?"} marks",
                    style = MaterialTheme.typography.bodySmall,
                )
                val extra = buildList {
                    part.qualifyingPercent?.let { add("qualifying ${formatReadOnlyNumber(it)}%") }
                    part.qualifyingMarks?.let { add("qualifying ${formatReadOnlyNumber(it)} marks") }
                    part.targetMinMarks?.let { add("target min ${formatReadOnlyNumber(it)}") }
                    part.targetMaxMarks?.let { add("target max ${formatReadOnlyNumber(it)}") }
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
private fun ReadOnlyTopicsCard(document: GuidedPlanDocument) {
    SectionCard(
        title = "Syllabus topics",
        subtitle = if (document.topics.isEmpty()) "No topics were provided" else "${document.topics.size} topic(s)",
    ) {
        if (document.topics.isEmpty()) {
            Text(
                "No syllabus topics were extracted from the AI reply.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            document.topics.forEach { topic ->
                val group = listOfNotNull(
                    topic.part.takeIf { it.isNotBlank() }?.let { "Part ${it.uppercase()}" },
                    topic.section.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
                Text(
                    buildString {
                        append("• ${topic.name}")
                        if (group.isNotEmpty()) append(" ($group)")
                        topic.mcqTarget?.let { append(" · $it MCQs") }
                        topic.estimatedHours?.let { append(" · ${formatReadOnlyNumber(it)} h") }
                        topic.priority?.let { append(" · priority $it") }
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun ReadOnlyRoutineCard(document: GuidedPlanDocument) {
    if (document.timeSplit.isEmpty() && document.dailyRoutine.isEmpty() && document.revisionCycle.isEmpty()) {
        return
    }
    SectionCard(title = "Time split & routine") {
        if (document.timeSplit.isNotEmpty()) {
            Text("Time split", style = MaterialTheme.typography.labelLarge)
            document.timeSplit.forEach { item ->
                Text(
                    "• ${item.area.ifBlank { "Area" }} — ${item.percent?.let { formatReadOnlyNumber(it) + "%" } ?: "?"}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Spacer(Modifier.height(8.dp))
        }
        if (document.dailyRoutine.isNotEmpty()) {
            Text("Daily routine", style = MaterialTheme.typography.labelLarge)
            document.dailyRoutine.forEach { item ->
                Text(
                    "• ${item.activity.ifBlank { "Activity" }} — ${item.minutes?.let { "$it min" } ?: "?"}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Spacer(Modifier.height(8.dp))
        }
        if (document.revisionCycle.isNotEmpty()) {
            Text("Revision cycle", style = MaterialTheme.typography.labelLarge)
            document.revisionCycle.forEach { item ->
                val offset = item.dayOffset?.let { "Day $it · " }.orEmpty()
                Text(
                    "• $offset${item.label.ifBlank { "Revision" }} — ${item.action}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun ReadOnlyChecklistResourcesCard(document: GuidedPlanDocument) {
    if (document.checklist.isEmpty() && document.resources.isEmpty()) return
    SectionCard(title = "Checklist & resources") {
        if (document.checklist.isNotEmpty()) {
            Text("Checklist", style = MaterialTheme.typography.labelLarge)
            document.checklist.forEach { item ->
                Text("• $item", style = MaterialTheme.typography.bodySmall)
            }
            if (document.resources.isNotEmpty()) Spacer(Modifier.height(8.dp))
        }
        if (document.resources.isNotEmpty()) {
            Text("Resources", style = MaterialTheme.typography.labelLarge)
            document.resources.forEach { resource ->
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

@Composable
private fun ReadOnlyDayCard(day: com.preppilot.app.domain.aiplan.GuidedPlanDay) {
    SectionCard(
        title = "Day ${day.day}",
        subtitle = listOfNotNull(
            day.date?.takeIf { it.isNotBlank() },
            day.phase?.takeIf { it.isNotBlank() },
            day.kind.takeIf { it.isNotBlank() },
            day.mockNumber?.let { "Mock $it" },
        ).joinToString(" · ").ifBlank { "No date" },
    ) {
        Text(
            "Technical: ${day.technicalTopic.ifBlank { "—" }}",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "Part A / general: ${day.partATopic.ifBlank { "—" }}",
            style = MaterialTheme.typography.bodySmall,
        )
        day.mcqTarget?.takeUnless { it.isEmpty }?.let { target ->
            Spacer(Modifier.height(4.dp))
            val parts = buildList {
                target.technical?.let { add("$it technical") }
                target.partA?.let { add("$it Part A") }
            }
            Text(
                "MCQ target: ${parts.joinToString(" + ")}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ReadOnlyMockCard(mock: com.preppilot.app.domain.aiplan.GuidedPlanMock) {
    SectionCard(
        title = "Mock ${mock.number}",
        subtitle = listOfNotNull(
            mock.day?.let { "Day $it" },
            mock.date?.takeIf { it.isNotBlank() },
        ).joinToString(" · ").ifBlank { "No date" },
    ) {
        if (mock.purpose.isNotBlank()) {
            Text(mock.purpose, style = MaterialTheme.typography.bodySmall)
        }
        val marks = buildList {
            mock.partAMarks?.let { add("Part A ${formatReadOnlyNumber(it)}") }
            mock.partBMarks?.let { add("Part B ${formatReadOnlyNumber(it)}") }
        }
        if (marks.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(
                "Marks: ${marks.joinToString(" · ")}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun parseWarnings(raw: String): List<String> {
    val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
    return (0 until array.length()).mapNotNull { index ->
        array.opt(index) as? String
    }
}

private fun formatLabel(format: String): String = when (format) {
    "APPENDIX" -> "From preppilot_plan appendix"
    "JSON_FENCE" -> "From JSON block"
    "MARKDOWN_TABLE" -> "From day-wise Markdown table"
    else -> "Imported guided plan"
}

private fun formatReadOnlyNumber(value: Double): String =
    if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()
