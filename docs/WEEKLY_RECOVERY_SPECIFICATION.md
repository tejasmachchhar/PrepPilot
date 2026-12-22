# PrepPilot — Weekly Recovery & Shields Specification

**Status:** Build contract for schema **v7** / backup **v3** (December 2026).
Defaults confirmed by the product owner on 14 December 2026.
**Audience:** Developers, reviewers and QA.

The implementation detail (algorithms, SQL, phase plan, test matrix) lives in
`IMPLEMENTATION_PLAN_WEEKLY_RECOVERY.md`. This document is the behaviour
contract that code and tests are held to.

---

## 1. Problem

The planner already models a weekly buffer (`weeklyBufferPct`), but a buffer is
invisible: nothing marks it, nothing protects it, and nothing happens when a
day is missed. Missed blocks simply stay in the past and the syllabus silently
falls behind.

Weekly recovery makes that invisible slack into a **named, reserved window at
the end of the week** and gives the learner a single, explicit action to move
unfinished work into it.

## 2. Vocabulary

| Term | Meaning |
| --- | --- |
| **Recovery window** | A slice of each week kept free for catching up. Never a full day. |
| **Reserve** | The minutes held back for the window in a given week. |
| **Carry-over** | Unfinished, unlocked past blocks that still represent real work. |
| **Source week** | The week whose completion is assessed (`target − 7 days`). |
| **Target week** | The week that receives recovery blocks. |
| **Settlement** | One accepted recovery review: blocks created + sources closed. |
| **Clean week** | No carry-over from the source week **and** ≥ 90% of its planned minutes done. |
| **Shield** | Earned reward that covers one recovery week without breaking the streak. |

## 3. Product principles

1. **Recovery is a window you can see, not a buffer you must trust.** The
   planner, Availability screen and setup wizard all state the reserved time
   and the content trade-off.
2. **Never silent.** If work is carried or dropped, the review says so in
   minutes.
3. **Recovery is opt-in for existing plans.** It changes how much content fits,
   so upgraded projects start with the window off.
4. **Not too relaxed.** The window defaults to 10% of usable minutes, so content
   still gets the large majority of planned time.
5. **Gamified, not punishing.** Shields are a bonus, never a gate; failing to
   recover only resets a streak.
6. **The plan stays authoritative.** Recovery blocks are locked and preserved by
   later regeneration; the syllabus and future work are never deleted.

## 4. Confirmed defaults

| Decision | Value |
| --- | --- |
| New projects | Recovery **ON**, `WEEKEND`, **10%** |
| Existing projects after upgrade | **OFF** until enabled in Availability / review |
| Reserve range | 0–25%, step 1, default 10% |
| Window modes | `WEEKEND`, `OFF_DAY`, `BALANCED`, `NONE` |
| Shield cost | One per target week (not per batch) |
| Shield cap | 3 outstanding |
| Clean-week threshold | No carry **and** ≥ 90% of planned minutes done |
| Shield roll odds | 35% / 18% / 8% / 0% by current balance |
| Pity roll | 60% when streak ≥ 4 and balance 0 |
| Recovery without a shield | Allowed after explicit confirmation; streak resets |
| Skip | Marks source blocks `SKIPPED`; topics and future work remain |
| Overflow | Reported in minutes; no automatic spill in v1 |
| Notification | Pending recovery added to the existing daily reminder text |

## 5. Planning math

For each week `w`:

```
rawDaily(d) = (regularHours(d) + bonusHours(d)) * 60
usable(d)   = floor(rawDaily(d) * planningUtilization * (1 - weeklyBufferPct))
              - nonRecoveryLockedMinutes(d)
U_w         = Σ usable(d)
R_w         = clamp(round5(U_w * reservePct / 100), 0, floor(U_w * 0.25))
C_w         = U_w - R_w
```

Invariants:

- `reservePct ∈ [0, 25]`; values outside are rejected with an explanation.
- `R_w = 0` when `U_w < 120` minutes or when `R_w < minStudyBlockMinutes` (45).
- The reserve is **additional** to `weeklyBufferPct`; that setting keeps its
  existing meaning.
- The first partial week reserves nothing when fewer than 3 days remain; the
  last partial week reserves proportionally.
- Content + reserve = usable for every week.

Worked example (40 h raw, defaults): usable ≈ 29.9 h, reserve ≈ 3.0 h, content
≈ 26.9 h. Content still receives ~67% of raw free time.

## 6. Window modes

| Mode | Days | Rule |
| --- | --- | --- |
| `WEEKEND` | Last two days of the configured week | Proportional to each day's usable minutes, ≤ 60% of that day; if one day is empty use the other |
| `OFF_DAY` | `recoveryDayOfWeek` (1 = Monday … 7 = Sunday) | All reserve on that day, ≤ 60%; excess spills to the nearest day with capacity |
| `BALANCED` | Every day with capacity | Proportional to usable minutes |
| `NONE` | — | Same as disabled; the review screen offers to enable recovery |

Fallbacks: a window with no capacity for the week degrades to `BALANCED` for
that week with a visible warning. A window never consumes more than 60% of a
day's usable minutes.

## 7. Target week and carry-over

```
targetWeekStart = weekStart(today)
if (lastWindowDay(targetWeekStart) < today) targetWeekStart += 7 days
sourceWeekStart = targetWeekStart - 7 days
```

A block is carry-over when:

```
status == PENDING, date < today, isLocked == false,
topicId != null, topic active and estimatedHours > 0,
unresolved >= max(15, 25% * plannedMinutes)
```

`unresolved = plannedMinutes − min(plannedMinutes, same-topic/same-date session coverage)`.
Carry is capped per topic at the topic's remaining minutes; excess is trimmed
from the newest blocks with an info note. Blocks of inactive or deleted topics
are listed separately as “No longer relevant”, are marked `MOVED` on accept, and
carry no minutes or shield cost.

## 8. Settlement contract

Accepting a review, in one Room transaction:

1. Re-validate the preview against the current snapshot; abort with a reason
   if the project, topics or carry set changed incompatibly.
2. Spend a shield when one is available; otherwise require
   `allowWithoutShield = true` and reset the streak.
3. Create recovery blocks in the target window (`isRecovery = true`,
   `isLocked = true`, `kind` preserved from the source block where sensible).
4. Mark every source block `MOVED` and record the new block id in its note.
5. Insert one `weekly_reviews` row for the target week (unique per project and
   target week) with planned/completed/carried/placed/overflow/reserved
   minutes, batch count, shield flags and a placements JSON array.
6. Roll the clean-week check and, on success, the shield roll; insert at most one
   `recovery_shield_events` row per project/week/type.
7. Return placed minutes, overflow minutes, shield spent/earned and the new
   streak. Never throw for “nothing to do”; return an explicit no-op result.

Hard rules:

- No recovery block is created by `generatePlan`; only a settlement writes them.
- No source block changes state before the transaction commits.
- A shield is never consumed without an explicit accept.
- Overflow is reported, never silently dropped or auto-spilled into next week.

## 9. Skip and dismiss

- **Skip** marks the listed source blocks `SKIPPED`, writes a `DISMISSED`
  review row for the target week, and leaves topics and future plans intact.
- **Later** writes nothing; the banner returns after the next app start.
- Skipped blocks never count towards carry again and never count as done.

## 10. Shields and streak

- A clean week earns one deterministic roll, in order: balance 0 → 35%,
  balance 1 → 18%, balance 2 → 8%, balance ≥ 3 → 0%; if the balance is 0 and
  the streak is ≥ 4 the pity roll is 60% instead of 35%.
- At most one `EARNED` event per project/week; balance = earned − spent.
- Balance never exceeds 3; rolls at the cap are skipped, not banked.
- A shield covers one target week: further top-ups in the same week are free.
- The streak increments on a clean week and resets on a missed week that is
  recovered without a shield.

## 11. Data model (additive, schema v7)

- `availability_profiles` gains `recoveryEnabled` (existing rows `0`),
  `recoveryMode` (`WEEKEND`), `recoveryReservePct` (`10.0`),
  `recoveryDayOfWeek` (`0`).
- `daily_plan_blocks` gains `isRecovery` (existing rows `0`).
- New `weekly_reviews` with a unique `(projectId, targetWeekStartDate)` index.
- New `recovery_shield_events` with a unique
  `(projectId, type, weekStartDate)` index.
- Both tables cascade on project delete.
- Backup format v3 carries reviews and shield events; v2 files restore with
  recovery off and a warning. Restore stays transactional and id-preserving.

Data-safety rules: migrations are additive only; no table is dropped or
rewritten; tests always use an isolated database name and never open
`preppilot.db`.

## 12. UI surfaces

- **Setup wizard step 4:** a recovery card (`Off` / `Weekend` / `Off day` /
  `Spread`) with the reserve slider and a live impact line (“Kept free X ·
  content Y · plan may take ~N extra week(s)”). No extra page or step count.
- **Availability:** a “Recovery window” section mirroring the wizard; turning it
  on shows the same impact line and a confirmation when it changes existing
  plans.
- **Home:** a banner when carry exists (“1 h 45 m from earlier days is
  unfinished · Review”), plus streak and shield balance chips.
- **Recovery review screen:** grouped source blocks, day-by-day window, exact
  placement preview, overflow caption, shield state, and the primary action
  (`Recover with shield` / `Recover anyway` / `Skip`).
- **Planner:** recovery blocks carry a “Recovery” chip and an explaining note;
  the week header shows reserved versus free window minutes.
- **Study:** recovery blocks are ordinary study targets with the same logging.
- **Backup/restore:** summaries mention reviews and shields; previews remain
  non-destructive.

## 13. Non-goals for v1

Automatic spill of overflow, drag-and-drop editing in the review, XP/levels or
other rewards, cloud sync, import-schema or merge-policy changes, planning
weight changes, combined-dashboard controls, a separate notification channel,
and automatic re-planning after settlement.

## 14. Acceptance summary

1. A new project can choose the window in setup; the choice survives restart and
   is editable in Availability.
2. The planner reserves exactly `R_w`, content + reserve equals usable, and no
   day exceeds 60% of its usable minutes for recovery.
3. Past unfinished blocks produce a banner; accepting places them inside the
   window, marks sources `MOVED`, and never duplicates work.
4. Overflow is shown in minutes; source data is never deleted.
5. Clean weeks roll a shield with the confirmed odds; shields are capped,
   one-per-week, and never auto-consumed.
6. Skip closes the blocks and keeps the syllabus and future plan intact.
7. Backup v3 round-trips reviews/shields; v2 restore still works; the
   migration keeps existing data and leaves recovery off.
8. JVM tests, instrumentation, `lintDebug` and a device smoke run are green,
   with screenshots referenced in the status docs.
