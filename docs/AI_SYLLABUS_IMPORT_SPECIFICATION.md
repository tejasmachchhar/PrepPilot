# PrepPilot — AI Syllabus Import Specification

**Status:** Originally a Stage A design for schema v1. The implemented contract is
now **schema v2 with INITIAL / FULL_UPDATE / MATERIALS_ONLY modes**; the update in
section 0a supersedes any v1-only statement below.  
**Version target:** 1.0.0 app / schema v2 for the syllabus interchange format.  
**Audience:** Developers, reviewers and future implementation work.

---

## 0a. Implementation update — schema v2, incremental and materials-only (December 2026)

This section is the current contract. Where the rest of this document describes
schema v1 or a single full import, this section wins.

**Schema v2 document**

- `schemaVersion: 2`, `documentType: "preppilot-syllabus-import"`.
- `exam` keeps identity, sources and research metadata.
- `stages[].sections[].topics[].subtopics[]` keep the v1 shape and add optional
  question/marks ranges, weightage basis/confidence, learning objectives, source
  ids and notes.
- New top-level `resources[]`: `resourceId`, `title`, `resourceType` (aliases
  normalized, unknown → `OTHER`), `url`, `author`, optional stage/section/topic/
  subtopic parent, `contentDurationMinutes`, `pageCount`/`pageStart`/`pageEnd`,
  `totalUnits`, `estimatedStudyMinutes`, `sourceIds`, `provenance`, `confidence`,
  `notes`, `metadataJson` and `playlistItems[]`
  (`itemId`, `title`, `url`, `durationMinutes`, `topicId`).
- `warnings[]`, `discrepancies[]`, `unresolvedReferences[]` report uncertain data.
- v1 documents are still accepted and upgraded in memory; lenient mode repairs
  missing ids/enums and drops dangling references with warnings.

**Modes**

- `INITIAL` — first import into a project; creates the outline.
- `FULL_UPDATE` — merges into the existing outline. Nothing is deleted. Only
  `IMPORTED` records missing from the response can be deactivated, and only when
  the user explicitly enables `archiveMissing` and the response has stages.
- `MATERIALS_ONLY` — `stages: []` is expected. Materials are merged into the
  stored outline through known reference keys. The syllabus is never archived or
  restructured; AI-invented topics are ignored unless the user turns on
  "add these new topics". Plan regeneration defaults off.

**Matching, conflicts and review**

- Match by key + normalized name within the parent; a key with a different name is
  ambiguous, never auto-merged. Unique manual records can be adopted by name.
- `FieldMergePolicy` precedence: explicit review decision > blank incoming never
  wipes > user-edited field kept > `MANUAL` fills blanks only > `IMPORTED`
  accepts incoming.
- The review screen edits a copy of the parsed document; every edit is written
  back to the session (`documentJson`, debounced), and "Reset to imported"
  restores a record or a section. Deletions and reorders stay in the draft until
  commit.
- A deliberate rename in review is treated as an edit of the matched record, not
  a key collision (`ImportDraftDiff`).
- Nothing is deleted. Sessions, mastery, resource progress, error logs, plan
  blocks and history are never created, modified or reset by an import; new
  materials start at `currentUnit = 0`, `isCompleted = false`,
  `watchedMinutes = 0`, and no topic is marked complete/mastered.

**Offline and inputs**

- The app has no `INTERNET` permission. The user copies a prompt, runs it in any
  external assistant, and pastes the answer. The response is bounded (2 MB,
  5,000 topics, 20,000 materials) and parsed off the main thread.
- The form collects authority, post, exam year, stage, date, language,
  notification link/text, up to 50 study-material links/references, and up to
  20,000 characters of instructions.
- Uncovered form links are shown in review with a one-tap "Add as material"
  action (`provenance = user_provided`, type inferred from URL/label).

The remaining sections document the original v1 design and the reasoning behind
the workflow; read them with this update in mind.

---

## 1. Purpose

This specification defines a generic, offline-first workflow for importing an exam
syllabus into PrepPilot using an external AI assistant.

PrepPilot does not call an AI API. The user copies a generated prompt into an
external AI assistant, then pastes the structured response back into PrepPilot.
PrepPilot parses, validates, reviews and imports that response without requiring
network access.

The design must work for many examination types: single-stage exams,
multi-stage examinations, recruitment exams with post-specific syllabi, exams
with official marks distribution, exams where only topic names are published,
exams where weightage is estimated from previous-year questions, exams with
optional sections/topics and technical examinations with nested subjects.

---

## 2. Current implementation audit

### 2.1 Reusable components

| Requirement | Existing implementation | Reusable? | Evidence |
| --- | --- | --- | --- |
| Project and exam stages | `ProjectEntity`, `ExamPhaseEntity`, phase CRUD | Yes | `Entities.kt`, `PrepRepository.addPhase/updatePhase/deletePhase` |
| Subjects | `SubjectEntity`, subject CRUD, archive | Yes | `Entities.kt`, `PrepRepository.addSubject/updateSubject/deleteSubject` |
| Topics | `TopicEntity`, bulk text entry, soft delete | Yes | `Entities.kt`, `PrepRepository.bulkAddTopics`, `deleteTopic` |
| Subtopics | `SubtopicEntity`, insert/list | Yes | `Entities.kt`, `SyllabusDao` |
| Resources | `StudyResourceEntity`, PDF attach | Yes | `TopicScreen`, `PrepRepository.addResource` |
| Availability/capacity | `AvailabilityProfileEntity`, `CapacityEngine` | Yes | `CapacityEngine.kt`, `AvailabilityScreen` |
| Planning | `PlanningEngine`, feasibility, allocations, blocks | Yes | `PlanningEngine.kt`, `PlannerScreen` |
| Mastery | Templates/steps/progress, default template | Yes | `ProgressEngine.masteryFor`, `WizardScreen` |
| Progress/status | `ProgressEngine`, status precedence | Yes | `ProgressEngine.kt`, 6 unit tests |
| Mocks/errors | Mock tests, sections, error log | Yes | `MockEngine.kt`, `InsightsScreen` |
| Backup/restore | Versioned JSON v1, CSV exports | Yes | `BackupManager.kt` |
| Integrity audit | `IntegrityChecker` | Yes, extend | `Integrity.kt` |
| Onboarding | 7-step wizard with save/resume | Yes, extend | `WizardScreen.kt`, `WizardViewModel.kt` |
| Navigation | Bottom tabs + detail routes | Yes, extend | `PrepPilotRoot.kt` |

### 2.2 Missing or partial functionality

| Requirement | Status | Evidence |
| --- | --- | --- |
| Structured syllabus import | Missing | No JSON parser, import screen or syllabus interchange model exists. |
| AI research prompt generation | Missing | No prompt builder or copy-to-clipboard workflow exists. |
| Source reliability tracking | Missing | No source entity or source reference fields exist. |
| Weightage / question-count / marks metadata | Missing | `TopicEntity` has `estimatedHours`, priority and dates, but no official question count, marks, weightage or confidence. |
| Topic difficulty / mandatory / optional flags | Missing | `TopicEntity` has no difficulty, mandatory or included flags. |
| Prerequisite relationships | Missing | `TopicEntity.prerequisiteTopicId` exists, but import/mapping and cycle validation do not. |
| Learning objectives | Missing | No learning-objective entity or field. |
| Imported ID mapping | Missing | No imported key or mapping table; internal IDs are auto-generated. |
| Import review/edit screen | Missing | No screen for reviewing parsed syllabus before commit. |
| Defensive import validation | Missing | No syllabus validator exists. |
| Workload estimation from imported syllabus | Partial | `bulkAddTopics` accepts only name, hours and priority; no estimator. |
| Re-import / update without data loss | Missing | No merge or mapping strategy exists. |

### 2.3 Architectural conclusion

The existing architecture is suitable. The feature should be implemented as an
extension of the existing onboarding, syllabus, planning and integrity layers,
not as a second planning system.

Recommended approach:

- Add a versioned syllabus interchange model and parser.
- Add an import-review screen and ViewModel.
- Persist imported syllabus through the existing repository and DAOs.
- Add optional metadata columns or companion tables only where the existing
  models cannot represent the imported data.
- Reuse `PlanningEngine`, `CapacityEngine`, `ProgressEngine` and `IntegrityChecker`.
- Add a workload estimator as a pure, testable domain object.

No complete rewrite is justified. The existing engines already enforce the required
capacity, planning, progress and integrity rules.

---

## 3. Interchange format design goals

The format must be:

- Versioned.
- Machine-readable JSON.
- Parseable by `org.json` without new dependencies.
- Defensive against missing, null, malformed or extra fields.
- Able to represent unknown values without converting them to zero.
- Able to represent multiple exam stages, sections, topics, subtopics and
  learning objectives.
- Able to distinguish official, derived, historical, estimated and unknown data.
- Able to carry source references and reliability.
- Able to carry warnings and discrepancies.
- Extensible without breaking older parsers.

Unknown numerical values must be `null`, never `0`.

Unknown lists must be empty arrays, never omitted silently.

---

## 4. Syllabus interchange schema v1

### 4.1 Top-level document

```json
{
  "schemaVersion": 1,
  "documentType": "preppilot-syllabus-import",
  "generatedAt": "2026-11-19T12:00:00Z",
  "exam": { ... },
  "stages": [ ... ],
  "warnings": [ ... ],
  "discrepancies": [ ... ]
}
```

Required top-level fields:

- `schemaVersion`: integer.
- `documentType`: string, must equal `preppilot-syllabus-import`.
- `exam`: object.
- `stages`: array.

Optional top-level fields:

- `generatedAt`: ISO-8601 string.
- `warnings`: array of strings.
- `discrepancies`: array of strings.

### 4.2 Exam object

Required:

- `examId`: string, unique within the document.
- `examName`: string.
- `conductingBody`: string or null.
- `examYear`: string or null.
- `targetPost`: string or null.
- `language`: string or null.
- `officialSourceAvailable`: boolean.
- `researchMethodology`: string or null.
- `sources`: array of source objects.
- `confidence`: `high`, `medium`, `low` or null.

Optional:

- `examDate`: ISO date string or null.
- `notes`: string or null.

### 4.3 Source object

Required:

- `sourceId`: string, unique within the document.
- `title`: string.
- `sourceType`: one of `official_notification`, `official_syllabus`,
  `official_website`, `previous_year_paper`, `official_answer_key`,
  `government_publication`, `reputable_educational_source`,
  `coaching_analysis`, `other`.

Optional:

- `publisher`: string or null.
- `url`: string or null.
- `publicationDate`: ISO date string or null.
- `relevantSection`: string or null.
- `reliability`: `official`, `high`, `medium`, `low` or null.

Source reliability is separate from AI confidence.

### 4.4 Stage object

Required:

- `stageId`: string, unique within the document.
- `stageName`: string.

Optional:

- `examDate`: ISO date string or null.
- `preparationDeadline`: ISO date string or null.
- `totalQuestions`: integer or null.
- `durationMinutes`: integer or null.
- `maxMarks`: number or null.
- `marksPerCorrect`: number or null.
- `negativeMarking`: number or null.
- `sections`: array of section objects.

A stage may have no sections. A stage may represent a prelims, mains, technical,
interview or other examination phase.

### 4.5 Section object

Required:

- `sectionId`: string, unique within the document.
- `sectionName`: string.

Optional:

- `priority`: integer 1-3 or null.
- `mandatory`: boolean or null.
- `included`: boolean or null.
- `questionCount`: count object or null.
- `marks`: marks object or null.
- `weightagePercent`: number or null.
- `weightageBasis`: one of `official`, `previous_year_analysis`,
  `repeated_pyq_analysis`, `reputable_secondary_source`, `ai_estimate`,
  `unknown` or null.
- `weightageConfidence`: `high`, `medium`, `low` or null.
- `topics`: array of topic objects.
- `notes`: string or null.

### 4.6 Topic object

Required:

- `topicId`: string, unique within the document.
- `topicName`: string.

Optional:

- `priority`: integer 1-3 or null.
- `difficulty`: `easy`, `medium`, `hard` or null.
- `mandatory`: boolean or null.
- `included`: boolean or null.
- `description`: string or null.
- `prerequisites`: array of topic IDs.
- `questionCount`: count object or null.
- `marks`: marks object or null.
- `weightagePercent`: number or null.
- `weightageBasis`: weightage basis or null.
- `weightageConfidence`: `high`, `medium`, `low` or null.
- `subtopics`: array of subtopic objects.
- `learningObjectives`: array of strings.
- `sourceIds`: array of source IDs.
- `notes`: string or null.

### 4.7 Subtopic object

Required:

- `subtopicId`: string, unique within the document.
- `subtopicName`: string.

Optional:

- `difficulty`: `easy`, `medium`, `hard` or null.
- `mandatory`: boolean or null.
- `included`: boolean or null.
- `description`: string or null.
- `questionCount`: count object or null.
- `marks`: marks object or null.
- `weightagePercent`: number or null.
- `weightageBasis`: weightage basis or null.
- `weightageConfidence`: `high`, `medium`, `low` or null.
- `sourceIds`: array of source IDs.
- `notes`: string or null.

### 4.8 Count object

All fields optional:

- `min`: integer or null.
- `max`: integer or null.
- `likely`: integer or null.
- `basis`: weightage basis or null.
- `confidence`: `high`, `medium`, `low` or null.

### 4.9 Marks object

All fields optional:

- `min`: number or null.
- `max`: number or null.
- `likely`: number or null.
- `basis`: weightage basis or null.
- `confidence`: `high`, `medium`, `low` or null.

### 4.10 Validation rules

The parser must validate:

1. `schemaVersion` is an integer and is supported.
2. `documentType` equals `preppilot-syllabus-import`.
3. `exam.examId`, `exam.examName` are non-blank strings.
4. All IDs are non-blank and unique within their scope.
5. Stage IDs are unique within the document.
6. Section IDs are unique within the document.
7. Topic IDs are unique within the document.
8. Subtopic IDs are unique within the document.
9. Source IDs are unique within the document.
10. Prerequisite IDs refer to topics in the same document.
11. Source IDs in `sourceIds` refer to declared sources.
12. Numeric ranges satisfy `min <= likely <= max` when all are present.
13. Percentages are between 0 and 100 when present.
14. Question counts and marks are non-negative when present.
15. `mandatory` and `included` are booleans when present.
16. Null values remain null and are not converted to zero.
17. Empty arrays are accepted.
18. Extra fields are ignored but reported as informational warnings.
19. Missing optional fields are accepted.
20. Missing required fields produce clear, actionable errors.

Critical validation failures must prevent import until corrected.

Non-critical warnings may be accepted by the user.

### 4.11 Data preservation and re-import

On import:

- PrepPilot generates and stores its own internal IDs.
- Imported IDs are stored as imported keys for mapping and deduplication.
- Existing study sessions, mastery progress, resource progress and schedule
  history must not be deleted.
- If an imported topic matches an existing topic by imported key or by a stable
  name/subject match, the existing topic should be updated rather than duplicated.
- If matching is uncertain, the user must resolve duplicates in the review screen.
- Re-import must not silently overwrite existing syllabus records.
- If an existing topic is removed from the imported syllabus, it should be
  archived or marked excluded by default, not deleted, so history remains
  available.

---

## 5. Prompt generator requirements

PrepPilot must generate an exam-specific prompt from the user's answers.

The prompt must include:

- Exam identity and target post.
- Exam stage.
- Exam date, if known.
- Conducting body.
- Source material availability.
- Language preference.
- Research instructions prioritising official sources.
- A requirement to distinguish official, derived, historical, estimated and
  unknown information.
- A requirement to report discrepancies.
- A requirement to use `null` for unknown numerical values.
- The full schema definition or sufficient schema instructions.
- A request for one JSON document in a fenced code block.
- A request for no comments inside JSON.
- A request for no markdown inside JSON.

The prompt must not depend on a specific AI provider.

The prompt must be copyable in one action.

---

## 6. Evaluation against exam types

The schema has been evaluated against the following cases:

| Case | Schema support |
| --- | --- |
| Single-stage exam | Stage with sections and topics; no multi-stage requirement. |
| Multi-stage examination | Multiple stage objects with independent sections and patterns. |
| Recruitment exam with post-specific syllabus | `targetPost`, stage and section hierarchy; post-specific notes. |
| Exam with official marks distribution | Count and marks objects with `basis = official`. |
| Exam with only topic names officially published | Topics with null counts, marks and weightage; no fabricated values. |
| Exam with PYQ-estimated weightage | `basis = previous_year_analysis` or `repeated_pyq_analysis`. |
| Exam with optional sections/topics | `included` and `mandatory` flags. |
| Technical exam with nested technical subjects | Sections can represent subjects; topics and subtopics can be deeply nested. |

No schema field is mandatory solely because one examination type uses it.

---

## 7. Known open questions

These cannot be resolved without the original workbook or further product
decisions:

1. Whether PrepPilot should store imported source metadata in the existing
   database or in a companion import table.
2. Whether topic difficulty should affect workload estimation automatically or
   only as a user-visible hint.
3. Whether prerequisite relationships should block planning or only inform it.
4. Whether section-level question counts should be validated against topic-level
   counts automatically.
5. Whether re-import should update existing topics in place or create a new
   syllabus version.

These are marked as design decisions to be made during Stage B implementation.
