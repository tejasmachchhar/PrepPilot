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
| ./gradlew :app:testDebugUnitTest | BUILD SUCCESSFUL - 67 tests, 0 failures, 0 skipped |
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
| ProgressEngineTest | 7 | Actual buckets, accuracy, status precedence, mastery, inactivity, subject/overview/today stats |
| MockEngineTest | 8 | Score, validation, sections, trends, repeated errors, averages |
| DatesTest | 4 | Week starts, week windows, duration formatting, ISO parsing |
| Total | 34 | |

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
- 26 Room entities, schema version 1, exported schema present (app/schemas/.../1.json).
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
   - Added `SyllabusImportParserTest.kt` (17 tests).
2. Exam-specific prompt generator.
   - Added `domain/syllabusimport/SyllabusPromptGenerator.kt`.
   - Added `SyllabusPromptGeneratorTest.kt` (6 tests).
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
   - All 67 unit tests pass.

## 9c. Stage C validation

Stage C automated validation is complete.

- Final report: `docs/FINAL_VALIDATION_REPORT.md`.
- 67 unit tests, 0 failures, 0 skipped.
- Debug and release builds successful.
- `lintDebug` successful.
- Release APK signed and verified.
- Room schema exports present for versions 1, 2 and 3.

Remaining manual/device items are listed in `docs/FINAL_VALIDATION_REPORT.md`.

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
- Unit tests: 67 tests, 0 failures, 0 skipped.
- Debug build: BUILD SUCCESSFUL.
- Release build: BUILD SUCCESSFUL (R8 + resource shrinking + lintVitalRelease).
- Both APKs: valid signature with Android debug certificate.
