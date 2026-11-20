# PrepPilot - Workbook Methodology Reconciliation

**Date:** 19 November 2026
**Audited version:** 1.0.0
**Reference:** Study-planning methodology transcribed/reconstructed by the user from `Study_Planner_v3_Master_Workbook.pdf`. The original PDF was not available in this environment, so this document does not claim to have inspected it.
**Scope:** Source-code audit of data models, engines, repository, ViewModels and screens against the transcribed methodology.

## 1. Reference methodology summary

The transcribed workbook methodology requires:

1. A central Daily Study Log: one record per session, multiple sessions per date, date/subject/topic/activity, planned duration, completion status, actual duration recorded separately, optional questions and notes, and a distinction between regular (Flat) and bonus (Duty/Bus) study slots. Invalid sessions must not silently count.
2. Planned and actual hours are independent. Actual time must come only from sessions. Resource progress must be stored separately. The same activity must not be counted twice. Progress may cap counted hours at a topic target, but actual logged time must remain truthful and extra time on one topic must not reduce another topic's remaining workload.
3. Topic mastery uses three mandatory cycles: First Reading + Video, Revision 1, Revision 2. A topic is mastered only when all three are manually marked Done. Hours alone never mark mastery. Video completion does not automatically mark the first cycle Done. Mastery status and hour-target status remain distinct. Cycle completion dates/statuses are tracked. Configurable templates are supported, with the three-cycle template as a preset.
4. Topic planning uses a topic master (subject, topic, priority, study slot, estimated hours, scope/inclusion, target completion date, mastery cycle statuses). Weekly allocations for an included topic should sum to its total planned hours unless the user explicitly accepts an incomplete plan or adjustment.
5. Default learning/practice allocation is 45% Video/Learning and 55% Test/Revision/Practice, configurable. Video duration can be used to calculate learning-time contribution through a configured ratio, with a manual override and clear explanation. Media playback duration must never be confused with real study time.
6. Capacity planning distinguishes Flat (primary) capacity from Bonus capacity. Bonus is counted separately and must not be assumed available unless configured. Weekly capacity comes from availability/shift patterns. The engine must respect daily/weekly capacity, avoid over-allocation, report overloads/shortages, distinguish primary from bonus capacity, handle shifts/overrides/days off, and avoid double-counting.
7. Schedule flags: Done (all three cycles complete), OVERDUE (target date passed with target hours remaining), Behind (logged hours trail expected hours to date by more than tolerance, default 1 hour), Not yet due (nothing planned and nothing logged), Ahead (logged hours exceed expected hours to date by more than tolerance), On track (everything else).
8. Dashboard/analytics: selected date/week, exam countdowns, planned vs actual hours, overall completion, learning/video completion, practice/test/revision completion, topic counts, not-started/behind/overdue topics, subject summaries, planned vs actual by topic, status distribution, daily/weekly performance, mock performance.
9. Data integrity: checks for planned vs weekly allocations, missing topics in plans, capacity overloads, invalid sessions, actual-hours consistency, topic/dashboard consistency, missing video duration, invalid/incomplete entries. PrepPilot should provide a non-destructive audit and user-friendly validation.

## 2. Compliance matrix

| Reference requirement | Existing implementation | Compliance | Evidence | Required correction |
| --- | --- | --- | --- | --- |
| Daily Study Log: one record per session | `StudySessionEntity`, `PrepRepository.logSession` | COMPLIANT | `Entities.kt` study_sessions; `logSession` inserts one row per call | None |
| Multiple sessions on same date | Session DAO allows repeated dates | COMPLIANT | `SessionDao` queries by project/date; no uniqueness on date | None |
| Date/subject/topic/activity/planned duration/status | `StudySessionEntity` fields | COMPLIANT | `Entities.kt` lines 445-470 | None |
| Actual duration recorded separately | `actualMinutes` independent of `plannedMinutes` | COMPLIANT | `logSession` sets `actual` separately; skipped forces 0 | None |
| Optional questions and notes | Entity fields with defaults | COMPLIANT | `questionsAttempted/Correct/Incorrect`, `notes` | None |
| Regular (Flat) vs bonus (Duty/Bus) study slot on session | No session-level study-slot field | MISSING | `StudySessionEntity` has no slot/mode; capacity has `bonusHours` only | Add optional session study-slot classification or link session to capacity slot; medium priority |
| Invalid sessions must not silently count | Repo validation + integrity warnings | PARTIALLY COMPLIANT | `logSession` validates ranges/counts; `IntegrityChecker` warns | Exclude invalid restored/imported rows from analytics or mark them; medium priority |
| Planned and actual hours independent | Progress uses `actualMinutes` only for actual | COMPLIANT | `ProgressEngine.topicProgress` | None |
| Actual time only from sessions | No resource-derived time in sessions | COMPLIANT | `logSession` resource update does not create session time | None |
| Resource progress stored separately | `ResourceProgressEntity`, `VideoItemEntity` | COMPLIANT | `updateResourcePosition`, `updateVideoProgress` | None |
| No double-counting | Resource updates do not add `actualMinutes` | COMPLIANT | `logSession` transaction | None |
| Progress may cap counted hours at target | `completionPct` capped at 100 | COMPLIANT | `ProgressEngine` | None |
| Actual logged time remains truthful | `actualHours` uses raw `actualMinutes` | COMPLIANT | `topicProgress`, `overview` | None |
| Extra time on one topic does not reduce another | Remaining calculated per topic | COMPLIANT | `PlanningEngine.remaining` per topic | None |
| Three mastery cycles preset | Seeded "Three-cycle (default)" | COMPLIANT | `ensureSeeded` creates `First learning`, `Revision 1`, `Revision 2` | Rename first step to "First Reading + Video" for clarity; low priority |
| Mastery only when all three cycles Done | `masteryFor` requires all required steps Done | COMPLIANT | `ProgressEngine.masteryFor` | None |
| Hours alone never mark mastery | No automatic mastery from hours | COMPLIANT | No code links minutes to mastery | None |
| Video completion does not auto-mark cycle | Video progress independent | COMPLIANT | `updateVideoProgress` does not call `setMasteryStatus` | None |
| Mastery and hour-target status distinct | `ScheduleStatus` separate from `MasteryStatus` | COMPLIANT | `Models.kt` enums | None |
| Cycle completion dates tracked | `completedAt` on progress | COMPLIANT | `setMasteryStatus` | None |
| Configurable templates with three-cycle preset | Templates/steps CRUD + seeded presets | COMPLIANT | `saveMasteryTemplate`, `ensureSeeded` | None |
| Topic master fields | `TopicEntity`, `SubjectEntity`, phase links | COMPLIANT | `Entities.kt` | Study slot field missing; see above |
| Weekly allocations sum to planned hours | Allocation capped by remaining and capacity | PARTIALLY COMPLIANT | `PlanningEngine.weightedAllocate` | Report shortage when incomplete; add explicit accept-adjustment UX; medium |
| Default 45% learning / 55% practice | Default is now 45% learning / 55% practice-revision | COMPLIANT after correction | `AppSettingsEntity.learningRatio = 0.45` | Corrected by changing the default; existing settings preserved. |
| Configurable learning/practice ratio | Settings field and UI | COMPLIANT | `SettingsScreen`, `SettingsViewModel` | None |
| Video-learning ratio calculation from watched content | No automatic conversion from watched minutes to study time | MISSING | `updateVideoProgress` only stores progress | Add optional calculator with manual override; medium priority |
| Manual override for video estimation | Resource position manual update exists | PARTIALLY COMPLIANT | `updateResourcePosition` | Add explicit override/explanation UI; medium priority |
| Never confuse media duration with study time | Resource time not added to sessions | COMPLIANT | `logSession` | None |
| Flat vs bonus capacity | `regularHours` and `bonusHours` | COMPLIANT | `DayCapacity` | None |
| Bonus not assumed unless configured | `bonusEnabled` flag and day bonus | COMPLIANT | `CapacityEngine.dayCapacity` | Clarify bonus inclusion in planning; medium priority |
| Weekly capacity from availability/shifts | `weekCapacity`, `capacitiesForWindow` | COMPLIANT | `CapacityEngine` | None |
| Respect daily/weekly capacity | Planning uses usable minutes | COMPLIANT | `PlanningEngine.buildPlan` | None |
| Avoid over-allocation | Allocation caps at remaining work | COMPLIANT | `weightedAllocate` | None |
| Report overloads/shortages | Feasibility report + suggestions | COMPLIANT | `FeasibilityReport` | None |
| Distinguish primary vs bonus capacity | Regular and bonus reported separately | COMPLIANT | `DayCapacity` | None |
| Handle shifts/overrides/days off | Shift bitmask + override + isOff | COMPLIANT | `dayCapacity` | None |
| Avoid double-counting available hours | Free time deducted once | COMPLIANT | `dayCapacity` | Bonus may not be capped by free time; verify/adjust; medium |
| Schedule flags: Done | Mastery-first status | COMPLIANT | `ProgressEngine.topicProgress` | None |
| OVERDUE | target date passed and remaining > 0.25 | COMPLIANT | `topicProgress` | None |
| Behind tolerance default 1 hour | Uses absolute-hour tolerance (default 1 hour) | COMPLIANT after correction | `behindToleranceHours`, `ProgressEngine` | Added `behindToleranceHours`, Room migration 1->2, settings UI and tests. |
| Not yet due | expectedMinutes <= 0 and actualMinutes == 0 | COMPLIANT | `topicProgress` | None |
| Ahead | actual > expected * (1 + tolerance) | COMPLIANT | `topicProgress` | None |
| On track | fallback | COMPLIANT | `topicProgress` | None |
| Mastery completion distinct from schedule performance | Status uses mastery first, then schedule | COMPLIANT | `topicProgress` | None |
| Edge cases: zero estimated hours | Excluded from planning; integrity warning | COMPLIANT | `PlanningEngine`, `IntegrityChecker` | None |
| Excluded topics | `isActive` filter | COMPLIANT | `PlanningEngine.activeTopics` | Verify `isActive` semantics in UI; low priority |
| No target date | Falls back to project end date | COMPLIANT | `topicProgress` | None |
| Future plans | Planning starts max(today, selected week/project start) | COMPLIANT | `generatePlan`, `PlannerViewModel` | None |
| Completed mastery with incomplete hours | Status DONE | COMPLIANT | `topicProgress` | None |
| Dashboard/analytics coverage | Overview, subject progress, today/week stats, combined dashboard, mock insights | PARTIALLY COMPLIANT | `HomeScreen`, `ProjectOverview`, `InsightsScreen` | Add explicit status distribution and planned-vs-actual-by-topic views if missing; medium |
| Data integrity audit | `IntegrityChecker` read-only audit | COMPLIANT | `Integrity.kt` | Add invalid-session exclusion and missing video-duration checks if desired; low |
| Missing video-duration information | Integrity warns when totalUnits <= 0 | COMPLIANT | `IntegrityChecker` | None |

## 3. Prioritized corrections

### Critical
None identified. No evidence of data loss, corrupted progress, or double-counting in the audited code paths.

### High
1. Default learning/practice ratio mismatch (45/55 vs 60/40).
   - Issue: `AppSettingsEntity.learningRatio` defaults to 0.60, while the transcribed workbook default is 45% learning / 55% practice.
   - Why it matters: new projects receive a different default workload split than the reference methodology.
   - Affected files: `app/src/main/java/com/preppilot/app/data/db/Entities.kt`, `app/src/main/java/com/preppilot/app/ui/screens/SettingsScreen.kt`, `SettingsViewModel.kt`, `BackupManager.kt` default.
   - Proposed solution: change the default to 0.45 or document an intentional, reviewed deviation; preserve existing user settings.
   - Tests: settings default test, planning split test, backup restore default test.
   - Data risk: low for new installs; existing users keep their configured value.

2. Schedule tolerance metric mismatch (default 1 hour vs 10%).
   - Issue: `behindTolerancePct` uses a percentage of expected hours, while the transcribed workbook uses an absolute tolerance with a 1-hour default.
   - Why it matters: status flags can differ from the reference, especially for small or large topics.
   - Affected files: `Entities.kt`, `ProgressEngine.kt`, `SettingsScreen.kt`, `SettingsViewModel.kt`.
   - Proposed solution: add an absolute-hour tolerance option or document the percentage approach as a deliberate improvement.
   - Tests: status precedence tests with small/large expected hours.
   - Data risk: status labels may change after migration.

### Medium
3. Study-slot classification on sessions (Flat vs Duty/Bus).
4. Optional video-to-learning-time calculator with manual override and clear explanation.
5. Weekly allocation incompleteness UX (explicit accept-adjustment).
6. Bonus capacity capping/clarification in capacity and planning.
7. Dashboard additions: status distribution and planned-vs-actual-by-topic views.
8. Invalid restored/imported session handling.

### Low
9. Rename first mastery step to "First Reading + Video".
10. Cosmetic compiler warnings and wizard step label.
11. Optional integrity additions.

## 4. Methodology details that remain uncertain

Because the original PDF was unavailable, the following cannot be confirmed exactly:

- The precise formula used by the workbook to convert watched video minutes into learning minutes.
- Whether the workbook's 55% practice share is split further between practice and revision.
- Whether bonus capacity should be included in the primary weekly target or reported only separately.
- Whether tolerance should be absolute, percentage-based, or both.
- Any additional workbook sheets, validation rules, or hidden calculations not captured in the transcribed methodology.
- The exact wording and ordering of workbook status labels beyond the transcribed list.

These are marked [WORKBOOK-UNAVAILABLE] in `docs/MASTER_SPECIFICATION.md`.


## 5. Post-reconciliation corrections applied

2. Schedule tolerance metric corrected from percentage to absolute hours.
   - Added `AppSettingsEntity.behindToleranceHours` (default 1.0).
   - Room schema version increased to 2 with `MIGRATION_1_2`.
   - Backup JSON now serializes/restores the new field.
   - Settings UI now edits hours instead of a percentage.
   - `ProgressEngine` now compares expected vs actual minutes using an absolute tolerance.
   - Added an absolute-hour status test.

1. Default learning/practice ratio corrected from 60/40 to 45/55.
   - `AppSettingsEntity.learningRatio` now defaults to 0.45.
   - Settings remain user-configurable and existing databases keep their saved value.
   - Added `SettingsDefaultsTest`.
