package com.preppilot.app.domain.aiplan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidedPlanReplyParserTest {

    private fun jsonDocument(
        days: Int = 2,
        startDate: String = "2026-01-01",
        examName: String = "Technical Assistant",
    ): String = """
        {
          "schemaVersion": 1,
          "plan": {"startDate": "$startDate", "totalDays": $days},
          "exam": {"name": "$examName"},
          "days": [
            ${(1..days).joinToString(",") { day ->
                """{"day": $day, "technicalTopic": "Technical $day", "partATopic": "General $day"}"""
            }}
          ]
        }
    """.trimIndent()

    @Test
    fun extractsLastPreppilotPlanBlockIgnoringCaseAndFences() {
        val reply = """
            Some prose.
            ```PREPPILOT_PLAN
            ${jsonDocument(days = 1, examName = "First")}
            ```
            More prose.
            ~~~preppilot_plan
            ${jsonDocument(days = 2, examName = "Second")}
            ~~~
        """.trimIndent()
        val parsed = GuidedPlanReplyParser.parse(reply)
        assertTrue(parsed.ok)
        assertEquals(GuidedPlanReplyFormat.APPENDIX, parsed.format)
        assertEquals("Second", parsed.document!!.exam.name)
        assertEquals(2, parsed.document!!.days.size)
    }

    @Test
    fun toleratesCrlfIndentAndUnclosedFence() {
        val reply = "Intro\r\n   ```preppilot_plan\r\n   ${jsonDocument(days = 1)}\r\n"
        val parsed = GuidedPlanReplyParser.parse(reply)
        assertTrue(parsed.ok)
        assertEquals(GuidedPlanReplyFormat.APPENDIX, parsed.format)
        assertEquals(1, parsed.document!!.days.size)
    }

    @Test
    fun extractsJsonFenceWhenAppendixMissing() {
        val reply = """
            Plan text.
            ```json
            ${jsonDocument(days = 1, examName = "Json fence")}
            ```
        """.trimIndent()
        val parsed = GuidedPlanReplyParser.parse(reply)
        assertTrue(parsed.ok)
        assertEquals(GuidedPlanReplyFormat.JSON_FENCE, parsed.format)
        assertEquals("Json fence", parsed.document!!.exam.name)
    }

    @Test
    fun ignoresJsonFenceWithoutRequiredKeys() {
        val reply = """
            ```json
            {"foo": "bar"}
            ```
            No plan here.
        """.trimIndent()
        val parsed = GuidedPlanReplyParser.parse(reply)
        assertNull(parsed.document)
        assertTrue(parsed.errors.isNotEmpty())
    }

    @Test
    fun malformedAppendixFallsBackWithWarning() {
        val reply = """
            ```preppilot_plan
            { not valid json !!! }
            ```
            | Day | Date | Technical topic | Part A practice | MCQ target |
            | --- | --- | --- | --- | --- |
            | 1 | 2026-01-01 | Maths | English | 35 + 15 |
        """.trimIndent()
        val parsed = GuidedPlanReplyParser.parse(reply)
        assertTrue(parsed.ok)
        assertEquals(GuidedPlanReplyFormat.MARKDOWN_TABLE, parsed.format)
        assertTrue(parsed.warnings.any { it.contains("preppilot_plan") })
        assertEquals(1, parsed.document!!.days.size)
    }

    @Test
    fun markdownTableFallbackParsesSplitTablesAndTargets() {
        val reply = """
            | Day | Date | Technical Topic | Part A / General | MCQ Target |
            | --- | --- | --- | --- | --- |
            | 1 | 2026-01-01 | Percentage | English Grammar | 35 + 15 |
            | 2 | 2026-01-02 | Ratio | Current Affairs | 35 / 15 |

            | Day | Date | Syllabus topic | General | Target |
            | --- | --- | --- | --- | --- |
            | 3 | 2026-01-03 | **Algebra** | Static GK | 35 technical + 15 Part A |
        """.trimIndent()
        val parsed = GuidedPlanReplyParser.parse(reply)
        assertTrue(parsed.ok)
        assertEquals(GuidedPlanReplyFormat.MARKDOWN_TABLE, parsed.format)
        assertTrue(parsed.warnings.any { it.contains("Only the day-wise schedule") })
        val doc = parsed.document!!
        assertEquals(3, doc.days.size)
        assertEquals("2026-01-01", doc.days[0].date)
        assertEquals(GuidedPlanMcqTarget(35, 15), doc.days[0].mcqTarget)
        assertEquals(GuidedPlanMcqTarget(35, 15), doc.days[1].mcqTarget)
        assertEquals("Algebra", doc.days[2].technicalTopic)
        assertEquals(GuidedPlanMcqTarget(35, 15), doc.days[2].mcqTarget)
    }

    @Test
    fun markdownRequiresContiguousDaysStartingAtOne() {
        val reply = """
            | Day | Technical topic | Part A |
            | --- | --- | --- |
            | 1 | Maths | English |
            | 3 | Physics | GK |
        """.trimIndent()
        val parsed = GuidedPlanReplyParser.parse(reply)
        assertNull(parsed.document)
        assertTrue(parsed.errors.any { it.contains("consecutive days starting at 1") })
    }

    @Test
    fun markdownRejectsDuplicateDays() {
        val reply = """
            | Day | Technical topic | Part A |
            | --- | --- | --- |
            | 1 | Maths | English |
            | 1 | Physics | GK |
        """.trimIndent()
        val parsed = GuidedPlanReplyParser.parse(reply)
        assertNull(parsed.document)
        assertTrue(parsed.errors.any { it.contains("repeat day") })
    }

    @Test
    fun markdownWithoutRecognisedColumnsReturnsError() {
        val reply = """
            | Name | Value |
            | --- | --- |
            | A | B |
        """.trimIndent()
        val parsed = GuidedPlanReplyParser.parse(reply)
        assertNull(parsed.document)
        assertTrue(parsed.errors.isNotEmpty())
    }

    @Test
    fun blankAndGarbageNeverThrow() {
        assertNotNull(GuidedPlanReplyParser.parse(""))
        assertTrue(GuidedPlanReplyParser.parse("").errors.isNotEmpty())
        val garbage = GuidedPlanReplyParser.parse("random prose\n```\nunclosed\n{[]}")
        assertNull(garbage.document)
        assertTrue(garbage.errors.isNotEmpty())
    }

    @Test
    fun parsesMcqTargetVariants() {
        assertEquals(GuidedPlanMcqTarget(35, 15), GuidedPlanReplyParser.parseMcqTarget("35 + 15"))
        assertEquals(GuidedPlanMcqTarget(35, 15), GuidedPlanReplyParser.parseMcqTarget("35 / 15"))
        assertEquals(
            GuidedPlanMcqTarget(35, 15),
            GuidedPlanReplyParser.parseMcqTarget("35 technical + 15 Part A"),
        )
        assertEquals(GuidedPlanMcqTarget(40, null), GuidedPlanReplyParser.parseMcqTarget("40"))
        assertNull(GuidedPlanReplyParser.parseMcqTarget("none"))
    }
}
