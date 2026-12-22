package com.preppilot.app.domain.syllabusimport

/** Shared JSON fixtures for the import domain tests. */
object ImportFixtures {

    fun v1Json(): String = """
        {
          "schemaVersion": 1,
          "documentType": "preppilot-syllabus-import",
          "exam": {
            "examId": "exam-1",
            "examName": "Sample Exam",
            "conductingBody": "Sample Board",
            "officialSourceAvailable": true,
            "sources": [
              {"sourceId": "S1", "title": "Notification", "sourceType": "official_notification", "reliability": "official"}
            ]
          },
          "stages": [
            {
              "stageId": "stage-1",
              "stageName": "Prelims",
              "sections": [
                {
                  "sectionId": "subject-1",
                  "sectionName": "Quantitative Aptitude",
                  "topics": [
                    {"topicId": "topic-1", "topicName": "Percentage", "sourceIds": ["S1"]}
                  ]
                }
              ]
            }
          ]
        }
    """.trimIndent()

    fun v2Json(): String = """
        {
          "schemaVersion": 2,
          "documentType": "preppilot-syllabus-import",
          "generatedAt": "2026-11-19T10:00:00Z",
          "exam": {
            "examId": "exam-2",
            "examName": "Sample Exam",
            "conductingBody": "Sample Board",
            "examYear": "2026",
            "targetPost": "Officer",
            "language": "English",
            "notificationUrl": "https://example.com/notification.pdf",
            "officialSourceAvailable": true,
            "confidence": "high",
            "sources": [
              {"sourceId": "S1", "title": "Notification", "sourceType": "official_notification", "reliability": "official"}
            ]
          },
          "stages": [
            {
              "stageId": "stage-1",
              "stageName": "Prelims",
              "examDate": "2026-08-01",
              "totalQuestions": 100,
              "sections": [
                {
                  "sectionId": "subject-1",
                  "sectionName": "Quantitative Aptitude",
                  "priority": 1,
                  "weightagePercent": 30.0,
                  "topics": [
                    {
                      "topicId": "topic-1",
                      "topicName": "Percentage",
                      "priority": 1,
                      "difficulty": "easy",
                      "estimatedHours": 4.0,
                      "sourceIds": ["S1"],
                      "subtopics": [
                        {"subtopicId": "sub-1", "subtopicName": "Basic percentage", "sourceIds": ["S1"]}
                      ]
                    }
                  ]
                }
              ]
            }
          ],
          "resources": [
            {
              "resourceId": "res-video",
              "title": "Percentage lecture",
              "resourceType": "VIDEO",
              "url": "https://example.com/video",
              "topicId": "topic-1",
              "contentDurationMinutes": 62.5,
              "provenance": "official",
              "confidence": "high",
              "sourceIds": ["S1"]
            },
            {
              "resourceId": "res-pdf",
              "title": "Quant notes",
              "resourceType": "PDF Notes",
              "url": "https://example.com/notes.pdf",
              "topicId": "topic-1",
              "pageCount": 120,
              "pageStart": 10,
              "pageEnd": 40,
              "metadataJson": "{\"pageCount\":120}",
              "provenance": "inferred"
            },
            {
              "resourceId": "res-playlist",
              "title": "Percentage playlist",
              "resourceType": "youtube playlist",
              "topicId": "topic-1",
              "playlistItems": [
                {"itemId": "v1", "title": "Intro", "url": "https://example.com/1", "durationMinutes": 10.0, "topicId": "topic-1"},
                {"itemId": "v2", "title": "Practice", "url": "https://example.com/2", "durationMinutes": 20.5}
              ]
            }
          ],
          "warnings": ["Generated from official sources"],
          "discrepancies": ["Vacancy count differs"],
          "unresolvedReferences": []
        }
    """.trimIndent()

    fun parseV2(): SyllabusImportDocument {
        val result = SyllabusImportParser.parse(v2Json(), ParseMode.LENIENT)
        check(result is SyllabusImportResult.Success) {
            "fixture failed: " + (result as? SyllabusImportResult.Failure)?.errors?.joinToString()
        }
        return result.document
    }
}
