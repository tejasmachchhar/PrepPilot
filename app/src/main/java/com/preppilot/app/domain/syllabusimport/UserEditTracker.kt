package com.preppilot.app.domain.syllabusimport

import com.preppilot.app.data.db.StudyResourceEntity
import com.preppilot.app.data.db.SubjectEntity
import com.preppilot.app.data.db.TopicEntity

/**
 * Computes which canonical fields a user actually changed, so a later import
 * can skip them unless the user explicitly chooses "use incoming".
 *
 * The comparison lives in one place and is called from the repository update
 * methods, which means edits made on the existing syllabus screens are tracked
 * exactly like edits made inside the import review.
 */
object UserEditTracker {

    const val NAME = "name"
    const val PRIORITY = "priority"
    const val ESTIMATED_HOURS = "estimatedHours"
    const val DIFFICULTY = "difficulty"
    const val TARGET_QUESTION_COUNT = "targetQuestionCount"
    const val TARGET_MARKS = "targetMarks"
    const val WEIGHTAGE_PERCENT = "weightagePercent"
    const val WEIGHTAGE_BASIS = "weightageBasis"
    const val NOTES = "notes"
    const val TARGET_COMPLETION_DATE = "targetCompletionDate"

    const val TYPE = "type"
    const val URL = "url"
    const val AUTHOR = "author"
    const val TOTAL_UNITS = "totalUnits"
    const val ESTIMATED_STUDY_MINUTES = "estimatedStudyMinutes"
    const val CONTENT_DURATION_MINUTES = "contentDurationMinutes"
    const val TOPIC_ID = "topicId"
    const val SUBTOPIC_ID = "subtopicId"
    const val PHASE_ID = "phaseId"

    fun topicChanges(before: TopicEntity, after: TopicEntity): Set<String> = buildSet {
        if (before.name != after.name) add(NAME)
        if (before.priority != after.priority) add(PRIORITY)
        if (before.estimatedHours != after.estimatedHours) add(ESTIMATED_HOURS)
        if (before.difficulty != after.difficulty) add(DIFFICULTY)
        if (before.targetQuestionCount != after.targetQuestionCount) add(TARGET_QUESTION_COUNT)
        if (before.targetMarks != after.targetMarks) add(TARGET_MARKS)
        if (before.weightagePercent != after.weightagePercent) add(WEIGHTAGE_PERCENT)
        if (before.weightageBasis != after.weightageBasis) add(WEIGHTAGE_BASIS)
        if (before.notes != after.notes) add(NOTES)
        if (before.targetCompletionDate != after.targetCompletionDate) add(TARGET_COMPLETION_DATE)
    }

    fun subjectChanges(before: SubjectEntity, after: SubjectEntity): Set<String> = buildSet {
        if (before.name != after.name) add(NAME)
        if (before.priority != after.priority) add(PRIORITY)
        if (before.notes != after.notes) add(NOTES)
        if (before.phaseId != after.phaseId) add(PHASE_ID)
    }

    fun resourceChanges(before: StudyResourceEntity, after: StudyResourceEntity): Set<String> = buildSet {
        if (before.title != after.title) add(NAME)
        if (before.type != after.type) add(TYPE)
        if (before.url != after.url) add(URL)
        if (before.author != after.author) add(AUTHOR)
        if (before.totalUnits != after.totalUnits) add(TOTAL_UNITS)
        if (before.estimatedStudyMinutes != after.estimatedStudyMinutes) add(ESTIMATED_STUDY_MINUTES)
        if (before.contentDurationMinutes != after.contentDurationMinutes) add(CONTENT_DURATION_MINUTES)
        if (before.notes != after.notes) add(NOTES)
        if (before.topicId != after.topicId) add(TOPIC_ID)
        if (before.subtopicId != after.subtopicId) add(SUBTOPIC_ID)
    }

    fun parse(raw: String?): Set<String> =
        raw?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet() ?: emptySet()

    fun serialize(fields: Set<String>): String = fields.sorted().joinToString(",")

    fun merge(existing: String?, changed: Set<String>): String {
        if (changed.isEmpty()) return existing ?: ""
        return serialize(parse(existing) + changed)
    }

    fun union(existing: String?, extra: String?): String = serialize(parse(existing) + parse(extra))

    fun contains(raw: String?, field: String): Boolean = field in parse(raw)

    fun without(raw: String?, fields: Collection<String>): String {
        val remaining = parse(raw) - fields.toSet()
        return serialize(remaining)
    }
}
