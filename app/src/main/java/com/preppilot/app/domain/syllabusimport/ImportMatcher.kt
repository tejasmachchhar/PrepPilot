package com.preppilot.app.domain.syllabusimport

import com.preppilot.app.domain.ProjectSnapshot
import java.util.Locale

/** A record the matcher refused to merge automatically because the evidence conflicted. */
data class AmbiguousImportMatch(
    val recordType: String,
    val importedKey: String,
    val label: String,
    val reason: String,
)

/** Existing parent ids resolved for one imported learning material. */
data class ResolvedResourceParent(
    val subjectId: Long? = null,
    val topicId: Long? = null,
    val subtopicId: Long? = null,
)

/**
 * Result of matching an interchange document against the current project.
 *
 * Maps contain **document key -> existing row id** for records that may be
 * merged. Anything absent is new. Ambiguous records are reported, never merged
 * automatically: merging the wrong topic would move study history silently.
 */
data class MatchPlan(
    val phaseIds: Map<String, Long> = emptyMap(),
    val subjectIds: Map<String, Long> = emptyMap(),
    val topicIds: Map<String, Long> = emptyMap(),
    val subtopicIds: Map<String, Long> = emptyMap(),
    val sourceIds: Map<String, Long> = emptyMap(),
    val resourceIds: Map<String, Long> = emptyMap(),
    /** document resourceId -> document playlist itemId -> existing video id. */
    val playlistVideoIds: Map<String, Map<String, Long>> = emptyMap(),
    val resourceParents: Map<String, ResolvedResourceParent> = emptyMap(),
    val ambiguous: List<AmbiguousImportMatch> = emptyList(),
) {
    fun isMatched(recordType: String, key: String): Boolean = when (recordType) {
        ImportRecordTypes.PHASE -> phaseIds.containsKey(key)
        ImportRecordTypes.SUBJECT -> subjectIds.containsKey(key)
        ImportRecordTypes.TOPIC -> topicIds.containsKey(key)
        ImportRecordTypes.SUBTOPIC -> subtopicIds.containsKey(key)
        ImportRecordTypes.SOURCE -> sourceIds.containsKey(key)
        ImportRecordTypes.RESOURCE -> resourceIds.containsKey(key)
        else -> false
    }
}

object ImportRecordTypes {
    const val PHASE = "PHASE"
    const val SUBJECT = "SUBJECT"
    const val TOPIC = "TOPIC"
    const val SUBTOPIC = "SUBTOPIC"
    const val SOURCE = "SOURCE"
    const val RESOURCE = "RESOURCE"
    const val VIDEO = "VIDEO"
}

/**
 * Pure matcher. Keys are matched first; names/URLs are only a fallback and
 * only when exactly one candidate exists. A matching key with a different name
 * is a conflict, not an automatic merge.
 *
 * Matching is always scoped to the parent: subjects within a phase, topics
 * within a subject, subtopics within a topic, videos within a resource, and
 * everything within the project snapshot supplied by the caller.
 */
object ImportMatcher {

    fun normalizeName(value: String?): String {
        val raw = value?.trim()?.lowercase(Locale.ROOT) ?: return ""
        if (raw.isEmpty()) return ""
        return raw.replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
    }

    fun normalizeUrl(value: String?): String {
        var text = value?.trim()?.lowercase(Locale.ROOT) ?: return ""
        if (text.isEmpty()) return ""
        text = text.removePrefix("https://").removePrefix("http://")
        if (text.startsWith("www.")) text = text.drop(4)
        text = text.substringBefore('#')
        while (text.endsWith("/")) text = text.dropLast(1)
        return text
    }

    fun match(
        document: SyllabusImportDocument,
        snapshot: ProjectSnapshot,
        /** `TYPE:key` records the user deliberately edited in the review draft. */
        reviewEditedKeys: Set<String> = emptySet(),
    ): MatchPlan {
        val ambiguous = mutableListOf<AmbiguousImportMatch>()

        fun isReviewEdit(type: String, key: String): Boolean =
            "$type:$key" in reviewEditedKeys
        val phaseIds = mutableMapOf<String, Long>()
        val subjectIds = mutableMapOf<String, Long>()
        val topicIds = mutableMapOf<String, Long>()
        val subtopicIds = mutableMapOf<String, Long>()
        val sourceIds = mutableMapOf<String, Long>()
        val resourceIds = mutableMapOf<String, Long>()
        val playlistVideoIds = mutableMapOf<String, MutableMap<String, Long>>()
        val resourceParents = mutableMapOf<String, ResolvedResourceParent>()

        val usedPhases = mutableSetOf<Long>()
        val usedSubjects = mutableSetOf<Long>()
        val usedTopics = mutableSetOf<Long>()
        val usedSubtopics = mutableSetOf<Long>()
        val usedSources = mutableSetOf<Long>()
        val usedResources = mutableSetOf<Long>()

        fun ambiguous(type: String, key: String, label: String, reason: String) {
            ambiguous += AmbiguousImportMatch(type, key, label, reason)
        }

        // ----- phases -------------------------------------------------------
        document.stages.forEach { stage ->
            if (phaseIds.containsKey(stage.stageId)) {
                ambiguous(
                    ImportRecordTypes.PHASE,
                    stage.stageId,
                    stage.stageName,
                    "The document contains this stage key more than once.",
                )
                return@forEach
            }
            val name = normalizeName(stage.stageName)
            val byKey = snapshot.phases.filter { it.importedKey == stage.stageId && it.id !in usedPhases }
            val exact = byKey.filter { name.isNotEmpty() && normalizeName(it.name) == name }
            val match = when {
                exact.size == 1 -> exact.first()
                exact.size > 1 -> {
                    ambiguous(
                        ImportRecordTypes.PHASE,
                        stage.stageId,
                        stage.stageName,
                        "Several existing stages already use this key and name.",
                    )
                    null
                }
                byKey.isNotEmpty() -> {
                    if (isReviewEdit(ImportRecordTypes.PHASE, stage.stageId) && byKey.size == 1) {
                        byKey.first()
                    } else {
                        ambiguous(
                            ImportRecordTypes.PHASE,
                            stage.stageId,
                            stage.stageName,
                            "The key matches an existing stage but its name changed; choose explicitly.",
                        )
                        null
                    }
                }
                else -> {
                    // Adopt a unique manually created phase with the same name.
                    val manual = snapshot.phases.filter {
                        it.importedKey == null && it.id !in usedPhases &&
                            name.isNotEmpty() && normalizeName(it.name) == name
                    }
                    when {
                        manual.size == 1 -> manual.first()
                        manual.size > 1 -> {
                            ambiguous(
                                ImportRecordTypes.PHASE,
                                stage.stageId,
                                stage.stageName,
                                "Several manual stages share this name.",
                            )
                            null
                        }
                        else -> null
                    }
                }
            }
            if (match != null) {
                phaseIds[stage.stageId] = match.id
                usedPhases += match.id
            }
        }

        // ----- subjects -----------------------------------------------------
        document.stages.forEach { stage ->
            val phaseId = phaseIds[stage.stageId] ?: return@forEach
            stage.sections.forEach { section ->
                if (subjectIds.containsKey(section.sectionId)) {
                    ambiguous(
                        ImportRecordTypes.SUBJECT,
                        section.sectionId,
                        section.sectionName,
                        "The document contains this subject key more than once.",
                    )
                    return@forEach
                }
                val name = normalizeName(section.sectionName)
                val byKey = snapshot.subjects.filter {
                    it.importedKey == section.sectionId && it.id !in usedSubjects
                }
                val sameParent = byKey.filter { it.phaseId == phaseId }
                val exact = sameParent.filter { name.isNotEmpty() && normalizeName(it.name) == name }
                val match = when {
                    exact.size == 1 -> exact.first()
                    exact.size > 1 -> {
                        ambiguous(
                            ImportRecordTypes.SUBJECT,
                            section.sectionId,
                            section.sectionName,
                            "Several existing subjects already use this key.",
                        )
                        null
                    }
                    sameParent.isNotEmpty() -> {
                        if (
                            isReviewEdit(ImportRecordTypes.SUBJECT, section.sectionId) &&
                            sameParent.size == 1
                        ) {
                            sameParent.first()
                        } else {
                            ambiguous(
                                ImportRecordTypes.SUBJECT,
                                section.sectionId,
                                section.sectionName,
                                "The key matches a subject in this stage but its name changed; choose explicitly.",
                            )
                            null
                        }
                    }
                    byKey.isNotEmpty() -> {
                        ambiguous(
                            ImportRecordTypes.SUBJECT,
                            section.sectionId,
                            section.sectionName,
                            "The key exists in a different stage; it will not be merged across stages.",
                        )
                        null
                    }
                    else -> {
                        val named = snapshot.subjects.filter {
                            it.phaseId == phaseId && it.id !in usedSubjects &&
                                name.isNotEmpty() && normalizeName(it.name) == name
                        }
                        when {
                            named.size == 1 -> named.first()
                            named.size > 1 -> {
                                ambiguous(
                                    ImportRecordTypes.SUBJECT,
                                    section.sectionId,
                                    section.sectionName,
                                    "Several subjects in this stage share this name.",
                                )
                                null
                            }
                            else -> null
                        }
                    }
                }
                if (match != null) {
                    subjectIds[section.sectionId] = match.id
                    usedSubjects += match.id
                }
            }
        }

        // ----- topics -------------------------------------------------------
        document.stages.forEach { stage ->
            stage.sections.forEach { section ->
                val subjectId = subjectIds[section.sectionId] ?: return@forEach
                section.topics.forEach { topic ->
                    if (topicIds.containsKey(topic.topicId)) {
                        ambiguous(
                            ImportRecordTypes.TOPIC,
                            topic.topicId,
                            topic.topicName,
                            "The document contains this topic key more than once.",
                        )
                        return@forEach
                    }
                    val name = normalizeName(topic.topicName)
                    val byKey = snapshot.topics.filter {
                        it.importedKey == topic.topicId && it.id !in usedTopics
                    }
                    val sameParent = byKey.filter { it.subjectId == subjectId }
                    val exact = sameParent.filter { name.isNotEmpty() && normalizeName(it.name) == name }
                    val match = when {
                        exact.size == 1 -> exact.first()
                        exact.size > 1 -> {
                            ambiguous(
                                ImportRecordTypes.TOPIC,
                                topic.topicId,
                                topic.topicName,
                                "Several existing topics already use this key.",
                            )
                            null
                        }
                        sameParent.isNotEmpty() -> {
                            if (
                                isReviewEdit(ImportRecordTypes.TOPIC, topic.topicId) &&
                                sameParent.size == 1
                            ) {
                                sameParent.first()
                            } else {
                                ambiguous(
                                    ImportRecordTypes.TOPIC,
                                    topic.topicId,
                                    topic.topicName,
                                    "The key matches a topic in this subject but its name changed; choose explicitly.",
                                )
                                null
                            }
                        }
                        byKey.isNotEmpty() -> {
                            ambiguous(
                                ImportRecordTypes.TOPIC,
                                topic.topicId,
                                topic.topicName,
                                "The key exists under a different subject; it will not be merged across subjects.",
                            )
                            null
                        }
                        else -> {
                            val named = snapshot.topics.filter {
                                it.subjectId == subjectId && it.id !in usedTopics &&
                                    name.isNotEmpty() && normalizeName(it.name) == name
                            }
                            when {
                                named.size == 1 -> named.first()
                                named.size > 1 -> {
                                    ambiguous(
                                        ImportRecordTypes.TOPIC,
                                        topic.topicId,
                                        topic.topicName,
                                        "Several topics in this subject share this name.",
                                    )
                                    null
                                }
                                else -> null
                            }
                        }
                    }
                    if (match != null) {
                        topicIds[topic.topicId] = match.id
                        usedTopics += match.id
                    }
                }
            }
        }

        // ----- subtopics ----------------------------------------------------
        document.stages.forEach { stage ->
            stage.sections.forEach { section ->
                section.topics.forEach { topic ->
                    val topicId = topicIds[topic.topicId] ?: return@forEach
                    topic.subtopics.forEach { subtopic ->
                        if (subtopicIds.containsKey(subtopic.subtopicId)) {
                            ambiguous(
                                ImportRecordTypes.SUBTOPIC,
                                subtopic.subtopicId,
                                subtopic.subtopicName,
                                "The document contains this subtopic key more than once.",
                            )
                            return@forEach
                        }
                        val name = normalizeName(subtopic.subtopicName)
                        val byKey = snapshot.subtopics.filter {
                            it.importedKey == subtopic.subtopicId && it.id !in usedSubtopics
                        }
                        val sameParent = byKey.filter { it.topicId == topicId }
                        val exact = sameParent.filter { name.isNotEmpty() && normalizeName(it.name) == name }
                        val match = when {
                            exact.size == 1 -> exact.first()
                            exact.size > 1 -> {
                                ambiguous(
                                    ImportRecordTypes.SUBTOPIC,
                                    subtopic.subtopicId,
                                    subtopic.subtopicName,
                                    "Several existing subtopics already use this key.",
                                )
                                null
                            }
                            sameParent.isNotEmpty() -> {
                                if (
                                    isReviewEdit(
                                        ImportRecordTypes.SUBTOPIC,
                                        subtopic.subtopicId,
                                    ) && sameParent.size == 1
                                ) {
                                    sameParent.first()
                                } else {
                                    ambiguous(
                                        ImportRecordTypes.SUBTOPIC,
                                        subtopic.subtopicId,
                                        subtopic.subtopicName,
                                        "The key matches a subtopic in this topic but its name changed; choose explicitly.",
                                    )
                                    null
                                }
                            }
                            byKey.isNotEmpty() -> {
                                ambiguous(
                                    ImportRecordTypes.SUBTOPIC,
                                    subtopic.subtopicId,
                                    subtopic.subtopicName,
                                    "The key exists under a different topic; it will not be merged across topics.",
                                )
                                null
                            }
                            else -> {
                                val named = snapshot.subtopics.filter {
                                    it.topicId == topicId && it.id !in usedSubtopics &&
                                        name.isNotEmpty() && normalizeName(it.name) == name
                                }
                                when {
                                    named.size == 1 -> named.first()
                                    named.size > 1 -> {
                                        ambiguous(
                                            ImportRecordTypes.SUBTOPIC,
                                            subtopic.subtopicId,
                                            subtopic.subtopicName,
                                            "Several subtopics in this topic share this name.",
                                        )
                                        null
                                    }
                                    else -> null
                                }
                            }
                        }
                        if (match != null) {
                            subtopicIds[subtopic.subtopicId] = match.id
                            usedSubtopics += match.id
                        }
                    }
                }
            }
        }

        // ----- sources ------------------------------------------------------
        document.exam.sources.forEach { source ->
            if (sourceIds.containsKey(source.sourceId)) {
                ambiguous(
                    ImportRecordTypes.SOURCE,
                    source.sourceId,
                    source.title,
                    "The document contains this source key more than once.",
                )
                return@forEach
            }
            val byKey = snapshot.syllabusSources.filter {
                it.importedKey == source.sourceId && it.id !in usedSources
            }
            val url = normalizeUrl(source.url)
            val byUrl = if (url.isNotEmpty()) {
                snapshot.syllabusSources.filter {
                    it.id !in usedSources && normalizeUrl(it.url) == url
                }
            } else {
                emptyList()
            }
            val title = normalizeName(source.title)
            val byTitle = snapshot.syllabusSources.filter {
                it.id !in usedSources &&
                    title.isNotEmpty() &&
                    normalizeName(it.title) == title &&
                    it.sourceType.equals(source.sourceType, ignoreCase = true)
            }
            val match = when {
                byKey.size == 1 -> byKey.first()
                byKey.size > 1 -> {
                    ambiguous(
                        ImportRecordTypes.SOURCE,
                        source.sourceId,
                        source.title,
                        "Several existing sources already use this key.",
                    )
                    null
                }
                byUrl.size == 1 -> byUrl.first()
                byUrl.size > 1 -> {
                    ambiguous(
                        ImportRecordTypes.SOURCE,
                        source.sourceId,
                        source.title,
                        "Several existing sources share this URL.",
                    )
                    null
                }
                byTitle.size == 1 -> byTitle.first()
                else -> null
            }
            if (match != null) {
                sourceIds[source.sourceId] = match.id
                usedSources += match.id
            }
        }

        // ----- resources ----------------------------------------------------
        fun resolveTopic(key: String?): Long? = key?.let { k ->
            topicIds[k] ?: snapshot.topics.firstOrNull { it.importedKey == k }?.id
        }

        fun resolveSubtopic(key: String?): Long? = key?.let { k ->
            subtopicIds[k] ?: snapshot.subtopics.firstOrNull { it.importedKey == k }?.id
        }

        fun resolveSubject(key: String?): Long? = key?.let { k ->
            subjectIds[k] ?: snapshot.subjects.firstOrNull { it.importedKey == k }?.id
        }

        document.resources.forEach { resource ->
            val topicId = resolveTopic(resource.topicId)
            val subtopicId = resolveSubtopic(resource.subtopicId)
            val subjectId = when {
                topicId != null -> snapshot.topics.firstOrNull { it.id == topicId }?.subjectId
                subtopicId != null -> {
                    val parentTopic = snapshot.subtopics.firstOrNull { it.id == subtopicId }?.topicId
                    snapshot.topics.firstOrNull { it.id == parentTopic }?.subjectId
                }
                resource.sectionId != null -> resolveSubject(resource.sectionId)
                else -> null
            }
            resourceParents[resource.resourceId] = ResolvedResourceParent(
                subjectId = subjectId,
                topicId = topicId,
                subtopicId = subtopicId,
            )

            if (resourceIds.containsKey(resource.resourceId)) {
                ambiguous(
                    ImportRecordTypes.RESOURCE,
                    resource.resourceId,
                    resource.title,
                    "The document contains this material key more than once.",
                )
                return@forEach
            }
            val byKey = snapshot.resources.filter {
                it.importedKey == resource.resourceId && it.id !in usedResources
            }
            val url = normalizeUrl(resource.url)
            val byUrl = if (url.isNotEmpty()) {
                snapshot.resources.filter {
                    it.id !in usedResources &&
                        normalizeUrl(it.url) == url &&
                        sameParent(it, subjectId, topicId, subtopicId)
                }
            } else {
                emptyList()
            }
            val title = normalizeName(resource.title)
            val byTitle = if (title.isNotEmpty()) {
                snapshot.resources.filter {
                    it.id !in usedResources &&
                        normalizeName(it.title) == title &&
                        it.type.equals(ResourceTypeAliases.canonicalName(resource.resourceType), ignoreCase = true) &&
                        sameParent(it, subjectId, topicId, subtopicId)
                }
            } else {
                emptyList()
            }
            val match = when {
                byKey.size == 1 -> byKey.first()
                byKey.size > 1 -> {
                    ambiguous(
                        ImportRecordTypes.RESOURCE,
                        resource.resourceId,
                        resource.title,
                        "Several existing materials already use this key.",
                    )
                    null
                }
                byUrl.size == 1 -> byUrl.first()
                byUrl.size > 1 -> {
                    ambiguous(
                        ImportRecordTypes.RESOURCE,
                        resource.resourceId,
                        resource.title,
                        "Several existing materials share this URL.",
                    )
                    null
                }
                byTitle.size == 1 -> byTitle.first()
                else -> null
            }
            if (match != null) {
                resourceIds[resource.resourceId] = match.id
                usedResources += match.id
            }

            val resourceRowId = match?.id
            val existingVideos = if (resourceRowId != null) {
                snapshot.videos.filter { it.resourceId == resourceRowId }
            } else {
                emptyList()
            }
            val usedVideos = mutableSetOf<Long>()
            val itemIds = mutableMapOf<String, Long>()
            resource.playlistItems.forEach { item ->
                if (itemIds.containsKey(item.itemId)) return@forEach
                val byItemKey = existingVideos.filter {
                    it.importedKey == item.itemId && it.id !in usedVideos
                }
                val itemUrl = normalizeUrl(item.url)
                val byItemUrl = if (itemUrl.isNotEmpty()) {
                    existingVideos.filter { it.id !in usedVideos && normalizeUrl(it.url) == itemUrl }
                } else {
                    emptyList()
                }
                val itemTitle = normalizeName(item.title)
                val byItemTitle = if (itemTitle.isNotEmpty()) {
                    existingVideos.filter {
                        it.id !in usedVideos && normalizeName(it.title) == itemTitle
                    }
                } else {
                    emptyList()
                }
                val videoMatch = byItemKey.firstOrNull()
                    ?: byItemUrl.singleOrNull()
                    ?: byItemTitle.singleOrNull()
                if (videoMatch != null) {
                    itemIds[item.itemId] = videoMatch.id
                    usedVideos += videoMatch.id
                }
            }
            if (itemIds.isNotEmpty()) {
                playlistVideoIds[resource.resourceId] = itemIds
            }
        }

        return MatchPlan(
            phaseIds = phaseIds,
            subjectIds = subjectIds,
            topicIds = topicIds,
            subtopicIds = subtopicIds,
            sourceIds = sourceIds,
            resourceIds = resourceIds,
            playlistVideoIds = playlistVideoIds,
            resourceParents = resourceParents,
            ambiguous = ambiguous,
        )
    }

    private fun sameParent(
        resource: com.preppilot.app.data.db.StudyResourceEntity,
        subjectId: Long?,
        topicId: Long?,
        subtopicId: Long?,
    ): Boolean {
        if (topicId != null || subtopicId != null) {
            return resource.topicId == topicId && resource.subtopicId == subtopicId
        }
        return subjectId != null && resource.subjectId == subjectId &&
            resource.topicId == null && resource.subtopicId == null
    }
}
