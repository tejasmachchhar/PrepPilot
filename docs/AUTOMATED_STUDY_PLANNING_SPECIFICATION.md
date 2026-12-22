# PrepPilot — Automated Study Planning Specification

**Status:** Stage A design only. No implementation changes are included.  
**Baseline:** Existing PrepPilot workbook methodology and `PlanningEngine`.

---

## 1. Purpose

This specification defines how PrepPilot should automate workload estimation,
weekly planning and daily planning after a syllabus has been imported and
reviewed.

The automation must reuse the existing capacity and planning engines. It must not
create a second incompatible planning system.

---

## 2. Existing methodology to preserve

The following existing rules remain authoritative:

1. Topic `estimatedHours` covers the full learning + practice + revision effort.
2. Mastery cycles are tracked separately and do not add hidden hours.
3. Learning/practice default allocation is 45% learning and 55%
   practice/revision, configurable.
4. Revision receives a configurable share of non-learning time.
5. Capacity is calculated separately for regular (Flat) and bonus time.
6. Planning uses usable capacity = real capacity × utilisation × (1 − buffer).
7. Allocation is weighted by priority and deadline urgency.
8. No topic receives more minutes than it still needs.
9. Leftover capacity flows to other topics.
10. Daily spread is proportional to each day's capacity.
11. Plans are generated from `max(today, selected week, project start)`.
12. Historical sessions and completed blocks are never rewritten.
13. Mastery and hour-target status remain distinct.

These rules are implemented in `PlanningEngine`, `CapacityEngine` and
`ProgressEngine` and are covered by the current unit tests.

---

## 3. Reusable components

| Component | Reuse |
| --- | --- |
| `TopicEntity`, `SubjectEntity`, `SubtopicEntity` | Persist imported syllabus. |
| `ExamPhaseEntity` | Persist imported exam stages. |
| `PlanningEngine.Input` | Add estimated workload and study profile inputs. |
| `PlanningEngine.weightedAllocate` | Reuse for weekly allocation. |
| `PlanningEngine.distributeAcrossDays` | Reuse for daily spread. |
| `CapacityEngine` | Reuse for Flat/Bonus capacity. |
| `ProgressEngine` | Reuse for progress and status. |
| `IntegrityChecker` | Extend with import and planning consistency checks. |
| `WizardViewModel` | Extend with import and review steps. |
| `SettingsScreen` / `AvailabilityScreen` | Reuse for study profile and availability. |

---

## 4. Workload estimation

### 4.1 Principle

Workload estimation must be transparent, configurable and editable. It must not
use one simplistic formula for all exam types.

Imported AI data provides syllabus structure and optional qualitative
difficulty. It does not prescribe authoritative study hours.

### 4.2 Possible inputs

- Topic difficulty.
- Topic complexity.
- Official or estimated weightage.
- Expected question count.
- Student baseline knowledge.
- Target score.
- Prerequisite dependencies.
- Learning pace.
- Available resources.
- Video duration, when known.
- User-provided workload estimates.
- Previous performance, when available.

### 4.3 Default estimation strategy

When data is insufficient, use conservative defaults and clearly mark them as
estimates.

Suggested default approach:

1. If expected question count is known:
   - Base minutes = expected questions × configured minutes per question.
2. If question count is unknown but weightage is known:
   - Base minutes = weightage percentage × configured base workload.
3. If neither is known:
   - Use difficulty-based default hours:
     - Easy: 4 hours.
     - Medium: 6 hours.
     - Hard: 8 hours.
4. Add subtopic estimates without double-counting parent hours.
5. Adjust for prerequisite dependencies by adding a small dependency factor.
6. Apply a user-configurable pace multiplier.
7. Clamp to configured minimum and maximum topic hours.
8. Round to a sensible increment, for example 0.25 hours.

All defaults and multipliers must be user-visible and editable.

### 4.4 Explanation

For each topic, PrepPilot should be able to show why it received its estimate:

- Which data was used.
- Which defaults were applied.
- Which user settings influenced the result.
- Whether the result is official, derived or estimated.

### 4.5 Manual override

The user must be able to override any estimated workload. Overrides must be
preserved during re-import unless the user chooses to regenerate them.

---

## 5. Learning, practice and revision allocation

The existing allocation remains:

- Learning share: default 45%.
- Revision share of non-learning time: default 35%.
- Practice receives the remainder.

Topic-specific adjustments are allowed where necessary.

Supported activity categories:

- Learning.
- Video.
- Reading.
- Practice.
- Testing.
- Revision.
- PYQ practice.
- Mock tests.

Media duration is never treated as actual study time. When video duration and
video progress are available, PrepPilot may calculate a learning-time
contribution using the configured video ratio, with a manual override and clear
explanation.

Resource progress, media duration, actual study time, planned workload and
credited workload must remain distinct.

---

## 6. Mastery integration

The default mastery template remains:

1. First Reading + Video.
2. Revision 1.
3. Revision 2.

All required cycles must be manually marked Done before the topic is considered
mastered.

Hours alone must never mark mastery.

Video completion alone must not automatically mark the first cycle Done unless
the user confirms it.

Mastery completion remains separate from planned-hour completion.

Configurable templates must continue to work without breaking existing data.

---

## 7. Capacity planning

The existing capacity model remains authoritative:

- Basic mode treats configured hours as net availability.
- Advanced mode starts from 24 hours and subtracts work, commute, sleep,
  exercise, meals/chores and other commitments.
- Requested study is capped at remaining free time with a warning.
- Shifts are selected by weekday bit mask.
- Overrides win over weekly rows.
- Days off produce zero target.
- Bonus time is reported separately and is not assumed unless configured.

### 7.1 Recovery reserve (weekly recovery window)

Implemented as an add-on layer; it does not change workload estimation,
topic weighting, urgency or the learning/practice/revision split. See
`docs/WEEKLY_RECOVERY_SPECIFICATION.md` for the full behaviour contract.

- A project may reserve 5–25% (default 10%, step 1%) of each week's usable
  capacity for catch-up, leaving `content + reserve = usable`. The window is
  the last two days (`WEEKEND`), one off day, spread across the week
  (`BALANCED`), or off. Recovery is part of the plan, not a failure.
- New projects start with a `WEEKEND` window at 10%; projects created before
  the feature keep recovery off until the person enables it in Availability.
- Recovery blocks are marked `isRecovery`, locked against regeneration and
  excluded from the reserve math so they are never double-subtracted. Only
  non-recovery locked blocks reduce daily usable capacity.
- Unfinished past blocks (minus logged coverage, with a 15-minute / 25% floor
  and the topic's remaining estimate cap) form carry-over work. Accepting the
  weekly review places it inside the window; overflow is reported in minutes
  without deleting source rows or spilling automatically.
- Clean weeks (no carry and ≥90% planned minutes completed) can roll one
  recovery shield deterministically, capped at three, spent at most once per
  target week. Without a shield the learner can still recover; the clean-week
  streak restarts.

The planner must continue to report:

- Overload.
- Capacity shortage.
- Infeasible deadlines.
- Underutilised capacity.
- Bonus-capacity dependency.

---

## 8. Weekly planning

Weekly planning must:

- Respect deadlines.
- Respect weekly capacity.
- Respect priority.
- Respect prerequisites where available.
- Respect learning/practice allocation.
- Include revision and testing.
- Avoid excessive concentration of one subject.
- Avoid unrealistic daily schedules.
- Allow user adjustments.

The sum of weekly allocations for an included topic should equal its total
planned workload unless the user explicitly accepts an incomplete plan or an
adjustment.

Shortages and infeasible plans must be explained in plain language.

---

## 9. Daily planning

Daily tasks must be generated according to:

- User availability.
- Weekly allocations.
- Preferred study times.
- Session length preferences.
- Topic priorities.
- Upcoming deadlines.
- Topic dependencies.
- Revision due dates.
- Existing schedule.
- Capacity.
- Learning/practice balance.

Supported features:

- Multiple sessions per day.
- Flexible tasks.
- Fixed schedules.
- Regular/Flat capacity.
- Bonus capacity.
- Optional bonus tasks.

The planner must not assign more work than the user can realistically complete.

A plan preview must be shown before activation.

---

## 10. Adaptive scheduling

After study begins, future planning may adapt based on:

- Actual study time.
- Completed activities.
- Missed sessions.
- Postponements.
- Topic mastery.
- Practice accuracy.
- Question-solving speed.
- Revision results.
- Exam countdown.
- Available capacity.

The system must propose adjustments rather than unexpectedly modifying the
user's schedule.

Each proposal must include:

- Reason for adjustment.
- Affected activities.
- Proposed dates.
- Workload change.
- Impact on deadline.
- Confirmation option.

Completed sessions and historical records must be protected.

---

## 11. Dashboard and analytics

The dashboard should clearly distinguish:

- Syllabus coverage.
- Mastery.
- Hours completed.
- Resource progress.
- Practice performance.
- Schedule status.

Potential metrics include:

- Exam countdown.
- Exam stages.
- Target score.
- Overall syllabus coverage.
- Mastery completion.
- Planned vs actual hours.
- Daily/weekly/monthly time.
- Learning/practice/revision time.
- Flat vs Bonus time.
- Subject-wise and topic-wise time.
- Topics mastered/in progress/not started/behind/overdue/ahead/on track.
- Hours remaining.
- Cycle completion.
- Accuracy and question-solving speed.
- Test and mock scores.
- Section/topic/difficulty performance.
- Improvement trends.
- Today's tasks.
- Weekly plan.
- Upcoming revisions.
- Overdue activities.
- Schedule risk.
- Capacity utilisation.
- Recommended next activity.

A single percentage must not be presented as a substitute for these distinct
dimensions.

---

## 12. Data integrity and migration

Any schema change must:

- Preserve existing study sessions.
- Preserve topic progress.
- Preserve completed mastery cycles.
- Preserve resource progress.
- Preserve schedule history where possible.
- Preserve exam configurations.
- Avoid duplicate topic records.
- Use stable mappings between old and new topic records.
- Validate migration behaviour.

Historical data must not be deleted or silently recalculated.

If a calculation methodology changes, the change must be documented with:

- Old formula.
- New formula.
- Impact.
- Whether historical data is affected.
- Whether recalculation is optional.
- How users can understand the change.

The integrity audit should detect:

- Duplicate topics.
- Invalid hierarchy.
- Missing references.
- Invalid sessions.
- Negative durations.
- Incorrect percentages.
- Weekly allocation mismatches.
- Capacity overload.
- Inconsistent actual hours.
- Invalid resource mappings.
- Invalid mastery status.
- Dashboard discrepancies.
- Unresolved import errors.

---

## 13. Testing requirements

Automated tests should cover:

- Syllabus import validation.
- Prompt generation inputs.
- Planning with imported topics.
- Capacity calculations.
- Workload estimation.
- Learning/practice ratios.
- Revision allocation.
- Progress and status.
- Mastery.
- Migration safety.
- Re-import preservation.

No test should depend on an external AI service.
