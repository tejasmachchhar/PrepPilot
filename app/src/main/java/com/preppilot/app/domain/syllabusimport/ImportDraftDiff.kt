package com.preppilot.app.domain.syllabusimport

/**
 * Finds the records the user actually changed in the review draft.
 *
 * The review edits are applied to a copy of the parsed document, so diffing it
 * against the original parse is the most reliable record of intent. The matcher
 * uses these keys to treat a deliberate rename as an edit of the matched record
 * instead of an ambiguous key collision.
 */
object ImportDraftDiff {

    fun changedRecordKeys(
        current: SyllabusImportDocument,
        original: SyllabusImportDocument?,
    ): Set<String> {
        original ?: return emptySet()
        val changed = mutableSetOf<String>()

        fun recordKey(type: String, key: String): String = "$type:$key"

        val originalStages = original.stages.associateBy { it.stageId }
        current.stages.forEach { stage ->
            val beforeStage = originalStages[stage.stageId] ?: return@forEach
            if (beforeStage.copy(sections = emptyList()) != stage.copy(sections = emptyList())) {
                changed += recordKey(ImportRecordTypes.PHASE, stage.stageId)
            }

            val beforeSections = beforeStage.sections.associateBy { it.sectionId }
            stage.sections.forEach { section ->
                val beforeSection = beforeSections[section.sectionId] ?: return@forEach
                if (
                    beforeSection.copy(topics = emptyList()) != section.copy(topics = emptyList())
                ) {
                    changed += recordKey(ImportRecordTypes.SUBJECT, section.sectionId)
                }

                val beforeTopics = beforeSection.topics.associateBy { it.topicId }
                section.topics.forEach { topic ->
                    val beforeTopic = beforeTopics[topic.topicId] ?: return@forEach
                    if (
                        beforeTopic.copy(subtopics = emptyList()) !=
                        topic.copy(subtopics = emptyList())
                    ) {
                        changed += recordKey(ImportRecordTypes.TOPIC, topic.topicId)
                    }

                    val beforeSubtopics = beforeTopic.subtopics.associateBy { it.subtopicId }
                    topic.subtopics.forEach { subtopic ->
                        val beforeSubtopic = beforeSubtopics[subtopic.subtopicId]
                            ?: return@forEach
                        if (beforeSubtopic != subtopic) {
                            changed += recordKey(
                                ImportRecordTypes.SUBTOPIC,
                                subtopic.subtopicId,
                            )
                        }
                    }
                }
            }
        }

        val originalSources = original.exam.sources.associateBy { it.sourceId }
        current.exam.sources.forEach { source ->
            val before = originalSources[source.sourceId] ?: return@forEach
            if (before != source) {
                changed += recordKey(ImportRecordTypes.SOURCE, source.sourceId)
            }
        }

        val originalResources = original.resources.associateBy { it.resourceId }
        current.resources.forEach { resource ->
            val before = originalResources[resource.resourceId] ?: return@forEach
            if (
                before.copy(playlistItems = emptyList()) !=
                resource.copy(playlistItems = emptyList())
            ) {
                changed += recordKey(ImportRecordTypes.RESOURCE, resource.resourceId)
            }
            val beforeItems = before.playlistItems.associateBy { it.itemId }
            resource.playlistItems.forEach { item ->
                val beforeItem = beforeItems[item.itemId] ?: return@forEach
                if (beforeItem != item) {
                    changed += recordKey(ImportRecordTypes.VIDEO, item.itemId)
                }
            }
        }

        return changed
    }
}
