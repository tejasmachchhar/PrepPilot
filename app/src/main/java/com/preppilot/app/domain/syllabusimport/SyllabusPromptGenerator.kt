package com.preppilot.app.domain.syllabusimport

/**
 * Input for generating an exam-specific syllabus or learning-materials prompt.
 *
 * All fields are plain data so the generator remains pure and unit-testable.
 * No network call is made: the user copies the text into their own AI app.
 */
data class SyllabusResearchRequest(
    val examName: String,
    val conductingBody: String? = null,
    val examAuthority: String? = null,
    val examYear: String? = null,
    val targetPost: String? = null,
    val stageName: String? = null,
    val examDate: String? = null,
    val officialSourceAvailable: Boolean = false,
    val hasNotification: Boolean = false,
    val notificationText: String? = null,
    val notificationUrl: String? = null,
    val language: String = "English",
    val wellKnownExam: Boolean? = null,
    val additionalContext: String? = null,
    val additionalInstructions: String? = null,
    val studyMaterialLinks: List<MaterialLink> = emptyList(),
    val existingSyllabus: ExistingSyllabusOutline? = null,
    val mode: ImportMode = ImportMode.INITIAL,
    /** Records which prompt template produced the text, for import audit. */
    val promptTemplateId: String? = null,
) {
    /** Backwards-compatible alias used by earlier call sites. */
    val materialLinks: List<MaterialLink> get() = studyMaterialLinks
}

/**
 * Facade over [SyllabusPromptTemplates].
 *
 * [build] keeps the original v1 entry point and delegates to the syllabus
 * template. New callers should use [buildFor] with an explicit [ImportMode].
 */
object SyllabusPromptGenerator {

    fun build(request: SyllabusResearchRequest): String =
        SyllabusPromptTemplates.SYLLABUS_RESEARCH.build(request)

    fun buildFor(mode: ImportMode, request: SyllabusResearchRequest): String =
        SyllabusPromptTemplates.forMode(mode).build(request.copy(mode = mode))

    fun templateFor(mode: ImportMode): PromptTemplate = SyllabusPromptTemplates.forMode(mode)
}
