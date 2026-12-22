package com.preppilot.app.domain.syllabusimport

/**
 * A study-material reference supplied by the user on the import form.
 *
 * It is deliberately not a URL-only type: people often paste things such as
 * "R. S. Aggarwal Quantitative Aptitude, chapter 7".
 */
data class MaterialLink(
    val url: String,
    val label: String? = null,
    val type: String? = null,
)

/** A compact view of the existing syllabus, injected into materials prompts. */
data class ExistingSyllabusOutline(
    val stages: List<ExistingStageOutline> = emptyList(),
) {
    val topicCount: Int get() = stages.sumOf { it.sections.sumOf { section -> section.topics.size } }
}

data class ExistingStageOutline(
    val stageKey: String,
    val stageName: String,
    val sections: List<ExistingSectionOutline> = emptyList(),
)

data class ExistingSectionOutline(
    val sectionKey: String,
    val sectionName: String,
    val topics: List<ExistingTopicOutline> = emptyList(),
)

data class ExistingTopicOutline(
    val topicKey: String,
    val topicName: String,
    val subtopics: List<ExistingSubtopicOutline> = emptyList(),
)

data class ExistingSubtopicOutline(
    val subtopicKey: String,
    val subtopicName: String,
)

data class PromptTemplate(
    val id: String,
    val version: Int,
    val documentType: String,
    val schemaVersion: Int,
    val build: (SyllabusResearchRequest) -> String,
)

object SyllabusPromptTemplates {

    const val SYLLABUS_RESEARCH_ID = "syllabus-research"
    const val LEARNING_MATERIALS_ID = "learning-materials"
    const val DOCUMENT_TYPE = SyllabusImportParser.DOCUMENT_TYPE
    const val SCHEMA_VERSION = SyllabusImportParser.CURRENT_SCHEMA_VERSION
    private const val MAX_OUTLINE_TOPICS = 300

    val SYLLABUS_RESEARCH = PromptTemplate(
        id = SYLLABUS_RESEARCH_ID,
        version = 2,
        documentType = DOCUMENT_TYPE,
        schemaVersion = SCHEMA_VERSION,
        build = { request -> buildSyllabusPrompt(request) },
    )

    val LEARNING_MATERIALS = PromptTemplate(
        id = LEARNING_MATERIALS_ID,
        version = 1,
        documentType = DOCUMENT_TYPE,
        schemaVersion = SCHEMA_VERSION,
        build = { request -> buildMaterialsPrompt(request) },
    )

    fun forMode(mode: ImportMode): PromptTemplate = when (mode) {
        ImportMode.MATERIALS_ONLY -> LEARNING_MATERIALS
        ImportMode.FULL_UPDATE, ImportMode.INITIAL -> SYLLABUS_RESEARCH
    }

    // ------------------------------------------------------------- syllabus

    private fun buildSyllabusPrompt(request: SyllabusResearchRequest): String {
        require(request.examName.isNotBlank()) { "examName is required." }
        return buildString {
            appendLine("PREPPILOT SYLLABUS RESEARCH PROMPT")
            appendLine("Template: $SYLLABUS_RESEARCH_ID v${SYLLABUS_RESEARCH.version}")
            appendLine()
            appendLine("You are helping a student prepare for an examination. Research the syllabus")
            appendLine("and return data in the exact PrepPilot interchange format below.")
            appendLine()
            appendLine("A. CONTEXT")
            append(context(request))
            appendLine()
            appendLine("B. RESEARCH INSTRUCTIONS")
            appendLine("1. Prioritise the official notification, official syllabus and official exam website.")
            appendLine("2. Identify the exact target post and the syllabus applicable to that post.")
            appendLine("3. Do not confuse this exam with similar exams, posts, years or stages.")
            appendLine("4. Verify the exam pattern: stages, sections, question counts, marks, duration and negative marking.")
            appendLine("5. Extract subjects, topics and subtopics from the official syllabus.")
            appendLine("6. Identify marks and question counts only where officially available.")
            appendLine("7. Analyse previous-year questions only when sources are available and clearly label them as historical.")
            appendLine("8. Distinguish official syllabus content from inferred topic breakdowns.")
            appendLine("9. Estimate topic importance or priority only when evidence supports the estimate.")
            appendLine("10. Identify discrepancies between sources instead of silently choosing one answer.")
            appendLine("11. Explicitly report missing information.")
            appendLine("12. Provide source references for important facts.")
            appendLine("13. Do not hallucinate numerical weightage, marks or question counts.")
            appendLine("14. List at least one learning material per major topic when a credible resource is known.")
            appendLine("15. Return only valid JSON in one fenced json block, in the required format.")
            appendLine("16. Include the notification URL supplied by the user in exam.notificationUrl.")
            appendLine()
            appendLine("C. RESEARCH QUALITY AND PROVENANCE")
            appendLine("Clearly distinguish and label every value:")
            appendLine("- official: confirmed by the official notification or syllabus.")
            appendLine("- estimated: a calculation or a considered estimate.")
            appendLine("- inferred: derived from an indirect source or a topic breakdown.")
            appendLine("- unknown: not available; use null for numbers.")
            appendLine("For sources use reliability: official, high, medium or low.")
            appendLine("For resources use provenance: official, estimated, inferred, unknown or user_provided.")
            appendLine("Use confidence high, medium or low on exam, sections, topics and resources.")
            appendLine()
            appendLine("If sources conflict, show the conflict in the discrepancies array.")
            appendLine()
            appendLine("D. OUTPUT REQUIREMENTS")
            appendLine("Return exactly one fenced code block labelled json.")
            appendLine("Open it with ```json on its own line, put the JSON object inside, and close it")
            appendLine("with ``` on its own line. Do not add any text before or after the block.")
            appendLine("Do not include comments inside JSON.")
            appendLine("Use exact field names from the schema below.")
            appendLine("Use null for unknown numerical values.")
            appendLine("Use empty arrays for unavailable lists.")
            appendLine("Never fabricate official information.")
            appendLine()
            appendLine("E. REQUIRED JSON SCHEMA")
            appendLine(SchemaBlock.v2())
            appendLine()
            appendLine("F. MATERIAL RULES")
            appendLine("Add a top-level resources array. Each material must reference at least one parent")
            appendLine("(stageId, sectionId, topicId or subtopicId) using the IDs you returned above.")
            appendLine("Classify resourceType using a stable type such as VIDEO, PLAYLIST, ONE_SHOT,")
            appendLine("TEXTBOOK, EBOOK, PDF, PDF_NOTES, NOTES, PYQ, MOCK_TEST, WEBSITE or OTHER.")
            appendLine("For a playlist, list every video in playlistItems with its own title, URL and duration.")
            appendLine("For a book or PDF, provide pageCount or pageStart/pageEnd. Provide")
            appendLine("contentDurationMinutes for videos. Provide estimatedStudyMinutes only as a")
            appendLine("transparent estimate. Put extra provider metadata in metadataJson as a JSON string.")
            appendLine()
            appendLine("G. MINIMAL SKELETON")
            appendLine(skeleton(request))
            appendLine()
            appendLine("Return one JSON object inside a single ```json block and nothing else.")
        }
    }

    // ------------------------------------------------------------- materials

    private fun buildMaterialsPrompt(request: SyllabusResearchRequest): String {
        require(request.examName.isNotBlank()) { "examName is required." }
        val outline = request.existingSyllabus
        return buildString {
            appendLine("PREPPILOT LEARNING MATERIALS PROMPT")
            appendLine("Template: $LEARNING_MATERIALS_ID v${LEARNING_MATERIALS.version}")
            appendLine()
            appendLine("You are adding study materials to an existing PrepPilot syllabus.")
            appendLine("Do NOT re-invent or change the syllabus. Return learning materials only.")
            appendLine()
            appendLine("A. CONTEXT")
            append(context(request))
            appendLine()
            appendLine("B. INCREMENTAL RULES")
            appendLine("1. Return exactly one JSON object in the schema below.")
            appendLine("2. Set schemaVersion to $SCHEMA_VERSION and stages to an empty array: \"stages\": [].")
            appendLine("3. Put every material in the top-level resources array.")
            appendLine("4. Reference existing records by the exact keys listed in section C.")
            appendLine("5. Do not create new topics, sections or stages.")
            appendLine("6. Do not change or repeat the syllabus structure.")
            appendLine("7. If a link cannot be mapped to an existing topic, leave the topic reference")
            appendLine("   off and explain it in warnings instead of inventing a new topic.")
            appendLine("8. Prefer official or user-provided material. Mark provenance honestly.")
            appendLine("9. Return exactly one fenced code block labelled json: ```json on its own")
            appendLine("   line, then the JSON object, then ``` on its own line. Do not add any")
            appendLine("   text outside the block.")
            appendLine()
            appendLine("C. EXISTING SYLLABUS OUTLINE (use these keys)")
            append(outlineBlock(outline))
            appendLine()
            appendLine("D. REQUIRED JSON SCHEMA")
            appendLine(SchemaBlock.v2())
            appendLine()
            appendLine("E. MATERIAL RULES")
            appendLine("Each resource needs resourceId, title and resourceType.")
            appendLine("Use stageId, sectionId, topicId or subtopicId exactly as listed above.")
            appendLine("For a YouTube playlist use resourceType PLAYLIST and list each video in")
            appendLine("playlistItems with itemId, title, url, durationMinutes and topicId.")
            appendLine("For books and PDFs provide pageCount or pageStart/pageEnd.")
            appendLine("For videos provide contentDurationMinutes. estimatedStudyMinutes is an estimate.")
            appendLine("Example resource object: {\"resourceId\":\"res-1\",\"title\":\"Percentage\",")
            appendLine("\"resourceType\":\"VIDEO\",\"url\":\"https://example.com\",\"topicId\":\"topic-1\",")
            appendLine("\"contentDurationMinutes\":60,\"provenance\":\"official\",\"confidence\":\"high\"}")
            appendLine()
            appendLine("Return one JSON object inside a single ```json block and nothing else.")
        }
    }

    // ------------------------------------------------------------- shared

    private fun context(request: SyllabusResearchRequest): String = buildString {
        appendLine("Exam: ${request.examName.trim()}")
        appendLine("Conducting body: ${request.conductingBody?.trim().orUnknown()}")
        appendLine("Exam authority: ${(request.examAuthority ?: request.conductingBody)?.trim().orUnknown()}")
        appendLine("Exam year/cycle: ${request.examYear?.trim().orUnknown()}")
        appendLine("Target post: ${request.targetPost?.trim().orUnknown()}")
        appendLine("Exam stage: ${request.stageName?.trim().orUnknown()}")
        appendLine("Target exam date: ${request.examDate?.trim().orUnknown()}")
        appendLine("Official source available: ${request.officialSourceAvailable}")
        appendLine("Official notification available: ${request.hasNotification}")
        appendLine("Notification / advertisement link: ${request.notificationUrl?.trim().orUnknown()}")
        appendLine("Language preference: ${request.language.trim().ifBlank { "English" }}")
        appendLine("Well-known examination: ${request.wellKnownExam?.toString() ?: "unknown"}")
        val instructions = request.additionalInstructions?.trim().takeUnless { it.isNullOrEmpty() }
            ?: request.additionalContext?.trim()
        if (!instructions.isNullOrBlank()) {
            appendLine("Additional instructions: $instructions")
        }
        if (request.materialLinks.isNotEmpty()) {
            appendLine("Study material links supplied by the user:")
            request.materialLinks.forEachIndexed { index, link ->
                val label = link.label?.trim()?.takeIf { it.isNotEmpty() }
                val type = link.type?.trim()?.takeIf { it.isNotEmpty() }
                appendLine(
                    "  ${index + 1}. ${link.url.trim()}" +
                        (label?.let { " — $it" } ?: "") +
                        (type?.let { " [$it]" } ?: ""),
                )
            }
        }
        if (request.hasNotification && !request.notificationText.isNullOrBlank()) {
            appendLine()
            appendLine("User-provided notification or syllabus text (may be partial):")
            appendLine(request.notificationText.trim().take(4000))
        }
    }

    private fun outlineBlock(outline: ExistingSyllabusOutline?): String {
        if (outline == null || outline.stages.isEmpty()) {
            return "No existing outline was supplied. Return materials only; do not invent topics."
        }
        var seen = 0
        val lines = mutableListOf<String>()
        outline.stages.forEach { stage ->
            lines += "Stage key=${stage.stageKey} name=${stage.stageName}"
            stage.sections.forEach { section ->
                lines += "  Section key=${section.sectionKey} name=${section.sectionName}"
                section.topics.forEach { topic ->
                    if (seen < MAX_OUTLINE_TOPICS) {
                        lines += "    Topic key=${topic.topicKey} name=${topic.topicName}"
                        topic.subtopics.forEach { subtopic ->
                            lines += "      Subtopic key=${subtopic.subtopicKey} name=${subtopic.subtopicName}"
                        }
                        seen++
                    }
                }
            }
        }
        if (outline.topicCount > MAX_OUTLINE_TOPICS) {
            lines += "  (+${outline.topicCount - MAX_OUTLINE_TOPICS} more topics omitted; use the keys shown.)"
        }
        return lines.joinToString("\n")
    }

    private fun skeleton(request: SyllabusResearchRequest): String = buildString {
        appendLine("{")
        appendLine("  \"schemaVersion\": $SCHEMA_VERSION,")
        appendLine("  \"documentType\": \"$DOCUMENT_TYPE\",")
        appendLine("  \"generatedAt\": \"2026-01-01T00:00:00Z\",")
        appendLine("  \"exam\": {")
        appendLine("    \"examId\": \"exam-1\",")
        appendLine("    \"examName\": ${jsonString(request.examName)},")
        appendLine("    \"conductingBody\": ${jsonString(request.examAuthority ?: request.conductingBody)},")
        appendLine("    \"examYear\": ${jsonString(request.examYear)},")
        appendLine("    \"targetPost\": ${jsonString(request.targetPost)},")
        appendLine("    \"language\": ${jsonString(request.language)},")
        appendLine("    \"examDate\": ${jsonString(request.examDate)},")
        appendLine("    \"notificationUrl\": ${jsonString(request.notificationUrl)},")
        appendLine("    \"officialSourceAvailable\": ${request.officialSourceAvailable},")
        appendLine("    \"researchMethodology\": null,")
        appendLine("    \"sources\": [],")
        appendLine("    \"confidence\": null,")
        appendLine("    \"notes\": null")
        appendLine("  },")
        appendLine("  \"stages\": [],")
        appendLine("  \"resources\": [],")
        appendLine("  \"warnings\": [],")
        appendLine("  \"discrepancies\": [],")
        appendLine("  \"unresolvedReferences\": []")
        appendLine("}")
    }

    private fun String?.orUnknown(): String = this?.trim()?.takeIf { it.isNotEmpty() } ?: "unknown"

    private fun jsonString(value: String?): String {
        if (value.isNullOrBlank()) return "null"
        val escaped = buildString {
            value.trim().forEach { char ->
                when (char) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> append(char)
                }
            }
        }
        return "\"$escaped\""
    }
}

/** Shared schema text so the two templates cannot drift apart. */
internal object SchemaBlock {
    fun v2(): String = buildString {
        appendLine("Use schemaVersion 2 and documentType \"preppilot-syllabus-import\".")
        appendLine("Top-level fields: schemaVersion, documentType, generatedAt, exam, stages, resources, warnings, discrepancies, unresolvedReferences.")
        appendLine("Exam fields: examId, examName, conductingBody, examYear, targetPost, language, examDate, officialSourceAvailable, researchMethodology, sources, confidence, notes, notificationUrl.")
        appendLine("Source fields: sourceId, title, sourceType, publisher, url, publicationDate, relevantSection, reliability.")
        appendLine("Stage fields: stageId, stageName, examDate, preparationDeadline, totalQuestions, durationMinutes, maxMarks, marksPerCorrect, negativeMarking, sections.")
        appendLine("Section fields: sectionId, sectionName, priority, mandatory, included, questionCount, marks, weightagePercent, weightageBasis, weightageConfidence, topics, notes.")
        appendLine("Topic fields: topicId, topicName, priority, difficulty, mandatory, included, description, prerequisites, questionCount, marks, weightagePercent, weightageBasis, weightageConfidence, subtopics, learningObjectives, sourceIds, notes, estimatedHours, targetCompletionDate.")
        appendLine("Subtopic fields: subtopicId, subtopicName, difficulty, mandatory, included, description, questionCount, marks, weightagePercent, weightageBasis, weightageConfidence, sourceIds, notes, estimatedHours.")
        appendLine("Resource fields: resourceId, title, resourceType, url, author, stageId, sectionId, topicId, subtopicId, contentDurationMinutes, pageCount, pageStart, pageEnd, totalUnits, estimatedStudyMinutes, sourceIds, provenance, confidence, notes, playlistItems, metadataJson.")
        appendLine("Playlist item fields: itemId, title, url, durationMinutes, topicId.")
        appendLine("Count object fields: min, max, likely, basis, confidence.")
        appendLine("Marks object fields: min, max, likely, basis, confidence.")
        appendLine("Parent references must use the IDs returned in this same document. Unknown references are rejected; omit an unknown parent instead.")
    }
}
