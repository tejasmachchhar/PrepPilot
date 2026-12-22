package com.preppilot.app.domain.syllabusimport

import com.preppilot.app.domain.ResourceType
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Defensive parser for the PrepPilot import interchange document.
 *
 * Schema 1 (syllabus only) and schema 2 (syllabus + learning materials) are
 * accepted. [ParseMode.STRICT] preserves the original all-or-nothing behaviour;
 * [ParseMode.LENIENT] repairs missing IDs and unknown enums so a mostly-correct
 * AI response can still be reviewed and corrected by the user.
 */
object SyllabusImportParser {

    const val DOCUMENT_TYPE = "preppilot-syllabus-import"
    const val CURRENT_SCHEMA_VERSION = 2
    val SUPPORTED_SCHEMA_VERSIONS = setOf(1, 2)

    private const val MAX_RESPONSE_CHARS = 2_000_000
    private const val MAX_TOPICS = 5_000
    private const val MAX_RESOURCES = 20_000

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
    private val PROVENANCE_VALUES = setOf("official", "estimated", "inferred", "unknown", "user_provided")
    private val WEIGHTAGE_BASES = setOf(
        "official",
        "previous_year_analysis",
        "repeated_pyq_analysis",
        "reputable_secondary_source",
        "ai_estimate",
        "unknown",
    )

    /** Headers emitted by the two built-in prompt templates. */
    private val PROMPT_MARKERS = listOf(
        "PREPPILOT SYLLABUS RESEARCH PROMPT",
        "PREPPILOT LEARNING MATERIALS PROMPT",
    )

    fun parse(
        text: String,
        mode: ParseMode = ParseMode.STRICT,
        knownReferences: KnownImportReferences = KnownImportReferences(),
    ): SyllabusImportResult {
        if (text.length > MAX_RESPONSE_CHARS) {
            return SyllabusImportResult.Failure(
                listOf(
                    SyllabusImportError(
                        "response_too_large",
                        "$",
                        "The pasted response is larger than ${MAX_RESPONSE_CHARS / 1_000_000} MB. " +
                            "Ask the AI for a shorter answer or split the import.",
                    ),
                ),
                rawTextLength = text.length,
            )
        }
        val normalized = normalize(text)
        if (PROMPT_MARKERS.any { normalized.contains(it, ignoreCase = true) }) {
            return SyllabusImportResult.Failure(
                listOf(
                    SyllabusImportError(
                        "prompt_pasted",
                        "$",
                        "This is the prompt, not the AI response. Run the prompt in your AI " +
                            "assistant and paste its complete reply instead.",
                    ),
                ),
                rawTextLength = text.length,
            )
        }
        val candidates = extractJsonCandidates(normalized)
        if (candidates.isEmpty()) {
            val truncated = looksTruncated(normalized)
            return SyllabusImportResult.Failure(
                listOf(
                    SyllabusImportError(
                        if (truncated) "truncated_response" else "json_not_found",
                        "$",
                        if (truncated) {
                            "The response stops before the JSON is complete. Ask the AI to " +
                                "continue, or re-run the prompt and paste the whole reply."
                        } else {
                            "No JSON object was found. Paste the full PrepPilot JSON response, " +
                                "including the ```json block."
                        },
                    ),
                ),
                rawTextLength = text.length,
            )
        }

        var root: JSONObject? = null
        var lastJsonError: JSONException? = null
        for (candidate in candidates) {
            try {
                root = JSONObject(candidate)
                break
            } catch (e: JSONException) {
                lastJsonError = e
            }
        }

        // Only try the repair pass once the response has already failed as-is.
        var repaired: SyllabusJsonRepair.Repaired? = null
        if (root == null) {
            for (candidate in candidates) {
                val attempt = SyllabusJsonRepair.repair(candidate) ?: continue
                try {
                    root = JSONObject(attempt.text)
                    repaired = attempt
                    break
                } catch (e: JSONException) {
                    lastJsonError = e
                }
            }
        }

        val parsedRoot = root ?: return SyllabusImportResult.Failure(
            listOf(
                SyllabusImportError(
                    "invalid_json",
                    "$",
                    "The pasted text is not valid JSON: ${lastJsonError?.message ?: "unknown error"}",
                ),
            ),
            rawTextLength = text.length,
        )

        val ctx = Ctx(mode)
        ctx.unknownFields(
            parsedRoot,
            setOf(
                "schemaVersion", "documentType", "generatedAt", "exam", "stages", "resources",
                "warnings", "discrepancies", "unresolvedReferences",
            ),
            "$",
        )

        val schemaVersion = parsedRoot.optIntOrNull("schemaVersion", ctx, "$.schemaVersion")
        ctx.globalIds = schemaVersion == null || schemaVersion < 2
        if (schemaVersion == null) {
            ctx.errors += SyllabusImportError("missing_field", "$.schemaVersion", "schemaVersion is required.")
        } else if (schemaVersion !in SUPPORTED_SCHEMA_VERSIONS) {
            ctx.errors += SyllabusImportError(
                "unsupported_schema_version",
                "$.schemaVersion",
                "Unsupported schema version $schemaVersion. This app supports " +
                    SUPPORTED_SCHEMA_VERSIONS.sorted().joinToString(" and ") + ".",
            )
        }

        val documentType = parsedRoot.optStringOrNull("documentType")
        if (documentType == null) {
            ctx.errors += SyllabusImportError("missing_field", "$.documentType", "documentType is required.")
        } else if (documentType != DOCUMENT_TYPE) {
            ctx.errors += SyllabusImportError(
                "invalid_document_type",
                "$.documentType",
                "documentType must be '$DOCUMENT_TYPE'.",
            )
        }

        val generatedAt = parsedRoot.optStringOrNull("generatedAt")
        val topLevelWarnings = parsedRoot.optStringList("warnings", ctx, "$.warnings")
        val topLevelDiscrepancies = parsedRoot.optStringList("discrepancies", ctx, "$.discrepancies")
        val topLevelUnresolved = parsedRoot.optStringList("unresolvedReferences", ctx, "$.unresolvedReferences")

        val examObj = parsedRoot.optJSONObjectOrNull("exam", ctx, "$.exam")
        val stagesArray = parsedRoot.optJSONArrayOrNull("stages", ctx, "$.stages")
        val resourcesArray = parsedRoot.optJSONArrayOrNull("resources", ctx, "$.resources")

        val exam = if (examObj == null) {
            ctx.errors += SyllabusImportError("missing_field", "$.exam", "exam is required.")
            null
        } else {
            parseExam(examObj, ctx)
        }
        val stages = stagesArray?.let { parseStages(it, ctx) } ?: emptyList()
        val resources = resourcesArray?.let { parseResources(it, ctx) } ?: emptyList()

        val topicCount = stages.sumOf { stage -> stage.sections.sumOf { it.topics.size } }
        if (topicCount > MAX_TOPICS) {
            ctx.errors += SyllabusImportError(
                "too_many_topics",
                "$.stages",
                "This document has $topicCount topics; the limit is $MAX_TOPICS. Split the import into stages.",
            )
        }
        if (resources.size > MAX_RESOURCES) {
            ctx.errors += SyllabusImportError(
                "too_many_resources",
                "$.resources",
                "This document has ${resources.size} materials; the limit is $MAX_RESOURCES.",
            )
        }

        val sourceIds = (exam?.sources?.map { it.sourceId }?.toSet() ?: emptySet()) +
            knownReferences.sourceIds
        val topicIds = collectTopicIds(stages) + knownReferences.topicIds
        val subtopicIds = collectSubtopicIds(stages) + knownReferences.subtopicIds

        val repairedStages = repairReferences(stages, sourceIds, topicIds, ctx)
        val repairedSources = repairedResourcesSourceRefs(resources, sourceIds, ctx)
        val repairedResources = validateResourceParents(
            repairedSources,
            repairedStages,
            subtopicIds,
            ctx,
            knownReferences,
        )

        val effectiveVersion = schemaVersion ?: CURRENT_SCHEMA_VERSION
        if (effectiveVersion >= 2 && repairedStages.isEmpty() && repairedResources.isEmpty() && ctx.errors.isEmpty()) {
            ctx.errors += SyllabusImportError(
                "no_content",
                "$",
                "The document contains no stages and no learning materials.",
            )
        }
        if (exam != null && exam.examName.isBlank()) {
            ctx.errors += SyllabusImportError("missing_field", "$.exam.examName", "examName is required.")
        }

        if (ctx.errors.isNotEmpty()) {
            return SyllabusImportResult.Failure(detach(ctx), rawTextLength = text.length)
        }

        val warnings = topLevelWarnings + ctx.warnings +
            listOfNotNull(
                repaired?.let {
                    "Formatting was repaired automatically (${it.changes.joinToString()}). " +
                        "Review the preview carefully before committing."
                },
            )
        val unresolved = (topLevelUnresolved + ctx.unresolved).distinct()
        return SyllabusImportResult.Success(
            document = SyllabusImportDocument(
                schemaVersion = effectiveVersion,
                documentType = documentType ?: DOCUMENT_TYPE,
                generatedAt = generatedAt,
                exam = exam!!,
                stages = repairedStages,
                resources = repairedResources,
                warnings = warnings,
                discrepancies = topLevelDiscrepancies,
                unresolvedReferences = unresolved,
            ),
            warnings = warnings,
            issues = ctx.issues,
            rawTextLength = text.length,
        )
    }

    // ------------------------------------------------------------------ context

    private class Ctx(val mode: ParseMode) {
        val errors = mutableListOf<SyllabusImportError>()
        val warnings = mutableListOf<String>()
        val issues = mutableListOf<SyllabusImportError>()
        val unresolved = mutableListOf<String>()

        /**
         * Schema v1 historically enforced global ID uniqueness across record
         * types. v2 scopes uniqueness per record type so that `stage-1` and
         * `topic-1` styles cannot collide accidentally. Preserved for v1.
         */
        var globalIds: Boolean = true
        private val ids = mutableMapOf<String, MutableSet<String>>()
        private var generated = 0

        fun problem(code: String, path: String, message: String) {
            if (mode == ParseMode.LENIENT) {
                warnings += message
                issues += SyllabusImportError(code, path, message)
            } else {
                errors += SyllabusImportError(code, path, message)
            }
        }

        fun id(scope: String, rawId: String?, name: String?, path: String, global: Boolean): String {
            val set = ids.getOrPut(if (global) "*" else scope) { mutableSetOf() }
            val candidate = rawId?.trim().orEmpty()
            if (candidate.isEmpty()) {
                if (mode == ParseMode.STRICT) {
                    errors += SyllabusImportError("missing_field", path, "An ID is required at $path.")
                    return ""
                }
                val generatedId = nextId(scope, name)
                set += generatedId
                warnings += "Generated a missing ID '$generatedId' at $path."
                issues += SyllabusImportError("generated_id", path, "Generated a missing ID '$generatedId'.")
                return generatedId
            }
            if (!set.add(candidate)) {
                if (mode == ParseMode.STRICT) {
                    errors += SyllabusImportError("duplicate_id", path, "Duplicate ID '$candidate'.")
                    return candidate
                }
                val generatedId = nextId(scope, name)
                set += generatedId
                warnings += "Duplicate ID '$candidate' at $path was changed to '$generatedId'."
                issues += SyllabusImportError("duplicate_id", path, "Duplicate ID '$candidate' was repaired.")
                return generatedId
            }
            return candidate
        }

        private fun nextId(scope: String, name: String?): String {
            generated++
            val slug = (name ?: scope).trim().lowercase()
                .replace(Regex("[^a-z0-9]+"), "-")
                .trim('-')
                .take(28)
                .ifBlank { scope }
            return "gen-$scope-$slug-$generated"
        }

        fun enumValue(value: String?, allowed: Set<String>, path: String, label: String): String? {
            if (value == null) return null
            if (value in allowed) return value
            problem("invalid_enum", path, "Unknown $label '$value' at $path.")
            return null
        }

        fun unknownFields(obj: JSONObject, allowed: Set<String>, path: String) {
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (key !in allowed) warnings += "Ignored unknown field '$key' at $path."
            }
        }
    }

    // ------------------------------------------------------------------ exam

    private fun parseExam(obj: JSONObject, ctx: Ctx): SyllabusExam {
        ctx.unknownFields(
            obj,
            setOf(
                "examId", "examName", "conductingBody", "examYear", "targetPost", "language",
                "examDate", "officialSourceAvailable", "researchMethodology", "sources",
                "confidence", "notes", "notificationUrl",
            ),
            "$.exam",
        )

        val examName = obj.optStringOrNull("examName").orEmpty()
        val examId = ctx.id("exam", obj.optStringOrNull("examId"), examName, "$.exam.examId", global = ctx.globalIds)

        val officialSourceAvailable = if (!obj.has("officialSourceAvailable") || obj.isNull("officialSourceAvailable")) {
            if (ctx.mode == ParseMode.LENIENT) {
                ctx.warnings += "officialSourceAvailable was missing; assumed false."
            } else {
                ctx.errors += SyllabusImportError(
                    "missing_field",
                    "$.exam.officialSourceAvailable",
                    "officialSourceAvailable is required.",
                )
            }
            false
        } else {
            obj.optBooleanOrNull("officialSourceAvailable", ctx, "$.exam.officialSourceAvailable") ?: false
        }

        val confidence = ctx.enumValue(
            obj.optStringOrNull("confidence"),
            CONFIDENCE_VALUES,
            "$.exam.confidence",
            "confidence",
        )

        val sourcesArray = obj.optJSONArrayOrNull("sources", ctx, "$.exam.sources")
        val sources = sourcesArray?.let { parseSources(it, ctx) } ?: emptyList()

        return SyllabusExam(
            examId = examId,
            examName = examName,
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
            notificationUrl = obj.optStringOrNull("notificationUrl"),
        )
    }

    private fun parseSources(array: JSONArray, ctx: Ctx): List<SyllabusSource> {
        val sources = mutableListOf<SyllabusSource>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i)
            if (obj == null) {
                ctx.problem("invalid_type", "$.exam.sources[$i]", "Each source must be an object.")
                continue
            }
            val path = "$.exam.sources[$i]"
            ctx.unknownFields(
                obj,
                setOf("sourceId", "title", "sourceType", "publisher", "url", "publicationDate", "relevantSection", "reliability"),
                path,
            )
            val title = obj.optStringOrNull("title")
            if (title.isNullOrBlank()) ctx.problem("missing_field", "$path.title", "title is required at $path.")
            val sourceId = ctx.id("source", obj.optStringOrNull("sourceId"), title, "$path.sourceId", global = ctx.globalIds)
            val sourceType = obj.optStringOrNull("sourceType")
            if (sourceType == null) {
                if (ctx.mode == ParseMode.STRICT) {
                    ctx.errors += SyllabusImportError("missing_field", "$path.sourceType", "sourceType is required.")
                } else {
                    ctx.warnings += "Missing sourceType at $path; defaulted to 'other'."
                }
            } else if (sourceType !in SOURCE_TYPES) {
                ctx.problem("invalid_enum", "$path.sourceType", "Unknown sourceType '$sourceType' at $path.")
            }
            val reliability = ctx.enumValue(
                obj.optStringOrNull("reliability"),
                RELIABILITY_VALUES,
                "$path.reliability",
                "reliability",
            )
            sources += SyllabusSource(
                sourceId = sourceId,
                title = title.orEmpty(),
                sourceType = sourceType?.takeIf { it in SOURCE_TYPES } ?: "other",
                publisher = obj.optStringOrNull("publisher"),
                url = obj.optStringOrNull("url"),
                publicationDate = obj.optStringOrNull("publicationDate"),
                relevantSection = obj.optStringOrNull("relevantSection"),
                reliability = reliability,
            )
        }
        return sources
    }

    // ------------------------------------------------------------------ stages

    private fun parseStages(array: JSONArray, ctx: Ctx): List<SyllabusStage> {
        val stages = mutableListOf<SyllabusStage>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i)
            if (obj == null) {
                ctx.problem("invalid_type", "$.stages[$i]", "Each stage must be an object.")
                continue
            }
            ctx.unknownFields(
                obj,
                setOf(
                    "stageId", "stageName", "examDate", "preparationDeadline", "totalQuestions",
                    "durationMinutes", "maxMarks", "marksPerCorrect", "negativeMarking", "sections",
                ),
                "$.stages[$i]",
            )
            val stageName = obj.optStringOrNull("stageName")
            if (stageName.isNullOrBlank()) {
                ctx.problem("missing_field", "$.stages[$i].stageName", "stageName is required at $.stages[$i].")
            }
            val stageId = ctx.id("phase", obj.optStringOrNull("stageId"), stageName, "$.stages[$i].stageId", global = ctx.globalIds)
            val totalQuestions = obj.optIntOrNull("totalQuestions", ctx, "$.stages[$i].totalQuestions")
            val durationMinutes = obj.optIntOrNull("durationMinutes", ctx, "$.stages[$i].durationMinutes")
            val maxMarks = obj.optDoubleOrNull("maxMarks", ctx, "$.stages[$i].maxMarks")
            val marksPerCorrect = obj.optDoubleOrNull("marksPerCorrect", ctx, "$.stages[$i].marksPerCorrect")
            val negativeMarking = obj.optDoubleOrNull("negativeMarking", ctx, "$.stages[$i].negativeMarking")
            checkNonNegative(totalQuestions, "$.stages[$i].totalQuestions", "totalQuestions", ctx)
            checkNonNegative(durationMinutes, "$.stages[$i].durationMinutes", "durationMinutes", ctx)
            checkNonNegative(maxMarks, "$.stages[$i].maxMarks", "maxMarks", ctx)
            checkNonNegative(negativeMarking, "$.stages[$i].negativeMarking", "negativeMarking", ctx)
            if (marksPerCorrect != null && marksPerCorrect <= 0) {
                ctx.problem("invalid_range", "$.stages[$i].marksPerCorrect", "marksPerCorrect must be greater than zero.")
            }
            val sectionsArray = obj.optJSONArrayOrNull("sections", ctx, "$.stages[$i].sections")
            val sections = sectionsArray?.let { parseSections(it, ctx, "$.stages[$i].sections") } ?: emptyList()
            stages += SyllabusStage(
                stageId = stageId,
                stageName = stageName.orEmpty(),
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

    private fun parseSections(array: JSONArray, ctx: Ctx, basePath: String): List<SyllabusSection> {
        val sections = mutableListOf<SyllabusSection>()
        val names = mutableSetOf<String>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i)
            if (obj == null) {
                ctx.problem("invalid_type", "$basePath[$i]", "Each section must be an object.")
                continue
            }
            val path = "$basePath[$i]"
            ctx.unknownFields(
                obj,
                setOf(
                    "sectionId", "sectionName", "priority", "mandatory", "included", "questionCount",
                    "marks", "weightagePercent", "weightageBasis", "weightageConfidence", "topics", "notes",
                ),
                path,
            )
            val sectionName = obj.optStringOrNull("sectionName")
            if (sectionName.isNullOrBlank()) ctx.problem("missing_field", "$path.sectionName", "sectionName is required at $path.")
            sectionName?.trim()?.lowercase()?.let { name ->
                if (!names.add(name)) ctx.warnings += "Duplicate section name '$sectionName' at $path."
            }
            val sectionId = ctx.id("subject", obj.optStringOrNull("sectionId"), sectionName, "$path.sectionId", global = ctx.globalIds)
            val priority = obj.optIntOrNull("priority", ctx, "$path.priority")
            if (priority != null && priority !in 1..3) ctx.problem("invalid_range", "$path.priority", "priority must be 1, 2 or 3.")
            val weightagePercent = obj.optDoubleOrNull("weightagePercent", ctx, "$path.weightagePercent")
            checkPercentage(weightagePercent, "$path.weightagePercent", ctx)
            val topicsArray = obj.optJSONArrayOrNull("topics", ctx, "$path.topics")
            val topics = topicsArray?.let { parseTopics(it, ctx, path) } ?: emptyList()
            sections += SyllabusSection(
                sectionId = sectionId,
                sectionName = sectionName.orEmpty(),
                priority = priority?.takeIf { it in 1..3 },
                mandatory = obj.optBooleanOrNull("mandatory", ctx, "$path.mandatory"),
                included = obj.optBooleanOrNull("included", ctx, "$path.included"),
                questionCount = obj.optCountRange("questionCount", ctx, "$path.questionCount"),
                marks = obj.optMarksRange("marks", ctx, "$path.marks"),
                weightagePercent = weightagePercent?.takeIf { it in 0.0..100.0 },
                weightageBasis = ctx.enumValue(obj.optStringOrNull("weightageBasis"), WEIGHTAGE_BASES, "$path.weightageBasis", "weightageBasis"),
                weightageConfidence = ctx.enumValue(obj.optStringOrNull("weightageConfidence"), CONFIDENCE_VALUES, "$path.weightageConfidence", "weightageConfidence"),
                topics = topics,
                notes = obj.optStringOrNull("notes"),
            )
        }
        return sections
    }

    private fun parseTopics(array: JSONArray, ctx: Ctx, basePath: String): List<SyllabusTopic> {
        val topics = mutableListOf<SyllabusTopic>()
        val names = mutableSetOf<String>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i)
            if (obj == null) {
                ctx.problem("invalid_type", "$basePath.topics[$i]", "Each topic must be an object.")
                continue
            }
            val path = "$basePath.topics[$i]"
            ctx.unknownFields(
                obj,
                setOf(
                    "topicId", "topicName", "priority", "difficulty", "mandatory", "included", "description",
                    "prerequisites", "questionCount", "marks", "weightagePercent", "weightageBasis",
                    "weightageConfidence", "subtopics", "learningObjectives", "sourceIds", "notes",
                    "estimatedHours", "targetCompletionDate",
                ),
                path,
            )
            val topicName = obj.optStringOrNull("topicName")
            if (topicName.isNullOrBlank()) ctx.problem("missing_field", "$path.topicName", "topicName is required at $path.")
            topicName?.trim()?.lowercase()?.let { name ->
                if (!names.add(name)) ctx.warnings += "Duplicate topic name '$topicName' at $path."
            }
            val topicId = ctx.id("topic", obj.optStringOrNull("topicId"), topicName, "$path.topicId", global = ctx.globalIds)
            val priority = obj.optIntOrNull("priority", ctx, "$path.priority")
            if (priority != null && priority !in 1..3) ctx.problem("invalid_range", "$path.priority", "priority must be 1, 2 or 3.")
            val weightagePercent = obj.optDoubleOrNull("weightagePercent", ctx, "$path.weightagePercent")
            checkPercentage(weightagePercent, "$path.weightagePercent", ctx)
            val estimatedHours = obj.optDoubleOrNull("estimatedHours", ctx, "$path.estimatedHours")
            checkNonNegative(estimatedHours, "$path.estimatedHours", "estimatedHours", ctx)
            val subtopicsArray = obj.optJSONArrayOrNull("subtopics", ctx, "$path.subtopics")
            val subtopics = subtopicsArray?.let { parseSubtopics(it, ctx, path) } ?: emptyList()
            topics += SyllabusTopic(
                topicId = topicId,
                topicName = topicName.orEmpty(),
                priority = priority?.takeIf { it in 1..3 },
                difficulty = ctx.enumValue(obj.optStringOrNull("difficulty"), DIFFICULTY_VALUES, "$path.difficulty", "difficulty"),
                mandatory = obj.optBooleanOrNull("mandatory", ctx, "$path.mandatory"),
                included = obj.optBooleanOrNull("included", ctx, "$path.included"),
                description = obj.optStringOrNull("description"),
                prerequisites = obj.optStringList("prerequisites", ctx, "$path.prerequisites"),
                questionCount = obj.optCountRange("questionCount", ctx, "$path.questionCount"),
                marks = obj.optMarksRange("marks", ctx, "$path.marks"),
                weightagePercent = weightagePercent?.takeIf { it in 0.0..100.0 },
                weightageBasis = ctx.enumValue(obj.optStringOrNull("weightageBasis"), WEIGHTAGE_BASES, "$path.weightageBasis", "weightageBasis"),
                weightageConfidence = ctx.enumValue(obj.optStringOrNull("weightageConfidence"), CONFIDENCE_VALUES, "$path.weightageConfidence", "weightageConfidence"),
                subtopics = subtopics,
                learningObjectives = obj.optStringList("learningObjectives", ctx, "$path.learningObjectives"),
                sourceIds = obj.optStringList("sourceIds", ctx, "$path.sourceIds"),
                notes = obj.optStringOrNull("notes"),
                estimatedHours = estimatedHours?.takeIf { it > 0 },
                targetCompletionDate = obj.optStringOrNull("targetCompletionDate"),
            )
        }
        return topics
    }

    private fun parseSubtopics(array: JSONArray, ctx: Ctx, basePath: String): List<SyllabusSubtopic> {
        val subtopics = mutableListOf<SyllabusSubtopic>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i)
            if (obj == null) {
                ctx.problem("invalid_type", "$basePath.subtopics[$i]", "Each subtopic must be an object.")
                continue
            }
            val path = "$basePath.subtopics[$i]"
            ctx.unknownFields(
                obj,
                setOf(
                    "subtopicId", "subtopicName", "difficulty", "mandatory", "included", "description",
                    "questionCount", "marks", "weightagePercent", "weightageBasis", "weightageConfidence",
                    "sourceIds", "notes", "estimatedHours",
                ),
                path,
            )
            val subtopicName = obj.optStringOrNull("subtopicName")
            if (subtopicName.isNullOrBlank()) ctx.problem("missing_field", "$path.subtopicName", "subtopicName is required at $path.")
            val subtopicId = ctx.id("subtopic", obj.optStringOrNull("subtopicId"), subtopicName, "$path.subtopicId", global = ctx.globalIds)
            val weightagePercent = obj.optDoubleOrNull("weightagePercent", ctx, "$path.weightagePercent")
            checkPercentage(weightagePercent, "$path.weightagePercent", ctx)
            val estimatedHours = obj.optDoubleOrNull("estimatedHours", ctx, "$path.estimatedHours")
            checkNonNegative(estimatedHours, "$path.estimatedHours", "estimatedHours", ctx)
            subtopics += SyllabusSubtopic(
                subtopicId = subtopicId,
                subtopicName = subtopicName.orEmpty(),
                difficulty = ctx.enumValue(obj.optStringOrNull("difficulty"), DIFFICULTY_VALUES, "$path.difficulty", "difficulty"),
                mandatory = obj.optBooleanOrNull("mandatory", ctx, "$path.mandatory"),
                included = obj.optBooleanOrNull("included", ctx, "$path.included"),
                description = obj.optStringOrNull("description"),
                questionCount = obj.optCountRange("questionCount", ctx, "$path.questionCount"),
                marks = obj.optMarksRange("marks", ctx, "$path.marks"),
                weightagePercent = weightagePercent?.takeIf { it in 0.0..100.0 },
                weightageBasis = ctx.enumValue(obj.optStringOrNull("weightageBasis"), WEIGHTAGE_BASES, "$path.weightageBasis", "weightageBasis"),
                weightageConfidence = ctx.enumValue(obj.optStringOrNull("weightageConfidence"), CONFIDENCE_VALUES, "$path.weightageConfidence", "weightageConfidence"),
                sourceIds = obj.optStringList("sourceIds", ctx, "$path.sourceIds"),
                notes = obj.optStringOrNull("notes"),
                estimatedHours = estimatedHours?.takeIf { it > 0 },
            )
        }
        return subtopics
    }

    // ------------------------------------------------------------------ resources

    private fun parseResources(array: JSONArray, ctx: Ctx): List<SyllabusResource> {
        val resources = mutableListOf<SyllabusResource>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i)
            if (obj == null) {
                ctx.problem("invalid_type", "$.resources[$i]", "Each learning material must be an object.")
                continue
            }
            val path = "$.resources[$i]"
            ctx.unknownFields(
                obj,
                setOf(
                    "resourceId", "title", "resourceType", "url", "author", "stageId", "sectionId",
                    "topicId", "subtopicId", "contentDurationMinutes", "pageCount", "pageStart", "pageEnd",
                    "totalUnits", "estimatedStudyMinutes", "sourceIds", "provenance", "confidence",
                    "notes", "playlistItems", "metadataJson",
                ),
                path,
            )
            val title = obj.optStringOrNull("title")
            if (title.isNullOrBlank()) ctx.problem("missing_field", "$path.title", "title is required at $path.")
            val resourceId = ctx.id("resource", obj.optStringOrNull("resourceId"), title, "$path.resourceId", global = ctx.globalIds)
            val rawType = obj.optStringOrNull("resourceType")
            val normalizedType = ResourceTypeAliases.normalize(rawType)
            if (normalizedType == null) {
                if (rawType.isNullOrBlank()) {
                    ctx.problem("missing_field", "$path.resourceType", "resourceType is required at $path.")
                } else {
                    ctx.problem("invalid_enum", "$path.resourceType", "Unknown resourceType '$rawType' at $path; using OTHER.")
                }
            }
            val contentDuration = obj.optDoubleOrNull("contentDurationMinutes", ctx, "$path.contentDurationMinutes")
            val pageCountInt = obj.optIntOrNull("pageCount", ctx, "$path.pageCount")
            val pageStart = obj.optIntOrNull("pageStart", ctx, "$path.pageStart")
            val pageEnd = obj.optIntOrNull("pageEnd", ctx, "$path.pageEnd")
            val totalUnits = obj.optDoubleOrNull("totalUnits", ctx, "$path.totalUnits")
            val estimatedStudyMinutes = obj.optDoubleOrNull("estimatedStudyMinutes", ctx, "$path.estimatedStudyMinutes")
            listOf(contentDuration, estimatedStudyMinutes).forEach {
                checkNonNegative(it, path, "duration", ctx)
            }
            listOfNotNull(pageCountInt, pageStart, pageEnd).forEach { value ->
                checkNonNegative(value, path, "page value", ctx)
            }
            if (pageStart != null && pageEnd != null && pageStart > pageEnd) {
                ctx.problem("invalid_range", path, "pageStart cannot be greater than pageEnd at $path.")
            }
            val playlistItems = obj.optJSONArrayOrNull("playlistItems", ctx, "$path.playlistItems")
                ?.let { parsePlaylistItems(it, ctx, path) } ?: emptyList()
            val computedTotal = totalUnits
                ?: pageCountInt?.toDouble()
                ?: playlistItems.mapNotNull { it.durationMinutes }.takeIf { it.isNotEmpty() }?.sum()
            resources += SyllabusResource(
                resourceId = resourceId,
                title = title.orEmpty(),
                resourceType = (normalizedType ?: ResourceType.OTHER).name,
                url = obj.optStringOrNull("url"),
                author = obj.optStringOrNull("author"),
                stageId = obj.optStringOrNull("stageId"),
                sectionId = obj.optStringOrNull("sectionId"),
                topicId = obj.optStringOrNull("topicId"),
                subtopicId = obj.optStringOrNull("subtopicId"),
                contentDurationMinutes = contentDuration?.takeIf { it >= 0 },
                pageCount = pageCountInt?.takeIf { it >= 0 },
                pageStart = pageStart?.takeIf { it >= 0 },
                pageEnd = pageEnd?.takeIf { it >= 0 },
                totalUnits = computedTotal,
                estimatedStudyMinutes = estimatedStudyMinutes?.takeIf { it >= 0 },
                sourceIds = obj.optStringList("sourceIds", ctx, "$path.sourceIds"),
                provenance = ctx.enumValue(obj.optStringOrNull("provenance"), PROVENANCE_VALUES, "$path.provenance", "provenance"),
                confidence = ctx.enumValue(obj.optStringOrNull("confidence"), CONFIDENCE_VALUES, "$path.confidence", "confidence"),
                notes = obj.optStringOrNull("notes"),
                playlistItems = playlistItems,
                metadataJson = obj.optStringOrNull("metadataJson"),
            )
        }
        return resources
    }

    private fun parsePlaylistItems(array: JSONArray, ctx: Ctx, basePath: String): List<SyllabusPlaylistItem> {
        val items = mutableListOf<SyllabusPlaylistItem>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i)
            if (obj == null) {
                ctx.problem("invalid_type", "$basePath.playlistItems[$i]", "Each playlist item must be an object.")
                continue
            }
            val path = "$basePath.playlistItems[$i]"
            ctx.unknownFields(obj, setOf("itemId", "title", "url", "durationMinutes", "topicId"), path)
            val title = obj.optStringOrNull("title")
            if (title.isNullOrBlank()) ctx.problem("missing_field", "$path.title", "title is required at $path.")
            val itemId = ctx.id("video", obj.optStringOrNull("itemId"), title, "$path.itemId", global = ctx.globalIds)
            val duration = obj.optDoubleOrNull("durationMinutes", ctx, "$path.durationMinutes")
            checkNonNegative(duration, "$path.durationMinutes", "durationMinutes", ctx)
            items += SyllabusPlaylistItem(
                itemId = itemId,
                title = title.orEmpty(),
                url = obj.optStringOrNull("url"),
                durationMinutes = duration?.takeIf { it >= 0 },
                topicId = obj.optStringOrNull("topicId"),
            )
        }
        return items
    }

    // ------------------------------------------------------------------ references

    /**
     * Filters source/prerequisite references. In strict mode every dangling
     * reference is a fatal error; in lenient mode the reference is removed from
     * the returned document and reported as a warning plus an unresolved entry.
     */
    private fun repairReferences(
        stages: List<SyllabusStage>,
        sourceIds: Set<String>,
        topicIds: Set<String>,
        ctx: Ctx,
    ): List<SyllabusStage> {
        val strict = ctx.mode == ParseMode.STRICT

        fun keepSources(ids: List<String>, path: String): List<String> {
            val kept = mutableListOf<String>()
            ids.forEachIndexed { index, id ->
                if (id in sourceIds) {
                    kept += id
                } else {
                    val message = "Unknown source '$id' at $path[$index]."
                    if (strict) {
                        ctx.errors += SyllabusImportError("invalid_reference", "$path[$index]", message)
                    } else {
                        ctx.warnings += "$message The reference was dropped."
                        ctx.unresolved += "$path[$index] -> $id"
                    }
                }
            }
            return kept
        }

        fun keepPrerequisites(topic: SyllabusTopic, path: String): List<String> {
            val kept = mutableListOf<String>()
            topic.prerequisites.forEachIndexed { index, id ->
                when {
                    id == topic.topicId -> {
                        val message = "A topic cannot be its own prerequisite at $path[$index]."
                        if (strict) {
                            ctx.errors += SyllabusImportError("invalid_prerequisite", "$path[$index]", message)
                        } else {
                            ctx.warnings += message
                        }
                    }
                    id !in topicIds -> {
                        val message = "Unknown prerequisite topic '$id' at $path[$index]."
                        if (strict) {
                            ctx.errors += SyllabusImportError("invalid_reference", "$path[$index]", message)
                        } else {
                            ctx.warnings += "$message The reference was dropped."
                            ctx.unresolved += "$path[$index] -> $id"
                        }
                    }
                    else -> kept += id
                }
            }
            return kept
        }

        return stages.mapIndexed { stageIndex, stage ->
            stage.copy(
                sections = stage.sections.mapIndexed { sectionIndex, section ->
                    section.copy(
                        topics = section.topics.mapIndexed { topicIndex, topic ->
                            val path = "$.stages[$stageIndex].sections[$sectionIndex].topics[$topicIndex]"
                            topic.copy(
                                sourceIds = keepSources(topic.sourceIds, "$path.sourceIds"),
                                prerequisites = keepPrerequisites(topic, "$path.prerequisites"),
                                subtopics = topic.subtopics.mapIndexed { subIndex, subtopic ->
                                    subtopic.copy(
                                        sourceIds = keepSources(
                                            subtopic.sourceIds,
                                            "$path.subtopics[$subIndex].sourceIds",
                                        ),
                                    )
                                },
                            )
                        },
                    )
                },
            )
        }
    }

    private fun repairedResourcesSourceRefs(
        resources: List<SyllabusResource>,
        sourceIds: Set<String>,
        ctx: Ctx,
    ): List<SyllabusResource> = resources.mapIndexed { index, resource ->
        val path = "$.resources[$index].sourceIds"
        val kept = mutableListOf<String>()
        resource.sourceIds.forEachIndexed { sourceIndex, id ->
            if (id in sourceIds) {
                kept += id
            } else {
                val message = "Unknown source '$id' at $path[$sourceIndex]."
                if (ctx.mode == ParseMode.STRICT) {
                    ctx.errors += SyllabusImportError("invalid_reference", "$path[$sourceIndex]", message)
                } else {
                    ctx.warnings += "$message The reference was dropped."
                    ctx.unresolved += "$path[$sourceIndex] -> $id"
                }
            }
        }
        resource.copy(sourceIds = kept)
    }

    private fun validateResourceParents(
        resources: List<SyllabusResource>,
        stages: List<SyllabusStage>,
        subtopicIds: Set<String>,
        ctx: Ctx,
        knownReferences: KnownImportReferences = KnownImportReferences(),
    ): List<SyllabusResource> {
        val stageIds = stages.map { it.stageId }.toSet() + knownReferences.stageIds
        val sectionIds = stages.flatMap { it.sections }.map { it.sectionId }.toSet() +
            knownReferences.sectionIds
        val topicIds = collectTopicIds(stages) + knownReferences.topicIds
        return resources.mapIndexed { index, resource ->
            val path = "$.resources[$index]"
            fun check(id: String?, valid: Set<String>, label: String): String? {
                if (id == null) return null
                if (id in valid) return id
                val message = "Unknown $label '$id' at $path."
                if (ctx.mode == ParseMode.STRICT) {
                    ctx.errors += SyllabusImportError("invalid_reference", path, message)
                    return id
                }
                ctx.warnings += message + " The reference was dropped."
                ctx.unresolved += "$path.$label -> $id"
                return null
            }
            resource.copy(
                stageId = check(resource.stageId, stageIds, "stageId"),
                sectionId = check(resource.sectionId, sectionIds, "sectionId"),
                topicId = check(resource.topicId, topicIds, "topicId"),
                subtopicId = check(resource.subtopicId, subtopicIds, "subtopicId"),
            )
        }
    }

    private fun collectTopicIds(stages: List<SyllabusStage>): Set<String> {
        val ids = mutableSetOf<String>()
        stages.forEach { stage ->
            stage.sections.forEach { section ->
                section.topics.forEach { topic -> ids += topic.topicId }
            }
        }
        return ids
    }

    private fun collectSubtopicIds(stages: List<SyllabusStage>): Set<String> {
        val ids = mutableSetOf<String>()
        stages.forEach { stage ->
            stage.sections.forEach { section ->
                section.topics.forEach { topic -> topic.subtopics.forEach { ids += it.subtopicId } }
            }
        }
        return ids
    }

    // ------------------------------------------------------------------ helpers

    private fun detach(ctx: Ctx): List<SyllabusImportError> = ctx.errors.toList()

    private fun normalize(text: String): String =
        text.replace("\uFEFF", "")
            .replace(Regex("[\u200B-\u200D]"), "")
            .replace("\r\n", "\n")
            .replace('\r', '\n')

    /**
     * True when the text starts JSON or a fenced block but never closes it.
     * Used to tell "the AI reply was cut off" apart from "there is no JSON".
     */
    private fun looksTruncated(text: String): Boolean {
        var depth = 0
        var inString = false
        var escaped = false
        for (char in text) {
            if (inString) {
                when {
                    escaped -> escaped = false
                    char == '\\' -> escaped = true
                    char == '"' -> inString = false
                }
                continue
            }
            when (char) {
                '"' -> inString = true
                '{' -> depth++
                '}' -> depth--
            }
        }
        val fences = Regex("```").findAll(text).count()
        return depth > 0 || inString || fences % 2 == 1
    }

    /**
     * Balanced-brace scanner. Unlike a greedy first-`{`/last-`}` slice, this
     * skips braces inside JSON strings and stops at the end of each complete
     * object, so trailing prose containing `}` cannot corrupt the JSON.
     *
     * Returns every candidate object in document order (fenced blocks first),
     * letting the caller skip an accidental `{...}` in the surrounding prose.
     */
    internal fun extractJsonCandidates(text: String): List<String> {
        val candidates = mutableListOf<String>()
        val fenced = Regex("```(?:json)?\\s*", RegexOption.IGNORE_CASE).findAll(text)
        val fencedRanges = mutableListOf<IntRange>()
        for (match in fenced) {
            val bodyStart = match.range.last + 1
            val bodyEnd = text.indexOf("```", bodyStart).let { if (it < 0) text.length else it }
            fencedRanges += bodyStart until bodyEnd
            candidates += balancedObjects(text.substring(bodyStart, bodyEnd))
        }
        // Skip the fenced regions when scanning the whole text so a fenced body
        // is not reported twice.
        val rest = buildString {
            var index = 0
            for (range in fencedRanges) {
                if (range.first > index) append(text, index, range.first)
                append(" ")
                index = maxOf(index, range.last + 1)
            }
            if (index < text.length) append(text, index, text.length)
        }
        candidates += balancedObjects(rest)
        return candidates.distinct()
    }

    private fun balancedObjects(text: String): List<String> {
        val objects = mutableListOf<String>()
        var from = 0
        while (true) {
            val start = text.indexOf('{', from)
            if (start < 0) return objects
            var depth = 0
            var inString = false
            var escaped = false
            var end = -1
            for (index in start until text.length) {
                val char = text[index]
                if (inString) {
                    when {
                        escaped -> escaped = false
                        char == '\\' -> escaped = true
                        char == '"' -> inString = false
                    }
                    continue
                }
                when (char) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) {
                            end = index
                            break
                        }
                    }
                }
            }
            if (end < 0) return objects
            objects += text.substring(start, end + 1)
            from = end + 1
        }
    }

    private fun checkNonNegative(value: Int?, path: String, label: String, ctx: Ctx) {
        if (value != null && value < 0) ctx.problem("invalid_range", path, "$label cannot be negative.")
    }

    private fun checkNonNegative(value: Double?, path: String, label: String, ctx: Ctx) {
        if (value != null && value < 0) ctx.problem("invalid_range", path, "$label cannot be negative.")
    }

    private fun checkPercentage(value: Double?, path: String, ctx: Ctx) {
        if (value != null && (value < 0 || value > 100)) {
            ctx.problem("invalid_range", path, "weightagePercent must be between 0 and 100.")
        }
    }

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key).trim().takeIf { it.isNotEmpty() && it != "null" }

    private fun JSONObject.optIntOrNull(key: String, ctx: Ctx, path: String): Int? {
        if (!has(key) || isNull(key)) return null
        return when (val value = get(key)) {
            is Number -> value.toInt()
            is String -> value.trim().toIntOrNull() ?: run {
                ctx.problem("invalid_type", path, "Expected an integer at $path.")
                null
            }
            else -> {
                ctx.problem("invalid_type", path, "Expected an integer at $path.")
                null
            }
        }
    }

    private fun JSONObject.optDoubleOrNull(key: String, ctx: Ctx, path: String): Double? {
        if (!has(key) || isNull(key)) return null
        return when (val value = get(key)) {
            is Number -> value.toDouble()
            is String -> value.trim().toDoubleOrNull() ?: run {
                ctx.problem("invalid_type", path, "Expected a number at $path.")
                null
            }
            else -> {
                ctx.problem("invalid_type", path, "Expected a number at $path.")
                null
            }
        }
    }

    private fun JSONObject.optBooleanOrNull(key: String, ctx: Ctx, path: String): Boolean? {
        if (!has(key) || isNull(key)) return null
        return when (val value = get(key)) {
            is Boolean -> value
            is String -> when (value.trim().lowercase()) {
                "true" -> true
                "false" -> false
                else -> {
                    ctx.problem("invalid_type", path, "Expected true or false at $path.")
                    null
                }
            }
            else -> {
                ctx.problem("invalid_type", path, "Expected true or false at $path.")
                null
            }
        }
    }

    private fun JSONObject.optJSONArrayOrNull(key: String, ctx: Ctx, path: String): JSONArray? {
        if (!has(key) || isNull(key)) return null
        return when (val value = get(key)) {
            is JSONArray -> value
            else -> {
                ctx.problem("invalid_type", path, "Expected an array at $path.")
                null
            }
        }
    }

    private fun JSONObject.optJSONObjectOrNull(key: String, ctx: Ctx, path: String): JSONObject? {
        if (!has(key) || isNull(key)) return null
        return when (val value = get(key)) {
            is JSONObject -> value
            else -> {
                ctx.problem("invalid_type", path, "Expected an object at $path.")
                null
            }
        }
    }

    private fun JSONObject.optStringList(key: String, ctx: Ctx, path: String): List<String> {
        if (!has(key) || isNull(key)) return emptyList()
        return when (val value = get(key)) {
            is JSONArray -> {
                val result = mutableListOf<String>()
                for (i in 0 until value.length()) {
                    val item = value.opt(i)
                    if (item is String) {
                        item.trim().takeIf { it.isNotEmpty() }?.let { result += it }
                    } else {
                        ctx.problem("invalid_type", "$path[$i]", "Expected a string at $path[$i].")
                    }
                }
                result
            }
            else -> {
                ctx.problem("invalid_type", path, "Expected an array at $path.")
                emptyList()
            }
        }
    }

    private fun JSONObject.optCountRange(key: String, ctx: Ctx, path: String): SyllabusCountRange? {
        if (!has(key) || isNull(key)) return null
        val obj = optJSONObjectOrNull(key, ctx, path) ?: return null
        val min = obj.optIntOrNull("min", ctx, "$path.min")
        val max = obj.optIntOrNull("max", ctx, "$path.max")
        val likely = obj.optIntOrNull("likely", ctx, "$path.likely")
        if (min != null && min < 0) ctx.problem("invalid_range", "$path.min", "min cannot be negative.")
        if (max != null && max < 0) ctx.problem("invalid_range", "$path.max", "max cannot be negative.")
        if (likely != null && likely < 0) ctx.problem("invalid_range", "$path.likely", "likely cannot be negative.")
        if (min != null && max != null && min > max) ctx.problem("invalid_range", path, "min cannot be greater than max.")
        if (min != null && likely != null && min > likely) ctx.problem("invalid_range", path, "min cannot be greater than likely.")
        if (likely != null && max != null && likely > max) ctx.problem("invalid_range", path, "likely cannot be greater than max.")
        return SyllabusCountRange(
            min = min,
            max = max,
            likely = likely,
            basis = ctx.enumValue(obj.optStringOrNull("basis"), WEIGHTAGE_BASES, "$path.basis", "basis"),
            confidence = ctx.enumValue(obj.optStringOrNull("confidence"), CONFIDENCE_VALUES, "$path.confidence", "confidence"),
        )
    }

    private fun JSONObject.optMarksRange(key: String, ctx: Ctx, path: String): SyllabusMarksRange? {
        if (!has(key) || isNull(key)) return null
        val obj = optJSONObjectOrNull(key, ctx, path) ?: return null
        val min = obj.optDoubleOrNull("min", ctx, "$path.min")
        val max = obj.optDoubleOrNull("max", ctx, "$path.max")
        val likely = obj.optDoubleOrNull("likely", ctx, "$path.likely")
        if (min != null && min < 0) ctx.problem("invalid_range", "$path.min", "min cannot be negative.")
        if (max != null && max < 0) ctx.problem("invalid_range", "$path.max", "max cannot be negative.")
        if (likely != null && likely < 0) ctx.problem("invalid_range", "$path.likely", "likely cannot be negative.")
        if (min != null && max != null && min > max) ctx.problem("invalid_range", path, "min cannot be greater than max.")
        if (min != null && likely != null && min > likely) ctx.problem("invalid_range", path, "min cannot be greater than likely.")
        if (likely != null && max != null && likely > max) ctx.problem("invalid_range", path, "likely cannot be greater than max.")
        return SyllabusMarksRange(
            min = min,
            max = max,
            likely = likely,
            basis = ctx.enumValue(obj.optStringOrNull("basis"), WEIGHTAGE_BASES, "$path.basis", "basis"),
            confidence = ctx.enumValue(obj.optStringOrNull("confidence"), CONFIDENCE_VALUES, "$path.confidence", "confidence"),
        )
    }
}
