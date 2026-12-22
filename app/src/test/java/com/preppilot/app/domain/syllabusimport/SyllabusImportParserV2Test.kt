package com.preppilot.app.domain.syllabusimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyllabusImportParserV2Test {

    // ------------------------------------------------------------------ v2

    @Test
    fun parsesV2WithResourcesAndPlaylist() {
        val result = SyllabusImportParser.parse(ImportFixtures.v2Json())
        assertTrue(result is SyllabusImportResult.Success)
        val document = (result as SyllabusImportResult.Success).document
        assertEquals(2, document.schemaVersion)
        assertEquals(3, document.resources.size)
        assertEquals(1, document.stages.size)
        assertEquals("https://example.com/notification.pdf", document.exam.notificationUrl)

        val video = document.resources.first { it.resourceId == "res-video" }
        assertEquals("VIDEO", video.resourceType)
        assertEquals(62.5, video.contentDurationMinutes!!, 0.0)

        val pdf = document.resources.first { it.resourceId == "res-pdf" }
        assertEquals("PDF_NOTES", pdf.resourceType)
        assertEquals(120.0, pdf.totalUnits!!, 0.0)
        assertEquals(10, pdf.pageStart)
        assertEquals("{\"pageCount\":120}", pdf.metadataJson)

        val playlist = document.resources.first { it.resourceId == "res-playlist" }
        assertEquals("PLAYLIST", playlist.resourceType)
        assertEquals(2, playlist.playlistItems.size)
        assertEquals(30.5, playlist.totalUnits!!, 0.0)
        assertEquals("topic-1", playlist.playlistItems[0].topicId)
    }

    @Test
    fun acceptsMaterialsOnlyDocumentWithEmptyStages() {
        val json = """
            {
              "schemaVersion": 2,
              "documentType": "preppilot-syllabus-import",
              "exam": {"examId": "e", "examName": "Sample Exam", "officialSourceAvailable": true, "sources": []},
              "stages": [],
              "resources": [
                {"resourceId": "r1", "title": "Bonus video", "resourceType": "VIDEO", "stageId": null, "topicId": null}
              ]
            }
        """.trimIndent()
        val result = SyllabusImportParser.parse(json, ParseMode.LENIENT)
        assertTrue(result is SyllabusImportResult.Success)
        assertEquals(1, (result as SyllabusImportResult.Success).document.resources.size)
    }

    @Test
    fun rejectsV2DocumentWithoutAnyContent() {
        val json = """
            {
              "schemaVersion": 2,
              "documentType": "preppilot-syllabus-import",
              "exam": {"examId": "e", "examName": "Sample Exam", "officialSourceAvailable": true, "sources": []},
              "stages": [],
              "resources": []
            }
        """.trimIndent()
        val result = SyllabusImportParser.parse(json, ParseMode.LENIENT)
        assertTrue(result is SyllabusImportResult.Failure)
        assertTrue((result as SyllabusImportResult.Failure).errors.any { it.code == "no_content" })
    }

    // ------------------------------------------------------------------ lenient repairs

    @Test
    fun lenientGeneratesMissingIds() {
        val json = """
            {
              "schemaVersion": 2,
              "documentType": "preppilot-syllabus-import",
              "exam": {"examName": "Sample Exam", "officialSourceAvailable": true, "sources": []},
              "stages": [
                {
                  "stageName": "Prelims",
                  "sections": [
                    {"sectionName": "Maths", "topics": [{"topicName": "Percentage"}]}
                  ]
                }
              ]
            }
        """.trimIndent()

        val strict = SyllabusImportParser.parse(json, ParseMode.STRICT)
        assertTrue(strict is SyllabusImportResult.Failure)

        val lenient = SyllabusImportParser.parse(json, ParseMode.LENIENT)
        assertTrue(lenient is SyllabusImportResult.Success)
        val document = (lenient as SyllabusImportResult.Success).document
        val stage = document.stages.single()
        val section = stage.sections.single()
        val topic = section.topics.single()
        assertTrue(stage.stageId.startsWith("gen-"))
        assertTrue(section.sectionId.startsWith("gen-"))
        assertTrue(topic.topicId.startsWith("gen-"))
        assertTrue(topic.topicId.contains("percentage"))
        assertTrue(lenient.issues.any { it.code == "generated_id" })
    }

    @Test
    fun lenientRepairsDuplicateIds() {
        val json = ImportFixtures.v1Json()
            .replace("\"topicId\": \"topic-1\"", "\"topicId\": \"subject-1\"")
        val result = SyllabusImportParser.parse(json, ParseMode.LENIENT)
        assertTrue(result is SyllabusImportResult.Success)
        val document = (result as SyllabusImportResult.Success).document
        val topic = document.stages.single().sections.single().topics.single()
        assertTrue(topic.topicId != "subject-1")
        assertTrue(result.warnings.any { it.contains("Duplicate ID") })
    }

    @Test
    fun lenientMapsUnknownEnumsToNullWithWarning() {
        val json = ImportFixtures.v2Json()
            .replace("\"difficulty\": \"easy\"", "\"difficulty\": \"very hard\"")
            .replace("\"provenance\": \"official\"", "\"provenance\": \"guessed\"")
        val result = SyllabusImportParser.parse(json, ParseMode.LENIENT)
        assertTrue(result is SyllabusImportResult.Success)
        val document = (result as SyllabusImportResult.Success).document
        assertNull(document.stages.single().sections.single().topics.single().difficulty)
        assertNull(document.resources.first { it.resourceId == "res-video" }.provenance)
        assertTrue(result.warnings.any { it.contains("Unknown difficulty") })
        assertTrue(result.warnings.any { it.contains("Unknown provenance") })
    }

    @Test
    fun strictRejectsUnknownEnum() {
        val json = ImportFixtures.v2Json().replace("\"difficulty\": \"easy\"", "\"difficulty\": \"impossible\"")
        val result = SyllabusImportParser.parse(json, ParseMode.STRICT)
        assertTrue(result is SyllabusImportResult.Failure)
        assertTrue((result as SyllabusImportResult.Failure).errors.any { it.code == "invalid_enum" })
    }

    @Test
    fun lenientDropsDanglingSourceAndPrerequisiteReferences() {
        val json = ImportFixtures.v2Json()
            .replace("\"sourceIds\": [\"S1\"]", "\"sourceIds\": [\"S9\"]")
            .replace("\"estimatedHours\": 4.0,", "\"estimatedHours\": 4.0, \"prerequisites\": [\"topic-404\"],")
        val result = SyllabusImportParser.parse(json, ParseMode.LENIENT)
        assertTrue(result is SyllabusImportResult.Success)
        val document = (result as SyllabusImportResult.Success).document
        val topic = document.stages.single().sections.single().topics.single()
        assertTrue(topic.sourceIds.isEmpty())
        assertTrue(topic.prerequisites.isEmpty())
        assertTrue(document.unresolvedReferences.any { it.contains("S9") })
        assertTrue(document.unresolvedReferences.any { it.contains("topic-404") })
    }

    @Test
    fun lenientDropsUnknownResourceParentReference() {
        val json = ImportFixtures.v2Json().replace(
            Regex("\"https://example\\.com/video\",\\s*\"topicId\": \"topic-1\""),
            "\"https://example.com/video\", \"topicId\": \"topic-404\"",
        )
        val result = SyllabusImportParser.parse(json, ParseMode.LENIENT)
        assertTrue(result is SyllabusImportResult.Success)
        val document = (result as SyllabusImportResult.Success).document
        assertNull(document.resources.first { it.resourceId == "res-video" }.topicId)
        assertTrue(document.unresolvedReferences.any { it.contains("topic-404") })
    }

    @Test
    fun strictRejectsUnknownResourceParent() {
        val json = ImportFixtures.v2Json().replace(
            Regex("\"https://example\\.com/video\",\\s*\"topicId\": \"topic-1\""),
            "\"https://example.com/video\", \"topicId\": \"topic-404\"",
        )
        val result = SyllabusImportParser.parse(json, ParseMode.STRICT)
        assertTrue(result is SyllabusImportResult.Failure)
    }

    @Test
    fun lenientDefaultsMissingOfficialSourceFlag() {
        val json = ImportFixtures.v1Json().replace("\"officialSourceAvailable\": true,", "")
        val result = SyllabusImportParser.parse(json, ParseMode.LENIENT)
        assertTrue(result is SyllabusImportResult.Success)
        assertEquals(false, (result as SyllabusImportResult.Success).document.exam.officialSourceAvailable)
    }

    @Test
    fun strictRequiresOfficialSourceFlag() {
        val json = ImportFixtures.v1Json().replace("\"officialSourceAvailable\": true,", "")
        val result = SyllabusImportParser.parse(json, ParseMode.STRICT)
        assertTrue(result is SyllabusImportResult.Failure)
    }

    // ------------------------------------------------------------------ extraction hardening

    @Test
    fun balancedScannerIgnoresBracesInsideStringsAndTrailingProse() {
        val json = ImportFixtures.v1Json()
        val text = "Here you go:\n```json\n$json\n```\nThat } was not JSON { at all."
        val result = SyllabusImportParser.parse(text)
        assertTrue(result is SyllabusImportResult.Success)
    }

    @Test
    fun unbalancedFirstObjectDoesNotStopTheScan() {
        val json = ImportFixtures.v1Json()
        val text = "{not valid json}\n$json"
        val result = SyllabusImportParser.parse(text)
        assertTrue(result is SyllabusImportResult.Success)
    }

    @Test
    fun stripsBomZeroWidthAndNormalizesCrlf() {
        val text = "\uFEFF\u200B" + ImportFixtures.v1Json().replace("\n", "\r\n")
        val result = SyllabusImportParser.parse(text)
        assertTrue(result is SyllabusImportResult.Success)
    }

    @Test
    fun rejectsOversizedResponse() {
        val huge = "{" + " ".repeat(2_000_001) + "}"
        val result = SyllabusImportParser.parse(huge)
        assertTrue(result is SyllabusImportResult.Failure)
        assertEquals("response_too_large", (result as SyllabusImportResult.Failure).errors.first().code)
    }

    @Test
    fun rejectsTooManyTopics() {
        val topics = (1..5_001).joinToString(",") { index ->
            """{"topicId":"t$index","topicName":"Topic $index"}"""
        }
        val json = """
            {
              "schemaVersion": 2,
              "documentType": "preppilot-syllabus-import",
              "exam": {"examId": "e", "examName": "Sample Exam", "officialSourceAvailable": true, "sources": []},
              "stages": [
                {"stageId": "s", "stageName": "Stage", "sections": [{"sectionId": "c", "sectionName": "Section", "topics": [$topics]}]}
              ]
            }
        """.trimIndent()
        val result = SyllabusImportParser.parse(json, ParseMode.LENIENT)
        assertTrue(result is SyllabusImportResult.Failure)
        assertTrue((result as SyllabusImportResult.Failure).errors.any { it.code == "too_many_topics" })
    }

    @Test
    fun rejectsWrongDocumentType() {
        val json = ImportFixtures.v1Json().replace("preppilot-syllabus-import", "something-else")
        val result = SyllabusImportParser.parse(json, ParseMode.LENIENT)
        assertTrue(result is SyllabusImportResult.Failure)
        assertTrue((result as SyllabusImportResult.Failure).errors.any { it.code == "invalid_document_type" })
    }

    @Test
    fun reportsInvalidJsonMessage() {
        val result = SyllabusImportParser.parse("{ this is not json }")
        assertTrue(result is SyllabusImportResult.Failure)
        val error = (result as SyllabusImportResult.Failure).errors.first()
        assertEquals("invalid_json", error.code)
        assertNotNull(error.message)
    }

    @Test
    fun unknownFieldsAreReportedAsWarnings() {
        val json = ImportFixtures.v1Json().replace("\"examId\": \"exam-1\",", "\"examId\": \"exam-1\", \"mystery\": 42,")
        val result = SyllabusImportParser.parse(json)
        assertTrue(result is SyllabusImportResult.Success)
        assertTrue((result as SyllabusImportResult.Success).warnings.any { it.contains("mystery") })
    }
}
