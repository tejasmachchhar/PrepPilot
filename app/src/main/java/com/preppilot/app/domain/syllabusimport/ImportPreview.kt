package com.preppilot.app.domain.syllabusimport

import com.preppilot.app.data.db.ExamPhaseEntity
import com.preppilot.app.data.db.StudyResourceEntity
import com.preppilot.app.data.db.SubjectEntity
import com.preppilot.app.data.db.SubtopicEntity
import com.preppilot.app.data.db.TopicEntity
import com.preppilot.app.data.db.VideoItemEntity
import com.preppilot.app.domain.ProjectSnapshot
import kotlin.math.abs

/**
 * A dry-run estimate of what pressing Commit will do.
 *
 * The authoritative counts come from [ImportSummary] after the transaction. This
 * preview exists so the review can say "nothing will change" *before* the user
 * presses the button. It uses the same [ImportMatcher] plan, the same conflict
 * list and the same archive rule as the commit engine, and only compares fields
 * the engines actually copy.
 */
data class ImportPreview(
    val created: Int = 0,
    val updated: Int = 0,
    val unchanged: Int = 0,
    val archived: Int = 0,
    val skipped: Int = 0,
    /** Materials-only: AI topics that stay out unless the user opts in. */
    val newTopics: Int = 0,
    val conflicts: Int = 0,
    val warnings: Int = 0,
) {
    val hasChanges: Boolean
        get() = created > 0 || updated > 0 || archived > 0 || skipped > 0
}

object ImportPreviewEngine {

    fun compute(
        document: SyllabusImportDocument,
        snapshot: ProjectSnapshot,
        plan: MatchPlan,
        conflicts: List<ImportConflict>,
        mode: ImportMode,
        includeNewTopics: Boolean,
        archiveMissing: Boolean,
    ): ImportPreview {
        val ambiguous = plan.ambiguous
            .map { "${it.recordType}:${it.importedKey}" }
            .toSet()
        fun ambiguous(type: String, key: String) = "$type:$key" in ambiguous

        var created = 0
        var updated = 0
        var unchanged = 0
        var skipped = 0
        var newTopics = 0

        fun countSubtopics(topicId: Long?, subtopics: List<SyllabusSubtopic>) {
            subtopics.forEach { subtopic ->
                when {
                    ambiguous(ImportRecordTypes.SUBTOPIC, subtopic.subtopicId) -> skipped++
                    plan.subtopicIds[subtopic.subtopicId] == null -> created++
                    else -> {
                        val existing = snapshot.subtopics.firstOrNull {
                            it.id == plan.subtopicIds[subtopic.subtopicId]
                        }
                        if (existing == null || subtopicChanged(existing, subtopic)) updated++
                        else unchanged++
                    }
                }
            }
        }

        if (mode == ImportMode.MATERIALS_ONLY) {
            // Structural rows are never created; topics only with an opt-in.
            document.stages.forEach { stage ->
                stage.sections.forEach { section ->
                    section.topics.forEach { topic ->
                        when {
                            ambiguous(ImportRecordTypes.TOPIC, topic.topicId) -> skipped++
                            plan.topicIds.containsKey(topic.topicId) -> unchanged++
                            includeNewTopics -> {
                                created++
                                newTopics++
                            }
                            else -> skipped++
                        }
                    }
                }
            }
        } else {
            document.stages.forEach { stage ->
                when {
                    ambiguous(ImportRecordTypes.PHASE, stage.stageId) -> skipped++
                    plan.phaseIds[stage.stageId] == null -> created++
                    else -> {
                        val existing = snapshot.phases.firstOrNull {
                            it.id == plan.phaseIds[stage.stageId]
                        }
                        if (existing == null || phaseChanged(existing, stage)) updated++
                        else unchanged++
                    }
                }
                stage.sections.forEach { section ->
                    when {
                        ambiguous(ImportRecordTypes.SUBJECT, section.sectionId) -> skipped++
                        plan.subjectIds[section.sectionId] == null -> created++
                        else -> {
                            val existing = snapshot.subjects.firstOrNull {
                                it.id == plan.subjectIds[section.sectionId]
                            }
                            if (existing == null || subjectChanged(existing, section)) updated++
                            else unchanged++
                        }
                    }
                    section.topics.forEach { topic ->
                        val topicId = plan.topicIds[topic.topicId]
                        when {
                            ambiguous(ImportRecordTypes.TOPIC, topic.topicId) -> skipped++
                            topicId == null -> created++
                            else -> {
                                val existing = snapshot.topics.firstOrNull { it.id == topicId }
                                if (existing == null || topicChanged(existing, topic)) updated++
                                else unchanged++
                            }
                        }
                        countSubtopics(topicId, topic.subtopics)
                    }
                }
            }
        }

        document.exam.sources.forEach { source ->
            when {
                ambiguous(ImportRecordTypes.SOURCE, source.sourceId) -> skipped++
                plan.sourceIds[source.sourceId] == null -> created++
                else -> {
                    val existing = snapshot.syllabusSources.firstOrNull {
                        it.id == plan.sourceIds[source.sourceId]
                    }
                    if (existing == null || sourceChanged(existing, source)) updated++
                    else unchanged++
                }
            }
        }

        document.resources.forEach { resource ->
            val existingId = plan.resourceIds[resource.resourceId]
            when {
                ambiguous(ImportRecordTypes.RESOURCE, resource.resourceId) -> skipped++
                existingId == null -> created++
                else -> {
                    val existing = snapshot.resources.firstOrNull { it.id == existingId }
                    if (existing == null || resourceChanged(existing, resource)) updated++
                    else unchanged++
                }
            }
            resource.playlistItems.forEach { item ->
                val existing = plan.playlistVideoIds[resource.resourceId]
                    ?.get(item.itemId)
                    ?.let { id -> snapshot.videos.firstOrNull { it.id == id } }
                when {
                    existing == null -> created++
                    videoChanged(existing, item) -> updated++
                    else -> unchanged++
                }
            }
        }

        val archived = if (
            mode == ImportMode.FULL_UPDATE && archiveMissing && document.stages.isNotEmpty()
        ) {
            val keepSubjects = document.stages
                .flatMap { stage -> stage.sections.map { it.sectionId } }
                .toSet()
            val keepTopics = document.stages
                .flatMap { stage -> stage.sections.flatMap { section -> section.topics.map { it.topicId } } }
                .toSet()
            snapshot.subjects.count {
                it.importedKey != null && it.importedKey !in keepSubjects &&
                    it.origin == FieldMergePolicy.IMPORTED && it.isActive
            } + snapshot.topics.count {
                it.importedKey != null && it.importedKey !in keepTopics &&
                    it.origin == FieldMergePolicy.IMPORTED && it.isActive && it.deletedAt == null
            }
        } else {
            0
        }

        return ImportPreview(
            created = created,
            updated = updated,
            unchanged = unchanged,
            archived = archived,
            skipped = skipped,
            newTopics = newTopics,
            conflicts = conflicts.size,
            warnings = document.warnings.size + document.discrepancies.size +
                document.unresolvedReferences.size,
        )
    }

    // ------------------------------------------------------------- comparisons

    private fun text(value: String?): String = value?.trim().orEmpty()

    private fun sameText(current: String?, incoming: String?): Boolean =
        text(current) == text(incoming)

    private fun sameNumber(current: Number?, incoming: Number?): Boolean {
        if (incoming == null) return true
        if (current == null) return false
        return abs(current.toDouble() - incoming.toDouble()) < 0.0001
    }

    private fun phaseChanged(existing: ExamPhaseEntity, stage: SyllabusStage): Boolean =
        !sameText(existing.name, stage.stageName) ||
            (stage.examDate != null && !sameText(existing.examDate, stage.examDate)) ||
            (stage.preparationDeadline != null &&
                !sameText(existing.prepDeadline, stage.preparationDeadline)) ||
            !sameNumber(existing.totalQuestions, stage.totalQuestions) ||
            !sameNumber(existing.durationMinutes, stage.durationMinutes) ||
            !sameNumber(existing.maxMarks, stage.maxMarks) ||
            !sameNumber(existing.marksPerCorrect, stage.marksPerCorrect) ||
            !sameNumber(existing.negativeMarking, stage.negativeMarking)

    private fun subjectChanged(existing: SubjectEntity, section: SyllabusSection): Boolean =
        !sameText(existing.name, section.sectionName) ||
            !sameNumber(existing.priority, section.priority) ||
            (section.notes != null && !sameText(existing.importedNotes, section.notes))

    private fun topicChanged(existing: TopicEntity, topic: SyllabusTopic): Boolean =
        !sameText(existing.name, topic.topicName) ||
            !sameNumber(existing.priority, topic.priority) ||
            (topic.difficulty != null && !sameText(existing.difficulty, topic.difficulty)) ||
            !sameNumber(existing.estimatedHours, topic.estimatedHours) ||
            (topic.targetCompletionDate != null &&
                !sameText(existing.targetCompletionDate, topic.targetCompletionDate)) ||
            !sameNumber(existing.targetQuestionCount, topic.questionCount?.likely) ||
            !sameNumber(existing.targetMarks, topic.marks?.likely) ||
            !sameNumber(existing.weightagePercent, topic.weightagePercent) ||
            (topic.weightageBasis != null &&
                !sameText(existing.weightageBasis, topic.weightageBasis)) ||
            (topic.notes != null && !sameText(existing.importedNotes, topic.notes))

    private fun subtopicChanged(existing: SubtopicEntity, subtopic: SyllabusSubtopic): Boolean =
        !sameText(existing.name, subtopic.subtopicName) ||
            (subtopic.difficulty != null && !sameText(existing.difficulty, subtopic.difficulty)) ||
            !sameNumber(existing.estimatedHours, subtopic.estimatedHours) ||
            (subtopic.notes != null && !sameText(existing.importedNotes, subtopic.notes))

    private fun sourceChanged(
        existing: com.preppilot.app.data.db.SyllabusSourceEntity,
        source: SyllabusSource,
    ): Boolean =
        !sameText(existing.title, source.title) ||
            !sameText(existing.sourceType, source.sourceType) ||
            (source.publisher != null && !sameText(existing.publisher, source.publisher)) ||
            (source.url != null && !sameText(existing.url, source.url)) ||
            (source.publicationDate != null &&
                !sameText(existing.publicationDate, source.publicationDate)) ||
            (source.relevantSection != null &&
                !sameText(existing.relevantSection, source.relevantSection)) ||
            (source.reliability != null && !sameText(existing.reliability, source.reliability))

    private fun resourceChanged(existing: StudyResourceEntity, resource: SyllabusResource): Boolean {
        val type = ResourceTypeAliases.normalize(resource.resourceType)?.name
        return !sameText(existing.title, resource.title) ||
            (type != null && existing.type != type) ||
            (resource.url != null && !sameText(existing.url, resource.url)) ||
            (resource.author != null && !sameText(existing.author, resource.author)) ||
            !sameNumber(existing.contentDurationMinutes, resource.contentDurationMinutes) ||
            !sameNumber(existing.totalUnits, resource.totalUnits) ||
            !sameNumber(existing.estimatedStudyMinutes, resource.estimatedStudyMinutes) ||
            (resource.notes != null && !sameText(existing.importedNotes, resource.notes))
    }

    private fun videoChanged(existing: VideoItemEntity, item: SyllabusPlaylistItem): Boolean =
        !sameText(existing.title, item.title) ||
            (item.url != null && !sameText(existing.url, item.url)) ||
            !sameNumber(existing.durationMinutes, item.durationMinutes)
}
