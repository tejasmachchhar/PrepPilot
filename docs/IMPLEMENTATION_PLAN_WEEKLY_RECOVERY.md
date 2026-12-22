# PrepPilot — Implementation Plan: Weekly Recovery Window, Weekly Reconciliation and Recovery Shields

**Status:** R0–R8 implemented and verified (19 December 2026); optional 24-hour
Undo is explicitly deferred with data-integrity rationale (see R6 note below).
**Date:** 14 December 2026 (status updated 19 December 2026)
**Audience:** the coding agent that will implement the feature phase by phase.

**Document location note**

Originally written under `/root/.opencode/plan/`; now copied into the repository
at `docs/IMPLEMENTATION_PLAN_WEEKLY_RECOVERY.md`, with the feature contract at
`docs/WEEKLY_RECOVERY_SPECIFICATION.md`.

**Progress log**

- R0 — contract lock: **done**. Decisions confirmed by the user and recorded in
  §12.
- R1 — schema v7 / DAOs / backup v3: **done**. `RecoveryMigrationTest` (3),
  `WeeklyReviewDaoTest` (6), `RecoveryBackupTest` (7) pass; JVM 245/0,
  instrumentation 33/0, lint green. See `docs/IMPLEMENTATION_STATUS.md` §9i.
- R2 — pure domain: **done**. Policy, windows, carry/placement engine, shield
  engine, planning integration, integrity checks; 45 new JVM tests.
- R3 — repository settlement: **done**. `recoveryPreview`, `settleRecovery`,
  `settleCleanWeek`, `skipRecovery`, `dismissRecovery`, policy save, and the
  no-double-count `generatePlan` split; `RecoverySettlementTest` (9) green.
- R4 — wizard/Availability UI: **done**. Shared `RecoveryWindowCard` in setup
  step 4 and Availability; policy saved atomically with availability; new
  projects default to ON.
- R5 — Home, review screen, Planner/Study/Settings: **done**. Banner + shield
  line + week line, `RecoveryScreen`/`RecoveryViewModel`, planner menu/header/
  pills, study pill, settings row, integrity note.
- R6 — reminder text and device visual acceptance: **done**. `ReminderWorker`
  appends pending-recovery topic text through a unit-tested helper;
  `shieldSpentThisWeek` fixes the no-shield success copy (JVM 296/0,
  instrumentation OK 42, lint/assemble green). Device screenshots cover
  off-default, Availability card, wizard step 4, Home banner/week line,
  recovery review/confirmation/success, Planner recovery pill, Study pill and
  restored device data. Optional 24-hour Undo remains unimplemented and is
  recorded as deferred in `docs/IMPLEMENTATION_STATUS.md` §9i.
- R7 — verification and docs: **done** except explicitly deferred items
  (Undo, release-build 32 ms evidence, live TalkBack/font-scale sweep). Import
  E/G matrix was subsequently verified in R8. Docs updated: new spec, plan,
  status evidence and a Recovery reserve subsection in
  `docs/AUTOMATED_STUDY_PLANNING_SPECIFICATION.md`.
- R8 — final hardening acceptance: **done** (19 December 2026). Pinned
  AI-import actions, async Syllabus content/overview optimization, explicit
  clean-week settlement wiring, 8-scenario import navigation matrix and scoped
  visual/accessibility checks verified; JVM 297/0, instrumentation 46/0,
  debug overview median ~93.24 ms → ~39.93 ms. Optional Undo remains deferred
  with the rationale recorded below. See `docs/IMPLEMENTATION_STATUS.md` §9j.

**Relationship to existing plans**

- `docs/IMPLEMENTATION_PLAN_DYNAMIC_AI_IMPORT.md` remains the import/schema
  plan of record. This feature does not change import parsing, merge policy,
  wizard routing or import history.
- `docs/AUTOMATED_STUDY_PLANNING_SPECIFICATION.md` remains the planning
  contract. This plan **adds** a capacity reservation layer; it does not change
  topic weighting, urgency, learning/practice/revision ratios, workload
  estimation or feasibility rules.
- `docs/IMPLEMENTATION_PLAN_BUGFIXES_AND_AI_IMPORT_UX.md` (P0–P2) is assumed
  implemented. This plan must not regress its fixes (always-composed NavHost,
  project gate, snapshot retry, commit guards, timestamped backups).

**Legend**

- **[CONFIRMED]** — verified in the current source.
- **[ASSUMPTION]** — product/engineering decision recommended here.
- **[OPEN]** — needs a user decision before locking.
- **[NON-GOAL]** — deliberately excluded from v1.

---

## 0. One-page summary

**Problem.** PrepPilot already redistributes unfinished topics when the plan is
regenerated, but it does so implicitly and only after the user notices. There is
no end-of-week recovery step, no visible free window reserved for it, and no
incentive to finish the week as planned. As a result, a heavy week creates a
backlog that feels like dropping behind; users either grind or abandon the plan.

**Solution.**

1. At setup, ask for a **Recovery window**: a small share of every week's usable
   study time kept free for unfinished topics. Default: weekends (last two days
   of the configured week), 10% of usable weekly minutes.
2. Reserve that window in `PlanningEngine`, so a generated plan has **real,
   visible free slots** at the end of every week. New content never fills them.
3. Before the week ends (or at the start of the next week), run a **Weekly
   recovery review**: list unfinished blocks, preview exactly where they fit,
   report any overflow honestly, and let the user accept, skip, or postpone.
4. Accepted recovery creates normal study blocks marked `Recovery`, locked so a
   later regeneration preserves them; the source blocks become `MOVED`.
5. **Recovery shields** gamify consistency: a clean week can earn a shield
   (random, diminishing with balance, maximum 3). A recovery week spends one
   shield; without a shield recovery is still allowed but the clean-week streak
   resets. Shields never block studying.

**Non-negotiables**

- No silent drops. If the carry-over does not fit, the exact unplaced minutes
  are shown.
- Recovery is planned, not punitive. Copy and visuals say so.
- Local-only. No account, cloud, new permission or new dependency.
- DB change is additive (v7); backup format bumps to v3 with v2 restore.
- Working tree is preserved; no reset/revert/commit of unrelated files.
- Never test against `preppilot.db`; use isolated DB names.

**Effort estimate:** ~10–11 working days across 8 phases, plus slow on-device
build cycles. Phases R1–R3 are the critical path; R4–R6 are independent UI work.

---

## 1. Current-state audit

### 1.1 What exists today

| Area | Evidence | Consequence |
| --- | --- | --- |
| Capacity model | `CapacityEngine` returns daily regular + bonus hours after fixed commitments; `PlanningEngine.usableCapacity` multiplies by `planningUtilization` (0.85) and `(1 − weeklyBufferPct)` (0.12) | There is slack, but it is invisible and cannot be reserved for a named purpose |
| Planning | `PlanningEngine.buildPlan` computes remaining minutes per topic (`estimate − logged − locked`), allocates weekly minutes by weight, then spreads across days; leftover capacity flows to the next topic | Missed work is redistributed implicitly on the next generation; there is no end-of-week decision point |
| Block lifecycle | `DailyPlanBlockEntity.status` = PENDING / DONE / SKIPPED / MOVED; `PrepRepository.setBlockStatus`; `logSession` marks a linked block DONE or SKIPPED | `MOVED` is displayed in Planner but **never assigned anywhere** in the repository |
| Regeneration | `generatePlan` wipes `deletePendingBlocksFrom(projectId, today)` (only `PENDING` and `isLocked = 0`) and rewrites plans/allocations from the current week | Past pending blocks linger as overdue; locked blocks survive but are not visually distinguished as recovery |
| Weekly visibility | `ProgressEngine.weekStats` + `HomeScreen.WeekCard` show Planned / Logged / Capacity, daily bars and achievement % | Reporting only; no action, no recovery slot, no carry-over list |
| Manual recovery | `PlannerScreen` day cards expose “Move to next day” (`moveBlock`) and lock/delete | One block at a time; no bulk placement into free time |
| Wizard | 6 guided steps; step 4 is availability (`WizardScreen.AvailabilityStep`, `WizardViewModel.saveAvailability`) | Best place to ask for the recovery window without changing step count |
| Availability screen | `AvailabilityScreen` + `AvailabilityViewModel` save basic/advanced availability per project | Natural place to edit the window later |
| Settings | `SettingsScreen` “Availability & planning” section links to Availability and Planner | Add one summary row or extend the existing subtitle |
| Integrity | `Integrity.kt` checks plan/allocations/blocks reconciliation with a 0.2 h tolerance | Must exclude recovery blocks from content reconciliation and add recovery-specific checks |
| Notifications | `ReminderWorker` sends at most one local daily summary | Can mention pending recovery work without a new channel or permission |
| Backup | `BackupManager.VERSION = 2`, export/restore every table, transactional restore | Adding tables requires v3, new mappers and v2-compatible defaults |
| Database | Room **version 6**, migrations 1→6, `PrepDatabase.build(context, name)` test overload | v7 additive migration; reuse the isolated-name pattern |
| Tests | 238 JVM tests, 24 instrumentation tests; DB/commit tests are instrumentation because Robolectric/Room is unusable on this aarch64 device | Plan tests accordingly; do not claim JVM DB coverage |
| Data safety | `ImportMigrationTest` previously wiped the production DB; now uses `p2-migration-test.db` | Every new DB test must use a dedicated file name |

### 1.2 What is missing relative to the request

- No explicit recovery reserve or window in capacity/planning.
- No weekly reconciliation screen, prompt, or end-of-week review.
- No bulk carry-over of unfinished blocks into free slots.
- No free-gap inventory (“this week can absorb N minutes”).
- No shield / streak / reward system.
- No distinction between planned content and recovery work in blocks,
  integrity checks, or backup.
- No user-facing explanation of the trade-off (reserve now vs. recover later).

---

## 2. Product contract

### 2.1 Vocabulary

| Term | Meaning |
| --- | --- |
| **Usable week** | Weekly minutes available for study after real capacity and planning settings, before recovery reservation. Formula below. |
| **Recovery window** | A named slice of the usable week kept free for carry-over. It has concrete days and minutes, not just a percentage. |
| **Recovery reserve** | The number of minutes in the window for a given week (`R_w`). |
| **Content capacity** | Usable minutes minus the reserve (`C_w`); only this is available to new syllabus content. |
| **Carry-over** | Unfinished planned blocks dated before today, after accounting for time already logged against the same topic on the same day. |
| **Weekly review** | The screen/action that turns carry-over into recovery blocks (or closes it). |
| **Recovery block** | A normal `daily_plan_blocks` row with `isRecovery = 1`, `isLocked = 1`, the original topic/kind/label and a note naming the source week. |
| **Shield** | A local, per-project token earned on a clean week, spent on a recovery week. Maximum 3 outstanding. |
| **Streak** | Consecutive weeks with a weekly review that was clean. A shield-protected recovery keeps it; an unshielded recovery resets it. |

### 2.2 Product principles

1. **Ask once, up front.** New projects choose the recovery window during the
   availability step; imported projects get the default and can change it in
   Availability.
2. **Reserve, don't surprise.** The plan says how much is reserved and what it
   costs in content hours. No hidden capacity loss.
3. **One decision per week.** The review is a short, explicit step, not a
   permanent second planner.
4. **Honest overflow.** If carry-over exceeds the window, the app shows the
   exact unplaced minutes and suggests concrete next actions.
5. **Scarcity, not punishment.** Shields are occasional, capped, deterministic
   and never gate the recovery action itself.
6. **No guilt copy.** “Recovery is part of the plan” — not “you failed”.
7. **Local and reversible.** All state is local; a recovery batch is reversible
   for 24 hours (see R6) and never deletes study history.

### 2.3 End-to-end journey

**New project (wizard, manual or AI import)**

1. Step 4 “Your availability” now contains a **Recovery window** card below the
   weekly target:
   - Toggle: *Keep a weekly recovery window* (on by default).
   - Mode: *Weekend (last 2 days)* / *An off day* / *Spread evenly* / *No window*.
   - Reserve: 5–25% step 1, default 10%.
   - Live preview: “≈ 3 h 00 m kept free each week · new content 26 h 55 m ·
     plan may finish ~1 week later”.
   - Shield explainer, two sentences.
2. Plan generation reserves the window. `PlanResult` reports the reserve.
3. During the week, Home shows the window in the “This week” card.
4. If a planned block is missed:
   - On the last day(s) of the week, and at the start of the next week, Home
     shows a **Recovery banner** with pending minutes and a Review button.
   - The Planner menu also has **Weekly recovery** at all times.
5. Review screen:
   - Shows last week's completion and the current carry-over list.
   - Shows the target week's window, day by day, and a placement preview.
   - Shows shield balance and streak.
   - Primary action: **Fit into recovery window**. If no shield: a second
     confirmation, **Recover without a shield**, warns that the streak resets.
   - Secondary: **Skip these** (closes the missed blocks as `SKIPPED`; topics
     remain in the syllabus and future plans).
   - Tertiary: **Later** (dismisses until tomorrow).
6. Accept creates recovery blocks, marks sources `MOVED`, spends at most one
   shield for the target week, and records the review.
7. A clean week (no carry from that week and ≥ 90% of its planned minutes done)
   earns a streak step and a deterministic shield roll when its review is
   opened; Home shows the shield/streak.
8. Changing the policy later in **Settings → Availability → Recovery window**
   affects the next generated plan; existing recovery blocks are untouched.

### 2.4 Planning math

For each week `w`:

```
rawDaily(d)   = (regularHours(d) + bonusHours(d)) * 60
usable(d)     = floor(rawDaily(d) * planningUtilization * (1 - weeklyBufferPct))
                - nonRecoveryLockedMinutes(d)
U_w           = Σ usable(d) over the week
R_w           = clamp(round5(U_w * reservePct / 100), 0, floor(U_w * 0.25))
C_w           = U_w - R_w
```

Rules:

- `reservePct` ∈ [0, 25]. Above 25 the UI refuses with an explanation.
- If `U_w < 120` minutes, the reserve is 0 and the UI says the week is too
  small for a recovery window. Never reserve the majority of a short week.
- `R_w` is rounded to 5 minutes for readable UI.
- If `R_w < minStudyBlockMinutes` (45 default), the reserve is 0 for that week.
- The reserve is **in addition** to `weeklyBufferPct`. The buffer remains the
  general safety margin; the window is the named, placeable recovery slice.
- The reserve never applies to the project's first partial week if fewer than
  3 days remain; it starts with the first full week. (Documented to avoid a
  tiny first-week window.)
- The last partial week reserves proportionally to its usable minutes.

Worked example (defaults, 40 h of raw free time in a week):

```
usable   = 40 h * 0.85 * 0.88 = 29.92 h
reserve  = 10% of 29.92 h      =  2.99 h  -> 3 h 00 m
content  = 29.92 - 2.99        = 26.93 h
slack    = 40 - 26.93          = 13.07 h  (utilisation + buffer + reserve)
```

So new content gets ~67% of raw free time, and ~33% remains as buffer, reserve
and planning slack. This is the intended “not too relaxed, not brittle” point.

**Impact wording.** The wizard and Availability card show: “This reserves
`X` each week. Content drops from `Y` to `Z`. At your current workload the plan
may take `N` extra week(s).” Compute `N` from remaining minutes ÷ content
minutes, rounded up; if the workload does not fit either way, show the existing
feasibility warning instead of a misleading number.

### 2.5 Recovery window modes

| Mode | Window days | Distribution | Notes |
| --- | --- | --- | --- |
| `WEEKEND` (default) | Last two days of the configured week (`weekStartDay + 5`, `+6`) | Proportional to each day's usable minutes, capped at 60% of that day | If one day has no capacity, use the other; if both are 0, fall back to `BALANCED` for that week with a warning |
| `OFF_DAY` | The configured weekday (`recoveryDayOfWeek` 1–7) | All reserve on that day, capped at 60% of its usable minutes; excess goes to the previous day with capacity, then the next | If the day is 0 h, fall back to `BALANCED` with a warning |
| `BALANCED` | Every day with capacity | Proportional to usable minutes | Lowest visibility, useful for shift workers |
| `NONE` | — | — | Equivalent to `enabled = false`; review screen offers to turn it on |

The window never consumes more than 60% of a single day's usable minutes, so a
“recovery day” never becomes a full study day by stealth.

### 2.6 Target week, source week and carry-over

**Target week.** The week that will receive recovery blocks. It is the current
week when its window still has a day ≥ today; otherwise the next week.

```
targetWeekStart = weekStart(today)
if (lastWindowDay(targetWeekStart) < today) targetWeekStart += 7 days
```

- `WEEKEND` on Mon–Sun always targets the current week (weekend is ahead or is
  today). `OFF_DAY` after the off-day targets next week. `BALANCED` targets the
  current week.
- If the project ends before the target week's window, the review shows “No
  recovery window before the project ends” and only offers Skip/Later.

**Source week.** `sourceWeekStart = targetWeekStart − 7 days`. It is the week
whose completion and cleanliness are assessed for the streak/shield roll.

**Carry-over set.** All blocks that satisfy:

```
status == PENDING
date < today
isLocked == false
topicId != null and the topic is active with estimatedHours > 0
```

This deliberately includes earlier days of the current week, so a Saturday
review recovers Monday–Friday slips into the same weekend window. It also
includes last week's blocks on Monday, which land in the upcoming weekend.

**Coverage rule (avoid ghost carry).** For each block, count sessions for the
same topic and date (status ≠ SKIPPED, `actualMinutes > 0`), capped at the block
minutes. Allocate that coverage to blocks on the same topic/date in date/id
order. The unresolved part is:

```
unresolved = plannedMinutes - min(plannedMinutes, coverage)
```

The block is carry-over when:

```
unresolved >= max(15, 25% of plannedMinutes)
```

Small leftovers (e.g. a 60-minute block with 45 minutes logged) are treated as
fulfilled and do not create recovery work. This prevents phantom carry when a
user logs a session without ticking the block.

**Topic cap.** Sum carry per topic and cap it at the topic's remaining minutes:

```
topicRemaining = max(0, estimatedHours*60 - actualMinutesLoggedTotal)
```

If carry exceeds it, trim the newest blocks first and add an info note. This
avoids asking a learner to recover more than the topic still needs.

**Inactive/deleted topics.** Their past blocks appear in a separate “No longer
relevant” group; on accept they are marked `MOVED` with a note, no minutes are
carried, and no shield is spent for them.

### 2.7 Placement algorithm (v1)

Inputs: `CarryItem(sourceBlockId, topicId, kind, label, originalDate, minutes)`
sorted by `(originalDate, topic priority, subject orderIndex, block id)`, and
window slots `slots(date) = reservedMinutes(date) − alreadyPlacedRecoveryMinutes(date)`.

Rules:

1. Fill the earliest window day first. This gets recovery done sooner and keeps
   later days free for life.
2. A block fits whole when `minutes ≤ slot`. Otherwise split it into chunks of at
   least `minStudyBlockMinutes`; the tail below the minimum is merged into the
   previous chunk on the same day, or moved whole to the next slot. Never create
   a 5-minute recovery block.
3. Never exceed `slots(date)`. If an item cannot fit any slot, it is unplaced.
4. At most 3 distinct topics per recovery day (recovery is narrow by design).
5. Output is deterministic and re-computed inside the settlement transaction;
   the UI preview is never trusted as the write source.

Result:

```
placedMinutes + overflowMinutes == selectedCarryMinutes
```

If `overflowMinutes > 0`, the review shows: “Only `X` fits the window. `Y` does
not fit.” with:
- **Open Planner** (adjust manually),
- **Lower this week's reserve next time** hint,
- **Skip the rest** (marks those source blocks `SKIPPED`).
- **[NON-GOAL]** automatically spilling into the following week's reserve.

### 2.8 Shields and streak

**Balance**

```
balance = clamp(earned - spent, 0, 3)
```

**Earning.** Only a clean source week can earn. A week is clean when:

```
plannedMinutes > 0
carryFromSourceWeek == 0
completedMinutes >= 0.9 * plannedMinutes
```

where `completedMinutes` = DONE block minutes + covered minutes from logs
(§2.6), and `plannedMinutes` excludes `MOVED`.

**Deterministic roll** (no re-rolling by reopening the screen):

```
seed = projectId * 1_000_003 + sourceWeekStart.toEpochDay()
chance =
  balance >= 3                    -> 0.00
  balance == 2                    -> 0.08
  balance == 1                    -> 0.18
  balance == 0 and streak >= 4    -> 0.60   // pity
  balance == 0                    -> 0.35
outcome = splitMix64(seed).nextDouble() < chance
```

- At most one roll per source week, recorded on the review row. Reopening or
  restoring a backup never changes the outcome.
- Maximum 3 outstanding. At 3, the week still increments the streak but no roll
  happens; the UI says “Shield bank full”.
- A shield is never earned for a week with no plan blocks.

**Spending.** Acceptance that places ≥ 1 minute of recovery spends at most one
shield **per target week** (not per batch), recorded in the shield ledger with
`weekStartDate = targetWeekStart`. Top-up batches in the same target week do not
spend again.

**No shield.** The primary button becomes **Recover without a shield** after a
confirmation that says the clean-week streak will restart at 0. Recovery is
still allowed; the app never blocks it.

**Streak.**

| Event | `streakAfter` |
| --- | --- |
| clean source week | previous streak + 1 |
| recovery placed and a shield was spent or already spent this target week | previous streak unchanged (protected) |
| recovery placed with no shield | 0 |
| skip / close without placing | 0 |
| no blocks in the source week | previous streak unchanged (neutral, no roll) |

`previousStreak` = the `streakAfter` of the review row for
`sourceWeekStart − 7` (i.e. `targetWeekStart − 14`), or 0 when no row exists.
Missing a weekly review breaks the chain; this is intentional (“streak requires
a weekly check-in”) and is stated in the UI.

### 2.9 Edge cases

| Case | Behaviour |
| --- | --- |
| Project starts mid-week | No reserve for a partial first week with < 3 days; content only |
| Project ends mid-week | Reserve proportional to that week's usable minutes |
| `weekStartDay` ≠ Monday | All calculations use the project setting; window days are relative |
| Off-day has 0 h | `BALANCED` fallback for that week + warning, never a crash |
| No availability rows | Existing default profile is created by `generatePlan`; recovery defaults apply |
| No active topics | No plan; review shows “No plan to recover” |
| Reserve < min block | Reserve is 0 for that week; UI explains |
| Huge carry (weeks of backlog) | Placed portion + exact overflow; no silent truncation |
| Topic deleted/archived | “No longer relevant” group; blocks closed, no minutes carried |
| Block already locked | Excluded from carry (user pinned it) |
| Session logged after the review | Review numbers stay as settled; a note says “settled on …”. Late logs are rare; no retroactive shield changes |
| Regenerate after acceptance | Recovery blocks are locked; `deletePendingBlocksFrom` skips them; reserve for that week = actually placed minutes |
| Regenerate before acceptance | The window is recomputed for each week; no recovery blocks exist yet |
| Clear future plan | Deletes only pending unlocked content; recovery stays. Copy explains |
| Manual move of a recovery block | Allowed; block keeps `isRecovery` and lock; review note says “adjusted manually” |
| Two devices / restore | Backup v3 carries reviews/shields; deterministic seeds prevent duplicate rolls |
| Time zone / DST | Local dates only (`LocalDate`), same as the rest of the app |
| Multi-project dashboard | Recovery is per project; combined view shows no recovery controls |
| Import shell / onboarding | New shell project uses defaults (ON, weekend, 10%); identity overwrite logic untouched |
| Same-day double tap | Transaction + unique index + state guards; one row, one set of blocks, one shield |

---

## 3. Data model and migrations

### 3.1 Entity changes

**`AvailabilityProfileEntity`** — add four columns:

```kotlin
val recoveryEnabled: Boolean = true,
/** WEEKEND / OFF_DAY / BALANCED / NONE */
val recoveryMode: String = "WEEKEND",
val recoveryReservePct: Double = 10.0,
/** 0 = last two days; 1 = Monday ... 7 = Sunday. */
val recoveryDayOfWeek: Int = 0,
```

**`DailyPlanBlockEntity`** — add:

```kotlin
val isRecovery: Boolean = false,
```

The existing `kind`, `label`, `note`, `isLocked` and `status` remain the source
of truth for display and logging.

**New `WeeklyReviewEntity`** (`weekly_reviews`):

```kotlin
@Entity(
    tableName = "weekly_reviews",
    foreignKeys = [ForeignKey(
        entity = ProjectEntity::class,
        parentColumns = ["id"],
        childColumns = ["projectId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [
        Index("projectId"),
        Index(value = ["projectId", "targetWeekStartDate"], unique = true),
    ],
)
data class WeeklyReviewEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    /** Week being assessed (target - 7 days). */
    val sourceWeekStartDate: String,
    /** Week receiving recovery blocks. */
    val targetWeekStartDate: String,
    /** SETTLED / DISMISSED */
    val status: String,
    val plannedMinutes: Int = 0,
    val completedMinutes: Int = 0,
    val carriedMinutes: Int = 0,
    val placedMinutes: Int = 0,
    val overflowMinutes: Int = 0,
    val reservedMinutes: Int = 0,
    val batches: Int = 0,
    val shieldSpent: Boolean = false,
    val shieldEarned: Boolean = false,
    val streakAfter: Int = 0,
    val clean: Boolean = false,
    /** JSON array of {date,topicId,kind,minutes,sourceBlockId,batchAt}. */
    val placementsJson: String = "[]",
    val notes: String = "",
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)
```

**New `RecoveryShieldEventEntity`** (`recovery_shield_events`):

```kotlin
@Entity(
    tableName = "recovery_shield_events",
    foreignKeys = [ForeignKey(
        entity = ProjectEntity::class,
        parentColumns = ["id"],
        childColumns = ["projectId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [
        Index("projectId"),
        Index(value = ["projectId", "type", "weekStartDate"], unique = true),
    ],
)
data class RecoveryShieldEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    /** EARNED / SPENT */
    val type: String,
    val reason: String = "",
    val weekStartDate: String,
    val createdAt: Long = 0,
)
```

The unique `(projectId, type, weekStartDate)` index enforces “one earn and one
spend per week” at the database level, which is the last line of defence against
double taps and restore replays.

**`ProjectSnapshot`** — add:

```kotlin
val reviews: List<WeeklyReviewEntity> = emptyList(),
val shieldEvents: List<RecoveryShieldEventEntity> = emptyList(),
```

Load them in `loadSnapshot` in the same pass; add id/date indexes in memory as
needed.

### 3.2 Migration 6 → 7 (additive only)

```sql
ALTER TABLE availability_profiles ADD COLUMN recoveryEnabled INTEGER NOT NULL DEFAULT 0;
ALTER TABLE availability_profiles ADD COLUMN recoveryMode TEXT NOT NULL DEFAULT 'WEEKEND';
ALTER TABLE availability_profiles ADD COLUMN recoveryReservePct REAL NOT NULL DEFAULT 10.0;
ALTER TABLE availability_profiles ADD COLUMN recoveryDayOfWeek INTEGER NOT NULL DEFAULT 0;

ALTER TABLE daily_plan_blocks ADD COLUMN isRecovery INTEGER NOT NULL DEFAULT 0;

CREATE TABLE IF NOT EXISTS weekly_reviews (
    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    projectId INTEGER NOT NULL,
    sourceWeekStartDate TEXT NOT NULL,
    targetWeekStartDate TEXT NOT NULL,
    status TEXT NOT NULL,
    plannedMinutes INTEGER NOT NULL DEFAULT 0,
    completedMinutes INTEGER NOT NULL DEFAULT 0,
    carriedMinutes INTEGER NOT NULL DEFAULT 0,
    placedMinutes INTEGER NOT NULL DEFAULT 0,
    overflowMinutes INTEGER NOT NULL DEFAULT 0,
    reservedMinutes INTEGER NOT NULL DEFAULT 0,
    batches INTEGER NOT NULL DEFAULT 0,
    shieldSpent INTEGER NOT NULL DEFAULT 0,
    shieldEarned INTEGER NOT NULL DEFAULT 0,
    streakAfter INTEGER NOT NULL DEFAULT 0,
    clean INTEGER NOT NULL DEFAULT 0,
    placementsJson TEXT NOT NULL DEFAULT '[]',
    notes TEXT NOT NULL DEFAULT '',
    createdAt INTEGER NOT NULL,
    updatedAt INTEGER NOT NULL,
    FOREIGN KEY(projectId) REFERENCES projects(id) ON DELETE CASCADE
);

CREATE UNIQUE INDEX IF NOT EXISTS index_weekly_reviews_projectId_targetWeekStartDate
    ON weekly_reviews(projectId, targetWeekStartDate);
CREATE INDEX IF NOT EXISTS index_weekly_reviews_projectId
    ON weekly_reviews(projectId);

CREATE TABLE IF NOT EXISTS recovery_shield_events (
    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    projectId INTEGER NOT NULL,
    type TEXT NOT NULL,
    reason TEXT NOT NULL DEFAULT '',
    weekStartDate TEXT NOT NULL,
    createdAt INTEGER NOT NULL,
    FOREIGN KEY(projectId) REFERENCES projects(id) ON DELETE CASCADE
);

CREATE UNIQUE INDEX IF NOT EXISTS index_recovery_shield_events_projectId_type_weekStartDate
    ON recovery_shield_events(projectId, type, weekStartDate);
CREATE INDEX IF NOT EXISTS index_recovery_shield_events_projectId
    ON recovery_shield_events(projectId);
```

**Critical default choice.** The SQL default for `recoveryEnabled` is `0`, but
the Kotlin entity default is `true`. Room inserts all columns explicitly, so:

- **Existing projects** upgraded to v7 get recovery **off** and must opt in
  (Availability screen or the review screen CTA). No silent capacity change.
- **New projects** and auto-created profiles get recovery **on** with the
  default 10% weekend window.
- v2 backups restored into v7 also default to off, matching migrated projects.

This is the recommended behaviour; see §12 if the user prefers on-by-default.

### 3.3 DAO additions

`PlanDao`:

```kotlin
@Query("SELECT * FROM weekly_reviews WHERE projectId = :projectId ORDER BY targetWeekStartDate DESC")
fun observeReviews(projectId: Long): Flow<List<WeeklyReviewEntity>>

@Query("SELECT * FROM weekly_reviews WHERE projectId = :projectId ORDER BY targetWeekStartDate DESC")
suspend fun getReviews(projectId: Long): List<WeeklyReviewEntity>

@Query("SELECT * FROM weekly_reviews WHERE projectId = :projectId AND targetWeekStartDate = :target LIMIT 1")
suspend fun getReviewForTarget(projectId: Long, target: String): WeeklyReviewEntity?

@Insert suspend fun insertReview(review: WeeklyReviewEntity): Long
@Update suspend fun updateReview(review: WeeklyReviewEntity)

@Query("SELECT * FROM recovery_shield_events WHERE projectId = :projectId ORDER BY createdAt ASC")
fun observeShieldEvents(projectId: Long): Flow<List<RecoveryShieldEventEntity>>

@Query("SELECT * FROM recovery_shield_events WHERE projectId = :projectId ORDER BY createdAt ASC")
suspend fun getShieldEvents(projectId: Long): List<RecoveryShieldEventEntity>

@Insert(onConflict = OnConflictStrategy.IGNORE)
suspend fun insertShieldEvent(event: RecoveryShieldEventEntity): Long

@Query("SELECT COUNT(*) FROM daily_plan_blocks WHERE projectId = :projectId AND status = 'PENDING' AND date < :today AND isLocked = 0")
suspend fun countPastPending(projectId: Long, today: String): Int
```

`BackupDao`: add the two table readers/writers and `clearWeeklyReviews()` /
`clearShieldEvents()`. Clear them **before** `clearProjects()`.

### 3.4 Backup format v3

- `VERSION = 3`.
- Export `weeklyReviews` and `recoveryShields`.
- `toProfile()` adds `optBoolean("recoveryEnabled", false)`,
  `optString("recoveryMode", "WEEKEND")`,
  `optDouble("recoveryReservePct", 10.0)`,
  `optInt("recoveryDayOfWeek", 0)`.
- `toBlock()` adds `optBoolean("isRecovery", false)`.
- Restore clears the new tables in child-first order.
- If `version < 3`, append a warning: *“This backup predates weekly recovery;
  recovery history is empty and existing projects start with the window off.”*
- `RestoreResult` may gain `reviews: Int = 0` and `shields: Int = 0` with
  defaults; `BackupScreen` needs no change if it ignores them.

### 3.5 Data-safety rules for all data changes

- Every instrumentation test uses `PrepDatabase.build(context, "<unique>.db")`.
  Never `PrepDatabase.NAME`, never the production file.
- Migration tests use `recovery-migration-test.db` and assert v6 rows survive.
- Device QA exports a full backup before any manual seeding and uses a
  throwaway project, never the demo project.
- No uninstall, no `pm clear`, no `adb shell rm` of app data.
- A restore test writes only into an isolated DB, not the app's live DB.

---

## 4. Domain design

### 4.1 `RecoveryPolicy` (new, `domain/RecoveryPolicy.kt`)

```kotlin
enum class RecoveryWindowMode { WEEKEND, OFF_DAY, BALANCED, NONE }

data class RecoveryPolicy(
    val enabled: Boolean = true,
    val mode: RecoveryWindowMode = RecoveryWindowMode.WEEKEND,
    val reservePct: Double = 10.0,
    /** 0 = last two days, 1 = Monday ... 7 = Sunday. */
    val dayOfWeek: Int = 0,
) {
    val active: Boolean get() = enabled && mode != RecoveryWindowMode.NONE && reservePct > 0.0
    fun normalised(): RecoveryPolicy
    companion object {
        const val MAX_PCT = 25.0
        const val MIN_WEEKLY_MINUTES = 120
        fun from(profile: AvailabilityProfileEntity?): RecoveryPolicy
        val disabled = RecoveryPolicy(enabled = false, mode = RecoveryWindowMode.NONE, reservePct = 0.0)
    }
}
```

`normalised()` clamps the percentage, maps an invalid day to 0 and forces
`enabled = false` when the mode is `NONE`. Both the wizard and Availability use
it before saving; the repository normalises again.

### 4.2 `RecoveryWindows` (new, `domain/RecoveryWindows.kt`)

```kotlin
data class RecoveryWeek(
    val weekStart: LocalDate,
    val windowDates: List<LocalDate>,
    val reservedMinutesByDate: Map<LocalDate, Int>,
    val contentMinutesByDate: Map<LocalDate, Int>,
    val reservedMinutes: Int,
    val contentMinutes: Int,
)

object RecoveryWindows {
    fun forWeeks(
        usableByDate: Map<LocalDate, Int>,
        weekStartDay: Int,
        policy: RecoveryPolicy,
        existingRecoveryByDate: Map<LocalDate, Int> = emptyMap(),
    ): List<RecoveryWeek>
}
```

Algorithm:

1. Group usable dates by week and sort.
2. For each week, `U = sum(usable)`. Skip weeks with `U < 120` or fewer than 3
   days in the project window.
3. `R = roundTo5(U * pct/100)`, capped at `U * 0.25`; if `R < minBlock`, `R = 0`.
4. Select window days per mode. If the eligible days have 0 capacity, fall back
   to `BALANCED` and append a warning to the caller (returned via a separate
   `warnings` field or a `RecoveryWeek` property).
5. Distribute `R` across eligible days proportional to usable, cap each day at
   `0.6 * usable(day)`, then redistribute the remainder to other eligible days.
6. For dates in `existingRecoveryByDate`, override the computed reserve with the
   actual placed minutes for that week, and set `content = usable − actual`.
7. `contentByDate = usable − reserve`.
8. Emit totals and the ordered window dates.

`existingRecoveryByDate` is how a settled week releases unused reserve: if 1 h
30 m of a 3 h window is already placed, the other 1 h 30 m is available to
content on the next regeneration, instead of being permanently idle.

### 4.3 `RecoveryEngine` (new, `domain/RecoveryEngine.kt`)

Pure functions, no Android imports:

```kotlin
data class CarryItem(
    val sourceBlockId: Long,
    val topicId: Long,
    val subjectId: Long?,
    val kind: String,
    val label: String,
    val originalDate: LocalDate,
    val minutes: Int,
    val topicPriority: Int,
)

data class RecoveryPlacement(
    val date: LocalDate,
    val sourceBlockId: Long,
    val topicId: Long,
    val kind: String,
    val label: String,
    val minutes: Int,
)

data class RecoveryPreview(
    val sourceWeekStart: LocalDate,
    val targetWeekStart: LocalDate,
    val plannedMinutes: Int,
    val completedMinutes: Int,
    val completionPct: Double,
    val carryItems: List<CarryItem>,
    val ignoredBlocks: List<Pair<Long, String>>,
    val reservedMinutes: Int,
    val slots: Map<LocalDate, Int>,
    val placements: List<RecoveryPlacement>,
    val overflowMinutes: Int,
    val shieldBalance: Int,
    val streakWeeks: Int,
    val cleanSourceWeek: Boolean,
    val shieldOutcome: Boolean,
    val warnings: List<String>,
)

object RecoveryEngine {
    fun targetWeekStart(today: LocalDate, weekStartDay: Int, policy: RecoveryPolicy): LocalDate
    fun preview(snapshot: ProjectSnapshot, today: LocalDate): RecoveryPreview?
    fun carryItems(snapshot: ProjectSnapshot, today: LocalDate): List<CarryItem>
    fun place(
        items: List<CarryItem>,
        slots: Map<LocalDate, Int>,
        minBlockMinutes: Int,
    ): Pair<List<RecoveryPlacement>, Int>
}
```

Key rules as specified in §2.6–2.7. `preview` is O(blocks + sessions) and is
called on `Dispatchers.Default` from the ViewModel/repository.

### 4.4 `ShieldEngine` (new, `domain/ShieldEngine.kt`)

```kotlin
object ShieldEngine {
    const val MAX_SHIELDS = 3

    fun balance(events: List<RecoveryShieldEventEntity>): Int
    fun chanceFor(balance: Int, streak: Int): Double
    fun roll(projectId: Long, sourceWeekStart: LocalDate, balance: Int, streak: Int): Boolean
    fun isCleanWeek(
        blocks: List<DailyPlanBlockEntity>,
        sessions: List<StudySessionEntity>,
        sourceWeekStart: LocalDate,
        weekStartDay: Int,
    ): Boolean
}
```

- `balance` ignores negative results (`coerceAtLeast(0)`).
- `roll` uses a tiny SplitMix64 implementation in the same file (testable,
  no `java.util.Random` platform dependence). Seed formula in §2.8.
- `isCleanWeek` uses the coverage rule; `plannedMinutes` excludes MOVED.

### 4.5 `PlanningEngine` changes

`Input` gains:

```kotlin
val recovery: RecoveryPolicy = RecoveryPolicy.disabled,
val existingRecoveryByDate: Map<LocalDate, Int> = emptyMap(),
```

`buildPlan`:

1. Compute `RecoveryWindows.forWeeks(capacities, settings.weekStartDay, recovery, existingRecoveryByDate)`.
2. Use `contentMinutesByDate` for `usableDates` and all scheduling.
3. Keep weights, distribution, focus limit, prerequisites and feasibility
   logic untouched.
4. Add `RecoverySummary` to `PlanResult` (below).
5. Add a warning when the reserve reduces the scheduled hours materially:
   *“Recovery window reserves 3 h 00 m each week; content is 26 h 55 m.”* The
   feasibility shortage message already covers the rest.

`usableCapacity` stays as-is; it remains the “pre-recovery usable” function used
by tests and the Availability preview.

### 4.6 `PlanResult` changes

```kotlin
data class RecoveryWeekSummary(
    val weekStart: LocalDate,
    val reservedMinutes: Int,
    val contentMinutes: Int,
    val windowDates: List<LocalDate>,
)

data class RecoverySummary(
    val enabled: Boolean,
    val mode: String,
    val reservePct: Double,
    val reservedMinutes: Int,
    val contentMinutes: Int,
    val weeks: List<RecoveryWeekSummary>,
)

data class PlanResult(
    val projectId: Long,
    val weeks: List<WeekAllocation>,
    val feasibility: FeasibilityReport,
    val warnings: List<String>,
    val recovery: RecoverySummary? = null,
)
```

Default `null` keeps every existing test constructor source-compatible.

### 4.7 Integrity changes

In `Integrity.kt`:

- Content reconciliation (`plan.plannedHours` vs blocks) must exclude
  `isRecovery` blocks, or recovery blocks will always trigger “Daily blocks
  changed”.
- Add an info/warning when a week has recovery blocks but no matching settled
  review row.
- Verify for each settled review:
  `carriedMinutes == placedMinutes + overflowMinutes` (± 1 minute).
- Verify placed recovery blocks for the target week sum to `placedMinutes`
  (± 1 minute).
- Verify the shield balance is in `0..3` and equals earned − spent.
- Verify no negative streak values.
- Verify `targetWeekStartDate` is a valid week start for the project's
  `weekStartDay`.
- Keep everything non-destructive and report-only.

---

## 5. Repository integration (`PrepRepository`)

### 5.1 Snapshot loading

- Add `reviews` and `shieldEvents` to the single-pass load and to
  `ProjectSnapshot`.
- No extra invalidation path; `invalidate()` already refreshes everything.
- Add convenience fields/properties if useful (`latestReview`,
  `shieldBalance`), computed in memory, not stored.

### 5.2 Policy read/write

```kotlin
suspend fun recoveryPolicy(projectId: Long): RecoveryPolicy
suspend fun saveRecoveryPolicy(projectId: Long, policy: RecoveryPolicy)
```

- `saveRecoveryPolicy` ensures a profile exists (insert a default if absent),
  copies the four fields, sets `updatedAt`, calls `invalidate()`.
- `saveBasicAvailability` gains an optional `recovery: RecoveryPolicy? = null`
  parameter, applying it in the same profile upsert. `saveAdvanced` already
  receives a profile; the Availability screen copies the fields into it before
  saving.
- The wizard saves availability and policy in one `vm.saveAvailability(...)`
  call; if the policy write fails, the existing error banner shows and the step
  does not advance.

### 5.3 `generatePlan` changes

Current flow (preserve the rest):

```kotlin
val lockedBlocks = snapshot.blocks.filter {
    it.isLocked && it.status == PENDING && date >= start
}
val lockedByDate = ...
val usable = PlanningEngine.usableCapacity(capacities, settings, lockedByDate)
```

New flow:

1. Split locked blocks:
   - `recoveryLocked` = locked, PENDING, date ≥ start, `isRecovery`.
   - `otherLocked` = the rest.
2. `lockedByDate` for `usableCapacity` uses **only `otherLocked`**.
3. `lockedByTopic` includes **all** locked blocks (recovery reduces the topic's
   remaining minutes).
4. `existingRecoveryByDate` = `recoveryLocked` grouped by date.
5. Call `PlanningEngine.buildPlan` with `recovery = RecoveryPolicy.from(profile)`
   and `existingRecoveryByDate`.
6. `persistPlan` is unchanged: it deletes pending **unlocked** blocks from
   `start`, so recovery blocks survive, and it writes content allocations only.
7. The success message may mention the reserve:
   *“Plan generated: 26 h 55 m content + 3 h 00 m recovery reserve per week.”*
   Keep it short; the full detail is in `PlanResult.recovery`.

**Why not double-count:** `usable` includes the reserved minutes; recovery
blocks are not subtracted from `usable` via `lockedByDate`. The engine then
subtracts the actual/expected reserve when it computes content capacity. This is
the single most important invariant of the implementation; add a unit test for
it.

### 5.4 `recoveryPreview`

```kotlin
suspend fun recoveryPreview(projectId: Long, today: LocalDate = Dates.today()): RecoveryPreview? =
    withContext(Dispatchers.Default) {
        loadSnapshot(projectId)?.let { RecoveryEngine.preview(it, today) }
    }
```

No writes. Called by `RecoveryViewModel` and optionally the Home badge.

### 5.5 `settleRecovery` (the critical transaction)

```kotlin
data class RecoverySettlement(
    val review: WeeklyReviewEntity,
    val placedMinutes: Int,
    val overflowMinutes: Int,
    val shieldSpent: Boolean,
    val shieldEarned: Boolean,
    val streakAfter: Int,
)

suspend fun settleRecovery(
    projectId: Long,
    today: LocalDate,
    includeSourceBlockIds: Set<Long>? = null, // null = all
    allowWithoutShield: Boolean = false,
): RecoverySettlement
```

Steps:

1. Load the snapshot (outside the write transaction) and compute the preview.
2. Resolve the target week; require a project, active topics and at least one
   carry item (or a clean week to record).
3. Compute the selected items; re-run `RecoveryEngine.place` for the selected
   set. Never trust placements sent from the UI.
4. `db.withTransaction { … }`:
   a. Re-read the review row for `targetWeekStart`. If `SETTLED` with the same
      batch intent, return it (idempotent). Top-ups are allowed and accumulate.
   b. Re-read the blocks and re-validate that selected sources are still
      PENDING and unlocked. Drop anything the user changed meanwhile, with a
      note.
   c. If `placedMinutes > 0`:
      - `balance = ShieldEngine.balance(events)` read inside the transaction.
      - if `balance == 0 && !allowWithoutShield` → throw `ShieldRequiredException`.
      - if `balance == 0 && allowWithoutShield` → `shieldSpent = false`,
        `streakAfter = 0`.
      - if `balance > 0` and no SPENT event exists for `targetWeek` → insert
        SPENT; `shieldSpent = true`.
      - Insert one `DailyPlanBlockEntity` per placement:
        `isRecovery = true`, `isLocked = true`, `status = PENDING`,
        `note = "Recovered from week of <source>"`, original topic/kind/label.
      - Mark included source blocks `MOVED` and append “· recovered to <date>”.
      - Mark excluded carry blocks `SKIPPED` with “closed in weekly review”.
      - Mark ignored inactive-topic blocks `MOVED` with “topic inactive”.
   d. If `placedMinutes == 0` (skip or nothing fits): mark selected sources
      `SKIPPED`, no shield spend, `streakAfter = 0`.
   e. On the **first batch** for this target week, evaluate the source week:
      `clean`, `previousStreak`, `shieldRoll`. If clean and balance < 3, insert
      an EARNED event with `weekStartDate = sourceWeekStart`, set
      `shieldEarned = true`, `streakAfter = previousStreak + 1`. If clean and
      balance == 3, no event, streak + 1, note “bank full”.
   f. Upsert `WeeklyReviewEntity` with cumulative totals, `batches += 1`,
      `placementsJson` appended, `clean`, `shieldSpent`, `shieldEarned`,
      `streakAfter`, `notes`.
5. `invalidate()` and return the settlement.

**Idempotency defences (all three required):**
- `Committing`-style in-memory guard in `RecoveryViewModel`.
- Re-read + state check inside the transaction.
- Unique index `(projectId, targetWeekStartDate)` and unique shield events;
  catch `SQLiteConstraintException` and return the existing row.

### 5.6 Dismiss / later

```kotlin
suspend fun dismissRecovery(projectId: Long, today: LocalDate)
```

- Upsert a `DISMISSED` row for the target week with `updatedAt = now` and a note.
- `preview` treats a dismissal from today as “postponed until tomorrow” and Home
  suppresses the banner for the rest of the day.
- Tomorrow the row is still `DISMISSED`; `preview` allows reopening when
  `updatedAt` is on an earlier date. Settlement updates the row to `SETTLED`.
- Dismissal does not change streak/shields.

### 5.7 Clean-week recording

When the review screen opens and there is **no carry**, the ViewModel calls
`repo.settleCleanWeek(projectId, today)` (a thin wrapper over the same
transaction with zero placements). This:
- creates a `SETTLED` row for the target week,
- evaluates the source week,
- rolls a shield if clean,
- never touches plan blocks.

It is idempotent; opening the screen twice does nothing the second time.

### 5.8 Defaults for new and imported projects

- `generatePlan` creates the default availability profile when absent; the
  entity defaults turn recovery on (10%, weekend).
- AI import shells/candidates are unchanged. The first commit still overwrites
  the shell identity; the profile is independent.
- Restores from v2 leave recovery off for restored projects (explicit opt-in),
  with a warning.

---

## 6. UI / UX surfaces

### 6.1 Shared composable: `RecoveryWindowCard`

New file `ui/components/RecoveryWindowCard.kt`:

- Props: `policy`, `weeklyUsableMinutes`, `remainingContentMinutes`,
  `onPolicyChange`, `enabled`, `showImpact: Boolean`.
- Toggle + mode chips + reserve stepper/slider (5–25%).
- Live lines:
  - “Kept free: 3 h 00 m each week.”
  - “New content: 26 h 55 m (was 29 h 55 m).”
  - “At your remaining workload, the plan may take ~1 extra week.”
- Off-day selector appears only for `OFF_DAY`.
- Inline validation: >25%, too little capacity, off-day with 0 h.
- Shield explainer and a one-line “Recovery is part of the plan, not a failure.”
- Semantics: each chip has a text label; the reserve value is exposed as
  `stateDescription`; no color-only meaning.

Used in the wizard step and the Availability screen.

### 6.2 Wizard step 4

`WizardScreen.AvailabilityStep`:

- Insert `<RecoveryWindowCard>` after the weekly target / daily rows and before
  the capacity preview.
- Extend `WizardViewModel.saveAvailability(...)` with a `RecoveryPolicy`
  parameter and pass it to `repo.saveBasicAvailability(..., recovery = policy)`
  or set it on the advanced profile before `saveProfile`.
- Default state: on, `WEEKEND`, 10%.
- “Skip” on this step keeps the default in the profile if one exists; if the
  profile is never saved, generation applies defaults.
- Step count and labels stay 6; no new page, no new route.
- Accessibility: the card is one heading with labeled controls; the estimated
  impact is text, not a chart.

### 6.3 Availability screen

Add a `SectionCard(title = "Recovery window", subtitle = "A weekly gap for unfinished topics")`:

- Reuses `RecoveryWindowCard` with the saved policy.
- Shows this week's actual window days and minutes from
  `RecoveryWindows.forWeeks`.
- “Save” writes via `repo.saveRecoveryPolicy`; a snackbar confirms.
- If the policy changes, the next generated plan uses it. A note says existing
  recovery blocks are kept.

### 6.4 Home

Add to `HomeViewModel`:

```kotlin
data class RecoveryStatus(
    val pendingTopics: Int,
    val pendingMinutes: Int,
    val targetWeekStart: LocalDate,
    val windowLabel: String,        // "Sat–Sun · 3 h 00 m"
    val placedMinutesThisWeek: Int,
    val shieldBalance: Int,
    val streakWeeks: Int,
    val hasUnsettledWeek: Boolean,
    val policyEnabled: Boolean,
)
```

Computed on `Dispatchers.Default` from the snapshot via
`RecoveryEngine.preview` (or a lighter `quickStatus` that shares the carry logic;
do not duplicate rules).

`HomeScreen` changes:

1. A `RecoveryBanner` at the top of the list when `pendingMinutes > 0`:
   - Title: “Recovery needed” / “Week ends soon” depending on the day.
   - Body: “`N` topic(s) · `1 h 45 m` from earlier days is unfinished.”
   - Secondary: “This week's window: Sat–Sun · 3 h 00 m.”
   - Primary button: “Review recovery”.
   - Dismiss “Later” (calls `dismissRecovery`).
2. `WeekCard` gains one line under the achievement:
   - `Recovery window · Sat–Sun · 3 h 00 m` when nothing is placed.
   - `Recovery · 1 h 30 m planned · 2 topics` when blocks exist.
   - `No recovery window` with a “Set up” link when the project has it off.
3. A `ShieldPill` near the project header: `2 shields · 4-week streak`, or
   `No shields yet`. Tapping opens Weekly recovery.
4. Do **not** add recovery to the all-projects dashboard in v1.

### 6.5 Weekly recovery screen (`ui/screens/RecoveryScreen.kt`)

Route `"recovery"` under `ProjectGate`; `onBack`; `onOpenPlanner`.

Layout (LazyColumn, `PrepScreen(title = "Weekly recovery")`):

1. **Week summary** card:
   - Source week range and “Plan adherence `X%`”.
   - Planned / Done / Unfinished tiles.
   - If no blocks: “No plan blocks last week.”
2. **Pending now** card:
   - List of carry items: topic, kind, minutes, original date.
   - Checkbox per item (default included).
   - “Select all / none”.
   - Inactive-topic group collapsed under “No longer relevant”.
3. **Recovery window** card:
   - Target week range and mode.
   - Day rows: `Sat 20 Dec · 2 h 00 m free` / `Sun 21 Dec · 1 h 00 m free`.
   - Placement preview chips under each day.
   - “`1 h 45 m` of `2 h 10 m` fits. `25 m` does not fit.” when overflow.
4. **Shield** card:
   - Balance (max 3) and streak.
   - “Using a shield keeps your streak.”
   - If balance 0: “No shields left. You can still recover; the streak restarts.”
   - If a shield was already spent this target week: “Shield already used this
     week.”
5. **Actions** (sticky bottom or last card):
   - Primary: `Fit into recovery window` / `Recover without a shield`.
   - Secondary: `Skip these` (confirm dialog: “The topics stay in your syllabus
     and future plans. Only the missed blocks are closed.”).
   - Tertiary: `Later`.
   - When already settled this week: show “`X` already placed” and a top-up
     action if new carry exists; otherwise show a success state.
6. **Success state** after settlement:
   - “Recovered `1 h 30 m` into Sat/Sun.”
   - “Shield spent · streak protected” or “Streak reset”.
   - Buttons: “Open Planner”, “Done”.
   - “Undo for 24 hours” in R6 (stretch).

`RecoveryViewModel`:

- `snapshot`, `preview`, `busy`, `message`, `settlement`.
- `toggleItem(blockId)`, `selectAll/none`.
- `accept(allowWithoutShield = false)`, `skip()`, `later()`, `retry()`.
- In-memory `committing` guard, plus repository idempotency.
- Compute preview in `Dispatchers.Default`; keep the UI at 60 fps while the
  list is small.

### 6.6 Planner

- Overflow menu: add `Weekly recovery` (with a small badge/dot when pending > 0)
  above `Regenerate from today`; pass `onOpenRecovery` from the root.
- Week header subtitle: append `· Recovery 3 h 00 m` when enabled.
- `DayCard` block row: when `block.isRecovery`, show `Pill("Recovery")` in the
  tertiary color, plus the existing lock icon. Keep the label.
- Block editor: when editing a recovery block, show an info banner “This block
  came from a weekly recovery. Unlocking lets a future regeneration replace it.”
- The existing “Planning does not rewrite history” banner gains one sentence:
  “Locked recovery blocks are preserved by regeneration.”
- No new gesture; all actions remain visible buttons/menu items.

### 6.7 Study screen

- Same `Recovery` pill on recovery block cards.
- Logging behaviour is unchanged: starting a recovery block opens the normal
  quick-log sheet and marks the block DONE.
- After logging, Home's recovery line updates through the existing snapshot
  flow.

### 6.8 Settings

- In “Availability & planning”, either:
  - add a `SettingsLink("Recovery window", "Weekly gap for unfinished topics",
    onOpenAvailability)`, or
  - extend the “Edit availability” subtitle to mention the recovery window.
- Recommended: add the explicit row; it is cheap and discoverable.

### 6.9 Integrity screen

- No layout change; the existing list shows the new `Recovery` category
  messages from `Integrity.kt`.
- Add an explanatory line: recovery checks are read-only and never change blocks.

### 6.10 Copy deck (exact strings to reuse)

- “Recovery is part of the plan, not a failure.”
- “A small gap each week keeps a bad day from becoming a lost month.”
- “This week's recovery window: Sat–Sun · 3 h 00 m.”
- “Only 2 h 10 m fits. 25 m does not fit — adjust your plan or close the rest.”
- “Using a shield keeps your 4-week streak.”
- “No shields left. You can still recover; your clean-week streak restarts.”
- “Shields are occasional. Finishing a week as planned may earn one.”
- “Skip closes the missed blocks. The topics stay in your syllabus and future
  plans.”
- “Regeneration keeps locked recovery blocks.”

### 6.11 Accessibility and performance

- All controls have text labels; the Recovery pill is not color-only.
- Minimum touch target 48 dp; chips wrap on narrow screens.
- The review list uses `LazyColumn` with stable keys (`sourceBlockId`).
- Preview computation runs on `Dispatchers.Default`; generation already does.
- No new images/assets; reuse Material icons (`Shield`, `EventAvailable`,
  `Restore`, `Warning`).
- No new permission, no WorkManager change in the core path.

---

## 7. Non-goals and guardrails

**Non-goals for v1**

- Automatically spilling overflow into the next week's reserve.
- Per-item day/time editing inside the review (drag-and-drop).
- A full habit/XP/level system; shields are the only reward.
- Cloud sync, accounts, leaderboards, social sharing.
- Changing import schema, merge policy, onboarding step count or navigation
  architecture.
- Changing planning weights, ratios or the workload estimator.
- Combined-dashboard recovery controls.
- A separate notification channel or exact-time alarm.
- Automatic re-planning after settlement (the user opens Planner explicitly).

**Guardrails**

- Do not delete or rewrite study sessions, mocks or error history.
- Do not auto-consume a shield without an explicit accept action.
- Do not create recovery blocks silently from `generatePlan`.
- Do not reserve more than 25% of a week or more than 60% of a day.
- Do not mark a source block MOVED before the settlement transaction commits.
- Do not touch `preppilot.db` in tests.
- Keep `weeklyBufferPct` semantics unchanged.
- Preserve the existing uncommitted working tree.

---

## 8. Phased implementation plan

Each phase ends with a checkpoint: JVM tests, `lintDebug`, `assembleDebug`,
targeted instrumentation, device install (`install -r`) and a short note in the
status docs. Do not start the next phase with a red build.

### R0 — Contract lock and audit (0.5 day)

**Goal:** freeze the decisions that affect schema and math before writing code.

Tasks:
- Review this document with the user; resolve §12.
- Record the exact copy and default values.
- Create `docs/WEEKLY_RECOVERY_SPECIFICATION.md` (feature contract) when the
  build agent starts.
- Confirm the current DB/backup versions and the test commands on the device.

Exit criteria: decisions recorded; no code changes.

### R1 — Schema v7, DAOs, backup v3 (1 day)

**Files:** `data/db/Entities.kt`, `Daos.kt`, `PrepDatabase.kt`,
`data/backup/BackupManager.kt`, `data/db/BackupDao.kt`, `domain/Snapshot.kt`,
`data/repo/PrepRepository.kt` (load only), `app/schemas/.../7.json`.

Tasks:
- Add the fields/entities and the 6→7 migration exactly as §3.2.
- Register `MIGRATION_6_7` in `PrepDatabase.build`.
- Add the two tables to `ProjectSnapshot` and the single-pass load.
- Add DAO queries and backup readers/writers/clear methods.
- Bump `BackupManager.VERSION` to 3 and add tolerant mappers.
- Add fixture builders in `TestFixtures.kt` for reviews/shields.

Tests:
- `RecoveryMigrationTest`: build a v6 DB with a project/topic/block, run the
  migration, assert rows and new defaults (`recoveryEnabled = false`,
  `isRecovery = false`), and assert the schema validates.
- `WeeklyReviewDaoTest`: unique `(projectId, targetWeekStartDate)`, cascade on
  project delete, shield unique `(projectId, type, week)`.
- `RecoveryBackupTest`: v3 round-trip and v2 defaults + warning.

Exit criteria: full instrumentation suite green; production DB untouched.

### R2 — Pure domain: policy, windows, carry, placement, shields (2 days)

**Files:** `domain/RecoveryPolicy.kt`, `RecoveryWindows.kt`,
`RecoveryEngine.kt`, `ShieldEngine.kt`, `domain/Models.kt` (if a shared enum is
needed), tests.

Tasks:
- Implement §2.4–2.8 as pure Kotlin with no Android imports.
- Implement SplitMix64 and deterministic rolls.
- Add `RecoverySummary` and the `PlanResult` field.
- Keep all defaults source-compatible.

Tests (JVM):
- `RecoveryPolicyTest`: normalisation, bounds, disabled/none equivalence.
- `RecoveryWindowsTest`: 10% math, rounding, weekend/off-day/balanced, cap 60%,
  short week, partial first/last week, existing override releases unused reserve,
  no window day with capacity.
- `RecoveryCarryTest`: coverage thresholds, 25% rule, topic cap, inactive topic,
  locked excluded, multiple blocks same topic/date, determinism.
- `RecoveryPlacementTest`: whole fit, split, minimum chunk, overflow exactness,
  earliest-day-first, max 3 topics/day.
- `ShieldEngineTest`: balance, chance table, pity, cap, fixed seeds, clean-week
  rules, streak transitions.
- `PlanningEngineRecoveryTest`: content + reserve = usable, no content in the
  window, totals per week, existing recovery override, disabled policy matches
  the old output.

Exit criteria: JVM suite green; no UI changes.

### R3 — Repository and planning integration (1.5 days)

**Files:** `data/repo/PrepRepository.kt`, `domain/PlanningEngine.kt`,
`domain/Integrity.kt`, `domain/ProgressEngine.kt` (only if a helper is shared).

Tasks:
- Implement §5.2–5.8: policy save, preview, settlement transaction,
  dismiss, clean-week wrapper.
- Wire `generatePlan` to split locked recovery and pass the policy/override.
- Update `persistPlan` notes and the success message.
- Update Integrity checks per §4.7.
- Ensure shell-project and import paths are untouched.

Tests (instrumentation, isolated DB names):
- `RecoveryRepositoryTest`:
  - accept creates blocks and marks sources MOVED;
  - double accept returns one row, no duplicate blocks, one shield;
  - accept without a shield requires the flag and resets the streak;
  - top-up in the same target week does not spend twice;
  - skip marks sources SKIPPED and spends nothing;
  - regenerate preserves locked recovery and content + reserve = usable;
  - dismiss hides the banner for a day;
  - clean week records a settlement and rolls deterministically;
  - project delete cascades reviews and shields.
- `RecoveryPlanTest` (instrumentation): generate → accept → regenerate →
  recount.
- Re-run the existing commit/import/backup suites.

Exit criteria: instrumentation green; no changes to import/merge/DB v6 tests.

### R4 — Ask for the window: wizard + Availability (1 day)

**Files:** `ui/components/RecoveryWindowCard.kt`,
`ui/screens/WizardScreen.kt`, `WizardViewModel.kt`,
`ui/screens/AvailabilityScreen.kt`, `AvailabilityViewModel.kt`,
`ui/screens/SettingsScreen.kt`.

Tasks:
- Build the shared card with the live impact preview and validation.
- Insert it into wizard step 4 and Availability.
- Extend the save paths; keep the step count and navigation unchanged.
- Settings link/subtitle.
- Add a first-run “Recovery is on” line in the wizard review step summary.

Tests:
- JVM ViewModel test for validation/normalisation if the logic is not already in
  the domain.
- Device: complete the wizard, background/kill, reopen Availability, verify the
  policy persisted; screenshot.
- No regression to the P1.2 AI onboarding flow.

Exit criteria: the policy survives process death; the impact numbers match the
domain math; screenshots captured.

### R5 — Weekly recovery UI and surfaces (2 days)

**Files:** `ui/screens/RecoveryScreen.kt`, `RecoveryViewModel.kt`,
`ui/PrepPilotRoot.kt`, `ui/screens/HomeScreen.kt`, `HomeViewModel.kt`,
`PlannerScreen.kt`, `PlannerViewModel.kt`, `StudyScreen.kt`,
`ui/components/Common.kt` (only if a shared pill is added).

Tasks:
- Route + screen + ViewModel per §6.5.
- Home banner, week-card line, shield pill; `onOpenRecovery` wiring.
- Planner menu item, header line, recovery pill and editor note.
- Study pill.
- Loading/error/empty states; retry uses the existing snapshot retry path.
- Snackbar messages for accept/skip/later failures; never swallow errors.

Tests:
- `RecoveryViewModelTest`: preview load, selection, overflow, no-shield confirm,
  double-tap guard, settlement success/failure.
- Device UI: complete the flow, verify Planner blocks and Home counts.
- 20-cycle navigation smoke: Home → Planner → Recovery → back → Home.

Exit criteria: flow works end-to-end from a real carry fixture; no fatals; Home
and Planner agree with the settlement row.

### R6 — Gamification polish, integrity, notification text, undo (1 day)

Tasks:
- Shield earn moment in the review success state + Home pill.
- Streak display and “bank full” copy.
- Integrity messages and a read-only recovery section.
- `ReminderWorker`: append “N topic(s) pending recovery” when
  `countPastPending > 0`; no new channel/permission.
- Optional 24-hour **Undo recovery**:
  - deletes the batch's recovery blocks,
  - restores source blocks to PENDING,
  - removes the SPENT event,
  - decrements the review row's cumulative totals or removes the row when it
    was the only batch,
  - refuses after 24 hours or after a restore.
- Accessibility pass (labels, touch targets, font scaling, TalkBack).
- Performance sanity: preview on Default; no main-thread DB reads.

Tests:
- `UndoRecoveryTest` (instrumentation): full reversal, no shield refund exploit,
  refuses after 24 h.
- Reminder worker unit/instrumentation smoke (existing pattern).

Exit criteria: no regression in reminders or notification counts.

**Undo deferral decision (19 December 2026):** the optional 24-hour Undo was
not implemented. `WeeklyReviewEntity` stores cumulative per-target-week
settlement data (planned/done minutes, `streakAfter`, shield result) and does
not retain per-batch source/recovery block IDs or a pre-settlement snapshot.
Safely reversing a settlement would require an immutable settlement-batch
journal plus migration/backup support to restore only untouched `MOVED` source
blocks, delete that batch's generated recovery blocks, reverse shield `EARNED`
and streak changes without double-award or backup-restore conflicts, and refuse
Undo after 24 hours. Adding that journal would require a Room schema change and
backup version bump; until then the shipped protections are the explicit
confirmation dialog, no auto-settlement on screen open, busy guard,
idempotency, pending-carry refusal and duplicate-shield prevention. No
`UndoRecoveryTest` is claimed.

### R7 — Verification, device evidence and docs (1.5 days)

Tasks:
- Full regression: JVM, instrumentation, lint, assemble.
- Device matrix per §9.
- Screenshots and logcat evidence.
- Update `docs/IMPLEMENTATION_STATUS.md` with a new section (status, evidence,
  gaps).
- Update `docs/AUTOMATED_STUDY_PLANNING_SPECIFICATION.md` with a short
  “Recovery reserve” subsection and link to the new spec.
- Add the new plan/spec to the docs index if one exists.
- Record any deferred item explicitly; do not claim the 32 ms performance bar.

Exit criteria: acceptance checklist in §10 fully satisfied or explicitly
deferred with evidence.

---

## 9. Verification plan

### 9.1 Build and static checks

```bash
cd /root/projects/PrepPilot
./gradlew testDebugUnitTest
./gradlew lintDebug
./gradlew assembleDebug
```

Record the counts from `app/build/test-results/testDebugUnitTest/`. Expect the
existing 238 JVM tests plus the new ones, 0 failures.

### 9.2 Instrumentation (offline-friendly)

`connectedDebugAndroidTest` cannot resolve offline on this device. Use:

```bash
/usr/local/bin/adb-auto
adb -s 127.0.0.1:5555 logcat -c
adb -s 127.0.0.1:5555 install -r app/build/outputs/apk/debug/app-debug.apk
adb -s 127.0.0.1:5555 install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s 127.0.0.1:5555 shell am instrument -w \
  com.preppilot.app.test/androidx.test.runner.AndroidJUnitRunner
```

Run the full suite, then targeted classes for fast iteration. Confirm no
production DB file was touched (`run-as com.preppilot.app ls -l databases`).

### 9.3 Device QA fixture (no DB surgery)

1. Export a full backup first (Settings → Backup & restore). Copy the file out
   of `Download/PrepPilot/Backup`.
2. Create a throwaway project **“Recovery QA”** through the wizard:
   - dates: today − 14 days to today + 42 days;
   - 2 subjects, 8 topics, 3–8 h each;
   - availability 20 h/week, weekend free;
   - recovery window ON, weekend, 10%.
3. Generate the plan.
4. Open Planner → previous week → add 2–3 manual blocks with past dates and
   the topics (the date picker allows past dates). Leave them PENDING.
5. Home should show the recovery banner; open it.

This avoids pulling/pushing the database and keeps the demo project intact.

### 9.4 Device matrix

| Scenario | Steps | Expected |
| --- | --- | --- |
| No carry | Open Weekly recovery | Clean-week card, settlement recorded once, shield roll shown |
| Small carry fits | 60–90 min past pending, open review, accept | All placed in the window; sources MOVED; shield spent; streak protected |
| Carry overflows | Past pending > window | Exact placed/overflow; no partial block lost; skip rest works |
| No shield | Spend to 0, accept again | Confirmation; accept resets streak; recovery still created |
| Shield bank full | 3 shields, clean week | No roll; streak +1; “bank full” copy |
| Later | Dismiss | Banner hides for the day, returns next day |
| Skip | Skip all | Sources SKIPPED, no shield spent, streak 0, topics remain |
| Regenerate | Accept then regenerate | Recovery blocks survive; content+reserve totals reconcile |
| Disabled window | Turn off, generate | No reserve, no banner; review offers setup |
| Off-day passed | OFF_DAY Wednesday, review Thursday | Target next week; correct dates |
| Project end | End date before target window | No-window message; no crash |
| Backup | Export v3, restore isolated DB | Reviews/shields/policy/blocks round-trip |
| v2 restore | Restore an old backup | Warning, defaults off, no crash |
| Upgrade | Install over an existing v6 DB | Migration succeeds; existing plans intact; recovery off until enabled |
| Navigation | 20× Home → Planner → Recovery → Home | No `setGraph` hits, no PrepPilot fatals |
| Accessibility | TalkBack on the review screen | All controls labeled; order logical |

### 9.5 Screenshots (`.opencode/screenshots/`)

- `recovery-wizard-card.png`
- `recovery-availability-card.png`
- `recovery-home-banner.png`
- `recovery-home-week.png`
- `recovery-review-fit.png`
- `recovery-review-overflow.png`
- `recovery-review-no-shield.png`
- `recovery-planner-blocks.png`
- `recovery-study-block.png`
- `recovery-success.png`

### 9.6 Commands and cleanup

```bash
adb -s 127.0.0.1:5555 shell uiautomator dump /sdcard/window_dump.xml
adb -s 127.0.0.1:5555 pull /sdcard/window_dump.xml /tmp/opencode/ui.xml
adb -s 127.0.0.1:5555 exec-out screencap -p > .opencode/screenshots/<name>.png
adb -s 127.0.0.1:5555 logcat -d -s AndroidRuntime:E
adb -s 127.0.0.1:5555 shell am start \
  -n io.github.eslamasabry.opencode_mobile/.MainActivity
```

Return focus to OpenCode Mobile after every interactive run. Stop any server or
fixture process started for testing.

### 9.7 Regression checklist

- AI import wizard still opens and commits; repeat import still previews and
  reports “already up to date”.
- Timestamped backup filenames still work.
- `ImportMigrationTest` keeps using its isolated DB; production `preppilot.db`
  is not deleted by the suite.
- Existing 238 JVM tests and 24 instrumentation tests remain green.
- No new permission in `AndroidManifest.xml`.
- APK size delta is modest (no new libraries).
- `lintDebug` has no new errors (warnings triaged).
- The demo project still opens; the user's data is untouched.

---

## 10. Acceptance criteria

A phase is only “done” when its criteria and the relevant items below are
verified with evidence (test output, screenshot, logcat, or a checked command).

- [ ] New projects are asked for a recovery window during setup; the choice is
      saved and editable later.
- [ ] Existing projects are not silently changed; recovery is off until enabled,
      with a visible path to enable it.
- [ ] A generated plan leaves the chosen reserve free on the chosen days;
      `content + reserve = usable` for every week (within rounding).
- [ ] New content is never scheduled inside the recovery window.
- [ ] Home shows the window, pending recovery and shield/streak without opening
      another screen.
- [ ] The review lists every carry-over item with minutes and source date; no
      item is silently omitted.
- [ ] Accepting creates recovery blocks in the window, marks sources `MOVED`,
      and is idempotent under double taps.
- [ ] Overflow is exact and actionable; `placed + overflow = selected`.
- [ ] Recovery blocks are visibly marked and preserved by regeneration.
- [ ] One shield is spent per target week at most; balance never goes negative.
- [ ] Recovery without a shield is possible after explicit confirmation and
      resets the streak.
- [ ] A clean week rolls once, deterministically, with diminishing odds and a
      cap of 3.
- [ ] Skip closes blocks without deleting topics or future work.
- [ ] The window can be changed or disabled; the next plan reflects it.
- [ ] Backup v3 round-trips policy, reviews, shields and recovery blocks; v2
      restores without a crash and with a warning.
- [ ] Integrity checks reconcile content and recovery separately and report
      tampering without modifying data.
- [ ] The existing import, commit, backup and navigation flows still pass.
- [ ] Device run: no `FATAL EXCEPTION` for `com.preppilot.app`; focus returned.
- [ ] Docs updated: new spec + plan + status evidence + gaps.

---

## 11. Risks and mitigations

| Risk | Likelihood | Impact | Mitigation |
| --- | --- | --- | --- |
| Reserve feels like lost study time | Medium | Users disable it | Live impact preview, 10% default, editable, clear “protect the plan” framing |
| Double reservation with `weeklyBufferPct` | Medium | Content starves | Cap 25%; show combined slack; test `content + reserve = usable` |
| Silent change on upgrade | Medium | Distrust | Migration default OFF; explicit enable path |
| Locked recovery blocks confuse regeneration | Medium | User cannot replan | Pill + lock icon + editor note + unlock action |
| Shield farming / reroll | Low | Gamification loses meaning | Deterministic seed, unique event per week, cap 3, one roll per week |
| Shield scarcity feels punitive | Medium | Users abandon | Recovery still allowed without a shield; no blocking; scarcity is mild |
| Carry overcounts logged time | Medium | Ghost backlog | Coverage rule + 25%/15-min threshold + topic cap + tests |
| Overflow leaves work unplaced | Medium | Backlog persists | Exact numbers + skip/Planner actions + next week's review |
| Week-boundary/time-zone bugs | Medium | Wrong target week | Pure date functions, `weekStartDay` tests, no instants for dates |
| Backup incompatibility | Low | Restore failure | v3 + tolerant mappers + both-direction tests |
| Data loss in tests | Low | Critical | Isolated DB names, no production file, backups before device seeding |
| Main-thread jank | Low | Regression | Preview/generation on `Default`, small lists, lazy rows |
| Scope creep into a full habit system | Medium | Delay | Hard non-goals in §7; shields only |
| Existing dirty tree conflicts | Medium | Lost work | Never reset/revert; touch only the listed files; review diffs per phase |

---

## 12. Decisions (confirmed)

**Confirmed by the user on 14 December 2026: use the recommended defaults
below. No open product decisions remain for v1.**

| Decision | Recommendation |
| --- | --- |
| New projects | Recovery ON, `WEEKEND`, 10% |
| Existing projects on upgrade | OFF; opt in from Availability or the review screen |
| Window mode | Last two days of the configured week |
| Reserve range/default | 0–25%, default 10%, step 1 |
| Shield cost | One per target week, not per batch |
| Shield cap | 3 outstanding |
| Clean threshold | No carry from the source week and ≥ 90% of planned minutes done |
| Shield odds | 35% / 18% / 8% / 0 by balance; 60% pity at streak ≥ 4 and balance 0 |
| No-shield recovery | Allowed after confirmation; streak resets |
| Skip semantics | Mark blocks `SKIPPED`; keep topics and future work |
| Overflow | Report only; no automatic spill in v1 |
| Notification | Text-only addition to the existing daily reminder |

**Confirmation record**

- New projects: recovery **ON**, `WEEKEND`, **10%**.
- Existing projects: recovery **OFF** until explicitly enabled.
- One shield per target week; cap **3**; odds **35% / 18% / 8% / 0** with the
  **60%** pity roll at streak ≥ 4 and balance 0.
- No-shield recovery allowed after confirmation; streak resets.
- Skip marks blocks `SKIPPED`; topics and future work remain.
- Overflow is reported only in v1.
- Pending recovery is added to the existing daily reminder text.

If any of these need to change during R0, record the change here before writing
code.

---

## 13. Documentation updates (when implementing)

- `docs/WEEKLY_RECOVERY_SPECIFICATION.md` (new): definitions, math, modes,
  carry rules, placement, shields, edge cases, copy.
- `docs/IMPLEMENTATION_PLAN_WEEKLY_RECOVERY.md`: this plan, moved into the repo.
- `docs/AUTOMATED_STUDY_PLANNING_SPECIFICATION.md`: add a “Recovery reserve”
  section, state that weights/ratios are unchanged, and link the new spec.
- `docs/IMPLEMENTATION_STATUS.md`: new section with phase status, test counts,
  device evidence, screenshots and explicit gaps.
- `docs/MASTER_SPECIFICATION.md`: one paragraph in the planning/progress
  sections describing the recovery window and shields as local-only.
- `docs/IMPLEMENTATION_PLAN_DYNAMIC_AI_IMPORT.md`: no changes; add a one-line
  cross-reference only if the docs index needs it.
