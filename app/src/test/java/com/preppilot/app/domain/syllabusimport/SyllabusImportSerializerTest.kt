package com.preppilot.app.domain.syllabusimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyllabusImportSerializerTest {

    @Test
    fun roundTripPreservesEveryDocumentField() {
        val original = ImportFixtures.parseV2()
        val json = SyllabusImportSerializer.toJson(original)
        val restored = SyllabusImportSerializer.fromJson(json)
        assertNotNull(restored)
        assertEquals(original, restored)
    }

    @Test
    fun roundTripPreservesNullsAndCustomMetadata() {
        val document = ImportFixtures.parseV2().copy(
            generatedAt = null,
            discrepancies = emptyList(),
            exam = ImportFixtures.parseV2().exam.copy(examYear = null, notes = "Research notes"),
        )
        val restored = SyllabusImportSerializer.fromJson(SyllabusImportSerializer.toJson(document))
        assertNotNull(restored)
        assertNull(restored!!.generatedAt)
        assertNull(restored.exam.examYear)
        assertEquals("Research notes", restored.exam.notes)
        val pdf = restored.resources.first { it.resourceId == "res-pdf" }
        assertEquals("{\"pageCount\":120}", pdf.metadataJson)
    }

    @Test
    fun serializerNeverEmitsMarkdownFences() {
        val json = SyllabusImportSerializer.toJson(ImportFixtures.parseV2(), pretty = true)
        assertFalse(json.contains("```"))
        assertTrue(json.trimStart().startsWith("{"))
    }

    @Test
    fun prettyOutputIsStillParseable() {
        val json = SyllabusImportSerializer.toJson(ImportFixtures.parseV2(), pretty = true)
        assertNotNull(SyllabusImportSerializer.fromJson(json))
        assertTrue(json.contains("\n"))
    }

    @Test
    fun fromJsonReturnsNullForGarbage() {
        assertNull(SyllabusImportSerializer.fromJson("definitely not json"))
    }

    @Test
    fun serializesV1DocumentWithSchemaVersionOne() {
        val result = SyllabusImportParser.parse(ImportFixtures.v1Json())
        val document = (result as SyllabusImportResult.Success).document
        val json = SyllabusImportSerializer.toJson(document)
        assertTrue(json.contains("\"schemaVersion\":1"))
        assertTrue(json.contains("\"resources\":[]"))
    }
}
