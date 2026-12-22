package com.preppilot.app.domain.syllabusimport

/**
 * Best-effort repairs for AI responses that are almost valid JSON.
 *
 * This is deliberately conservative and is only invoked after the original
 * candidate failed to parse. It never invents missing fields: it removes
 * comments and trailing commas, both of which AI assistants add often and
 * which [org.json.JSONObject] rejects.
 */
internal object SyllabusJsonRepair {

    data class Repaired(
        val text: String,
        val changes: List<String>,
    )

    /** Returns null when nothing in [candidate] could be repaired. */
    fun repair(candidate: String): Repaired? {
        val changes = mutableListOf<String>()

        var text = stripComments(candidate)
        if (text != candidate) changes += "comments removed"

        val withoutTrailingCommas = stripTrailingCommas(text)
        if (withoutTrailingCommas != text) changes += "trailing commas removed"
        text = withoutTrailingCommas

        if (changes.isEmpty()) return null
        return Repaired(text = text, changes = changes)
    }

    private fun stripComments(text: String): String {
        val out = StringBuilder(text.length)
        var index = 0
        var inString = false
        var escaped = false
        while (index < text.length) {
            val char = text[index]
            if (inString) {
                out.append(char)
                when {
                    escaped -> escaped = false
                    char == '\\' -> escaped = true
                    char == '"' -> inString = false
                }
                index++
                continue
            }
            when {
                char == '"' -> {
                    inString = true
                    out.append(char)
                    index++
                }
                char == '/' && text.getOrNull(index + 1) == '/' -> {
                    index += 2
                    while (index < text.length && text[index] != '\n') index++
                }
                char == '/' && text.getOrNull(index + 1) == '*' -> {
                    index += 2
                    while (index < text.length &&
                        !(text[index] == '*' && text.getOrNull(index + 1) == '/')
                    ) {
                        index++
                    }
                    index = minOf(text.length, index + 2)
                }
                else -> {
                    out.append(char)
                    index++
                }
            }
        }
        return out.toString()
    }

    private fun stripTrailingCommas(text: String): String {
        val out = StringBuilder(text.length)
        var index = 0
        var inString = false
        var escaped = false
        while (index < text.length) {
            val char = text[index]
            if (inString) {
                out.append(char)
                when {
                    escaped -> escaped = false
                    char == '\\' -> escaped = true
                    char == '"' -> inString = false
                }
                index++
                continue
            }
            if (char == '"') {
                inString = true
                out.append(char)
                index++
                continue
            }
            if (char == ',') {
                var lookahead = index + 1
                while (lookahead < text.length && text[lookahead].isWhitespace()) lookahead++
                val next = text.getOrNull(lookahead)
                if (next == '}' || next == ']') {
                    // Drop the comma but keep any whitespace that follows it.
                    index++
                    continue
                }
            }
            out.append(char)
            index++
        }
        return out.toString()
    }
}
