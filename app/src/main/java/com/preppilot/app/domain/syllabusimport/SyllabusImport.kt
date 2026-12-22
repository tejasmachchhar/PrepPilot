package com.preppilot.app.domain.syllabusimport

/**
 * Interchange model for AI-assisted syllabus and learning-material import.
 *
 * Schema v1 (syllabus only) is still accepted. Schema v2 adds learning
 * `resources` and `unresolvedReferences`. The prompt always emits v2.
 *
 * This model is intentionally independent of Room entities: the parser,
 * serializer, editor, validator, matcher and merge policy all work on these
 * values so they can be unit-tested as pure JVM code.
 */
data class SyllabusImportDocument(
    val schemaVersion: Int,
    val documentType: String,
    val generatedAt: String?,
    val exam: SyllabusExam,
    val stages: List<SyllabusStage>,
    val resources: List<SyllabusResource> = emptyList(),
    val warnings: List<String> = emptyList(),
    val discrepancies: List<String> = emptyList(),
    val unresolvedReferences: List<String> = emptyList(),
)

data class SyllabusExam(
    val examId: String,
    val examName: String,
    val conductingBody: String?,
    val examYear: String?,
    val targetPost: String?,
    val language: String?,
    val examDate: String?,
    val officialSourceAvailable: Boolean,
    val researchMethodology: String?,
    val sources: List<SyllabusSource>,
    val confidence: String?,
    val notes: String?,
    val notificationUrl: String? = null,
)

data class SyllabusSource(
    val sourceId: String,
    val title: String,
    val sourceType: String,
    val publisher: String?,
    val url: String?,
    val publicationDate: String?,
    val relevantSection: String?,
    val reliability: String?,
)

data class SyllabusStage(
    val stageId: String,
    val stageName: String,
    val examDate: String?,
    val preparationDeadline: String?,
    val totalQuestions: Int?,
    val durationMinutes: Int?,
    val maxMarks: Double?,
    val marksPerCorrect: Double?,
    val negativeMarking: Double?,
    val sections: List<SyllabusSection>,
)

data class SyllabusSection(
    val sectionId: String,
    val sectionName: String,
    val priority: Int?,
    val mandatory: Boolean?,
    val included: Boolean?,
    val questionCount: SyllabusCountRange?,
    val marks: SyllabusMarksRange?,
    val weightagePercent: Double?,
    val weightageBasis: String?,
    val weightageConfidence: String?,
    val topics: List<SyllabusTopic>,
    val notes: String?,
)

data class SyllabusTopic(
    val topicId: String,
    val topicName: String,
    val priority: Int?,
    val difficulty: String?,
    val mandatory: Boolean?,
    val included: Boolean?,
    val description: String?,
    val prerequisites: List<String>,
    val questionCount: SyllabusCountRange?,
    val marks: SyllabusMarksRange?,
    val weightagePercent: Double?,
    val weightageBasis: String?,
    val weightageConfidence: String?,
    val subtopics: List<SyllabusSubtopic>,
    val learningObjectives: List<String>,
    val sourceIds: List<String>,
    val notes: String?,
    val estimatedHours: Double? = null,
    val targetCompletionDate: String? = null,
)

data class SyllabusSubtopic(
    val subtopicId: String,
    val subtopicName: String,
    val difficulty: String?,
    val mandatory: Boolean?,
    val included: Boolean?,
    val description: String?,
    val questionCount: SyllabusCountRange?,
    val marks: SyllabusMarksRange?,
    val weightagePercent: Double?,
    val weightageBasis: String?,
    val weightageConfidence: String?,
    val sourceIds: List<String>,
    val notes: String?,
    val estimatedHours: Double? = null,
)

data class SyllabusCountRange(
    val min: Int?,
    val max: Int?,
    val likely: Int?,
    val basis: String?,
    val confidence: String?,
)

data class SyllabusMarksRange(
    val min: Double?,
    val max: Double?,
    val likely: Double?,
    val basis: String?,
    val confidence: String?,
)

/** A learning material returned by the external AI (schema v2). */
data class SyllabusResource(
    val resourceId: String,
    val title: String,
    val resourceType: String,
    val url: String? = null,
    val author: String? = null,
    val stageId: String? = null,
    val sectionId: String? = null,
    val topicId: String? = null,
    val subtopicId: String? = null,
    val contentDurationMinutes: Double? = null,
    val pageCount: Int? = null,
    val pageStart: Int? = null,
    val pageEnd: Int? = null,
    val totalUnits: Double? = null,
    val estimatedStudyMinutes: Double? = null,
    val sourceIds: List<String> = emptyList(),
    val provenance: String? = null,
    val confidence: String? = null,
    val notes: String? = null,
    val playlistItems: List<SyllabusPlaylistItem> = emptyList(),
    val metadataJson: String? = null,
)

data class SyllabusPlaylistItem(
    val itemId: String,
    val title: String,
    val url: String? = null,
    val durationMinutes: Double? = null,
    val topicId: String? = null,
)

data class SyllabusImportError(
    val code: String,
    val path: String,
    val message: String,
)

data class SyllabusImportIssue(
    val severity: IssueSeverity,
    val path: String,
    val message: String,
    val code: String = "validation",
) {
    val isError: Boolean get() = severity == IssueSeverity.ERROR
}

enum class IssueSeverity { ERROR, WARNING }

enum class ParseMode { STRICT, LENIENT }

/**
 * References that already exist in the project and are therefore valid in a
 * materials-only document (which intentionally carries `stages: []`).
 */
data class KnownImportReferences(
    val sourceIds: Set<String> = emptySet(),
    val stageIds: Set<String> = emptySet(),
    val sectionIds: Set<String> = emptySet(),
    val topicIds: Set<String> = emptySet(),
    val subtopicIds: Set<String> = emptySet(),
)

sealed class SyllabusImportResult {
    data class Success(
        val document: SyllabusImportDocument,
        val warnings: List<String> = emptyList(),
        val issues: List<SyllabusImportError> = emptyList(),
        val rawTextLength: Int = 0,
    ) : SyllabusImportResult()

    data class Failure(
        val errors: List<SyllabusImportError>,
        val rawTextLength: Int = 0,
    ) : SyllabusImportResult()
}
