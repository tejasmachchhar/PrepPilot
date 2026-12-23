# PrepPilot - Implementation Status

**Audit date:** 19 November 2026
**Post-reconciliation correction:** default learning share changed from 60% to 45%.
**Audited version:** 1.0.0 (versionCode = 1, versionName = "1.0.0")
**Source of truth:** repository at /root/projects/PrepPilot (single :app module)
**Audit scope:** repository inspection, source review, Gradle unit tests, debug/release builds, APK signature inspection. No application code was modified during this audit.

## 1. Repository state

- Project root: /root/projects/PrepPilot
- Git repository: present (.git), branch master
- HEAD commit: 7335aff "First commit" - empty commit (no tracked files)
- Working tree: all project files are currently untracked (including .gitignore, README.md, app/, docs/, dist/)
- Android SDK: /opt/android-sdk (platforms/build-tools present)
- JDK: 17 (OpenJDK 17.0.21)
- Gradle: 8.9
- Production Kotlin: 45 files, 16,693 lines
- Test Kotlin: 6 files, 775 lines

Implication: the repository is under Git, but there is no usable baseline commit. This is a handover/hygiene issue, not an application defect.

## 2. Verified build and test results

| Command | Result |
| --- | --- |
| ./gradlew :app:testDebugUnitTest | BUILD SUCCESSFUL - 83 tests, 0 failures, 0 skipped |
| ./gradlew :app:assembleDebug | BUILD SUCCESSFUL |
| ./gradlew :app:assembleRelease | BUILD SUCCESSFUL - R8 + resource shrinking + lintVitalRelease |
| /opt/android-sdk/build-tools/35.0.0/apksigner verify --print-certs dist/PrepPilot-1.0.0-release.apk | Valid signature, Android debug certificate |
| /opt/android-sdk/build-tools/35.0.0/apksigner verify --print-certs dist/PrepPilot-1.0.0-debug.apk | Valid signature, Android debug certificate |

APK sizes:
- Debug: approx. 18-19 MB
- Release: approx. 2.0 MB

Test inventory (verified):

| Test class | Tests | Focus |
| --- | ---: | --- |
| CapacityEngineTest | 7 | Advanced cap, off days, basic mode, bonus suppression, overrides, missing profile, weekly shifts |
| PlanningEngineTest | 8 | Capacity/estimate matching, activity split, logged/locked shortages, date bounds, allocation caps, daily spread |
| PlanningScenariosTest | 11 | Many small topics, few large topics, low/bonus-only capacity, deadlines, revision, prerequisites, minimum blocks, soft focus limit, infeasibility, history |
| FocusPlanningTest | 2 | Focus limit concentration, no dropped work under tight capacity |
| ProgressEngineTest | 7 | Actual buckets, accuracy, status precedence, mastery, inactivity, subject/overview/today stats |
| MockEngineTest | 8 | Score, validation, sections, trends, repeated errors, averages |
| DatesTest | 4 | Week starts, week windows, duration formatting, ISO parsing |
| SettingsDefaultsTest | 1 | Workbook default learning share |
| WorkloadEstimatorTest | 6 | Question counts, weightage, difficulty defaults, factors, clamping/rounding, subtopic distribution |
| SyllabusImportParserTest | 22 | Valid JSON, fenced/prose/bare extraction, schema, missing fields, null values, empty arrays, duplicate IDs/names/sections, invalid ranges/references, multi-stage, optional topics, self-prerequisites, invalid JSON |
| SyllabusPromptGeneratorTest | 7 | Context, instructions, schema/skeleton, null rules, notification text, JSON escaping, blank exam name |
| Total | 83 | |

Compiler warnings observed (non-fatal):
- ExperimentalCoroutinesApi opt-in required in PrepRepository.kt and WizardViewModel.kt
- Deprecated Material icon references in several screens
- Wizard header reports "Step x of 6" although setup has 7 steps

## 3. Feature audit

Status key: COMPLETE, PARTIAL, MISSING, BROKEN, NOT VERIFIED.

| # | Feature | Status | Evidence |
| --- | --- | --- | --- |
| 1 | Onboarding and save/resume | COMPLETE | WizardScreen/WizardViewModel, 7 STEP_TITLES, onboardingStep persistence, continueSetup in PrepPilotRoot; save/resume and final review step present. Minor cosmetic label says "of 6". |
| 2 | Multiple exam projects | COMPLETE | Project CRUD/archive/selection in PrepRepository; AppViewModel.projects/selectedProject; switcher dialog and combined dashboard in HomeScreen. |
| 3 | Exam stages and marking schemes | COMPLETE | ExamPhaseEntity, phase CRUD in repository, wizard step 1, mock validation uses stage marking fields. |
| 4 | Subjects, topics and subtopics | COMPLETE | Subject/topic/subtopic entities and DAOs; bulk topic entry in wizard; priorities, estimated hours, archive/soft delete. |
| 5 | Resource tracking (video/playlist/book/PDF) | COMPLETE | StudyResourceEntity, ResourceType, resource CRUD, PDF attach via OpenDocument. |
| 6 | Resource progress persistence and resume position | COMPLETE | ResourceProgressEntity, updateResourcePosition, updateVideoProgress, resource completion in ProgressEngine. |
| 7 | Actual study time tracking | COMPLETE | StudySessionEntity.actualMinutes is the only time source; timer/manual/quick logging paths. |
| 8 | Mastery cycles | COMPLETE | Mastery templates/steps/progress entities; ProgressEngine.masteryFor; default template setting. |
| 9 | Basic and advanced availability | COMPLETE | saveBasicAvailability, saveProfile, advanced deductions; AvailabilityScreen supports both. |
| 10 | Shift schedules and overrides | COMPLETE | ShiftPatternEntity, DailyAvailabilityOverrideEntity, capacity engine uses weekday bitmask and override precedence. |
| 11 | Capacity calculations | COMPLETE | CapacityEngine, 7 unit tests (advanced cap, off days, basic mode, bonus suppression, overrides, missing profile, shifts). |
| 12 | Weekly planning and daily plan generation | COMPLETE | PlanningEngine, feasibility report, allocations, daily blocks; 8 unit tests. |
| 13 | Missed-session rescheduling | PARTIAL | generatePlan runs from max(today, selected week) and preserves past pending blocks; old pending blocks are not automatically marked skipped/moved. Manual status controls exist. |
| 14 | Daily logging and focus timer | COMPLETE | TimerStore DataStore, wall-clock derivation, pause/resume, finish logs a TIMER session. |
| 15 | Topic progress and status flags | COMPLETE | ProgressEngine.topicProgress, status precedence tests (6). |
| 16 | Mock tests, section scores and error tracking | PARTIAL | Schema, repository, MockEngine, validation, analytics and error log are complete; mock entry screen captures overall result only; no per-section editor. |
| 17 | Dashboard and combined project dashboard | COMPLETE | Home overview plus combinedDashboard across projects. |
| 18 | Backup, restore and CSV export | COMPLETE | Versioned JSON v1, transactional restore, dangling-row filtering, sessions/syllabus CSV. PDFs are not embedded. |
| 19 | PDF reader and document permissions | PARTIAL / NOT VERIFIED | PdfReaderDialog renders with PdfRenderer; persistable URI permission is requested; no device verification of permission survival/rendering. |
| 20 | Notifications | COMPLETE / NOT VERIFIED | ReminderWorker + ReminderScheduler, Android 13 permission guard; not device-tested. |
| 21 | Settings and integrity auditing | COMPLETE | SettingsScreen/SettingsViewModel; read-only IntegrityChecker across configuration, planning, sessions, resources, mocks, mastery, settings, availability. |

## 4. Architecture verification

- Single :app module; packages data.db, data.repo, data.backup, data.prefs, domain, notifications, ui.
- Manual DI through AppContainer/PrepPilotApp; no Hilt. Matches report.
- Snapshot read model: Repository.snapshot(projectId) combines tables into ProjectSnapshot; mutations call invalidate().
- 28 Room entities, schema version 5, exported schemas 1–5 present (app/schemas/.../1.json through 5.json).
- Dates are ISO strings; enums stored as stable strings and parsed defensively.
- Timer uses a separate DataStore and derives elapsed time from the wall clock.

## 5. Security, privacy and reliability notes

- No network permission is required for the core app; all data stays local.
- Only POST_NOTIFICATIONS is declared.
- Reminders are local WorkManager notifications with Android 13 permission guard.
- Backups are user-directed through the system document picker.
- Restore validates format/version and runs in one transaction.
- Unique clientId on study_sessions prevents duplicate submissions.
- History is preserved from recalculation by design and by the integrity audit.

Risks / gaps:
- Release APK in dist/ is signed with the Android debug certificate; not suitable for Play Store distribution.
- JSON backups do not embed PDFs; URIs may not reopen on another device.
- No cloud sync (only SyncMetadata placeholder).
- No automated device/instrumentation/UI tests.

## 6. Bugs and discrepancies found

1. Wizard step label off by one: header says "Step x of 6" while STEP_TITLES contains 7 entries (project basics through review).
2. Mock section entry UI missing: backend and analytics support sections, but the mock form captures only overall results.
3. Compiler warnings: ExperimentalCoroutinesApi opt-in and deprecated Material icons.
4. clearFuturePlan scope: removes weekly plans/allocations from the start of the current week (week-level granularity), while deleting daily pending blocks from today. This can remove current-week plan rows even if earlier days in that week were already used.
5. PDF permission portability: persistable URI permission is requested but not verified on a device; some providers may reject persistable permissions.
6. Repository hygiene: HEAD commit is empty and every file is untracked, so there is no reproducible baseline.

No compile errors, test failures, or broken navigation were found.

## 7. Device testing still required

- Install and launch on an API 26+ device/emulator.
- Complete all wizard steps, generate a plan, log a session with the timer.
- Change availability and regenerate; confirm past sessions and completed blocks are unchanged.
- Export JSON backup, restore it, verify totals.
- Attach and reopen a PDF; confirm URI permission survives process death and app restart.
- Run the integrity audit and review warnings.
- Verify project switcher and all-project dashboard on a second project.
- Test notification delivery timing and Android 13 permission flow.
- Visual review: layout, font scaling, dark mode, touch targets.

## 8. Prioritized next tasks

1. Implement per-section score entry in the mock test form.
3. Perform a device acceptance run (install, flows, PDF permission survival, notifications).
4. Add instrumentation/Room backup round-trip tests.
5. Configure production signing and a versioning/release policy.
6. Fix the wizard step label and compiler warnings.
7. Review and refine clearFuturePlan week-level deletion behavior.
8. Improve PDF permission handling and user-facing errors.
9. Add automated UI/regression coverage for critical flows.
10. Create a real Git baseline commit (preserve all current work).

## 9a. Post-reconciliation corrections applied

1. Default learning/practice ratio corrected from 60/40 to 45/55.
   - Changed `AppSettingsEntity.learningRatio` default from 0.60 to 0.45.
   - Updated README, master specification and development report defaults.
   - Added `SettingsDefaultsTest` to lock the workbook default.
   - Existing user settings are preserved; only new databases receive the new default.

2. Schedule tolerance metric corrected from percentage to absolute hours.
   - Added `AppSettingsEntity.behindToleranceHours` (default 1.0).
   - Room schema version increased to 2 with `MIGRATION_1_2`.
   - Backup JSON now serializes/restores the new field.
   - Settings UI now edits hours instead of a percentage.
   - `ProgressEngine` now compares expected vs actual minutes using an absolute tolerance.
   - Added an absolute-hour status test.



## 9b. AI syllabus import and automated planning status

Status: Stage C validation complete — automated checks passed; device acceptance remains.

Design documents:
- `docs/AI_SYLLABUS_IMPORT_SPECIFICATION.md`
- `docs/AUTOMATED_STUDY_PLANNING_SPECIFICATION.md`
- `docs/IMPLEMENTATION_PLAN_AI_PLANNING.md`

Completed implementation phases:
1. Schema and validator only.
   - Added `domain/syllabusimport/SyllabusImport.kt`.
   - Added `SyllabusImportParserTest.kt` (now 22 tests).
2. Exam-specific prompt generator.
   - Added `domain/syllabusimport/SyllabusPromptGenerator.kt`.
   - Added `SyllabusPromptGeneratorTest.kt` (now 7 tests).
3. Syllabus import review UI.
   - Added `SyllabusImportScreen.kt` and `SyllabusImportViewModel.kt`.
   - Added Syllabus screen entry point and navigation route.
   - Review only; no database commit in that phase.

4. Imported syllabus persistence and safe migration.
   - Added Room migration v2 -> v3.
   - Added imported keys and syllabus metadata columns.
   - Added `SyllabusSourceEntity` and `SyllabusImportEntity`.
   - Added `commitImportedSyllabus()` with matching, deactivation and history preservation.
   - Added backup/restore support for new tables and fields.
   - Wired Commit button in the import review screen.

5. Workload estimation.
   - Added pure `WorkloadEstimator` with question-count, weightage and difficulty strategies.
   - Added prerequisite, pace, clamping and quarter-hour rounding.
   - Wired estimator into imported topic creation.
   - Added `WorkloadEstimatorTest.kt` (6 tests).

6. Automated planning integration.
   - Committing an imported syllabus now calls `generatePlan()`.
   - The import review screen shows workload, capacity, scheduled time, shortage and suggestions.
   - Users can open the Planner to review and adjust the generated plan.
   - Existing planning, capacity and progress engines remain the single planning system.

7. Dashboard integration.
   - Home shows imported topic, source and unknown-data counts.
   - Insights shows imported syllabus coverage and source counts.
   - Snapshot read model now includes syllabus sources and imports.

8. Testing and regression fixes.
   - Added parser regression tests for multi-stage, optional, self-prerequisite, duplicate-section and invalid JSON cases.
   - Fixed import persistence note handling and subtopic history retention.
   - Ran lintDebug successfully.
   - All 83 unit tests pass.

9. Resource taxonomy and subject-level playlists.
   - Expanded `ResourceType` to cover the requested exam-preparation resource types.
   - Added `isTimeBased` and `isPageBased` helpers.
   - Added `addSubjectPlaylist()` for subject-level playlists.
   - Added Wizard UI for subject playlists with per-topic duration entry.
   - Added `VideoItemEntity.topicId` for topic-level video durations.
   - All 83 unit tests pass.

## 9c. Stage C validation

Stage C automated validation is complete.

- Final report: `docs/FINAL_VALIDATION_REPORT.md`.
- 83 unit tests, 0 failures, 0 skipped.
- Debug and release builds successful.
- `lintDebug` successful.
- Release APK signed and verified.
- Room schema exports present for versions 1 through 5.

Remaining manual/device items are listed in `docs/FINAL_VALIDATION_REPORT.md`.

10. Focus-oriented planning.
   - Added `dailyTopicFocusLimit` and `minStudyBlockMinutes` settings.
   - Added Room migration v3 -> v4.
   - Added `PlanningEngine.allocateFocusedDays()`.
   - Planning now concentrates topics into fewer, meaningful daily blocks.
   - Added `FocusPlanningTest.kt` (2 tests) and `PlanningScenariosTest.kt` (11 tests).
   - All 83 unit tests pass.

## 9d. 3 December 2026 fixes and device validation

This pass verified the current working tree and corrected the remaining gaps found
during source review and a live device run.

Fixed and implemented:

1. AI syllabus import
   - Fixed a crash on Android: the fenced-JSON regular expression was invalid for
     the platform regex engine. Parse now extracts fenced, bare and prose-wrapped
     JSON without throwing.
   - `SyllabusImportViewModel.parse()` now converts unexpected parser exceptions
     into a normal validation failure, so malformed input can never crash the app.
   - The generated prompt preview is now an editable field; edits are kept when
     copying.
   - Exam name and other skeleton values are escaped correctly when inserted into
     the prompt's JSON example.
   - The review screen now supports editing each topic's name, priority,
     inclusion and estimated hours before commit. Explicit edits override stored
     hours; untouched topics keep their previously edited hours on re-import.

2. Resources and topic videos
   - Subject playlists are created with real topic names, not placeholder names.
   - Subject playlists can be edited from the Wizard: topics can be added, removed,
     reordered or re-timed while watched progress is preserved.
   - Invalid playlist duration lines are rejected with a specific message instead
     of being silently ignored.
   - Resource progress units follow the taxonomy (minutes, pages, questions, cards)
     consistently in the Wizard, topic screen and review labels.

3. Planning
   - Prerequisites are now ordered: a dependent topic cannot be scheduled before
     its prerequisite has scheduled work.
   - Added scenario tests for many small topics, few large topics, low capacity,
     bonus-only capacity, deadline pressure, revision settings, prerequisites,
     minimum block size, soft focus limits, infeasibility and logged history.
   - Minimum block duration remains a preference: at most one final remainder per
     topic may be smaller, and the focus limit yields rather than dropping work.

4. Keyboard and accessibility
   - Wizard footer, root navigation bar and input dialogs now apply IME padding so
     primary actions remain reachable with the keyboard open.
   - Wizard step indicators expose a 48 dp touch target, button role and spoken
     step/state descriptions.
   - Icon buttons use their default 48 dp touch targets.

Verified device run (POCO F5, Android 17, `127.0.0.1:5555`):

- `adb-auto` exit 0; `adb get-state` returned `device`.
- Debug APK installed over existing data with `install -r`; launch produced no
  fatal exception.
- Invalid pasted text returned a validation error (`json_not_found`) after the
  regex fix instead of crashing.
- A minimal valid document parsed into Import summary, review and topic editing;
  changing a topic from 6.0h to 2.5h updated the review row.
- The demo import was not committed, so the user's project data was not changed.

Still requiring device/manual confirmation:

- TalkBack traversal and spoken order on every screen.
- PDF attach/reopen and URI permission survival across process death.
- Notification delivery and permission flow.
- Full wizard completion, database commit/re-import and populated migrations.
- Font scaling, dark mode and large-screen layout review.

## 9e. Dynamic AI import rework — phase progress (4 December 2026)

Plan of record: `docs/IMPLEMENTATION_PLAN_DYNAMIC_AI_IMPORT.md`. This section
records only what was verified, not what the plan intends.

| Phase | State | Verified evidence |
| --- | --- | --- |
| P0 — safety net | Done with one recorded deviation | Backup codecs now write `exam_phases.importedKey` and `video_items.topicId`; `BackupManagerTest` (4 tests) passes. Robolectric/`MigrationTestHelper` cannot run here (no `conscrypt` native for aarch64 JVM, `room-testing` not cached), so DB tests run on-device instead. |
| P1 — domain v2 | Done | Split parser with `STRICT`/`LENIENT`, schema v2 `resources` + unresolved references, balanced-brace extraction with candidate retry, 2 MB / 5,000-topic / 20,000-resource guards, serializer, prompt templates (`syllabus-research` v2, `learning-materials` v1, no fences), editor with copy semantics, draft validator, `ResourceTypeAliases`. Import-domain tests: 92. |
| P2 — persistence | Done | Room v6 with additive `MIGRATION_5_6` (no destructive fallback), `import_sessions` table and DAO, repository session + `updateProjectIdentity` + edit-tracking APIs, backup v2 with v1 read compatibility. On-device `ImportMigrationTest` + `ImportSessionDaoTest`: 4/4 pass. |
| P3 — import orchestration | Done | Pure `ImportMatcher` (key + normalized-name matching, key with a different name → ambiguous, never across parents, URL/topic fallbacks, adoption of unique manual records), `FieldMergePolicy` (explicit decision > blank incoming never wipes > user-edited kept > MANUAL fills blanks > IMPORTED accepts), `ImportConflicts` (review diffs with default choices). `PrepRepository.commitImport` runs one transaction: upserts every level, never deletes, preserves sessions/mastery/resource progress/plans, archives only IMPORTED rows on explicit `FULL_UPDATE` + `archiveMissing` with non-empty stages, fills only blank project identity, writes real `syllabus_imports` counts and completes the session. Plan regeneration runs after commit and reports failure via `ImportSummary.planError`. The legacy `commitImportedSyllabus` delegates to it, so defects A.4-1…A.4-7 are fixed on both paths. On-device `CommitImportTest`: 5/5. |
| P4 — wizard shell | Done (visual tap-through deferred) | `ImportWizardScreen`, `ImportFormStep`, `ImportPromptStep`, `ImportPasteStep`, `ImportSummary` replace the old single-scroll screen; route `import/{projectId}?mode=&sessionId=` with three syllabus entry points. Pure `ImportFormDraft` handles required fields, link/instruction limits, URL-vs-reference classification, prompt request mapping and chip JSON round-trip. The ViewModel writes every form edit (debounced), step, prompt and raw response to `import_sessions`, shows a resume dialog for an open draft, builds the mode-specific prompt (materials prompt includes stored stage/section/topic keys), parses `LENIENT`, and commits through `commitImport`. On-device `ImportWizardViewModelTest`: 3/3 (form → prompt → simulated restart → resume → parse → commit; parse failure keeps text and writes nothing; materials-only prompt lists existing keys). Manual tapping was blocked by an unrelated floating PIP video window over the app; the on-device instrumentation covers the same flow and the visual matrix remains in P8. |
| P5 — editable review + conflicts | Done (visual/TalkBack matrix deferred to P8) | `ImportReviewStep` shows the whole draft as flattened, stably-keyed rows (Exam & sources → stages → subjects → topics → subtopics → materials → issues) with expand/collapse, counts, live issue counter and "Go to" scroll. `ImportReviewEditors` edits every field of exam/source/stage/section/topic/subtopic/resource/playlist; `SyllabusImportEditor` adds/updates/removes/reorders every level, removes a deleted record's attached materials in the draft only, clears dangling prerequisites and playlist topic links, and resets a record or a whole section to the imported values. `ImportConflictPanel` shows matched-field diffs with Keep/Use-incoming chips, bulk actions and the P3 default choices. Every edit writes through `vm.editDocument` into the committed `documentJson` (debounced); resume restores the edited document instead of the raw parse, rebuilds hour overrides by diffing `originalDocumentJson`, and refreshes conflicts. New `ImportDraftDiff` lets a deliberate review rename merge with the matched record rather than turning into an ambiguous key collision. Validation blocks Save on errors and permits warnings. Verified: 14 new JVM tests (211 total, 0 failures, 24 classes); on-device `ImportWizardViewModelTest` 4/4 (review edit → restart → decision → commit persistence); full instrumentation 13/13; `lintDebug` passes; launch smoke clean. Tap-through/TalkBack/font-scale matrix stays in P8. |
| P6 — materials flow + entry points | Done (visual/TalkBack matrix deferred to P8) | Materials-only imports now finish safely. The form prefills project identity and locks it (with a project-settings hint); the review opens on Materials and puts AI-invented topics behind an "add these topics" switch that is off by default, so `stages: []` commits never archive or restructure. `includeNewTopics` persists in the session decisions and is passed to `commitImport`; materials-only also keeps plan regeneration off. New `ImportCoverage` compares each form link with source/resource/playlist URLs (or titles for book references); the review shows uncovered links with one-tap Add/Add-all, producing `user_provided` materials under the first draft or stored parent. `SyllabusImportValidator` accepts resource references that exist in the stored outline, so valid materials-only responses are not blocked; unknown refs still block. Entry points: Home imported-syllabus card, post-commit "Add more learning materials", and a syllabus "Import history" dialog (mode/date/counts, read-only). The material editor parent picker now also lists stored imported keys, enabling reference remapping. Verified: 10 new JVM tests (221 total, 0 failures, 25 classes); on-device `ImportWizardViewModelTest` 7/7 (materials commit, coverage add, double-import no duplicates, new-topic opt-in); full instrumentation 16/16; `lintDebug` passes; launch smoke clean. |
| P7 — UX, accessibility, errors | Done (manual TalkBack/keyboard matrix deferred to P8) | Step header now says "Step N of 4 · Exam details / Copy research prompt / Paste response / Review and save" and exposes a merged TalkBack description; group headers are semantics headings. `imePadding` covers the form, prompt, paste and review scroll containers plus all editor dialogs. Back/system back prompts "Discard this import?" whenever the draft has work, and only then deletes the `import_sessions` row; the resume dialog keeps Resume/Start-over. Copy actions confirm via snackbar, parse failures stay grouped under plain-language titles with optional technical paths, every review issue has "Go to", and the footer reports "All checks passed" or the warning count that will not block saving. Parsing remains off the main thread; review rows use stable keys and memoised builds; structural saves copy the document, not each keystroke. Verified: 221 JVM tests, 0 failures; on-device 16/16; `lintDebug` passes; launch smoke clean. Live TalkBack traversal, Gboard/IME matrix and font-scale/dark-mode review remain in P8. |
| P8 — hardening + validation | Done (manual accessibility/soak pass left to the user's device) | Validation ran on the device with a disposable project, then the project and its draft rows were deleted and the app returned to onboarding. Automated: 221 JVM tests / 0 failures, 16 on-device tests, `lintDebug` green, debug + androidTest APKs built, launch smoke with a live PID and no fatal `AndroidRuntime` entries. Manual: syllabus menu → Import syllabus shows "Step 1 of 4 · Exam details"; the focused field stays above the keyboard; landscape keeps the typed value; an abandoned draft offers "Continue the unfinished import?"; system back shows "Discard this import?" and deletes the session only on confirmation. Screenshots: `p8_import_form.png`, `p8_form_keyboard.png`, `p8_form_landscape_persisted.png`, `p8_discard_dialog.png`, `latest.png`. Docs: schema-v2 update in the specification, P8 evidence in `docs/FINAL_VALIDATION_REPORT.md` §11, plan checklist updated. Live TalkBack traversal, the Gboard/IME matrix in every dialog, a 500-topic/2,000-material soak and install-over-v1.0.0 migration remain for a manual pass. |

Latest commands:

- `./gradlew testDebugUnitTest --offline` → 221 tests, 0 failures (25 classes).
- `./gradlew lintDebug --offline` → BUILD SUCCESSFUL.
- `./gradlew assembleDebug assembleDebugAndroidTest --offline` → BUILD SUCCESSFUL.
- `adb shell am instrument -w com.preppilot.app.test/androidx.test.runner.AndroidJUnitRunner` → `OK (16 tests)` (`ImportMigrationTest`, `ImportSessionDaoTest`, `CommitImportTest`, `ImportWizardViewModelTest`).
  (`connectedDebugAndroidTest` cannot run offline: `com.android.tools.utp:android-test-plugin-host-additional-test-output:31.7.3` is not cached, so the APKs are installed and instrumented directly.)

Materials-only documents carry `stages: []`, so material parents are resolved
against the project's stored keys through
`SyllabusImportParser.parse(..., knownReferences = …)`; without that option the
parser correctly drops references it cannot see, and the commit would skip the
materials as parent-less.

P0–P8 are complete. The only work left is the human device pass that cannot be
automated here: TalkBack traversal, the Gboard/IME matrix in every dialog, a
500-topic/2,000-material soak, and installing over a real v1.0.0 installation
(the migration test builds the v5 schema directly instead). These are recorded in
`docs/FINAL_VALIDATION_REPORT.md` §11.3.

## 10. Workbook reconciliation status

A full reconciliation against the transcribed workbook methodology is recorded in
`docs/WORKBOOK_RECONCILIATION.md`.

Summary:
- Most core requirements are COMPLIANT (sessions, planned/actual separation,
  resource progress, capacity, planning, mastery, status flags, integrity).
- Both HIGH mismatches are now corrected: default learning/practice ratio (45/55)
  and absolute schedule tolerance (1 hour).
- Medium gaps: session study-slot classification, video-to-learning calculator,
  weekly allocation acceptance UX, bonus capacity clarification, dashboard views.
- No Critical discrepancies or data-loss risks were found.

## 9. Exact commands to reproduce verification

```bash
cd /root/projects/PrepPilot
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
/opt/android-sdk/build-tools/35.0.0/apksigner verify --print-certs dist/PrepPilot-1.0.0-release.apk
/opt/android-sdk/build-tools/35.0.0/apksigner verify --print-certs dist/PrepPilot-1.0.0-debug.apk
```

Expected:
- Unit tests: 83 tests, 0 failures, 0 skipped.
- Debug build: BUILD SUCCESSFUL.
- Release build: BUILD SUCCESSFUL (R8 + resource shrinking + lintVitalRelease).
- Both APKs: valid signature with Android debug certificate.

## 9f. Bugfix plan P0.1–P0.3 — verified progress (7 December 2026)

Plan of record: `docs/IMPLEMENTATION_PLAN_BUGFIXES_AND_AI_IMPORT_UX.md`.
This section records only verified results for the repeat-import and commit-UX
phases.

| Phase | State | Verified evidence |
| --- | --- | --- |
| P0.1 — source upsert | Done | `SyllabusSourceDao.updateSource` (`@Update`) is used in the changed-existing branch of `commitImport`. Audit found sources were the only insert-with-existing-id path. `CommitImportTest.secondImportWithChangedSourceUpdatesInPlace` passes (`created=0`, `updated=1`, same row id). |
| P0.2 — commit re-entry + disabled reason | Done (visual screenshot deferred) | `CommitState` drives the Commit button and a persistent `CommitReasonBar` with “Go to first issue”. `commit()` flips `committing` synchronously, refuses blocking issues, and the repository coalesces identical in-flight requests per project behind a mutex plus an in-flight flight map. `ImportWizardViewModelTest.doubleCommitCreatesOneImportRecord` and `commitReasonNamesBlockingIssues` pass; `CommitImportTest.concurrentCommitCreatesOneImportRecord` passes. |
| P0.3 — preview + no changes | Done (visual screenshot deferred) | `ImportPreviewEngine` previews created/updated/unchanged/archived/skipped using the commit matcher, conflict list and archive rule. Review shows it above the list and replaces it with “No changes — this syllabus is already up to date” plus “Add materials only” / “Close” when nothing would change. The summary uses the same outcome, and no-change attempts are stored as `NO_CHANGES` import history. `ImportPreviewTest` (5 JVM tests) and `ImportWizardViewModelTest.repeatImportPreviewSaysAlreadyUpToDate` pass; `CommitImportTest.thirdIdenticalImportKeepsCountsStable` verifies three stable imports. |

Verification commands and results:

- `./gradlew testDebugUnitTest assembleDebug assembleDebugAndroidTest --offline` → BUILD SUCCESSFUL.
- JVM suite → 226 tests, 0 failures, 0 skipped (26 classes).
- `adb shell am instrument -w com.preppilot.app.test/androidx.test.runner.AndroidJUnitRunner` → `OK (22 tests)` on the POCO F5 (`127.0.0.1:5555`).
- `./gradlew lintDebug --offline` → BUILD SUCCESSFUL.
- Debug and androidTest APKs installed with `install -r`; repeated launch produced no fatal `AndroidRuntime` entries.

Device-visual debt: the phone requested its PIN during screenshot capture, so the
disabled-state and repeat-preview screenshots are deferred to the final device
pass. No data was cleared or uninstalled.

## 9g. Bugfix plan P0.4 and P1.1–P1.3 — verified progress (7 December 2026)

Plan of record: `docs/IMPLEMENTATION_PLAN_BUGFIXES_AND_AI_IMPORT_UX.md`.
This section records verified implementation results for navigation resilience,
the prompt/response contract, AI onboarding and export filenames.

| Phase | State | Verified evidence |
| --- | --- | --- |
| P0.4 — navigation resilience | Done (device matrix deferred) | `MainScaffold` always composes the `NavHost`; screens use `ProjectGate` for a null project, the bottom bar waits for a back-stack entry, and wizard/AI-import completion queues `pendingDestination` until graph + project are ready. `snapshotLoads()` / `allSnapshotsLoads()` retry transient reads twice then expose a `SnapshotLoad.error`; Home and Syllabus show a Retry state instead of a permanent spinner. Compile, JVM and instrumentation suites are green. The E/G 20-run matrix and retry screenshot remain pending phone unlock. |
| P1.1 — prompt/response contract | Done | Both templates request exactly one fenced `json` block. `SyllabusJsonRepair` runs only after the raw candidate fails and removes comments/trailing commas outside strings with a visible repair warning. The parser now reports `prompt_pasted` and `truncated_response`. Prompt/paste screens are labelled “Step 1 of 2” and “Step 2 of 2”. `SyllabusImportParserTest`, `SyllabusJsonRepairTest`, `SyllabusPromptTemplatesTest` and `SyllabusPromptGeneratorTest` are green. |
| P1.2 — AI import on Welcome | Done (visual screenshots deferred) | Welcome leads with “Import my syllabus with AI” and a small exam-name/date dialog (default today + 12 weeks, blank name becomes “My exam”). A shell project is created with `onboardingStep = 0`; the import form is prefilled, so identity is not typed twice. The first commit overwrites the shell's placeholder name/exam name/authority/post/notification URL and sets `onboardingStep = 7`. Backing out deletes only uncommitted shells; committed projects are kept. New tests: `CommitImportTest.initialImportFromWelcomeShellReplacesPlaceholderAndCompletesSetup` and `abandoningAnUncommittedShellDeletesItButKeepsARealProject`. Device check: tapping the CTA opened the sheet, “SSC CGL 2027” led to the import wizard at “Step 1 of 4 · Exam details”, and system Back returned to a clean Welcome screen (shell gone). |
| P1.3 — timestamped filenames | Done | `Dates.fileStamp()` emits `yyyy-MM-dd_HH-mm-ss`; JSON, sessions CSV and syllabus CSV exports use it. `DatesTest.fileStampIsFilesystemSafeAndSecondPrecise` covers format, character safety and second-level distinctness. Backup payload and version unchanged. |

Verification commands and results (final rerun after the last code change):

- `./gradlew testDebugUnitTest assembleDebug assembleDebugAndroidTest --offline` → BUILD SUCCESSFUL.
- JVM suite → **237 tests, 0 failures, 0 skipped (27 classes)**.
- `adb shell am instrument -w com.preppilot.app.test/androidx.test.runner.AndroidJUnitRunner` → **OK (24 tests)** on the POCO F5 (`127.0.0.1:5555`).
- `./gradlew lintDebug --offline` → BUILD SUCCESSFUL.
- Debug and androidTest APKs installed with `install -r`; launch produced no fatal `AndroidRuntime` entries; focus returned to OpenCode Mobile.

Device-visual debt: the phone required its PIN during this session, so the
Welcome AI dialog, P0.2 disabled-reason and P0.3 preview screenshots, the
retry-state screenshot and the P0 E/G 20-run matrix are deferred to a final
device pass. No app data was cleared and the app was not uninstalled.

## 9h. Bugfix plan P2 — performance work (7 December 2026)

Plan of record: `docs/IMPLEMENTATION_PLAN_BUGFIXES_AND_AI_IMPORT_UX.md` §P2.
This section records the shipped code changes and the verification that was
possible in this session.

| Item | State | Verified evidence |
| --- | --- | --- |
| P2.1 — dispatcher offload | Done | `PrepRepository.generatePlan` runs inside `withContext(Dispatchers.Default)`; `HomeViewModel.overview`, `allOverviews` and `combined` compute on `Dispatchers.Default` via `flowOn`. Planning JVM tests unchanged and green. |
| P2.2 — remove O(n²) + unbounded composition | Done (visual parity deferred) | `ProjectSnapshot` builds id→entity maps once (`lazy(LazyThreadSafetyMode.NONE)`) and memoises `activeTopics` / `activeSubjects`; `topic()`, `subject()`, `phase()`, `activityType()` and `resource()` are O(1). `SyllabusScreen` memoises `filterSubjects` on `(snapshot, overview, search, filter)` and flattens subject headers + topic rows into the parent `LazyColumn` with stable keys. `SnapshotIndexTest` covers index lookups/active lists; card visuals were kept by splitting the old card into a rounded `SubjectHeader` plus `TopicRowItem` rows. |
| P2.0 — profiling baseline | Partial | No pre-change baseline (the tree was already dirty). A seeded demo fixture (10 subjects × 50 topics = 500 topics, 1,250 h, 385 KB DB + 251 KB WAL after planning) is now on the device for future measurement. |
| P2.3 — before/after numbers | Partial (directional) | Debug build, `adb shell input swipe`: Home 38 frames / 60.5% janky / 50th 28 ms; Syllabus warm 32 frames / 71.9% / 53 ms; Planner 85 frames / 31.8% / 11 ms; Syllabus 6 swipes 48 frames / 79.2% / 77 ms. 500-topic plan generation ≈3–4 s. Filter “Percentage” → 5 topics works. No baseline, debug-only, and `input swipe` is bursty, so the 32 ms exit bar is not met or proven. Screenshots: `.opencode/screenshots/demo-home.png`, `demo-home-plan.png`, `demo-syllabus.png`, `demo-syllabus-filtered.png`, `demo-planner.png`. |

Final rerun after the P2 code changes:

- `./gradlew testDebugUnitTest assembleDebug assembleDebugAndroidTest --offline` → BUILD SUCCESSFUL.
- JVM suite → **238 tests, 0 failures, 0 skipped (28 classes)**.
- `adb shell am instrument -w com.preppilot.app.test/androidx.test.runner.AndroidJUnitRunner` → **OK (24 tests)**.
- `./gradlew lintDebug --offline` → BUILD SUCCESSFUL.
- APKs installed with `install -r`; the Welcome AI flow was exercised and Back left no orphan shell.

### Data-safety fix found during P2 verification

`ImportMigrationTest` built and deleted `PrepDatabase.NAME` (`preppilot.db`), so
every full instrumentation run deleted and rewrote the app's real database. This
was fixed during this pass:

- Added `PrepDatabase.build(context, name)` alongside the default
  `build(context)`; the migration test now uses `p2-migration-test.db`.
- Verified: launch created `preppilot.db`, then a full instrumentation run
  (`OK (24 tests)`) left `preppilot.db` intact.

Caveat: earlier runs in this session still used the production name, and the
app currently has no projects and no device backup exists, so pre-existing
device data could not be restored. Follow-up: `AppPreferences` is still shared
with the real DataStore in instrumentation tests (it only stores the selected
project id); isolate it before relying on on-device state in tests.

Device demo state: a demo project (“SSC CGL 2027”, 10 subjects × 50 topics,
1,250 h) was seeded directly into `preppilot.db` using the exported schema-6
SQL and a 385 KB SQLite file, then installed over `install -r` data (no
uninstall). The plan was generated once; screenshots are in
`.opencode/screenshots/demo-*.png`. This demo project is intentionally left on
the device for the deferred visual/perf pass; delete it from the app when no
longer needed.

Additional device checks on 14 December 2026 (demo project installed):

- **P1.3 device proof:** “Export full backup” wrote
  `/sdcard/Download/PrepPilot/Backup/preppilot-backup-2026-12-14_06-07-40.json`
  (805,664 bytes) and the screen showed “Last backup: 14 Dec 2026, 06:07”.
- **Navigation matrix (partial P0.4):** 20 cycles of
  Home → Planner → Syllabus → Home produced 0 `setGraph` hits and 0
  PrepPilot `AndroidRuntime` fatals; the app ended on Home with the demo
  project intact.
- **Pre-existing backup found:** an older
  `preppilot-backup-2026-12-07.json` (exported 6 Dec, format v2) contains an
  “IBPS Prelims” project (2 subjects, 12 topics, 339 plan blocks). It was not
  restored, because restoring replaces the current demo project.
- The import-specific E/G runs (import → Syllabus, repeat import, finish
  wizard) still need an in-app JSON fixture and are not claimed.

## 9i. Weekly recovery — R0–R6 contract, schema, domain, UI and verification (14–19 December 2026)

Plan of record: `docs/IMPLEMENTATION_PLAN_WEEKLY_RECOVERY.md`; behaviour
contract: `docs/WEEKLY_RECOVERY_SPECIFICATION.md`.

**R0 — contract lock.** All product decisions are confirmed and recorded in the
plan (§12): new projects **on / `WEEKEND` / 10%**, existing projects **off**
until enabled, reserve 0–25%, one shield per recovery week with a cap of 3,
clean week = no carry and ≥ 90% done, shield odds 35/18/8/0 with a 60% pity roll
at streak ≥ 4 and balance 0, recovery without a shield allowed after
confirmation (streak resets), skip marks blocks `SKIPPED`, overflow reported
only, pending recovery added to the existing reminder text.

**R1 — schema v7, DAOs, backup v3.**

| Item | State | Evidence |
| --- | --- | --- |
| Entities | Done | `AvailabilityProfileEntity` + `recoveryEnabled/recoveryMode/recoveryReservePct/recoveryDayOfWeek`; `DailyPlanBlockEntity.isRecovery`; new `WeeklyReviewEntity`, `RecoveryShieldEventEntity`. |
| Migration 6 → 7 | Done (additive) | `MIGRATION_6_7` adds the five columns with `DEFAULT 0`/`'WEEKEND'`/`10.0`, creates both tables with their unique + project indices and the cascade FK. Existing rows stay recovery-off. |
| DAOs | Done | `PlanDao.observeReviews/getReviews/getReviewForTarget/insertReview/updateReview/observeShieldEvents/getShieldEvents/insertShieldEvent/countPastPending`; `BackupDao` read/write/clear for both tables. |
| Snapshot | Done | `ProjectSnapshot.reviews` / `shieldEvents`, loaded in the same single transaction in `PrepRepository.loadSnapshot`. |
| Backup v3 | Done | `BackupManager.VERSION = 3`; `weeklyReviews` and `recoveryShields` are exported, restored transactionally and cleared first; mappers tolerate missing keys; v2 restores emit “recovery history is empty and existing projects start with the window off”. |
| Schema export | Done | `app/schemas/com.preppilot.app.data.db.PrepDatabase/7.json`; `schema-6.json` copied to `app/src/androidTest/assets` for the migration test. |

Tests added:

- `RecoveryMigrationTest` (3): v6 → v7 keeps the project, topic, profile and
  block; `recoveryEnabled = false`, `isRecovery = false`, both new tables empty;
  Room's identity check passes; a genuinely new profile inserts with recovery
  on, `WEEKEND`, 10%.
- `WeeklyReviewDaoTest` (6): unique target week, per-project scoping and
  ordering, cascade on project delete, shield uniqueness per type/week,
  `countPastPending` ignores locked/done/future blocks, `isRecovery` survives a
  status update.
- `RecoveryBackupTest` (7, JVM): v3 profile/block/review/shield round-trips,
  v2 JSON defaults to recovery off, encode → decode → encode is byte-stable.
- `ImportMigrationTest` updated: it now asserts the current schema version (7)
  because a v5 file migrates through every later step.

Verification:

- `./gradlew :app:testDebugUnitTest` → **245 tests, 0 failures**.
- `./gradlew :app:lintDebug` → BUILD SUCCESSFUL.
- `adb shell am instrument -w com.preppilot.app.test/androidx.test.runner.AndroidJUnitRunner`
  → **OK (33 tests)**.
- The device's real database (project “IBPS RRB Clerk”) was opened by the app
  after the upgrade and migrated in place: `PRAGMA user_version = 7`, 8
  subjects / 41 topics / 1683 blocks / 13 plans preserved,
  `SUM(isRecovery) = 0`, profile `recoveryEnabled = 0`, both new tables empty.
  No test opened `preppilot.db`; all DB tests use isolated names
  (`recovery-migration-test.db`, `recovery-dao-test.db`, `p2-migration-test.db`).
- Device smoke after install: launch clean, no `AndroidRuntime` fatal, Home
  renders the project and the 13-week plan
  (`.opencode/screenshots/r1-home.png`).

**R2 — pure domain (done).**

- `RecoveryPolicy` (`WEEKEND`/`OFF_DAY`/`BALANCED`/`NONE`, 0–25% clamp,
  normalisation, profile mapping).
- `RecoveryWindows`: per-week `U/R/C` math, weekend/off-day/balanced windows,
  proportional 5-minute distribution capped at 60% of a day, first-partial-week
  and <120-minute guards, "content + reserve + placed = usable" invariant.
- `RecoveryEngine`: carry-over detection with session coverage, the
  `max(15, 25%)` unresolved floor, per-topic remaining cap, ignored inactive
  topics, deterministic placement (earliest day, ≤3 topics/day, no tiny tails),
  overflow accounting, `recoveryPreview`.
- `ShieldEngine`: balance/cap, deterministic SplitMix64 roll with the
  documented odds and 60% pity rule, clean-week check (≥90% plan completion
  with logs), streak table.
- `PlanningEngine`: optional `recovery` policy + `existingRecoveryByDate`;
  content is scheduled against `contentMinutesByDate`; `PlanResult.recovery`
  summary and a "Recovery window reserves …" warning.
- `IntegrityChecker`: recovery blocks excluded from plan reconciliation, plus
  report-only checks for minute reconciliation, missing settlements, week
  alignment, negative streaks and shield overspending.

Tests added: `RecoveryPolicyTest` (4), `RecoveryWindowsTest` (8),
`RecoveryEngineTest` (13 + clean-week), `ShieldEngineTest` (7),
`PlanningRecoveryTest` (7), `IntegrityRecoveryTest` (6).

**R3 — repository settlement (done).**

- `recoveryPolicy`, `saveRecoveryPolicy`, `recoveryPreview`,
  `dismissRecovery` (Later), `skipRecovery` (closes blocks `SKIPPED`),
  `settleRecovery` and `settleCleanWeek`.
- `generatePlan` splits locked blocks: recovery locks feed `lockedByTopic` and
  `existingRecoveryByDate` but not `lockedByDate`, so the reserve is never
  counted twice; `totalLockedMinutes` excludes recovery.
- Settlement runs in one transaction: re-validates sources still `PENDING` and
  unlocked, re-runs placement, spends at most one shield per target week,
  writes locked `isRecovery` blocks, marks sources `MOVED`, leaves unplaced work
  `PENDING`, records the cumulative review row, evaluates the source week and
  rolls a shield only on the first batch.
- Refusals are explicit: `ShieldRequiredException` (no write) and
  `RecoveryWindowFullException`.

Tests: `RecoverySettlementTest` (9, instrumentation, isolated DB) covers the
preview, a full settlement, shield refusal/confirmation, second batch in the
same week (no double spend), skip, dismiss, clean-week streak + deterministic
roll, policy round-trip, and a real `generatePlan` with the reserve.

Verification after R2/R3: JVM **292 tests, 0 failures**; instrumentation
**OK (42 tests)**; `lintDebug` re-run at the next checkpoint.

**R4 — setup and Availability UI (done).**

- `ui/components/RecoveryWindowCard.kt`: shared toggle, mode chips
  (`WEEKEND`/`OFF_DAY`/`BALANCED`), off-day picker, 5–25% stepper, live
  "kept free / new content / extra week" math, small-week and
  smaller-than-a-block warnings, shield explainer, text-only semantics.
- Setup wizard step 4: the card sits after the weekly target and before the
  capacity preview; the chosen policy is saved in the same
  `saveAvailability` call (basic path through `saveBasicAvailability`, advanced
  path through `withPolicy` on the profile).
- Availability screen: the same card as its own section; Save persists the
  policy atomically with the rest of availability.
- New projects are created with recovery ON (`WEEKEND`, 10%); projects that
  existed before the feature stay OFF until enabled, matching the migration
  default.

**R5 — Home, review screen and block chips (done).**

- `HomeViewModel.recovery` computes `RecoveryEngine.preview` on
  `Dispatchers.Default`; `dismissRecovery()` backs the "Later" action.
- Home: recovery banner ("Recovery needed" / "Week ends soon", topic count,
  unfinished minutes, this week's window, Review recovery / Later), a shield
  line in the hero card (`2 shields · 4-week streak`), and a recovery line in
  the week card (window, placed minutes and topic count, or "Set up" when off).
- `RecoveryEngine.preview` now reports `dismissedToday`, so "Later" keeps the
  banner quiet for the rest of the day without hiding the work itself.
- `RecoveryScreen` + `RecoveryViewModel`: source-week summary, selectable carry
  list, ignored inactive topics, per-day window with placement chips, overflow
  warning, shield balance/streak card, sticky actions
  (`Fit into recovery window` / `Recover without a shield` with confirmation,
  `Skip these` with confirmation, `Later`), success state and a top-up path
  when new carry appears in the same week.
- Planner: `Weekly recovery` menu item with a pending dot, recovery minutes in
  the capacity card, `Recovery` pill plus lock on recovery blocks, an editor
  note for recovery blocks, and the regeneration banner mentions preserved
  locked recovery blocks.
- Study: `Recovery` pill on today's recovery blocks; logging behaviour is
  unchanged.
- Settings: explicit `Recovery window` row under Availability & planning.
- Integrity: explanatory line that recovery checks are read-only.

**R6 — reminder text, UI accuracy fix and device acceptance (done).**

- `ReminderWorker` now appends `N topic(s) pending recovery — <project>` when
  `repo.recoveryPreview` reports carry-over work (distinct topics), reusing
  the existing daily notification/channel; no new permission or channel.
  `recoveryReminderMessage` is a pure companion helper covered by
  `ReminderMessageTest` (2 JVM tests).
- `RecoveryPreview.shieldSpentThisWeek` distinguishes an actually spent shield
  from recovery without a shield (`RecoveryEngineTest` test added), so the
  review screen now says “Recovered without a shield this week. The
  clean-week streak restarted.” after a no-shield settlement instead of
  claiming a shield was used.

Final verification (after the last code edits):

- `./gradlew :app:testDebugUnitTest` → **296 tests, 0 failures, 0 errors**.
- `./gradlew :app:lintDebug` → **BUILD SUCCESSFUL**.
- `./gradlew :app:assembleDebug` → **BUILD SUCCESSFUL**.
- `adb shell am instrument -w com.preppilot.app.test/androidx.test.runner.AndroidJUnitRunner`
  → **OK (42 tests)**.
- Device launch after install: clean, no `AndroidRuntime` fatal entries.

Device visual acceptance (POCO F5, 19 December 2026). Project
“IBPS RRB Clerk” was left recovery-off (existing-project default); the
Availability toggle flow was exercised and then turned back off. For the
carry-over visuals a temporary fixture was used (three past-week pending blocks,
window enabled, 1h45m window for 2h15m of carry) and the original database was
restored afterwards:

- `r6-recovery-off.png` — Weekly recovery empty state when off with the
  “Turn on … in Availability” path.
- `r6-home-shield-off-state.png`, `r6-availability-off.png` — existing project
  off state; Home hero shows `No shields · no streak yet` and the Week card
  reads `No recovery window · Set up`.
- `r6-availability-on.png`, `r6-availability-card.png` — Recovery card with
  `WEEKEND`/`An off day`/`Spread evenly`, 10% reserve, live math
  (`Kept free: 1h 45m`, `New content: 15h 30m (was 17h 15m)`), shield explainer,
  and Save persisting the policy with availability.
- `r6-home-week-recovery.png`, `r6-planner-capacity.png` — Home Week card
  `Recovery window · Sat–Sun · 1h 45m`; Planner Capacity card shows the same
  reserved window.
- `r6-wizard-recovery-card.png` — setup step 4 with recovery ON by default,
  10%, live reserve/content preview and Continue/Skip.
- `r6-home-recovery-banner.png`, `r6-home-week-ends-soon.png` — Home banner in
  “Recovery needed” and “Week ends soon” forms with topic/minutes/window,
  Review recovery and Later.
- `r6-recovery-review.png`, `r6-recovery-review-window.png` — review screen:
  source-week totals, every carry item with kind/date/minutes, per-day window
  with placement chips, exact overflow copy (`Only 1h 15m fits. 1h does not
  fit — skip or shorten part of it.`), shield card, sticky action bar.
- `r6-recovery-confirm.png` — no-shield confirmation dialog.
- `r6-recovery-success.png` — after accepting: 1h 15m placed (45m Sat 19 Dec,
  30m Sun 20 Dec), 1h overflow stays pending, sources `MOVED`, review
  `SETTLED`, no shield event created, shield card shows “Recovered without a
  shield this week. The clean-week streak restarted.” and streak reset.
- `r6-planner-recovery-block.png` — Planner recovery block carries `Recovery`
  pill + lock and the regeneration note.
- `r6-study-recovery-pill.png` — Study shows the `Recovery` pill on today's
  recovery block with normal Time / Log done actions.
- After restoring the original database: one project “IBPS RRB Clerk”
  (onboardingStep 7), profile `recoveryEnabled = 0 / WEEKEND / 10%`,
  1683 blocks (`SUM(isRecovery) = 0`), 0 reviews, 0 shield events, 0 sessions;
  `r6-restored-home.png`. Focus returned to OpenCode Mobile.

Deferred / not claimed:

- Optional 24-hour **Undo recovery** (stretch item in R6) is not implemented.
- Release-build performance and the 32 ms frame criterion remain unproven
  (debug-only numbers above).
- Reminder delivery was not waited for in real time; the message builder is
  unit-tested and the worker path is wired to the existing daily worker.
- Live TalkBack traversal/font-scale sweep was not repeated; the new card uses
  text-only semantics, labelled controls and standard touch-target sizes.
- Import E/G matrix and earlier P0.2/P0.3/P1.2 screenshots remain deferred as
  recorded in §9f–§9h.

## 9j. Pinned import actions, syllabus performance, clean-week settlement and scoped acceptance (19 December 2026)

Scope: follow-up hardening pass on the existing uncommitted working tree after
`a5a9803`. Nothing was committed, pushed, reset or discarded. The disposable
`QAExam` project was used for UI checks; original app data had **0 projects**.

### Task classification

| Task | Classification | Evidence |
| --- | --- | --- |
| A — pinned AI-import actions | **Done** | `ImportPasteStep` uses `LazyColumn(weight(1f))` plus pinned `ImportPasteActionBar`; `ImportReviewStep` pins `ImportReviewActionBar`; both sit in `imePadding()` containers; validation, `Go to first issue`, `canCommit`, `committing` and repository in-flight guards remain. `ImportWizardScreen.requestExit()` now discards an untouched bootstrap draft on Back. |
| B — syllabus jank | **Done (debug microbenchmark; no release/frame claim)** | `ProgressEngine.ProgressIndex` pre-indexes sessions by topic, expected minutes, resource completion, mastery templates/steps/progress; `SyllabusViewModels` builds `SyllabusContent` on `Dispatchers.Default`, recomputing overview only on snapshot changes and filtering on search/filter; `SyllabusScreen` collects the async flows. |
| C — clean-week settlement | **Done** | `RecoveryPreview` exposes eligibility/existing review; `RecoverySettlement.fromReview`; `RecoveryViewModel.recordCleanWeek()` has a busy guard; explicit confirmation dialog; idempotent `settleCleanWeek()` rejects pending carry and never auto-records on screen open; `settleRecovery()` no-ops when settled and prevents duplicate `EARNED` shield events; `skipRecovery()` preserves completed settlement fields; `RecoveryScreen` handles `hasWork == false` action bar and persisted settlement. |
| D — optional 24-hour Undo | **Deferred (documented)** | Not implemented. Current settlement rows are cumulative per target week and store no per-batch source/recovery block ID lists or pre-settlement snapshots. Safe reversal would need an immutable batch settlement journal (and backup/migration changes) to restore only untouched `MOVED` blocks, delete the batch's generated recovery blocks, reverse shield/streak awards without double-award, and reject Undo after 24 h or a restore. Deferred to avoid a schema v8 change and unsafe data-integrity shortcuts; explicit confirmation + idempotency remain the v1 protections. |
| E — import navigation matrix | **Done (verified; no spec change)** | Matrix below: 8 scenarios plus 20/20 menu-mode cycles and 20/20 bottom-nav cycles. No automatic post-import navigation was added; the spec does not require it. |
| F — scoped visual/accessibility checks | **Done (scoped; residuals recorded)** | Pinned actions checked on full device and temporary 360×640 dp viewport with IME and scrolled warnings; touch targets measured 48 dp; icon buttons, warnings, headings and step progress expose semantics/content descriptions; RecoveryScreen clean-week flow confirmed and persisted; loading/error/success feedback checked; no long-press/tooltip actions exist in the scoped UI. Live TalkBack traversal remains manual. |

### Task B measurements

`ProgressOverviewBenchmarkTest` (debug instrumentation, `PrepPilotPerf`), seed:
200 topics, 4,000 sessions, 6,000 blocks; `ProgressEngine.overview(snapshot)`
timed with warm-up iterations and median/min/max across the sample:

| State | Median | Min | Max |
| --- | ---: | ---: | ---: |
| Baseline | 93,244,323 ns (93.24 ms) | 92,300,989 ns | 104,014,166 ns |
| After `ProgressIndex` + async content flow | 40,080,520 ns (40.08 ms) | 38,355,521 ns | 48,105,521 ns |
| Final connected run (19 Dec 2026) | 39,933,594 ns (39.93 ms) | 38,653,438 ns | 54,824,583 ns |

Median improvement is ~57% (93.24 ms → ~40.0 ms); an earlier baseline run was
114.5 ms. This is a debug on-device microbenchmark, not a release Macrobenchmark
or a 32 ms frame-rate claim. Device check also confirmed Syllabus search with
the IME open.

### Task C device evidence (`QAExam` fixture)

- Seeded a past-week done block (07–13 Dec) and enabled recovery; Home showed
  the clean-week recovery card, and Weekly recovery showed “Clean week ready to
  record” and “Nothing is recorded until you confirm.” (`p5-recovery-clean-week.png`).
- Opening the screen did not settle anything. Tapping `Record clean week`
  opened “Record clean week?” confirmation (`p5-recovery-clean-confirm.png`);
  confirming recorded it once.
- After confirming: shields `1 / 3`, streak `1`, “Clean week recorded”, and
  `Done` / `Open Planner` actions (`p5-recovery-clean-recorded.png`).
  Leaving and reopening showed the persisted settlement and no duplicate
  `Record clean week` button. Automated coverage includes
  `RecoverySettlementTest.cleanWeekRecordsAStreakAndRollsAShield`,
  `cleanWeekSettlementRejectsPendingCarryAndRecordsNothing`,
  `cleanWeekDoesNotDuplicateAnExistingEarnedShieldEvent`,
  `skipAfterSettlementPreservesTheSettlementRecord` (12/12) and
  `RecoveryEngineTest` (18 tests, including preview eligibility/existing state).

### Task E navigation matrix

| # | Scenario | Result |
| --- | --- | --- |
| 1 | Welcome → `Import my syllabus with AI` → parse → review → commit → summary `Done` | Summary opened; `Done` returned to **Home**; no automatic Syllabus navigation. |
| 2 | Syllabus → `Update syllabus with AI` (FULL_UPDATE) → parse → review → commit → summary `Done` | Summary opened; `Done` returned to **Syllabus** (3 topics visible). |
| 3 | Repeat identical FULL_UPDATE → Review no-changes → `Add materials only` → Back | No-changes success banner; `Add materials only` opened materials-only Step 1 (`Add learning materials`); Back returned to **Syllabus** with no stale-draft prompt. |
| 4 | Home imported-syllabus card → `Add learning materials` → Back | Opened materials-only Step 1 with project identity prefilled; Back returned to **Home**; fresh untouched draft discarded. |
| 5 | Summary → `Open planner` → system Back | Planner opened; Back returned to import summary (callback does not pop import). |
| 6 | Summary → `Add more learning materials` | Uses the same `onAddMaterials` callback with `popUpTo(import) { inclusive = true }`; route verified through scenario 3's shared callback and code review. |
| 7 | Import menu modes `INITIAL` / `FULL_UPDATE` / `MATERIALS_ONLY` | 20/20 cycles opened the expected import step; stale drafts cleared via `Start over`; untouched form Back did not leave a resumable draft. |
| 8 | Bottom navigation Home ↔ Planner ↔ Study ↔ Syllabus | 20/20 cycles reached the expected screen marker; no crashes or nav errors. |

### Task A/F scoped visual, IME and accessibility evidence

- Step 3 error state (missing `documentType`) kept raw text, showed human title
  and optional technical details, and did **not** show the pinned action bar.
  Step 3 success showed `Response understood` and pinned `Review and import`.
- With IME open, the paste field scrolled and the pinned action bar remained
  above the keyboard (`p5-paste-success-ime.png`); after closing IME the pinned
  bar stayed in place while warnings/review content scrolled
  (`p5-paste-warnings.png`, `p5-review-warnings-pinned.png`,
  `p5-review-warnings-scrolled.png`).
- Temporary `wm size 720x1280` / `wm density 320` (360×640 dp) kept the pinned
  `Commit import` action bar fully visible (`p5-review-small-screen.png`);
  size/density were reset to physical `1080x2400` / `440`. Residual observation:
  on that 360 dp viewport the review entity row's multi-action strip squeezes
  its title; normal layout/actions remain reachable and this was not changed in
  this pass.
- Touch targets: summary full-width buttons and Back measured 132 px = 48 dp on
  the 440 dpi device; Material3 minimum touch targets are used throughout the
  review/paste/recovery dialogs. Source/UI-XML checks confirm content
  descriptions for Back, step progress (`Step 4 of 4, Review and save`), heading
  semantics, collapse/expand, move up/down, edit/delete, remove material and
  issue severity. No `Tooltip`, `combinedClickable` or `onLongClick` usage
  exists in the scoped screens, so long-press descriptions are N/A; live
  TalkBack/font-scale traversal was not performed.
- Success/error feedback verified: parse failure (`p5-field-debug.png`), parse
  success, review warnings, no-changes banner (`p5-review-nochanges.png`),
  import summary (`p5-import-committed.png`), clean-week recorded snackbar and
  persisted card. Syllabus async filtering screenshot: `p5-syllabus.png`.

### Verification run (19 December 2026)

- `./gradlew :app:testDebugUnitTest --offline` → **BUILD SUCCESSFUL**, **297
  tests, 0 failures, 0 errors, 0 skipped** across 36 classes.
- `ANDROID_SERIAL=127.0.0.1:5555 ./gradlew :app:connectedDebugAndroidTest --offline`
  → **BUILD SUCCESSFUL**, **46 tests completed, 0 skipped, 0 failed**
  (instrumentation XML: 46 tests, 0 failures, 0 errors, 0 skipped; includes
  `ProgressOverviewBenchmarkTest` with the final median above).
- Debug APK smoke launch: clean; `logcat -d -s AndroidRuntime:E '*:F'` showed no
  fatal exception for `com.preppilot.app`.
- Regression coverage retained and green: imports/duplicates (`CommitImportTest`
  10, `ImportWizardViewModelTest` 10, parser/matcher/preview/editor JVM suites),
  backup/export (`BackupManagerTest` 4, `BackupV2Test` 6, `RecoveryBackupTest` 7),
  planner/home (`PlanningEngineTest` 8, `PlanningRecoveryTest` 7,
  `PlanningScenariosTest` 11, Focus planning 2), study tracking/mastery
  (`ProgressEngineTest` 7, `MockEngineTest` 8), recovery/settlement
  (`RecoverySettlementTest` 12, `WeeklyReviewDaoTest` 6,
  `RecoveryMigrationTest` 3, recovery domain JVM suites), resource
  progress/history (`CommitImportTest` resource/video/session/history cases,
  Plan/Progress suites). Navigation checks are in Task E above.
- Note: on this AGP/toolchain, `connectedDebugAndroidTest` removed the installed
  app package after tests. The debug APK was reinstalled with `install -r` and
  launched; because the prior project was disposable `QAExam` and the original
  app state was empty (0 projects), the device is clean at Welcome onboarding.

## 9k. 1.0.0 production release pass (23 December 2026)

Scope: release engineering on top of `76756ac`; no changes to app behaviour.

| Item | Result |
| --- | --- |
| Production signing | `app/build.gradle.kts` reads root `keystore.properties` (gitignored); release `signingConfig` only created when present. Keystore kept outside repo at `/root/.preppilot-release/preppilot-release.jks` (alias `preppilot`, PKCS12 RSA 2048, valid to 2054-05-10). GitHub secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` set. Certificate SHA-256 `23:1D:5B:5C:D5:D8:D3:C3:32:D0:8A:DC:FA:A5:65:3F:FE:E1:31:89:B6:37:3F:0B:CA:A0:1D:5A:9C:08:80:0F`. |
| R8 | `ReminderWorker` constructor keep rule added to `app/proguard-rules.pro`. |
| Compose UI smoke tests | Added `WelcomeScreenTest` (2 tests) and `AppNavigationSmokeTest` (1 test, real `MainActivity`/DB with disposable project and cleanup). Debug-only `kotlinx-coroutines-test` and `META-INF/services/kotlinx.coroutines.CoroutineExceptionHandler` resource fix the instrumentation ServiceLoader failure; release variant stays clean. |
| CI | Added `.github/workflows/android.yml`: push/PR runs JVM tests, `lintDebug`, `lintRelease`, debug/androidTest builds, API 34 emulator `connectedDebugAndroidTest`; `v*` tag builds signed release from secrets, verifies v2 signature/zipalign/SHA-256, installs and launch-smokes the signed APK on an API 34 emulator, uploads artifacts and publishes a GitHub Release. |
| Distribution | Removed stale debug-signed `dist/PrepPilot-1.0.0-debug.apk` and `dist/PrepPilot-1.0.0-release.apk`; release assets live on GitHub Releases. |
| Verification | 297 JVM tests (36 classes) pass; 49 instrumentation tests (10 classes) pass on POCO F5 including the 3 new Compose tests; `assembleDebug`/`assembleDebugAndroidTest` pass; `lintDebug` 0 errors/10 warnings; `lintRelease` 0 errors/24 warnings; `assembleRelease` (R8 + resource shrinking + `lintVitalRelease`) pass; local `apksigner verify` valid v2 signature with production cert (local APK SHA-256 `b4298f1df39d09c17434a2f439230d1597bb1f75574c0018c91cec720ed1c47f`). |
| CI / release published | Tag run [51269363407](https://github.com/tejasmachchhar/PrepPilot/actions/runs/51269363407) on `eff21a4` passed all jobs (build, API 34 emulator instrumentation, signed release + emulator launch smoke) and published [GitHub Release v1.0.0](https://github.com/tejasmachchhar/PrepPilot/releases/tag/v1.0.0). Asset `PrepPilot-v1.0.0-signed.apk` (2,360,422 bytes) downloaded and verified: SHA-256 `9627acb8325c43952362dd5dd5c9fe00751f798442a073f1627a172fd528dbd3`, v2 signature with production cert. CI tuning: 2 GB Gradle/Kotlin heap, KVM udev rule for emulator jobs, single-line release smoke check. |
| Device caveat | Production-signed APK was not installed over the debug-signed app on the phone because uninstalling would delete existing user data; CI emulator launch smoke plus `docs/RELEASE_CHECKLIST.md` cover release install/upgrade verification. |
| Docs | Added `CHANGELOG.md`, `docs/RELEASE_CHECKLIST.md`, `docs/RELEASE_1.0.0_VALIDATION.md`; updated `README.md` (features, build/signing, test counts, schema v7/31 entities, backup v3, limitations, verification summary). |
