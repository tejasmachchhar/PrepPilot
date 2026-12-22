package com.preppilot.app.domain.syllabusimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyllabusJsonRepairTest {

    @Test
    fun removesCommentsOutsideStrings() {
        val repaired = SyllabusJsonRepair.repair(
            """
            // assistant note
            { /* block */ "a": 1 }
            """.trimIndent(),
        )
        assertEquals("""{  "a": 1 }""", repaired?.text?.trim())
        assertTrue(!repaired!!.text.contains("assistant"))
        assertTrue(!repaired.text.contains("block"))
        assertTrue(repaired.changes.contains("comments removed"))
    }

    @Test
    fun keepsSlashesInsideStrings() {
        val input = """{"url":"https://example.com/a//b","note":"not /* a comment */"}"""
        assertNull(SyllabusJsonRepair.repair(input))
    }

    @Test
    fun keepsEscapedQuotesAndBracesInsideStrings() {
        val input = """{"text":"he said \"}\" // still text"}"""
        assertNull(SyllabusJsonRepair.repair(input))
    }

    @Test
    fun stripsTrailingCommasOnlyOutsideStrings() {
        val repaired = SyllabusJsonRepair.repair(
            """{"a":[1,2,],"b":"commas,,}"}""",
        )
        assertEquals("""{"a":[1,2],"b":"commas,,}"}""", repaired?.text)
        assertTrue(repaired!!.changes.contains("trailing commas removed"))
    }

    @Test
    fun doesNotInventAClosingBrace() {
        assertNull(SyllabusJsonRepair.repair("""{"a":1"""))
    }
}
