package com.preppilot.app.domain.aiplan

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** Pure tracker inputs: the repository maps Room rows into these shapes. */
data class GuidedTrackerProgress(
    val dayNumber: Int,
    val technicalDone: Boolean = false,
    val technicalDoneOn: String? = null,
    val partADone: Boolean = false,
    val partADoneOn: String? = null,
    val checklistJson: String = "[]",
)

data class GuidedTrackerRevisionCompletion(
    val sourceDayNumber: Int,
    val cycleIndex: Int,
    val status: String,
    val completedOn: String? = null,
)

data class GuidedTrackerSession(
    val id: Long = 0,
    val date: String,
    val topicId: Long,
    val subjectId: Long? = null,
    val actualMinutes: Int = 0,
    val questionsAttempted: Int = 0,
    val questionsCorrect: Int = 0,
    val questionsIncorrect: Int = 0,
)

data class GuidedTrackerTopic(
    val id: Long,
    val name: String,
    val importedKey: String? = null,
    val subjectId: Long? = null,
    val subjectName: String = "",
    val subjectImportedKey: String? = null,
    val createdAt: Long = 0,
)

data class GuidedTrackerMockScore(
    val partId: String = "",
    val name: String = "",
    val marks: Double = 0.0,
    val maxMarks: Double? = null,
    val correct: Int? = null,
    val incorrect: Int? = null,
    val unattempted: Int? = null,
)

data class GuidedTrackerMockResult(
    val mockNumber: Int,
    val scores: List<GuidedTrackerMockScore> = emptyList(),
    val partAMarks: Double? = null,
    val partBMarks: Double? = null,
    val totalMarks: Double? = null,
    val takenOn: String = "",
    val notes: String = "",
    val linkedMockId: Long? = null,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

enum class GuidedTrackerPosition { BEFORE_PLAN, ON_PLAN, AFTER_PLAN }

enum class GuidedMcqPart { TECHNICAL, PART_A }

enum class GuidedRevisionStatus { PENDING, DONE, SKIPPED }

enum class GuidedMockStatus { UPCOMING, TODAY, DUE, RECORDED }

enum class GuidedThresholdStatus { PASS, FAIL, UNKNOWN }

data class GuidedChecklistItem(
    val index: Int,
    val text: String,
    val checked: Boolean,
)

data class GuidedResolvedTopic(
    val id: Long?,
    val name: String,
    val subjectId: Long?,
    val subjectName: String?,
    val importedKey: String?,
)

data class GuidedTrackerHeader(
    val planStart: LocalDate?,
    val planEnd: LocalDate?,
    val totalDays: Int,
    val position: GuidedTrackerPosition,
    val currentDayNumber: Int?,
    val today: LocalDate,
    val daysUntilStart: Long?,
    /** Source of truth is document.plan.examDate; null when the plan has none. */
    val examDate: LocalDate?,
    val daysUntilExam: Long?,
    val completedDays: Int,
    val technicalDoneDays: Int,
    val partADoneDays: Int,
    val currentPhase: String?,
    val currentKind: String?,
    val currentPlannedMock: GuidedPlanMock?,
)

data class GuidedTrackerDay(
    val dayNumber: Int,
    val date: LocalDate?,
    val day: GuidedPlanDay,
    val phase: String?,
    val kind: String,
    val technicalTopic: String,
    val resolvedTechnicalTopic: GuidedResolvedTopic?,
    val technicalMcqTarget: Int?,
    val technicalDone: Boolean,
    val technicalDoneOn: LocalDate?,
    val partATopic: String,
    val resolvedPartATopic: GuidedResolvedTopic?,
    val partAMcqTarget: Int?,
    val partADone: Boolean,
    val partADoneOn: LocalDate?,
    val checklist: List<GuidedChecklistItem>,
    val plannedMock: GuidedPlanMock?,
    val mockResult: GuidedTrackerMockResult?,
    val technicalAttemptsToday: Int,
    val partAAttemptsToday: Int,
    val technicalCorrectToday: Int,
    val partACorrectToday: Int,
    val technicalMinutesToday: Int,
    val partAMinutesToday: Int,
)

data class GuidedRevisionTask(
    val cycleIndex: Int,
    val offset: Int,
    val label: String,
    val action: String,
    val sourceDay: Int,
    val sourceDate: LocalDate?,
    /** Date the source technical topic was marked done. */
    val completionDate: LocalDate,
    val dueDate: LocalDate,
    val topicText: String,
    val status: GuidedRevisionStatus,
    val completedOn: LocalDate?,
    val overdue: Boolean,
)

data class GuidedRevisionGroups(
    val overdue: List<GuidedRevisionTask> = emptyList(),
    val dueToday: List<GuidedRevisionTask> = emptyList(),
    val upcoming: List<GuidedRevisionTask> = emptyList(),
    val later: List<GuidedRevisionTask> = emptyList(),
    val completed: List<GuidedRevisionTask> = emptyList(),
)

data class GuidedRevisionSummary(
    val tasks: List<GuidedRevisionTask> = emptyList(),
    val groups: GuidedRevisionGroups = GuidedRevisionGroups(),
    val warnings: List<String> = emptyList(),
)

data class GuidedTopicProgress(
    val topicId: Long?,
    val topicName: String,
    val importedKey: String?,
    val part: GuidedMcqPart,
    val target: Int?,
    val attempted: Int,
    val correct: Int,
    val incorrect: Int,
    /** correct / (correct + incorrect), or null when there are no scored attempts. */
    val accuracy: Double?,
    val accuracyPercent: Double?,
    /** attempted / target * 100 capped at 100; null when there is no target. */
    val targetPercent: Double?,
)

data class GuidedMcqProgress(
    val technicalAttempted: Int = 0,
    val technicalCorrect: Int = 0,
    val technicalIncorrect: Int = 0,
    val technicalTarget: Int? = null,
    val technicalAccuracy: Double? = null,
    val technicalAccuracyPercent: Double? = null,
    val technicalTargetPercent: Double? = null,
    val partAAttempted: Int = 0,
    val partACorrect: Int = 0,
    val partAIncorrect: Int = 0,
    val partATarget: Int? = null,
    val partAAccuracy: Double? = null,
    val partAAccuracyPercent: Double? = null,
    val partATargetPercent: Double? = null,
    val topics: List<GuidedTopicProgress> = emptyList(),
)

data class GuidedMockPartAssessment(
    val role: GuidedMockPartRole,
    val name: String,
    val partMarks: Double?,
    val maxMarks: Double?,
    val qualifyingMarks: Double?,
    val qualifyingStatus: GuidedThresholdStatus,
    val targetMinMarks: Double?,
    val targetMaxMarks: Double?,
    val targetStatus: GuidedThresholdStatus,
)

data class GuidedMockResultView(
    val mockNumber: Int,
    val scores: List<GuidedTrackerMockScore>,
    val partAMarks: Double?,
    val partBMarks: Double?,
    val totalMarks: Double?,
    val takenOn: LocalDate?,
    val takenOnRaw: String,
    val notes: String,
    val hasCounts: Boolean,
    val linkedMockId: Long?,
)

data class GuidedMockTrackerItem(
    val number: Int,
    val plannedDay: Int?,
    val date: LocalDate?,
    val purpose: String,
    val status: GuidedMockStatus,
    val isExtra: Boolean,
    val result: GuidedMockResultView?,
    val partAssessments: List<GuidedMockPartAssessment>,
    val qualifyingStatus: GuidedThresholdStatus,
    val targetStatus: GuidedThresholdStatus,
)

data class GuidedMockProgress(
    val items: List<GuidedMockTrackerItem> = emptyList(),
    val averagePartA: Double? = null,
    val averagePartB: Double? = null,
    val averageTotal: Double? = null,
    val bestTotal: Double? = null,
    val recordedCount: Int = 0,
)

data class GuidedTrackerState(
    val header: GuidedTrackerHeader,
    val days: List<GuidedTrackerDay>,
    val todayDay: GuidedTrackerDay?,
    val revision: GuidedRevisionSummary,
    val mcq: GuidedMcqProgress,
    val mocks: GuidedMockProgress,
) {
    fun day(dayNumber: Int): GuidedTrackerDay? = days.firstOrNull { it.dayNumber == dayNumber }
}

/** JSON helpers shared by the tracker and repository. */
object GuidedTrackerCodec {
    fun decodeChecklist(raw: String?): List<Boolean> {
        if (raw.isNullOrBlank()) return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).map { index ->
            when (val value = array.opt(index)) {
                is Boolean -> value
                is String -> value.equals("true", ignoreCase = true)
                is Number -> value.toInt() != 0
                else -> false
            }
        }
    }

    fun encodeChecklist(values: List<Boolean>): String = JSONArray().apply {
        values.forEach { put(it) }
    }.toString()

    fun decodeScores(raw: String?): List<GuidedTrackerMockScore> {
        if (raw.isNullOrBlank()) return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val obj = array.optJSONObject(index) ?: return@mapNotNull null
            runCatching {
                GuidedTrackerMockScore(
                    partId = obj.optString("partId", ""),
                    name = obj.optString("name", ""),
                    marks = obj.optDouble("marks", 0.0).takeUnless { it.isNaN() } ?: 0.0,
                    maxMarks = obj.optionalDouble("maxMarks"),
                    correct = obj.optionalInt("correct"),
                    incorrect = obj.optionalInt("incorrect"),
                    unattempted = obj.optionalInt("unattempted"),
                )
            }.getOrNull()
        }
    }

    fun encodeScores(scores: List<GuidedTrackerMockScore>): String = JSONArray().apply {
        scores.forEach { score ->
            val obj = JSONObject()
            obj.put("partId", score.partId)
            obj.put("name", score.name)
            obj.put("marks", score.marks)
            score.maxMarks?.let { obj.put("maxMarks", it) }
            score.correct?.let { obj.put("correct", it) }
            score.incorrect?.let { obj.put("incorrect", it) }
            score.unattempted?.let { obj.put("unattempted", it) }
            put(obj)
        }
    }.toString()

    private fun JSONObject.optionalInt(key: String): Int? =
        if (has(key) && !isNull(key)) optInt(key) else null

    private fun JSONObject.optionalDouble(key: String): Double? =
        if (has(key) && !isNull(key)) optDouble(key).takeUnless { it.isNaN() } else null
}

/**
 * Pure day-by-day evaluation for a committed Guided AI Plan. Never reads the
 * clock, never writes data and never auto-ticks tasks.
 */
object GuidedPlanTracker {

    fun evaluate(
        document: GuidedPlanDocument,
        today: LocalDate,
        progress: List<GuidedTrackerProgress> = emptyList(),
        revisionCompletions: List<GuidedTrackerRevisionCompletion> = emptyList(),
        sessions: List<GuidedTrackerSession> = emptyList(),
        topics: List<GuidedTrackerTopic> = emptyList(),
        mockResults: List<GuidedTrackerMockResult> = emptyList(),
    ): GuidedTrackerState {
        val planStart = parseDate(document.plan.startDate)
            ?: document.days.asSequence().mapNotNull { parseDate(it.date) }.firstOrNull()
        val totalDays = document.days.size.takeIf { it > 0 }
            ?: document.plan.totalDays.coerceAtLeast(0)
        val planEnd = document.days.asSequence().mapNotNull { parseDate(it.date) }.lastOrNull()
            ?: planStart?.let { start ->
                if (totalDays > 0) start.plusDays((totalDays - 1).toLong()) else start
            }
        val position = when {
            planStart != null && today.isBefore(planStart) -> GuidedTrackerPosition.BEFORE_PLAN
            planEnd != null && today.isAfter(planEnd) -> GuidedTrackerPosition.AFTER_PLAN
            else -> GuidedTrackerPosition.ON_PLAN
        }
        val currentDayNumber = when (position) {
            GuidedTrackerPosition.ON_PLAN -> {
                document.days.firstOrNull { parseDate(it.date) == today }?.day
                    ?: planStart?.let { start ->
                        val elapsed = ChronoUnit.DAYS.between(start, today).toInt() + 1
                        if (totalDays > 0) elapsed.coerceIn(1, totalDays) else elapsed
                    }
            }
            else -> null
        }

        val progressByDay = progress.associateBy { it.dayNumber }
        val resultByNumber = mockResults.associateBy { it.mockNumber }
        val topicsById = topics.associateBy { it.id }
        val topicByIdKey = topics.mapNotNull { topic -> topic.importedKey?.let { it to topic } }.toMap()
        val appendixByKey = document.topics.associateBy { "gp:topic:${slug(it.id)}" }
        val classificationCache = HashMap<Long, GuidedMcqPart?>()
        fun classify(topic: GuidedTrackerTopic?): GuidedMcqPart? {
            if (topic == null) return null
            return classificationCache.getOrPut(topic.id) { classifyTopic(document, topic, appendixByKey) }
        }

        // Sessions grouped by topic and date for topic totals and per-day attempts.
        val sessionTotals = HashMap<Long, MutableAttemptTotals>()
        val sessionByDate = HashMap<LocalDate, MutableList<Pair<GuidedTrackerTopic, GuidedTrackerSession>>>()
        sessions.forEach { session ->
            val topic = topicsById[session.topicId] ?: return@forEach
            val part = classify(topic) ?: return@forEach
            val totals = sessionTotals.getOrPut(topic.id) { MutableAttemptTotals() }
            totals.add(session)
            val date = parseDate(session.date) ?: return@forEach
            sessionByDate.getOrPut(date) { mutableListOf() }.add(topic to session)
        }

        val mockByNumber = document.mocks.associateBy { it.number }
        val days = document.days.map { day ->
            val row = progressByDay[day.day]
            val date = parseDate(day.date)
            val plannedMock = day.mockNumber?.let(mockByNumber::get)
                ?: if (day.kind.trim().equals("mock", ignoreCase = true)) {
                    document.mocks.firstOrNull { it.day == day.day }
                } else {
                    null
                }
            val mockResult = plannedMock?.let { resultByNumber[it.number] }
                ?: day.mockNumber?.let(resultByNumber::get)
            val daySessions = date?.let(sessionByDate::get) ?: emptyList()
            var technicalAttempts = 0
            var partAAttempts = 0
            var technicalCorrect = 0
            var partACorrect = 0
            var technicalMinutes = 0
            var partAMinutes = 0
            daySessions.forEach { (topic, session) ->
                when (classify(topic)) {
                    GuidedMcqPart.PART_A -> {
                        partAAttempts += session.questionsAttempted
                        partACorrect += session.questionsCorrect
                        partAMinutes += session.actualMinutes
                    }
                    GuidedMcqPart.TECHNICAL -> {
                        technicalAttempts += session.questionsAttempted
                        technicalCorrect += session.questionsCorrect
                        technicalMinutes += session.actualMinutes
                    }
                    null -> Unit
                }
            }
            val checklistValues = GuidedTrackerCodec.decodeChecklist(row?.checklistJson)
            val checklist = document.checklist.mapIndexed { index, text ->
                GuidedChecklistItem(index, text, checklistValues.getOrNull(index) ?: false)
            }
            GuidedTrackerDay(
                dayNumber = day.day,
                date = date,
                day = day,
                phase = day.phase?.trim()?.takeIf { it.isNotEmpty() },
                kind = day.kind.trim().ifBlank { "study" },
                technicalTopic = day.technicalTopic.trim(),
                resolvedTechnicalTopic = resolveTechnicalTopic(document, day, topics, appendixByKey),
                technicalMcqTarget = day.mcqTarget?.technical,
                technicalDone = row?.technicalDone == true,
                technicalDoneOn = parseDate(row?.technicalDoneOn),
                partATopic = day.partATopic.trim(),
                resolvedPartATopic = resolvePartATopic(document, day, topics, appendixByKey),
                partAMcqTarget = day.mcqTarget?.partA,
                partADone = row?.partADone == true,
                partADoneOn = parseDate(row?.partADoneOn),
                checklist = checklist,
                plannedMock = plannedMock,
                mockResult = mockResult,
                technicalAttemptsToday = technicalAttempts,
                partAAttemptsToday = partAAttempts,
                technicalCorrectToday = technicalCorrect,
                partACorrectToday = partACorrect,
                technicalMinutesToday = technicalMinutes,
                partAMinutesToday = partAMinutes,
            )
        }

        val dayByNumber = days.associateBy { it.dayNumber }
        val completedProgressRows = days.mapNotNull { progressByDay[it.dayNumber] }
        val header = GuidedTrackerHeader(
            planStart = planStart,
            planEnd = planEnd,
            totalDays = totalDays,
            position = position,
            currentDayNumber = currentDayNumber,
            today = today,
            daysUntilStart = planStart?.let { if (today.isBefore(it)) ChronoUnit.DAYS.between(today, it) else null },
            examDate = parseDate(document.plan.examDate),
            daysUntilExam = parseDate(document.plan.examDate)?.let { ChronoUnit.DAYS.between(today, it) },
            completedDays = completedProgressRows.count { it.technicalDone && it.partADone },
            technicalDoneDays = completedProgressRows.count { it.technicalDone },
            partADoneDays = completedProgressRows.count { it.partADone },
            currentPhase = currentDayNumber?.let(dayByNumber::get)?.phase,
            currentKind = currentDayNumber?.let(dayByNumber::get)?.kind,
            currentPlannedMock = currentDayNumber?.let(dayByNumber::get)?.plannedMock,
        )

        val revision = evaluateRevision(document, today, days, revisionCompletions)
        val mcq = evaluateMcq(document, days, topics, appendixByKey, sessionTotals, classificationCache)
        val mocks = evaluateMocks(document, today, mockResults)

        return GuidedTrackerState(
            header = header,
            days = days,
            todayDay = currentDayNumber?.let(dayByNumber::get),
            revision = revision,
            mcq = mcq,
            mocks = mocks,
        )
    }

    fun classifyTopic(
        document: GuidedPlanDocument,
        topic: GuidedTrackerTopic,
        appendixByKey: Map<String, GuidedPlanTopic> = document.topics.associateBy {
            "gp:topic:${slug(it.id)}"
        },
    ): GuidedMcqPart? {
        val importedKey = topic.importedKey?.trim().orEmpty()
        val subjectKey = topic.subjectImportedKey?.trim().orEmpty()
        val appendixTopic = appendixByKey[importedKey]
            ?: topic.importedKey?.takeIf { it.startsWith("gp:topic:") }?.let { key ->
                document.topics.firstOrNull { "gp:topic:${slug(it.id)}" == key }
            }
        if (importedKey.startsWith("gp:parta:") ||
            subjectKey == "gp:subject:part-a-daily" ||
            (appendixTopic != null && appendixTopicIsPartA(document, appendixTopic))
        ) {
            return GuidedMcqPart.PART_A
        }
        val guided = importedKey.startsWith("gp:") ||
            subjectKey.startsWith("gp:") ||
            appendixTopic != null
        return if (guided) GuidedMcqPart.TECHNICAL else null
    }

    fun appendixTopicIsPartA(document: GuidedPlanDocument, topic: GuidedPlanTopic): Boolean {
        val raw = topic.part.trim()
        val token = normalizeToken(raw)
        if (token == "a" || token == "part a") return true
        val patternPart = document.pattern.parts.firstOrNull { part ->
            part.id.trim().equals(raw, ignoreCase = true) ||
                slug(part.id) == slug(raw) ||
                part.name.trim().equals(raw, ignoreCase = true)
        } ?: return false
        val name = normalizeToken(patternPart.name)
        return name.contains("general") || name == "part a" || name.startsWith("part a ") || name == "a"
    }

    fun slug(raw: String): String =
        raw.trim().lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifBlank { "x" }

    private fun evaluateRevision(
        document: GuidedPlanDocument,
        today: LocalDate,
        days: List<GuidedTrackerDay>,
        completions: List<GuidedTrackerRevisionCompletion>,
    ): GuidedRevisionSummary {
        val invalidOffsets = document.revisionCycle.count { it.dayOffset == null || it.dayOffset < 0 }
        val warnings = if (invalidOffsets > 0) {
            listOf("$invalidOffsets revision cycle item(s) with missing or negative day offset were ignored.")
        } else {
            emptyList()
        }
        val completionMap = completions.associateBy { it.sourceDayNumber to it.cycleIndex }
        val tasks = mutableListOf<GuidedRevisionTask>()
        days.forEach { day ->
            if (!day.technicalDone) return@forEach
            val completedDate = day.technicalDoneOn ?: return@forEach
            document.revisionCycle.forEachIndexed { cycleIndex, item ->
                val offset = item.dayOffset ?: return@forEachIndexed
                if (offset < 0) return@forEachIndexed
                val completion = completionMap[day.dayNumber to cycleIndex]
                val status = when (completion?.status?.trim()?.uppercase()) {
                    "DONE" -> GuidedRevisionStatus.DONE
                    "SKIPPED" -> GuidedRevisionStatus.SKIPPED
                    else -> GuidedRevisionStatus.PENDING
                }
                val due = completedDate.plusDays(offset.toLong())
                tasks += GuidedRevisionTask(
                    cycleIndex = cycleIndex,
                    offset = offset,
                    label = item.label.trim().ifBlank { "Revision +$offset day" },
                    action = item.action.trim(),
                    sourceDay = day.dayNumber,
                    sourceDate = day.date,
                    completionDate = completedDate,
                    dueDate = due,
                    topicText = day.technicalTopic.ifBlank { day.day.technicalTopic },
                    status = status,
                    completedOn = parseDate(completion?.completedOn),
                    overdue = status == GuidedRevisionStatus.PENDING && due.isBefore(today),
                )
            }
        }
        val overdue = tasks.filter { it.status == GuidedRevisionStatus.PENDING && it.dueDate.isBefore(today) }
            .sortedWith(compareBy({ it.dueDate }, { it.sourceDay }, { it.cycleIndex }))
        val dueToday = tasks.filter { it.status == GuidedRevisionStatus.PENDING && it.dueDate == today }
            .sortedWith(compareBy({ it.sourceDay }, { it.cycleIndex }))
        val upcoming = tasks.filter {
            it.status == GuidedRevisionStatus.PENDING &&
                it.dueDate.isAfter(today) && !it.dueDate.isAfter(today.plusDays(7))
        }.sortedWith(compareBy({ it.dueDate }, { it.sourceDay }, { it.cycleIndex }))
        val later = tasks.filter { it.status == GuidedRevisionStatus.PENDING && it.dueDate.isAfter(today.plusDays(7)) }
            .sortedWith(compareBy({ it.dueDate }, { it.sourceDay }, { it.cycleIndex }))
        val completed = tasks.filter { it.status != GuidedRevisionStatus.PENDING }
            .sortedWith(compareBy({ it.dueDate }, { it.sourceDay }, { it.cycleIndex }))
        val ordered = overdue + dueToday + upcoming + later + completed
        return GuidedRevisionSummary(
            tasks = ordered,
            groups = GuidedRevisionGroups(
                overdue = overdue,
                dueToday = dueToday,
                upcoming = upcoming,
                later = later,
                completed = completed,
            ),
            warnings = warnings,
        )
    }

    private fun evaluateMcq(
        document: GuidedPlanDocument,
        days: List<GuidedTrackerDay>,
        topics: List<GuidedTrackerTopic>,
        appendixByKey: Map<String, GuidedPlanTopic>,
        sessionTotals: Map<Long, MutableAttemptTotals>,
        classificationCache: HashMap<Long, GuidedMcqPart?>,
    ): GuidedMcqProgress {
        val topicsById = topics.associateBy { it.id }
        val topicsByKey = topics.mapNotNull { topic -> topic.importedKey?.let { it to topic } }.toMap()
        val appendixKeys = document.topics.map { "gp:topic:${slug(it.id)}" }.toSet()
        val rows = mutableListOf<GuidedTopicProgress>()

        document.topics.forEach { planTopic ->
            val key = "gp:topic:${slug(planTopic.id)}"
            val catalog = topicsByKey[key]
            val part = if (appendixTopicIsPartA(document, planTopic)) {
                GuidedMcqPart.PART_A
            } else {
                GuidedMcqPart.TECHNICAL
            }
            val totals = catalog?.let { sessionTotals[it.id] }
            rows += buildTopicProgress(
                topicId = catalog?.id,
                name = catalog?.name ?: planTopic.name.trim().ifBlank { planTopic.id },
                importedKey = catalog?.importedKey ?: key,
                part = part,
                target = planTopic.mcqTarget,
                totals = totals,
            )
        }

        val lazyTopics = topics.filter { topic ->
            val key = topic.importedKey?.trim().orEmpty()
            val part = classificationCache.getOrPut(topic.id) { classifyTopic(document, topic, appendixByKey) }
            part != null && key !in appendixKeys
        }.sortedWith(compareBy({ it.createdAt }, { it.id }))
        lazyTopics.forEach { topic ->
            val part = classificationCache.getOrPut(topic.id) { classifyTopic(document, topic, appendixByKey) }!!
            rows += buildTopicProgress(
                topicId = topic.id,
                name = topic.name,
                importedKey = topic.importedKey,
                part = part,
                target = null,
                totals = sessionTotals[topic.id],
            )
        }

        val technicalRows = rows.filter { it.part == GuidedMcqPart.TECHNICAL }
        val partARows = rows.filter { it.part == GuidedMcqPart.PART_A }
        val technicalAttempted = technicalRows.sumOf { it.attempted }
        val technicalCorrect = technicalRows.sumOf { it.correct }
        val technicalIncorrect = technicalRows.sumOf { it.incorrect }
        val technicalTargets = document.topics
            .filter { !appendixTopicIsPartA(document, it) }
            .mapNotNull { it.mcqTarget }
        val technicalTarget = technicalTargets.takeIf { it.isNotEmpty() }?.sum()
        val technicalAccuracy = accuracy(technicalCorrect, technicalIncorrect)
        val partAAttempted = partARows.sumOf { it.attempted }
        val partACorrect = partARows.sumOf { it.correct }
        val partAIncorrect = partARows.sumOf { it.incorrect }
        val partATargets = days.mapNotNull { it.day.mcqTarget?.partA }
        val partATarget = partATargets.takeIf { it.isNotEmpty() }?.sum()
        val partAAccuracy = accuracy(partACorrect, partAIncorrect)

        return GuidedMcqProgress(
            technicalAttempted = technicalAttempted,
            technicalCorrect = technicalCorrect,
            technicalIncorrect = technicalIncorrect,
            technicalTarget = technicalTarget,
            technicalAccuracy = technicalAccuracy,
            technicalAccuracyPercent = technicalAccuracy?.times(100.0),
            technicalTargetPercent = targetPercent(technicalAttempted, technicalTarget),
            partAAttempted = partAAttempted,
            partACorrect = partACorrect,
            partAIncorrect = partAIncorrect,
            partATarget = partATarget,
            partAAccuracy = partAAccuracy,
            partAAccuracyPercent = partAAccuracy?.times(100.0),
            partATargetPercent = targetPercent(partAAttempted, partATarget),
            topics = rows,
        )
    }

    private fun buildTopicProgress(
        topicId: Long?,
        name: String,
        importedKey: String?,
        part: GuidedMcqPart,
        target: Int?,
        totals: MutableAttemptTotals?,
    ): GuidedTopicProgress {
        val attempted = totals?.attempted ?: 0
        val correct = totals?.correct ?: 0
        val incorrect = totals?.incorrect ?: 0
        val acc = accuracy(correct, incorrect)
        return GuidedTopicProgress(
            topicId = topicId,
            topicName = name,
            importedKey = importedKey,
            part = part,
            target = target,
            attempted = attempted,
            correct = correct,
            incorrect = incorrect,
            accuracy = acc,
            accuracyPercent = acc?.times(100.0),
            targetPercent = targetPercent(attempted, target),
        )
    }

    private fun evaluateMocks(
        document: GuidedPlanDocument,
        today: LocalDate,
        mockResults: List<GuidedTrackerMockResult>,
    ): GuidedMockProgress {
        val resultByNumber = mockResults.associateBy { it.mockNumber }
        val pair = GuidedMockScoring.identifyParts(document.pattern.parts)
        val thresholds = buildList {
            pair?.let { (a, b) ->
                add(GuidedMockPartRole.PART_A to a)
                add(GuidedMockPartRole.PART_B to b)
            }
        }
        val plannedNumbers = document.mocks.map { it.number }.toSet()
        val items = mutableListOf<GuidedMockTrackerItem>()
        document.mocks
            .sortedWith(compareBy<GuidedPlanMock>({ it.number }, { it.day ?: Int.MAX_VALUE }))
            .forEach { mock ->
                val result = resultByNumber[mock.number]
                val date = parseDate(mock.date)
                    ?: mock.day?.let { day -> document.days.firstOrNull { it.day == day }?.let { parseDate(it.date) } }
                val status = when {
                    result != null -> GuidedMockStatus.RECORDED
                    date != null && date.isBefore(today) -> GuidedMockStatus.DUE
                    date == today -> GuidedMockStatus.TODAY
                    else -> GuidedMockStatus.UPCOMING
                }
                items += buildMockItem(
                    number = mock.number,
                    plannedDay = mock.day,
                    date = date,
                    purpose = mock.purpose,
                    status = status,
                    isExtra = false,
                    result = result,
                    thresholds = thresholds,
                )
            }
        mockResults
            .filter { it.mockNumber !in plannedNumbers }
            .sortedWith(compareBy({ it.mockNumber }, { it.takenOn }))
            .forEach { result ->
                val date = parseDate(result.takenOn)
                items += buildMockItem(
                    number = result.mockNumber,
                    plannedDay = null,
                    date = date,
                    purpose = "Recorded outside plan",
                    status = GuidedMockStatus.RECORDED,
                    isExtra = true,
                    result = result,
                    thresholds = thresholds,
                )
            }
        val recorded = items.mapNotNull { it.result }
        val partAValues = recorded.mapNotNull { it.partAMarks }
        val partBValues = recorded.mapNotNull { it.partBMarks }
        val totalValues = recorded.mapNotNull { it.totalMarks }
        return GuidedMockProgress(
            items = items,
            averagePartA = partAValues.takeIf { it.isNotEmpty() }?.average(),
            averagePartB = partBValues.takeIf { it.isNotEmpty() }?.average(),
            averageTotal = totalValues.takeIf { it.isNotEmpty() }?.average(),
            bestTotal = totalValues.maxOrNull(),
            recordedCount = recorded.size,
        )
    }

    private fun buildMockItem(
        number: Int,
        plannedDay: Int?,
        date: LocalDate?,
        purpose: String,
        status: GuidedMockStatus,
        isExtra: Boolean,
        result: GuidedTrackerMockResult?,
        thresholds: List<Pair<GuidedMockPartRole, GuidedPlanPart>>,
    ): GuidedMockTrackerItem {
        val view = result?.let { toResultView(it) }
        val assessments = thresholds.map { (role, part) ->
            val marks = if (role == GuidedMockPartRole.PART_A) view?.partAMarks else view?.partBMarks
            val qualifying = part.qualifyingMarks
                ?: if (part.qualifyingPercent != null && part.marks != null) {
                    part.qualifyingPercent / 100.0 * part.marks
                } else {
                    null
                }
            val qualifyingStatus = when {
                qualifying == null || marks == null -> GuidedThresholdStatus.UNKNOWN
                marks + EPSILON >= qualifying -> GuidedThresholdStatus.PASS
                else -> GuidedThresholdStatus.FAIL
            }
            val targetMin = part.targetMinMarks
            val targetStatus = when {
                targetMin == null || marks == null -> GuidedThresholdStatus.UNKNOWN
                marks + EPSILON >= targetMin -> GuidedThresholdStatus.PASS
                else -> GuidedThresholdStatus.FAIL
            }
            GuidedMockPartAssessment(
                role = role,
                name = part.name.trim().ifBlank {
                    if (role == GuidedMockPartRole.PART_A) "Part A" else "Part B"
                },
                partMarks = marks,
                maxMarks = part.marks,
                qualifyingMarks = qualifying,
                qualifyingStatus = qualifyingStatus,
                targetMinMarks = targetMin,
                targetMaxMarks = part.targetMaxMarks,
                targetStatus = targetStatus,
            )
        }
        val qualifyingOverall = overallThreshold(assessments, useTarget = false)
        val targetOverall = overallThreshold(assessments, useTarget = true)
        return GuidedMockTrackerItem(
            number = number,
            plannedDay = plannedDay,
            date = date,
            purpose = purpose.trim(),
            status = status,
            isExtra = isExtra,
            result = view,
            partAssessments = assessments,
            qualifyingStatus = qualifyingOverall,
            targetStatus = targetOverall,
        )
    }

    private fun overallThreshold(
        assessments: List<GuidedMockPartAssessment>,
        useTarget: Boolean,
    ): GuidedThresholdStatus {
        val relevant = assessments.filter {
            if (useTarget) it.targetMinMarks != null else it.qualifyingMarks != null
        }
        if (relevant.isEmpty()) return GuidedThresholdStatus.UNKNOWN
        if (relevant.any { it.partMarks == null }) return GuidedThresholdStatus.UNKNOWN
        val statuses = relevant.map {
            if (useTarget) it.targetStatus else it.qualifyingStatus
        }
        return if (statuses.all { it == GuidedThresholdStatus.PASS }) {
            GuidedThresholdStatus.PASS
        } else {
            GuidedThresholdStatus.FAIL
        }
    }

    private fun toResultView(result: GuidedTrackerMockResult): GuidedMockResultView {
        val scores = result.scores
        fun scoreFor(role: GuidedMockPartRole): GuidedTrackerMockScore? {
            scores.firstOrNull { score ->
                GuidedMockScoring.roleOf(GuidedPlanPart(id = score.partId, name = score.name)) == role
            }?.let { return it }
            return when (role) {
                GuidedMockPartRole.PART_A -> scores.getOrNull(0)
                GuidedMockPartRole.PART_B -> scores.getOrNull(1)
            }
        }
        val partA = result.partAMarks ?: scoreFor(GuidedMockPartRole.PART_A)?.marks
        val partB = result.partBMarks ?: scoreFor(GuidedMockPartRole.PART_B)?.marks
        val total = result.totalMarks
            ?: if (partA != null && partB != null) {
                GuidedMockScoring.round2(partA + partB)
            } else if (scores.isNotEmpty()) {
                GuidedMockScoring.round2(scores.sumOf { it.marks })
            } else {
                null
            }
        return GuidedMockResultView(
            mockNumber = result.mockNumber,
            scores = scores,
            partAMarks = partA,
            partBMarks = partB,
            totalMarks = total,
            takenOn = parseDate(result.takenOn),
            takenOnRaw = result.takenOn,
            notes = result.notes,
            hasCounts = scores.any { it.correct != null || it.incorrect != null },
            linkedMockId = result.linkedMockId,
        )
    }

    private fun resolveTechnicalTopic(
        document: GuidedPlanDocument,
        day: GuidedPlanDay,
        topics: List<GuidedTrackerTopic>,
        appendixByKey: Map<String, GuidedPlanTopic>,
    ): GuidedResolvedTopic? {
        day.technicalTopicIds.forEach { id ->
            val key = "gp:topic:${slug(id)}"
            topics.firstOrNull { it.importedKey == key }?.let { return it.toRef() }
        }
        val name = day.technicalTopic.trim()
        if (name.isNotEmpty()) {
            val match = topics.firstOrNull { topic ->
                topic.name.trim().equals(name, ignoreCase = true) &&
                    classifyTopic(document, topic, appendixByKey) == GuidedMcqPart.TECHNICAL
            } ?: topics.firstOrNull { it.name.trim().equals(name, ignoreCase = true) }
            if (match != null) return match.toRef()
        }
        return null
    }

    private fun resolvePartATopic(
        document: GuidedPlanDocument,
        day: GuidedPlanDay,
        topics: List<GuidedTrackerTopic>,
        appendixByKey: Map<String, GuidedPlanTopic>,
    ): GuidedResolvedTopic? {
        val name = day.partATopic.trim()
        if (name.isEmpty()) return null
        val match = topics.firstOrNull { topic ->
            topic.name.trim().equals(name, ignoreCase = true) &&
                classifyTopic(document, topic, appendixByKey) == GuidedMcqPart.PART_A
        } ?: topics.firstOrNull { it.name.trim().equals(name, ignoreCase = true) }
        return match?.toRef()
    }

    private fun GuidedTrackerTopic.toRef() = GuidedResolvedTopic(
        id = id,
        name = name,
        subjectId = subjectId,
        subjectName = subjectName.takeIf { it.isNotBlank() },
        importedKey = importedKey,
    )

    private fun accuracy(correct: Int, incorrect: Int): Double? {
        val scored = correct + incorrect
        return if (scored > 0) correct.toDouble() / scored.toDouble() else null
    }

    private fun targetPercent(attempted: Int, target: Int?): Double? {
        if (target == null || target <= 0) return null
        return (attempted.toDouble() / target.toDouble() * 100.0).coerceAtMost(100.0)
    }

    private fun parseDate(raw: String?): LocalDate? =
        runCatching { raw?.trim()?.takeIf { it.isNotEmpty() }?.let(LocalDate::parse) }.getOrNull()

    private fun normalizeToken(raw: String): String =
        raw.trim().lowercase()
            .replace('-', ' ')
            .replace('_', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()

    private class MutableAttemptTotals {
        var attempted: Int = 0
        var correct: Int = 0
        var incorrect: Int = 0

        fun add(session: GuidedTrackerSession) {
            attempted += session.questionsAttempted
            correct += session.questionsCorrect
            incorrect += session.questionsIncorrect
        }
    }

    private const val EPSILON = 0.000001
}
