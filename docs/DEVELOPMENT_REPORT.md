# PrepPilot — Development Report

**Version:** 1.0.0  
**Date:** 19 November 2026  
**Platform:** Android 8.0+ (API 26), compiled against API 35  
**Stack:** Kotlin, Jetpack Compose, Material 3, Room, Coroutines/Flow, Navigation Compose, DataStore, WorkManager  
**Status:** Release candidate, installable and unit-tested. Workbook methodology reconciliation is pending the reference PDF.

---

## 1. Executive summary

PrepPilot is a complete offline-first preparation planner for Android. It is not
an exam-specific app: exams, stages, subjects, topics, resources, availability,
mastery cycles, activity categories and marking schemes are all user
configuration.

The delivered application includes:

- Guided onboarding with save/resume and a review/feasibility step.
- Multi-project management with a dashboard and switcher.
- A 24-hour capacity model with weekly targets, advanced daily hours, shifts,
  date overrides and routine deductions.
- A planning engine that produces feasibility reports, weekly allocations and
  daily learning/practice/revision blocks.
- Independent tracking of logged time, resource position and mastery.
- A persistent focus timer plus quick logging and a full session history.
- Mock-test scoring, trends, section support and an error/retest log.
- Settings, availability editing, integrity auditing and versioned JSON backup.
- Local-only reminders and light/dark navy UI.
- 33 passing JVM unit tests.
- Debug and R8-minified release APKs.

The one material open item is reconciliation against
`Study_Planner_v3_Master_Workbook.pdf`. That file has not been supplied, so this
report does not claim compliance with content that has not been reviewed.

---

## 2. Deliverables

| Deliverable | Location | Status |
| --- | --- | --- |
| Android source | `app/src/main/java/com/preppilot/app/` | Complete |
| Unit tests | `app/src/test/java/com/preppilot/app/domain/` | 35 tests, all passing |
| Room schema export | `app/schemas/com.preppilot.app.data.db.PrepDatabase/1.json` | Present |
| Build instructions | `README.md` | Present |
| Development report | `docs/DEVELOPMENT_REPORT.md` | This file |
| Debug APK | `dist/PrepPilot-1.0.0-debug.apk` | Signed, installable |
| Release APK | `dist/PrepPilot-1.0.0-release.apk` | R8 build, signed with debug key for review |
| Unsigned release | `app/build/outputs/apk/release/app-release-unsigned.apk` | Build output |

The release APK is signed with the Android debug certificate only so it can be
installed. It is not suitable for Play Store publication without a new signing
key and a new version code.

---

## 3. Requirements traceability

| Requirement | Implementation | Verification |
| --- | --- | --- |
| Kotlin + Compose + Material 3 + MVVM | Entire UI; ViewModel per screen; Material 3 components and navy theme | Builds in debug and release |
| Room persistence | 26 entities, DAOs, version 1 schema exported | Build + generated schema |
| Coroutines/Flow | Repository snapshot flows, ViewModel state, WorkManager worker | Compiles; unit-tested engines |
| Navigation Compose | Bottom tabs and detail routes in `PrepPilotRoot` | Compiles; routes reviewed |
| DataStore | Settings/selected project and persistent timer state | Compiles; timer design reviewed |
| WorkManager | Daily local reminder with time rescheduling and permission guard | Compiles; release lintVital passed |
| No hard-coded exams/subjects | All exam content is user data; only generic activity types/templates seeded | Code review |
| Configurable projects and stages | Project CRUD, multiple exam phases with dates and marking | Wizard + repository review |
| Subjects/topics/subtopics | CRUD, bulk topic entry, priorities, estimates, archive/soft delete | Wizard + syllabus/topic UI |
| Resources (video/playlist/book/PDF) | Resource CRUD, position updates, PDF SAF attach, offline page viewer | Code review; device PDF rendering not run |
| Availability/shifts | Basic/advanced editor, weekly rows, shifts, overrides, deductions | Capacity unit tests + UI review |
| Mastery cycles | Templates/steps, per-topic progress, default template | Progress unit tests |
| Marking schemes | Exam phase fields and mock scoring/validation | Mock unit tests |
| Separate time and mastery | Actual minutes only from sessions; resource position independent; mastery separate | Progress tests |
| Historical sessions preserved | Planning only from `max(today, selected week)`; no recalculation of past logs | Code review + planning test |
| Guided onboarding with resume | Seven steps, `onboardingStep` persistence, continue setup | Code review |
| Mobile-first navy UI, semantic colours + labels | Theme with semantic colours; status pills and text labels; light/dark | Build; visual review pending device |
| 24-hour capacity budget | `CapacityEngine` with work/commute/sleep/routine deductions | 7 capacity tests |
| Planning feasibility | Shortage, overloaded weeks, suggestions | 7 planning tests |
| Weekly allocations and daily blocks | Plan + allocation + block entities and editors | Planning tests + UI review |
| Progress/status precedence | Mastery → overdue → not-yet-due → behind → ahead → on-track | 6 progress tests |
| Mastery engine | Required/optional steps, per-topic completion | Progress tests |
| Mock analytics | Score, percentage, accuracy, trends, averages, sections, error causes | 8 mock tests |
| Backup/restore | Versioned JSON v1, transactional restore, CSV exports | Code review; no automated DB round-trip test |
| Integrity check | Non-destructive audit by severity/category | Code review; not automated |
| Installable APK | Debug APK and signed minified release APK | Signature verified |
| Tests and build instructions | 33 unit tests, README commands | Executed |

---

## 4. Architecture

### 4.1 Module and package layout

Single `:app` module. Packages separate data, domain and UI concerns:

```text
com.preppilot.app
├── data.db       Room entities, DAOs, database, backup DAO
├── data.repo     PrepRepository: the only business API used by ViewModels
├── data.backup   Versioned JSON/CSV backup and restore
├── data.prefs    DataStore settings and TimerStore
├── domain        Pure engines, models, snapshot read model
├── notifications ReminderWorker + ReminderScheduler
└── ui            AppViewModel, navigation, components, screens, theme
```

### 4.2 Dependency injection

Manual injection through `AppContainer` in `PrepPilotApp`. `AppViewModel` exposes
the repository and timer store; screen ViewModels receive them through a small
`viewModelFactory` helper. This avoids code generation and keeps the build
reproducible.

### 4.3 Snapshot read model

`Repository.snapshot(projectId)` combines the tables needed by a project into an
immutable `ProjectSnapshot`. Screens observe one flow instead of a dozen DAO
flows. Mutations call `invalidate()` and the snapshot re-emits.

### 4.4 Date and enum storage

Dates are ISO `yyyy-MM-dd` strings. Enums are stored as stable string constants
and parsed defensively. This keeps backups readable and migrations predictable.

### 4.5 Timer persistence

`TimerStore` uses a separate DataStore file. It stores start time, accumulated
elapsed time and paused state. Elapsed time is derived from the wall clock, so
the timer survives process death without a foreground service. Finishing the
timer logs a session with the `TIMER` source and clears timer state.

---

## 5. Data model

26 Room entities:

```text
ProjectEntity, ExamPhaseEntity, SubjectEntity, TopicEntity, SubtopicEntity,
MasteryTemplateEntity, MasteryStepEntity, TopicMasteryProgressEntity,
StudyResourceEntity, VideoItemEntity, ResourceProgressEntity,
AvailabilityProfileEntity, WeeklyAvailabilityEntity, ShiftPatternEntity,
DailyAvailabilityOverrideEntity, WeeklyStudyPlanEntity,
TopicWeeklyAllocationEntity, DailyPlanBlockEntity, StudySessionEntity,
MockTestEntity, MockSectionScoreEntity, ErrorLogEntity, ActivityTypeEntity,
AppSettingsEntity, NotificationRecordEntity, SyncMetadataEntity
```

Important invariants:

- Project and topic foreign keys cascade; topics use soft deletion to preserve
  session history.
- `StudySession.actualMinutes` is the only source of actual time.
- Resource position is stored in resource/video tables and never creates a
  session, preventing double counting.
- Sessions carry a unique `clientId`, so duplicate submissions are rejected.
- Plan blocks use explicit statuses (`PENDING`, `DONE`, `SKIPPED`, `MOVED`) and
  can be locked, moved or edited.
- Backup restore clears children before parents and re-inserts with original IDs
  inside one transaction.

---

## 6. Engines

### 6.1 CapacityEngine

- Basic mode treats configured hours as net availability.
- Advanced mode starts from 24 hours and subtracts work, commute, sleep,
  exercise, meals/chores and other commitments; requested study is capped at the
  remaining free time with a warning.
- Shifts select work blocks by weekday bit mask; an override wins over the
  weekly row for a date.
- Bonus time is separately reported and suppressed when bonus is disabled.
- A missing profile returns zero capacity plus an explicit warning rather than
  inventing hours.

### 6.2 PlanningEngine

1. Remaining minutes = estimate − logged minutes − locked future minutes.
2. Weekly usable capacity = real capacity × utilisation × (1 − buffer).
3. Weighted allocation by priority and deadline urgency, capped at remaining
   work, with leftover flowing to other topics.
4. Daily spread proportional to each day's capacity.
5. Each slice split into learning, practice and revision.
6. Feasibility report with workload, capacity, scheduled time, shortage,
   overloaded weeks and corrective suggestions.

Assumption: topic `estimatedHours` covers the full learning + practice + revision
effort. Mastery cycles do not add hidden hours. This assumption is documented in
code and the UI.

### 6.3 ProgressEngine

Single source of truth for topic/subject/project progress and status. Status
precedence: mastered → overdue → not yet due → behind → ahead → on track.
Skipped sessions are excluded from actual time. Resource completion and mastery
are reported separately. Inactivity warnings use the configured day threshold.

### 6.4 MockEngine

Net score = correct × marks − incorrect × negative marking. Provides score
percentage, accuracy, trends, averages, section validation, repeated-error
topics and unresolved-error counts.

### 6.5 IntegrityChecker

Read-only audit across configuration, dates, stages, syllabus, planning totals,
sessions, resources, mocks, mastery templates, settings and availability.
Issues are categorised as errors, warnings or notes; nothing is auto-repaired.

---

## 7. User experience

- **Welcome** explains the offline model and offers restore.
- **Wizard** uses seven steps with progress, validation, save/resume and a final
  feasibility review before generating the first plan.
- **Home** shows countdown, today/week progress, planned vs actual charts,
  subject cards, status cards, setup banner, project switcher and all-project
  dashboard.
- **Planner** supports week navigation, capacity preview, allocations, day
  blocks, add/edit/move/lock/skip/delete, generate plan and clear future plan.
- **Study** shows the persistent timer and quick log, plus today's plan and
  session history.
- **Syllabus** supports search, filters, subject cards, topics, archives and
  progress summaries.
- **Topic** is the deep workspace: progress vs target, mastery cycles, resources,
  PDF attachment and reader, subtopics, notes, history, edit/delete.
- **Insights** combines mocks, score/accuracy trends, error patterns and the
  error log.
- **Settings** covers project details, re-entry to exam/syllabus setup, theme,
  planning defaults, notification time/options, activity types, availability,
  backup, integrity and Planner entry.
- **Availability** supports both capacity modes, routine deductions, shifts,
  overrides and a live weekly capacity preview.

Semantic colours are paired with text labels (for example status pills and
severity names), so meaning is not carried by colour alone.

---

## 8. Verification log

Commands executed in this environment and their results:

| Command | Result |
| --- | --- |
| `./gradlew :app:assembleDebug` | BUILD SUCCESSFUL |
| `./gradlew :app:testDebugUnitTest` | BUILD SUCCESSFUL — 35 tests, 0 failures, 0 skipped |
| `./gradlew :app:assembleRelease` | BUILD SUCCESSFUL — R8, resource shrinking, `lintVitalRelease` passed |
| `apksigner verify --print-certs dist/PrepPilot-1.0.0-release.apk` | Valid signature, Android debug certificate |
| APK sizes | Debug ≈ 19 MB; minified release ≈ 2.0 MB |

### Test inventory

| Test class | Tests | Focus |
| --- | ---: | --- |
| `CapacityEngineTest` | 7 | Advanced cap, off days, basic mode, bonus suppression, overrides, missing profile, weekly shifts |
| `PlanningEngineTest` | 8 | Capacity/estimate matching, activity split, logged/locked shortages, date bounds, allocation caps, daily spread |
| `ProgressEngineTest` | 7 | Actual buckets, accuracy, status precedence, mastery, inactivity, subject/overview/today stats |
| `MockEngineTest` | 8 | Score, validation, sections, trends, repeated errors, averages |
| `DatesTest` | 4 | Week starts, week windows, duration formatting, ISO parsing |
| **Total** | **33** | |

### Not executed

- Installation/launch on a physical device or emulator.
- Compose UI/instrumentation tests.
- Room backup round-trip instrumentation test.
- Real PDF rendering, SAF permission survival and notification delivery on a
  device.
- Stress/performance testing with thousands of sessions.

These are device-dependent and should be part of the next acceptance run.

---

## 9. Known gaps and deviations

1. **Workbook reconciliation pending.** The reference PDF was not supplied.
   The methodology currently follows the written brief plus the documented
   assumptions. This report should be revised after the workbook is reviewed.
2. **Mock section entry UI.** The schema, repository, validation and analytics
   support per-section scores; the current mock form captures the overall
   result. A section editor remains.
3. **Cloud sync.** Only a non-blocking `SyncMetadata` state and local-only
   placeholder exist. No provider was requested; local backup is complete.
4. **No device UI acceptance run.** Builds and unit tests pass, but visual layout,
   font scaling, dark mode and touch targets on a real phone still need review.
5. **PDF backup portability.** JSON backups do not embed PDFs; URI permissions
   may not survive a move to another device.
6. **Release signing.** The review APK is debug-signed. A production keystore and
   versioning policy are required before distribution.

---

## 10. Security, privacy and reliability

- No network permission is required for the core app. All data stays in the
  local Room database.
- Reminders are local WorkManager notifications, guarded by Android 13+
  permission checks.
- Backups are written only where the user chooses through the system document
  picker.
- Restore validates format/version and is transactional.
- Unique client IDs prevent duplicate session submissions.
- History is protected from recalculation by design and by the integrity audit.

---

## 11. Handover checklist

1. Install `dist/PrepPilot-1.0.0-release.apk` on an API 26+ device.
2. Create a small project, complete all wizard steps, generate a plan and log a
   session with the timer.
3. Change availability and regenerate; confirm past sessions and completed
   blocks are unchanged.
4. Export a JSON backup, restore it on the same device and verify totals.
5. Attach a PDF, leave the app, reopen it and confirm the URI still opens.
6. Run the integrity audit and review warnings.
7. On a second project, confirm the project switcher and all-project dashboard.
8. Supply `Study_Planner_v3_Master_Workbook.pdf` for methodology comparison.

---

## 12. File inventory (key files)

```text
app/src/main/java/com/preppilot/app/
├── PrepPilotApp.kt
├── MainActivity.kt
├── data/db/Entities.kt
├── data/db/Daos.kt
├── data/db/PrepDatabase.kt
├── data/repo/PrepRepository.kt
├── data/backup/BackupManager.kt
├── data/prefs/TimerStore.kt
├── domain/CapacityEngine.kt
├── domain/PlanningEngine.kt
├── domain/ProgressEngine.kt
├── domain/MockEngine.kt
├── domain/Integrity.kt
├── domain/Snapshot.kt
├── notifications/ReminderWorker.kt
├── ui/PrepPilotRoot.kt
├── ui/AppViewModel.kt
├── ui/screens/WizardScreen.kt / WizardViewModel.kt
├── ui/screens/HomeScreen.kt / HomeViewModel.kt
├── ui/screens/PlannerScreen.kt / PlannerViewModel.kt
├── ui/screens/StudyScreen.kt / StudyViewModel.kt
├── ui/screens/SyllabusScreen.kt / SyllabusViewModels.kt
├── ui/screens/TopicScreen.kt / PdfReader.kt
├── ui/screens/InsightsScreen.kt / InsightsViewModel.kt
├── ui/screens/SettingsScreen.kt / SettingsViewModel.kt
├── ui/screens/AvailabilityScreen.kt / AvailabilityViewModel.kt
├── ui/screens/BackupScreen.kt
├── ui/screens/IntegrityScreen.kt / IntegrityViewModel.kt
└── ui/theme/Theme.kt
```

Total production Kotlin: 16,693 lines across 45 files; tests:
775 lines across 6 files.

---

## 13. Independent audit note (19 November 2026)

This report's build, test and APK claims were independently re-verified against
the repository:

- `./gradlew :app:testDebugUnitTest` — BUILD SUCCESSFUL, 35 tests, 0 failures.
- `./gradlew :app:assembleDebug` — BUILD SUCCESSFUL.
- `./gradlew :app:assembleRelease` — BUILD SUCCESSFUL (R8 + `lintVitalRelease`).
- Both APKs in `dist/` carry a valid Android debug-certificate signature.

The application compiles and the reported tests exist and pass. Production Kotlin
is 16,693 lines across 45 files (previously stated as approximately 16,500) and
tests are 775 lines across 6 files (previously approximately 750).

Known gaps remain unchanged: workbook reconciliation is pending, the mock form
does not yet provide a per-section editor, PDFs are not embedded in backups,
and no device acceptance run has been performed. See
`docs/IMPLEMENTATION_STATUS.md` and `docs/MASTER_SPECIFICATION.md`.

---

## 14. Final hardening pass — import actions, performance, recovery settlement and acceptance (19 December 2026)

This pass completed the remaining in-scope work on the existing uncommitted
working tree after `a5a9803`; no commit, push, reset or discard was performed.
Detailed evidence is recorded in `docs/IMPLEMENTATION_STATUS.md` §9j.

| Task | Classification | Summary |
| --- | --- | --- |
| A — pinned AI-import actions | Done | Step 3 `Review and import` and Step 4 `Commit import` now live in pinned action bars outside the scrolling warning/review content; IME insets and navigation-bar insets are respected. Validation messages, `Go to first issue`, `canCommit`/`committing` guards and repository in-flight deduplication remain intact. Untouched draft Back now discards the bootstrap draft. |
| B — syllabus performance | Done (debug microbenchmark) | `ProgressEngine.ProgressIndex` pre-indexes snapshot data; `SyllabusViewModels` computes overview on `Dispatchers.Default` only when the snapshot changes and filters search/filter changes asynchronously. See numbers below. |
| C — clean-week settlement | Done | Explicit `Record clean week` confirmation wired to `RecoveryViewModel.recordCleanWeek()`/`settleCleanWeek()`; never auto-called on screen open; busy/idempotency/double-shield guards and skip preservation added; `RecoveryScreen` action bar handles empty/no-work state and shows the persisted settlement. |
| D — optional 24-hour Undo | Deferred | Settlement rows are cumulative per target week with no per-batch source/recovery block IDs or reversal snapshot. Safe Undo requires an immutable batch journal and backup/migration support; implementing it without that would risk restoring already-used blocks or double-awarding shields/streak. Deferred with rationale in §9j and the weekly recovery plan. |
| E — import navigation | Done (verified) | 8-scenario matrix passed (Welcome → Home with no auto-navigation, FULL_UPDATE Done → Syllabus, no-changes → materials-only → Back, Home materials entry → Back, summary Open planner → Back, shared Add materials callback, 20/20 import menu-mode cycles, 20/20 bottom-nav cycles). |
| F — scoped visual/accessibility | Done (scoped) | Pinned bars verified at full size, with IME, while scrolling warnings, and on a temporary 360×640 dp viewport; touch targets measured 48 dp; semantics/content descriptions verified for step progress, headings and icon actions; clean-week confirmation/recorded states and loading/error/success feedback checked. Live TalkBack traversal remains manual; no long-press/tooltip actions exist in the scoped UI. |

**Task B before/after (debug on-device `ProgressOverviewBenchmarkTest`, 200
topics / 4,000 sessions / 6,000 blocks):**

| State | Median | Min | Max |
| --- | ---: | ---: | ---: |
| Baseline | 93.24 ms | 92.30 ms | 104.01 ms |
| After optimization (first run) | 40.08 ms | 38.36 ms | 48.11 ms |
| After optimization (final connected run) | 39.93 ms | 38.65 ms | 54.82 ms |

Median improved ~57%. These are debug microbenchmark measurements, not a
release Macrobenchmark or 32 ms frame-rate claim.

**Final verification:**

- `./gradlew :app:testDebugUnitTest --offline` → **BUILD SUCCESSFUL**, 297
  tests, 0 failures, 0 errors, 0 skipped (36 classes).
- `ANDROID_SERIAL=127.0.0.1:5555 ./gradlew :app:connectedDebugAndroidTest --offline`
  → **BUILD SUCCESSFUL**, 46 tests completed, 0 skipped, 0 failed.
- Debug APK launch smoke clean; no fatal `AndroidRuntime` entries for
  `com.preppilot.app`. `connectedDebugAndroidTest` removed the installed app on
  this toolchain; the debug APK was reinstalled with `install -r`, and the
  device is back at fresh Welcome onboarding (previous QA project was
  disposable; original app data was empty).
- Screenshots are under `.opencode/screenshots/p5-*.png` (ignored by git).

Residual notes: the 360 dp compact viewport showed the review entity row's
action strip squeezing its title (pinned bars themselves stayed fully visible);
live TalkBack/font-scale traversal and release Macrobenchmark remain manual
follow-ups.
