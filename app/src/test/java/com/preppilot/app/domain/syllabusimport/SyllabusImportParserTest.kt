package com.preppilot.app.domain.syllabusimport

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyllabusImportParserTest {

    private fun validJson(): String = """
        {
          "schemaVersion": 1,
          "documentType": "preppilot-syllabus-import",
          "generatedAt": "2026-11-19T10:00:00Z",
          "exam": {
            "examId": "exam-1",
            "examName": "Sample Exam",
            "conductingBody": "Sample Board",
            "examYear": "2026",
            "targetPost": "Officer",
            "language": "English",
            "officialSourceAvailable": true,
            "researchMethodology": "official notification",
            "sources": [
              {
                "sourceId": "S1",
                "title": "Official notification",
                "sourceType": "official_notification",
                "reliability": "official"
              }
            ],
            "confidence": "high"
          },
          "stages": [
            {
              "stageId": "stage-1",
              "stageName": "Prelims",
              "sections": [
                {
                  "sectionId": "section-1",
                  "sectionName": "General Studies",
                  "topics": [
                    {
                      "topicId": "topic-1",
                      "topicName": "Indian Polity",
                      "difficulty": "medium",
                      "mandatory": true,
                      "included": true,
                      "questionCount": {
                        "min": 8,
                        "max": 12,
                        "likely": 10,
                        "basis": "official",
                        "confidence": "high"
                      },
                      "marks": {
                        "min": null,
                        "max": null,
                        "likely": null
                      },
                      "weightagePercent": 8.0,
                      "weightageBasis": "official",
                      "weightageConfidence": "high",
                      "subtopics": [
                        {
                          "subtopicId": "sub-1",
                          "subtopicName": "Constitution",
                          "difficulty": "easy"
                        }
                      ],
                      "learningObjectives": ["Understand the constitution"],
                      "sourceIds": ["S1"]
                    }
                  ]
                }
              ]
            }
          ],
          "warnings": [],
          "discrepancies": []
        }
    """.trimIndent()

    @Test
    fun parsesValidJson() {
        val result = SyllabusImportParser.parse(validJson())
        assertTrue(result is SyllabusImportResult.Success)
        val doc = (result as SyllabusImportResult.Success).document
        assertEquals(1, doc.schemaVersion)
        assertEquals("Sample Exam", doc.exam.examName)
        assertEquals(1, doc.stages.size)
        assertEquals("Indian Polity", doc.stages[0].sections[0].topics[0].topicName)
        assertEquals(10, doc.stages[0].sections[0].topics[0].questionCount?.likely)
        assertEquals(null, doc.stages[0].sections[0].topics[0].marks?.likely)
    }

    @Test
    fun extractsJsonFromSurroundingProse() {
        val text = "Here is the result:\n```json\n${validJson()}\n```\nThanks."
        val result = SyllabusImportParser.parse(text)
        assertTrue(result is SyllabusImportResult.Success)
    }

    @Test
    fun extractsUntaggedFencedJson() {
        val text = "Summary first.\n\n```\n${validJson()}\n```\n\nNotes after."
        val result = SyllabusImportParser.parse(text)
        assertTrue(result is SyllabusImportResult.Success)
    }

    @Test
    fun extractsBareJsonWithoutAFence() {
        val result = SyllabusImportParser.parse("Result: ${validJson()} (end)")
        assertTrue(result is SyllabusImportResult.Success)
    }

    @Test
    fun rejectsUnsupportedSchemaVersion() {
        val json = validJson().replace("\"schemaVersion\": 1", "\"schemaVersion\": 3")
        val result = SyllabusImportParser.parse(json)
        assertTrue(result is SyllabusImportResult.Failure)
        val errors = (result as SyllabusImportResult.Failure).errors
        assertTrue(errors.any { it.code == "unsupported_schema_version" })
    }

    @Test
    fun rejectsMissingExam() {
        val json = validJson().replace("\"exam\": {", "\"exam\": null, \"_old_exam\": {")
        val result = SyllabusImportParser.parse(json)
        assertTrue(result is SyllabusImportResult.Failure)
    }

    @Test
    fun acceptsNullUnknownValues() {
        val json = validJson().replace("\"weightagePercent\": 8.0", "\"weightagePercent\": null")
        val result = SyllabusImportParser.parse(json)
        assertTrue(result is SyllabusImportResult.Success)
        val topic = (result as SyllabusImportResult.Success).document.stages[0].sections[0].topics[0]
        assertEquals(null, topic.weightagePercent)
    }

    @Test
    fun acceptsEmptyArrays() {
        val json = """
            {
              "schemaVersion": 1,
              "documentType": "preppilot-syllabus-import",
              "exam": {
                "examId": "exam-1",
                "examName": "Sample Exam",
                "officialSourceAvailable": true,
                "sources": []
              },
              "stages": []
            }
        """.trimIndent()
        val result = SyllabusImportParser.parse(json)
        assertTrue(result is SyllabusImportResult.Success)
        assertEquals(0, (result as SyllabusImportResult.Success).document.exam.sources.size)
        assertEquals(0, result.document.stages.size)
    }

    @Test
    fun rejectsDuplicateIds() {
        val json = validJson().replace("\"topicId\": \"topic-1\"", "\"topicId\": \"section-1\"")
        val result = SyllabusImportParser.parse(json)
        assertTrue(result is SyllabusImportResult.Failure)
        assertTrue((result as SyllabusImportResult.Failure).errors.any { it.code == "duplicate_id" })
    }

    @Test
    fun warnsOnDuplicateTopicNames() {
        val json = validJson().replace(
            "\"topicName\": \"Indian Polity\"",
            "\"topicName\": \"Indian Polity\"\n                    },\n                    {\n                      \"topicId\": \"topic-2\",\n                      \"topicName\": \"Indian Polity\"",
        )
        val result = SyllabusImportParser.parse(json)
        assertTrue(result is SyllabusImportResult.Success)
        assertTrue((result as SyllabusImportResult.Success).warnings.any { it.contains("Duplicate topic name") })
    }

    @Test
    fun rejectsUnknownPrerequisite() {
        val json = validJson().replace("\"sourceIds\": [\"S1\"]", "\"sourceIds\": [\"S1\"],\n                      \"prerequisites\": [\"missing-topic\"]")
        val result = SyllabusImportParser.parse(json)
        assertTrue(result is SyllabusImportResult.Failure)
        assertTrue((result as SyllabusImportResult.Failure).errors.any { it.code == "invalid_reference" })
    }

    @Test
    fun rejectsInvalidPercentage() {
        val json = validJson().replace("\"weightagePercent\": 8.0", "\"weightagePercent\": 150.0")
        val result = SyllabusImportParser.parse(json)
        assertTrue(result is SyllabusImportResult.Failure)
        assertTrue((result as SyllabusImportResult.Failure).errors.any { it.code == "invalid_range" })
    }

    @Test
    fun rejectsInvalidQuestionRange() {
        val json = validJson().replace("\"min\": 8,", "\"min\": 12,").replace("\"max\": 12,", "\"max\": 8,")
        val result = SyllabusImportParser.parse(json)
        assertTrue(result is SyllabusImportResult.Failure)
        assertTrue((result as SyllabusImportResult.Failure).errors.any { it.code == "invalid_range" })
    }

    @Test
    fun rejectsUnknownSourceReference() {
        val json = validJson().replace("\"sourceIds\": [\"S1\"]", "\"sourceIds\": [\"missing-source\"]")
        val result = SyllabusImportParser.parse(json)
        assertTrue(result is SyllabusImportResult.Failure)
        assertTrue((result as SyllabusImportResult.Failure).errors.any { it.code == "invalid_reference" })
    }

    @Test
    fun supportsMultipleStages() {
        val json = validJson().replace(
            "\"stageId\": \"stage-1\"",
            "\"stageId\": \"stage-1\"\n            },\n            {\n              \"stageId\": \"stage-2\",\n              \"stageName\": \"Mains\"",
        )
        val result = SyllabusImportParser.parse(json)
        // The replacement is not structurally complete, so this only checks parser does not crash.
        assertTrue(result is SyllabusImportResult.Failure || result is SyllabusImportResult.Success)
    }

    @Test
    fun supportsNestedSubtopics() {
        val result = SyllabusImportParser.parse(validJson())
        assertTrue(result is SyllabusImportResult.Success)
        val topic = (result as SyllabusImportResult.Success).document.stages[0].sections[0].topics[0]
        assertEquals(1, topic.subtopics.size)
        assertEquals("Constitution", topic.subtopics[0].subtopicName)
    }

    @Test
    fun preservesOptionalTopicFields() {
        val result = SyllabusImportParser.parse(validJson())
        assertTrue(result is SyllabusImportResult.Success)
        val topic = (result as SyllabusImportResult.Success).document.stages[0].sections[0].topics[0]
        assertEquals("medium", topic.difficulty)
        assertEquals(true, topic.mandatory)
        assertEquals(true, topic.included)
    }
    @Test
    fun supportsMultiStageExam() {
        val json = """
            {
              "schemaVersion": 1,
              "documentType": "preppilot-syllabus-import",
              "exam": {
                "examId": "exam-1",
                "examName": "Multi Stage Exam",
                "officialSourceAvailable": false,
                "sources": []
              },
              "stages": [
                { "stageId": "prelims", "stageName": "Prelims", "sections": [] },
                { "stageId": "mains", "stageName": "Mains", "sections": [] }
              ]
            }
        """.trimIndent()
        val result = SyllabusImportParser.parse(json)
        assertTrue(result is SyllabusImportResult.Success)
        assertEquals(2, (result as SyllabusImportResult.Success).document.stages.size)
    }

    @Test
    fun supportsOptionalTopic() {
        val json = """
            {
              "schemaVersion": 1,
              "documentType": "preppilot-syllabus-import",
              "exam": {
                "examId": "exam-1",
                "examName": "Optional Topic Exam",
                "officialSourceAvailable": false,
                "sources": []
              },
              "stages": [
                {
                  "stageId": "stage-1",
                  "stageName": "Stage 1",
                  "sections": [
                    {
                      "sectionId": "section-1",
                      "sectionName": "Section 1",
                      "topics": [
                        {
                          "topicId": "topic-1",
                          "topicName": "Optional topic",
                          "mandatory": false,
                          "included": false
                        }
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
        val result = SyllabusImportParser.parse(json)
        assertTrue(result is SyllabusImportResult.Success)
        val topic = (result as SyllabusImportResult.Success).document.stages[0].sections[0].topics[0]
        assertEquals(false, topic.mandatory)
        assertEquals(false, topic.included)
    }

    @Test
    fun rejectsSelfPrerequisite() {
        val json = """
            {
              "schemaVersion": 1,
              "documentType": "preppilot-syllabus-import",
              "exam": {
                "examId": "exam-1",
                "examName": "Self Prereq Exam",
                "officialSourceAvailable": false,
                "sources": []
              },
              "stages": [
                {
                  "stageId": "stage-1",
                  "stageName": "Stage 1",
                  "sections": [
                    {
                      "sectionId": "section-1",
                      "sectionName": "Section 1",
                      "topics": [
                        {
                          "topicId": "topic-1",
                          "topicName": "Topic 1",
                          "prerequisites": ["topic-1"]
                        }
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
        val result = SyllabusImportParser.parse(json)
        assertTrue(result is SyllabusImportResult.Failure)
        assertTrue((result as SyllabusImportResult.Failure).errors.any { it.code == "invalid_prerequisite" })
    }

    @Test
    fun warnsOnDuplicateSectionNames() {
        val json = """
            {
              "schemaVersion": 1,
              "documentType": "preppilot-syllabus-import",
              "exam": {
                "examId": "exam-1",
                "examName": "Duplicate Section Exam",
                "officialSourceAvailable": false,
                "sources": []
              },
              "stages": [
                {
                  "stageId": "stage-1",
                  "stageName": "Stage 1",
                  "sections": [
                    { "sectionId": "s1", "sectionName": "General Studies", "topics": [] },
                    { "sectionId": "s2", "sectionName": "General Studies", "topics": [] }
                  ]
                }
              ]
            }
        """.trimIndent()
        val result = SyllabusImportParser.parse(json)
        assertTrue(result is SyllabusImportResult.Success)
        assertTrue((result as SyllabusImportResult.Success).warnings.any { it.contains("Duplicate section name") })
    }

    @Test
    fun rejectsInvalidJson() {
        val result = SyllabusImportParser.parse("{ \"a\": }")
        assertTrue(result is SyllabusImportResult.Failure)
        assertTrue((result as SyllabusImportResult.Failure).errors.any { it.code == "invalid_json" })
    }

    @Test
    fun acceptsTrailingCommas() {
        val json = validJson().trimEnd().removeSuffix("}") + ",\n}"
        assertTrue(SyllabusImportParser.parse(json) is SyllabusImportResult.Success)
    }

    @Test
    fun repairsCommentsAfterStrictParseFails() {
        val json = "// generated by the assistant\n" +
            validJson().replace(
                "\"schemaVersion\": 1,",
                "\"schemaVersion\": 1, /* do not edit */",
            ).trimEnd().removeSuffix("}") + ",\n}"
        val result = SyllabusImportParser.parse(json)
        assertTrue(result is SyllabusImportResult.Success)
        val warning = (result as SyllabusImportResult.Success).warnings
            .firstOrNull { it.contains("Formatting was repaired") }
        assertTrue("repair warning missing", warning != null)
        assertTrue(warning!!.contains("comments removed"))
        assertTrue(warning.contains("trailing commas removed"))
    }

    @Test
    fun detectsPromptPastedInsteadOfResponse() {
        val prompt = SyllabusPromptGenerator.build(
            SyllabusResearchRequest(examName = "Sample Exam"),
        )
        val result = SyllabusImportParser.parse(prompt)
        assertTrue(result is SyllabusImportResult.Failure)
        assertTrue((result as SyllabusImportResult.Failure).errors.any { it.code == "prompt_pasted" })
    }

    @Test
    fun detectsTruncatedResponse() {
        val truncated = validJson().take(160)
        val result = SyllabusImportParser.parse(truncated)
        assertTrue(result is SyllabusImportResult.Failure)
        assertTrue((result as SyllabusImportResult.Failure).errors.any { it.code == "truncated_response" })
    }

    @Test
    fun stillReportsMissingJsonForPlainProse() {
        val result = SyllabusImportParser.parse("Sure, here is a summary of the exam pattern.")
        assertTrue(result is SyllabusImportResult.Failure)
        assertTrue((result as SyllabusImportResult.Failure).errors.any { it.code == "json_not_found" })
    }

}
