# Changelog

All notable changes to PrepPilot are documented in this file. The project follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/) style and uses the version
in `app/build.gradle.kts` (`versionName`).

## [1.1.0] - 2026-12-31

Guided AI Plan import, plan viewer and interactive day-by-day tracker.

### Added

- Guided AI plan import flow: intake form, versioned prompt copy
  (`guided-plan-v1`, schema/version 1), AI reply paste with checklist-aware
  parsing, validation, editable review and transactional import of a guided
  plan into a project.
- Read-only guided plan viewer reachable from Home and after import, with
  exam pattern, parts/marking scheme, day-by-day schedule, revision cycle,
  checklist and mock schedule.
- Guided day-by-day tracker with injected today date: today card, all-days
  navigation, row-level technical/Part A manual ticks, checklist items, lazy
  one-time syllabus topic resolution for practice logging, manual practice
  session logging into the existing session log (with client-id deduplication),
  revision cycle tasks with done/skip/undo and practice launch, MCQ progress
  and mock result tracking.
- Pure guided tracker and mock scoring domain engines
  (`GuidedPlanTracker`, `GuidedMockScoring`) supporting counts or manual marks
  modes, part-wise qualifying/target thresholds, and linked `MockTest` creation
  in counts mode while keeping manual results tracker-only.
- Room schema version 9 with guided plan and tracker tables (migration 8 → 9),
  backup format v5 with tracker export/restore and v4 fallback warnings,
  dangling-reference cleanup, and integrity checks for guided tracker data.

### Changed

- Home shows a guided plan card with primary “Open tracker” and secondary
  “View full plan” actions; the guided plan screen has a shortcut to today’s
  tracker.
- Logging guided practice sessions never ticks tasks automatically; manual
  ticks stay explicit and session counts are shown alongside.
- Backup format bumped to v5; older v4 backups restore with empty tracker
  progress and a warning.

### Testing

- Added JVM tests for guided plan parsing/validation, prompt building, tracker
  state, mock scoring, backup codecs, integrity checks and tracker ViewModel.
- Added instrumentation tests for guided plan import, migration 8 → 9,
  tracker repository operations, backup v5/v4/dangling cleanup and tracker
  Compose flow.

## [1.0.0] - 2026-12-23

First production release, distributed as a signed APK on GitHub Releases.

### Added

- Offline-first, configuration-driven exam preparation planner and tracker for
  Android 8.0+ (API 26), built with Kotlin, Jetpack Compose, Material 3, Room,
  Coroutines/Flow, Navigation Compose, DataStore and WorkManager.
- Multi-project setup with guided seven-step wizard, save/resume and project
  switcher; all-projects dashboard, archive flags and combined views.
- Exams and exam stages with dates, deadlines, question counts, duration, maximum
  marks and marking schemes.
- Subjects, topics and subtopics with priorities, estimates, target completion
  dates, archives, soft deletion and bulk entry.
- Configurable mastery templates and ordered cycles with per-topic progress,
  required/optional steps and a default template.
- Resource tracking for videos, playlists, books, PDFs and notes; system document
  picker for PDFs and a built-in offline PDF reader using `PdfRenderer`;
  independent content position and completion tracking.
- Basic and advanced weekly availability, shift patterns, date overrides,
  sleep/commute/chores deductions, bonus-time suppression and a 24-hour capacity
  model.
- Automated planning engine with feasibility report, weekly allocations, daily
  learning/practice/revision blocks, editable/movable/lockable/skippable/
  deletable blocks, focus limits, minimum block length, prerequisites and
  future-only regeneration. Historical logged work is never recalculated.
- Persistent focus timer that survives process death, quick manual logging,
  session history, question totals, block completion and client-id deduplication.
- Progress/status engine (`Done`, `Overdue`, `Not yet due`, `Behind`, `Ahead`,
  `On track`) with absolute-hour tolerance and inactivity warnings.
- Mock tests with section scores, score and accuracy trends, error log with
  causes/statuses/retests, and repeated-error topic detection.
- Weekly recovery workflow: weekly review, recovery preview, explicit
  clean-week settlement, streak tracking and shield awards (`RecoveryEngine`,
  `RecoverySettlement`, `ShieldEngine`). Settlement requires confirmation and is
  idempotent; opening the screen never records anything automatically.
- AI-assisted syllabus import v2 (initial, full update and materials-only modes):
  prompt generation, paste/parse with validation and field-level errors,
  duplicate matching, conflict resolution, editable preview and pinned commit
  actions. Import commits are transactional with in-flight/duplicate guards.
- Versioned JSON backup/restore (format v3, backward compatible with v1/v2),
  session and syllabus CSV export, and a read-only integrity audit.
- Local-only daily reminder via WorkManager (exam countdown, today's plan, due
  retests) with Android 13+ notification permission handling and a keep rule for
  `ReminderWorker` under R8.
- Production release signing configuration driven by a gitignored
  `keystore.properties`; signed APK built and published by GitHub Actions on
  `v*` tags.
- Compose UI smoke tests (`WelcomeScreenTest`, `AppNavigationSmokeTest`) plus
  the existing on-device instrumentation suites.

### Changed

- Default learning/practice split is 45/55, revision is 35% of the non-learning
  remainder, utilisation 85%, weekly buffer 12%, behind tolerance 1 hour and week
  start Monday.
- Room database is schema version 7 (31 entities) with exported schemas and
  migrations from version 1.
- `lintRelease`/`lintVitalRelease` are clean of errors for the release build.

### Testing

- 297 JVM unit tests across 36 classes.
- 49 instrumentation tests across 10 classes on a POCO F5 (Android 17), including
  database migrations, repository commits, recovery settlement and Compose UI
  smoke flows.
- GitHub Actions workflow runs unit tests, `lintDebug`, `lintRelease`, debug and
  androidTest builds, emulator-connected instrumentation tests, and a signed
  release build with signature/checksum verification and a launch smoke on an
  API 34 emulator.

### Known limitations

- The reference methodology workbook has not been supplied; the app follows the
  written specification and documented assumptions.
- Mock entry captures the overall result; per-section scores are supported by the
  schema, repository and analytics but not yet by the entry form.
- No cloud sync provider; backup/restore is local JSON/CSV.
- PDF files are referenced by Android document URIs and are not embedded in
  JSON backups; URIs may not reopen on another device.
- Recovery settlement Undo within 24 hours is deferred (see
  `docs/IMPLEMENTATION_STATUS.md` §9j).
- Live TalkBack traversal, release frame-rate benchmarking and exact notification
  delivery timing remain manual verification items.

### Signing / upgrade note

Release APKs are signed with the PrepPilot production key (certificate SHA-256
`23:1D:5B:5C:D5:D8:D3:C3:32:D0:8A:DC:FA:A5:65:3F:FE:E1:31:89:B6:37:3F:0B:CA:A0:1D:5A:9C:08:80:0F`).
They cannot be installed over a debug-signed build; export a JSON backup, uninstall
the old build, install the release APK and restore. See `docs/RELEASE_CHECKLIST.md`.

[1.1.0]: https://github.com/tejasmachchhar/PrepPilot/releases/tag/v1.1.0
[1.0.0]: https://github.com/tejasmachchhar/PrepPilot/releases/tag/v1.0.0
