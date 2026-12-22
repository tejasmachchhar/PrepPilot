package com.preppilot.app.domain.syllabusimport

import com.preppilot.app.domain.ResourceType

/**
 * Draft-level validation for the review screen. Errors block saving; warnings
 * are shown but do not. Paths are human-readable so the UI can offer "Go to".
 */
object SyllabusImportValidator {

    fun validate(
        document: SyllabusImportDocument,
        /**
         * Ids that already exist in the project. Materials-only responses carry
         * `stages: []` but must still reference the stored outline, so those
         * references are valid rather than dangling.
         */
        knownReferences: KnownImportReferences = KnownImportReferences(),
    ): List<SyllabusImportIssue> {
        val issues = mutableListOf<SyllabusImportIssue>()

        fun error(path: String, message: String, code: String = "validation") {
            issues += SyllabusImportIssue(IssueSeverity.ERROR, path, message, code)
        }

        fun warning(path: String, message: String, code: String = "validation") {
            issues += SyllabusImportIssue(IssueSeverity.WARNING, path, message, code)
        }

        if (document.schemaVersion !in SyllabusImportParser.SUPPORTED_SCHEMA_VERSIONS) {
            error("document", "Unsupported schema version ${document.schemaVersion}.")
        }
        if (document.documentType != SyllabusImportParser.DOCUMENT_TYPE) {
            error("document", "documentType must be '${SyllabusImportParser.DOCUMENT_TYPE}'.")
        }
        if (document.exam.examName.isBlank()) error("exam.examName", "Exam name is required.")

        val idSet = mutableSetOf<String>()
        fun checkId(type: String, id: String, path: String) {
            if (id.isBlank()) {
                error(path, "An ID is required.")
                return
            }
            if (!idSet.add("$type:$id")) error(path, "Duplicate $type ID '$id'.", "duplicate_id")
        }

        val sourceIds = mutableSetOf<String>()
        document.exam.sources.forEachIndexed { index, source ->
            val path = "sources[$index]"
            checkId("source", source.sourceId, "$path.sourceId")
            sourceIds += source.sourceId
            if (source.title.isBlank()) error("$path.title", "Source title is required.")
            if (source.sourceType.isBlank()) error("$path.sourceType", "Source type is required.")
            if (!source.url.isNullOrBlank() && !isLikelyUrl(source.url)) {
                warning("$path.url", "This looks like a reference rather than a URL.", "url_shape")
            }
        }

        val topicIds = document.stages.flatMap { stage -> stage.sections.flatMap { section -> section.topics.map { it.topicId } } }.toSet() + knownReferences.topicIds
        val stageIds = document.stages.map { it.stageId }.toSet() + knownReferences.stageIds
        val sectionIds = document.stages.flatMap { stage -> stage.sections.map { it.sectionId } }.toSet() + knownReferences.sectionIds
        val subtopicIds = document.stages.flatMap { stage ->
            stage.sections.flatMap { section -> section.topics.flatMap { topic -> topic.subtopics.map { it.subtopicId } } }
        }.toSet() + knownReferences.subtopicIds
        val referenceSourceIds = document.exam.sources.map { it.sourceId }.toSet() + knownReferences.sourceIds

        if (document.stages.isEmpty() && document.resources.isEmpty()) {
            error("document", "Add at least one stage or learning material.")
        }

        document.stages.forEachIndexed { stageIndex, stage ->
            val stagePath = "stages[$stageIndex]"
            checkId("stage", stage.stageId, "$stagePath.stageId")
            if (stage.stageName.isBlank()) error("$stagePath.stageName", "Stage name is required.")
            checkNonNegative(stage.totalQuestions, "$stagePath.totalQuestions", "Total questions", ::error)
            checkNonNegative(stage.durationMinutes, "$stagePath.durationMinutes", "Duration", ::error)
            checkNonNegative(stage.maxMarks, "$stagePath.maxMarks", "Maximum marks", ::error)
            checkNonNegative(stage.negativeMarking, "$stagePath.negativeMarking", "Negative marking", ::error)

            val sectionNames = mutableSetOf<String>()
            stage.sections.forEachIndexed { sectionIndex, section ->
                val sectionPath = "$stagePath.sections[$sectionIndex]"
                checkId("section", section.sectionId, "$sectionPath.sectionId")
                if (section.sectionName.isBlank()) error("$sectionPath.sectionName", "Subject/section name is required.")
                if (section.sectionName.isNotBlank() && !sectionNames.add(section.sectionName.trim().lowercase())) {
                    warning("$sectionPath.sectionName", "Duplicate subject name in this stage.", "duplicate_name")
                }
                checkPriority(section.priority, "$sectionPath.priority", ::error)
                checkPercentage(section.weightagePercent, "$sectionPath.weightagePercent", ::error)
                if (section.included != true && section.mandatory == true) {
                    warning("$sectionPath.included", "A mandatory subject is excluded from planning.")
                }

                val topicNames = mutableSetOf<String>()
                section.topics.forEachIndexed { topicIndex, topic ->
                    val topicPath = "$sectionPath.topics[$topicIndex]"
                    checkId("topic", topic.topicId, "$topicPath.topicId")
                    if (topic.topicName.isBlank()) error("$topicPath.topicName", "Topic name is required.")
                    if (topic.topicName.isNotBlank() && !topicNames.add(topic.topicName.trim().lowercase())) {
                        warning("$topicPath.topicName", "Duplicate topic name in this subject.", "duplicate_name")
                    }
                    checkPriority(topic.priority, "$topicPath.priority", ::error)
                    checkPercentage(topic.weightagePercent, "$topicPath.weightagePercent", ::error)
                    checkNonNegative(topic.estimatedHours, "$topicPath.estimatedHours", "Estimated hours", ::error)
                    topic.sourceIds.forEachIndexed { index, id ->
                        if (id !in sourceIds) error("$topicPath.sourceIds[$index]", "Unknown source '$id'.", "invalid_reference")
                    }
                    topic.prerequisites.forEachIndexed { index, id ->
                        if (id == topic.topicId) {
                            error("$topicPath.prerequisites[$index]", "A topic cannot be its own prerequisite.", "invalid_prerequisite")
                        } else if (id !in topicIds) {
                            error("$topicPath.prerequisites[$index]", "Unknown prerequisite topic '$id'.", "invalid_reference")
                        }
                    }

                    val subtopicNames = mutableSetOf<String>()
                    topic.subtopics.forEachIndexed { subIndex, subtopic ->
                        val subPath = "$topicPath.subtopics[$subIndex]"
                        checkId("subtopic", subtopic.subtopicId, "$subPath.subtopicId")
                        if (subtopic.subtopicName.isBlank()) error("$subPath.subtopicName", "Subtopic name is required.")
                        if (subtopic.subtopicName.isNotBlank() && !subtopicNames.add(subtopic.subtopicName.trim().lowercase())) {
                            warning("$subPath.subtopicName", "Duplicate subtopic name in this topic.", "duplicate_name")
                        }
                        checkPercentage(subtopic.weightagePercent, "$subPath.weightagePercent", ::error)
                        checkNonNegative(subtopic.estimatedHours, "$subPath.estimatedHours", "Estimated hours", ::error)
                        subtopic.sourceIds.forEachIndexed { index, id ->
                            if (id !in sourceIds) error("$subPath.sourceIds[$index]", "Unknown source '$id'.", "invalid_reference")
                        }
                    }
                }
            }
        }

        document.resources.forEachIndexed { index, resource ->
            val path = "resources[$index]"
            checkId("resource", resource.resourceId, "$path.resourceId")
            if (resource.title.isBlank()) error("$path.title", "Material title is required.")
            val type = ResourceTypeAliases.normalize(resource.resourceType)
            if (type == null) {
                error("$path.resourceType", "Unknown material type '${resource.resourceType}'.", "invalid_enum")
            }
            if (resource.stageId == null && resource.sectionId == null && resource.topicId == null && resource.subtopicId == null) {
                error("$path.parent", "Choose a stage, subject, topic or subtopic for this material.")
            }
            resource.stageId?.let { if (it !in stageIds) error("$path.stageId", "Unknown stage '$it'.", "invalid_reference") }
            resource.sectionId?.let { if (it !in sectionIds) error("$path.sectionId", "Unknown subject '$it'.", "invalid_reference") }
            resource.topicId?.let { if (it !in topicIds) error("$path.topicId", "Unknown topic '$it'.", "invalid_reference") }
            resource.subtopicId?.let { if (it !in subtopicIds) error("$path.subtopicId", "Unknown subtopic '$it'.", "invalid_reference") }
            resource.sourceIds.forEachIndexed { sourceIndex, id ->
                if (id !in referenceSourceIds) error("$path.sourceIds[$sourceIndex]", "Unknown source '$id'.", "invalid_reference")
            }
            checkNonNegative(resource.contentDurationMinutes, "$path.contentDurationMinutes", "Content duration", ::error)
            checkNonNegative(resource.pageCount, "$path.pageCount", "Page count", ::error)
            checkNonNegative(resource.pageStart, "$path.pageStart", "Page start", ::error)
            checkNonNegative(resource.pageEnd, "$path.pageEnd", "Page end", ::error)
            checkNonNegative(resource.totalUnits, "$path.totalUnits", "Total units", ::error)
            checkNonNegative(resource.estimatedStudyMinutes, "$path.estimatedStudyMinutes", "Estimated study minutes", ::error)
            if (resource.pageStart != null && resource.pageEnd != null && resource.pageEnd < resource.pageStart) {
                error("$path.pageEnd", "The page range ends before it starts.")
            }
            if (resource.totalUnits != null && type != null && type.isPageBased && resource.pageCount == null) {
                warning("$path.pageCount", "Add a total page count so progress can be tracked.", "missing_units")
            }
            if (resource.playlistItems.isNotEmpty()) {
                val itemIds = mutableSetOf<String>()
                resource.playlistItems.forEachIndexed { itemIndex, item ->
                    val itemPath = "$path.playlistItems[$itemIndex]"
                    checkId("video", item.itemId, "$itemPath.itemId")
                    if (!itemIds.add(item.itemId)) error("$itemPath.itemId", "Duplicate playlist item ID '${item.itemId}'.", "duplicate_id")
                    if (item.title.isBlank()) error("$itemPath.title", "Playlist item title is required.")
                    checkNonNegative(item.durationMinutes, "$itemPath.durationMinutes", "Duration", ::error)
                    item.topicId?.let { if (it !in topicIds) error("$itemPath.topicId", "Unknown topic '$it'.", "invalid_reference") }
                }
                val sum = resource.playlistItems.mapNotNull { it.durationMinutes }.sum()
                val total = resource.totalUnits
                if (total != null && sum > 0 && kotlin.math.abs(total - sum) > 0.5) {
                    warning("$path.totalUnits", "Playlist items add up to $sum minutes, but totalUnits is $total.", "playlist_total_mismatch")
                }
            }
            if (!resource.url.isNullOrBlank() && !isLikelyUrl(resource.url)) {
                warning("$path.url", "This material has a reference instead of a URL.", "url_shape")
            }
        }

        document.warnings.forEach { warning("warnings", it, "import_warning") }
        document.unresolvedReferences.forEach { warning("unresolvedReferences", it, "unresolved_reference") }

        return issues
    }

    fun hasBlockingErrors(issues: List<SyllabusImportIssue>): Boolean = issues.any { it.isError }

    fun isLikelyUrl(value: String): Boolean {
        val trimmed = value.trim()
        return trimmed.startsWith("http://") ||
            trimmed.startsWith("https://") ||
            trimmed.startsWith("content://") ||
            trimmed.startsWith("file://")
    }

    private fun checkPriority(value: Int?, path: String, error: (String, String) -> Unit) {
        if (value != null && value !in 1..3) error(path, "Priority must be 1, 2 or 3.")
    }

    private fun checkPercentage(value: Double?, path: String, error: (String, String) -> Unit) {
        if (value != null && (value < 0 || value > 100)) error(path, "Percentage must be between 0 and 100.")
    }

    private fun checkNonNegative(value: Int?, path: String, label: String, error: (String, String) -> Unit) {
        if (value != null && value < 0) error(path, "$label cannot be negative.")
    }

    private fun checkNonNegative(value: Double?, path: String, label: String, error: (String, String) -> Unit) {
        if (value != null && value < 0) error(path, "$label cannot be negative.")
    }
}
