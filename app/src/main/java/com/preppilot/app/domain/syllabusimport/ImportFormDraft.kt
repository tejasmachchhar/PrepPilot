package com.preppilot.app.domain.syllabusimport

import com.preppilot.app.domain.ProjectSnapshot

/**
 * The wizard's STATE 1 form, kept free of Android and Room so it can be tested
 * on the JVM.
 *
 * Every value here is a string the user typed; the wizard stores the whole
 * draft in `import_sessions`, which is what makes the form and the prompt
 * survive the process being killed.
 */
data class ImportFormDraft(
    val examName: String = "",
    val examAuthority: String = "",
    val postApplied: String = "",
    val examYear: String = "",
    val stageName: String = "",
    val examDate: String? = null,
    val language: String = "English",
    val notificationUrl: String = "",
    val officialSourceAvailable: Boolean = false,
    val hasNotificationText: Boolean = false,
    val notificationText: String = "",
    val materialLinks: List<MaterialLink> = emptyList(),
    val additionalInstructions: String = "",
) {

    /** Blocking problems: the form cannot be continued. */
    fun errors(): List<String> = buildList {
        if (examName.isBlank()) add("Exam name is required.")
        if (materialLinks.size > MAX_MATERIAL_LINKS) {
            add("At most $MAX_MATERIAL_LINKS study materials can be added.")
        }
        materialLinks.forEachIndexed { index, link ->
            if (link.url.isBlank()) add("Study material ${index + 1} is empty.")
            if (link.url.length > MAX_LINK_LENGTH) {
                add("Study material ${index + 1} is longer than $MAX_LINK_LENGTH characters.")
            }
        }
        if (additionalInstructions.length > MAX_INSTRUCTIONS) {
            add("Additional instructions are longer than $MAX_INSTRUCTIONS characters.")
        }
    }

    /** Non-blocking notes: something looks unusual but the prompt can still be built. */
    fun warnings(): List<String> = buildList {
        if (notificationUrl.isNotBlank() && !isHttpUrl(notificationUrl)) {
            add(
                "The notification reference is not a web link. It will be sent as plain text.",
            )
        }
        materialLinks.forEachIndexed { index, link ->
            if (link.url.isNotBlank() && !isHttpUrl(link.url)) {
                add(
                    "Study material ${index + 1} is not a web link. " +
                        "It will be sent as a reference, which is fine for book chapters.",
                )
            }
        }
        if (hasNotificationText && notificationText.isBlank()) {
            add("You marked the official notification as available but did not paste any text.")
        }
    }

    fun isValid(): Boolean = errors().isEmpty()

    fun toRequest(
        mode: ImportMode = ImportMode.INITIAL,
        existingSyllabus: ExistingSyllabusOutline? = null,
    ): SyllabusResearchRequest = SyllabusResearchRequest(
        examName = examName.trim(),
        conductingBody = examAuthority.trim().ifBlank { null },
        examAuthority = examAuthority.trim().ifBlank { null },
        examYear = examYear.trim().ifBlank { null },
        targetPost = postApplied.trim().ifBlank { null },
        stageName = stageName.trim().ifBlank { null },
        examDate = examDate?.trim()?.ifBlank { null },
        officialSourceAvailable = officialSourceAvailable,
        hasNotification = hasNotificationText,
        notificationText = notificationText.trim().ifBlank { null },
        notificationUrl = notificationUrl.trim().ifBlank { null },
        language = language.trim().ifBlank { "English" },
        additionalInstructions = additionalInstructions.trim().ifBlank { null },
        studyMaterialLinks = materialLinks.map { link ->
            link.copy(
                url = link.url.trim(),
                label = link.label?.trim()?.ifBlank { null },
                type = link.type?.trim()?.ifBlank { null }
                    ?: if (isHttpUrl(link.url)) TYPE_URL else TYPE_REFERENCE,
            )
        },
        existingSyllabus = existingSyllabus,
        mode = mode,
    )

    companion object {
        const val MAX_MATERIAL_LINKS = 50
        const val MAX_LINK_LENGTH = 500
        const val MAX_INSTRUCTIONS = 20_000
        const val TYPE_URL = "url"
        const val TYPE_REFERENCE = "reference"

        fun isHttpUrl(value: String): Boolean {
            val trimmed = value.trim()
            return trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
        }

        /**
         * Turns the "paste one per line" helper text into chips.
         *
         * A line may be `url` or `url | optional label`. Lines that are not web
         * links are still kept: they are usually book or chapter references.
         */
        /** Persists the chips in `import_sessions.materialLinksJson`. */
        fun encodeLinksJson(links: List<MaterialLink>): String? {
            if (links.isEmpty()) return null
            return org.json.JSONArray().apply {
                links.forEach { link ->
                    put(
                        org.json.JSONObject().apply {
                            put("url", link.url)
                            link.label?.let { put("label", it) }
                            link.type?.let { put("type", it) }
                        },
                    )
                }
            }.toString()
        }

        fun decodeLinksJson(json: String?): List<MaterialLink> {
            if (json.isNullOrBlank()) return emptyList()
            val array = runCatching { org.json.JSONArray(json) }.getOrNull() ?: return emptyList()
            return buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val url = item.optString("url").trim()
                    if (url.isEmpty()) continue
                    add(
                        MaterialLink(
                            url = url,
                            label = item.optString("label").trim().ifBlank { null },
                            type = item.optString("type").trim().ifBlank { null },
                        ),
                    )
                }
            }
        }

        fun parsePastedLinks(text: String, limit: Int = MAX_MATERIAL_LINKS): List<MaterialLink> {
            val links = mutableListOf<MaterialLink>()
            text.lineSequence().forEach { rawLine ->
                if (links.size >= limit) return@forEach
                val line = rawLine
                    .trim()
                    .removePrefix("-")
                    .removePrefix("•")
                    .removePrefix("*")
                    .trim()
                if (line.isEmpty()) return@forEach
                if (line.length > MAX_LINK_LENGTH) return@forEach
                val parts = line.split("|", limit = 2)
                val url = parts[0].trim()
                val label = parts.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
                if (url.isEmpty()) return@forEach
                links += MaterialLink(
                    url = url,
                    label = label,
                    type = if (isHttpUrl(url)) TYPE_URL else TYPE_REFERENCE,
                )
            }
            return links
        }
    }
}

/**
 * Builds the compact outline used by the learning-materials prompt so the AI
 * can reference existing records by their stored import keys.
 */
fun ProjectSnapshot.toExistingSyllabusOutline(): ExistingSyllabusOutline {
    val subtopicsByTopic = subtopics.groupBy { it.topicId }
    val topicsBySubject = topics.groupBy { it.subjectId }
    val subjectsByPhase = subjects.filter { it.phaseId != null }.groupBy { it.phaseId }
    val unassigned = subjects.filter { it.phaseId == null }
    return ExistingSyllabusOutline(
        stages = phases.map { phase ->
            ExistingStageOutline(
                stageKey = phase.importedKey ?: "phase-${phase.id}",
                stageName = phase.name,
                sections = subjectsByPhase[phase.id].orEmpty().map { subject ->
                    ExistingSectionOutline(
                        sectionKey = subject.importedKey ?: "subject-${subject.id}",
                        sectionName = subject.name,
                        topics = topicsBySubject[subject.id].orEmpty().map { topic ->
                            ExistingTopicOutline(
                                topicKey = topic.importedKey ?: "topic-${topic.id}",
                                topicName = topic.name,
                                subtopics = subtopicsByTopic[topic.id].orEmpty().map { subtopic ->
                                    ExistingSubtopicOutline(
                                        subtopicKey = subtopic.importedKey
                                            ?: "subtopic-${subtopic.id}",
                                        subtopicName = subtopic.name,
                                    )
                                },
                            )
                        },
                    )
                },
            )
        } + if (unassigned.isEmpty()) {
            emptyList()
        } else {
            listOf(
                ExistingStageOutline(
                    stageKey = "unassigned",
                    stageName = "Other sections",
                    sections = unassigned.map { subject ->
                        ExistingSectionOutline(
                            sectionKey = subject.importedKey ?: "subject-${subject.id}",
                            sectionName = subject.name,
                            topics = topicsBySubject[subject.id].orEmpty().map { topic ->
                                ExistingTopicOutline(
                                    topicKey = topic.importedKey ?: "topic-${topic.id}",
                                    topicName = topic.name,
                                    subtopics = subtopicsByTopic[topic.id].orEmpty().map { subtopic ->
                                        ExistingSubtopicOutline(
                                            subtopicKey = subtopic.importedKey
                                                ?: "subtopic-${subtopic.id}",
                                            subtopicName = subtopic.name,
                                        )
                                    },
                                )
                            },
                        )
                    },
                ),
            )
        },
    )
}
