package com.preppilot.app.domain.aiplan

import com.preppilot.app.domain.Dates
import com.preppilot.app.domain.syllabusimport.SyllabusJsonRepair
import org.json.JSONObject
import java.time.LocalDate

/**
 * Extracts a guided plan from an arbitrary AI reply.
 *
 * Extraction order is fixed:
 * 1. the last fenced `preppilot_plan` block (case-insensitive, CRLF/indent/tilde
 *    tolerant, unclosed fence allowed),
 * 2. a fenced `json` block containing `schemaVersion`, `plan` and `days`,
 * 3. a Markdown day-wise table (multiple split tables are concatenated).
 *
 * Malformed input never throws; it returns [ParsedGuidedPlan.errors].
 */
object GuidedPlanReplyParser {

    const val MARKDOWN_WARNING =
        "Only the day-wise schedule was imported from the Markdown table. " +
            "Exam pattern, syllabus topics, mocks, resources and other sections " +
            "were not found and are left empty."

    private const val MAX_FENCE_SCAN_LINES = 500_000

    private data class FenceBlock(
        val label: String,
        val content: String,
    )

    fun parse(reply: String): ParsedGuidedPlan =
        runCatching { parseInternal(reply) }.getOrElse { error ->
            ParsedGuidedPlan(
                errors = listOf(
                    "Could not read the AI reply: ${error.message ?: "unexpected format"}.",
                ),
            )
        }

    private fun parseInternal(reply: String): ParsedGuidedPlan {
        if (reply.isBlank()) {
            return ParsedGuidedPlan(
                errors = listOf("Paste the AI reply first."),
            )
        }
        val text = reply.replace("\r\n", "\n").replace('\r', '\n')
        val warnings = mutableListOf<String>()
        val fences = extractFences(text)

        // 1. Last fenced preppilot_plan block.
        val planBlocks = fences.filter { it.label.equals("preppilot_plan", ignoreCase = true) }
        if (planBlocks.isNotEmpty()) {
            val block = planBlocks.last()
            val obj = parseJsonObject(block.content)
            if (obj != null) {
                val document = runCatching { GuidedPlanDocumentCodec.documentFromJson(obj) }.getOrNull()
                if (document != null) {
                    return ParsedGuidedPlan(
                        document = document,
                        format = GuidedPlanReplyFormat.APPENDIX,
                        warnings = warnings.toList(),
                    )
                }
            }
            warnings += "The preppilot_plan block was found but could not be read as JSON. " +
                "Trying another part of the reply."
        }

        // 2. Last fenced json block that looks like the guided plan document.
        val jsonBlocks = fences.filter { it.label.equals("json", ignoreCase = true) }
        for (block in jsonBlocks.asReversed()) {
            val obj = parseJsonObject(block.content) ?: continue
            if (obj.has("schemaVersion") && obj.has("plan") && obj.has("days")) {
                val document = runCatching { GuidedPlanDocumentCodec.documentFromJson(obj) }.getOrNull()
                    ?: continue
                return ParsedGuidedPlan(
                    document = document,
                    format = GuidedPlanReplyFormat.JSON_FENCE,
                    warnings = warnings.toList(),
                )
            }
        }

        // 3. Markdown day-wise table fallback.
        val markdown = parseMarkdownTables(text)
        if (markdown != null) {
            if (markdown.document != null && markdown.errors.isEmpty()) {
                return ParsedGuidedPlan(
                    document = markdown.document,
                    format = GuidedPlanReplyFormat.MARKDOWN_TABLE,
                    warnings = (warnings + markdown.warnings).distinct(),
                )
            }
            return ParsedGuidedPlan(
                document = markdown.document,
                format = GuidedPlanReplyFormat.MARKDOWN_TABLE,
                warnings = (warnings + markdown.warnings).distinct(),
                errors = markdown.errors,
            )
        }

        return ParsedGuidedPlan(
            warnings = warnings.toList(),
            errors = listOf(
                "No PrepPilot guided-plan appendix, JSON block or day-wise Markdown table " +
                    "was found in the reply. Paste the complete AI reply, including the " +
                    "preppilot_plan code block.",
            ),
        )
    }

    // ------------------------------------------------------------- fences
    private fun extractFences(text: String): List<FenceBlock> {
        val lines = text.split('\n')
        if (lines.size > MAX_FENCE_SCAN_LINES) return emptyList()
        val blocks = mutableListOf<FenceBlock>()
        var index = 0
        while (index < lines.size) {
            val open = parseFenceLine(lines[index])
            if (open == null || open.isClosing) {
                index++
                continue
            }
            val fenceChar = open.char
            val fenceLength = open.length
            val label = open.label
            val content = StringBuilder()
            var cursor = index + 1
            var closed = false
            while (cursor < lines.size) {
                val candidate = parseFenceLine(lines[cursor])
                if (
                    candidate != null &&
                    candidate.isClosing &&
                    candidate.char == fenceChar &&
                    candidate.length >= fenceLength
                ) {
                    closed = true
                    cursor++
                    break
                }
                if (content.isNotEmpty()) content.append('\n')
                content.append(lines[cursor])
                cursor++
            }
            if (label.isNotEmpty()) {
                blocks += FenceBlock(label = label, content = content.toString())
            }
            index = if (closed) cursor else lines.size
        }
        return blocks
    }

    private data class FenceLine(
        val char: Char,
        val length: Int,
        val label: String,
        val isClosing: Boolean,
    )

    private fun parseFenceLine(line: String): FenceLine? {
        val trimmed = line.trimStart()
        if (trimmed.isEmpty()) return null
        val first = trimmed[0]
        if (first != '`' && first != '~') return null
        var length = 0
        while (length < trimmed.length && trimmed[length] == first) length++
        if (length < 3) return null
        val rest = trimmed.substring(length).trim()
        if (rest.isEmpty()) {
            return FenceLine(first, length, "", isClosing = true)
        }
        // A code-fence opening line may carry an info string; use the first token.
        val label = rest.split(Regex("\\s+")).firstOrNull().orEmpty()
        // A line like ```json { ... } is an opening fence, not a closing fence.
        return FenceLine(first, length, label, isClosing = false)
    }

    private fun parseJsonObject(content: String): JSONObject? {
        val trimmed = content.trim().trimStart('\uFEFF')
        if (trimmed.isEmpty()) return null
        runCatching { JSONObject(trimmed) }.getOrNull()?.let { return it }
        val repaired = runCatching { SyllabusJsonRepair.repair(trimmed) }.getOrNull() ?: return null
        return runCatching { JSONObject(repaired.text) }.getOrNull()
    }

    // ------------------------------------------------------------- Markdown
    private data class MarkdownResult(
        val document: GuidedPlanDocument?,
        val warnings: List<String>,
        val errors: List<String>,
    )

    private data class MarkdownTable(
        val headers: List<String>,
        val rows: List<List<String>>,
    )

    private fun parseMarkdownTables(text: String): MarkdownResult? {
        val lines = text.split('\n')
        val tables = mutableListOf<MarkdownTable>()
        var index = 0
        while (index + 1 < lines.size) {
            if (!looksLikeTableRow(lines[index])) {
                index++
                continue
            }
            if (!isSeparatorRow(lines[index + 1])) {
                index++
                continue
            }
            val headers = splitTableRow(lines[index])
            val rows = mutableListOf<List<String>>()
            var cursor = index + 2
            while (cursor < lines.size) {
                val line = lines[cursor]
                if (!looksLikeTableRow(line) || isSeparatorRow(line)) break
                val cells = splitTableRow(line)
                if (cells.isNotEmpty()) rows += cells
                cursor++
            }
            if (headers.isNotEmpty() && rows.isNotEmpty()) {
                tables += MarkdownTable(headers, rows)
            }
            index = cursor
        }
        if (tables.isEmpty()) return null

        data class Row(
            val day: Int,
            val date: String?,
            val technicalTopic: String,
            val partATopic: String,
            val mcqTarget: GuidedPlanMcqTarget?,
        )

        val collected = mutableListOf<Row>()
        var foundMatchingTable = false
        tables.forEach { table ->
            val header = table.headers.map { cleanCell(it).lowercase() }
            val dayIndex = header.indexOfFirst { cell ->
                cell == "day" || cell == "day #" || cell == "day no" ||
                    cell.matches(Regex("""day\s*\d*"""))
            }
            val technicalIndex = header.indexOfFirst { cell ->
                cell.contains("technical") ||
                    cell.contains("syllabus") ||
                    cell.contains("part b") ||
                    cell.contains("part-b") ||
                    cell.contains("partb") ||
                    (cell.contains("topic") &&
                        !cell.contains("part a") &&
                        !cell.contains("part-a") &&
                        !cell.contains("general"))
            }
            val partAIndex = header.indexOfFirst { cell ->
                cell.contains("part a") ||
                    cell.contains("part-a") ||
                    cell.contains("parta") ||
                    cell.contains("general")
            }
            val dateIndex = header.indexOfFirst { it.contains("date") }
            val mcqIndex = header.indexOfFirst { cell ->
                cell.contains("mcq") || cell.contains("question") || cell.contains("target")
            }
            if (dayIndex < 0 || technicalIndex < 0 || partAIndex < 0) return@forEach
            foundMatchingTable = true
            table.rows.forEach { cells ->
                val dayCell = cells.getOrNull(dayIndex).orEmpty()
                val day = parseDayNumber(dayCell) ?: return@forEach
                val date = dateIndex.takeIf { it >= 0 }
                    ?.let { cells.getOrNull(it) }
                    ?.let { extractIsoDate(it) }
                val technical = cleanCell(cells.getOrNull(technicalIndex).orEmpty())
                val partA = cleanCell(cells.getOrNull(partAIndex).orEmpty())
                val mcq = mcqIndex.takeIf { it >= 0 }
                    ?.let { cells.getOrNull(it) }
                    ?.let { parseMcqTarget(it) }
                collected += Row(
                    day = day,
                    date = date,
                    technicalTopic = technical,
                    partATopic = partA,
                    mcqTarget = mcq,
                )
            }
        }
        if (!foundMatchingTable || collected.isEmpty()) return null

        val sorted = collected.sortedBy { it.day }
        val duplicates = sorted.groupBy { it.day }.filterValues { it.size > 1 }.keys.sorted()
        if (duplicates.isNotEmpty()) {
            return MarkdownResult(
                document = null,
                warnings = listOf(MARKDOWN_WARNING),
                errors = listOf(
                    "The Markdown tables repeat day(s) ${duplicates.joinToString(", ")}. " +
                        "Each day must appear once.",
                ),
            )
        }
        val expected = (1..sorted.size).toList()
        if (sorted.map { it.day } != expected) {
            val missing = expected.filter { it !in sorted.map { row -> row.day } }
            val detail = if (missing.isNotEmpty()) {
                "Missing day(s): ${missing.take(12).joinToString(", ")}" +
                    if (missing.size > 12) "…" else ""
            } else {
                "Found days: ${sorted.map { it.day }.take(12).joinToString(", ")}"
            }
            return MarkdownResult(
                document = null,
                warnings = listOf(MARKDOWN_WARNING),
                errors = listOf(
                    "The day-wise Markdown table must list consecutive days starting at 1. $detail",
                ),
            )
        }
        val days = sorted.map { row ->
            GuidedPlanDay(
                day = row.day,
                date = row.date,
                phase = null,
                technicalTopic = row.technicalTopic,
                technicalTopicIds = emptyList(),
                partATopic = row.partATopic,
                mcqTarget = row.mcqTarget,
                kind = "study",
                mockNumber = null,
            )
        }
        val firstDate = days.firstOrNull()?.date.orEmpty()
        val document = GuidedPlanDocument(
            schemaVersion = GuidedPlanPromptTemplate.SCHEMA_VERSION,
            plan = GuidedPlanMeta(
                startDate = firstDate,
                totalDays = days.size,
                sourceProvided = false,
            ),
            days = days,
        )
        return MarkdownResult(
            document = document,
            warnings = listOf(MARKDOWN_WARNING),
            errors = emptyList(),
        )
    }

    private fun looksLikeTableRow(line: String): Boolean {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || !trimmed.contains('|')) return false
        return true
    }

    private fun isSeparatorRow(line: String): Boolean {
        if (!line.contains('-')) return false
        val cells = splitTableRow(line)
        if (cells.isEmpty()) return false
        return cells.all { cell ->
            val trimmed = cell.trim()
            trimmed.isNotEmpty() &&
                trimmed.matches(Regex(""":?-{1,}:?"""))
        }
    }

    private fun splitTableRow(line: String): List<String> {
        var trimmed = line.trim()
        if (trimmed.startsWith("|")) trimmed = trimmed.substring(1)
        if (trimmed.endsWith("|") && !trimmed.endsWith("\\|")) {
            trimmed = trimmed.substring(0, trimmed.length - 1)
        }
        val cells = mutableListOf<String>()
        val current = StringBuilder()
        var index = 0
        while (index < trimmed.length) {
            val ch = trimmed[index]
            when {
                ch == '\\' && index + 1 < trimmed.length && trimmed[index + 1] == '|' -> {
                    current.append('|')
                    index += 2
                }
                ch == '|' -> {
                    cells += current.toString().trim()
                    current.clear()
                    index++
                }
                else -> {
                    current.append(ch)
                    index++
                }
            }
        }
        cells += current.toString().trim()
        return cells
    }

    private fun cleanCell(raw: String): String {
        var text = raw.trim()
        text = text.replace(Regex("""\*\*(.*?)\*\*"""), "$1")
        text = text.replace(Regex("""__(.*?)__"""), "$1")
        text = text.replace(Regex("""`(.*?)`"""), "$1")
        text = text.replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), " ")
        return text.trim()
    }

    private fun parseDayNumber(raw: String): Int? {
        val cleaned = cleanCell(raw)
        val match = Regex("""\d+""").find(cleaned) ?: return null
        val value = match.value.toIntOrNull() ?: return null
        return value.takeIf { it > 0 }
    }

    private fun extractIsoDate(raw: String): String? {
        val match = Regex("""\b(\d{4}-\d{2}-\d{2})\b""").find(cleanCell(raw)) ?: return null
        val value = match.groupValues[1]
        val parsed = runCatching { LocalDate.parse(value) }.getOrNull() ?: return null
        return Dates.format(parsed)
    }

    /** Parses `35 + 15`, `35 / 15`, `35 technical + 15 Part A` and similar. */
    internal fun parseMcqTarget(raw: String?): GuidedPlanMcqTarget? {
        if (raw.isNullOrBlank()) return null
        val text = cleanCell(raw)
        if (text.isEmpty()) return null
        val techLabel = Regex(
            """(\d+)\s*(?:mcqs?\s*)?(?:technical|tech|part\s*b)\b""",
            RegexOption.IGNORE_CASE,
        ).find(text)?.groupValues?.get(1)?.toIntOrNull()
        val partALabel = Regex(
            """(\d+)\s*(?:mcqs?\s*)?(?:part\s*a|general)\b""",
            RegexOption.IGNORE_CASE,
        ).find(text)?.groupValues?.get(1)?.toIntOrNull()
        if (techLabel != null || partALabel != null) {
            return GuidedPlanMcqTarget(technical = techLabel, partA = partALabel)
        }
        val pair = Regex(
            """^\s*(\d+)\s*(?:\+|\/|&|\band\b)\s*(\d+)\s*(?:mcqs?)?\s*$""",
            RegexOption.IGNORE_CASE,
        ).find(text)
        if (pair != null) {
            return GuidedPlanMcqTarget(
                technical = pair.groupValues[1].toIntOrNull(),
                partA = pair.groupValues[2].toIntOrNull(),
            )
        }
        val numbers = Regex("""\d+""").findAll(text)
            .mapNotNull { it.value.toIntOrNull() }
            .toList()
        return when {
            numbers.size >= 2 -> GuidedPlanMcqTarget(numbers[0], numbers[1])
            numbers.size == 1 -> GuidedPlanMcqTarget(numbers[0], null)
            else -> null
        }
    }
}
