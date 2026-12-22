package com.preppilot.app.domain.syllabusimport

/** How an import relates to the existing project syllabus. */
enum class ImportMode { INITIAL, FULL_UPDATE, MATERIALS_ONLY }

enum class ImportStep { FORM, PROMPT, PASTE, REVIEW, DONE }

enum class ConflictChoice { KEEP_CURRENT, USE_INCOMING }

/**
 * A single field where the imported value differs from the stored value.
 *
 * [decisionKey] is stable (`TYPE:importedKey:field`) and is what the review UI
 * persists in `import_sessions.decisionsJson`.
 */
data class ImportConflict(
    val recordType: String,
    val importedKey: String,
    val recordLabel: String,
    val fieldName: String,
    val currentValue: String?,
    val incomingValue: String?,
    val defaultChoice: ConflictChoice,
    val userEdited: Boolean = false,
) {
    val decisionKey: String
        get() = recordType + ":" + importedKey + ":" + fieldName
}

data class ImportOptions(
    val mode: ImportMode = ImportMode.INITIAL,
    /** Never deletes; only deactivates IMPORTED records missing from a FULL_UPDATE. */
    val archiveMissing: Boolean = false,
    /** null lets the caller decide: initial/full default on, materials-only default off. */
    val regeneratePlan: Boolean? = null,
    val decisions: Map<String, ConflictChoice> = emptyMap(),
    val estimatedHoursByTopicKey: Map<String, Double> = emptyMap(),
    /**
     * Materials-only imports ignore AI-invented new topics unless the user opts
     * in. Ignored for INITIAL/FULL_UPDATE, where new topics are the point.
     */
    val includeNewTopics: Boolean = false,
    /** `TYPE:key` records the user deliberately renamed in the review draft. */
    val reviewEditedKeys: Set<String> = emptySet(),
    val sessionId: Long? = null,
    val promptTemplateId: String? = null,
    val promptTemplateVersion: Int? = null,
)

data class ImportCounts(
    val created: Int = 0,
    val updated: Int = 0,
    val unchanged: Int = 0,
    val skipped: Int = 0,
    val superseded: Int = 0,
)

data class ImportSummary(
    val importId: Long = 0,
    val mode: ImportMode,
    val phases: ImportCounts = ImportCounts(),
    val subjects: ImportCounts = ImportCounts(),
    val topics: ImportCounts = ImportCounts(),
    val subtopics: ImportCounts = ImportCounts(),
    val sources: ImportCounts = ImportCounts(),
    val resources: ImportCounts = ImportCounts(),
    val videos: ImportCounts = ImportCounts(),
    val warnings: List<String> = emptyList(),
    val conflictsResolved: Int = 0,
    val ambiguous: List<AmbiguousImportMatch> = emptyList(),
    /** Plan regeneration happens outside the commit transaction. */
    val planRegenerated: Boolean = false,
    val planError: String? = null,
) {
    val totalCreated: Int get() = listOf(phases, subjects, topics, subtopics, sources, resources, videos).sumOf { it.created }
    val totalUpdated: Int get() = listOf(phases, subjects, topics, subtopics, sources, resources, videos).sumOf { it.updated }
    val totalUnchanged: Int get() = listOf(phases, subjects, topics, subtopics, sources, resources, videos).sumOf { it.unchanged }
    val totalSkipped: Int get() = listOf(phases, subjects, topics, subtopics, sources, resources, videos).sumOf { it.skipped }
    val totalSuperseded: Int get() = listOf(phases, subjects, topics, subtopics, sources, resources, videos).sumOf { it.superseded }
}
