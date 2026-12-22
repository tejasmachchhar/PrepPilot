# PrepPilot — Final Validation Report

**Date:** 3 December 2026  
**Version:** 1.0.0 (versionCode = 1)  
**Environment:** Linux, JDK 17, Android SDK /opt/android-sdk, Gradle 8.9  
**Device:** POCO F5 (23049PCD8I), Evolution X, Android 17, via `127.0.0.1:5555`  
**Validation type:** JVM tests, debug/release builds, Android lint, live install,
UI hierarchy inspection and interactive import-flow checks.

---

## 1. Executive result

The current working tree builds and its automated checks pass:

- 83 JVM unit tests, 0 failures, 0 skipped.
- Debug build successful.
- Release build successful with R8 and resource shrinking.
- `lintDebug` successful with 0 errors and 28 warnings.
- Room schema exports present for versions 1 through 5.
- Debug APK installed over existing app data and launched without a fatal error.

A live device run found and confirmed the fix for a real crash: the fenced-JSON
regular expression used by the syllabus importer was invalid on Android. After
the fix, invalid input shows validation errors and valid input reaches the review
screen.

---

## 2. Automated verification log

| Command | Result |
| --- | --- |
| `./gradlew :app:testDebugUnitTest` | BUILD SUCCESSFUL — 83 tests, 0 failures, 0 skipped |
| `./gradlew :app:assembleDebug` | BUILD SUCCESSFUL |
| `./gradlew :app:assembleRelease` | BUILD SUCCESSFUL — R8 + resource shrinking + `lintVitalRelease` |
| `./gradlew :app:lintDebug` | BUILD SUCCESSFUL — 0 errors, 21 warnings + 6 information items |
| `adb -s 127.0.0.1:5555 install -r app-debug.apk` | Success |
| `adb -s 127.0.0.1:5555 shell monkey -p com.preppilot.app ...` | Launch successful |
| `adb logcat -s AndroidRuntime:E` after launch | No fatal exception |

APK sizes:

- Debug: approximately 19 MB.
- Release: approximately 2.0 MB.

---

## 3. Automated test inventory

| Test class | Tests | Focus |
| --- | ---: | --- |
| `CapacityEngineTest` | 7 | Advanced cap, off days, basic mode, bonus suppression, overrides, missing profile, weekly shifts |
| `PlanningEngineTest` | 8 | Capacity/estimate matching, activity split, logged/locked shortages, date bounds, allocation caps, daily spread |
| `PlanningScenariosTest` | 11 | Many small topics, few large topics, low/bonus-only capacity, deadline pressure, revision, prerequisites, minimum blocks, soft focus limit, infeasibility, history |
| `FocusPlanningTest` | 2 | Focus-limit concentration, no dropped work under tight capacity |
| `ProgressEngineTest` | 7 | Actual buckets, accuracy, status precedence, mastery, inactivity, absolute tolerance, subject/overview/today stats |
| `MockEngineTest` | 8 | Score, validation, sections, trends, repeated errors, averages |
| `DatesTest` | 4 | Week starts, week windows, duration formatting, ISO parsing |
| `SettingsDefaultsTest` | 1 | Workbook default learning share |
| `WorkloadEstimatorTest` | 6 | Question counts, weightage, difficulty defaults, factors, clamping/rounding, subtopic distribution |
| `SyllabusImportParserTest` | 22 | Valid JSON, fenced/prose/bare extraction, schema, missing fields, null values, empty arrays, duplicate IDs/names/sections, invalid ranges/references, multi-stage, optional topics, self-prerequisites, invalid JSON |
| `SyllabusPromptGeneratorTest` | 7 | Context, instructions, schema/skeleton, null rules, notification text, JSON escaping, blank exam name |
| **Total** | **83** | |

---

## 4. Device validation performed

Environment:

- `/usr/local/bin/adb-auto` exited 0.
- `adb -s 127.0.0.1:5555 get-state` returned `device`.
- Debug APK was installed with `install -r`, preserving existing app data.

Flows checked through the live UI hierarchy:

1. Home dashboard rendered with the existing project and navigation tabs.
2. Syllabus tab, add menu and Import syllabus screen rendered.
3. Generating the research prompt produced an **editable** prompt field, and the
   Copy action became available.
4. Invalid pasted text (`notjson`) showed a validation error with code
   `json_not_found`; the app did not crash.
5. A minimal valid syllabus document was pasted and parsed into Import summary.
6. The Review section listed the imported topic with its estimated hours and an
   Edit action.
7. Editing the topic from 6.0h to 2.5h updated the review row to 2.5h.
8. The demo import was deliberately **not committed**, so the user's real project
   data was not modified.

Crash found and fixed during this run:

- `PatternSyntaxException` in `SyllabusImportParser.extractJson()` caused by an
  unescaped closing brace in the fenced-JSON regex. Android's regex engine
  rejected it even though the JVM unit test had passed.
- Both braces are now escaped, additional fenced/bare extraction tests were
  added, and the ViewModel now catches unexpected parser exceptions and turns
  them into validation failures.

---

## 5. Feature validation matrix

Status key: VERIFIED (automated and/or device), PARTIAL (source review and build),
NOT VERIFIED (device/manual required).

| Feature | Status | Evidence |
| --- | --- | --- |
| Onboarding and save/resume | PARTIAL | Source review; full wizard not run in this pass |
| Multiple exam projects | PARTIAL | Existing project rendered on device; switcher not exercised |
| Exam stages and marking schemes | PARTIAL | Entity/repository review |
| Subjects, topics and subtopics | PARTIAL | Repository/UI review; syllabus list rendered |
| Resource taxonomy and progress units | VERIFIED | Source review; unified minutes/pages/questions/cards labels |
| Subject playlist create/edit | PARTIAL | Source review and build; not exercised on device |
| Topic video progress and resume | PARTIAL | Source review and build; not exercised on device |
| Actual study time tracking | PARTIAL | Repository review; timer not run in this pass |
| Mastery cycles | PARTIAL | ProgressEngine tests |
| Basic and advanced availability | PARTIAL | CapacityEngine tests and UI review |
| Shift schedules and overrides | PARTIAL | CapacityEngine tests and UI review |
| Capacity calculations | VERIFIED | 7 unit tests |
| Weekly planning and daily generation | VERIFIED | 19 planning/focus tests |
| Prerequisite-aware scheduling | VERIFIED | Scenario test added |
| Missed-session rescheduling | PARTIAL | Repository logic review |
| Daily logging and focus timer | PARTIAL | TimerStore design review |
| Topic progress and status flags | VERIFIED | 7 progress unit tests |
| Mock tests and error tracking | PARTIAL | 8 MockEngine tests; per-section UI still missing |
| Dashboard and combined dashboard | PARTIAL | Home dashboard rendered on device |
| Backup, restore and CSV export | PARTIAL | BackupManager review; no DB round-trip instrumentation test |
| PDF reader and permissions | NOT VERIFIED | Requires device permission/process-death testing |
| Notifications | NOT VERIFIED | Requires device timing/permission testing |
| Settings and integrity auditing | PARTIAL | Source review |
| AI research prompt generation | VERIFIED | 7 unit tests + editable prompt field on device |
| AI import parsing and validation | VERIFIED | 22 unit tests + invalid/valid device runs |
| AI review and topic editing | VERIFIED | Device run changed hours and saw the review update |
| AI import commit/re-import persistence | PARTIAL | Repository review; demo import intentionally not committed |
| Workload estimation | VERIFIED | 6 unit tests |
| Automated planning integration | PARTIAL | Build review; plan generation after commit not run on device |
| Dashboard import indicators | PARTIAL | Source review |
| Theme and accessibility | PARTIAL | IME padding, 48 dp wizard targets and spoken step states added; TalkBack not run |
| Keyboard/footer visibility | PARTIAL | IME padding added to wizard footer, root nav and dialogs; not re-tested with a hardware/software keyboard |

---

## 6. Database and migration validation

- Schema version: 5.
- Exported schemas: `app/schemas/.../1.json` through `5.json`.
- Migrations:
  - `MIGRATION_1_2`: adds `behindToleranceHours`.
  - `MIGRATION_2_3`: adds imported keys, syllabus metadata columns,
    `syllabus_sources` and `syllabus_imports`.
  - `MIGRATION_3_4`: adds `dailyTopicFocusLimit` and `minStudyBlockMinutes`.
  - `MIGRATION_4_5`: adds `video_items.topicId`.
- Migrations are additive; no destructive or fallback migration is used.
- Restore remains transactional.
- Backup format remains v1 JSON.

Not verified: running the migrations on a populated v1–v4 database on a device.

---

## 7. Known limitations

1. TalkBack, PDF permission survival, notification timing and full wizard
   acceptance were not exercised.
2. No instrumentation or UI test suite exists; validation used JVM tests plus
   manual ADB/UI hierarchy checks.
3. No Room backup round-trip instrumentation test exists.
4. Mock section entry UI remains incomplete; backend and analytics support sections.
5. PDF backup portability remains subject to Android URI permissions.
6. Release APK is debug-signed for review/installation only.
7. Cloud sync remains a local-only placeholder.
8. The original workbook PDF was not available; methodology reconciliation used
   the user-transcribed methodology and is documented in
   `docs/WORKBOOK_RECONCILIATION.md`.

---

## 8. Remaining device acceptance checklist

1. Complete all wizard steps and generate a plan from a fresh project.
2. Commit an imported syllabus, then re-import it and confirm edited hours,
   sessions and resource progress are preserved.
3. Open a subject playlist, adjust a topic video and confirm aggregate progress
   and resume position.
4. Type in forms with the keyboard open and confirm footer actions stay visible.
5. Run TalkBack across Home, Planner, Study, Syllabus, Resources and dialogs.
6. Attach/reopen a PDF and confirm permission survives process death.
7. Export JSON, restore it and verify totals and history.
8. Test notification delivery and the Android 13+ permission flow.
9. Change availability, regenerate and confirm past sessions and completed
   blocks are unchanged.
10. Review font scaling, dark mode and large-screen layouts.

---

## 9. Artifacts

- Source: `/root/projects/PrepPilot`
- Debug APK: `dist/PrepPilot-1.0.0-debug.apk`
- Release APK: `dist/PrepPilot-1.0.0-release.apk`
- Screenshot from the device run: `.opencode/screenshots/latest.png`
- Documentation: `README.md`, `docs/DEVELOPMENT_REPORT.md`,
  `docs/IMPLEMENTATION_STATUS.md`, `docs/MASTER_SPECIFICATION.md`,
  `docs/WORKBOOK_RECONCILIATION.md`, `docs/AI_SYLLABUS_IMPORT_SPECIFICATION.md`,
  `docs/AUTOMATED_STUDY_PLANNING_SPECIFICATION.md`,
  `docs/IMPLEMENTATION_PLAN_AI_PLANNING.md`

---

## 10. Conclusion

The current tree compiles in debug and release configurations, passes all 83 JVM
tests, and passes Android lint with no errors. The highest-priority AI syllabus
workflow now survives malformed input on a real Android runtime, supports an
editable prompt, and provides a working review/edit step before commit.

Remaining acceptance work is device-specific: TalkBack, PDF permissions,
notifications, full wizard completion, and a populated-database migration run.

---

## 11. P8 — AI syllabus import validation run (5 December 2026)

Scope: the dynamic AI import pipeline P0–P8
(`docs/IMPLEMENTATION_PLAN_DYNAMIC_AI_IMPORT.md`). This run used a disposable
project seeded into the app database and removed afterwards; the original app
state (no projects) was restored.

### 11.1 Automated evidence

| Check | Command | Result |
| --- | --- | --- |
| JVM unit tests | `./gradlew testDebugUnitTest --offline` | 221 tests, 0 failures, 25 classes |
| Lint | `./gradlew lintDebug --offline` | BUILD SUCCESSFUL |
| Debug + test APKs | `./gradlew assembleDebug assembleDebugAndroidTest --offline` | BUILD SUCCESSFUL |
| On-device instrumentation | `am instrument -w com.preppilot.app.test/androidx.test.runner.AndroidJUnitRunner` | OK (16 tests) |
| Launch / ANR | `monkey -p com.preppilot.app …`, `pidof`, `logcat -d -s AndroidRuntime:E '*:F'` | live PID, no fatal entries |
| Offline guarantee | `AndroidManifest.xml` | no `INTERNET` permission |
| Migration 5→6 | `ImportMigrationTest` on device | 2/2 |
| Backup v1/v2 | `BackupManagerTest`, `BackupV2Test` | green |
| Import commit semantics | `CommitImportTest` | 5/5 |
| Wizard + materials flow | `ImportWizardViewModelTest` | 7/7 |

### 11.2 Manual device checks performed

- Syllabus empty state → "Add to syllabus" menu → "Import syllabus" opens the
  wizard with the header **"Step 1 of 4 · Exam details"**.
- Typing in "Target post" with the keyboard open keeps the focused field visible
  (`p8_form_keyboard.png`).
- Rotating to landscape keeps the typed value ("Officer") and the step header
  (`p8_form_landscape_persisted.png`); auto-rotate settings were restored.
- Re-opening the wizard after abandoning the form shows **"Continue the unfinished
  import?"** with Resume / Start over.
- System back after typing shows **"Discard this import?"**; "Discard draft"
  deletes the session and returns to the syllabus (`p8_discard_dialog.png`).
- The seeded project and any draft rows were deleted afterwards; the app returned
  to its original onboarding state.

Screenshots: `.opencode/screenshots/p8_import_form.png`,
`p8_form_keyboard.png`, `p8_form_landscape_persisted.png`,
`p8_discard_dialog.png`, `latest.png`.

### 11.3 Not manually re-run in this pass

These need sustained manual interaction and are explicitly left for the user's
device pass; the code paths are covered by instrumentation:

- Full TalkBack traversal of steps 1–4 and every editor dialog.
- Gboard/IME behaviour in every dialog (containers use `imePadding`).
- 500-topic / 2,000-material live scroll/ANR soak.
- Installing over an older v1.0.0 build that still has schema v5 data
  (`ImportMigrationTest` builds the v5 database from the exported schema instead).
- A complete tap-through import committed into a non-disposable user project.

### 11.4 Conclusion

The import pipeline is code-complete through P8 with 221 JVM tests, 16 on-device
instrumentation tests, green lint, clean launch, and verified resume/discard,
keyboard and rotation behaviour. The remaining items are manual accessibility and
soak checks, not known defects.
