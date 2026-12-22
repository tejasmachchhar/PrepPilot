package com.preppilot.app.domain.syllabusimport

/** Whether the AI response covered a material the user supplied on the form. */
data class MaterialCoverage(
    val link: MaterialLink,
    val covered: Boolean,
    val matchedTitle: String? = null,
    /** SOURCE / RESOURCE / PLAYLIST when the link was found. */
    val matchKind: String? = null,
) {
    val label: String get() = link.label?.takeIf { it.isNotBlank() } ?: link.url
}

data class ImportCoverageReport(
    val items: List<MaterialCoverage> = emptyList(),
) {
    val missing: List<MaterialCoverage> get() = items.filterNot { it.covered }
    val coveredCount: Int get() = items.count { it.covered }
    val isComplete: Boolean get() = missing.isEmpty()
}

/**
 * Compares the links the user typed on the import form with what the AI actually
 * returned. The AI is allowed to omit a link, so the review surfaces that gap
 * instead of silently losing the user's material.
 */
object ImportCoverage {

    fun check(
        links: List<MaterialLink>,
        document: SyllabusImportDocument,
    ): ImportCoverageReport {
        if (links.isEmpty()) return ImportCoverageReport()
        val sources = document.exam.sources
        val resources = document.resources

        val items = links.map { link ->
            val url = if (looksLikeWebUrl(link.url)) ImportMatcher.normalizeUrl(link.url) else ""
            val name = ImportMatcher.normalizeName(link.label ?: link.url)
            if (url.isNotEmpty()) {
                val source = sources.firstOrNull { ImportMatcher.normalizeUrl(it.url) == url }
                val resource = resources.firstOrNull { ImportMatcher.normalizeUrl(it.url) == url }
                val playlist = resources.firstOrNull { candidate ->
                    candidate.playlistItems.any { ImportMatcher.normalizeUrl(it.url) == url }
                }
                when {
                    source != null -> MaterialCoverage(
                        link = link,
                        covered = true,
                        matchedTitle = source.title,
                        matchKind = "SOURCE",
                    )
                    resource != null -> MaterialCoverage(
                        link = link,
                        covered = true,
                        matchedTitle = resource.title,
                        matchKind = "RESOURCE",
                    )
                    playlist != null -> MaterialCoverage(
                        link = link,
                        covered = true,
                        matchedTitle = playlist.title,
                        matchKind = "PLAYLIST",
                    )
                    else -> MaterialCoverage(link = link, covered = false)
                }
            } else {
                val source = sources.firstOrNull {
                    name.isNotEmpty() && ImportMatcher.normalizeName(it.title) == name
                }
                val resource = resources.firstOrNull {
                    name.isNotEmpty() && ImportMatcher.normalizeName(it.title) == name
                }
                when {
                    source != null -> MaterialCoverage(
                        link = link,
                        covered = true,
                        matchedTitle = source.title,
                        matchKind = "SOURCE",
                    )
                    resource != null -> MaterialCoverage(
                        link = link,
                        covered = true,
                        matchedTitle = resource.title,
                        matchKind = "RESOURCE",
                    )
                    else -> MaterialCoverage(link = link, covered = false)
                }
            }
        }
        return ImportCoverageReport(items)
    }

    /**
     * Builds draft materials for the uncovered links. The caller supplies the
     * parent key because a material needs a stage/section/topic to persist.
     */
    fun missingAsResources(
        report: ImportCoverageReport,
        existingIds: Set<String>,
        parent: ResourceParentKey?,
    ): List<SyllabusResource> {
        if (report.missing.isEmpty() || parent == null) return emptyList()
        val used = existingIds.toMutableSet()
        var next = 1
        return report.missing.map { item ->
            var id = "user-material-$next"
            while (id in used) {
                next++
                id = "user-material-$next"
            }
            used += id
            next++
            SyllabusResource(
                resourceId = id,
                title = item.label.take(200),
                resourceType = inferType(item.link.url, item.link.type),
                url = item.link.url.takeIf { isLikelyWebUrl(it) },
                stageId = parent.stageId,
                sectionId = parent.sectionId,
                topicId = parent.topicId,
                subtopicId = parent.subtopicId,
                provenance = "user_provided",
                confidence = "user",
                totalUnits = 0.0,
            )
        }
    }

    /** Parent keys use the import/known-reference vocabulary, not database ids. */
    data class ResourceParentKey(
        val stageId: String? = null,
        val sectionId: String? = null,
        val topicId: String? = null,
        val subtopicId: String? = null,
    )

    /**
     * A believable default so "Add as material" is one tap: the first topic in
     * the draft, else the first imported project topic, else the first subject.
     */
    fun defaultParent(
        document: SyllabusImportDocument,
        snapshot: com.preppilot.app.domain.ProjectSnapshot?,
    ): ResourceParentKey? {
        document.stages.forEach { stage ->
            stage.sections.forEach { section ->
                section.topics.firstOrNull()?.let {
                    return ResourceParentKey(topicId = it.topicId)
                }
            }
            stage.sections.firstOrNull()?.let {
                return ResourceParentKey(sectionId = it.sectionId)
            }
        }
        snapshot?.topics?.firstOrNull { !it.importedKey.isNullOrBlank() }?.let {
            return ResourceParentKey(topicId = it.importedKey)
        }
        snapshot?.subjects?.firstOrNull { !it.importedKey.isNullOrBlank() }?.let {
            return ResourceParentKey(sectionId = it.importedKey)
        }
        return null
    }

    fun inferType(url: String?, label: String?): String {
        val text = url.orEmpty().lowercase()
        if (text.contains("list=")) return "PLAYLIST"
        if (text.contains("youtube.com") || text.contains("youtu.be")) return "VIDEO"
        if (text.endsWith(".pdf") || text.contains(".pdf?")) return "PDF"
        val normalized = ImportMatcher.normalizeName(label)
        return when {
            normalized.contains("playlist") -> "PLAYLIST"
            normalized.contains("video") || normalized.contains("lecture") -> "VIDEO"
            normalized.contains("notes") -> "NOTES"
            normalized.contains("test") || normalized.contains("mock") -> "MOCK_TEST"
            else -> "WEBSITE"
        }
    }

    private fun looksLikeWebUrl(value: String): Boolean {
        val text = value.trim().lowercase()
        return text.startsWith("http://") || text.startsWith("https://")
    }

    private fun isLikelyWebUrl(value: String): Boolean {
        val text = value.trim().lowercase()
        return (text.startsWith("http://") || text.startsWith("https://")) &&
            !text.contains(" ")
    }
}
