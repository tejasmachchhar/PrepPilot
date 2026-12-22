package com.preppilot.app.domain.syllabusimport

/**
 * Pure, copy-based edit operations for the import draft.
 *
 * The review screen is only a view over [SyllabusImportDocument]. Every edit
 * returns a new document; the ViewModel persists that document. Nothing here
 * touches Room.
 */
object SyllabusImportEditor {

    // ------------------------------------------------------------- exam

    fun updateExam(document: SyllabusImportDocument, exam: SyllabusExam): SyllabusImportDocument =
        document.copy(exam = exam)

    // ------------------------------------------------------------- sources

    fun addSource(document: SyllabusImportDocument, source: SyllabusSource): SyllabusImportDocument {
        val id = uniqueId(document, "src", source.sourceId, document.allSourceIds())
        return document.copy(exam = document.exam.copy(sources = document.exam.sources + source.copy(sourceId = id)))
    }

    fun updateSource(document: SyllabusImportDocument, source: SyllabusSource): SyllabusImportDocument =
        document.copy(
            exam = document.exam.copy(
                sources = document.exam.sources.map { if (it.sourceId == source.sourceId) source else it },
            ),
        )

    fun removeSource(document: SyllabusImportDocument, sourceId: String): SyllabusImportDocument =
        document.copy(exam = document.exam.copy(sources = document.exam.sources.filterNot { it.sourceId == sourceId }))

    fun moveSource(document: SyllabusImportDocument, sourceId: String, delta: Int): SyllabusImportDocument =
        document.copy(exam = document.exam.copy(sources = move(document.exam.sources, sourceId, delta) { it.sourceId }))

    // ------------------------------------------------------------- stages

    fun addStage(document: SyllabusImportDocument, stage: SyllabusStage): SyllabusImportDocument {
        val id = uniqueId(document, "stage", stage.stageId, document.stages.map { it.stageId }.toSet())
        return document.copy(stages = document.stages + stage.copy(stageId = id))
    }

    fun updateStage(document: SyllabusImportDocument, stage: SyllabusStage): SyllabusImportDocument =
        document.copy(stages = document.stages.map { if (it.stageId == stage.stageId) stage else it })

    fun removeStage(document: SyllabusImportDocument, stageId: String): SyllabusImportDocument {
        val stage = document.stages.firstOrNull { it.stageId == stageId } ?: return document
        val sectionIds = stage.sections.map { it.sectionId }.toSet()
        val topicIds = stage.sections.flatMap { section -> section.topics.map { it.topicId } }.toSet()
        val subtopicIds = stage.sections
            .flatMap { section -> section.topics }
            .flatMap { topic -> topic.subtopics.map { it.subtopicId } }
            .toSet()
        return detachReferences(
            document.copy(stages = document.stages.filterNot { it.stageId == stageId }),
            stageIds = setOf(stageId),
            sectionIds = sectionIds,
            topicIds = topicIds,
            subtopicIds = subtopicIds,
            removeAttachedResources = true,
        )
    }

    fun moveStage(document: SyllabusImportDocument, stageId: String, delta: Int): SyllabusImportDocument =
        document.copy(stages = move(document.stages, stageId, delta) { it.stageId })

    // ------------------------------------------------------------- sections

    fun addSection(document: SyllabusImportDocument, stageId: String, section: SyllabusSection): SyllabusImportDocument {
        val id = uniqueId(document, "section", section.sectionId, document.allSectionIds())
        return mapStage(document, stageId) { stage ->
            stage.copy(sections = stage.sections + section.copy(sectionId = id))
        }
    }

    fun updateSection(document: SyllabusImportDocument, section: SyllabusSection): SyllabusImportDocument =
        document.copy(
            stages = document.stages.map { stage ->
                stage.copy(sections = stage.sections.map { if (it.sectionId == section.sectionId) section else it })
            },
        )

    fun removeSection(document: SyllabusImportDocument, sectionId: String): SyllabusImportDocument {
        val section = document.stages.flatMap { it.sections }.firstOrNull { it.sectionId == sectionId }
            ?: return document
        val topicIds = section.topics.map { it.topicId }.toSet()
        val subtopicIds = section.topics.flatMap { topic -> topic.subtopics.map { it.subtopicId } }.toSet()
        return detachReferences(
            document.copy(
                stages = document.stages.map { stage ->
                    stage.copy(sections = stage.sections.filterNot { it.sectionId == sectionId })
                },
            ),
            stageIds = emptySet(),
            sectionIds = setOf(sectionId),
            topicIds = topicIds,
            subtopicIds = subtopicIds,
            removeAttachedResources = true,
        )
    }

    fun moveSection(document: SyllabusImportDocument, stageId: String, sectionId: String, delta: Int): SyllabusImportDocument =
        mapStage(document, stageId) { stage ->
            stage.copy(sections = move(stage.sections, sectionId, delta) { it.sectionId })
        }

    // ------------------------------------------------------------- topics

    fun addTopic(document: SyllabusImportDocument, sectionId: String, topic: SyllabusTopic): SyllabusImportDocument {
        val id = uniqueId(document, "topic", topic.topicId, document.allTopicIds())
        return mapSection(document, sectionId) { section ->
            section.copy(topics = section.topics + topic.copy(topicId = id))
        }
    }

    fun updateTopic(document: SyllabusImportDocument, topic: SyllabusTopic): SyllabusImportDocument =
        document.copy(
            stages = document.stages.map { stage ->
                stage.copy(
                    sections = stage.sections.map { section ->
                        section.copy(topics = section.topics.map { if (it.topicId == topic.topicId) topic else it })
                    },
                )
            },
        )

    fun removeTopic(document: SyllabusImportDocument, topicId: String): SyllabusImportDocument {
        val topic = document.stages.flatMap { it.sections }.flatMap { it.topics }
            .firstOrNull { it.topicId == topicId } ?: return document
        val subtopicIds = topic.subtopics.map { it.subtopicId }.toSet()
        return detachReferences(
            document.copy(
                stages = document.stages.map { stage ->
                    stage.copy(
                        sections = stage.sections.map { section ->
                            section.copy(topics = section.topics.filterNot { it.topicId == topicId })
                        },
                    )
                },
            ),
            stageIds = emptySet(),
            sectionIds = emptySet(),
            topicIds = setOf(topicId),
            subtopicIds = subtopicIds,
            removeAttachedResources = true,
        )
    }

    fun moveTopic(document: SyllabusImportDocument, sectionId: String, topicId: String, delta: Int): SyllabusImportDocument =
        mapSection(document, sectionId) { section ->
            section.copy(topics = move(section.topics, topicId, delta) { it.topicId })
        }

    // ------------------------------------------------------------- subtopics

    fun addSubtopic(document: SyllabusImportDocument, topicId: String, subtopic: SyllabusSubtopic): SyllabusImportDocument {
        val id = uniqueId(document, "sub", subtopic.subtopicId, document.allSubtopicIds())
        return mapTopic(document, topicId) { topic ->
            topic.copy(subtopics = topic.subtopics + subtopic.copy(subtopicId = id))
        }
    }

    fun updateSubtopic(document: SyllabusImportDocument, subtopic: SyllabusSubtopic): SyllabusImportDocument =
        document.copy(
            stages = document.stages.map { stage ->
                stage.copy(
                    sections = stage.sections.map { section ->
                        section.copy(
                            topics = section.topics.map { topic ->
                                topic.copy(subtopics = topic.subtopics.map { if (it.subtopicId == subtopic.subtopicId) subtopic else it })
                            },
                        )
                    },
                )
            },
        )

    fun removeSubtopic(document: SyllabusImportDocument, subtopicId: String): SyllabusImportDocument =
        detachReferences(
            document.copy(
                stages = document.stages.map { stage ->
                    stage.copy(
                        sections = stage.sections.map { section ->
                            section.copy(
                                topics = section.topics.map { topic ->
                                    topic.copy(subtopics = topic.subtopics.filterNot { it.subtopicId == subtopicId })
                                },
                            )
                        }
                    )
                },
            ),
            stageIds = emptySet(),
            sectionIds = emptySet(),
            topicIds = emptySet(),
            subtopicIds = setOf(subtopicId),
            removeAttachedResources = true,
        )

    fun moveSubtopic(document: SyllabusImportDocument, topicId: String, subtopicId: String, delta: Int): SyllabusImportDocument =
        mapTopic(document, topicId) { topic ->
            topic.copy(subtopics = move(topic.subtopics, subtopicId, delta) { it.subtopicId })
        }

    // ------------------------------------------------------------- resources

    fun addResource(document: SyllabusImportDocument, resource: SyllabusResource): SyllabusImportDocument {
        val id = uniqueId(document, "res", resource.resourceId, document.resources.map { it.resourceId }.toSet())
        return document.copy(resources = document.resources + resource.copy(resourceId = id))
    }

    fun updateResource(document: SyllabusImportDocument, resource: SyllabusResource): SyllabusImportDocument =
        document.copy(resources = document.resources.map { if (it.resourceId == resource.resourceId) resource else it })

    fun removeResource(document: SyllabusImportDocument, resourceId: String): SyllabusImportDocument =
        document.copy(resources = document.resources.filterNot { it.resourceId == resourceId })

    fun moveResource(document: SyllabusImportDocument, resourceId: String, delta: Int): SyllabusImportDocument =
        document.copy(resources = move(document.resources, resourceId, delta) { it.resourceId })

    // ------------------------------------------------------------- playlist

    fun addPlaylistItem(document: SyllabusImportDocument, resourceId: String, item: SyllabusPlaylistItem): SyllabusImportDocument {
        val existing = document.resources.firstOrNull { it.resourceId == resourceId } ?: return document
        val id = uniqueId(document, "video", item.itemId, existing.playlistItems.map { it.itemId }.toSet())
        return updateResource(
            document,
            existing.copy(playlistItems = existing.playlistItems + item.copy(itemId = id)),
        )
    }

    fun updatePlaylistItem(document: SyllabusImportDocument, resourceId: String, item: SyllabusPlaylistItem): SyllabusImportDocument {
        val existing = document.resources.firstOrNull { it.resourceId == resourceId } ?: return document
        return updateResource(
            document,
            existing.copy(playlistItems = existing.playlistItems.map { if (it.itemId == item.itemId) item else it }),
        )
    }

    fun removePlaylistItem(document: SyllabusImportDocument, resourceId: String, itemId: String): SyllabusImportDocument {
        val existing = document.resources.firstOrNull { it.resourceId == resourceId } ?: return document
        return updateResource(
            document,
            existing.copy(playlistItems = existing.playlistItems.filterNot { it.itemId == itemId }),
        )
    }

    fun movePlaylistItem(document: SyllabusImportDocument, resourceId: String, itemId: String, delta: Int): SyllabusImportDocument {
        val existing = document.resources.firstOrNull { it.resourceId == resourceId } ?: return document
        return updateResource(
            document,
            existing.copy(playlistItems = move(existing.playlistItems, itemId, delta) { it.itemId }),
        )
    }

    // ------------------------------------------------------------- reset

    /**
     * Restores one record (or the whole exam/sources list) from the original
     * parse result. Paths: exam, sources, stage:<id>, section:<id>, topic:<id>,
     * subtopic:<id>, resource:<id>.
     */
    fun resetToOriginal(
        document: SyllabusImportDocument,
        original: SyllabusImportDocument?,
        path: String,
    ): SyllabusImportDocument {
        original ?: return document
        return when {
            path == "exam" -> document.copy(exam = original.exam)
            path == "sources" -> document.copy(exam = document.exam.copy(sources = original.exam.sources))
            path.startsWith("stage:") -> {
                val id = path.removePrefix("stage:")
                val record = original.stages.firstOrNull { it.stageId == id } ?: return document
                document.copy(stages = document.stages.map { if (it.stageId == id) record else it })
            }
            path.startsWith("section:") -> {
                val id = path.removePrefix("section:")
                val record = original.stages.flatMap { it.sections }.firstOrNull { it.sectionId == id } ?: return document
                updateSection(document, record)
            }
            path.startsWith("topic:") -> {
                val id = path.removePrefix("topic:")
                val record = original.stages.flatMap { it.sections }.flatMap { it.topics }.firstOrNull { it.topicId == id } ?: return document
                updateTopic(document, record)
            }
            path.startsWith("subtopic:") -> {
                val id = path.removePrefix("subtopic:")
                val record = original.stages.flatMap { it.sections }.flatMap { it.topics }.flatMap { it.subtopics }
                    .firstOrNull { it.subtopicId == id } ?: return document
                updateSubtopic(document, record)
            }
            path.startsWith("resource:") -> {
                val id = path.removePrefix("resource:")
                val record = original.resources.firstOrNull { it.resourceId == id } ?: return document
                updateResource(document, record)
            }
            else -> document
        }
    }

    // ------------------------------------------------------------- helpers

    /**
     * Clears references to records that no longer exist so a delete cannot leave
     * the draft in a state the validator rejects. Only the in-memory draft is
     * touched; nothing is written until commit.
     */
    private fun detachReferences(
        document: SyllabusImportDocument,
        stageIds: Set<String>,
        sectionIds: Set<String>,
        topicIds: Set<String>,
        subtopicIds: Set<String>,
        removeAttachedResources: Boolean = false,
    ): SyllabusImportDocument {
        if (
            stageIds.isEmpty() && sectionIds.isEmpty() &&
            topicIds.isEmpty() && subtopicIds.isEmpty()
        ) {
            return document
        }
        fun clearResource(resource: SyllabusResource): SyllabusResource = resource.copy(
            stageId = resource.stageId?.takeUnless { it in stageIds },
            sectionId = resource.sectionId?.takeUnless { it in sectionIds },
            topicId = resource.topicId?.takeUnless { it in topicIds },
            subtopicId = resource.subtopicId?.takeUnless { it in subtopicIds },
            playlistItems = resource.playlistItems.map { item ->
                if (item.topicId in topicIds) item.copy(topicId = null) else item
            },
        )

        fun isAttached(resource: SyllabusResource): Boolean =
            resource.stageId in stageIds ||
                resource.sectionId in sectionIds ||
                resource.topicId in topicIds ||
                resource.subtopicId in subtopicIds
        fun clearTopic(topic: SyllabusTopic): SyllabusTopic = topic.copy(
            prerequisites = topic.prerequisites.filterNot { it in topicIds },
        )
        return document.copy(
            stages = document.stages.map { stage ->
                stage.copy(
                    sections = stage.sections.map { section ->
                        section.copy(topics = section.topics.map(::clearTopic))
                    },
                )
            },
            resources = if (removeAttachedResources) {
                document.resources.filterNot(::isAttached).map(::clearResource)
            } else {
                document.resources.map(::clearResource)
            },
        )
    }

    private fun mapStage(
        document: SyllabusImportDocument,
        stageId: String,
        transform: (SyllabusStage) -> SyllabusStage,
    ): SyllabusImportDocument = document.copy(
        stages = document.stages.map { if (it.stageId == stageId) transform(it) else it },
    )

    private fun mapSection(
        document: SyllabusImportDocument,
        sectionId: String,
        transform: (SyllabusSection) -> SyllabusSection,
    ): SyllabusImportDocument = document.copy(
        stages = document.stages.map { stage ->
            stage.copy(sections = stage.sections.map { if (it.sectionId == sectionId) transform(it) else it })
        },
    )

    private fun mapTopic(
        document: SyllabusImportDocument,
        topicId: String,
        transform: (SyllabusTopic) -> SyllabusTopic,
    ): SyllabusImportDocument = document.copy(
        stages = document.stages.map { stage ->
            stage.copy(
                sections = stage.sections.map { section ->
                    section.copy(topics = section.topics.map { if (it.topicId == topicId) transform(it) else it })
                },
            )
        },
    )

    private fun <T> move(items: List<T>, id: String, delta: Int, idOf: (T) -> String): List<T> {
        val index = items.indexOfFirst { idOf(it) == id }
        if (index < 0) return items
        val target = (index + delta).coerceIn(0, items.lastIndex)
        if (target == index) return items
        val mutable = items.toMutableList()
        val item = mutable.removeAt(index)
        mutable.add(target, item)
        return mutable
    }

    private fun uniqueId(
        document: SyllabusImportDocument,
        prefix: String,
        preferred: String,
        existing: Set<String>,
    ): String {
        val trimmed = preferred.trim()
        if (trimmed.isNotEmpty() && trimmed !in existing) return trimmed
        var index = existing.size + 1
        while (true) {
            val candidate = "$prefix-new-$index"
            if (candidate !in existing) return candidate
            index++
        }
    }

    private fun SyllabusImportDocument.allSourceIds(): Set<String> = exam.sources.map { it.sourceId }.toSet()

    private fun SyllabusImportDocument.allSectionIds(): Set<String> =
        stages.flatMap { stage -> stage.sections.map { it.sectionId } }.toSet()

    private fun SyllabusImportDocument.allTopicIds(): Set<String> =
        stages.flatMap { stage -> stage.sections.flatMap { section -> section.topics.map { it.topicId } } }.toSet()

    private fun SyllabusImportDocument.allSubtopicIds(): Set<String> =
        stages.flatMap { stage -> stage.sections.flatMap { section -> section.topics.flatMap { topic -> topic.subtopics.map { it.subtopicId } } } }.toSet()
}
