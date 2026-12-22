package com.preppilot.app.domain.syllabusimport

import org.json.JSONArray
import org.json.JSONObject

/**
 * Serializes an [SyllabusImportDocument] to the same interchange JSON that the
 * prompt requests. Used for draft persistence and "copy corrected JSON".
 *
 * The serializer never emits Markdown fences. [fromJson] is deliberately
 * tolerant: it reuses the lenient parser so a persisted draft can be restored
 * even if a future app version tightens a rule.
 */
object SyllabusImportSerializer {

    fun toJson(document: SyllabusImportDocument, pretty: Boolean = false): String {
        val root = toJsonObject(document)
        return if (pretty) root.toString(2) else root.toString()
    }

    fun toJsonObject(document: SyllabusImportDocument): JSONObject = JSONObject().apply {
        put("schemaVersion", document.schemaVersion)
        put("documentType", document.documentType)
        putOrNull("generatedAt", document.generatedAt)
        put("exam", examJson(document.exam))
        put("stages", JSONArray().apply { document.stages.forEach { put(stageJson(it)) } })
        put("resources", JSONArray().apply { document.resources.forEach { put(resourceJson(it)) } })
        put("warnings", JSONArray(document.warnings))
        put("discrepancies", JSONArray(document.discrepancies))
        put("unresolvedReferences", JSONArray(document.unresolvedReferences))
    }

    /** @return the parsed document, or null when the text is not valid JSON. */
    fun fromJson(text: String): SyllabusImportDocument? =
        when (val result = SyllabusImportParser.parse(text, ParseMode.LENIENT)) {
            is SyllabusImportResult.Success -> result.document
            is SyllabusImportResult.Failure -> null
        }

    private fun examJson(exam: SyllabusExam) = JSONObject().apply {
        put("examId", exam.examId)
        put("examName", exam.examName)
        putOrNull("conductingBody", exam.conductingBody)
        putOrNull("examYear", exam.examYear)
        putOrNull("targetPost", exam.targetPost)
        putOrNull("language", exam.language)
        putOrNull("examDate", exam.examDate)
        put("officialSourceAvailable", exam.officialSourceAvailable)
        putOrNull("researchMethodology", exam.researchMethodology)
        put("sources", JSONArray().apply { exam.sources.forEach { put(sourceJson(it)) } })
        putOrNull("confidence", exam.confidence)
        putOrNull("notes", exam.notes)
        putOrNull("notificationUrl", exam.notificationUrl)
    }

    private fun sourceJson(source: SyllabusSource) = JSONObject().apply {
        put("sourceId", source.sourceId)
        put("title", source.title)
        put("sourceType", source.sourceType)
        putOrNull("publisher", source.publisher)
        putOrNull("url", source.url)
        putOrNull("publicationDate", source.publicationDate)
        putOrNull("relevantSection", source.relevantSection)
        putOrNull("reliability", source.reliability)
    }

    private fun stageJson(stage: SyllabusStage) = JSONObject().apply {
        put("stageId", stage.stageId)
        put("stageName", stage.stageName)
        putOrNull("examDate", stage.examDate)
        putOrNull("preparationDeadline", stage.preparationDeadline)
        putOrNull("totalQuestions", stage.totalQuestions)
        putOrNull("durationMinutes", stage.durationMinutes)
        putOrNull("maxMarks", stage.maxMarks)
        putOrNull("marksPerCorrect", stage.marksPerCorrect)
        putOrNull("negativeMarking", stage.negativeMarking)
        put("sections", JSONArray().apply { stage.sections.forEach { put(sectionJson(it)) } })
    }

    private fun sectionJson(section: SyllabusSection) = JSONObject().apply {
        put("sectionId", section.sectionId)
        put("sectionName", section.sectionName)
        putOrNull("priority", section.priority)
        putOrNull("mandatory", section.mandatory)
        putOrNull("included", section.included)
        putOrNull("questionCount", countRangeJson(section.questionCount))
        putOrNull("marks", marksRangeJson(section.marks))
        putOrNull("weightagePercent", section.weightagePercent)
        putOrNull("weightageBasis", section.weightageBasis)
        putOrNull("weightageConfidence", section.weightageConfidence)
        put("topics", JSONArray().apply { section.topics.forEach { put(topicJson(it)) } })
        putOrNull("notes", section.notes)
    }

    private fun topicJson(topic: SyllabusTopic) = JSONObject().apply {
        put("topicId", topic.topicId)
        put("topicName", topic.topicName)
        putOrNull("priority", topic.priority)
        putOrNull("difficulty", topic.difficulty)
        putOrNull("mandatory", topic.mandatory)
        putOrNull("included", topic.included)
        putOrNull("description", topic.description)
        put("prerequisites", JSONArray(topic.prerequisites))
        putOrNull("questionCount", countRangeJson(topic.questionCount))
        putOrNull("marks", marksRangeJson(topic.marks))
        putOrNull("weightagePercent", topic.weightagePercent)
        putOrNull("weightageBasis", topic.weightageBasis)
        putOrNull("weightageConfidence", topic.weightageConfidence)
        put("subtopics", JSONArray().apply { topic.subtopics.forEach { put(subtopicJson(it)) } })
        put("learningObjectives", JSONArray(topic.learningObjectives))
        put("sourceIds", JSONArray(topic.sourceIds))
        putOrNull("notes", topic.notes)
        putOrNull("estimatedHours", topic.estimatedHours)
        putOrNull("targetCompletionDate", topic.targetCompletionDate)
    }

    private fun subtopicJson(subtopic: SyllabusSubtopic) = JSONObject().apply {
        put("subtopicId", subtopic.subtopicId)
        put("subtopicName", subtopic.subtopicName)
        putOrNull("difficulty", subtopic.difficulty)
        putOrNull("mandatory", subtopic.mandatory)
        putOrNull("included", subtopic.included)
        putOrNull("description", subtopic.description)
        putOrNull("questionCount", countRangeJson(subtopic.questionCount))
        putOrNull("marks", marksRangeJson(subtopic.marks))
        putOrNull("weightagePercent", subtopic.weightagePercent)
        putOrNull("weightageBasis", subtopic.weightageBasis)
        putOrNull("weightageConfidence", subtopic.weightageConfidence)
        put("sourceIds", JSONArray(subtopic.sourceIds))
        putOrNull("notes", subtopic.notes)
        putOrNull("estimatedHours", subtopic.estimatedHours)
    }

    private fun resourceJson(resource: SyllabusResource) = JSONObject().apply {
        put("resourceId", resource.resourceId)
        put("title", resource.title)
        put("resourceType", resource.resourceType)
        putOrNull("url", resource.url)
        putOrNull("author", resource.author)
        putOrNull("stageId", resource.stageId)
        putOrNull("sectionId", resource.sectionId)
        putOrNull("topicId", resource.topicId)
        putOrNull("subtopicId", resource.subtopicId)
        putOrNull("contentDurationMinutes", resource.contentDurationMinutes)
        putOrNull("pageCount", resource.pageCount)
        putOrNull("pageStart", resource.pageStart)
        putOrNull("pageEnd", resource.pageEnd)
        putOrNull("totalUnits", resource.totalUnits)
        putOrNull("estimatedStudyMinutes", resource.estimatedStudyMinutes)
        put("sourceIds", JSONArray(resource.sourceIds))
        putOrNull("provenance", resource.provenance)
        putOrNull("confidence", resource.confidence)
        putOrNull("notes", resource.notes)
        put("playlistItems", JSONArray().apply { resource.playlistItems.forEach { put(playlistItemJson(it)) } })
        putOrNull("metadataJson", resource.metadataJson)
    }

    private fun playlistItemJson(item: SyllabusPlaylistItem) = JSONObject().apply {
        put("itemId", item.itemId)
        put("title", item.title)
        putOrNull("url", item.url)
        putOrNull("durationMinutes", item.durationMinutes)
        putOrNull("topicId", item.topicId)
    }

    private fun countRangeJson(range: SyllabusCountRange?) = range?.let {
        JSONObject().apply {
            putOrNull("min", it.min)
            putOrNull("max", it.max)
            putOrNull("likely", it.likely)
            putOrNull("basis", it.basis)
            putOrNull("confidence", it.confidence)
        }
    }

    private fun marksRangeJson(range: SyllabusMarksRange?) = range?.let {
        JSONObject().apply {
            putOrNull("min", it.min)
            putOrNull("max", it.max)
            putOrNull("likely", it.likely)
            putOrNull("basis", it.basis)
            putOrNull("confidence", it.confidence)
        }
    }

    private fun JSONObject.putOrNull(key: String, value: Any?) {
        put(key, value ?: JSONObject.NULL)
    }
}
