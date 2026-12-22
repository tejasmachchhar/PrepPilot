package com.preppilot.app.domain.syllabusimport

import com.preppilot.app.domain.ResourceType

/**
 * Normalizes free-text resource types returned by an external AI.
 *
 * Aliases are a parser/editor concern; they never add parallel enum values to
 * [ResourceType]. Unknown values become [ResourceType.OTHER] and are reported
 * as warnings so the review screen can correct them.
 */
object ResourceTypeAliases {

    private val aliases: Map<String, ResourceType> = buildMap {
        fun put(type: ResourceType, vararg keys: String) {
            keys.forEach { key -> put(key, type) }
        }
        put(ResourceType.VIDEO, "video", "youtube", "yt", "video lecture", "lecture", "video lectures")
        put(ResourceType.ONE_SHOT, "one shot", "one-shot", "oneshot", "oneshot lecture", "one shot lecture")
        put(ResourceType.PLAYLIST, "youtube playlist", "playlist", "video playlist", "playlist resource")
        put(ResourceType.LIVE_CLASS, "live class", "live lecture")
        put(ResourceType.TEXTBOOK, "book", "textbook", "text book")
        put(ResourceType.EBOOK, "ebook", "e-book", "digital book")
        put(ResourceType.PDF, "pdf")
        put(ResourceType.PDF_NOTES, "pdf notes", "pdfnotes")
        put(ResourceType.HANDWRITTEN_NOTES, "handwritten notes", "handwritten")
        put(ResourceType.REFERENCE_BOOK, "reference book", "reference")
        put(ResourceType.FORMULA_SHEET, "formula sheet", "formula")
        put(ResourceType.MIND_MAP, "mind map", "mindmap")
        put(ResourceType.FLASHCARDS, "flashcards", "flash cards")
        put(ResourceType.QUESTION_BANK, "question bank", "questionbank")
        put(ResourceType.PYQ, "pyq", "pyqs", "previous year questions", "previous-year questions", "previous year papers")
        put(ResourceType.PRACTICE_SET, "practice set", "practice")
        put(ResourceType.WORKSHEET, "worksheet")
        put(ResourceType.ASSIGNMENT, "assignment")
        put(ResourceType.MOCK_TEST, "mock", "mock test", "test series", "mocktest")
        put(ResourceType.AUDIO_LECTURE, "audio", "audio lecture", "podcast")
        put(ResourceType.DOUBT_SESSION, "doubt session", "doubt-solving session")
        put(ResourceType.NOTES, "notes", "study notes")
        put(ResourceType.WEBSITE, "website", "article", "blog", "web", "web page", "webpage")
        put(ResourceType.OTHER, "other", "unknown")
    }

    fun normalize(value: String?): ResourceType? {
        val key = value?.trim()?.lowercase()?.replace('_', ' ') ?: return null
        if (key.isBlank()) return null
        aliases[key]?.let { return it }
        // Accept canonical enum names such as "PDF_NOTES" or "Mock_Test".
        ResourceType.entries.firstOrNull { it.name.equals(value.trim(), ignoreCase = true) }?.let { return it }
        return null
    }

    /** Canonical enum name for persistence, falling back to OTHER. */
    fun canonicalName(value: String?): String = normalize(value)?.name ?: ResourceType.OTHER.name
}
