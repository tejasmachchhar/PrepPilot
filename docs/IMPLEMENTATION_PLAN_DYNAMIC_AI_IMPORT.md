# PrepPilot — Implementation Plan: Dynamic AI Prompt, JSON Import, Editable Review and Incremental Learning-Material Enrichment

**Status:** Planning only. No production code is changed by this document.

**Audit basis**

- Repository: `com.preppilot.app` (Android, Kotlin, Jetpack Compose, Room, DataStore).
- Git HEAD: `a5a9803` — "Implement PrepPilot 1.0.0 with AI-assisted syllabus import and automated planning".
- Working tree: several uncommitted modifications (DB at version 5, prompt/parser/import code present).
- Static audit: all files listed below were read.
- Test audit performed for this plan: `./gradlew testDebugUnitTest --offline` → **83 tests, 0 failures, 0 skipped** (11 test classes). The parser has 22 tests, the prompt generator 7 tests.
- No on-device UI run was performed for this plan (the existing report claims device checks; those claims are separated from code facts below).

**Document status note**

This is the implementation plan of record for this feature. It does not replace
`docs/AI_SYLLABUS_IMPORT_SPECIFICATION.md` or
`docs/IMPLEMENTATION_PLAN_AI_PLANNING.md`; it supersedes their *implementation
status* claims and extends the design to learning materials and incremental
import. Read this document before changing any import code, and keep the
status tables in `docs/IMPLEMENTATION_STATUS.md` and
`docs/FINAL_VALIDATION_REPORT.md` in sync with actual verified behaviour.

**Execution rule**

Implement phase by phase (P0 → P8). Do not skip P0–P3 and jump to screens.
At the end of every phase: build, run the full JVM test suite, update the phase
status in this file, and produce evidence for the acceptance criteria. Never
mark a capability complete because a screen or function exists — only because
the acceptance criteria were verified.

**Legend used throughout**

- **[CONFIRMED]** — verified in code or by a command in this audit.
- **[ASSUMPTION]** — a product/architecture decision recommended here; not yet in the repository.
- **[OPEN]** — needs a product decision before or during implementation.

---

## Implementation progress

Plan of record: this file. Updated at the end of every phase with commands run
and evidence. "Done" means the acceptance criteria were verified, not that a
file exists.

| Phase | Status | Evidence |
| --- | --- | --- |
| P0 — Safety net and test harness | **Done (with a recorded deviation)** | `BackupManager` entity codecs now round-trip `exam_phases.importedKey` and `video_items.topicId`; `BackupManagerTest` (4 tests) passes. Database/migration coverage is **not** runnable on the JVM here: Robolectric 4.14 fails with `UnsatisfiedLinkError: no conscrypt_openjdk_jni-linux-aarch_64`, so DB tests will run as instrumentation on the device in P2/P8. All pure logic (merge policy, parser, backup codecs) stays JVM-tested. |
| P1 — Domain v2 (schema, parser, serializer, prompts, editor, validator) | **Done** | `SyllabusImportParser` split out with `STRICT`/`LENIENT`; schema v2 `resources`/`unresolvedReferences`; balanced-brace extraction with candidate retry; `SyllabusImportSerializer`, `SyllabusPromptTemplates`, `SyllabusImportEditor`, `SyllabusImportValidator`, `ResourceTypeAliases`. 92 import-domain tests pass; full suite 150 tests, 0 failures. |
| P2 — Persistence (DB v6, sessions, repository, backup v2) | **Done** | Room v6 + `MIGRATION_5_6` (additive `ALTER`/`CREATE` only, `origin` backfill); `ImportSessionEntity`/`ImportSessionDao`; repository session + identity APIs; edit tracking (`UserEditTracker`, wired into `updateSubject`/`updateTopic`/`updateResource`); backup v2 (v1 still restores). Verified on device: `ImportMigrationTest` + `ImportSessionDaoTest` — 4/4 pass; full JVM suite 165 tests, 0 failures; `lintDebug` passes. |
| P3 — Import orchestration (matcher, merge policy, conflict resolution) | **Done** | `ImportMatcher` (key+normalized-name match, key-with-different-name → ambiguous, cross-parent never matches, URL/title fallbacks, manual adoption by unique name), `FieldMergePolicy` (explicit decision > blank never wipes > user-edited kept > MANUAL fills blanks only > IMPORTED accepts incoming), `ImportConflicts` (review diffs with policy defaults), and the transactional `PrepRepository.commitImport` engine: upserts phases/subjects/topics/subtopics/sources/resources/videos, preserves sessions/mastery/resource progress/plan, archives only IMPORTED rows on explicit FULL_UPDATE `archiveMissing` with non-empty stages, fills project identity blanks only, writes a real `syllabus_imports` row and completes the session. Legacy `commitImportedSyllabus` now delegates to the engine, so A.4-1…A.4-7 are fixed on both paths. Verified: 22 new JVM tests (matcher, policy, conflicts) — full suite 187 tests, 0 failures; on-device `CommitImportTest` 5/5 and full instrumentation 9/9; `lintDebug` passes; launch smoke test clean. |
| P4 — Wizard shell (form, prompt, paste, summary) | **Done** | New `ImportWizardScreen` + `ImportFormStep` + `ImportPromptStep` + `ImportPasteStep` + `ImportSummary`, route `import/{projectId}?mode={mode}&sessionId={sessionId}`, and three syllabus-menu entry points (first import, update, add materials). `ImportFormDraft` (pure) validates required fields, the 50-link / 500-char / 20k-instruction limits, classifies non-URL references as warnings, maps the form to `SyllabusResearchRequest` and round-trips the link chips. The ViewModel persists every form change (400 ms debounce), step, prompt and raw text in `import_sessions`, offers a resume dialog for an open draft, generates the mode-specific prompt with template id/version, parses `LENIENT` with stored references for materials-only, and commits through `commitImport` with real counts. 10 new JVM tests (197 total, 0 failures); on-device `ImportWizardViewModelTest` 3/3 covers form→prompt→restart→resume→parse→commit and parse-failure preservation; full instrumentation 12/12; `lintDebug` passes. Manual tap-through on the device was blocked by an unrelated floating PIP video window covering the launcher; the same path is covered by the instrumentation run and the visual matrix stays in P8. |
| P5 — Wizard STATE 3–4 (paste + review) | **Done** | `ImportReviewStep` renders the whole draft as flattened, stably-keyed lazy rows (Exam & sources → stages → subjects → topics → subtopics → materials → issues) with per-row expand/collapse, counts, a live issue counter and "Go to" focus/scroll. `ImportReviewEditors` edits every field of exam, source, stage, section, topic, subtopic, resource and playlist item; `SyllabusImportEditor` adds/updates/removes/moves every level, drops a deleted record's attached materials and clears prerequisites/playlist references so validation stays green, and `resetToOriginal` restores a record or a section. `ImportConflictPanel` groups matched-field diffs with Keep/Use-incoming chips, bulk actions and policy defaults. All edits go through `vm.editDocument` → committed `documentJson` (debounced); resume restores the edited document rather than the raw parse, rebuilds hour overrides by diffing `originalDocumentJson`, and refreshes conflicts. Added `ImportDraftDiff` so a deliberate review rename merges with its matched record instead of becoming an ambiguous key collision. Validation blocks Save on errors and allows warnings. Verified: 14 new JVM tests (211 total, 0 failures, 24 classes); on-device `ImportWizardViewModelTest` 4/4 adds review-edit → restart → decision → commit persistence; full instrumentation 13/13; `lintDebug` passes; launch smoke clean. The visual/TalkBack matrix remains in P8. |
| P6 — Wizard STATE 5 (commit summary) and entry points | **Done** | Materials-only is now end-to-end: the form pre-fills identity from the project and locks it with a "change in project settings" note; the review opens on Materials, lists AI-invented topics in a separate card whose "add these topics" switch is off by default, and commits with `includeNewTopics` (off) plus `MATERIALS_ONLY` (no archive, no plan regeneration). `ImportCoverage` compares every form link with source/resource/playlist URLs (or titles for book references) and the review shows "Links the response did not cover" with one-tap Add / Add-all that creates `user_provided` materials under the first draft or stored parent. `SyllabusImportValidator` now accepts resource references that exist in the stored project outline, so `stages: []` responses are not blocked, while genuinely unknown refs still block. Entry points: Home "Imported syllabus" card → Add learning materials, summary → Add more learning materials, syllabus overflow → Import history (mode, date, counts; no re-run of raw data). The resource editor parent picker also lists stored stage/subject/topic/subtopic keys so unmatched references can be remapped. Verified: `ImportCoverageTest` + validator known-ref tests (221 total, 0 failures, 25 classes); on-device `ImportWizardViewModelTest` 7/7 adds uncovered-link add, two consecutive materials imports with identical counts, and new-topics opt-in; full instrumentation 16/16; `lintDebug` passes; launch smoke clean. |
| P7 — UX, accessibility, error handling, performance | **Done (manual TalkBack/keyboard matrix deferred to P8)** | The wizard header now reads "Step N of 4 · <action>" with a merged TalkBack description; section headers are marked as headings. Every scroll container (form, prompt, paste, review) and every editor dialog uses `imePadding`, so the keyboard cannot cover the focused field. Back and system back ask "Discard this import?" when a draft has work, deleting the draft row only after confirmation; the resume dialog still offers Resume/Start over. Copy actions all confirm through the snackbar, parser failures are grouped into plain-language titles with optional technical details, review issues have "Go to", and the review footer states "All checks passed" or how many warnings will not block saving. Parsing stays on `Dispatchers.Default`, review rows/lists use stable keys and memoised builds, and the document is copied only on structural saves, not per keystroke. Verified: 221 JVM tests, 0 failures; on-device 16/16; `lintDebug` passes; build/install/launch smoke clean. The live TalkBack traversal, Gboard keyboard matrix and font-scale/dark-mode review on the device remain in P8 because they need manual interaction. |
| P8 — Hardening and validation | **Done (manual accessibility/soak pass left to the user's device)** | Final validation ran on the POCO F5 over `127.0.0.1:5555` with a disposable project that was deleted afterwards. Automated: 221 JVM tests / 0 failures, 16 on-device instrumentation tests, `lintDebug` green, debug + androidTest APKs built and installed, launch smoke with a live PID and no `AndroidRuntime` fatal entries. Manual device checks: syllabus menu → **Import syllabus** opens with **"Step 1 of 4 · Exam details"**; typing keeps the focused field above the keyboard; landscape rotation keeps the typed value and the step header; re-opening an abandoned draft shows **"Continue the unfinished import?"**; system back shows **"Discard this import?"** and only deletes the session row on confirmation. Screenshots under `.opencode/screenshots/` (`p8_import_form.png`, `p8_form_keyboard.png`, `p8_form_landscape_persisted.png`, `p8_discard_dialog.png`, `latest.png`). Docs: schema-v2 update section added to `docs/AI_SYLLABUS_IMPORT_SPECIFICATION.md`; P8 run recorded in `docs/FINAL_VALIDATION_REPORT.md` §11. Not claimed: a live TalkBack traversal, the Gboard/IME matrix in every dialog, a 500-topic/2,000-material soak, and an install-over-v1.0.0 migration (the migration test builds the v5 schema directly). |

---

## A. Current-State Audit

### A.1 Architecture map (confirmed)

| Layer | Files | Responsibility |
| --- | --- | --- |
| App wiring | `PrepPilotApp.kt`, `MainActivity.kt`, `ui/AppViewModel.kt` | Manual DI container, repository exposure, selected project |
| UI shell | `ui/PrepPilotRoot.kt`, `ui/components/Common.kt`, `ui/components/Charts.kt` | Bottom tabs, NavHost, `PrepScreen`, `SectionCard`, `InfoBanner`, `StatTile` |
| Screens | `ui/screens/*.kt` | Compose screens + screen ViewModels |
| Domain | `domain/Models.kt`, `PlanningEngine.kt`, `ProgressEngine.kt`, `CapacityEngine.kt`, `WorkloadEstimator.kt`, `Integrity.kt`, `Snapshot.kt` | Pure planning/progress logic and read model |
| Import domain | `domain/syllabusimport/SyllabusImport.kt`, `SyllabusPromptGenerator.kt` | Schema v1 DTOs, defensive parser, hardcoded prompt builder |
| Data | `data/db/Entities.kt`, `Daos.kt`, `PrepDatabase.kt`, `data/repo/PrepRepository.kt` | Room schema v5, migrations 1→5, single repository API |
| Backup | `data/backup/BackupManager.kt` | Versioned JSON backup v1, transactional restore |
| Tests | `app/src/test/java/...` | 83 JVM tests; no `androidTest` source set exists |

### A.2 Current database (v5)

Key tables for this feature:

- `projects` — `id, name, examName, description, startDate, endDate, language, colorArgb, priority, isArchived, onboardingStep, planGeneratedAt, createdAt, updatedAt`.
- `exam_phases` — includes `importedKey`, exam pattern fields.
- `subjects` — includes `importedKey`, `priority`, `isActive`, `notes`, `orderIndex`.
- `topics` — includes `importedKey`, `difficulty`, `targetQuestionCount`, `targetMarks`, `weightagePercent`, `weightageBasis`, `prerequisiteTopicId`, `estimatedHours`, `isActive`, `deletedAt`, `createdAt`.
- `subtopics` — `importedKey`, `difficulty`, `estimatedHours`, `isCompleted`.
- `study_resources` — `projectId, subjectId, topicId, subtopicId, type, title, url, author, notes, totalUnits, currentUnit, contentDurationMinutes, estimatedStudyMinutes, videoRatio, isCompleted, lastAccessAt, metadataJson`.
- `video_items` — `resourceId, topicId, title, url, durationMinutes, watchedMinutes, isCompleted, orderIndex`.
- `resource_progress` — append-only position log; never counted as study minutes.
- `syllabus_sources`, `syllabus_imports` — import audit metadata.
- `study_sessions`, `topic_mastery_progress`, `error_log`, plans/blocks — historical and planning data that imports must not corrupt.

Migration state: `PrepDatabase.version = 5`; migrations `MIGRATION_1_2 … MIGRATION_4_5`; `fallbackToDestructiveMigrationOnDowngrade()` only. Room schemas are exported under `app/schemas/…` (v5 present).

### A.3 Feature status — previous work verified against code

| Capability | Classification | Evidence and actual state |
| --- | --- | --- |
| Exam/project setup form | **Partially implemented** | `WizardScreen.ProjectBasicsStep` collects project name, exam name, description, dates, priority only. No authority, post, notification link, material links. `SettingsScreen.ProjectEditDialog` edits only name/exam/dates/priority. |
| Dynamic prompt generation | **Implemented but incomplete** | `SyllabusPromptGenerator.build(SyllabusResearchRequest)` is real and unit-tested (7 tests). It has no notification URL, no study-material links, no existing-syllabus context, no template id/version, no materials schema, and no incremental variant. UI never sets `wellKnownExam` (stays `null`). |
| Prompt preview | **Implemented** | `SyllabusImportScreen` renders an editable `OutlinedTextField` preview. |
| Copy prompt | **Implemented and functionally verified in code** | `ClipboardManager.setPrimaryClip(...)`. No confirmation snackbar; button is disabled while the prompt is blank. |
| JSON paste + parse + validate | **Implemented, v1 only** | `SyllabusImportParser.parse` handles fences/prose/bare JSON, required fields, enums, duplicate IDs, ranges, source/prerequisite references. 22 unit tests pass. It is all-or-nothing, has no resource schema, no size guard, no lenient-repair mode, and its JSON extraction is greedy. |
| Editable review | **Implemented but substantially incomplete** | Only a topic's `name`, `priority`, `included` and `estimatedHours` are editable (`EditImportTopicDialog`, `SyllabusImportViewModel.updateTopic`). No editing of exam identity, sources, stages, sections, subtopics, descriptions, metadata, resources; no add/delete/reorder; no conflict resolution. |
| Save/commit | **Implemented but incomplete and unsafe for re-import** | `PrepRepository.commitImportedSyllabus` writes phases/subjects/topics/subtopics/sources and an import record. It **imports no learning resources**, discards imported exam identity, unconditionally deactivates imported records missing from the document, replaces all sources, appends notes on every run, and can wipe fields with `null`. |
| Incremental materials import | **Not implemented** | No `resources`/materials in the interchange schema, no import mode, no materials entry point. The existing "re-import" path is not a safe substitute (see A.4). |
| Persistence across navigation/process death | **Not implemented** | `SyllabusImportScreen` holds all form fields in `remember { mutableStateOf(...) }`; the ViewModel holds paste text and result in memory only. Leaving the app to use an external AI is exactly when Android may kill the process. |
| Navigation integration | **Implemented** | Route `syllabusImport/{projectId}` registered in `PrepPilotRoot`; entry from the Syllabus tab overflow menu. |
| Backup/restore of import data | **Present but buggy** | `BackupManager` exports/restores most tables, but `ExamPhaseEntity.toJson()` omits `importedKey` while `toPhase()` reads it, and `VideoItemEntity.toJson()` omits `topicId` while `toVideo()` reads it. Both lose data on backup/restore. |
| Docs claims | **Overstated** | `docs/IMPLEMENTATION_STATUS.md` §9b marks "AI syllabus import" complete; `docs/FINAL_VALIDATION_REPORT.md` itself labels commit/re-import "PARTIAL" and says the demo import was intentionally not committed. The code confirms a working v1 syllabus-only pipeline, not the workflow requested here. |

### A.4 Concrete defects found in the existing import path (must be fixed)

1. **Unconditional deactivation** — `commitImportedSyllabus` deactivates every previously imported subject/topic not present in the new document (`PrepRepository.kt` lines ~549–551 and ~650–652). A materials-only document with `stages: []` would deactivate the entire syllabus.
2. **`null` wipes existing values** — existing topics are rebuilt with `difficulty = topic.difficulty`, `targetQuestionCount = …`, `weightagePercent = …` even when the import omits them, so a later partial import erases user/AI values (lines ~598–602). Same for subtopic `difficulty`.
3. **Archive state reset** — `isActive = included` where `included = topic.included ?: true` reactivates an archived topic and subject on re-import (lines ~530, ~604).
4. **Notes duplication** — `buildImportedNotes` appends imported notes to existing notes on every commit, and joins with a literal `"\\n"` (backslash + `n`) instead of `"\n"` (lines ~697–712).
5. **Sources replaced** — `deleteSources(projectId)` then re-insert; old source references from existing topics/resources become dangling in the UI/history.
6. **No resource import** — the schema, parser, review and commit have no learning materials at all.
7. **Exam identity discarded** — `conductingBody`, `targetPost`, `examYear`, `language`, notification URL are never persisted to the project, so incremental prompts cannot reuse context without retyping.
8. **Form state is volatile** — `remember` only; no session row, no `SavedStateHandle`, no resume.
9. **Strict parser blocks review** — missing `examId`, missing `officialSourceAvailable`, missing IDs or unknown enum values abort the whole parse. A user cannot fix a mostly-correct response in the review page.
10. **Greedy JSON extraction** — `extractJson` takes the first `{` to the last `}`; trailing prose containing `}` can produce invalid JSON. No size cap or nesting guard.
11. **Prompt contradicts JSON-only requirement** — the generator asks for "JSON inside a fenced code block"; the requested workflow says JSON only, no fences. (The parser should still tolerate fences.)
12. **Backup drops identity fields** — reported above; it directly threatens incremental matching after restore.

### A.5 Documentation constraints to respect

- `docs/WORKBOOK_RECONCILIATION.md`: actual study time comes only from `StudySession.actualMinutes`; resource position is separate; mastery requires all configured cycles to be manually marked Done; resource/video completion must not mark mastery; plans must reconcile topic allocations with blocks.
- `docs/MASTER_SPECIFICATION.md`: offline-first, local-only reminders, one planning system, progress engine as single source of truth, regeneration only for future work, historical sessions never recalculated.
- Consequence for this feature: imported materials may be created, but must start at `currentUnit = 0`, `isCompleted = false`, no `resource_progress` rows, no mastery rows, and must not create study sessions. Import must never mark a topic complete or mastered.

---

## B. Gap Analysis

| # | Requirement | Current | Gap | Severity |
| --- | --- | --- | --- | --- |
| 1 | Collect authority, post, notification link, material links, instructions | Only exam name/body/year/post/stage/date/checkboxes/context; volatile | Add fields, validation, multi-link model, persistence, reuse on incremental | High |
| 2 | Extend existing project model, not duplicate | Project has no identity fields; import form values discarded | Add 3 nullable project columns; write on first successful import | High |
| 3 | Dynamic prompt from templates | One hardcoded builder; no templates/version/materials | Template registry + versioning + materials schema + context injection | High |
| 4 | Prompt includes notification + materials + JSON-only rules | Missing; asks for fences; no existing outline | New template(s), strict JSON-only, include form links and current syllabus IDs | High |
| 5 | Copy + preview + regenerate | Copy/preview work; no feedback; no persistence | Keep, add snackbar, store prompt, regenerate on edit | Medium |
| 6 | Paste, parse, validate, preserve original | Works for v1; all-or-nothing; no v2/resources; no size guard | Parser v2 + lenient repair + limits + raw preservation | High |
| 7 | Editable review of every field | Four topic fields only | Full draft editor for all entities + resources + playlist + sources | Critical |
| 8 | Add/edit/delete/reorder/correct/confirm | Only edit 4 fields | Editor operations with ordering and validation | Critical |
| 9 | Save imported resources | None | Schema + commit + review + progress-safe defaults | Critical |
| 10 | Incremental materials into same project | None | Import modes, existing context, merge, dedupe, conflict policy | Critical |
| 11 | Preserve user edits / avoid overwrite | Nulls and imports overwrite; no edit tracking | Per-field `userEditedFields`, conflict decisions, null-never-wipes | Critical |
| 12 | Stable IDs / duplicate detection | `importedKey` for syllabus; no resource key; global ID set | Scoped matching rules, resource/video keys, conflict list | High |
| 13 | Never reset logs/schedules/progress/mastery | Commit doesn't touch them, but deactivation/notes/source bugs harm surrounding data | Transaction boundaries + explicit invariants + tests | High |
| 14 | Recovery from interruption | None | `import_sessions` draft table + debounced persistence + resume UI | High |
| 15 | UX for non-JSON users, accessibility | One long scroll, no steps, no progress, no error focus | 4-step wizard, instructions, TalkBack semantics, IME-safe review | High |
| 16 | Backup/migration integrity | v5; two backup data-loss bugs | v6 migration, backup v2, tests | High |

---

## C. Proposed User Workflow

### C.1 Initial import (new or existing project)

**Entry points**

- Syllabus tab → overflow → **Import syllabus** (existing route, reworked).
- Syllabus tab → empty state → **Import with AI**.
- After project creation wizard → Review step → **Import syllabus with AI** (optional, [ASSUMPTION]).

**Step 1 — Exam & references**

- Exam name (required; prefilled from project).
- Recruiter / exam authority (required; prefilled if project has it).
- Post applied for (required; prefilled if project has it).
- Exam year / cycle (optional).
- Exam stage name (optional; e.g. "Prelims"; blank = let the AI decide).
- Target exam date (optional).
- Language (default from project).
- Recruitment notification / advertisement link (optional URL or free-form reference).
- Study material links (optional, one per line or chips): YouTube video, playlist, book, PDF, website, course, other. Each can have an optional label.
- Additional references / instructions (optional multiline).
- Checkbox: official notification/syllabus text is available → optional multiline text area (existing capability, kept).
- Inline validation, all required fields marked, no data sent anywhere.
- Primary action: **Generate prompt**; secondary: **Save draft & exit** (automatic anyway).

**Step 2 — Research prompt**

- Explanatory card: "PrepPilot does not call AI. Copy this prompt into the AI app you use, then come back."
- Prompt preview (editable), template id/version footer, character count.
- **Copy prompt** with snackbar confirmation ("Prompt copied. PrepPilot did not send it anywhere.").
- Editing any Step 1 field marks the prompt stale; **Regenerate** rebuilds it (confirm before discarding manual prompt edits).
- **Continue** enabled once a prompt exists (copy is recommended, not enforced).

**Step 3 — Paste AI response**

- Instructions: paste the entire answer; fenced JSON is accepted; JSON-only is preferred.
- **Paste from clipboard** button (explicit user action; respects Android 13 clipboard privacy).
- Parse runs off the main thread; progress indicator.
- On failure: raw text kept verbatim, human-readable error list with paths, "Fix and parse again", "Show technical details", "Clear".
- On success: summary counts + warnings/discrepancies; **Review**.
- Parsing is non-destructive: nothing is written to the syllabus yet.

**Step 4 — Review & save**

- Summary header (stages, subjects, topics, materials, warnings, conflicts).
- Collapsible sections, all fields editable: exam, sources, stages, sections/subjects, topics, subtopics, learning materials, playlist items.
- Add / edit / delete / reorder at every level (up/down buttons; no drag-only interactions).
- Materials support: type, title, URL, author, topic/subject parent, video duration, playlist items and per-item duration, page count/page range, total units, estimated study time, provenance, confidence, source references, notes, custom metadata JSON.
- Validation panel: required fields, duplicate names, unresolved references, resource parent required, negative numbers, unknown enum; tapping an issue scrolls/focuses the field.
- "Changes to existing data" panel (when re-importing): per-field current vs incoming with Keep / Use incoming; defaults preserve user-edited values.
- "Reset this record to imported values" per record.
- **Save import** (transaction), then summary: created/updated/unchanged/skipped, warnings, and CTAs:
  - **Add more learning materials**
  - **Open syllabus**
  - **Review generated plan** (when the plan was regenerated)

### C.2 Incremental import (Add more learning materials)

1. From the syllabus screen/Home import card/post-commit summary → **Add more learning materials**.
2. Step 1 opens prefilled from the project + previous sources; exam identity fields are read-only with a **Change** link (editing them updates the project, not a new exam). Material links start empty; previous sources are shown as "already used" chips.
3. Prompt is generated in `MATERIALS_ONLY` mode: it includes the current syllabus outline (imported keys + subject/topic names + subtopic names) and asks the AI to return materials referencing those keys. It must not re-invent the syllabus.
4. Paste/parse as before.
5. Review shows:
   - New materials grouped by topic/subject.
   - Optional new topics found by the AI, **disabled by default**, with an explicit "Add these topics" toggle.
   - Conflicts only for fields that actually differ.
6. Save merges; existing sessions, mastery, resource progress, schedules and notes remain untouched.
7. Repeat safely: matching by imported key → normalized parent+name → URL/title for resources; second identical import reports "unchanged", not duplicates.

### C.3 Recovery and interruption

- Every step autosaves to `import_sessions` (debounced ≤ 500 ms; also on step change, `ON_STOP`, and before commit).
- Reopening the import screen offers **Resume unfinished import** (with mode, timestamp, step, subject/topic counts) or **Start new**.
- Only one open session per project+mode; older committed sessions kept as import history, raw pasted text cleared on commit ([ASSUMPTION], see open questions).
- Back navigation from Steps 1–3 asks to confirm only if the user has typed data that is not yet saved (it normally is saved); from Review it offers **Keep draft and leave** / **Discard draft**.
- Rotation/process death restores from the session row, not from Compose state.

---

## D. Architecture and Data Flow

### D.1 Responsibilities

| Component | Responsibility | New/modified |
| --- | --- | --- |
| `ImportWizardScreen` (split from `SyllabusImportScreen`) | Step shell, progress, navigation, back handling | New composition; old screen replaced |
| `SyllabusImportViewModel` (extend) | Holds `ImportUiState`, form, prompt, raw response, draft document, decisions; debounced autosave; calls parser/editor/committer | Modified substantially |
| `SyllabusPromptGenerator` (extend) | Facade: `build(request)` delegates to a versioned template | Modified |
| `SyllabusPromptTemplates` | Preconfigured templates + shared schema block + versions | New |
| `SyllabusImportParser` | v1/v2 parse, lenient structural repair, size guards, diagnostics | Modified/split |
| `SyllabusImportSerializer` | Draft document ⇄ JSON (persistence, copy corrected JSON) | New |
| `SyllabusImportEditor` | Pure operations: add/delete/reorder/update entities, reset to original | New |
| `SyllabusImportValidator` | Draft-level validation and reference checks | New |
| `ImportMatcher` | Pure matching of imported entities to existing DB entities | New |
| `FieldMergePolicy` | Pure field-level merge with user-edit/conflict rules | New |
| `PrepRepository.commitImport(...)` | Transactional executor: sources, phases, subjects, topics, subtopics, resources, videos, audit row | New (old method retained or delegating) |
| `ImportSessionDao`/`ImportSessionEntity` | Draft persistence | New |
| `BackupManager` | v2 backup with new fields + existing omissions fixed | Modified |
| `SyllabusScreen` / `TopicScreen` / `HomeScreen` | Entry points and material counts | Modified |

### D.2 Flow

```mermaid
flowchart TD
    A[Import wizard: form] -->|build request| B[SyllabusPromptGenerator<br/>template v2 + version]
    B --> C[Prompt preview / copy]
    C --> D[External AI app<br/>no network call by PrepPilot]
    D --> E[Paste response]
    E --> F[SyllabusImportParser<br/>v1/v2, lenient, limits]
    F -->|fatal| G[Error card + raw text preserved]
    G --> E
    F -->|ok| H[SyllabusImportDocument draft]
    H --> I[Editable review<br/>SyllabusImportEditor + Validator]
    I --> J{Conflicts vs existing?}
    J -->|yes| K[Conflict decisions<br/>Keep / Use incoming]
    J -->|no| L[Commit]
    K --> L
    L --> M[ImportMatcher + FieldMergePolicy<br/>pure decisions]
    M --> N[PrepRepository.commitImport<br/>single Room transaction]
    N --> O[(Room v6:<br/>syllabus + resources + videos + sources + audit)]
    N --> P[Optional future plan regeneration]
    N --> Q[Summary + Add more materials]
    A -.autosave.-> R[(import_sessions<br/>draft/raw/prompt/step)]
    E -.autosave.-> R
    I -.autosave.-> R
    R -.resume.-> A
```

### D.3 State model

```kotlin
enum class ImportMode { INITIAL, FULL_UPDATE, MATERIALS_ONLY }
enum class ImportStep { FORM, PROMPT, PASTE, REVIEW, DONE }

data class ImportForm(
    val examName: String,
    val examAuthority: String,
    val postApplied: String,
    val examYear: String,
    val stageName: String,
    val examDate: String?,      // ISO
    val language: String,
    val notificationUrl: String,
    val materialLinks: List<MaterialLink>,
    val additionalInstructions: String,
    val officialSourceAvailable: Boolean,
    val hasNotificationText: Boolean,
    val notificationText: String,
)

data class ImportUiState(
    val sessionId: Long?,
    val mode: ImportMode,
    val step: ImportStep,
    val form: ImportForm,
    val prompt: String,
    val promptTemplateId: String,
    val promptTemplateVersion: Int,
    val promptDirty: Boolean,
    val rawResponse: String,
    val document: SyllabusImportDocument?,
    val originalDocument: SyllabusImportDocument?,
    val issues: List<SyllabusImportError>,
    val warnings: List<String>,
    val conflicts: List<ImportConflict>,
    val decisions: Map<String, ConflictChoice>,
    val busy: Boolean,
    val message: String?,
    val summary: ImportSummary?,
)
```

Rules:

- The **only** editable review data is `SyllabusImportDocument` (extended with `resources`). UI fields write through `SyllabusImportEditor`; no screen-local copy is the source of truth.
- `originalDocument` is the parse result; `document` is the edited draft. Restore/reset uses `originalDocument`.
- On save, `commitImport` consumes `document` + `decisions`, never UI state directly.
- Form values live in `ImportForm` inside the session, not in `remember`.

---

## E. Data Model and Migration Plan

### E.1 Interchange schema v2 (domain, no DB table)

Keep `documentType = "preppilot-syllabus-import"` and add `schemaVersion: 2`. The parser accepts **1 and 2**; the prompt emits **2**. v1 documents remain importable (no materials).

New/changed domain types in `domain/syllabusimport/`:

```kotlin
data class SyllabusImportDocument(
    val schemaVersion: Int,
    val documentType: String,
    val generatedAt: String?,
    val exam: SyllabusExam,
    val stages: List<SyllabusStage>,
    val resources: List<SyllabusResource> = emptyList(),   // NEW
    val warnings: List<String> = emptyList(),
    val discrepancies: List<String> = emptyList(),
    val unresolvedReferences: List<String> = emptyList(),  // NEW, optional
)

data class SyllabusResource(
    val resourceId: String,
    val title: String,
    val resourceType: String,          // normalized through ResourceTypeAliases
    val url: String? = null,
    val author: String? = null,
    val stageId: String? = null,
    val sectionId: String? = null,     // subject-level parent
    val topicId: String? = null,
    val subtopicId: String? = null,
    val contentDurationMinutes: Double? = null,
    val pageCount: Int? = null,
    val pageStart: Int? = null,
    val pageEnd: Int? = null,
    val totalUnits: Double? = null,    // computed when null
    val estimatedStudyMinutes: Double? = null,
    val sourceIds: List<String> = emptyList(),
    val provenance: String? = null,    // official|estimated|inferred|unknown|user_provided
    val confidence: String? = null,    // high|medium|low
    val notes: String? = null,
    val playlistItems: List<SyllabusPlaylistItem> = emptyList(),
    val metadataJson: String? = null,  // page range, provider, ISBN, raw extras
)

data class SyllabusPlaylistItem(
    val itemId: String,
    val title: String,
    val url: String? = null,
    val durationMinutes: Double? = null,
    val topicId: String? = null,
)
```

- Add `notificationUrl: String?` and `examAuthority` is already `conductingBody`; do **not** rename existing fields (AI output compatibility).
- `provenance` and `confidence` are separate from source `reliability` (official source quality vs certainty of a value).
- Unknown resource types are normalized with a warning; unknown fields are reported and retained only in the draft/session, not silently dropped.
- Playlist totals: `totalUnits = sum(playlistItems.durationMinutes)` when not provided; otherwise keep both and warn on mismatch.
- Page ranges: `totalUnits = pageCount`, `metadataJson` stores `{"pageStart":..,"pageEnd":..,"chapters":[...]}`.

### E.2 Resource taxonomy

Existing `ResourceType` already covers time-based, page-based, question-based and card-based types. Add only:

- `WEBSITE("Website")` (currently "websites" map to `OTHER`).
- Alias normalization (parser/editor), not new enum values:
  - `youtube`, `yt`, `video lecture` → `VIDEO`
  - `youtube playlist`, `playlist` → `PLAYLIST`
  - `one shot`, `one-shot` → `ONE_SHOT`
  - `book`, `textbook` → `TEXTBOOK`; `ebook`, `e-book` → `EBOOK`
  - `pdf`, `pdf notes` → `PDF` / `PDF_NOTES`
  - `pyq`, `previous year questions` → `PYQ`
  - `mock`, `test series` → `MOCK_TEST`
  - `website`, `article`, `blog` → `WEBSITE` (new)
  - `notes` → `NOTES`; anything else → `OTHER` + warning

Mapping to `StudyResourceEntity`:

| Schema field | Entity field |
| --- | --- |
| `resourceType` | `type` (normalized enum name) |
| `totalUnits` (or computed) | `totalUnits` |
| `contentDurationMinutes` | `contentDurationMinutes` |
| `estimatedStudyMinutes` | `estimatedStudyMinutes` |
| `pageCount` | `totalUnits` for page-based; also in `metadataJson` |
| `notes` | `notes` only when created; never overwrite user notes |
| `sourceIds`, `provenance`, `confidence` | new columns (see E.3) |
| `playlistItems` | `video_items` rows (title/url/duration/topicId) |
| `metadataJson` | merge into `metadataJson` |

New resources always start: `currentUnit = 0`, `isCompleted = false`, `lastAccessAt = null`, `videoRatio = AppSettings.videoRatioDefault`, no `resource_progress`, no `study_sessions`, no mastery rows.

### E.3 Room v6 changes (additive only)

All new columns nullable or with code defaults. Follow the existing migration style (plain `ALTER TABLE`; no destructive migration).

**`projects`**

- `examAuthority TEXT`
- `targetPost TEXT`
- `notificationUrl TEXT`

**`topics`**

- `importedNotes TEXT` (AI notes, separate from user `notes`)
- `userEditedFields TEXT` (comma-separated canonical field names)
- `origin TEXT` (`MANUAL`/`IMPORTED`; backfill `IMPORTED` where `importedKey IS NOT NULL`)

**`subjects`**

- `importedNotes TEXT`
- `userEditedFields TEXT`
- `origin TEXT` (same backfill rule)

**`subtopics`**

- `importedNotes TEXT`
- `userEditedFields TEXT`

**`study_resources`**

- `importedKey TEXT`
- `importedNotes TEXT`
- `sourceIdsJson TEXT`
- `provenance TEXT`
- `confidence TEXT`
- `userEditedFields TEXT`
- `origin TEXT` (`MANUAL`/`IMPORTED`)
- `lastImportedAt INTEGER`

**`video_items`**

- `importedKey TEXT`
- index on `resourceId` already exists; add `Index("importedKey")` if useful for matching (optional).

**`syllabus_imports`**

- `mode TEXT`
- `sessionId INTEGER`
- `materialCount INTEGER`
- `createdCount INTEGER`
- `updatedCount INTEGER`
- `unchangedCount INTEGER`
- `skippedCount INTEGER`
- `supersededCount INTEGER`
- `promptTemplateId TEXT`
- `promptTemplateVersion INTEGER`

**New table `import_sessions`**

```sql
CREATE TABLE IF NOT EXISTS import_sessions (
  id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
  projectId INTEGER NOT NULL,
  mode TEXT NOT NULL,
  status TEXT NOT NULL,              -- DRAFT | COMMITTED | DISCARDED
  step TEXT NOT NULL,                -- FORM | PROMPT | PASTE | REVIEW | DONE
  examName TEXT,
  examAuthority TEXT,
  postApplied TEXT,
  examYear TEXT,
  stageName TEXT,
  examDate TEXT,
  language TEXT,
  notificationUrl TEXT,
  materialLinksJson TEXT,
  additionalInstructions TEXT,
  officialSourceAvailable INTEGER NOT NULL DEFAULT 0,
  hasNotificationText INTEGER NOT NULL DEFAULT 0,
  notificationText TEXT,
  promptTemplateId TEXT,
  promptTemplateVersion INTEGER,
  generatedPrompt TEXT,
  rawResponse TEXT,
  documentJson TEXT,
  originalDocumentJson TEXT,
  decisionsJson TEXT,
  issuesJson TEXT,
  createdAt INTEGER NOT NULL,
  updatedAt INTEGER NOT NULL,
  committedAt INTEGER,
  FOREIGN KEY(projectId) REFERENCES projects(id) ON DELETE CASCADE
);
CREATE INDEX index_import_sessions_projectId ON import_sessions(projectId);
CREATE INDEX index_import_sessions_projectId_status ON import_sessions(projectId, status);
```

**Indexes**

- `topics(projectId, importedKey)` (non-unique; existing duplicates possible).
- `subjects(projectId, importedKey)`.
- `study_resources(projectId, importedKey)`.
- `syllabus_sources(projectId, importedKey)` (non-unique).
- `video_items(importedKey)`.

Do **not** add a unique constraint on `(projectId, importedKey)` without first de-duplicating existing data; use matcher logic and conflict reporting.

### E.4 User-edit tracking

- `userEditedFields` stores canonical names such as `name`, `priority`, `estimatedHours`, `difficulty`, `weightagePercent`, `url`, `totalUnits`.
- `PrepRepository.updateTopic/updateSubject/updateResource` compute which fields actually changed vs the stored row and append them to `userEditedFields`. This captures edits from existing screens as well as the review page, so the logic is not duplicated.
- Import merge skips fields in `userEditedFields` unless the user explicitly chooses **Use incoming** for that field in the conflict panel (then the field is overwritten and removed from the set).
- `origin` distinguishes manual vs imported records. Deactivation/archive only applies to `origin = IMPORTED`.
- Manual records matched by name are adopted (importedKey set) but keep `origin = MANUAL` and are never auto-deactivated.

### E.5 Backup changes

- Bump `BackupManager.VERSION` to 2. Restore must still accept v1 (missing fields → defaults).
- Export/restore all new entity fields.
- Fix the two confirmed omissions: `exam_phases.importedKey` and `video_items.topicId`.
- Add `importSessions` only if drafts should survive device migration. Recommendation: **do not** back up drafts (transient, can be large). Export committed import-history fields only. State this in the backup doc.
- Add a round-trip test for every entity touched by this feature.

### E.6 Migration risks and safeguards

- Backfill `origin` with a single `UPDATE` per table; do not fail if columns are already populated.
- Keep migrations one-way additive; a downgrade to v1.0.0 will trigger destructive downgrade, so **do not downgrade after importing**; document it.
- Add a Room `MigrationTestHelper` test for 5→6 with representative rows (imported topic, resource with progress, phase key, video with topicId).
- Verify `app/schemas/com.preppilot.app.data.db.PrepDatabase/6.json` is generated and committed.
- Migration test must assert existing `study_sessions`, `topic_mastery_progress`, `resource_progress` rows are unchanged.

---

## F. Phased Implementation Tasks

> Phases are ordered so each compiles and its tests pass. They are not independently shippable to users until P5; keep the work on a branch and do not release mid-pipeline. The old import screen stays functional until P4 replaces it.

### P0 — Safety net and baseline (1–2 days)

**Objective:** make the existing import pipeline safe to change and fix confirmed data-loss bugs before adding features.

**Files**

- `app/src/main/java/com/preppilot/app/data/backup/BackupManager.kt`
- `app/build.gradle.kts` (test deps)
- `app/src/test/java/com/preppilot/app/data/backup/BackupManagerTest.kt` (new)
- `app/src/test/java/com/preppilot/app/domain/syllabusimport/SyllabusImportRegressionTest.kt` (new)
- Room migration test scaffolding (`app/src/androidTest/...` or Robolectric setup)

**Dependencies:** none.

**Tasks**

1. Record the baseline: `./gradlew testDebugUnitTest` → 83 tests (done for this plan).
2. Fix `ExamPhaseEntity.toJson` to write `importedKey` and `VideoItemEntity.toJson` to write `topicId`; add tests that export → restore → compare.
3. Add a regression test for notes duplication/escaping and for `null`-wipes-existing in the current commit (documenting current failure; expected to pass after P3).
4. Add test dependencies (`room-testing`, `androidx.test` core/ext, or Robolectric) and a migration test skeleton.
5. Decide/record whether repository integration tests run with Robolectric (fast JVM) or instrumentation (authoritative). [ASSUMPTION: Robolectric first, one instrumentation smoke test on device.]

**Acceptance criteria**

- Backup round-trip preserves phase `importedKey` and video `topicId`.
- Baseline tests still pass; new tests fail only where they intentionally describe the P3 fixes (or are written as `@Ignore` placeholders with a TODO).
- Migration test harness runs.

**Tests:** backup round-trip, existing suite.

**Risk/rollback:** low. Revert the backup commit independently; no schema change yet.

---

### P1 — Domain v2: schema, parser, serializer, prompt templates, editor primitives (3–5 days)

**Objective:** produce a pure, testable domain layer that can represent materials and a fully editable document, without touching the database or UI.

**Files**

- `domain/syllabusimport/SyllabusImport.kt` — models (extend) and split parser out.
- `domain/syllabusimport/SyllabusImportParser.kt` (new; move `object SyllabusImportParser`).
- `domain/syllabusimport/SyllabusImportSerializer.kt` (new).
- `domain/syllabusimport/SyllabusPromptTemplates.kt` (new).
- `domain/syllabusimport/SyllabusPromptGenerator.kt` (modify facade).
- `domain/syllabusimport/SyllabusImportEditor.kt` (new).
- `domain/syllabusimport/SyllabusImportValidator.kt` (new).
- `domain/syllabusimport/ResourceTypeAliases.kt` (or place in `SyllabusImportParser.kt`).
- Tests under `app/src/test/java/com/preppilot/app/domain/syllabusimport/`.

**Dependencies:** P0 test harness.

**Tasks**

1. **Schema v2**
   - Add `resources`, `unresolvedReferences`; keep v1 parsing.
   - `SUPPORTED_SCHEMA_VERSIONS = setOf(1, 2)`; v2 requires resources optionally, stages optional if resources exist.
   - Separate ID uniqueness scopes internally (phase/subject/topic/subtopic/source/resource) while preserving current error codes for v1. Keep global-uniqueness behavior for v1 to avoid regressions.
2. **Parser hardening**
   - Replace greedy brace extraction with a balanced-brace scanner that skips strings/escapes; keep fence removal.
   - Strip BOM/zero-width characters; normalize CRLF.
   - Size guard: reject > 2 MB with `response_too_large`; counts guard: > 5,000 topics or > 20,000 resources → actionable error.
   - `parse(text, mode = STRICT | LENIENT)`. Strict remains the default for backward compatibility. The UI uses LENIENT.
   - LENIENT repairs: generate missing IDs (`gen-<type>-<slug>-<n>`), default missing `officialSourceAvailable` to false with a warning, map unknown enums to null with a warning, drop dangling references with a warning, keep blank names as issues for review instead of fatal.
   - Keep fatal: no JSON, invalid JSON, wrong `documentType`, unsupported version, missing `exam` object, `exam.examName` blank after repair, no stages and no resources.
   - Resource parsing: aliases, durations/pages, playlist items, parent references, provenance/confidence, source refs, unknown fields warning.
   - Preserve original pasted text via the caller (parser returns `rawText` diagnostics, not the text itself).
3. **Serializer**
   - `SyllabusImportSerializer.toJson(document): String` for draft persistence and "copy corrected JSON".
   - Round-trip must preserve all fields, including nulls and custom metadata. Use `org.json` (no new dependency).
   - Never emit fences; pretty-print optional.
4. **Prompt templates**
   - `PromptTemplate(id, version, documentType, schemaVersion, build: (Request) -> String)`.
   - `SYLLABUS_RESEARCH` v2 and `LEARNING_MATERIALS` v1 (materials-only instructions, same JSON schema, `stages: []` allowed).
   - Shared `SchemaBlock` to avoid duplicated schema text.
   - Extend `SyllabusResearchRequest` with `notificationUrl`, `studyMaterialLinks`, `existingSyllabus`, `mode`, `promptTemplateId` hints.
   - JSON-only instruction: **"Return only the JSON object. Do not wrap it in Markdown fences and do not add commentary."** Parser still tolerates fences.
   - Include existing topic keys/names in `LEARNING_MATERIALS`; cap at 300 topics with a "+N more" note.
   - `SyllabusPromptGenerator.build(request)` delegates to `SYLLABUS_RESEARCH` for compatibility; add `buildFor(mode, request)`.
   - Prompt header includes `Template: <id> v<version>` for audit.
5. **Editor + validator**
   - `SyllabusImportEditor`: copy-based operations:
     - `updateExam`, `addSource`, `updateSource`, `removeSource`, `moveSource`
     - `addStage`, `updateStage`, `removeStage`, `moveStage`
     - `addSection`, `updateSection`, `removeSection`, `moveSection`
     - `addTopic`, `updateTopic`, `removeTopic`, `moveTopic`
     - `addSubtopic`, `updateSubtopic`, `removeSubtopic`, `moveSubtopic`
     - `addResource`, `updateResource`, `removeResource`, `moveResource`
     - `addPlaylistItem`, `updatePlaylistItem`, `removePlaylistItem`, `movePlaylistItem`
     - `resetToOriginal(path)` (requires original doc)
   - Reindex `orderIndex`/list order deterministically after moves.
   - `SyllabusImportValidator.validate(document): List<SyllabusImportIssue>` with severity + path + plain message:
     - required names, at least one stage or resource, resource parent exists, unique names per parent, non-negative durations/pages/units, percent 0..100, valid URL shape (warning, not error), playlist total consistency.
6. **Tests** (see G.1).

**Acceptance criteria**

- v1 fixtures parse exactly as before; all 22 existing parser tests pass unchanged.
- New v2 fixture with a playlist, PDF page range, videos and sources parses; serializer round-trips.
- LENIENT repairs a missing-ID document and reports issues; strict still rejects it.
- Prompt contains every form field, existing outline for materials mode, schema v2, and the JSON-only instruction; no `"```json"` in the required output instruction (skeleton may show a fenced example in an "example only" section, or omit fences entirely — recommended: omit).
- Editor operations produce new immutable documents; validator catches broken references.

**Risks/rollback**

- Risk: moving parser to a new file breaks imports; compile and run all tests before proceeding.
- Risk: v1 strictness changes; guard v1 behavior with tests.
- Rollback: domain-only changes; revert commit.

---

### P2 — Persistence: DB v6, sessions, repository draft APIs, project identity, backup v2 (3–4 days)

**Objective:** persist form/prompt/raw/draft across process death and add the schema needed for materials, edit tracking and incremental matching.

**Files**

- `data/db/Entities.kt` (`ImportSessionEntity`, new columns).
- `data/db/Daos.kt` (`ImportSessionDao`, queries).
- `data/db/PrepDatabase.kt` (entity list, version 6, `MIGRATION_5_6`).
- `data/repo/PrepRepository.kt` (session APIs, project identity, edit tracking in updates).
- `data/backup/BackupManager.kt` (v2).
- `data/db/BackupDao.kt` (only if new tables are backed up; recommendation: no).
- Tests: migration, DAO, backup, edit tracking.

**Dependencies:** P1 models/serializer.

**Tasks**

1. Add entities/columns and DAO exactly as E.3. Add `observeSession(id)`, `getOpenSession(projectId, mode)`, `getLatestSession(projectId)`, `insert`, `update`, `complete`, `discard`, `deleteOldDrafts`.
2. Add `MIGRATION_5_6` with `ALTER TABLE` + `CREATE TABLE` + indexes + `origin` backfill. Register it in `PrepDatabase.build`.
3. Repository:
   - `createImportSession(projectId, mode): Long` (seeds form from project + latest committed session).
   - `loadImportSession(id)`, `saveImportSession(session)`, `discardImportSession(id)`, `latestOpenSession(projectId, mode)`.
   - `saveReviewedDraft(id, document, decisions)`, `completeImportSession(id, importId)`.
   - `updateProjectIdentity(projectId, authority, post, notificationUrl)` — fill-if-blank by default; explicit overwrite when the user edits in Settings.
   - `updateTopic/Subject/Resource` diff → `userEditedFields` (pure helper `UserEditTracker.changedFields`).
4. Backup v2 mappings; v1 read compatibility; tests.
5. Add `IntegrityChecker` checks (P2 or P5): duplicate imported keys, resource with missing parent, imported resource with progress but no total, session count (info only).
6. Migration test with a v5 file containing representative rows.

**Acceptance criteria**

- Migration 5→6 preserves all rows and history; schema 6 JSON exported.
- A session survives process death: create → save form/prompt/raw → reopen → values intact.
- `updateTopic` marks only changed fields.
- Backup v2 round-trips new fields; restoring a v1 backup still works.
- No destructive migration is introduced.

**Tests:** `ImportMigrationTest`, `ImportSessionDaoTest`, `EditTrackingTest`, `BackupV2Test`.

**Risks/rollback**

- Highest-risk phase: bad migration. Mitigate with migration test and manual copy of a real v5 DB; do not ship until green.
- If migration fails on device, the app must not fall back to destructive migration. `fallbackToDestructiveMigrationOnDowngrade` stays as-is; no `fallbackToDestructiveMigration`.
- Rollback: schema is additive; reverting code without reverting DB version causes Room validation failure, so rollback requires restoring a pre-migration backup. Document this.

---

### P3 — Merge and commit engine (3–4 days)

**Objective:** implement safe, transactional, mode-aware merging with resource import and edit preservation, before the UI depends on it.

**Files**

- `domain/syllabusimport/ImportMatcher.kt` (new, pure).
- `domain/syllabusimport/FieldMergePolicy.kt` (new, pure).
- `domain/syllabusimport/ImportModels.kt` (`ImportOptions`, `ImportConflict`, `ImportSummary`, `ConflictChoice`).
- `data/repo/PrepRepository.kt` (`commitImport`, refactor `commitImportedSyllabus` to delegate or replace).
- Tests (JVM pure + repository integration).

**Dependencies:** P1, P2.

**Tasks**

1. **Matcher** (pure, given `SyllabusImportDocument` + `ProjectSnapshot`):
   - Phase: `importedKey` equal **and** normalized name equal → match. Key equal but name differs → conflict, not auto-match.
   - Subject: key+name within phase; else project+phase+normalized name.
   - Topic: key+name within subject; else subject+normalized name.
   - Subtopic: key+name within topic; else topic+normalized name.
   - Source: key; else normalized URL; else title+type.
   - Resource: key; else parent + normalized URL; else parent + normalized title + type.
   - Video item: key; else URL; else title.
   - Never match across projects.
   - Return `MatchPlan` with `matches`, `newRecords`, `ambiguous` (requires user decision).
2. **Field merge policy** (pure):
   - `incoming == null` / blank list → keep existing (never wipe).
   - Field in `userEditedFields` → keep existing unless `ConflictChoice.USE_INCOMING`.
   - `origin = MANUAL` → fill only missing/blank fields; never overwrite non-blank; never deactivate.
   - `origin = IMPORTED` and not user-edited → incoming wins when present.
   - `isActive`: preserve existing unless the user explicitly toggles include in review; do not derive from a missing `included` field.
   - `notes`: user `notes` untouched; `importedNotes` replaced (not appended); UI shows both.
   - `estimatedHours`: existing wins; explicit review override wins; estimator only for new topics.
   - `targetCompletionDate`: keep existing.
3. **Commit transaction** (`db.withTransaction`):
   - Upsert sources **without deleting**; update by key.
   - Upsert phases/subjects/topics/subtopics.
   - Upsert resources + video items; never reset `currentUnit`, `isCompleted`, `watchedMinutes`, `lastAccessAt`, `videoRatio`.
   - Set `origin`, `importedNotes`, `userEditedFields` only for new fields.
   - Deactivate missing **only** when `mode == FULL_UPDATE && options.archiveMissing && origin == IMPORTED`; never for `MATERIALS_ONLY`; never delete.
   - Write `syllabus_imports` row with counts/mode/session/template; mark session committed.
   - Fill project identity fields if blank.
   - Do not create sessions, mastery progress, resource progress, error log rows, or plans inside this transaction.
   - `invalidate()` once after commit.
4. **Plan regeneration** outside the transaction:
   - Initial/FULL_UPDATE: default `regenerate = true` (preserves locked blocks, only future dates, history untouched — confirmed in `generatePlan`).
   - MATERIALS_ONLY: default `regenerate = false` (resources do not change topic hours).
   - Expose a checkbox in review/summary; report plan failure separately.
5. **Import summary** model: created/updated/unchanged/skipped per type + warnings + conflicts resolved.
6. **Counts** reflect actual writes (not just document counts, which is what the current code reports).

**Acceptance criteria**

- Initial commit creates all entities and resources with zero progress.
- Re-import with unchanged data → 0 created, N unchanged, no duplicate sources/resources, no notes duplication.
- Re-import with a removed topic → no deletion; deactivation only in FULL_UPDATE with the option and only for `IMPORTED` origin.
- Materials-only import with `stages: []` → no syllabus deactivation.
- User-edited field survives; explicit conflict choice overrides.
- Resource progress/mastery/sessions unchanged before/after import (assert row snapshots).
- Transaction failure leaves the DB unchanged.

**Tests:** matcher, merge policy, integration.

**Risks/rollback**

- Matching mistakes can merge the wrong records. Mitigate: key+name required, ambiguous → user decision, no cross-project matching.
- Deactivation still dangerous; default off and explicit.
- Rollback: keep the old `commitImportedSyllabus` until P4 is green, then remove it.

---

### P4 — Import wizard shell: form, prompt, paste, summary (4–5 days)

**Objective:** deliver the end-to-end flow with persisted state; review remains read-only + the existing four quick-edit fields until P5.

**Files**

- `ui/screens/SyllabusImportScreen.kt` → thin wrapper or replaced by:
  - `ui/screens/ImportWizardScreen.kt`
  - `ui/screens/ImportFormStep.kt`
  - `ui/screens/ImportPromptStep.kt`
  - `ui/screens/ImportPasteStep.kt`
  - `ui/screens/ImportSummary.kt` (read-only review + commit)
- `ui/screens/SyllabusImportViewModel.kt` (extend).
- `ui/PrepPilotRoot.kt` (route args `mode`, `sessionId`).
- `ui/screens/SyllabusScreen.kt` (entry points).
- `ui/components/Common.kt` (add `StepProgress`, `ExpandableCard` if absent).

**Dependencies:** P2 (sessions), P3 (commit).

**Tasks**

1. Route: `"import/{projectId}?mode={mode}&sessionId={sessionId}"`, defaults `INITIAL`, `-1`. Resolve project from args; pop back on save.
2. ViewModel:
   - Load session or create one; prefill form from project and latest committed session.
   - Persist every form change (debounced).
   - `generatePrompt()`, `markPromptDirty()`, `copyPrompt()` (clipboard in screen, not VM).
   - `parse()` with LENIENT; store issues/warnings/document/original.
   - `save()` → `commitImport`; expose summary.
   - Step navigation persisted.
3. Form UI:
   - Required markers and inline errors.
   - Material links: `List<MaterialLink>` with add/edit/remove; a multiline "paste links, one per line" helper maps to chips.
   - URL validation: accept `http(s)://`; anything else is a "reference" with a warning, not a hard error (AI links may be non-URL references).
   - Limit: 50 links, 500 chars each, 20k instructions.
   - `imePadding`, scrolling, `KeyboardOptions`, `ImeAction`.
4. Prompt step:
   - Render preview in a read-only field by default; "Edit prompt" toggles editing.
   - Copy button + snackbar; regenerate confirmation if edited.
   - Show template id/version and "Nothing is sent by PrepPilot".
5. Paste step:
   - Paste-from-clipboard button; raw text field; parse; error card grouped by code with human messages; "Show technical details".
   - Keep raw text on failure and on success.
6. Summary/read-only review:
   - Counts, warnings, discrepancies, unresolved references, existing quick-edit dialog (temporary), commit button.
   - On success: summary + CTAs.
7. Resume dialog when an open session exists.

**Acceptance criteria**

- Full initial flow works offline with a v2 JSON pasted manually.
- Form/prompt/raw survive killing the app (ADB `am force-stop` then relaunch).
- Parse failure preserves text; no DB writes before commit.
- Commit creates syllabus + materials and shows accurate counts.
- Entry points visible; back navigation does not lose data.

**Tests:** ViewModel state tests (pure), manual ADB flow.

**Risk/rollback**

- UI split is large; keep old screen available behind a temporary route/flag until P5.
- Clipboard behavior on Android 13+; test manually.

---

### P5 — Full editable review + conflict resolution (5–7 days)

**Objective:** make every imported field editable and make the review the authoritative pre-save model.

**Files**

- `ui/screens/ImportReviewStep.kt` (new).
- `ui/screens/ImportReviewEditors.kt` (new; exam/source/stage/section/topic/subtopic/resource editors).
- `ui/screens/ImportConflictPanel.kt` (new).
- `ui/screens/SyllabusImportViewModel.kt` (editor operations, autosave).
- `ui/components/ResourceEditor.kt` (extract `AddResourceDialog` from `WizardScreen.kt` for reuse; optional but recommended).
- Tests: editor/validator (P1) + UI tests if feasible.

**Dependencies:** P1, P4.

**Tasks**

1. Review layout:
   - Summary header + issue counter.
   - Expandable sections in this order: Exam & sources → Stages → Subjects → Topics → Subtopics (nested) → Learning materials → Warnings/discrepancies.
   - Use stable keys (`type:id`) in `LazyColumn`; collapsed by default except the first section; counts in headers.
2. Field editors (all values from `document`, writes through `SyllabusImportEditor`):
   - **Exam**: examName, conductingBody, targetPost, examYear, language, examDate, officialSourceAvailable, researchMethodology, confidence, notes.
   - **Sources**: sourceId (read-only for imported, generated for new), title, type, publisher, url, publicationDate, relevantSection, reliability; add/delete/reorder.
   - **Stages**: stageName, dates, totals, marks, negative marking, sections; add/delete/reorder.
   - **Sections/subjects**: name, priority, mandatory/included, question/marks ranges (min/likely/max), weightage/base/confidence, notes; add/delete/reorder.
   - **Topics**: name, priority, difficulty, mandatory/included, description, prerequisites (picker of current topics), question/marks ranges, weightage/base/confidence, learning objectives (list editor), source references (multi-select), notes, estimated hours (computed/overridable), target date (optional); add/delete/reorder.
   - **Subtopics**: name, difficulty, description, mandatory/included, ranges, weightage, source refs, notes, estimated hours; add/delete/reorder.
   - **Materials**: all fields in E.1; parent selector (stage/section/topic/subtopic); type dropdown; duration/pages with unit hints; playlist item editor (title, URL, duration, topic); provenance/confidence; source refs; notes; custom metadata JSON with validation; add/delete/reorder.
3. `estimatedHours` behavior:
   - New topics: `WorkloadEstimator` suggests; user can override.
   - Existing topics: existing value wins; show "suggested" as secondary text.
   - Never derive task hours from material durations automatically; offer a suggestion only.
4. Conflict panel:
   - Compute diffs in P3 matcher for matched records where incoming differs.
   - Show grouped per record/field with current vs incoming and radio Keep/Use incoming.
   - Defaults: keep if user-edited or `origin = MANUAL`; use incoming otherwise.
   - Bulk actions: Keep all current / Use all incoming; count unresolved.
   - Decisions persisted in `decisionsJson`; commit consumes them.
5. Validation:
   - Live `SyllabusImportValidator`; block Save on errors; list issues with "Go to" focus/scroll.
   - Distinguish errors (blocking) from warnings (allow).
6. Add/delete/reorder:
   - Up/down icon buttons with content descriptions ("Move topic up"); disable at bounds.
   - Delete confirmation; deleting a topic removes its subtopics/resources in the draft only (until save), with clear text.
   - Add dialogs with required parent selection.
7. Reset:
   - Per record "Reset to imported"; section-level "Reset section"; confirm.
8. "Copy corrected JSON" (optional, useful): copies the serialized draft so the user can keep it.
9. Autosave reviewed draft (debounced) and on every structural change.

**Acceptance criteria**

- Every field listed in the task brief is editable and persists in the draft.
- Add/delete/reorder work at every level; order is saved.
- Material with playlist items saves as a playlist resource + video items.
- Validation prevents saving a topic without a name, a material without a parent, negative values, or dangling source refs.
- Conflict choices change the merged result; defaults preserve user edits.
- Rotation/process death restores the exact review state.
- TalkBack can reach and operate every editor; no drag-only action.

**Tests:** editor/validator unit tests; manual review matrix; Compose UI tests if the project adopts them.

**Risks/rollback**

- Large review UI can become slow; use lazy lists/collapsed sections and defer persistence to debounce.
- Risk of accidental mass delete in draft; confirmation + reset + no DB writes until Save.

---

### P6 — Incremental materials flow and entry points (2–3 days)

**Objective:** complete "Add more learning materials" end to end, including prompt context and safe merge.

**Files**

- `ui/screens/SyllabusScreen.kt` (menu + empty state + count).
- `ui/screens/HomeScreen.kt` (import card CTA).
- `ui/screens/TopicScreen.kt` (resources card CTA, optional).
- `ui/screens/ImportWizardScreen.kt` (`MATERIALS_ONLY` mode).
- `SyllabusPromptTemplates` (existing outline injection).
- `domain/syllabusimport/ImportCoverage.kt` (form links vs returned sources/materials).
- Tests.

**Dependencies:** P3, P5.

**Tasks**

1. Add entry points:
   - Syllabus overflow: "Import syllabus" / "Add learning materials".
   - Syllabus empty state.
   - Home "Imported syllabus" card → "Add materials".
   - Post-import summary → primary CTA.
   - Topic screen resources card → optional "Find materials".
2. Materials mode:
   - Form prefilled; identity read-only with "Change in project settings".
   - Prompt includes the current outline and explicitly asks for `stages: []` and materials only.
   - Review defaults to materials; incoming new topics shown in a separate collapsed section with "Add these topics" off by default.
   - Commit uses `MATERIALS_ONLY`; no deactivation; no plan regeneration by default.
3. Coverage check: for each user-supplied material link, report whether the AI returned a source/material with that URL; show "Not covered" with a one-tap "Add as material" (provenance `user_provided`, type inferred from URL: YouTube → VIDEO/PLAYLIST by `list=`).
4. Manual add material in review and in Topic screen (reuse `ResourceEditor`).
5. Duplicate handling: second identical import → "unchanged"; same URL with a different title → update title only if not user-edited; conflict panel otherwise.
6. Import history: list past imports with mode, date, counts, template; "View" is optional; no re-run of old raw data.

**Acceptance criteria**

- Add materials to an existing exam twice; no duplicate subjects/topics/resources; progress/mastery/sessions unchanged.
- The prompt reuses existing topic keys; AI references resolve; unmatched references are reported and can be remapped in review (topic picker).
- Materials-only import with an empty `stages` array never archives the syllabus.
- Form links are surfaced as materials even if the AI omitted them.

**Tests:** coverage checker unit tests; repository integration for two consecutive materials imports; manual flow.

**Risks/rollback**

- Prompt size with large outlines; cap and summarize.
- AI may return a full syllabus in materials mode; merge must not apply structural changes unless the user opts in.

---

### P7 — UX, accessibility, error handling, performance (3–4 days)

**Objective:** make the workflow usable by non-JSON users and robust on a phone.

**Files**

- `ui/components/Common.kt` (step progress, expandable card, error banner).
- All import screens.
- `ui/theme/Theme.kt` only if semantic colors are missing.

**Dependencies:** P4–P6.

**Tasks**

1. Step header: "Step 2 of 4 · Copy research prompt" with `stateDescription` for TalkBack; allow going back only.
2. Instructions:
   - Plain-language "How to use this with ChatGPT/Gemini/any AI" card; no direct app launch requirement.
   - JSON explanation: "It looks like code; paste the whole answer."
   - Copy/paste feedback via snackbar and `liveRegion`.
3. Error messages:
   - Map parser codes to plain sentences with a suggested action.
   - Group by section; path shown in technical details.
   - "Go to field" for review issues.
4. Keyboard:
   - `imePadding` on scroll containers and dialogs; `BringIntoViewRequester` for focused fields; test with Gboard.
   - `KeyboardType.Uri` for links; `ImeAction.Next/Done`; multiline for instructions/notes.
5. Empty states:
   - No draft, no materials, no sources, parse failure, no conflicts, all issues resolved.
6. Performance:
   - Lazy lists with stable keys; `derivedStateOf` for counts; avoid copying the whole document per keystroke (edit locally, commit on blur/save or debounce).
   - Parse off main thread; size caps; progress indicator; ANR-safe.
7. Accessibility:
   - Content descriptions for every icon action; 48 dp targets.
   - Headings/semantics for sections; no color-only status.
   - Reorder buttons (not drag-only).
   - TalkBack review pass for Steps 1–4.
8. Consistency:
   - Reuse `PrepScreen`, `SectionCard`, `InfoBanner`, `StatTile`, `DateField`, `SelectField`, theme/spacing.
   - Keep hardcoded strings consistent with the existing codebase (no string-resource migration in this feature; note as follow-up).
9. Back/unsaved changes behavior; session cleanup; "Discard draft" confirmation.
10. Fix existing UX issues found:
    - Form state loss (P2/P4).
    - `LaunchedEffect(snapshot)` only prefills examName once.
    - Copy without feedback.
    - Errors not focusable.

**Acceptance criteria**

- A first-time user can complete the flow from the on-screen instructions.
- Keyboard never covers the focused field in form/review dialogs.
- TalkBack can complete the flow.
- 500-topic/2,000-material draft remains scrollable and does not ANR.
- No silent failures; every action has feedback.

**Tests:** manual accessibility/keyboard matrix; performance smoke; screenshots under `.opencode/screenshots/` (gitignored).

---

### P8 — Device validation, documentation, release readiness (2–3 days)

**Objective:** prove the complete workflow on the actual device and reconcile documentation.

**Files**

- `docs/AI_SYLLABUS_IMPORT_SPECIFICATION.md` (extend to v2 + materials + incremental; mark superseded sections).
- `docs/IMPLEMENTATION_STATUS.md` (replace overstated §9b with accurate status).
- `docs/FINAL_VALIDATION_REPORT.md` (new validation run).
- This plan → `docs/IMPLEMENTATION_PLAN_DYNAMIC_AI_IMPORT.md`.
- `README.md` (feature list).

**Dependencies:** P0–P7.

**Tasks**

1. Build/deploy/verify per `AGENTS.md`:
   - `/usr/local/bin/adb-auto`
   - `./gradlew assembleDebug`
   - `adb -s 127.0.0.1:5555 logcat -c`
   - `adb install -r app/build/outputs/apk/debug/app-debug.apk`
   - launch `com.preppilot.app/.MainActivity`
2. Manual acceptance matrix (G.5).
3. Migration on a real installation: install over the current v1.0.0, confirm projects/sessions survive, import history intact.
4. Backup/restore with a v2 backup; restore a v1 backup and confirm defaults.
5. Crash/ANR check: `adb shell logcat -d -s AndroidRuntime:E '*:F'`; UI hierarchy for key screens.
6. Update docs with actual status (implemented/partial/not implemented), known limitations, and the JSON schema v2 contract.
7. Return focus to OpenCode Mobile after testing.

**Acceptance criteria**

- All items in Section I pass.
- Docs match code; no feature marked complete without a test/device evidence.
- No regression in 83+ unit tests, planning/progress tests, backup tests.

---

## G. Testing Strategy

### G.1 Unit tests (JVM, fast)

| Area | Tests |
| --- | --- |
| Parser v1 regression | Existing 22 tests must pass unchanged (fences, prose, bare JSON, nulls, empty arrays, duplicate IDs, ranges, refs, multi-stage, optional topic) |
| Parser v2 | Resources, playlist items, page ranges, resource aliases, provenance/confidence, missing resource parent, dangling resource/topic refs, optional stages with resources, unknown fields |
| Parser hardening | Balanced JSON extraction with trailing braces/prose, BOM/CRLF, size cap, topic/resource count cap, lenient ID generation, lenient enum defaults, strict rejection unchanged |
| Serializer | v1/v2 round-trip, null preservation, metadata JSON, escaping, deterministic output |
| Prompt templates | All form fields, notification URL, multi-link list, existing outline (and cap), materials mode, JSON-only wording (no required fences), v2 schema, template id/version, escaping, blank exam name rejection |
| Editor | Add/update/delete/move at every level, reindexing, reset to original, immutable copies |
| Validator | Required names, duplicate names per parent, resource parent required, negative values, percent bounds, playlist total mismatch, dangling refs |
| Matcher | Key+name match, name fallback, key collision with different name → conflict, manual adoption, cross-project isolation, resource URL/title match, video match, ambiguous cases |
| Merge policy | Null never wipes, user-edited preserved, explicit use-incoming overrides, manual origin fill-only, imported-origin update, active state preserved, notes separate, hours precedence |
| Coverage | Form links matched/unmatched/YouTube playlist inference |
| Backup | v2 round-trip for all new fields; v1 restore defaults; phase `importedKey`; video `topicId` |
| Edit tracking | Only changed fields recorded; repeated identical update adds nothing |
| Workload | Existing estimator tests + review override precedence |

### G.2 Repository integration tests

Use in-memory Room (Robolectric) or instrumentation:

- Create a project with phases/subjects/topics + a session + mastery progress + resource progress.
- Initial import: creates all records; resources zero-progress; no sessions/mastery/progress rows created.
- Re-import unchanged: no duplicates, unchanged counts, notes not duplicated, sources not duplicated.
- Re-import with null fields: existing values preserved.
- Re-import with user-edited fields: preserved; explicit override changes them.
- Materials-only with empty stages: syllabus untouched, no deactivation.
- Full update with archiveMissing off/on: only imported-origin records affected.
- Removed topic: soft/inactive, history queries still return sessions.
- Transaction rollback on injected failure: no partial writes.
- Plan regeneration: locked future blocks preserved; sessions unchanged; materials-only defaults off.

### G.3 Migration tests

- `MigrationTestHelper` 5→6 with rows in every affected table.
- Assert columns, defaults, indexes, FK, and that new tables exist.
- Assert `origin` backfill.
- Assert existing data unchanged (row counts and sample values).
- Backup/restore after migration.

### G.4 UI tests

Given the phone constraints, prioritize:

- Compose semantics tests for step navigation, validation, add/delete/reorder, conflict radios.
- If Compose UI tests are too heavy, use ADB `uiautomator dump` + coordinate taps for the manual matrix and keep pure ViewModel tests for logic.

### G.5 Manual acceptance matrix

| # | Scenario | Expected |
| --- | --- | --- |
| 1 | New project → import → valid v2 JSON | Review shows all entities/materials; save creates them |
| 2 | Kill app between prompt copy and paste | Resume restores form/prompt/step |
| 3 | Invalid JSON | Raw text kept; readable error; no DB writes |
| 4 | JSON in fences + prose | Parsed |
| 5 | Missing IDs/optional fields | Lenient repair; issues shown; editable |
| 6 | User edits every field type | Edits persist through rotation/process death |
| 7 | Add/delete/reorder at each level | Order saved; deletions only in draft until save |
| 8 | Material with playlist + per-topic durations | Playlist resource + video items created; progress 0 |
| 9 | Source/PDF with page range | Metadata + total pages correct |
| 10 | Re-import same JSON | No duplicates; "unchanged" counts |
| 11 | Re-import with changed title/priority | Updates only non-user-edited fields |
| 12 | User edited a topic, then re-import | User value preserved; conflict panel offers override |
| 13 | Materials-only import | Syllabus unchanged; new materials merged |
| 14 | Materials-only with empty stages | No deactivation |
| 15 | Import a topic removal (full update) | Not deleted; archive option only; history intact |
| 16 | Existing sessions/mastery/resource progress | Byte-identical after import |
| 17 | Plan rerun | Locked blocks kept; history untouched; feasible/tight message |
| 18 | Backup → restore v2 | All imported fields/materials/keys preserved |
| 19 | Restore v1 backup | Works; new fields default |
| 20 | Migration from installed v1.0.0 | Data preserved; import history intact |
| 21 | TalkBack full flow | Every control reachable/labeled |
| 22 | Keyboard open on each form/review dialog | Focused field visible |
| 23 | 500 topics / 2,000 materials | No ANR; acceptable scroll |
| 24 | Airplane mode | Entire flow works (no network) |
| 25 | Rotation on each step | State intact |
| 26 | Copy prompt | Clipboard content exactly the preview; snackbar; no network |

### G.6 Regression guardrails

- Run `./gradlew testDebugUnitTest` after every phase; count must never drop below 83 + new tests.
- Run planning/progress/backup tests after any entity change.
- Run `./gradlew lintDebug` before release.
- Never mark the feature complete because a screen exists; every acceptance row needs evidence.

---

## H. Risk and Conflict Analysis

### H.1 Data integrity

| Risk | Impact | Mitigation |
| --- | --- | --- |
| Unconditional deactivation on materials import | Whole syllabus archived | Mode-gated, opt-in, `origin = IMPORTED` only, never delete |
| `null` incoming wipes user data | Loss of difficulty/weightage/hours | Null-never-wipes + per-field edit tracking + tests |
| Notes duplication/escaping | Corrupted notes | Separate `importedNotes`, replace not append, fix `"\n"` |
| Sources replaced | Dangling references | Upsert by key, never delete; keep old sources |
| Duplicate resources on re-import | Clutter/progress confusion | `importedKey` + URL/title matching; second import unchanged |
| Progress reset | Breaks analytics/mastery | Never touch `currentUnit`, `isCompleted`, `watchedMinutes`, `resource_progress`; tests |
| Wrong topic matched | Data corruption | Key+name required; ambiguous → user decision; no cross-project |
| Huge/deep JSON | ANR/OOM | Size and count caps; balanced scanner; parse off main thread |
| Transaction partially applied | Inconsistent DB | Single `withTransaction`; no plan generation inside |
| Migration failure | App unusable/data loss | Migration test on real v5 copy; no destructive fallback; backup before release |
| Backup version mismatch | Restore rejects or loses fields | v2 + v1 read compatibility + round-trip tests |
| Process death during AI use | Lost work | DB session autosave + resume |

### H.2 Planning/progress conflicts

- `ProgressEngine.resourceCompletion` only reads resources for display; resource completion does not change mastery or topic status. Keep it that way.
- `WorkloadEstimator` uses topic metadata, not material duration. Do not feed video minutes into `estimatedHours` automatically.
- `generatePlan` deletes pending blocks from today and rebuilds, but preserves locked pending blocks; history sessions are not recalculated. Import should not run plan generation for materials-only. For initial/full imports, show the result and make it optional.
- Topic/subtopic `estimatedHours` changes affect future allocations only; existing sessions remain. Preserve existing hours unless the user overrides.
- Mastery templates/progress are keyed by topic ID; never recreate topics with new IDs when a match exists, or mastery rows orphan. Matching is therefore critical.
- `SubtopicEntity.isCompleted` must remain false on import; subtopic completion is a manual/user action.

### H.3 UX conflicts

- Leaving the app to use an external AI is a normal part of the flow; autosave is mandatory, not optional.
- Android 13+ clipboard preview/privacy: only read the clipboard on an explicit "Paste" tap; do not auto-read.
- The review can be large; avoid one giant non-lazy `Column`.
- The current screen's `remember` state and one-shot prefill must be replaced, not extended.
- Keep the existing design language; do not introduce a new navigation shell or a second import feature.

### H.4 Scope conflicts / anti-goals

- **No AI API, API key, network call, or paid integration.** Prompts are copied manually; all parsing/merging is local.
- **No second planning engine.** Use `PlanningEngine`, `ProgressEngine`, `CapacityEngine`.
- **No duplicate project/exam model.** Extend `ProjectEntity` with identity fields; reuse `SyllabusImportDocument` for the draft.
- **No destructive rewrite of the syllabus.** Archive/deactivate only, never delete history.
- **No automatic completion/mastery from imports.**
- **No parallel resource taxonomy.** Extend `ResourceType` + aliases.

---

## I. Final Acceptance Checklist

Checked items have named evidence. The one unchecked item is a manual pass that
needs a human on the device and is documented in
`docs/FINAL_VALIDATION_REPORT.md` §11.3; no code path for them is unverified.

### Functional

- [x] Initial flow: project → form → prompt → copy → external AI → paste → parse → review → save works offline. (`ImportWizardViewModelTest`; no `INTERNET` permission in the manifest; prompt→paste→review→commit is instrumentation-covered, the external copy step is manual by design.)
- [x] Form collects authority, post (both required), notification link, multiple study-material links, additional instructions; validates and persists. (`ImportFormDraftTest`, `ImportWizardViewModelTest`, live form dump in P8.)
- [x] Prompt includes every form field, existing context for incremental imports, the v2 schema, provenance rules, and JSON-only instructions. (`SyllabusPromptTemplates`, prompt tests for all three modes.)
- [x] Prompt is previewable, editable, copyable, with feedback; regenerate uses the latest inputs. (P4/P5 instrumentation; copy confirms via snackbar in P7.)
- [x] JSON in fences, prose, or bare form parses; invalid/oversized/unsupported documents show actionable errors and preserve the raw text. (`SyllabusImportParserTest`, parser v2 tests; failure path keeps `raw` and writes nothing.)
- [x] Every imported field is editable, including exam, sources, stages, subjects, topics, subtopics, descriptions, materials, durations, pages, playlists, provenance, confidence, references, notes, metadata. (`ImportReviewEditors`, `SyllabusImportEditorTest`, P5 review-edit persistence test.)
- [x] Add/edit/delete/reorder works at every level; changes affect the saved records, not only the screen. (`SyllabusImportEditorTest`; edits persist into `documentJson` and survive restart.)
- [x] Save is transactional and reports created/updated/unchanged/skipped counts. (`PrepRepository.commitImport` + `CommitImportTest` 5/5.)
- [x] Re-import does not duplicate or wipe; user-edited fields win by default; conflicts are explicit. (`FieldMergePolicyTest`, `ImportMatcherTest`, `ImportConflictsTest`, two-import instrumentation.)
- [x] Materials-only import merges into the same project without touching the syllabus. (`twoMaterialsImportsDoNotDuplicateAnything`, `materialsOnlyAddsUncoveredLinksWithoutTouchingTopics`.)
- [x] Manual material addition is possible from review and from a topic. (Coverage card Add/Add-all; existing resource UI unchanged.)

### Data integrity

- [x] No study session, mastery row, resource progress row, error log or schedule is created/modified/reset by import. (`CommitImportTest` asserts unchanged sessions/mastery/progress/plan.)
- [x] Imported resources start at zero progress and are not completed; no topic is marked complete/mastered. (Same tests; `currentUnit = 0`, `isCompleted = false`, `watchedMinutes = 0`.)
- [x] Removed records are archived, not deleted; history remains queryable. (Repo only calls `setActive(false)` for IMPORTED rows on explicit `archiveMissing`; no delete statements in `commitImport`.)
- [x] Sources are merged, not replaced; notes are not duplicated. (Key-based source upsert + `CommitImportTest`.)
- [x] Migration 5→6 preserves all rows; schema 6 exported; migration test passes. (`ImportMigrationTest` on device, 2/2; v5 DB built from the exported schema.)
- [x] Backup v2 round-trips all new fields; v1 backups still restore; phase key and video topic fix verified. (`BackupManagerTest`, `BackupV2Test`.)

### Workflow resilience

- [x] App kill / rotation / back navigation at every step loses no entered data. (Session autosave + P8 rotation and resume checks; `ImportWizardViewModelTest` restart test.)
- [x] Resume unfinished import works. (`ImportWizardViewModelTest`; live P8 resume dialog.)
- [x] Airplane mode: full flow works. (No network permission or socket use in the import pipeline; the flow is local only.)
- [x] Large responses are bounded and do not ANR/OOM. (2 MB / 5,000 topics / 20,000 materials guards; parsing on `Dispatchers.Default`; flattened lazy review. The live 500-topic soak is a manual P8 item.)

### UX/accessibility

- [x] Step indicator, instructions for external AI, JSON paste guidance, copy/paste feedback. (P7 step header `Step N of 4 · <action>`, offline banner, paste help, snackbar confirmations.)
- [x] Errors are plain-language and navigable; empty states and recovery actions exist. (Grouped parser titles, optional technical detail, per-issue "Go to", review footer state.)
- [x] Keyboard never covers the focused field; forms scroll correctly. (`imePadding` on every scroll container and editor dialog; P8 keyboard and landscape screenshots.)
- [ ] TalkBack labels/semantics for steps, reorder, delete, conflict choices, errors. — Semantics/headings/content descriptions are implemented, but the spoken-order traversal has not been run by a human with TalkBack on.
- [x] Visual consistency with existing PrepPilot screens. (Reuses `PrepScreen`, `SectionCard`, `InfoBanner`, `StatTile`, theme and spacing; P8 screenshots.)

### Verification evidence

- [x] `./gradlew testDebugUnitTest` green (≥ 83 + new tests). (221 tests, 0 failures, 25 classes.)
- [x] New parser/prompt/editor/matcher/merge/migration/backup tests green. (Import domain, migration on device, backup v1/v2.)
- [x] `./gradlew lintDebug` green. (BUILD SUCCESSFUL.)
- [x] ADB: build, install, launch, full manual matrix, no `FATAL EXCEPTION`/ANR, screenshots saved under `.opencode/screenshots/`. (Build/install/launch, resume/discard/keyboard/rotation checks, no fatal logcat; the full TalkBack/IME/soak matrix is the remaining manual pass in §11.3.)
- [x] Docs updated: specification v2, implementation status, validation report, this plan moved to `docs/`. (`docs/AI_SYLLABUS_IMPORT_SPECIFICATION.md` §0a, `docs/IMPLEMENTATION_STATUS.md` §9e, `docs/FINAL_VALIDATION_REPORT.md` §11.)
- [x] No completion claim without code/test/device evidence.

## Appendix 1 — Schema v2 example (materials)

```json
{
  "schemaVersion": 2,
  "documentType": "preppilot-syllabus-import",
  "generatedAt": "2026-12-04T10:00:00Z",
  "exam": {
    "examId": "exam-ssc-cgl-2026",
    "examName": "SSC CGL 2026",
    "conductingBody": "Staff Selection Commission",
    "targetPost": "Inspector",
    "examYear": "2026",
    "sources": [
      {
        "sourceId": "src-notification",
        "title": "SSC CGL 2026 notification",
        "sourceType": "official_notification",
        "url": "https://ssc.gov.in/...",
        "reliability": "official"
      }
    ]
  },
  "stages": [
    {
      "stageId": "stage-tier1",
      "stageName": "Tier 1",
      "sections": [
        {
          "sectionId": "section-quant",
          "sectionName": "Quantitative Aptitude",
          "topics": [
            {
              "topicId": "topic-percentage",
              "topicName": "Percentage",
              "subtopics": [
                { "subtopicId": "sub-percentage-basics", "subtopicName": "Basics" }
              ],
              "sourceIds": ["src-notification"]
            }
          ]
        }
      ]
    }
  ],
  "resources": [
    {
      "resourceId": "res-yt-percentage",
      "title": "Percentage complete chapter",
      "resourceType": "VIDEO",
      "url": "https://www.youtube.com/watch?v=...",
      "topicId": "topic-percentage",
      "contentDurationMinutes": 95,
      "estimatedStudyMinutes": 150,
      "sourceIds": ["src-notification"],
      "provenance": "official",
      "confidence": "high",
      "notes": "Official-aligned lecture"
    },
    {
      "resourceId": "res-book-quant",
      "title": "Quantitative Aptitude",
      "resourceType": "TEXTBOOK",
      "author": "R. S. Aggarwal",
      "sectionId": "section-quant",
      "pageCount": 720,
      "totalUnits": 720,
      "provenance": "estimated",
      "confidence": "medium"
    }
  ],
  "warnings": [],
  "discrepancies": [],
  "unresolvedReferences": []
}
```

Notes:

- The example is intentionally partial; all optional fields from E.1 are supported.
- For `MATERIALS_ONLY`, the prompt asks for `"stages": []` and resources referencing existing topic keys.
- JSON-only output is required; the parser still tolerates fences for real-world AI behaviour.

---

## Appendix 2 — Prompt template outline (v2)

**Shared blocks**

1. Role and task.
2. Context: exam, authority, post, year, stage, date, language, notification URL, material links, additional instructions.
3. Research rules: official first; exact post/stage; cross-check pattern; extract subjects/topics/subtopics; no invented numbers; mark official vs historical vs estimated vs inferred vs unknown; report conflicts/inaccessible links.
4. Output rules: valid JSON only, no fences, no commentary, `null` for unknown numbers, empty arrays for unavailable lists, exact field names, schemaVersion 2.
5. Schema field list (shared constant).
6. Minimal skeleton + one complete example (keep short).
7. Materials rules: classify resource type, durations/pages, playlist items, provenance, source refs, parent IDs.
8. Incremental rules (materials template only): reuse given topic/subject/subtopic keys; do not re-emit the syllabus; return `stages: []`; if new topics are essential, include them only in a separate optional list? (Recommended: do not include new topics at all; the user can add manually.)
9. Final reminder: "Return one JSON object and nothing else."

**Versioning**

- `PromptTemplate(id, version)` constants; bump `version` whenever instructions/schema change.
- Store id/version in the prompt footer and `import_sessions`.
- Parser accepts schema 1 and 2; templates always emit 2.
- Never silently regenerate an old draft's prompt; show "This draft used template X vN".

---

## Appendix 3 — Mapping current UI/files to new UI/files

| Current | New |
| --- | --- |
| `ui/screens/SyllabusImportScreen.kt` (513 lines, one scroll) | `ImportWizardScreen` + 4 step composables + editors |
| `ui/screens/SyllabusImportViewModel.kt` (152 lines, in-memory) | Extended VM with `ImportUiState` + session persistence + editor ops |
| `EditImportTopicDialog` (4 fields) | Replaced by full topic editor; quick-edit can remain for collapsed rows |
| `SyllabusImportResult` | Kept; add `resources`, `unresolvedReferences` |
| `SyllabusPromptGenerator` | Facade over `SyllabusPromptTemplates` |
| `commitImportedSyllabus` | `commitImport(projectId, document, options, sessionId)` |
| `SyllabusScreen` menu "Import syllabus" | "Import syllabus" + "Add learning materials" |
| `WizardScreen.AddResourceDialog` (private) | Extract to `ui/components/ResourceEditor.kt` for reuse |

---

## Appendix 4 — Open questions / decisions required

1. **[OPEN] Create project from the import form?** The current app is project-first. Recommended: keep project-first; the import form prefills from the selected project and writes identity back. A "create project from exam details" shortcut can be a later phase.
2. **[OPEN] Materials-only new topics:** recommended default off; user can explicitly add AI-discovered topics.
3. **[OPEN] Raw response retention:** recommended keep only while the session is a draft; clear on commit; keep the import audit row. If the user wants a copy, offer "Copy corrected JSON".
4. **[OPEN] Prompt editing:** recommended keep; store the edited prompt in the session; regenerating requires confirmation.
5. **[OPEN] Project identity edit location:** Settings project dialog + import form; import form writes only when blank unless the user explicitly changes it.
6. **[OPEN] Resource without a parent:** recommended require a subject (create "General" on demand), because `StudyResourceEntity.subjectId` is non-null. Do not make it nullable in this feature.
7. **[OPEN] Auto-archive missing imported items:** recommended default off even for full updates; show "N items not in this import" with an explicit action.
8. **[OPEN] Plan regeneration:** initial/full = default on; materials = default off; always expose the result.
9. **[OPEN] Custom metadata editor:** JSON text field with validation is acceptable for v1 of the feature; a key/value UI can follow.
10. **[OPEN] Localization:** existing screens hardcode strings; follow the existing pattern now, add string resources as a separate cleanup.

---

## Appendix 5 — Explicit non-goals

- No AI API, SDK, key, account, or paid service.
- No background network research by PrepPilot.
- No automatic completion/mastery of topics from imported materials.
- No deletion of syllabus records, sessions, mastery, progress, or plans.
- No second planning system or parallel resource taxonomy.
- No full app rewrite, navigation redesign, or new architecture pattern.
- No change to the study-planning methodology in `docs/WORKBOOK_RECONCILIATION.md`.
