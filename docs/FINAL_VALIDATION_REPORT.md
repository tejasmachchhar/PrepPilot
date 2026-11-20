# PrepPilot — Final Validation Report

**Date:** 20 November 2026  
**Version:** 1.0.0 (versionCode = 1)  
**Environment:** Linux, JDK 17, Android SDK /opt/android-sdk, Gradle 8.9  
**Validation type:** Automated build and unit-test validation plus source/schema review. Device-level UI and runtime checks remain a separate acceptance step.

---

## 1. Executive result

PrepPilot 1.0.0 passes all automated checks available in this environment:

- 67 JVM unit tests, 0 failures, 0 skipped.
- Debug build successful.
- Release build successful with R8 and resource shrinking.
- `lintDebug` successful.
- `lintVitalRelease` successful.
- Release APK validly signed with the Android debug certificate.
- Room schema exports present for versions 1, 2 and 3.

No compile errors were found.

---

## 2. Automated verification log

| Command | Result |
| --- | --- |
| `./gradlew :app:testDebugUnitTest` | BUILD SUCCESSFUL — 67 tests, 0 failures, 0 skipped |
| `./gradlew :app:assembleDebug` | BUILD SUCCESSFUL |
| `./gradlew :app:assembleRelease` | BUILD SUCCESSFUL — R8 + resource shrinking + `lintVitalRelease` |
| `./gradlew :app:lintDebug` | BUILD SUCCESSFUL |
| `apksigner verify --print-certs dist/PrepPilot-1.0.0-debug.apk` | Valid signature, Android debug certificate |
| `apksigner verify --print-certs dist/PrepPilot-1.0.0-release.apk` | Valid signature, Android debug certificate |

APK sizes:

- Debug: approximately 19 MB.
- Release: approximately 2.0 MB.

---

## 3. Automated test inventory

| Test class | Tests | Focus |
| --- | ---: | --- |
| `CapacityEngineTest` | 7 | Advanced cap, off days, basic mode, bonus suppression, overrides, missing profile, weekly shifts |
| `PlanningEngineTest` | 8 | Capacity/estimate matching, activity split, logged/locked shortages, date bounds, allocation caps, daily spread |
| `ProgressEngineTest` | 7 | Actual buckets, accuracy, status precedence, mastery, inactivity, absolute tolerance, subject/overview/today stats |
| `MockEngineTest` | 8 | Score, validation, sections, trends, repeated errors, averages |
| `DatesTest` | 4 | Week starts, week windows, duration formatting, ISO parsing |
| `SettingsDefaultsTest` | 1 | Workbook default learning share |
| `WorkloadEstimatorTest` | 6 | Question counts, weightage, difficulty defaults, factors, clamping/rounding, subtopic distribution |
| `SyllabusImportParserTest` | 17 | Valid JSON, prose extraction, schema, missing fields, null values, empty arrays, duplicate IDs, duplicate names/sections, invalid ranges, invalid references, multi-stage, optional topics, self-prerequisites, invalid JSON |
| `SyllabusPromptGeneratorTest` | 6 | Context inclusion, research instructions, schema/skeleton, null/empty-array rules, notification text, blank exam name |
| **Total** | **67** | |

---

## 4. Feature validation matrix

Status key: VERIFIED (automated), PARTIAL (automated + review), NOT VERIFIED (device/manual required).

| Feature | Status | Evidence |
| --- | --- | --- |
| Onboarding and save/resume | PARTIAL | Wizard and state review; no device run |
| Multiple exam projects | PARTIAL | Repository and UI review; no device run |
| Exam stages and marking schemes | PARTIAL | Entity/repository review |
| Subjects, topics and subtopics | PARTIAL | Repository/UI review |
| Resource tracking and PDF attach | PARTIAL | SAF permission code review; PDF rendering not device-tested |
| Actual study time tracking | PARTIAL | Timer/repository review |
| Mastery cycles | PARTIAL | ProgressEngine tests |
| Basic and advanced availability | PARTIAL | CapacityEngine tests + UI review |
| Shift schedules and overrides | PARTIAL | CapacityEngine tests + UI review |
| Capacity calculations | VERIFIED | 7 unit tests |
| Weekly planning and daily generation | VERIFIED | 8 planning unit tests |
| Missed-session rescheduling | PARTIAL | Repository logic review |
| Daily logging and focus timer | PARTIAL | TimerStore design review |
| Topic progress and status flags | VERIFIED | 7 progress unit tests |
| Mock tests and error tracking | PARTIAL | 8 MockEngine tests; section entry UI still missing |
| Dashboard and combined dashboard | PARTIAL | Source review |
| Backup, restore and CSV export | PARTIAL | BackupManager review; no DB round-trip instrumentation test |
| PDF reader and permissions | NOT VERIFIED | Requires device |
| Notifications | NOT VERIFIED | Requires device |
| Settings and integrity auditing | PARTIAL | Source review |
| AI syllabus import parser | VERIFIED | 17 unit tests |
| AI research prompt generator | VERIFIED | 6 unit tests |
| Syllabus import review UI | PARTIAL | Build review; no device run |
| Imported syllabus persistence | PARTIAL | Migration/repository review; no DB instrumentation test |
| Workload estimation | VERIFIED | 6 unit tests |
| Automated planning integration | PARTIAL | Build review; no device run |
| Dashboard import indicators | PARTIAL | Source review |
| Theme and accessibility | NOT VERIFIED | Requires device |

---

## 5. Database and migration validation

- Schema version: 3.
- Exported schemas: `app/schemas/.../1.json`, `2.json`, `3.json`.
- Migrations:
  - `MIGRATION_1_2`: adds `behindToleranceHours`.
  - `MIGRATION_2_3`: adds imported keys, syllabus metadata columns, `syllabus_sources` and `syllabus_imports`.
- Restore remains transactional.
- Backup format remains v1 JSON; new fields/tables are included where applicable.
- Existing user settings and study history are preserved by additive migrations.

Not verified: running the migration on a populated v1 or v2 database on a device.

---

## 6. Known limitations

1. No device acceptance run was performed.
2. No instrumentation or UI tests were run.
3. No Room backup round-trip instrumentation test was run.
4. Mock section entry UI remains incomplete; backend and analytics support sections.
5. PDF backup portability remains subject to Android URI permissions.
6. Release APK is debug-signed for review/installation only.
7. Cloud sync remains a local-only placeholder.
8. The original workbook PDF was not available; methodology reconciliation used the user-transcribed methodology and is documented in `docs/WORKBOOK_RECONCILIATION.md`.

---

## 7. Device acceptance checklist

1. Install and launch the debug or release APK on an API 26+ device.
2. Complete all wizard steps, generate a plan and log a session with the timer.
3. Change availability and regenerate; confirm past sessions and completed blocks are unchanged.
4. Export a JSON backup, restore it and verify totals.
5. Attach and reopen a PDF; confirm URI permission survives process death and app restart.
6. Run the integrity audit and review warnings.
7. Verify project switcher and all-project dashboard on a second project.
8. Test notification delivery timing and Android 13 permission flow.
9. Visual review: layout, font scaling, dark mode, touch targets.
10. Import a syllabus using the generated prompt, review it, commit it and verify the generated plan.

---

## 8. Artifacts

- Source: `/root/projects/PrepPilot`
- Debug APK: `dist/PrepPilot-1.0.0-debug.apk`
- Release APK: `dist/PrepPilot-1.0.0-release.apk`
- Documentation: `README.md`, `docs/DEVELOPMENT_REPORT.md`, `docs/IMPLEMENTATION_STATUS.md`, `docs/MASTER_SPECIFICATION.md`, `docs/WORKBOOK_RECONCILIATION.md`, `docs/AI_SYLLABUS_IMPORT_SPECIFICATION.md`, `docs/AUTOMATED_STUDY_PLANNING_SPECIFICATION.md`, `docs/IMPLEMENTATION_PLAN_AI_PLANNING.md`

---

## 9. Conclusion

All automated build, lint and unit-test checks pass. The application compiles in both debug and release configurations and includes the new AI-assisted syllabus import, persistence, workload estimation, automated planning and dashboard integration features.

Final acceptance requires a device run for UI, PDF permission survival, notifications and database migration verification.
