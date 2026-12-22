# PrepPilot - Master Specification

**Status:** Consolidated from repository documentation and source.
**Version target:** 1.0.0 (versionCode = 1)
**Platform:** Android 8.0+ (API 26), compiled against API 35
**Original reference workbook:** Study_Planner_v3_Master_Workbook.pdf - not supplied. A user-transcribed methodology is reconciled in `docs/WORKBOOK_RECONCILIATION.md`. Requirements that still depend on the original PDF are marked **[WORKBOOK-UNAVAILABLE]**.

This document consolidates the intended product requirements that can be established from the available project documentation (README.md, docs/DEVELOPMENT_REPORT.md) and the implemented source. It does not invent requirements. Items that can only be confirmed against the missing workbook are marked [WORKBOOK-UNAVAILABLE].

## 1. Product vision

PrepPilot is an offline-first, configuration-driven Android exam-preparation planner and tracker. Nothing about a particular exam is hard-coded: exams, stages, subjects, topics, resources, availability, activity types, mastery cycles and marking schemes are all user configuration.

The app must work fully offline. All data stays in the local Room database. Reminders are local-only.

## 2. Non-functional requirements

- Offline-first: no network permission required for core functionality.
- Persistence: Room database, schema version 5, 28 entities, exported schemas 1–5.
- Architecture: Kotlin, Jetpack Compose, Material 3, MVVM, Room, Coroutines/Flow, Navigation Compose, DataStore, WorkManager.
- Manual DI: AppContainer in PrepPilotApp; no Hilt.
- Pure engines: capacity, planning, progress, mock calculations are plain Kotlin and unit-testable.
- Accessibility/semantics: semantic colours are paired with text labels; meaning is not carried by colour alone.
- Theme: light/dark/system navy Material 3 theme.
- Performance: PDF reader renders one page at a time to keep memory bounded.
- Privacy: backups are written only where the user chooses through the system document picker.
- Compatibility: Android 8.0+ (API 26), target/compile API 35.

## 3. Core domain requirements

### 3.1 Projects
- Multiple preparation projects, one selected at a time.
- Project switcher and all-projects combined dashboard.
- Archive flags.
- Guided setup that can be resumed.

### 3.2 Exams / stages
- Multiple exam stages per project.
- Each stage: name, date, preparation deadline, total questions, duration, maximum marks, marking scheme (marks per correct, negative marking).
- Countdown reminders for stages within 7 days.

### 3.3 Syllabus
- Subjects with name, priority, phase link, notes.
- Topics with estimated hours, target completion date, priority, archive/soft delete.
- Subtopics with estimated hours.
- Bulk topic entry.
- Search and filters in syllabus screen.

### 3.4 Mastery
- Configurable mastery templates and ordered cycles/steps.
- Required/optional steps.
- Per-topic progress.
- Default template setting.
- Mastery status feeds topic status.

### 3.5 Resources
- Types: video, playlist, book, PDF, notes.
- Resource CRUD with title, type, total units (minutes/pages), URL/URI.
- PDF attach via Android document picker (SAF).
- Built-in offline PDF reader.
- Independent content position and completion.
- Resource progress records with start/end unit, minutes spent, note.
- Video items with duration and watched minutes.

### 3.6 Availability
- Basic mode: weekly target hours treated as net availability.
- Advanced mode: 24-hour model subtracting work, commute, sleep, exercise, meals/chores and other commitments; requested study capped at remaining free time with warning.
- Weekly rows per weekday.
- Shift patterns selected by weekday bit mask.
- Date overrides replacing weekly row for a date.
- Bonus time control.
- Routine deductions.
- Live weekly capacity preview.

### 3.7 Planning
- Feasibility report: total workload, capacity, scheduled time, shortage, overloaded weeks, suggestions.
- Weekly allocations per topic.
- Daily learning/practice/revision blocks.
- Editable/movable/lockable/skippable/deletable blocks.
- Manual block creation.
- Regeneration of future work only; historical sessions never recalculated.
- Plans generated from max(today, selected week) (or project start if later).

### 3.8 Study log
- Persistent focus timer surviving process death.
- Quick manual log.
- Session history.
- Question totals (attempted/correct/incorrect).
- Block completion on session log.
- Deduplication by client id.

### 3.9 Progress and status
- ProgressEngine is single source of truth.
- Status precedence: Done (mastered) -> Overdue -> Not yet due -> Behind -> Ahead -> On track.
- Actual time only from StudySession.actualMinutes.
- Skipped sessions excluded.
- Inactivity warnings after configured days.
- Resource completion and mastery reported separately.

### 3.10 Mock tests and errors
- Mock tests with overall and per-section scores (schema/repository/analytics).
- Net score = correct x marks - incorrect x negative marking.
- Score percentage, accuracy, trends, averages, section validation.
- Error log with cause categories, statuses, retests, repeated-error topics.
- Currently: overall result entry only (section editor missing).

### 3.11 Dashboard
- Home: countdown, today/week progress, planned vs actual charts, subject cards, status cards, setup banner, project switcher, all-project dashboard.
- Combined overview across projects.

### 3.12 Backup / restore / export
- Versioned JSON v1 containing every table.
- Restore validates format/version and applies whole file in one transaction.
- Dangling rows dropped with warnings.
- Sessions and syllabus CSV snapshots (not restorable).
- JSON backups do not embed PDFs.

### 3.13 PDF reader and permissions
- Offline rendering via android.graphics.pdf.PdfRenderer.
- One page at a time.
- Persistable URI permission requested.

### 3.14 Notifications
- Local-only daily WorkManager notification.
- Exam countdown, today's plan, due retests.
- Android 13+ permission handling.
- User-configurable time and options.

### 3.15 Settings
- Project details edit.
- Re-entry to exam/syllabus setup.
- Theme (light/dark/system).
- Planning defaults (learning share, revision share, utilisation, buffer, tolerance, week start, mastery default).
- Notification time/options.
- Configurable activity types (name, category, question-stat requirement).
- Availability entry.
- Backup entry.
- Integrity audit entry.

### 3.16 Integrity auditing
- Read-only audit across configuration, dates, stages, syllabus, planning totals, sessions, resources, mocks, mastery templates, settings, availability.
- Issues categorised as errors/warnings/info (or notes).
- Nothing auto-repaired.

## 4. Data model requirements

26 Room entities (schema v1):
ProjectEntity, ExamPhaseEntity, SubjectEntity, TopicEntity, SubtopicEntity, MasteryTemplateEntity, MasteryStepEntity, TopicMasteryProgressEntity, StudyResourceEntity, VideoItemEntity, ResourceProgressEntity, AvailabilityProfileEntity, WeeklyAvailabilityEntity, ShiftPatternEntity, DailyAvailabilityOverrideEntity, WeeklyStudyPlanEntity, TopicWeeklyAllocationEntity, DailyPlanBlockEntity, StudySessionEntity, MockTestEntity, MockSectionScoreEntity, ErrorLogEntity, ActivityTypeEntity, AppSettingsEntity, NotificationRecordEntity, SyncMetadataEntity.

Invariants:
- Project and topic foreign keys cascade; topics use soft deletion to preserve session history.
- StudySession.actualMinutes is the only source of actual time.
- Resource position stored in resource/video tables; never creates a session.
- Sessions carry unique clientId; duplicate submissions rejected.
- Plan blocks use explicit statuses (PENDING, DONE, SKIPPED, MOVED) and can be locked, moved or edited.
- Backup restore clears children before parents and re-inserts with original IDs inside one transaction.

## 5. Engine requirements

### 5.1 CapacityEngine
- Basic mode treats configured hours as net availability.
- Advanced mode starts from 24 hours and subtracts work, commute, sleep, exercise, meals/chores and other commitments; requested study capped at remaining free time with warning.
- Shifts select work blocks by weekday bit mask; override wins over weekly row for a date.
- Bonus time separately reported and suppressed when bonus disabled.
- Missing profile returns zero capacity plus explicit warning.

### 5.2 PlanningEngine
1. Remaining minutes = estimate - logged minutes - locked future minutes.
2. Weekly usable capacity = real capacity x utilisation x (1 - buffer).
3. Weighted allocation by priority and deadline urgency, capped at remaining work, leftover flows to other topics.
4. Daily spread proportional to each day's capacity.
5. Each slice split into learning, practice and revision.
6. Feasibility report with workload, capacity, scheduled time, shortage, overloaded weeks and corrective suggestions.

Assumption: topic estimatedHours covers full learning + practice + revision effort. Mastery cycles do not add hidden hours. [WORKBOOK-UNAVAILABLE] whether the original workbook agrees with this assumption.

### 5.3 ProgressEngine
Single source of truth for topic/subject/project progress and status. Status precedence: mastered -> overdue -> not yet due -> behind -> ahead -> on track. Skipped sessions excluded. Resource completion and mastery reported separately. Inactivity warnings use configured day threshold.

### 5.4 MockEngine
Net score = correct x marks - incorrect x negative marking. Provides score percentage, accuracy, trends, averages, section validation, repeated-error topics, unresolved-error counts.

### 5.5 IntegrityChecker
Read-only audit across configuration, dates, stages, syllabus, planning totals, sessions, resources, mocks, mastery templates, settings and availability. Issues categorised as errors, warnings or notes; nothing auto-repaired.

## 6. Configuration defaults

| Setting | Default |
| --- | --- |
| Learning share | 45% |
| Revision share of non-learning | 35% |
| Planning utilisation | 85% |
| Weekly buffer | 12% |
| Behind tolerance | 1 hour (absolute) |
| Inactivity warning | 10 days |
| Maximum daily study | 600 minutes |
| Daily topic focus | 3 topics (configurable) |
| Minimum study block | 45 minutes (configurable) |
| Week starts | Monday |
| Accuracy weak / strong | below 50% / from 75% |
| Minimum questions for accuracy | 10 |
| Daily reminder | 07:30, local-only |

Activity types are configurable. Built-in types seeded once.

## 7. Requirements that cannot be verified from available references

The following are known open items whose authoritative reference is unavailable or not implemented. They are not claimed as complete.

1. Workbook reconciliation - Study_Planner_v3_Master_Workbook.pdf has not been supplied. All methodology requirements, formulas, tolerances and expected behaviours beyond the written brief and documented assumptions are [WORKBOOK-UNAVAILABLE]. This includes whether estimatedHours should cover learning+practice+revision, whether mastery cycles should add hidden hours, and any additional planning/progress rules.
2. Mock section entry UI - schema, repository, validation and analytics support sections, but the mock entry screen captures only the overall result. A section editor remains to be implemented.
3. Cloud sync - only a non-blocking SyncMetadata state and local-only placeholder exist. No provider was requested; local backup is complete.
4. Device UI acceptance - builds and unit tests pass, but visual layout, font scaling, dark mode and touch targets on a real phone remain unverified.
5. PDF backup portability - JSON backups do not embed PDFs; URI permissions may not survive a move to another device.
6. Release signing - review APK is debug-signed. A production keystore and versioning policy are required before distribution.

## 8. Verification baseline

Verified in this environment on 19 November 2026:
- ./gradlew :app:testDebugUnitTest - BUILD SUCCESSFUL, 33 tests, 0 failures.
- ./gradlew :app:assembleDebug - BUILD SUCCESSFUL.
- ./gradlew :app:assembleRelease - BUILD SUCCESSFUL (R8 + lintVitalRelease).
- apksigner verify - both APKs validly signed with the Android debug certificate.

Not verified: installation on a physical phone or emulator, UI interaction, PDF rendering on a device, notification delivery timing, backup round-trip instrumentation, stress/performance with thousands of sessions.

## 9. AI-assisted syllabus import and automated planning (Stage A design)

Stage A design documents are available:

- `docs/AI_SYLLABUS_IMPORT_SPECIFICATION.md`
- `docs/AUTOMATED_STUDY_PLANNING_SPECIFICATION.md`
- `docs/IMPLEMENTATION_PLAN_AI_PLANNING.md`

The intended workflow is:

1. Identify the exam and target post/stage.
2. Generate an exam-specific AI research prompt.
3. Use an external AI assistant outside PrepPilot.
4. Paste the structured JSON response into PrepPilot.
5. Parse, validate and review the syllabus.
6. Confirm and persist the syllabus.
7. Configure study profile and availability.
8. Estimate workload using transparent, editable assumptions.
9. Generate weekly and daily plans using the existing capacity and planning engines.
10. Review, adjust and activate the plan.
11. Track progress through the existing PrepPilot tracking system.

Constraints:

- Offline-first: no AI API, subscription, internet connection or cloud account is required.
- Imported AI data is not authoritative exam fact.
- Unknown values remain null/unknown.
- User confirmation is required before import and plan activation.
- Existing methodology and historical data must be preserved.
