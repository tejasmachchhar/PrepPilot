package com.preppilot.app.domain.aiplan

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/** Parsed machine-readable guided plan (appendix schema v1). */
data class GuidedPlanDocument(
    val schemaVersion: Int = GuidedPlanPromptTemplate.SCHEMA_VERSION,
    val plan: GuidedPlanMeta = GuidedPlanMeta(),
    val exam: GuidedPlanExam = GuidedPlanExam(),
    val pattern: GuidedPlanPattern = GuidedPlanPattern(),
    val topics: List<GuidedPlanTopic> = emptyList(),
    val timeSplit: List<GuidedPlanTimeSplit> = emptyList(),
    val dailyRoutine: List<GuidedPlanRoutineItem> = emptyList(),
    val revisionCycle: List<GuidedPlanRevisionItem> = emptyList(),
    val days: List<GuidedPlanDay> = emptyList(),
    val mocks: List<GuidedPlanMock> = emptyList(),
    val checklist: List<String> = emptyList(),
    val resources: List<GuidedPlanResource> = emptyList(),
)

data class GuidedPlanMeta(
    val startDate: String = "",
    val totalDays: Int = 0,
    val dailyStudyHours: String? = null,
    val level: String? = null,
    val method: String? = null,
    val examDate: String? = null,
    val sourceProvided: Boolean = false,
)

data class GuidedPlanExam(
    val name: String = "",
    val post: String? = null,
    val conductingBody: String? = null,
)

data class GuidedPlanPattern(
    val totalQuestions: Int? = null,
    val totalMarks: Double? = null,
    val durationMinutes: Int? = null,
    val negativeMarking: Double? = null,
    val parts: List<GuidedPlanPart> = emptyList(),
)

data class GuidedPlanPart(
    val id: String = "",
    val name: String = "",
    val questions: Int? = null,
    val marks: Double? = null,
    val qualifyingPercent: Double? = null,
    val qualifyingMarks: Double? = null,
    val targetMinMarks: Double? = null,
    val targetMaxMarks: Double? = null,
)

data class GuidedPlanTopic(
    val id: String = "",
    val part: String = "",
    val section: String = "",
    val name: String = "",
    val priority: Int? = null,
    val mcqTarget: Int? = null,
    val estimatedHours: Double? = null,
)

data class GuidedPlanTimeSplit(
    val area: String = "",
    val percent: Double? = null,
)

data class GuidedPlanRoutineItem(
    val activity: String = "",
    val minutes: Int? = null,
)

data class GuidedPlanRevisionItem(
    val dayOffset: Int? = null,
    val label: String = "",
    val action: String = "",
)

data class GuidedPlanMcqTarget(
    val technical: Int? = null,
    val partA: Int? = null,
) {
    val isEmpty: Boolean get() = technical == null && partA == null
}

data class GuidedPlanDay(
    val day: Int = 0,
    val date: String? = null,
    val phase: String? = null,
    val technicalTopic: String = "",
    val technicalTopicIds: List<String> = emptyList(),
    val partATopic: String = "",
    val mcqTarget: GuidedPlanMcqTarget? = null,
    val kind: String = "study",
    val mockNumber: Int? = null,
)

data class GuidedPlanMock(
    val number: Int = 0,
    val day: Int? = null,
    val date: String? = null,
    val purpose: String = "",
    val partAMarks: Double? = null,
    val partBMarks: Double? = null,
)

data class GuidedPlanResource(
    val topicId: String? = null,
    val title: String = "",
    val type: String? = null,
    val note: String? = null,
)

/** How the plan document was extracted from the AI reply. */
enum class GuidedPlanReplyFormat {
    APPENDIX,
    JSON_FENCE,
    MARKDOWN_TABLE,
}

/** Result of reading an arbitrary AI reply. Never throws. */
data class ParsedGuidedPlan(
    val document: GuidedPlanDocument? = null,
    val format: GuidedPlanReplyFormat? = null,
    val warnings: List<String> = emptyList(),
    val errors: List<String> = emptyList(),
) {
    val ok: Boolean get() = document != null && errors.isEmpty()
}

/** One validation finding for a parsed/edited guided plan. */
enum class GuidedPlanIssueSeverity { ERROR, WARNING }

data class GuidedPlanIssue(
    val severity: GuidedPlanIssueSeverity,
    val message: String,
)

data class GuidedPlanValidation(
    val errors: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
) {
    val isValid: Boolean get() = errors.isEmpty()
}

/**
 * Canonical JSON encoding for [GuidedPlanDocument].
 *
 * The writer uses a fixed key order, fixed number formatting and explicit
 * escaping so that the same document always produces byte-identical JSON on
 * every device. That makes the SHA-256 fingerprint stable and usable for
 * idempotent imports and backups.
 */
object GuidedPlanDocumentCodec {

    fun encode(document: GuidedPlanDocument): String = buildString {
        append('{')
        field("schemaVersion", document.schemaVersion)
        comma()
        key("plan"); appendPlan(document.plan)
        comma()
        key("exam"); appendExam(document.exam)
        comma()
        key("pattern"); appendPattern(document.pattern)
        comma()
        key("topics"); appendArray(document.topics) { appendTopic(it) }
        comma()
        key("timeSplit"); appendArray(document.timeSplit) { appendTimeSplit(it) }
        comma()
        key("dailyRoutine"); appendArray(document.dailyRoutine) { appendRoutine(it) }
        comma()
        key("revisionCycle"); appendArray(document.revisionCycle) { appendRevision(it) }
        comma()
        key("days"); appendArray(document.days) { appendDay(it) }
        comma()
        key("mocks"); appendArray(document.mocks) { appendMock(it) }
        comma()
        key("checklist"); appendStringArray(document.checklist)
        comma()
        key("resources"); appendArray(document.resources) { appendResource(it) }
        append('}')
    }

    fun decode(raw: String?): GuidedPlanDocument? {
        if (raw.isNullOrBlank()) return null
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        return runCatching { documentFromJson(root) }.getOrNull()
    }

    fun fingerprint(document: GuidedPlanDocument): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(encode(document).toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    // ------------------------------------------------------------ writer
    private fun StringBuilder.key(name: String) {
        append('"').append(name).append('"').append(':')
    }

    private fun StringBuilder.comma() = append(',')

    private fun StringBuilder.field(name: String, value: String?) {
        key(name)
        appendString(value)
    }

    private fun StringBuilder.field(name: String, value: Int?) {
        key(name)
        append(value?.toString() ?: "null")
    }

    private fun StringBuilder.field(name: String, value: Double?) {
        key(name)
        appendNumber(value)
    }

    private fun StringBuilder.field(name: String, value: Boolean) {
        key(name)
        append(value)
    }

    private fun StringBuilder.appendString(value: String?) {
        if (value == null) {
            append("null")
            return
        }
        append('"')
        value.forEach { ch ->
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                else -> if (ch.code < 0x20) {
                    append("\\u").append(ch.code.toString(16).padStart(4, '0'))
                } else {
                    append(ch)
                }
            }
        }
        append('"')
    }

    private fun StringBuilder.appendNumber(value: Double?) {
        if (value == null || value.isNaN() || value.isInfinite()) {
            append("null")
        } else if (value == 0.0) {
            append("0.0")
        } else {
            append(value.toString())
        }
    }

    private fun StringBuilder.appendStringArray(values: List<String>) {
        append('[')
        values.forEachIndexed { index, value ->
            if (index > 0) append(',')
            appendString(value)
        }
        append(']')
    }

    private inline fun <T> StringBuilder.appendArray(
        values: List<T>,
        crossinline item: StringBuilder.(T) -> Unit,
    ) {
        append('[')
        values.forEachIndexed { index, value ->
            if (index > 0) append(',')
            item(value)
        }
        append(']')
    }

    private fun StringBuilder.appendPlan(plan: GuidedPlanMeta) {
        append('{')
        field("startDate", plan.startDate)
        comma(); field("totalDays", plan.totalDays)
        comma(); field("dailyStudyHours", plan.dailyStudyHours)
        comma(); field("level", plan.level)
        comma(); field("method", plan.method)
        comma(); field("examDate", plan.examDate)
        comma(); field("sourceProvided", plan.sourceProvided)
        append('}')
    }

    private fun StringBuilder.appendExam(exam: GuidedPlanExam) {
        append('{')
        field("name", exam.name)
        comma(); field("post", exam.post)
        comma(); field("conductingBody", exam.conductingBody)
        append('}')
    }

    private fun StringBuilder.appendPattern(pattern: GuidedPlanPattern) {
        append('{')
        field("totalQuestions", pattern.totalQuestions)
        comma(); field("totalMarks", pattern.totalMarks)
        comma(); field("durationMinutes", pattern.durationMinutes)
        comma(); field("negativeMarking", pattern.negativeMarking)
        comma(); key("parts"); appendArray(pattern.parts) { appendPart(it) }
        append('}')
    }

    private fun StringBuilder.appendPart(part: GuidedPlanPart) {
        append('{')
        field("id", part.id)
        comma(); field("name", part.name)
        comma(); field("questions", part.questions)
        comma(); field("marks", part.marks)
        comma(); field("qualifyingPercent", part.qualifyingPercent)
        comma(); field("qualifyingMarks", part.qualifyingMarks)
        comma(); field("targetMinMarks", part.targetMinMarks)
        comma(); field("targetMaxMarks", part.targetMaxMarks)
        append('}')
    }

    private fun StringBuilder.appendTopic(topic: GuidedPlanTopic) {
        append('{')
        field("id", topic.id)
        comma(); field("part", topic.part)
        comma(); field("section", topic.section)
        comma(); field("name", topic.name)
        comma(); field("priority", topic.priority)
        comma(); field("mcqTarget", topic.mcqTarget)
        comma(); field("estimatedHours", topic.estimatedHours)
        append('}')
    }

    private fun StringBuilder.appendTimeSplit(item: GuidedPlanTimeSplit) {
        append('{')
        field("area", item.area)
        comma(); field("percent", item.percent)
        append('}')
    }

    private fun StringBuilder.appendRoutine(item: GuidedPlanRoutineItem) {
        append('{')
        field("activity", item.activity)
        comma(); field("minutes", item.minutes)
        append('}')
    }

    private fun StringBuilder.appendRevision(item: GuidedPlanRevisionItem) {
        append('{')
        field("dayOffset", item.dayOffset)
        comma(); field("label", item.label)
        comma(); field("action", item.action)
        append('}')
    }

    private fun StringBuilder.appendDay(day: GuidedPlanDay) {
        append('{')
        field("day", day.day)
        comma(); field("date", day.date)
        comma(); field("phase", day.phase)
        comma(); field("technicalTopic", day.technicalTopic)
        comma(); key("technicalTopicIds"); appendStringArray(day.technicalTopicIds)
        comma(); field("partATopic", day.partATopic)
        comma(); key("mcqTarget")
        val target = day.mcqTarget
        if (target == null) append("null") else {
            append('{')
            field("technical", target.technical)
            comma(); field("partA", target.partA)
            append('}')
        }
        comma(); field("kind", day.kind)
        comma(); field("mockNumber", day.mockNumber)
        append('}')
    }

    private fun StringBuilder.appendMock(mock: GuidedPlanMock) {
        append('{')
        field("number", mock.number)
        comma(); field("day", mock.day)
        comma(); field("date", mock.date)
        comma(); field("purpose", mock.purpose)
        comma(); field("partAMarks", mock.partAMarks)
        comma(); field("partBMarks", mock.partBMarks)
        append('}')
    }

    private fun StringBuilder.appendResource(resource: GuidedPlanResource) {
        append('{')
        field("topicId", resource.topicId)
        comma(); field("title", resource.title)
        comma(); field("type", resource.type)
        comma(); field("note", resource.note)
        append('}')
    }

    // ------------------------------------------------------------ reader
    internal fun documentFromJson(root: JSONObject): GuidedPlanDocument {
        val planJson = root.optJSONObject("plan") ?: JSONObject()
        val examJson = root.optJSONObject("exam") ?: JSONObject()
        val patternJson = root.optJSONObject("pattern") ?: JSONObject()
        val days = root.optJSONArray("days").objects().mapNotNull { obj ->
            runCatching { dayFromJson(obj) }.getOrNull()
        }
        val totalDays = planJson.intOrNull("totalDays")?.takeIf { it > 0 } ?: days.size
        val plan = GuidedPlanMeta(
            startDate = planJson.stringOrNull("startDate").orEmpty().trim(),
            totalDays = totalDays,
            dailyStudyHours = planJson.stringOrNull("dailyStudyHours"),
            level = planJson.stringOrNull("level"),
            method = planJson.stringOrNull("method"),
            examDate = planJson.stringOrNull("examDate"),
            sourceProvided = planJson.optBoolean("sourceProvided", false),
        )
        val exam = GuidedPlanExam(
            name = examJson.stringOrNull("name").orEmpty().trim(),
            post = examJson.stringOrNull("post"),
            conductingBody = examJson.stringOrNull("conductingBody"),
        )
        val pattern = GuidedPlanPattern(
            totalQuestions = patternJson.intOrNull("totalQuestions"),
            totalMarks = patternJson.doubleOrNull("totalMarks"),
            durationMinutes = patternJson.intOrNull("durationMinutes"),
            negativeMarking = patternJson.doubleOrNull("negativeMarking"),
            parts = patternJson.optJSONArray("parts").objects().mapNotNull { obj ->
                runCatching {
                    GuidedPlanPart(
                        id = obj.stringOrNull("id").orEmpty(),
                        name = obj.stringOrNull("name").orEmpty(),
                        questions = obj.intOrNull("questions"),
                        marks = obj.doubleOrNull("marks"),
                        qualifyingPercent = obj.doubleOrNull("qualifyingPercent"),
                        qualifyingMarks = obj.doubleOrNull("qualifyingMarks"),
                        targetMinMarks = obj.doubleOrNull("targetMinMarks"),
                        targetMaxMarks = obj.doubleOrNull("targetMaxMarks"),
                    )
                }.getOrNull()
            },
        )
        val topics = root.optJSONArray("topics").objects().mapNotNull { obj ->
            runCatching {
                GuidedPlanTopic(
                    id = obj.stringOrNull("id").orEmpty(),
                    part = obj.stringOrNull("part").orEmpty(),
                    section = obj.stringOrNull("section").orEmpty(),
                    name = obj.stringOrNull("name").orEmpty(),
                    priority = obj.intOrNull("priority"),
                    mcqTarget = obj.intOrNull("mcqTarget"),
                    estimatedHours = obj.doubleOrNull("estimatedHours"),
                )
            }.getOrNull()
        }
        val timeSplit = root.optJSONArray("timeSplit").objects().mapNotNull { obj ->
            runCatching {
                GuidedPlanTimeSplit(
                    area = obj.stringOrNull("area").orEmpty(),
                    percent = obj.doubleOrNull("percent"),
                )
            }.getOrNull()
        }
        val routine = root.optJSONArray("dailyRoutine").objects().mapNotNull { obj ->
            runCatching {
                GuidedPlanRoutineItem(
                    activity = obj.stringOrNull("activity").orEmpty(),
                    minutes = obj.intOrNull("minutes"),
                )
            }.getOrNull()
        }
        val revision = root.optJSONArray("revisionCycle").objects().mapNotNull { obj ->
            runCatching {
                GuidedPlanRevisionItem(
                    dayOffset = obj.intOrNull("dayOffset"),
                    label = obj.stringOrNull("label").orEmpty(),
                    action = obj.stringOrNull("action").orEmpty(),
                )
            }.getOrNull()
        }
        val mocks = root.optJSONArray("mocks").objects().mapNotNull { obj ->
            runCatching { mockFromJson(obj) }.getOrNull()
        }
        val checklist = root.optJSONArray("checklist").strings()
        val resources = root.optJSONArray("resources").objects().mapNotNull { obj ->
            runCatching {
                GuidedPlanResource(
                    topicId = obj.stringOrNull("topicId"),
                    title = obj.stringOrNull("title").orEmpty(),
                    type = obj.stringOrNull("type"),
                    note = obj.stringOrNull("note"),
                )
            }.getOrNull()
        }
        return GuidedPlanDocument(
            schemaVersion = root.intOrNull("schemaVersion") ?: GuidedPlanPromptTemplate.SCHEMA_VERSION,
            plan = plan,
            exam = exam,
            pattern = pattern,
            topics = topics,
            timeSplit = timeSplit,
            dailyRoutine = routine,
            revisionCycle = revision,
            days = days,
            mocks = mocks,
            checklist = checklist,
            resources = resources,
        )
    }

    private fun dayFromJson(obj: JSONObject): GuidedPlanDay {
        val mcqJson = obj.optJSONObject("mcqTarget")
        val mcq = mcqJson?.let {
            GuidedPlanMcqTarget(
                technical = it.intOrNull("technical"),
                partA = it.intOrNull("partA"),
            )
        }?.takeUnless { it.isEmpty }
        return GuidedPlanDay(
            day = obj.intOrNull("day") ?: 0,
            date = obj.stringOrNull("date"),
            phase = obj.stringOrNull("phase"),
            technicalTopic = obj.stringOrNull("technicalTopic").orEmpty(),
            technicalTopicIds = obj.optJSONArray("technicalTopicIds").strings(),
            partATopic = obj.stringOrNull("partATopic").orEmpty(),
            mcqTarget = mcq,
            kind = obj.stringOrNull("kind")?.trim()?.lowercase()?.ifBlank { "study" } ?: "study",
            mockNumber = obj.intOrNull("mockNumber"),
        )
    }

    private fun mockFromJson(obj: JSONObject): GuidedPlanMock = GuidedPlanMock(
        number = obj.intOrNull("number") ?: 0,
        day = obj.intOrNull("day"),
        date = obj.stringOrNull("date"),
        purpose = obj.stringOrNull("purpose").orEmpty(),
        partAMarks = obj.doubleOrNull("partAMarks"),
        partBMarks = obj.doubleOrNull("partBMarks"),
    )

    // ------------------------------------------------------------ JSON helpers
    private fun JSONObject.stringOrNull(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val value = opt(key)
        return when (value) {
            null, JSONObject.NULL -> null
            is String -> value
            is Number, is Boolean -> value.toString()
            else -> null
        }
    }

    private fun JSONObject.intOrNull(key: String): Int? {
        if (!has(key) || isNull(key)) return null
        val value = opt(key) ?: return null
        return when (value) {
            is Number -> value.toInt()
            is String -> value.trim().toIntOrNull()
                ?: value.trim().toDoubleOrNull()?.toInt()
            else -> null
        }
    }

    private fun JSONObject.doubleOrNull(key: String): Double? {
        if (!has(key) || isNull(key)) return null
        val value = opt(key) ?: return null
        return when (value) {
            is Number -> value.toDouble()
            is String -> value.trim().toDoubleOrNull()
            else -> null
        }
    }

    private fun JSONArray?.objects(): List<JSONObject> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { optJSONObject(it) }
    }

    private fun JSONArray?.strings(): List<String> {
        if (this == null) return emptyList()
        return (0 until length()).mapNotNull { index ->
            when (val value = opt(index)) {
                null, JSONObject.NULL -> null
                is String -> value
                is Number, is Boolean -> value.toString()
                else -> null
            }
        }
    }
}

/** Stable SHA-256 fingerprint of the canonical guided-plan document. */
object GuidedPlanFingerprint {
    fun of(document: GuidedPlanDocument): String = GuidedPlanDocumentCodec.fingerprint(document)
}
