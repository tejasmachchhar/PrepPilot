package com.preppilot.app.domain.syllabusimport

/**
 * Input for generating an exam-specific syllabus research prompt.
 *
 * All fields are plain data so the generator remains pure and unit-testable.
 */
data class SyllabusResearchRequest(
    val examName: String,
    val conductingBody: String? = null,
    val examYear: String? = null,
    val targetPost: String? = null,
    val stageName: String? = null,
    val examDate: String? = null,
    val officialSourceAvailable: Boolean = false,
    val hasNotification: Boolean = false,
    val notificationText: String? = null,
    val language: String = "English",
    val wellKnownExam: Boolean? = null,
    val additionalContext: String? = null,
)

/**
 * Builds a copy-paste prompt for an external AI assistant.
 *
 * PrepPilot does not call any AI service. This object only formats the request
 * and the required interchange schema.
 */
object SyllabusPromptGenerator {
    private const val SCHEMA_VERSION = 1
    private const val DOCUMENT_TYPE = "preppilot-syllabus-import"

    fun build(request: SyllabusResearchRequest): String {
        require(request.examName.isNotBlank()) { "examName is required." }

        val context = buildString {
            appendLine("Exam: ${request.examName.trim()}")
            appendLine("Conducting body: ${request.conductingBody?.trim().orUnknown()}")
            appendLine("Exam year/cycle: ${request.examYear?.trim().orUnknown()}")
            appendLine("Target post: ${request.targetPost?.trim().orUnknown()}")
            appendLine("Exam stage: ${request.stageName?.trim().orUnknown()}")
            appendLine("Target exam date: ${request.examDate?.trim().orUnknown()}")
            appendLine("Official source available: ${request.officialSourceAvailable}")
            appendLine("Official notification available: ${request.hasNotification}")
            appendLine("Language preference: ${request.language.trim().ifBlank { "English" }}")
            appendLine("Well-known examination: ${request.wellKnownExam?.toString() ?: "unknown"}")
            if (!request.additionalContext.isNullOrBlank()) {
                appendLine("Additional context: ${request.additionalContext.trim()}")
            }
            if (request.hasNotification && !request.notificationText.isNullOrBlank()) {
                appendLine()
                appendLine("User-provided notification or syllabus text (may be partial):")
                appendLine(request.notificationText.trim().take(4000))
            }
        }

        return buildString {
            appendLine("PREPPILOT SYLLABUS RESEARCH PROMPT")
            appendLine()
            appendLine("You are helping a student prepare for an examination. Research the syllabus")
            appendLine("and return data in the exact PrepPilot interchange format below.")
            appendLine()
            appendLine("A. CONTEXT")
            append(context)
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
            appendLine("14. Produce a complete structured syllabus.")
            appendLine("15. Return only valid JSON in the required format.")
            appendLine()
            appendLine("C. RESEARCH QUALITY")
            appendLine("Clearly distinguish:")
            appendLine("- Officially confirmed facts.")
            appendLine("- Derived calculations.")
            appendLine("- Historical observations.")
            appendLine("- Estimated predictions.")
            appendLine("- Unknown information.")
            appendLine()
            appendLine("If sources conflict, show the conflict in the discrepancies array.")
            appendLine()
            appendLine("D. OUTPUT REQUIREMENTS")
            appendLine("Return:")
            appendLine("1. A short research summary.")
            appendLine("2. A source list.")
            appendLine("3. Important uncertainties and discrepancies.")
            appendLine("4. One JSON document.")
            appendLine("5. JSON inside a fenced code block.")
            appendLine("6. No comments inside JSON.")
            appendLine("7. No markdown or explanatory text inside JSON.")
            appendLine("8. Valid JSON syntax.")
            appendLine("9. null for unknown numerical values.")
            appendLine("10. Empty arrays for unavailable lists.")
            appendLine("11. No fabricated official information.")
            appendLine()
            appendLine("E. REQUIRED JSON SCHEMA")
            appendLine("Use schemaVersion $SCHEMA_VERSION and documentType \"$DOCUMENT_TYPE\".")
            appendLine("Top-level fields: schemaVersion, documentType, generatedAt, exam, stages, warnings, discrepancies.")
            appendLine("Exam fields: examId, examName, conductingBody, examYear, targetPost, language, examDate, officialSourceAvailable, researchMethodology, sources, confidence, notes.")
            appendLine("Source fields: sourceId, title, sourceType, publisher, url, publicationDate, relevantSection, reliability.")
            appendLine("Stage fields: stageId, stageName, examDate, preparationDeadline, totalQuestions, durationMinutes, maxMarks, marksPerCorrect, negativeMarking, sections.")
            appendLine("Section fields: sectionId, sectionName, priority, mandatory, included, questionCount, marks, weightagePercent, weightageBasis, weightageConfidence, topics, notes.")
            appendLine("Topic fields: topicId, topicName, priority, difficulty, mandatory, included, description, prerequisites, questionCount, marks, weightagePercent, weightageBasis, weightageConfidence, subtopics, learningObjectives, sourceIds, notes.")
            appendLine("Subtopic fields: subtopicId, subtopicName, difficulty, mandatory, included, description, questionCount, marks, weightagePercent, weightageBasis, weightageConfidence, sourceIds, notes.")
            appendLine("Count object fields: min, max, likely, basis, confidence.")
            appendLine("Marks object fields: min, max, likely, basis, confidence.")
            appendLine()
            appendLine("F. JSON SKELETON")
            appendLine("```json")
            appendLine("{")
            appendLine("  \"schemaVersion\": $SCHEMA_VERSION,")
            appendLine("  \"documentType\": \"$DOCUMENT_TYPE\",")
            appendLine("  \"generatedAt\": \"2026-01-01T00:00:00Z\",")
            appendLine("  \"exam\": {")
            appendLine("    \"examId\": \"exam-1\",")
            appendLine("    \"examName\": \"${request.examName.trim()}\",")
            appendLine("    \"conductingBody\": ${jsonString(request.conductingBody)},")
            appendLine("    \"examYear\": ${jsonString(request.examYear)},")
            appendLine("    \"targetPost\": ${jsonString(request.targetPost)},")
            appendLine("    \"language\": ${jsonString(request.language)},")
            appendLine("    \"examDate\": ${jsonString(request.examDate)},")
            appendLine("    \"officialSourceAvailable\": ${request.officialSourceAvailable},")
            appendLine("    \"researchMethodology\": null,")
            appendLine("    \"sources\": [],")
            appendLine("    \"confidence\": null,")
            appendLine("    \"notes\": null")
            appendLine("  },")
            appendLine("  \"stages\": [],")
            appendLine("  \"warnings\": [],")
            appendLine("  \"discrepancies\": []")
            appendLine("}")
            appendLine("```")
            appendLine()
            appendLine("Do not include comments inside the JSON.")
        }
    }

    private fun String?.orUnknown(): String = this?.trim()?.takeIf { it.isNotEmpty() } ?: "unknown"

    private fun jsonString(value: String?): String =
        if (value.isNullOrBlank()) "null" else "\"${value.trim().replace("\"", "\\\\\"")}\""
}
