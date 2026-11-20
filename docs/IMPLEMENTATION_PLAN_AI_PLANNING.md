# PrepPilot — Implementation Plan for AI Syllabus Import and Automated Planning

**Status:** Stage A design and planning only. No implementation changes are included.  
**Scope:** Incremental extension of the existing PrepPilot application.

---

## 1. Stage A findings

### 1.1 Current architecture is suitable

The application already has the required separation:

- Pure domain engines in `domain/`.
- Repository as the single business API.
- Room entities and DAOs.
- Compose screens and ViewModels.
- Existing onboarding wizard.
- Existing planning, capacity and progress engines.

No complete rewrite is required.

### 1.2 Reusable components

- `ProjectEntity`, `ExamPhaseEntity`, `SubjectEntity`, `TopicEntity`,
  `SubtopicEntity`.
- `PrepRepository` CRUD and snapshot loading.
- `PlanningEngine`, `CapacityEngine`, `ProgressEngine`, `MockEngine`,
  `IntegrityChecker`.
- `WizardScreen` and `WizardViewModel`.
- `SyllabusScreen`, `TopicScreen`, `PlannerScreen`, `HomeScreen`.
- `BackupManager` for future import/export extension.

### 1.3 Missing components

- Syllabus interchange parser.
- Prompt generator.
- Import-review screen and ViewModel.
- Syllabus validator.
- Workload estimator.
- Imported key mapping.
- Source metadata model.
- Optional topic metadata fields.
- Re-import and duplicate resolution workflow.

---

## 2. Proposed database changes

Stage B should prefer additive, non-destructive changes.

### 2.1 Topic metadata

Option A: add nullable columns to `TopicEntity`:

- `importedKey: String?`
- `difficulty: String?`
- `isMandatory: Boolean?`
- `isIncluded: Boolean?`
- `targetQuestionCount: Int?`
- `targetMarks: Double?`
- `weightagePercent: Double?`
- `weightageBasis: String?`
- `weightageConfidence: String?`

Option B: create companion tables for imported metadata. This avoids widening the
core topic table but increases join complexity.

Recommendation: Option A for Stage B, with a migration and default null values.
Existing topics remain valid because all new fields are nullable or defaulted.

### 2.2 Source metadata

Create a new `SyllabusSourceEntity` table:

- `id`
- `projectId`
- `importedKey`
- `title`
- `sourceType`
- `publisher`
- `url`
- `publicationDate`
- `relevantSection`
- `reliability`
- `createdAt`

This keeps source references structured and avoids overloading topic rows.

### 2.3 Import session metadata

Create a new `SyllabusImportEntity` table:

- `id`
- `projectId`
- `schemaVersion`
- `importedAt`
- `status` (`draft`, `reviewed`, `committed`, `failed`)
- `sourceCount`
- `topicCount`
- `warningCount`
- `errorCount`

This supports auditability and safe re-import.

### 2.4 Mapping strategy

Add `importedKey` to:

- `SubjectEntity` (optional).
- `TopicEntity`.
- `SubtopicEntity` (optional).
- `ExamPhaseEntity` (optional).

Internal IDs remain auto-generated. Imported keys are used only for matching and
deduplication.

---

## 3. Implementation phases

### Phase 1 — Schema and validator

Deliverables:

- `SyllabusImportDocument` data classes.
- JSON extraction from pasted text.
- Schema validation.
- Unit tests for valid/invalid JSON.

Affected files:

- New: `domain/syllabusimport/SyllabusImportModels.kt`
- New: `domain/syllabusimport/SyllabusImportParser.kt`
- New: `domain/syllabusimport/SyllabusImportValidator.kt`
- New tests under `app/src/test/.../syllabusimport/`

### Phase 2 — Prompt generator

Deliverables:

- Exam-specific prompt builder.
- Copy-to-clipboard support.
- Unit tests for prompt content.

Affected files:

- New: `domain/syllabusimport/SyllabusPromptGenerator.kt`
- UI changes in onboarding.

### Phase 3 — Import and review UI

Deliverables:

- Paste response screen.
- Parse and validation summary.
- Review/edit screen.
- Duplicate resolution.
- Confirmation before commit.

Affected files:

- New: `ui/screens/SyllabusImportScreen.kt`
- New: `ui/screens/SyllabusImportViewModel.kt`
- New: `ui/screens/SyllabusReviewScreen.kt`
- Navigation changes in `PrepPilotRoot.kt`

### Phase 4 — Persistence and migration

Deliverables:

- Additive schema migration.
- Repository methods for committing imported syllabus.
- Safe matching and re-import.
- Integrity checks.

Affected files:

- `data/db/Entities.kt`
- `data/db/Daos.kt`
- `data/db/PrepDatabase.kt`
- `data/repo/PrepRepository.kt`
- `domain/Integrity.kt`

### Phase 5 — Workload estimation

Deliverables:

- Pure workload estimator.
- Transparent defaults and overrides.
- Unit tests.

Affected files:

- New: `domain/WorkloadEstimator.kt`
- New tests.

### Phase 6 — Automated planning integration

Deliverables:

- Wire estimated workload into `PlanningEngine.Input`.
- Plan preview and approval.
- Adaptive adjustment proposals.

Affected files:

- `ui/screens/PlannerScreen.kt`
- `ui/screens/PlannerViewModel.kt`
- `domain/PlanningEngine.kt` (input extension only)

### Phase 7 — Dashboard integration

Deliverables:

- Imported syllabus coverage.
- Source coverage indicators.
- Unknown-data indicators.

Affected files:

- `ui/screens/HomeScreen.kt`
- `ui/screens/InsightsScreen.kt`

### Phase 8 — Testing and documentation

Deliverables:

- Parser/import tests.
- Migration tests.
- Planning regression tests.
- Updated documentation.

---

## 4. Risk assessment

| Risk | Mitigation |
| --- | --- |
| AI returns invalid JSON | Defensive extraction and validation; user can re-paste. |
| AI hallucinates official data | Distinguish official vs estimated; require sources; user review. |
| Duplicate topics on re-import | Imported keys and duplicate resolution screen. |
| Historical data loss | Additive migrations and no deletion of sessions/progress. |
| Capacity overload | Existing `CapacityEngine` and feasibility reporting. |
| Workload over-precision | Conservative defaults, editable estimates, clear explanations. |
| Schema complexity | Additive nullable fields first; companion tables only if needed. |

---

## 5. Testing plan

### Parser tests

- Valid JSON.
- JSON surrounded by prose.
- Unsupported schema version.
- Missing required fields.
- Null values.
- Empty arrays.
- Duplicate IDs.
- Duplicate topics.
- Invalid hierarchy.
- Invalid percentages.
- Conflicting weightage.
- Unknown values.
- Source reference errors.
- Multi-stage exam.
- Nested subtopics.
- Optional topics.
- Different exam patterns.

### Planning tests

- Daily capacity.
- Weekly capacity.
- Flat capacity.
- Bonus capacity.
- Shifts and overrides.
- Days off.
- Multiple sessions per day.
- Topic prerequisites.
- Deadline feasibility.
- Incomplete weekly allocations.
- Learning/practice ratios.
- Revision allocation.
- Capacity overload.

### Migration tests

- Existing database.
- Existing users.
- Existing exams.
- Existing topics.
- Existing study sessions.
- Existing completed cycles.
- Existing resource progress.
- New schema migration.
- Data preservation.
- Duplicate mapping.

### UI tests

- Onboarding.
- Prompt generation.
- Copy prompt.
- Import/paste.
- Parsing.
- Validation.
- Review.
- Editing.
- Confirmation.
- Plan generation.
- Plan approval.
- Plan activation.
- Existing workflows remain functional.

---

## 6. Stage A completion criteria

Stage A is complete when:

1. The current implementation has been audited.
2. The interchange schema has been designed.
3. The prompt generator requirements have been defined.
4. The import/validation/review workflow has been defined.
5. The automated planning approach has been defined.
6. The database and migration strategy has been defined.
7. The implementation phases have been prioritised.
8. The testing requirements have been defined.
9. The findings and plan have been documented.

No substantial implementation should occur during Stage A.

---

## 7. Recommended next step

Proceed only after review of this Stage A design.

If approved, begin with Phase 1:

1. Implement the syllabus interchange data classes.
2. Implement JSON extraction and validation.
3. Add unit tests for valid and invalid imports.
4. Do not modify the database or UI until the parser and validator are stable.
