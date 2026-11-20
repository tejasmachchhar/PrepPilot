package com.preppilot.app.domain.syllabusimport

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class SyllabusImportDocument(
    val schemaVersion: Int,
    val documentType: String,
    val generatedAt: String?,
    val exam: SyllabusExam,
    val stages: List<SyllabusStage>,
    val warnings: List<String> = emptyList(),
    val discrepancies: List<String> = emptyList(),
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

data class SyllabusImportError(
    val code: String,
    val path: String,
    val message: String,
)

sealed class SyllabusImportResult {
    data class Success(
        val document: SyllabusImportDocument,
        val warnings: List<String> = emptyList(),
    ) : SyllabusImportResult()

    data class Failure(
        val errors: List<SyllabusImportError>,
    ) : SyllabusImportResult()
}

object SyllabusImportParser {
    private const val SUPPORTED_SCHEMA_VERSION = 1
    private const val DOCUMENT_TYPE = "preppilot-syllabus-import"

    private val SOURCE_TYPES = setOf(
        "official_notification",
        "official_syllabus",
        "official_website",
        "previous_year_paper",
        "official_answer_key",
        "government_publication",
        "reputable_educational_source",
        "coaching_analysis",
        "other",
    )

    private val RELIABILITY_VALUES = setOf("official", "high", "medium", "low")
    private val CONFIDENCE_VALUES = setOf("high", "medium", "low")
    private val DIFFICULTY_VALUES = setOf("easy", "medium", "hard")
    private val WEIGHTAGE_BASES = setOf(
        "official",
        "previous_year_analysis",
        "repeated_pyq_analysis",
        "reputable_secondary_source",
        "ai_estimate",
        "unknown",
    )

    fun parse(text: String): SyllabusImportResult {
        val jsonText = extractJson(text)
            ?: return SyllabusImportResult.Failure(
                listOf(
                    SyllabusImportError(
                        "json_not_found",
                        "$",
                        "No JSON object was found. Paste the full PrepPilot JSON response.",
                    ),
                ),
            )

        val root: JSONObject
        try {
            root = JSONObject(jsonText)
        } catch (e: JSONException) {
            return SyllabusImportResult.Failure(
                listOf(
                    SyllabusImportError(
                        "invalid_json",
                        "$",
                        "The pasted text is not valid JSON: ${e.message ?: "unknown error"}",
                    ),
                ),
            )
        }

        val errors = mutableListOf<SyllabusImportError>()
        val warnings = mutableListOf<String>()
        val ids = mutableSetOf<String>()

        fun uniqueId(id: String, path: String) {
            if (!ids.add(id)) {
                errors += SyllabusImportError("duplicate_id", path, "Duplicate ID '$id'.")
            }
        }

        // Top-level validation.
        unknownFields(
            root,
            setOf("schemaVersion", "documentType", "generatedAt", "exam", "stages", "warnings", "discrepancies"),
            "$",
        warnings)

        val schemaVersion = root.optIntOrNull("schemaVersion", errors, "$.schemaVersion")
        if (schemaVersion == null) {
            errors += SyllabusImportError("missing_field", "$.schemaVersion", "schemaVersion is required.")
        } else if (schemaVersion != SUPPORTED_SCHEMA_VERSION) {
            errors += SyllabusImportError(
                "unsupported_schema_version",
                "$.schemaVersion",
                "Unsupported schema version $schemaVersion. This app supports version $SUPPORTED_SCHEMA_VERSION.",
            )
        }

        val documentType = root.optStringOrNull("documentType")
        if (documentType == null) {
            errors += SyllabusImportError("missing_field", "$.documentType", "documentType is required.")
        } else if (documentType != DOCUMENT_TYPE) {
            errors += SyllabusImportError(
                "invalid_document_type",
                "$.documentType",
                "documentType must be '$DOCUMENT_TYPE'.",
            )
        }

        val generatedAt = root.optStringOrNull("generatedAt")
        val topLevelWarnings = root.optStringList("warnings", errors, "$.warnings")
        val topLevelDiscrepancies = root.optStringList("discrepancies", errors, "$.discrepancies")

        val examObj = root.optJSONObjectOrNull("exam", errors, "$.exam")
        val stagesArray = root.optJSONArrayOrNull("stages", errors, "$.stages")

        val exam = if (examObj == null) {
            errors += SyllabusImportError("missing_field", "$.exam", "exam is required.")
            null
        } else {
            parseExam(examObj, errors, warnings, ids, ::uniqueId)
        }
        val stages = stagesArray?.let { parseStages(it, errors, warnings, ids, ::uniqueId) } ?: emptyList()

        // Validate source references after all sources and topics are known.
        val sourceIds = exam?.sources?.map { it.sourceId }?.toSet() ?: emptySet()
        validateSourceReferences(stages, sourceIds, errors)

        // Validate prerequisite references after all topic IDs are known.
        val topicIds = collectTopicIds(stages)
        validatePrerequisites(stages, topicIds, errors)

        if (errors.isNotEmpty()) {
            return SyllabusImportResult.Failure(errors)
        }

        return SyllabusImportResult.Success(
            document = SyllabusImportDocument(
                schemaVersion = schemaVersion ?: SUPPORTED_SCHEMA_VERSION,
                documentType = documentType ?: DOCUMENT_TYPE,
                generatedAt = generatedAt,
                exam = exam!!,
                stages = stages,
                warnings = topLevelWarnings + warnings,
                discrepancies = topLevelDiscrepancies,
            ),
            warnings = topLevelWarnings + warnings,
        )
    }

    private fun parseExam(
        obj: JSONObject,
        errors: MutableList<SyllabusImportError>,
        warnings: MutableList<String>,
        ids: MutableSet<String>,
        uniqueId: (String, String) -> Unit,
    ): SyllabusExam {
        unknownFields(
            obj,
            setOf(
                "examId", "examName", "conductingBody", "examYear", "targetPost", "language",
                "examDate", "officialSourceAvailable", "researchMethodology", "sources",
                "confidence", "notes",
            ),
            "$.exam",
            warnings,
        )

        val examId = obj.optStringOrNull("examId")
        if (examId.isNullOrBlank()) {
            errors += SyllabusImportError("missing_field", "$.exam.examId", "examId is required.")
        } else {
            uniqueId(examId, "$.exam.examId")
        }

        val examName = obj.optStringOrNull("examName")
        if (examName.isNullOrBlank()) {
            errors += SyllabusImportError("missing_field", "$.exam.examName", "examName is required.")
        }

        val officialSourceAvailable = obj.optBooleanOrNull("officialSourceAvailable", errors, "$.exam.officialSourceAvailable")
            ?: false
        if (!obj.has("officialSourceAvailable") || obj.isNull("officialSourceAvailable")) {
            errors += SyllabusImportError("missing_field", "$.exam.officialSourceAvailable", "officialSourceAvailable is required.")
        }

        val confidence = obj.optStringOrNull("confidence")
        if (confidence != null && confidence !in CONFIDENCE_VALUES) {
            errors += SyllabusImportError("invalid_enum", "$.exam.confidence", "confidence must be high, medium or low.")
        }

        val sourcesArray = obj.optJSONArrayOrNull("sources", errors, "$.exam.sources")
        val sources = sourcesArray?.let { parseSources(it, errors, warnings, ids, uniqueId) } ?: emptyList()

        return SyllabusExam(
            examId = examId ?: "",
            examName = examName ?: "",
            conductingBody = obj.optStringOrNull("conductingBody"),
            examYear = obj.optStringOrNull("examYear"),
            targetPost = obj.optStringOrNull("targetPost"),
            language = obj.optStringOrNull("language"),
            examDate = obj.optStringOrNull("examDate"),
            officialSourceAvailable = officialSourceAvailable,
            researchMethodology = obj.optStringOrNull("researchMethodology"),
            sources = sources,
            confidence = confidence,
            notes = obj.optStringOrNull("notes"),
        )
    }

    private fun parseSources(
        array: JSONArray,
        errors: MutableList<SyllabusImportError>,
        warnings: MutableList<String>,
        ids: MutableSet<String>,
        uniqueId: (String, String) -> Unit,
    ): List<SyllabusSource> {
        val sources = mutableListOf<SyllabusSource>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i)
            if (obj == null) {
                errors += SyllabusImportError("invalid_type", "$.exam.sources[$i]", "Each source must be an object.")
                continue
            }
            unknownFields(
                obj,
                setOf("sourceId", "title", "sourceType", "publisher", "url", "publicationDate", "relevantSection", "reliability"),
                "$.exam.sources[$i]",
            warnings)

            val sourceId = obj.optStringOrNull("sourceId")
            if (sourceId.isNullOrBlank()) {
                errors += SyllabusImportError("missing_field", "$.exam.sources[$i].sourceId", "sourceId is required.")
            } else {
                uniqueId(sourceId, "$.exam.sources[$i].sourceId")
            }

            val title = obj.optStringOrNull("title")
            if (title.isNullOrBlank()) {
                errors += SyllabusImportError("missing_field", "$.exam.sources[$i].title", "title is required.")
            }

            val sourceType = obj.optStringOrNull("sourceType")
            if (sourceType == null) {
                errors += SyllabusImportError("missing_field", "$.exam.sources[$i].sourceType", "sourceType is required.")
            } else if (sourceType !in SOURCE_TYPES) {
                errors += SyllabusImportError("invalid_enum", "$.exam.sources[$i].sourceType", "Unknown sourceType '$sourceType'.")
            }

            val reliability = obj.optStringOrNull("reliability")
            if (reliability != null && reliability !in RELIABILITY_VALUES) {
                errors += SyllabusImportError("invalid_enum", "$.exam.sources[$i].reliability", "reliability must be official, high, medium or low.")
            }

            sources += SyllabusSource(
                sourceId = sourceId ?: "",
                title = title ?: "",
                sourceType = sourceType ?: "",
                publisher = obj.optStringOrNull("publisher"),
                url = obj.optStringOrNull("url"),
                publicationDate = obj.optStringOrNull("publicationDate"),
                relevantSection = obj.optStringOrNull("relevantSection"),
                reliability = reliability,
            )
        }
        return sources
    }

    private fun parseStages(
        array: JSONArray,
        errors: MutableList<SyllabusImportError>,
        warnings: MutableList<String>,
        ids: MutableSet<String>,
        uniqueId: (String, String) -> Unit,
    ): List<SyllabusStage> {
        val stages = mutableListOf<SyllabusStage>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i)
            if (obj == null) {
                errors += SyllabusImportError("invalid_type", "$.stages[$i]", "Each stage must be an object.")
                continue
            }
            unknownFields(
                obj,
                setOf(
                    "stageId", "stageName", "examDate", "preparationDeadline", "totalQuestions",
                    "durationMinutes", "maxMarks", "marksPerCorrect", "negativeMarking", "sections",
                ),
                "$.stages[$i]",
                warnings,
            )

            val stageId = obj.optStringOrNull("stageId")
            if (stageId.isNullOrBlank()) {
                errors += SyllabusImportError("missing_field", "$.stages[$i].stageId", "stageId is required.")
            } else {
                uniqueId(stageId, "$.stages[$i].stageId")
            }

            val stageName = obj.optStringOrNull("stageName")
            if (stageName.isNullOrBlank()) {
                errors += SyllabusImportError("missing_field", "$.stages[$i].stageName", "stageName is required.")
            }

            val totalQuestions = obj.optIntOrNull("totalQuestions", errors, "$.stages[$i].totalQuestions")
            if (totalQuestions != null && totalQuestions < 0) {
                errors += SyllabusImportError("invalid_range", "$.stages[$i].totalQuestions", "totalQuestions cannot be negative.")
            }

            val durationMinutes = obj.optIntOrNull("durationMinutes", errors, "$.stages[$i].durationMinutes")
            if (durationMinutes != null && durationMinutes < 0) {
                errors += SyllabusImportError("invalid_range", "$.stages[$i].durationMinutes", "durationMinutes cannot be negative.")
            }

            val maxMarks = obj.optDoubleOrNull("maxMarks", errors, "$.stages[$i].maxMarks")
            if (maxMarks != null && maxMarks < 0) {
                errors += SyllabusImportError("invalid_range", "$.stages[$i].maxMarks", "maxMarks cannot be negative.")
            }

            val marksPerCorrect = obj.optDoubleOrNull("marksPerCorrect", errors, "$.stages[$i].marksPerCorrect")
            if (marksPerCorrect != null && marksPerCorrect <= 0) {
                errors += SyllabusImportError("invalid_range", "$.stages[$i].marksPerCorrect", "marksPerCorrect must be greater than zero.")
            }

            val negativeMarking = obj.optDoubleOrNull("negativeMarking", errors, "$.stages[$i].negativeMarking")
            if (negativeMarking != null && negativeMarking < 0) {
                errors += SyllabusImportError("invalid_range", "$.stages[$i].negativeMarking", "negativeMarking cannot be negative.")
            }

            val sectionsArray = obj.optJSONArrayOrNull("sections", errors, "$.stages[$i].sections")
            val sections = sectionsArray?.let { parseSections(it, errors, warnings, ids, uniqueId, "$.stages[$i].sections") }
                ?: emptyList()

            stages += SyllabusStage(
                stageId = stageId ?: "",
                stageName = stageName ?: "",
                examDate = obj.optStringOrNull("examDate"),
                preparationDeadline = obj.optStringOrNull("preparationDeadline"),
                totalQuestions = totalQuestions,
                durationMinutes = durationMinutes,
                maxMarks = maxMarks,
                marksPerCorrect = marksPerCorrect,
                negativeMarking = negativeMarking,
                sections = sections,
            )
        }
        return stages
    }

    private fun parseSections(
        array: JSONArray,
        errors: MutableList<SyllabusImportError>,
        warnings: MutableList<String>,
        ids: MutableSet<String>,
        uniqueId: (String, String) -> Unit,
        basePath: String,
    ): List<SyllabusSection> {
        val sections = mutableListOf<SyllabusSection>()
        val names = mutableSetOf<String>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i)
            if (obj == null) {
                errors += SyllabusImportError("invalid_type", "$basePath[$i]", "Each section must be an object.")
                continue
            }
            val path = "$basePath[$i]"
            unknownFields(
                obj,
                setOf(
                    "sectionId", "sectionName", "priority", "mandatory", "included", "questionCount",
                    "marks", "weightagePercent", "weightageBasis", "weightageConfidence", "topics", "notes",
                ),
                path,
                warnings,
            )

            val sectionId = obj.optStringOrNull("sectionId")
            if (sectionId.isNullOrBlank()) {
                errors += SyllabusImportError("missing_field", "$path.sectionId", "sectionId is required.")
            } else {
                uniqueId(sectionId, "$path.sectionId")
            }

            val sectionName = obj.optStringOrNull("sectionName")
            if (sectionName.isNullOrBlank()) {
                errors += SyllabusImportError("missing_field", "$path.sectionName", "sectionName is required.")
            }

            val normalizedName = sectionName?.trim()?.lowercase()
            if (normalizedName != null && !names.add(normalizedName)) {
                warnings += "Duplicate section name '$sectionName' at $path."
            }

            val priority = obj.optIntOrNull("priority", errors, "$path.priority")
            if (priority != null && priority !in 1..3) {
                errors += SyllabusImportError("invalid_range", "$path.priority", "priority must be 1, 2 or 3.")
            }

            val mandatory = obj.optBooleanOrNull("mandatory", errors, "$path.mandatory")
            val included = obj.optBooleanOrNull("included", errors, "$path.included")

            val questionCount = obj.optCountRange("questionCount", errors, "$path.questionCount")
            val marks = obj.optMarksRange("marks", errors, "$path.marks")

            val weightagePercent = obj.optDoubleOrNull("weightagePercent", errors, "$path.weightagePercent")
            if (weightagePercent != null && (weightagePercent < 0 || weightagePercent > 100)) {
                errors += SyllabusImportError("invalid_range", "$path.weightagePercent", "weightagePercent must be between 0 and 100.")
            }

            val weightageBasis = obj.optStringOrNull("weightageBasis")
            if (weightageBasis != null && weightageBasis !in WEIGHTAGE_BASES) {
                errors += SyllabusImportError("invalid_enum", "$path.weightageBasis", "Unknown weightageBasis '$weightageBasis'.")
            }

            val weightageConfidence = obj.optStringOrNull("weightageConfidence")
            if (weightageConfidence != null && weightageConfidence !in CONFIDENCE_VALUES) {
                errors += SyllabusImportError("invalid_enum", "$path.weightageConfidence", "weightageConfidence must be high, medium or low.")
            }

            val topicsArray = obj.optJSONArrayOrNull("topics", errors, "$path.topics")
            val topics = topicsArray?.let { parseTopics(it, errors, warnings, ids, uniqueId, path) } ?: emptyList()

            sections += SyllabusSection(
                sectionId = sectionId ?: "",
                sectionName = sectionName ?: "",
                priority = priority,
                mandatory = mandatory,
                included = included,
                questionCount = questionCount,
                marks = marks,
                weightagePercent = weightagePercent,
                weightageBasis = weightageBasis,
                weightageConfidence = weightageConfidence,
                topics = topics,
                notes = obj.optStringOrNull("notes"),
            )
        }
        return sections
    }

    private fun parseTopics(
        array: JSONArray,
        errors: MutableList<SyllabusImportError>,
        warnings: MutableList<String>,
        ids: MutableSet<String>,
        uniqueId: (String, String) -> Unit,
        basePath: String,
    ): List<SyllabusTopic> {
        val topics = mutableListOf<SyllabusTopic>()
        val names = mutableSetOf<String>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i)
            if (obj == null) {
                errors += SyllabusImportError("invalid_type", "$basePath.topics[$i]", "Each topic must be an object.")
                continue
            }
            val path = "$basePath.topics[$i]"
            unknownFields(
                obj,
                setOf(
                    "topicId", "topicName", "priority", "difficulty", "mandatory", "included", "description",
                    "prerequisites", "questionCount", "marks", "weightagePercent", "weightageBasis",
                    "weightageConfidence", "subtopics", "learningObjectives", "sourceIds", "notes",
                ),
                path,
                warnings,
            )

            val topicId = obj.optStringOrNull("topicId")
            if (topicId.isNullOrBlank()) {
                errors += SyllabusImportError("missing_field", "$path.topicId", "topicId is required.")
            } else {
                uniqueId(topicId, "$path.topicId")
            }

            val topicName = obj.optStringOrNull("topicName")
            if (topicName.isNullOrBlank()) {
                errors += SyllabusImportError("missing_field", "$path.topicName", "topicName is required.")
            }

            val normalizedName = topicName?.trim()?.lowercase()
            if (normalizedName != null && !names.add(normalizedName)) {
                warnings += "Duplicate topic name '$topicName' at $path."
            }

            val priority = obj.optIntOrNull("priority", errors, "$path.priority")
            if (priority != null && priority !in 1..3) {
                errors += SyllabusImportError("invalid_range", "$path.priority", "priority must be 1, 2 or 3.")
            }

            val difficulty = obj.optStringOrNull("difficulty")
            if (difficulty != null && difficulty !in DIFFICULTY_VALUES) {
                errors += SyllabusImportError("invalid_enum", "$path.difficulty", "difficulty must be easy, medium or hard.")
            }

            val mandatory = obj.optBooleanOrNull("mandatory", errors, "$path.mandatory")
            val included = obj.optBooleanOrNull("included", errors, "$path.included")

            val questionCount = obj.optCountRange("questionCount", errors, "$path.questionCount")
            val marks = obj.optMarksRange("marks", errors, "$path.marks")

            val weightagePercent = obj.optDoubleOrNull("weightagePercent", errors, "$path.weightagePercent")
            if (weightagePercent != null && (weightagePercent < 0 || weightagePercent > 100)) {
                errors += SyllabusImportError("invalid_range", "$path.weightagePercent", "weightagePercent must be between 0 and 100.")
            }

            val weightageBasis = obj.optStringOrNull("weightageBasis")
            if (weightageBasis != null && weightageBasis !in WEIGHTAGE_BASES) {
                errors += SyllabusImportError("invalid_enum", "$path.weightageBasis", "Unknown weightageBasis '$weightageBasis'.")
            }

            val weightageConfidence = obj.optStringOrNull("weightageConfidence")
            if (weightageConfidence != null && weightageConfidence !in CONFIDENCE_VALUES) {
                errors += SyllabusImportError("invalid_enum", "$path.weightageConfidence", "weightageConfidence must be high, medium or low.")
            }

            val prerequisites = obj.optStringList("prerequisites", errors, "$path.prerequisites")

            val subtopicsArray = obj.optJSONArrayOrNull("subtopics", errors, "$path.subtopics")
            val subtopics = subtopicsArray?.let { parseSubtopics(it, errors, warnings, ids, uniqueId, path) } ?: emptyList()

            val learningObjectives = obj.optStringList("learningObjectives", errors, "$path.learningObjectives")
            val sourceIds = obj.optStringList("sourceIds", errors, "$path.sourceIds")

            topics += SyllabusTopic(
                topicId = topicId ?: "",
                topicName = topicName ?: "",
                priority = priority,
                difficulty = difficulty,
                mandatory = mandatory,
                included = included,
                description = obj.optStringOrNull("description"),
                prerequisites = prerequisites,
                questionCount = questionCount,
                marks = marks,
                weightagePercent = weightagePercent,
                weightageBasis = weightageBasis,
                weightageConfidence = weightageConfidence,
                subtopics = subtopics,
                learningObjectives = learningObjectives,
                sourceIds = sourceIds,
                notes = obj.optStringOrNull("notes"),
            )
        }
        return topics
    }

    private fun parseSubtopics(
        array: JSONArray,
        errors: MutableList<SyllabusImportError>,
        warnings: MutableList<String>,
        ids: MutableSet<String>,
        uniqueId: (String, String) -> Unit,
        basePath: String,
    ): List<SyllabusSubtopic> {
        val subtopics = mutableListOf<SyllabusSubtopic>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i)
            if (obj == null) {
                errors += SyllabusImportError("invalid_type", "$basePath.subtopics[$i]", "Each subtopic must be an object.")
                continue
            }
            val path = "$basePath.subtopics[$i]"
            unknownFields(
                obj,
                setOf(
                    "subtopicId", "subtopicName", "difficulty", "mandatory", "included", "description",
                    "questionCount", "marks", "weightagePercent", "weightageBasis", "weightageConfidence",
                    "sourceIds", "notes",
                ),
                path,
                warnings,
            )

            val subtopicId = obj.optStringOrNull("subtopicId")
            if (subtopicId.isNullOrBlank()) {
                errors += SyllabusImportError("missing_field", "$path.subtopicId", "subtopicId is required.")
            } else {
                uniqueId(subtopicId, "$path.subtopicId")
            }

            val subtopicName = obj.optStringOrNull("subtopicName")
            if (subtopicName.isNullOrBlank()) {
                errors += SyllabusImportError("missing_field", "$path.subtopicName", "subtopicName is required.")
            }

            val difficulty = obj.optStringOrNull("difficulty")
            if (difficulty != null && difficulty !in DIFFICULTY_VALUES) {
                errors += SyllabusImportError("invalid_enum", "$path.difficulty", "difficulty must be easy, medium or hard.")
            }

            val mandatory = obj.optBooleanOrNull("mandatory", errors, "$path.mandatory")
            val included = obj.optBooleanOrNull("included", errors, "$path.included")

            val questionCount = obj.optCountRange("questionCount", errors, "$path.questionCount")
            val marks = obj.optMarksRange("marks", errors, "$path.marks")

            val weightagePercent = obj.optDoubleOrNull("weightagePercent", errors, "$path.weightagePercent")
            if (weightagePercent != null && (weightagePercent < 0 || weightagePercent > 100)) {
                errors += SyllabusImportError("invalid_range", "$path.weightagePercent", "weightagePercent must be between 0 and 100.")
            }

            val weightageBasis = obj.optStringOrNull("weightageBasis")
            if (weightageBasis != null && weightageBasis !in WEIGHTAGE_BASES) {
                errors += SyllabusImportError("invalid_enum", "$path.weightageBasis", "Unknown weightageBasis '$weightageBasis'.")
            }

            val weightageConfidence = obj.optStringOrNull("weightageConfidence")
            if (weightageConfidence != null && weightageConfidence !in CONFIDENCE_VALUES) {
                errors += SyllabusImportError("invalid_enum", "$path.weightageConfidence", "weightageConfidence must be high, medium or low.")
            }

            subtopics += SyllabusSubtopic(
                subtopicId = subtopicId ?: "",
                subtopicName = subtopicName ?: "",
                difficulty = difficulty,
                mandatory = mandatory,
                included = included,
                description = obj.optStringOrNull("description"),
                questionCount = questionCount,
                marks = marks,
                weightagePercent = weightagePercent,
                weightageBasis = weightageBasis,
                weightageConfidence = weightageConfidence,
                sourceIds = obj.optStringList("sourceIds", errors, "$path.sourceIds"),
                notes = obj.optStringOrNull("notes"),
            )
        }
        return subtopics
    }

    private fun validateSourceReferences(stages: List<SyllabusStage>, sourceIds: Set<String>, errors: MutableList<SyllabusImportError>) {
        fun visit(topic: SyllabusTopic, path: String) {
            topic.sourceIds.forEachIndexed { index, sourceId ->
                if (sourceId !in sourceIds) {
                    errors += SyllabusImportError("invalid_reference", "$path.sourceIds[$index]", "Unknown source '$sourceId'.")
                }
            }
            topic.subtopics.forEachIndexed { subIndex, subtopic ->
                subtopic.sourceIds.forEachIndexed { sourceIndex, sourceId ->
                    if (sourceId !in sourceIds) {
                        errors += SyllabusImportError("invalid_reference", "$path.subtopics[$subIndex].sourceIds[$sourceIndex]", "Unknown source '$sourceId'.")
                    }
                }
            }
        }
        stages.forEachIndexed { stageIndex, stage ->
            stage.sections.forEachIndexed { sectionIndex, section ->
                section.topics.forEachIndexed { topicIndex, topic ->
                    visit(topic, "$.stages[$stageIndex].sections[$sectionIndex].topics[$topicIndex]")
                }
            }
        }
    }

    private fun validatePrerequisites(stages: List<SyllabusStage>, topicIds: Set<String>, errors: MutableList<SyllabusImportError>) {
        fun visit(topic: SyllabusTopic, path: String) {
            topic.prerequisites.forEachIndexed { index, prerequisite ->
                if (prerequisite == topic.topicId) {
                    errors += SyllabusImportError("invalid_prerequisite", "$path.prerequisites[$index]", "A topic cannot be its own prerequisite.")
                } else if (prerequisite !in topicIds) {
                    errors += SyllabusImportError("invalid_reference", "$path.prerequisites[$index]", "Unknown prerequisite topic '$prerequisite'.")
                }
            }
            topic.subtopics.forEach { } // Subtopics do not currently define prerequisites.
        }

        stages.forEachIndexed { stageIndex, stage ->
            stage.sections.forEachIndexed { sectionIndex, section ->
                section.topics.forEachIndexed { topicIndex, topic ->
                    visit(topic, "$.stages[$stageIndex].sections[$sectionIndex].topics[$topicIndex]")
                }
            }
        }
    }

    private fun collectTopicIds(stages: List<SyllabusStage>): Set<String> {
        val ids = mutableSetOf<String>()
        stages.forEach { stage ->
            stage.sections.forEach { section ->
                fun collect(topic: SyllabusTopic) {
                    ids += topic.topicId
                    topic.subtopics.forEach { } // Subtopics are not prerequisite targets in v1.
                }
                section.topics.forEach(::collect)
            }
        }
        return ids
    }

    private fun unknownFields(obj: JSONObject, allowed: Set<String>, path: String, warnings: MutableList<String>) {
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (key !in allowed) {
                warnings += "Ignored unknown field '$key' at $path."
            }
        }
    }

    private fun extractJson(text: String): String? {
        val fenced = Regex("""```(?:json)?\s*(\{[\s\S]*})\s*```""").find(text)?.groupValues?.get(1)
        if (fenced != null) return fenced.trim()

        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start >= 0 && end > start) {
            return text.substring(start, end + 1)
        }
        return null
    }

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key).trim().takeIf { it.isNotEmpty() && it != "null" }

    private fun JSONObject.optIntOrNull(key: String, errors: MutableList<SyllabusImportError>, path: String): Int? {
        if (!has(key) || isNull(key)) return null
        return when (val value = get(key)) {
            is Number -> value.toInt()
            is String -> value.trim().toIntOrNull() ?: run {
                errors += SyllabusImportError("invalid_type", path, "Expected an integer at $path.")
                null
            }
            else -> {
                errors += SyllabusImportError("invalid_type", path, "Expected an integer at $path.")
                null
            }
        }
    }

    private fun JSONObject.optDoubleOrNull(key: String, errors: MutableList<SyllabusImportError>, path: String): Double? {
        if (!has(key) || isNull(key)) return null
        return when (val value = get(key)) {
            is Number -> value.toDouble()
            is String -> value.trim().toDoubleOrNull() ?: run {
                errors += SyllabusImportError("invalid_type", path, "Expected a number at $path.")
                null
            }
            else -> {
                errors += SyllabusImportError("invalid_type", path, "Expected a number at $path.")
                null
            }
        }
    }

    private fun JSONObject.optBooleanOrNull(key: String, errors: MutableList<SyllabusImportError>, path: String): Boolean? {
        if (!has(key) || isNull(key)) return null
        return when (val value = get(key)) {
            is Boolean -> value
            is String -> when (value.trim().lowercase()) {
                "true" -> true
                "false" -> false
                else -> {
                    errors += SyllabusImportError("invalid_type", path, "Expected true or false at $path.")
                    null
                }
            }
            else -> {
                errors += SyllabusImportError("invalid_type", path, "Expected true or false at $path.")
                null
            }
        }
    }

    private fun JSONObject.optJSONArrayOrNull(key: String, errors: MutableList<SyllabusImportError>, path: String): JSONArray? {
        if (!has(key) || isNull(key)) return null
        return when (val value = get(key)) {
            is JSONArray -> value
            else -> {
                errors += SyllabusImportError("invalid_type", path, "Expected an array at $path.")
                null
            }
        }
    }

    private fun JSONObject.optJSONObjectOrNull(key: String, errors: MutableList<SyllabusImportError>, path: String): JSONObject? {
        if (!has(key) || isNull(key)) return null
        return when (val value = get(key)) {
            is JSONObject -> value
            else -> {
                errors += SyllabusImportError("invalid_type", path, "Expected an object at $path.")
                null
            }
        }
    }

    private fun JSONObject.optStringList(key: String, errors: MutableList<SyllabusImportError>, path: String): List<String> {
        if (!has(key) || isNull(key)) return emptyList()
        return when (val value = get(key)) {
            is JSONArray -> {
                val result = mutableListOf<String>()
                for (i in 0 until value.length()) {
                    val item = value.opt(i)
                    if (item is String) {
                        val trimmed = item.trim()
                        if (trimmed.isNotEmpty()) result += trimmed
                    } else {
                        errors += SyllabusImportError("invalid_type", "$path[$i]", "Expected a string at $path[$i].")
                    }
                }
                result
            }
            else -> {
                errors += SyllabusImportError("invalid_type", path, "Expected an array at $path.")
                emptyList()
            }
        }
    }

    private fun JSONObject.optCountRange(key: String, errors: MutableList<SyllabusImportError>, path: String): SyllabusCountRange? {
        if (!has(key) || isNull(key)) return null
        val obj = optJSONObjectOrNull(key, errors, path) ?: return null
        val min = obj.optIntOrNull("min", errors, "$path.min")
        val max = obj.optIntOrNull("max", errors, "$path.max")
        val likely = obj.optIntOrNull("likely", errors, "$path.likely")
        if (min != null && min < 0) errors += SyllabusImportError("invalid_range", "$path.min", "min cannot be negative.")
        if (max != null && max < 0) errors += SyllabusImportError("invalid_range", "$path.max", "max cannot be negative.")
        if (likely != null && likely < 0) errors += SyllabusImportError("invalid_range", "$path.likely", "likely cannot be negative.")
        if (min != null && max != null && min > max) errors += SyllabusImportError("invalid_range", path, "min cannot be greater than max.")
        if (min != null && likely != null && min > likely) errors += SyllabusImportError("invalid_range", path, "min cannot be greater than likely.")
        if (likely != null && max != null && likely > max) errors += SyllabusImportError("invalid_range", path, "likely cannot be greater than max.")

        val basis = obj.optStringOrNull("basis")
        if (basis != null && basis !in WEIGHTAGE_BASES) {
            errors += SyllabusImportError("invalid_enum", "$path.basis", "Unknown basis '$basis'.")
        }
        val confidence = obj.optStringOrNull("confidence")
        if (confidence != null && confidence !in CONFIDENCE_VALUES) {
            errors += SyllabusImportError("invalid_enum", "$path.confidence", "confidence must be high, medium or low.")
        }
        return SyllabusCountRange(min, max, likely, basis, confidence)
    }

    private fun JSONObject.optMarksRange(key: String, errors: MutableList<SyllabusImportError>, path: String): SyllabusMarksRange? {
        if (!has(key) || isNull(key)) return null
        val obj = optJSONObjectOrNull(key, errors, path) ?: return null
        val min = obj.optDoubleOrNull("min", errors, "$path.min")
        val max = obj.optDoubleOrNull("max", errors, "$path.max")
        val likely = obj.optDoubleOrNull("likely", errors, "$path.likely")
        if (min != null && min < 0) errors += SyllabusImportError("invalid_range", "$path.min", "min cannot be negative.")
        if (max != null && max < 0) errors += SyllabusImportError("invalid_range", "$path.max", "max cannot be negative.")
        if (likely != null && likely < 0) errors += SyllabusImportError("invalid_range", "$path.likely", "likely cannot be negative.")
        if (min != null && max != null && min > max) errors += SyllabusImportError("invalid_range", path, "min cannot be greater than max.")
        if (min != null && likely != null && min > likely) errors += SyllabusImportError("invalid_range", path, "min cannot be greater than likely.")
        if (likely != null && max != null && likely > max) errors += SyllabusImportError("invalid_range", path, "likely cannot be greater than max.")

        val basis = obj.optStringOrNull("basis")
        if (basis != null && basis !in WEIGHTAGE_BASES) {
            errors += SyllabusImportError("invalid_enum", "$path.basis", "Unknown basis '$basis'.")
        }
        val confidence = obj.optStringOrNull("confidence")
        if (confidence != null && confidence !in CONFIDENCE_VALUES) {
            errors += SyllabusImportError("invalid_enum", "$path.confidence", "confidence must be high, medium or low.")
        }
        return SyllabusMarksRange(min, max, likely, basis, confidence)
    }
}
