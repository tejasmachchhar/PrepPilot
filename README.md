# PrepPilot

PrepPilot is an offline-first Android exam-preparation planner and tracker. It is
configuration-driven: exams, stages, subjects, topics, resources, availability,
activity types, mastery cycles and marking schemes all come from the person using
the app. Nothing about a particular exam is hard-coded.

The app is written in Kotlin with Jetpack Compose, Material 3, MVVM, Room,
Coroutines/Flow, Navigation Compose, DataStore and WorkManager. It targets Android
8.0+ (API 26) and compiles against API 35.

---

## 1. What the app does

| Area | Capability |
| --- | --- |
| Projects | Multiple preparation projects, one selected at a time, project switcher, all-projects dashboard, archive flags, guided setup that can be resumed |
| Exams | Multiple exam stages with date, preparation deadline, questions, duration, maximum marks and marking scheme |
| Syllabus | Subjects, topics, subtopics, priorities, estimated hours, target completion dates, archives and soft deletion; AI-assisted import v2 (initial, full update, materials-only) with validation, duplicate matching, preview/edit and pinned review actions |
| Mastery | Configurable mastery templates and ordered cycles, per-topic progress, required/optional steps, default template setting |
| Resources | Videos, playlists, books, PDFs and notes; attach PDFs with Android's document picker; built-in offline PDF reader; independent content position and completion |
| Availability | Basic weekly target or advanced day-by-day hours, work shifts, date overrides, sleep/commute/chores deductions, bonus-time control |
| Planning | Feasibility report, weekly allocations, daily learning/practice/revision blocks, editable/movable/lockable/skippable/deletable blocks, regeneration of future work only; weekly recovery review with rescheduling and clean-week settlement |
| Study log | Persistent focus timer that survives process death, quick manual log, session history, question totals, block completion, deduplication by client id |
| Insights | Mock tests with overall and per-section scores, score and accuracy trends, error log with causes, statuses, retests and repeated-error topics |
| Settings | Light/dark/system theme, planning ratios, utilisation, buffer, tolerances, week start, mastery default, notification time and options, configurable activity types |
| Safety | Versioned full JSON backup/restore, sessions CSV, syllabus CSV, read-only integrity audit, duplicate-submission protection, streak shields |
| Reminders | Local-only daily WorkManager notification (exam countdown, today's plan, due retests) with Android 13+ permission handling |

Historical sessions are never recalculated. A new plan, changed availability or
changed settings only affects work generated after the change.

---

## 2. Build and install

### Requirements

- Linux/macOS/Windows with JDK 17
- Android SDK platform 35 and build-tools 34 or 35
- A connected Android device or emulator (API 26+)

### Build

```bash
cd /root/projects/PrepPilot
./gradlew :app:assembleDebug
```

The debug APK is written to:

```text
app/build/outputs/apk/debug/app-debug.apk
```

Install it with:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Release APK

Signed release builds are published through
[GitHub Releases](https://github.com/tejasmachchhar/PrepPilot/releases). Download
`PrepPilot-v1.0.0-signed.apk` and verify the matching `.sha256` file. The APK is
signed with the PrepPilot production release key (certificate SHA-256
`23:1D:5B:5C:D5:D8:D3:C3:32:D0:8A:DC:FA:A5:65:3F:FE:E1:31:89:B6:37:3F:0B:CA:A0:1D:5A:9C:08:80:0F`).

Release builds are produced by GitHub Actions on a `v*` tag using repository
secrets (`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`).
No keystore or signing password is committed to the repository.

> **Upgrading from a debug-signed build:** a production-signed release cannot be
> installed over a debug-signed APK. Export a JSON backup and any CSV files,
> uninstall the debug build, install the release APK, then restore the backup.
> Android document URIs for PDFs may need to be re-attached. See
> `docs/RELEASE_CHECKLIST.md` for the step-by-step procedure.

### Run the tests

```bash
./gradlew :app:testDebugUnitTest
```

297 JVM unit tests cover the date helpers, capacity and planning engines, progress
and status rules, mock analytics, syllabus import parsing/matching/preview, weekly
recovery and settlement, backup/restore and settings defaults.

Compose UI smoke and on-device tests live in `app/src/androidTest/` (49 tests
across 10 instrumentation classes). Run them on a connected device or emulator:

```bash
./gradlew :app:connectedDebugAndroidTest
```

See `docs/RELEASE_1.0.0_VALIDATION.md` for the executed verification log.

### Release build

```bash
./gradlew :app:assembleRelease
```

R8 shrinking and resource shrinking are enabled. To sign locally, create a
gitignored `keystore.properties` in the repository root:

```properties
storeFile=/absolute/path/to/preppilot-release.jks
storePassword=...
keyAlias=preppilot
keyPassword=...
```

Without that file, `assembleRelease` produces an unsigned APK. Local builds use
`lintVitalRelease`; CI additionally runs `lintDebug` and `lintRelease`.

---

## 3. First-run walkthrough

1. **Welcome** – start a new project or restore a JSON backup.
2. **Project** – name, exam name, start/end dates and priority.
3. **Exam stages** – add one or more stage names, dates and marking schemes.
4. **Subjects** – add subjects and paste/bulk-add topics with estimated hours.
5. **Availability** – choose a basic weekly target or advanced daily hours,
   then add real-life deductions, shifts and date overrides.
6. **Mastery** – review or customise the mastery cycles.
7. **Review and generate** – inspect feasibility, then generate the first plan.

Every wizard step is saved as it is completed. Closing the app and using
**Continue setup** resumes at the saved step. From Settings you can edit project
name, exam name, dates and priority, or reopen the setup flow at the exam-stage
step to manage stages and syllabus. A finished project can still be edited from
the main screens.

---

## 4. How planning works

All calculations are in minutes internally.

1. **24-hour capacity** – every date gets a free-time budget. Advanced mode
   subtracts work/commute/sleep/routines from 24 hours before accepting the
   requested study hours. Basic mode treats the entered hours as already net.
   Overrides replace the weekly row for a date; off days produce zero target.
2. **Usable capacity** – weekly capacity is multiplied by planning utilisation
   and reduced by the weekly buffer.
3. **Weighted allocation** – unfinished topics share each week by priority and
   deadline urgency. A topic can never receive more minutes than it still needs;
   leftover capacity flows to the next topic.
4. **Daily spread** – a topic's week is spread across days in proportion to each
   day's real capacity.
5. **Activity split** – each slice becomes learning, practice and revision
   blocks. Learning is the configured learning share. Revision is the configured
   share of the non-learning remainder. Practice receives the rest.
6. **Feasibility** – the app reports total workload, capacity, scheduled time,
   shortage, overloaded weeks and plain-language corrective suggestions.

**Documented assumptions**

- A topic's `estimatedHours` covers learning + practice + revision. Mastery
  cycles are tracked separately and do not add hidden hours.
- Locked future blocks and already-logged minutes are reserved before planning.
- Plans are generated from `max(today, selected week)` and never rewrite past
  pending blocks.

---

## 5. Progress and status rules

`ProgressEngine` is the single source of truth for topic, subject and project
progress. The UI only formats its output.

Status precedence, highest first:

1. **Done** – all required mastery cycles are complete.
2. **Overdue** – work remains and the target completion date has passed.
3. **Not yet due** – no expected work to date and no logged time.
4. **Behind** – logged time is below expected work by more than the tolerance.
5. **Ahead** – logged time is above expected work by more than the tolerance.
6. **On track** – everything else.

Actual time comes only from `StudySession.actualMinutes`. Resource position is
stored separately and never creates a session, so time cannot be double-counted.
Skipped sessions are excluded from actual totals. Inactivity warnings appear
after the configured number of days without study.

---

## 6. Storage and backup

- Room database, schema version 7, 31 entities, exported schemas 1–7 in
  `app/schemas/`.
- Dates are ISO `yyyy-MM-dd` strings; enums are stable string constants.
- Settings and selected project persist in DataStore. The focus timer uses a
  separate DataStore and derives elapsed time from the wall clock plus paused
  time, so it survives process death.
- Backup format v3 is a readable JSON document containing every table (v1 and v2
  backups are still restorable). Restore validates the format/version and applies
  the whole file in one transaction. Dangling rows are dropped with warnings
  rather than silently corrupting data.
- JSON backups do **not** embed PDF files. They store Android URIs and progress;
  a URI may not reopen on another device.
- Sessions and syllabus can be exported as CSV snapshots. CSV files are not
  restorable.
- The integrity screen audits totals, plans, allocations, sessions, resources,
  mocks, mastery, availability and settings without changing anything.

---

## 7. Architecture

```text
app/src/main/java/com/preppilot/app/
├── MainActivity.kt              Compose entry point, theme observation
├── PrepPilotApp.kt              Application, manual DI container, seeding
├── data/
│   ├── db/                      Entities, DAOs, Room database, backup DAO
│   ├── repo/PrepRepository.kt   Business API, snapshots, planning, sessions
│   ├── backup/BackupManager.kt  Versioned JSON and CSV export/import
│   └── prefs/                   DataStore settings and persistent timer
├── domain/                      Pure engines and models (no Android UI)
│   ├── CapacityEngine.kt
│   ├── PlanningEngine.kt
│   ├── ProgressEngine.kt
│   ├── MockEngine.kt
│   ├── RecoveryEngine.kt / RecoverySettlement.kt / ShieldEngine.kt
│   ├── syllabusimport/        Import parsing, matching and preview engines
│   ├── Integrity.kt
│   └── Models.kt / Snapshot.kt
├── notifications/               WorkManager daily reminder
└── ui/
    ├── AppViewModel.kt          Projects, settings, selection, timer store
    ├── PrepPilotRoot.kt         Navigation, tabs, wizard overlay
    ├── components/              Shared cards, fields, dialogs, charts
    ├── screens/                 One ViewModel + screen per feature
    └── theme/                   Navy Material 3 light/dark theme
```

Design choices:

- **Single `:app` module** keeps the build small enough to iterate comfortably.
- **Manual dependency injection** through `AppContainer`; no Hilt.
- **Snapshot read model** – `Repository.snapshot(projectId)` combines the tables
  needed by a screen into one immutable `ProjectSnapshot`, avoiding a dozen
  independent DAO flows per screen.
- **Pure engines** – planning, capacity, progress and mock calculations are
  plain Kotlin and directly unit-testable.
- **Custom Compose charts** – no third-party chart library.
- **Offline PDF viewing** – `android.graphics.pdf.PdfRenderer`, one page at a
  time to keep memory bounded.

---

## 8. Configuration defaults

These are starting points, not fixed exam rules. All are editable in Settings or
in the relevant editor:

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

Activity types are also configurable (name, category, question-stat requirement).
Built-in types are seeded once; custom types can be added and removed without
altering historical session labels.

---

## 9. Known limitations

- The methodology workbook `Study_Planner_v3_Master_Workbook.pdf` has not yet
  been supplied, so the app currently follows the written brief and the
  documented assumptions above. This is the main remaining reconciliation item.
- Mock section scores are supported by the schema, repository and analytics, but
  the mock entry screen currently captures the overall result rather than a
  per-section editor.
- There is no cloud provider. The sync metadata table is a deliberate placeholder;
  all real backup/restore is local JSON.
- Automated coverage is 297 JVM unit tests plus 49 on-device/instrumentation
  tests (including 3 Compose UI smoke tests). Live TalkBack traversal, release
  frame-rate benchmarking and real-device notification delivery timing remain
  manual checks; see `docs/RELEASE_CHECKLIST.md`.
- PDFs remain subject to Android URI permissions and are not portable inside a
  JSON backup.
- Weekly recovery supports explicit clean-week settlement and shield/streak
  awards; a 24-hour Undo is deferred (documented in
  `docs/IMPLEMENTATION_STATUS.md` §9j).

---

## 10. Verification summary

Verified against the 1.0.0 release candidate:

```text
./gradlew :app:testDebugUnitTest    BUILD SUCCESSFUL — 297 tests, 0 failures
./gradlew :app:assembleDebug        BUILD SUCCESSFUL (Compose UI smoke tests included)
./gradlew :app:assembleDebugAndroidTest  BUILD SUCCESSFUL
./gradlew :app:lintRelease          BUILD SUCCESSFUL — 0 errors, 24 warnings
./gradlew :app:assembleRelease      BUILD SUCCESSFUL (R8 + resource shrink + lintVitalRelease)
adb shell am instrument ...         OK (49 tests)
apksigner verify --print-certs      Valid v2 signature, CN=PrepPilot release certificate
```

The release APK is built and signed in GitHub Actions on tag `v1.0.0`. See
`docs/RELEASE_1.0.0_VALIDATION.md` for the full evidence and
`docs/RELEASE_CHECKLIST.md` for manual verification steps on a physical device.
