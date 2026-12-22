# PrepPilot — Implementation Plan: Seven Reported Bugs and AI-Import UX Hardening

**Status:** Planning and audit only. **No production code is changed by this document.**
**Audit date:** 6 December 2026
**Audience:** the coding agent that will implement the fixes, phase by phase.

**Relationship to the existing plan of record**

This document does **not** replace `docs/IMPLEMENTATION_PLAN_DYNAMIC_AI_IMPORT.md`.
That file remains the feature plan of record (schema v2, wizard, matcher, merge
policy, DB v6, backup v2). This document is a **defect and UX addendum**: it
audits seven user-reported problems against the *current* dirty working tree and
prescribes targeted fixes. Where a task here touches something the dynamic
import plan already governs, this document wins for the specific defect and the
implementer must keep the dynamic-import acceptance criteria intact.

Read first:

- `docs/IMPLEMENTATION_PLAN_DYNAMIC_AI_IMPORT.md` (feature contract)
- `docs/AI_SYLLABUS_IMPORT_SPECIFICATION.md` (schema v2 contract)
- `docs/AUTOMATED_STUDY_PLANNING_SPECIFICATION.md` (planning contract)
- `docs/MASTER_SPECIFICATION.md` and `docs/WORKBOOK_RECONCILIATION.md`
  (methodology and data-integrity constraints)

**Legend**

- **[CONFIRMED]** — verified directly in the current source or by a command.
- **[STRONG]** — code path is clear and almost certainly produces the symptom,
  but the exact user-visible failure was not reproduced on device.
- **[UNVERIFIED]** — plausible from code, needs reproduction before claiming a
  root cause.
- **[ASSUMPTION]** — recommended product/engineering decision, not yet in code.
- **[OPEN]** — needs a product decision.

---

## 1. Executive summary

| ID | Reported symptom | Verdict | Primary evidence |
| --- | --- | --- | --- |
| A | Backup filename has only the date, so backups overwrite/are ambiguous | **[CONFIRMED]** | `BackupScreen.kt:169,193,202`; `Dates` only exposes ISO date |
| B | UI jank while scrolling, especially after a large AI import | **[CONFIRMED] + [STRONG]** | `generatePlan` CPU on Main; `ProgressEngine.overview` on Main; `SyllabusScreen` O(n²) + non-lazy topic rows |
| C | AI syllabus import is not reachable from the welcome/onboarding page | **[CONFIRMED]** | `WelcomeScreen.kt:48-122` has only manual setup + restore |
| D | AI output is not reliably JSON-only / not easy to copy; prompt vs response is unclear | **[CONFIRMED] (prompt contract) + [PARTIAL] (robustness)** | `SyllabusPromptTemplates.kt:127,179`; parser accepts fences but not comments/trailing commas |
| E | Syllabus page sometimes cannot be opened from the bottom nav after an AI JSON import | **[STRONG] — multiple candidate mechanisms** | `PrepPilotRoot.kt:175-180` removes `NavHost` when project is null; `PrepRepository.kt:221-222` snapshot flow has no `catch`/retry; `SyllabusScreen.kt:181-182` shows `LoadingState()` forever |
| F | Commit Import sometimes does nothing on a repeat import | **[CONFIRMED] root cause** | `PrepRepository.kt:1261` / `1266` call `insertSource` for an **existing** id; `SyllabusSourceDao` has no `@Update`; `SyllabusImportViewModel.commit()` has no re-entry guard |
| G | Intermittent navigation failure after an AI plan import | **[STRONG]** | `PrepPilotRoot.kt:125-134` reads `nav.graph` before `NavHost` may exist; graph is rebuilt when `projectId` changes |

**Recommended priority**

1. **P0 — data integrity and core workflow:** F (source upsert crash, commit
   re-entry, disabled-reason UX), then E/G (navigation + snapshot resilience).
2. **P1 — import UX and backup safety:** D (prompt/response contract, JSON
   repair), C (AI import on welcome), A (timestamped filenames).
3. **P2 — performance:** B (dispatcher offload, O(n²) removal, lazy rows,
   snapshot indexing), with profiling before/after.

F is P0 because it can silently block a legitimate repeat import and leaves the
user on a review screen with no explanation. E/G are P0 because they can make
the app appear frozen after the core import workflow. A is low risk but belongs
with P1 because it affects user data hygiene, not app state.

---

## 2. Current state (audit basis)

### 2.1 Repository and build

- Git HEAD: `a5a9803` — "Implement PrepPilot 1.0.0 with AI-assisted syllabus
  import and automated planning".
- Working tree: **large uncommitted set** implementing the dynamic AI import
  (wizard, schema v2, DB v6, backup v2). It must be preserved; do not reset or
  revert it.
- `docs/IMPLEMENTATION_PLAN_DYNAMIC_AI_IMPORT.md` is untracked.
- Room: **version 6**, schema files 4/5/6 present.
- `BackupManager.VERSION = 2` (`BackupManager.kt:57`).
- Compose BOM `2024.12.01`, Navigation Compose `2.8.5`, Kotlin `2.0.21`.
- Unit tests: 221+ JVM tests currently recorded as passing in the dynamic-import
  plan; instrumentation tests exist under `app/src/androidTest`.
- `Robolectric` is not used for DB tests here (the dynamic-import plan records a
  `conscrypt` JNI failure on aarch64), so DB/commit behaviour is verified with
  **instrumentation** tests on the device.

### 2.2 Device state observed (read-only pull of `com.preppilot.app`)

- One project (`IBPS`, `onboardingStep = 7`).
- Import session 1: `INITIAL`, committed, 12 topics, 4 materials.
- Import session 2: `FULL_UPDATE`, **`DISCARDED` at `REVIEW`**, created today,
  28,559-character raw response, no commit.
- Import session 3: `MATERIALS_ONLY`, `DRAFT` at `FORM`.
- Session 2's document has 1 stage, 2 sections, 7 topics, 2 playlist resources
  with **zero playlist items**, plus warnings for inferred topics, missing
  playlist metadata, invalid difficulty/priority types and unknown source types.

This device snapshot is consistent with the user's report: a repeat
`FULL_UPDATE` was abandoned at review, and a later `MATERIALS_ONLY` draft was
never finished. It does **not** by itself prove why Commit did nothing, but it
confirms the repeat-import flow is where users get stuck.

### 2.3 Test and log state

- No current `com.preppilot.app` fatal crash in the Dec 6 runtime log.
- Old `dropbox` crashes from Dec 4 are `ImportWizardViewModelTest` teardown
  (`no current transaction`, `connection pool has been closed`) and are **test
  infrastructure**, not production crashes.
- Older `/data/anr/anr_2026-11-29-*` traces exist but are unreadable from this
  shell. Do not cite them as evidence.

---

## 3. Issue-by-issue audit

Each issue is treated independently. Do not assume a shared cause.

### 3.1 Issue A — backup filename has no time

**Reported:** the backup filename uses the date only, so two backups made on the
same day collide or are indistinguishable.

**Code facts [CONFIRMED]**

- `app/src/main/java/com/preppilot/app/ui/screens/BackupScreen.kt:169`:
  `jsonExport.launch("preppilot-backup-${Dates.format(Dates.today())}.json")`.
- `BackupScreen.kt:193`: sessions CSV uses
  `preppilot-sessions-${Dates.format(Dates.today())}.csv`.
- `BackupScreen.kt:202`: syllabus CSV uses
  `preppilot-syllabus-${Dates.format(Dates.today())}.csv`.
- `app/src/main/java/com/preppilot/app/domain/Models.kt:385-389`:
  `object Dates` exposes only `ISO_LOCAL_DATE` (`yyyy-MM-dd`); there is no
  time-of-day formatter.
- No automatic/background backup path was found. `PrepPilotApp.onCreate`
  schedules reminders only (`PrepPilotApp.kt:28-43`). So the fix is limited to
  the three SAF `CreateDocument` launch names, plus a reusable helper for any
  future auto-backup.

**Root cause:** the UI formats the filename with a date-only helper.

**Fix direction**

- Add `Dates.fileStamp(clock/zone = system default)` returning
  `yyyy-MM-dd_HH-mm-ss` (no colons; SAF-safe on all providers).
- Use it for JSON backup, sessions CSV and syllabus CSV. Keep a short, readable
  prefix. Example:
  `preppilot-backup-2026-12-06_14-32-09.json`.
- Do not change `BackupManager` payload, version, schema or restore behaviour.

**Acceptance criteria**

- Three exports started in the same minute produce three distinct suggested
  names with hour/minute/seconds.
- Names remain valid on the Android document picker (no `:` or `/`).
- Existing backups still restore unchanged.

**Tests:** `DatesTest` for format and stability; no DB change.

---

### 3.2 Issue B — UI jank while scrolling

**Reported:** scrolling feels janky, likely worse after a large AI import.

This is a **composite** problem, not one bug. The audit found four independent
cost centres. Fix only what profiling confirms, in this order.

#### B1. Plan generation runs CPU-bound work on the caller dispatcher [CONFIRMED]

`PrepRepository.generatePlan` (`PrepRepository.kt:2110-2159`) does all of this
without `withContext`:

- `loadSnapshot(projectId)` (Room transaction)
- `CapacityEngine.capacitiesForWindow(...)`
- `PlanningEngine.usableCapacity(...)`
- `PlanningEngine.buildPlan(...)`
- `persistPlan(snapshot, result, start)` (writes)
- `invalidate()`

Callers launch it from `viewModelScope` (Main):

- `WizardViewModel.generatePlan` — `WizardViewModel.kt:360`
- `HomeViewModel.generatePlan` / `generatePlanWith` — `HomeViewModel.kt:59,76`
- `PlannerViewModel.generatePlan` — `PlannerViewModel.kt:55`
- `commitImport` itself calls plan regeneration after the import transaction.

With a large imported syllabus this blocks the main thread and freezes
scrolling, taps and animations.

**Fix:** make `generatePlan` dispatcher-safe at the repository boundary, e.g.
wrap the whole body in `withContext(Dispatchers.Default)`. Room suspend calls
already dispatch to Room's executor, so this is safe. Keep `persistPlan` and
`invalidate()` inside the same function; do not move them to callers.

#### B2. `ProgressEngine.overview` runs on Main in Home [CONFIRMED]

`HomeViewModel.kt:39-47`:

```kotlin
val overview = combine(repo.snapshot(projectId), _today) { snap, day ->
    snap?.let { ProgressEngine.overview(it, day) }
}
val allOverviews = combine(repo.allSnapshots(), _today) { snaps, day ->
    snaps.map { ProgressEngine.overview(it, day) }
}
```

`ProgressEngine.overview` (`ProgressEngine.kt:209+`) performs multiple full-list
filters and builds per-subject progress. This runs in the ViewModel's Main
context.

**Fix:** add `.flowOn(Dispatchers.Default)` to the upstream of each `stateIn`
(or `map { withContext(Default) { ... } }`).

#### B3. Syllabus filtering is O(n²) and runs in composition [CONFIRMED]

- `SyllabusScreen.kt:128-131`: `overview = remember(snapshot) { ... }` is
  memoized, but `filterSubjects(...)` is called directly in the `LazyColumn`
  content at `SyllabusScreen.kt:238`, so it reruns on every recomposition
  (every keystroke in the search field).
- `filterSubjects` (`SyllabusScreen.kt:363-380`) calls
  `snapshot.topic(topic.topicId)` twice per topic. `ProjectSnapshot.topic`
  (`Snapshot.kt:73`) is a linear `firstOrNull` scan. For `n` topics that is
  O(n²) on each keystroke.
- `SubjectCard` (`SyllabusScreen.kt:398+`) renders **every** topic in a plain
  `Column` inside one `LazyColumn` item (`SyllabusScreen.kt:449-451`), so all
  topic rows of every visible subject compose and measure at once.

**Fix (targeted, not a blind rewrite):**

1. Build a `Map<Long, TopicEntity>` once per snapshot (or add lazy indexes to
   `ProjectSnapshot`) and make `filterSubjects` use it.
2. `remember(snapshot, overview, search, filter)` the filtered subject list.
3. Flatten subject headers and topic rows into the existing `LazyColumn` with
   stable keys (subject header item + one item per topic), or use a bounded lazy
   subsection. Preserve the current card visuals and screenshot-compare.
4. Keep the search field's state local; do not rebuild the overview on each
   keystroke.

#### B4. Per-topic scans inside `ProgressEngine` and per-item filtering [STRONG]

- `ProgressEngine.masteryFor` / `topicProgress` repeatedly filter full snapshot
  lists. Cost grows with imported topics, sessions and mastery rows.
- `PlannerScreen` filters day blocks per item; check whether this is material
  after B1–B3 are fixed.

**Fix:** introduce a private snapshot index (maps for topics, subjects,
activity types, resources, mastery rows) and pass it through `overview` /
`subjectProgresses`. Keep `ProgressEngine` pure and unit-tested. Do not change
its outputs.

#### B5. Loading-state flashes [STRONG]

`SyllabusViewModel.snapshot` starts at `null` (`SyllabusViewModels.kt:37-38`),
and `HomeViewModel.overview` starts at `null`. On first composition the screen
shows `LoadingState()`; after invalidation it can flash back. This is not the
main jank, but it makes the app feel slower. Prefer a `LoadState` with
`isLoading` separated from `data`, or keep the last value while reloading.

**Acceptance criteria (B)**

- Scrolling a 12-topic project stays at 60 fps (or the device's refresh rate) in
  `dumpsys gfxinfo` / a Macrobenchmark trace; no frame over 32 ms during a
  deliberate 5-second scroll.
- Filtering a synthetic 500-topic / 2,000-resource project responds to each
  keystroke in under 50 ms on the test device, with no dropped frames.
- `generatePlan` never blocks the main thread; a StrictMode
  `detectDiskReads`/`detectCustomSlowCalls` run shows no plan work on Main.
- Visual parity screenshots for Syllabus, Home and Planner.

**Do not** convert every `Column` to `LazyColumn`, add a global cache, or change
planning outputs. Only the four cost centres above.

---

### 3.3 Issue C — AI import is not offered on the welcome/onboarding page

**Reported:** the welcome page only offers manual setup; AI syllabus import is
hidden inside the app, forcing users to create a project and enter exam data
before they can import.

**Code facts [CONFIRMED]**

- `WelcomeScreen.kt:48-122` has exactly two actions: `Start guided setup` and
  `Restore from a backup`.
- `PrepPilotRoot.kt:93-99`: when `projects.isEmpty()`, only `WelcomeScreen` is
  shown. `MainScaffold` is shown only when projects exist.
- `MainScaffold` hosts the `NavHost` (`PrepPilotRoot.kt:149-180`); the import
  route is registered there (`PrepPilotRoot.kt:218-244`).
- The import wizard is reachable only from Syllabus menu or Home add-materials.
- `AppViewModel.createProject` already accepts an `onCreated(Long)` callback
  (`AppViewModel.kt:59-64`), and `PrepRepository.createProject`
  (`PrepRepository.kt:298-329`) creates the project plus a default availability
  profile and selects it.
- `commitImport` fills project identity **blanks only**
  (`PrepRepository.kt:1466-1478`), and project name/exam name are required
  non-blank at creation (`PrepRepository.kt:299-301`).

**Root cause:** onboarding is project-first, and the import route requires a
project. There is no path that creates a shell project and opens the import
wizard from Welcome.

**Fix direction [ASSUMPTION]**

Add a third Welcome action: **“Import my syllabus with AI”**.

Recommended flow (avoids entering exam data twice):

1. User taps the new action.
2. Show a tiny sheet asking only for **exam name** (optional; default
   “My exam”) and **exam date** (optional; default today + 12 weeks). This is
   the *only* pre-import input.
3. Create a shell project immediately:
   - New `PrepRepository.createProjectForImport(...)` or an `onboardingStep = 0`
     marker on the existing `createProject`.
   - Use the sheet values; do not ask the user to repeat them in the import
     form.
4. Open the import wizard at `INITIAL` with that `projectId`. The form is
   prefilled from the project / sheet; the user can edit identity there.
5. On commit, because this is an AI-onboarding shell, allow
   `updateProjectIdentity(overwrite = true)` for name, exam name, authority,
   target post, notification URL and dates from `document.exam`, then mark the
   project complete (`onboardingStep = 7`) and the setup done.
6. On cancel/back before commit:
   - If the shell has no user content, delete it and return to Welcome.
   - If it has content, keep it and offer “Continue manual setup” at step 1.
7. After the commit summary, “Done” lands on Home; “Review plan” opens Planner.

Keep **“Start guided setup”** and **“Restore from a backup”** unchanged. The
manual path must remain fully functional and must not require AI.

**Why not “open the wizard before creating a project”:** import sessions are
persisted with a `projectId` foreign key (`ImportSessionEntity`), and the
wizard's resume/draft logic depends on it. Creating the shell first is simpler
and keeps one source of truth.

**Acceptance criteria (C)**

- A fresh install shows the AI import action on Welcome with equal or greater
  prominence than manual setup.
- Choosing it, pasting a valid response and committing lands on Home with the
  imported syllabus and a generated plan.
- The user never types the same exam identity in two different screens.
- Backing out before commit leaves no orphan project (or explicitly offers to
  keep it for manual setup).
- The manual guided setup still works exactly as before.
- No new Room migration is required (use `onboardingStep` and existing columns,
  or add a boolean with a migration only if unavoidable).

**Open questions**

- Should the AI path be the *primary* CTA? Recommended: yes, with manual as the
  secondary outline button.
- What is the default end date when the user does not provide one? Recommended:
  today + 12 weeks, editable in the import form.

---

### 3.4 Issue D — prompt/response is not reliably JSON-only and the two steps are easy to confuse

**Reported:** the prompt must reliably produce JSON-only output in a clearly
copyable block or structured text; users must understand “copy the prompt” vs
“paste the response”; malformed replies (fences, comments, invalid syntax) must
be handled.

**Code facts [CONFIRMED]**

- `SyllabusPromptTemplates.kt:127`:
  `Return only the JSON object. Do not wrap it in Markdown fences and do not add commentary.`
- `SyllabusPromptTemplates.kt:179`: the materials prompt repeats the same
  “no fences” instruction.
- `SyllabusImportParser.kt:900-954` already extracts fenced blocks and balanced
  `{...}` objects from prose (`extractJsonCandidates` + `balancedObjects`).
- The parser is `org.json` based (`SyllabusImportParser.kt:4-6`), so it rejects
  `//` comments, `/* */` comments and trailing commas.
- Prompt UI has a read-only prompt box, an “Edit prompt” toggle and a
  “Copy prompt” button (`ImportPromptStep.kt:80-110`).
- Paste UI has a separate “AI response” field, a “Paste from clipboard” button,
  and a “Parse response” button (`ImportPasteStep.kt:88-105`).
- The review screen already offers “Copy corrected JSON”
  (`ImportReviewStep.kt`, `ContentCopy` import). This is a *different* copy
  action from copying the prompt or the response.

**Root cause:** the prompt asks for raw JSON, which many assistants still wrap
in prose or fences; and the UI does not strongly signal the prompt→paste
handoff. The parser is tolerant of fences/prose but not of comments/trailing
commas, and it cannot tell “the user pasted the prompt” from “the user pasted a
broken response”.

**Fix direction**

1. **Prompt contract:** change the template to request exactly one fenced
   block:
   - “Return exactly one JSON object inside a single fenced code block tagged
     `json`. Put nothing before or after the block. Do not include comments.”
   - Keep the schema and skeleton.
   - This is still parseable by the existing extractor and gives the user a
     clear block to copy.
2. **Two clearly separated steps in the UI:**
   - Step 2 is labelled “Copy the prompt”; the prompt is a selectable monospace
     block with a prominent `Copy prompt` button and a hint “Do not paste the
     prompt back into PrepPilot”.
   - Step 3 is labelled “Paste the AI reply”; the field label is “AI reply
     (JSON)”, with a short example of a fenced block.
   - Use distinct icons (`ContentCopy` vs `ContentPaste`) and a small numbered
     handoff (“1 Copy → 2 Run in your assistant → 3 Paste the reply”).
3. **Guard against the wrong paste:** in `ImportPasteStep` / ViewModel, detect:
   - text starting with the prompt header (`PREPPILOT … PROMPT`) → message
     “That is the prompt, not the response. Run it in your AI assistant first.”
   - no `{` found → “No JSON object found in the reply.”
   - unbalanced braces / truncated JSON → “The reply looks truncated. Copy the
     full answer and try again.”
4. **JSON repair layer (unit-testable, no schema change):**
   - strip BOM / zero-width characters;
   - remove `//` and `/* ... */` comments outside strings;
   - remove trailing commas before `}` / `]` outside strings;
   - normalise smart quotes only if unambiguous;
   - retry `JSONObject` on the repaired candidate and record a
     `repaired_json` warning (do not hide it).
   - Keep STRICT/LENIENT semantics: repair is syntax-level; LENIENT is
     semantic-level.
5. **Error taxonomy:** map `JSONException` positions into plain-language
   messages (“Unexpected `,` at line X”), and keep technical details behind the
   existing “Show technical details” toggle.

**Acceptance criteria (D)**

- The generated prompt visibly asks for one fenced `json` block and the
  copy button copies exactly that text.
- Pasting a fenced block, a block with prose before/after, a block with
  `//` comments, or a block with trailing commas all parse successfully; the
  review shows a warning when repair was needed.
- Pasting the prompt itself produces a specific, actionable error, not a generic
  parse failure.
- Truncated JSON produces a specific error.
- “Copy prompt”, “Paste reply” and “Copy corrected JSON” are visually and
  textually distinct.
- Parser unit tests cover all of the above; no regression in the 22+ existing
  parser tests.

---

### 3.5 Issue E — Syllabus tab sometimes cannot be opened after an AI import

**Reported:** after importing an AI JSON syllabus, tapping **Syllabus** in the
bottom bar sometimes does nothing or shows a spinner and never loads.

This is **[STRONG] but not yet reproduced**. Three independent mechanisms can
produce exactly this symptom. The implementer must reproduce before claiming a
single root cause.

#### E1. `NavHost` is removed when `projectId` is null [CONFIRMED structure]

`PrepPilotRoot.kt:149-180`:

```kotlin
val selected by appVm.selectedProject.collectAsStateWithLifecycle()
val projectId = selected?.id
...
if (projectId == null) {
    Box(Modifier.fillMaxSize().padding(padding)) { LoadingState() }
    return@Scaffold
}
NavHost(navController = nav, startDestination = "home", ...) { ... }
```

The bottom bar is outside that guard (`PrepPilotRoot.kt:154-172`), so it remains
tappable while the `NavHost` is absent. A tap during that window calls
`nav.navigate(tab.route)` but no destination can render until the `NavHost`
returns. `selectedProject` falls back to the first project
(`AppViewModel.kt:39-43`), so a permanent null would require the `projects`
list to be empty or a failed load — but a transient null during recreation is
possible.

#### E2. Snapshot flow can die permanently, leaving `LoadingState()` forever [STRONG]

`PrepRepository.kt:221-222`:

```kotlin
fun snapshot(projectId: Long): Flow<ProjectSnapshot?> =
    dataVersion.mapLatest { loadSnapshot(projectId) }.flowOn(Dispatchers.IO)
```

There is **no `catch` or `retry`**. If `loadSnapshot` throws once (for example a
DB lock/timeout while the heavy plan transaction is running, or a malformed row
after an import), the `mapLatest` upstream terminates. The `stateIn` in
`SyllabusViewModel` (`SyllabusViewModels.kt:37-38`) then keeps its last value
(`null`) forever, and `SyllabusScreen.kt:181-182` renders `LoadingState()`
forever. The bottom nav still works, but the tab appears not to open.

`allSnapshots()` has the same shape (`PrepRepository.kt:290-293`).

#### E3. Stale `projectId` captured by the navigation graph [STRONG]

The `NavHost` builder captures `projectId` (`PrepPilotRoot.kt:179-267`). It is
memoized by Navigation Compose on `(route, startDestination, builder)`, and the
builder is remembered on `appVm`, `projectId`, `nav` and the three callbacks.
When `projectId` changes, the graph is recreated and the back stack is reset to
`home`. That is a navigation reset, not a permanent failure, but it can look
like “the Syllabus tab did not open” if the user taps during the reset.

**Recommended fix (shared with G, but verified separately)**

1. Keep the `NavHost` composed whenever the app has any project. Render the
   loading/empty state **inside** `home` (or as an overlay), never by removing
   the `NavHost` from the tree.
2. Add error handling to `snapshot()` / `allSnapshots()`:
   - `.catch { emit(lastGood or null) }` plus a `retryWhen` with a short
     backoff, and expose a `LoadState` (Loading / Content / Error with retry).
   - Do **not** silently map errors to an empty syllabus; show a retry.
3. Distinguish “no project” from “could not load”: `SyllabusScreen` should show
   an error + Retry when a load failed, not an infinite spinner.
4. Remove `projectId` from the `NavHost` builder's captured state. Options:
   - provide the selected project via `CompositionLocal` (`LocalProjectId`) and
     let screens read it, or
   - have each project-scoped screen read `appVm.selectedProjectId` itself, or
   - keep `NavHost` under `key(projectId)` so a project switch deliberately
     rebuilds the graph once.
   The goal: a project selection change must not reset the back stack on every
   recomposition.
5. Add a “safe navigate” helper that no-ops or defers when
   `nav.currentDestination == null`, and use it for tab taps and post-import
   destination changes.

**Reproduction steps to record before fixing**

1. Fresh install → create project → import a large AI JSON (`INITIAL`) → tap
   **Done** → immediately tap **Syllabus**.
2. Repeat with `FULL_UPDATE` where an existing source's title changes (this
   currently hits the F crash; observe whether the tab is still reachable).
3. Repeat after a successful import with a 500-topic synthetic syllabus and a
   slow plan generation.
4. Switch projects while on Syllabus, then tap Syllabus again.
5. Kill/restart the app and tap Syllabus before the snapshot finishes.

Record which step reproduces E, and whether it is E1 (spinner with working other
tabs), E2 (spinner forever, retry absent) or E3 (route reset).

**Acceptance criteria (E)**

- Syllabus always opens or shows a retryable error within 2 seconds on the test
  device; it never stays on an unexplained spinner.
- Importing, then immediately tapping Syllabus works 20/20 times.
- No regression to the bottom-nav selected state or back behaviour.

---

### 3.6 Issue F — Commit Import does nothing on a repeat import

**Reported:** pressing **Commit import** sometimes does not respond, especially
when the same JSON is imported again.

This has a **confirmed data-layer root cause** plus **confirmed UX causes**.

#### F1. Source “update” performs a primary-key insert [CONFIRMED]

`PrepRepository.commitImport` builds a `SyllabusSourceEntity` with
`id = existing?.id ?: 0` and then:

- `PrepRepository.kt:1260` (new): `insertSource(entity)`;
- `PrepRepository.kt:1265-1266` (existing, changed):
  `db.syllabusSourceDao().insertSource(entity)`.

`SyllabusSourceDao` (`Daos.kt:599-610`) has only `@Insert`; there is no
`@Update`/`@Upsert`. Inserting a row whose `id` already exists raises
`SQLiteConstraintException` (ABORT). Because `commitImport` runs inside
`db.withTransaction`, the **entire commit rolls back**: no syllabus, no
materials, no import record, and the session stays open. The ViewModel catches
the exception and shows `error.message ?: "Could not import the syllabus."`
(`SyllabusImportViewModel.kt:717-723`), which can be a raw SQLite message or a
snackbar the user misses.

The existing instrumentation test
`secondIdenticalImportIsUnchangedAndPreservesProgress`
(`CommitImportTest.kt:212`) passes only because an **identical** source produces
`entity == existing`, taking the `unchanged` branch. Any real repeat import
where the AI rewords a source title, publisher, URL or reliability hits the crash
branch. This is the most likely explanation of “the same JSON imported again”
failing: AI responses are rarely byte-identical.

#### F2. `commit()` is not re-entrant [CONFIRMED]

`SyllabusImportViewModel.kt:677-724`:

- `commit()` reads the current state and immediately launches a coroutine.
- `_state.update { it.copy(committing = true) }` happens **inside** the
  coroutine.
- There is no `if (current.committing) return` guard.
- A double tap starts two commits. The first can succeed; the second fails on
  the now-completed session or produces a second import record.

#### F3. A disabled button has no visible reason [CONFIRMED]

`ImportWizardUiState.canCommit` (`SyllabusImportViewModel.kt:90-91`) is:

```kotlin
document != null && !committing && summary == null && blockingIssues.isEmpty()
```

The Commit button (`ImportReviewStep.kt:613-626`) is simply `enabled =
state.canCommit`. The footer explains blocking issues
(`ImportReviewStep.kt:590-600`), but the footer is at the **bottom of a long
lazy list**; if the user is at the top, the button can appear dead with no
explanation. After a successful commit, `summary != null` and the step moves to
`DONE`, so that case is less likely — but a stale/duplicated state can still
disable it.

#### F4. Repeat-import semantics are not previewed [STRONG]

The user cannot tell, before pressing Commit, whether a repeat import will
create duplicates, update records or archive anything. `archiveMissing` is only
active for `FULL_UPDATE`, but the review does not present a compact
“created / updated / unchanged / archived / skipped” preview. This is a UX gap,
not a data bug.

**Fix direction**

1. **Data layer (must be first):**
   - Add `@Update suspend fun updateSource(source: SyllabusSourceEntity)` (or
     `@Upsert`) to `SyllabusSourceDao`.
   - Use `updateSource` in the `else` branch of the source upsert.
   - Audit every other upsert in `commitImport` for the same
     “insert-with-existing-id” pattern. Only sources currently have it, but add
     a code comment and a test so it cannot regress.
2. **Commit re-entrancy:**
   - Add `if (current.committing) return` at the top of `commit()`.
   - Optionally add a repository-level `Mutex`/in-flight guard keyed by
     `projectId` so two wizard instances cannot commit the same project
     concurrently.
   - Keep the button disabled and labelled “Importing…” while committing.
3. **Always explain a disabled Commit:**
   - Replace the bare boolean with a small sealed/enum reason:
     `Ready`, `NoDocument`, `Parsing`, `BlockingIssues(count)`, `Committing`,
     `AlreadyCommitted`.
   - Render the reason in a sticky footer or a top banner, with a “Go to first
     issue” action.
   - Do not rely on the user scrolling to the bottom of the review.
4. **Repeat-import preview and idempotency:**
   - Before commit, show a compact preview from the matcher/conflict engine:
     new vs updated vs unchanged vs archived vs skipped, plus warnings.
   - If a repeat import would change nothing, say **“No changes — this syllabus
     is already up to date”** and offer “Add learning materials only” or
     “Close”.
   - Make the copy explicit: repeated imports are matched by stable imported
     keys and never duplicate records; archiving happens only on an explicit
     `FULL_UPDATE` with `archiveMissing`.
5. **Failure UX:** on a commit exception, stay on Review, keep the document and
   edits, and show a visible, actionable error banner (not only a transient
   snackbar). Include a “Copy error details” action.

**Acceptance criteria (F)**

- Committing a second `FULL_UPDATE` where a source title/URL/reliability changed
  succeeds, updates the source in place, and creates no duplicate.
- Three consecutive identical imports each succeed; counts are
  `created=0, updated=0, unchanged=N, skipped=0` after the first.
- Double-tapping Commit produces exactly one import record and one plan
  regeneration.
- When Commit is disabled, the reason is visible without scrolling and names the
  blocking issue count.
- A repeat import that changes nothing tells the user so before they press
  Commit.
- Existing sessions, mastery, resource progress and plans survive every repeat
  import.

**Tests**

- Instrumentation: `CommitImportTest.secondImportWithChangedSourceUpdatesInsteadOfCrashing`,
  `thirdIdenticalImportKeepsCountsStable`,
  `concurrentCommitCreatesOneImportRecord`.
- AndroidTest: `ImportWizardViewModelTest` double-commit and disabled reason.
- JVM: a fake/matcher test that the source upsert path chooses update vs insert
  correctly (extract a pure decision helper if needed).

---

### 3.7 Issue G — intermittent navigation failure after an AI plan import

**Reported:** after an AI plan import (syllabus import → generated plan), a
navigation action sometimes fails. Keep this investigation separate from E.

**Code facts [CONFIRMED]**

- `PrepPilotRoot.kt:125-134`, `onFinished` for the manual wizard:

  ```kotlin
  showWizard = false
  wizardVm.projectId.value?.let { id -> appVm.selectProject(id) }
  nav.navigate("home") {
      popUpTo(nav.graph.findStartDestination().id) { inclusive = false }
      launchSingleTop = true
  }
  ```

  If the wizard created the **first** project, `projects` was empty and
  `MainScaffold` / `NavHost` were never composed. `NavController.graph` is not
  set yet, so `nav.graph` throws
  `IllegalStateException: You must call setGraph() before calling getGraph()`.
  This is a concrete intermittent failure that depends on whether the user
  started from Welcome or from an existing project.
- The bottom-nav handler also reads `nav.graph.findStartDestination()`
  (`PrepPilotRoot.kt:161-163`) while the `NavHost` can be absent (E1).
- Navigation Compose 2.8.5 memoizes the graph on
  `(route, startDestination, builder)`. The builder captures `projectId`, so a
  project change recreates the graph and `NavController.setGraph` clears the
  back stack (`NavController.setGraph` clears when `_graph != graph`).
- After `commitImport`, plan regeneration runs on the caller dispatcher (B1),
  which can delay composition and make a queued navigation appear to fail.

**Root cause (ranked)**

1. **G1 [CONFIRMED]:** `nav.graph` is accessed before the graph is set on the
   first-project wizard path.
2. **G2 [STRONG]:** navigation is issued while the `NavHost` is not composed
   (`projectId == null` guard), so the destination is lost or reset.
3. **G3 [STRONG]:** graph recreation on `projectId` change resets the back stack
   to `home`, which can swallow the intended destination.
4. **G4 [UNVERIFIED]:** main-thread plan generation delays the commit summary
   and the subsequent navigation enough that a user tap lands in the wrong
   state.

**Fix direction**

1. Replace direct `nav.navigate` in `onFinished` with a state-based
   `pendingDestination` consumed by a `LaunchedEffect` that runs only after the
   root has a project and the `NavHost` is in the tree.
2. Never call `nav.graph` without a guard; add a `safeNavigate` helper:
   ```kotlin
   fun NavHostController.navigateSafely(route: String, builder: NavOptionsBuilder.() -> Unit = {}) {
       if (currentDestination == null) return   // or store as pending
       navigate(route, builder)
   }
   ```
   For post-wizard navigation, store the pending route instead of dropping it.
3. Decouple the graph from `projectId` (see E3).
4. Move plan generation off the main thread (B1) so the summary and navigation
   are not delayed.
5. Keep the `NavHost` composed during project transitions (E1).

**Reproduction steps**

1. Fresh install → **Start guided setup** → complete all steps → Finish. Before
   the fix, expect a `setGraph` exception / no Home destination.
2. Existing project → AI import → commit with plan regeneration → immediately
   tap Home or Back.
3. Create a second project while on Syllabus → Finish → observe the destination.
4. Rotate the device during the import summary → tap Done.

**Acceptance criteria (G)**

- Finishing the wizard on a fresh install always lands on Home and the bottom
  nav works immediately; no `setGraph` exception in logcat.
- Finishing an AI import always lands on a valid destination; Back returns to
  the expected screen.
- A project switch does not reset the visible destination unexpectedly.
- 20/20 manual runs across the four scenarios above.

---

## 4. Cross-cutting findings

These are not separate bugs, but they explain why symptoms cluster.

1. **Main-thread work is the common thread in B, E and G.** `generatePlan` and
   `ProgressEngine.overview` run on Main; navigation and composition compete
   with them.
2. **Loading states hide errors.** `snapshot()` has no error path; screens treat
   `null` as “loading” forever. Any load failure looks like a dead tab.
3. **The import wizard is a state machine with hidden gates.** `canCommit` is a
   single boolean; the user cannot see which gate is closed. This is the main
   reason F feels like “the button does nothing”.
4. **Project identity is created before the import.** Onboarding and import are
   two separate flows, which is why C requires entering data twice today.

---

## 5. Proposed architecture changes

### 5.1 Navigation (E, G)

**Goal:** one stable `NavHost`, no data-dependent graph teardown, no direct
`nav.graph` access before composition.

- Keep `NavHost` composed for any non-empty project list.
- Introduce `LoadState` / `ProjectLoadState` in the repository:
  `Loading`, `Content(snapshot)`, `Error(message)`.
- Add `catch` + `retryWhen` to `snapshot()` and `allSnapshots()`.
- Use a `pendingDestination` state at the root for post-wizard/post-import
  navigation, consumed by `LaunchedEffect`.
- Remove `projectId` from the graph builder (CompositionLocal or per-screen
  `selectedProjectId`), or wrap the graph in `key(projectId)` so it rebuilds
  once per project change, not per recomposition.
- Keep the bottom bar disabled or hidden while the graph is not ready; never
  navigate into a `NavHost` that is not composed.

### 5.2 Import commit (F)

**Goal:** a repeat import is safe, explainable and idempotent.

- Fix the source upsert to `@Update`.
- Add commit re-entry guards (ViewModel + repository).
- Model the disabled reason explicitly and render it near the button.
- Add a pre-commit change preview and a “no changes” outcome.
- Keep the import transaction atomic; never partially apply a failed commit.

### 5.3 AI onboarding (C)

**Goal:** AI import is a first-class onboarding path without duplicate entry.

- Create a shell project from Welcome with `onboardingStep = 0` (or a dedicated
  marker) and default dates.
- Open the existing `ImportWizardScreen` for that project.
- After a successful `INITIAL` import, allow identity overwrite for the shell
  and mark setup complete.
- Delete an untouched shell on cancel; otherwise offer manual continuation.

### 5.4 Prompt/response contract (D)

**Goal:** the AI returns a copyable JSON block and the app clearly separates
“prompt” from “reply”.

- Prompt asks for one ```` ```json ```` block.
- UI labels the two steps explicitly and detects the wrong paste.
- Parser gains a syntax-repair layer with a visible warning.
- Keep STRICT/LENIENT semantics and the existing 22+ parser tests.

### 5.5 Performance (B)

**Goal:** no CPU-bound work on Main, no O(n²) filtering, no unbounded
composition of topic rows.

- `generatePlan` on `Dispatchers.Default`.
- `ProgressEngine.overview` on `Dispatchers.Default` in ViewModels.
- Snapshot indexes / maps instead of linear scans.
- Flatten Syllabus topic rows into the existing `LazyColumn`.
- Profile before and after; do not optimise by guesswork.

---

## 6. Phased implementation plan

Implement in this order. Each phase ends with build + tests + evidence.

### P0 — Data integrity and core workflow (F, E, G)

**P0.1 — Fix the source upsert crash**

Files:
- `app/src/main/java/com/preppilot/app/data/db/Daos.kt`
- `app/src/main/java/com/preppilot/app/data/repo/PrepRepository.kt`

Tasks:
- Add `@Update suspend fun updateSource(source: SyllabusSourceEntity)`
  (or `@Upsert`) to `SyllabusSourceDao`.
- In `commitImport`'s source loop, call `updateSource(entity)` in the changed
  existing branch (`PrepRepository.kt:1265-1266`).
- Keep `insertSource` only for `existing == null`.
- Audit the whole `commitImport` for insert-with-existing-id.
- Add a comment explaining why sources are updated, not re-inserted.

Evidence: instrumentation `CommitImportTest` new test with a changed source.

Implemented 7 December 2026: `SyllabusSourceDao.updateSource` (`@Update`) is used
only in the changed-existing branch, with a comment and an audit note that no
other commit path inserts an entity that already has an id.
`CommitImportTest.secondImportWithChangedSourceUpdatesInPlace` is green
(`created=0`, `updated=1`, same row id, no duplicate).

**P0.2 — Make commit re-entrant and explain a disabled button**

Files:
- `app/src/main/java/com/preppilot/app/ui/screens/SyllabusImportViewModel.kt`
- `app/src/main/java/com/preppilot/app/ui/screens/ImportReviewStep.kt`

Tasks:
- Add `if (_state.value.committing) return` at the top of `commit()`.
- Add a repository-level in-flight guard for `projectId` (recommended).
- Replace `canCommit: Boolean` with a reason object/enum:
  `NoDocument`, `Parsing`, `BlockingIssues(n)`, `Committing`, `AlreadyCommitted`,
  `Ready`.
- Render the reason in a sticky footer / top banner with “Go to first issue”.
- Keep the button label “Importing…”.

Evidence: androidTest double-tap test; screenshot of a disabled state with a
visible reason.

Implemented 7 December 2026: `CommitState` (`NoDocument`, `Parsing`,
`BlockingIssues`, `Committing`, `AlreadyCommitted`, `Ready`) drives both the
button and a persistent reason bar with “Go to first issue”. `commit()` guards
synchronously before launching, refuses commits with blocking issues, and the
repository coalesces identical in-flight requests per project behind a mutex.
`ImportWizardViewModelTest.doubleCommitCreatesOneImportRecord` and
`commitReasonNamesBlockingIssues` are green; `CommitImportTest` adds
`concurrentCommitCreatesOneImportRecord` and `thirdIdenticalImportKeepsCountsStable`.
The visual disabled-state screenshot is deferred to the final device pass
because the phone requested its PIN during this session.

**P0.3 — Pre-commit preview and “no changes” outcome**

Files:
- `app/src/main/java/com/preppilot/app/ui/screens/ImportReviewStep.kt`
- `app/src/main/java/com/preppilot/app/ui/screens/ImportSummary.kt`
- `app/src/main/java/com/preppilot/app/domain/syllabusimport/ImportMatcher.kt`
  (or a small preview helper)

Tasks:
- Compute and show created/updated/unchanged/archived/skipped before commit.
- If the matcher reports no changes, show “No changes — this syllabus is already
  up to date” and offer “Add learning materials only” / “Close”.
- Keep the copy: identity matching by imported key; no duplicates; archiving
  only on explicit `FULL_UPDATE`.

Evidence: UI screenshots + a repeat-import instrumentation test.

Implemented 7 December 2026: `ImportPreviewEngine` computes created / updated /
unchanged / archived / skipped plus conflict and warning counts from the same
matcher, conflict list and archive rule used by commit. Review shows the preview
above the list; when nothing changes it shows “No changes — this syllabus is
already up to date” with “Add materials only” and “Close”. The post-commit
summary uses the same outcome, and no-change attempts are recorded as
`NO_CHANGES` import history. `ImportPreviewTest` (5 JVM tests) and
`ImportWizardViewModelTest.repeatImportPreviewSaysAlreadyUpToDate` are green; a
visual screenshot is deferred with P0.2 to the final device pass.

**P0.4 — Navigation resilience**

Files:
- `app/src/main/java/com/preppilot/app/ui/PrepPilotRoot.kt`
- `app/src/main/java/com/preppilot/app/ui/AppViewModel.kt`
- `app/src/main/java/com/preppilot/app/data/repo/PrepRepository.kt`
- `app/src/main/java/com/preppilot/app/ui/screens/SyllabusScreen.kt`
- `app/src/main/java/com/preppilot/app/ui/screens/SyllabusViewModels.kt`

Tasks:
- Keep `NavHost` composed for non-empty projects; move `LoadingState` inside
  `home` / as an overlay.
- Add `catch` + `retryWhen` to `snapshot()` and `allSnapshots()`.
- Add `Error` state + Retry to Syllabus (and reuse for Home where sensible).
- Add `pendingDestination` for `onFinished` and any post-import navigation.
- Add `navigateSafely`; never read `nav.graph` before it is set.
- Decouple the graph from `projectId` (CompositionLocal or per-screen reads), or
  `key(projectId)` the graph deliberately.
- Keep the bottom bar from navigating while the graph is absent.

Evidence: first-project wizard path; import → Syllabus 20/20; logcat has no
`setGraph` exception; screenshot of the retry state.

Implemented 7 December 2026: `MainScaffold` now always composes the `NavHost`
and gates project-dependent screens through a `ProjectGate`, so a null
`projectId` shows an inline spinner instead of removing the graph. Bottom-bar
navigation only renders once a back-stack entry exists. Wizard and AI-import
completion queue `pendingDestination`, which is applied after the graph and
selected project are ready. `snapshotLoads()` / `allSnapshotsLoads()` retry
transient reads twice, then emit a `SnapshotLoad.error`; Home and Syllabus show
a retryable error instead of an endless spinner. The E/G 20-run device matrix
and the retry screenshot remain in the final device pass because the phone
requested its PIN during this session.

**P0 exit criteria:** build passes, full JVM + instrumentation suites pass,
repeat import with a changed source succeeds, and E/G reproduction scripts no
longer fail.

---

### P1 — Import UX and backup safety (D, C, A)

**P1.1 — Prompt/response contract and JSON repair**

Files:
- `app/src/main/java/com/preppilot/app/domain/syllabusimport/SyllabusPromptTemplates.kt`
- `app/src/main/java/com/preppilot/app/domain/syllabusimport/SyllabusImportParser.kt`
- new `JsonSanitizer`/`JsonRepair` (same package, pure Kotlin)
- `app/src/main/java/com/preppilot/app/ui/screens/ImportPromptStep.kt`
- `app/src/main/java/com/preppilot/app/ui/screens/ImportPasteStep.kt`
- tests under `app/src/test/java/com/preppilot/app/domain/syllabusimport/`

Tasks:
- Change the template to request one fenced `json` block; update the materials
  template too.
- Add the sanitizer and call it only after a raw parse fails.
- Add wrong-paste detection and specific errors.
- Strengthen the step labels/visuals.
- Add parser tests for fences, prose, comments, trailing commas, truncation and
  prompt-paste.

Implemented 7 December 2026: both built-in templates now ask for exactly one
` ```json ` block and no text outside it. `SyllabusJsonRepair` runs only after
the raw candidate fails, removing `//` / `/* */` comments and trailing commas
outside strings; a successful repair adds a visible “Formatting was repaired
automatically” warning. The parser reports `prompt_pasted` when the template
header is pasted instead of a reply, and `truncated_response` when braces or a
fence are left open. Prompt and paste steps are labelled “Step 1 of 2 · Copy the
research prompt” and “Step 2 of 2 · Paste the full reply”. Tests:
`SyllabusImportParserTest` (fences, prose, comments, trailing commas,
prompt-paste, truncation), `SyllabusJsonRepairTest` (strings containing `//`,
escaped quotes, trailing commas in strings) and updated
`SyllabusPromptTemplatesTest` / `SyllabusPromptGeneratorTest` fenced-block
assertions.

**P1.2 — AI import on Welcome**

Files:
- `app/src/main/java/com/preppilot/app/ui/screens/WelcomeScreen.kt`
- `app/src/main/java/com/preppilot/app/ui/PrepPilotRoot.kt`
- `app/src/main/java/com/preppilot/app/ui/AppViewModel.kt`
- `app/src/main/java/com/preppilot/app/data/repo/PrepRepository.kt`
- `app/src/main/java/com/preppilot/app/ui/screens/ImportWizardScreen.kt` (only if
  a root overlay is needed)

Tasks:
- Add the third action + small exam-name/date sheet.
- Add shell-project creation (`onboardingStep = 0` or a marker).
- Open the wizard at `INITIAL`.
- On commit, overwrite identity for shells and complete onboarding.
- Handle cancel/back without orphan projects.
- Keep manual setup untouched.

Implemented 7 December 2026: Welcome now leads with “Import my syllabus with
AI”. A small dialog asks only for an optional exam name and a target date
(default today + 12 weeks); blank names become “My exam”. The app creates a
shell project (`onboardingStep = 0`) and opens `ImportWizardScreen` at
`INITIAL`, so the import form is prefilled from the project. The first
successful commit replaces the shell's placeholder name/exam name/authority/
post/notification URL with the document identity and sets `onboardingStep = 7`.
Backing out calls `discardImportShell`, which deletes only step-0 shells; a
committed project is kept and receives the queued Home/Planner destination.
Guided setup and Restore are unchanged in behaviour. Verified by
`CommitImportTest.initialImportFromWelcomeShellReplacesPlaceholderAndCompletesSetup`
and `abandoningAnUncommittedShellDeletesItButKeepsARealProject`; the visual
Welcome/dialog screenshots are deferred with P0.2 to the final device pass.

**P1.3 — Timestamped filenames**

Files:
- `app/src/main/java/com/preppilot/app/domain/Models.kt`
- `app/src/main/java/com/preppilot/app/ui/screens/BackupScreen.kt`
- `app/src/test/java/com/preppilot/app/domain/DatesTest.kt`

Tasks:
- Add `Dates.fileStamp()` (`yyyy-MM-dd_HH-mm-ss`).
- Use it for JSON, sessions CSV and syllabus CSV.
- Do not touch the backup payload or version.

Implemented 7 December 2026: `Dates.fileStamp(at: LocalDateTime = now)` emits
`yyyy-MM-dd_HH-mm-ss`, and all three Backup exports use it, so repeated exports
in the same minute no longer collide. `DatesTest.fileStampIsFilesystemSafeAndSecondPrecise`
covers the format, allowed characters and second-level distinctness. The backup
payload and version are unchanged.

**P1 exit criteria:** prompt copy/paste flow is unambiguous; a fresh install can
import via AI without duplicate entry; three backups in one minute have distinct
names.

---

### P2 — Performance (B)

**P2.0 — Measure first**

- Capture `adb shell dumpsys gfxinfo com.preppilot.app reset`, then a 5-second
  scroll on Home / Syllabus / Planner, and record frame stats.
- Capture a Perfetto/systrace or Macrobenchmark trace for `generatePlan` and
  import commit.
- Record the large-project fixture (e.g. 500 topics, 2,000 resources) and its
  database size.

**P2.1 — Dispatcher offload**

Files:
- `PrepRepository.kt`
- `HomeViewModel.kt`
- `PlannerViewModel.kt`
- `WizardViewModel.kt`

Tasks:
- `generatePlan` on `Dispatchers.Default`.
- `overview` / `allOverviews` on `Dispatchers.Default` (`flowOn`).
- Verify no `DiskReadViolation` / `NetworkOnMainThread` in StrictMode.

Implemented 7 December 2026: `PrepRepository.generatePlan` wraps its planning
and persist work in `withContext(Dispatchers.Default)`; `HomeViewModel.overview`,
`allOverviews` and `combined` run on `Dispatchers.Default` via `flowOn`. No plan
or overview computation runs on the caller's Main dispatcher. Existing JVM
planning tests remain green.

**P2.2 — Remove O(n²) and unbounded composition**

Files:
- `app/src/main/java/com/preppilot/app/domain/Snapshot.kt`
- `app/src/main/java/com/preppilot/app/domain/ProgressEngine.kt`
- `app/src/main/java/com/preppilot/app/ui/screens/SyllabusScreen.kt`

Tasks:
- Build topic/subject/activity maps once per snapshot.
- Memoize `filterSubjects` keyed on `(snapshot, overview, search, filter)`.
- Flatten topic rows into the parent `LazyColumn` with stable keys.
- Keep the card visuals; screenshot parity.

Implemented 7 December 2026: `ProjectSnapshot` now builds `topicsById`,
`subjectsById`, `phasesById`, `activityTypesById` and `resourcesById` once via
`lazy(LazyThreadSafetyMode.NONE)`, so `topic()`/`subject()`/`phase()`/
`activityType()`/`resource()` are O(1) instead of linear scans; `activeTopics`
and `activeSubjects` are memoised. `SyllabusScreen` caches `filterSubjects` with
`remember(snapshot, overview, search, filter)` and flattens every subject header
and topic row into the parent `LazyColumn` with stable `subject-…` / `topic-…`
keys, so long syllabi compose only visible rows. Card visuals are preserved
(rounded header joins the first row, divider between rows, rounded final row).
`SnapshotIndexTest` covers index lookups and active-list filtering. Visual
screenshot parity remains part of the deferred device pass.

**P2.3 — Re-measure and document**

- Repeat the gfxinfo/Perfetto capture.
- Add the before/after numbers to this document and to
  `docs/IMPLEMENTATION_STATUS.md`.
- Keep changes only where the numbers improve.

Rough on-device numbers captured 7 December 2026 on the debug build with a
seeded demo project (10 subjects × 50 topics = 500 topics, 1,250 h estimated;
database 385 KB + 251 KB WAL after planning). Input was injected with
`adb shell input swipe`, which is not representative of a real finger and is
known to produce bursty vsyncs, so these are directional only:

| Screen | Frames | Janky | 50th | 90th | 99th |
| --- | --- | --- | --- | --- | --- |
| Home, 3 × 200 ms swipes | 38 | 60.5% | 28 ms | 57 ms | 150 ms |
| Syllabus, warm 3 × 200 ms swipes | 32 | 71.9% | 53 ms | 65 ms | 77 ms |
| Planner, 3 × 200 ms swipes | 85 | 31.8% | 11 ms | 44 ms | 109 ms |
| Syllabus, 6 × 250 ms swipes | 48 | 79.2% | 77 ms | 150 ms | 200 ms |

Filter check: typing “Percentage” reduced 500 topics to 5 in the Quantitative
Aptitude subject, captured in `.opencode/screenshots/demo-syllabus-filtered.png`.
Plan generation for 500 topics completed in roughly 3–4 s (4.4 s measured
including the first UI poll ~1.3 s after the tap). Screenshots:
`.opencode/screenshots/demo-home.png`, `demo-home-plan.png`, `demo-syllabus.png`,
`demo-syllabus-filtered.png`, `demo-planner.png`.

These numbers do **not** meet the 32 ms exit bar and there is no pre-change
baseline, so they are recorded as directional evidence, not acceptance. A
release build and a Macrobenchmark trace are still required before closing
P2.0/P2.3.

**P2.4 — Follow-up overview/filter jank pass (19 December 2026)**

Implemented on the existing dirty tree (no planning/overview output changes):

- `ProgressEngine.ProgressIndex` pre-indexes sessions by topic, expected minutes
  by topic, resource completion, and mastery templates/steps/progress; the
  session/log loops now use those maps instead of repeated filtered scans.
  `ProgressEngine` behavior is covered by the existing 7 JVM tests.
- `SyllabusViewModels` adds `SyllabusFilter` and async `SyllabusContent`:
  `content` combines the snapshot with `ProgressEngine.overview` on
  `Dispatchers.Default`, recomputing overview only when the snapshot changes,
  and re-filters on search/filter changes. `SyllabusScreen` collects these
  flows instead of computing `overview`/`filterSubjects` synchronously during
  composition (this supersedes the earlier P2.2 `remember` cache approach).
- Device check: Syllabus search/typing with the IME visible worked without
  blocking the field; filter chips and mode menus remained responsive.

On-device debug benchmark (`ProgressOverviewBenchmarkTest`, `PrepPilotPerf`;
200 topics, 4,000 sessions, 6,000 blocks):

| State | Median | Min | Max |
| --- | ---: | ---: | ---: |
| Baseline | 93,244,323 ns | 92,300,989 ns | 104,014,166 ns |
| Optimized (first run) | 40,080,520 ns | 38,355,521 ns | 48,105,521 ns |
| Optimized (final connected run) | 39,933,594 ns | 38,653,438 ns | 54,824,583 ns |

Median improved ~57% (93.24 ms → ~40.0 ms; an earlier baseline run was
114.5 ms). This is a debug instrumentation microbenchmark, not a release
Macrobenchmark; the 32 ms frame-rate bar and filter-keystroke timing acceptance
remain unproven and are not claimed. Full pass evidence:
`docs/IMPLEMENTATION_STATUS.md` §9j.

**P2 exit criteria:** no main-thread plan work; filter keystrokes under 50 ms on
the fixture; no frame over 32 ms during the scroll test; visual parity.

---

## 7. File-level task index

| File | Issues | Work |
| --- | --- | --- |
| `data/db/Daos.kt` | F | Add `@Update`/`@Upsert` for `SyllabusSourceDao` |
| `data/repo/PrepRepository.kt` | F, B, E, G, C | Source upsert; commit guard; `generatePlan` dispatcher; snapshot `catch`/`retry`; shell project |
| `data/db/PrepDatabase.kt` | C (maybe) | Only if a marker column is unavoidable |
| `domain/Models.kt` | A | `Dates.fileStamp()` |
| `domain/Snapshot.kt` | B | Snapshot indexes/maps |
| `domain/ProgressEngine.kt` | B | Use indexes; keep outputs identical |
| `domain/syllabusimport/SyllabusPromptTemplates.kt` | D | Fenced JSON contract |
| `domain/syllabusimport/SyllabusImportParser.kt` | D | Repair integration, error taxonomy |
| `domain/syllabusimport/JsonSanitizer.kt` (new) | D | Comments, trailing commas, BOM |
| `ui/PrepPilotRoot.kt` | C, E, G | Stable NavHost, pending destination, safe navigate, AI onboarding |
| `ui/AppViewModel.kt` | C, G | Shell project, ready/selected state |
| `ui/screens/WelcomeScreen.kt` | C | Third action + sheet |
| `ui/screens/SyllabusImportViewModel.kt` | F | Commit guard, reason state |
| `ui/screens/ImportReviewStep.kt` | F | Sticky reason, preview |
| `ui/screens/ImportSummary.kt` | F | “No changes” outcome |
| `ui/screens/ImportPromptStep.kt` | D | Step copy + copyable block |
| `ui/screens/ImportPasteStep.kt` | D | Wrong-paste detection, examples |
| `ui/screens/SyllabusScreen.kt` | B, E | Memoized filtering, lazy rows, error state |
| `ui/screens/SyllabusViewModels.kt` | E | LoadState/error state |
| `ui/screens/HomeViewModel.kt` | B | `flowOn(Default)` |
| `ui/screens/PlannerViewModel.kt` | B | Dispatcher/measurement |
| `ui/screens/WizardViewModel.kt` | B, G | Dispatcher, finish navigation |
| `ui/screens/BackupScreen.kt` | A | Timestamped filenames |
| `app/src/test/.../DatesTest.kt` | A | `fileStamp` tests |
| `app/src/test/.../syllabusimport/*` | D, F | Sanitizer, prompt, matcher |
| `app/src/androidTest/.../CommitImportTest.kt` | F | Changed-source, triple, concurrent |
| `app/src/androidTest/.../ImportWizardViewModelTest.kt` | F | Double commit, disabled reason |

---

## 8. Acceptance criteria summary

### A
- Backup/session/syllabus filenames include `yyyy-MM-dd_HH-mm-ss`.
- Three exports in the same minute get distinct names.
- Restore unchanged.

### B
- No CPU-bound plan/progress work on Main.
- Syllabus filtering O(n) with memoization; topic rows lazy.
- Scroll and keystroke budgets met on the large fixture.
- Visual parity.

### C
- AI import action on Welcome.
- No duplicate exam identity entry.
- Lands on Home with syllabus + plan.
- Cancel leaves no orphan.
- Manual path unchanged.

### D
- Prompt asks for one fenced `json` block.
- Copy prompt vs paste reply is unambiguous.
- Fences, prose, comments, trailing commas parse with a visible repair warning.
- Prompt-paste and truncation get specific errors.
- Parser tests green.

### E
- Syllabus always opens or shows a retryable error; never an unexplained
  spinner.
- Import → Syllabus 20/20.
- Snapshot flows survive transient DB errors.

### F
- Repeat import with a changed source succeeds and updates in place.
- No duplicates; counts stable on identical repeats.
- Double-tap commits once.
- Disabled Commit always explains why.
- “No changes” is communicated before commit.

### G
- Fresh-install wizard finish lands on Home; no `setGraph` exception.
- AI import finish navigates reliably.
- Project switch does not reset the destination unexpectedly.
- 20/20 manual runs.

---

## 9. Testing strategy

### 9.1 JVM unit tests

- `DatesTest`: `fileStamp` format, no illegal characters, stability.
- `JsonSanitizerTest`: comments, trailing commas, BOM, strings containing
  `//`, escaped quotes, truncated input.
- `SyllabusImportParserTest` additions: fenced/no-fence/prose/multiple objects,
  prompt-paste, truncation.
- `SyllabusPromptTemplatesTest`: template contains the fenced-JSON instruction,
  version bumped.
- `ImportMatcherTest`: source update-vs-insert decision; repeat import counts.
- `ProgressEngineTest`: outputs unchanged after indexing.

### 9.2 Instrumentation tests

- `CommitImportTest`:
  - `firstImportCreatesEverything` (existing).
  - `secondIdenticalImportIsUnchanged` (existing).
  - **new** `secondImportWithChangedSourceUpdatesInPlace`.
  - **new** `thirdIdenticalImportCountsStable`.
  - **new** `concurrentCommitOnSameProjectCreatesOneImport`.
  - **new** `sourceTitleUrlReliabilityChangesAllUpdate`.
- `ImportWizardViewModelTest`:
  - double `commit()` → one summary;
  - disabled reason when blocking issues exist;
  - wrong paste detection;
  - repeat import preview.
- `ImportMigrationTest` / `ImportSessionDaoTest`: unchanged, rerun.

### 9.3 UI / manual

Use the `AGENTS.md` ADB workflow:

1. `/usr/local/bin/adb-auto`
2. `./gradlew assembleDebug`
3. `adb -s 127.0.0.1:5555 install -r app/build/outputs/apk/debug/app-debug.apk`
4. Launch via `monkey`, wait, check `AndroidRuntime:E`.
5. `uiautomator dump` for the welcome AI action, the import steps, the Commit
   reason, and the Syllabus retry state.
6. `screencap` to `.opencode/screenshots/`.
7. Return focus to OpenCode Mobile.

Add Compose UI tests only if the dependency is added; otherwise the
uiautomator + instrumentation combination is sufficient for this scope.

---

## 10. Verification and profiling strategy

### 10.1 Functional verification

- Repeat each P0 scenario 20 times (import → Syllabus, wizard finish, repeat
  import).
- Capture logcat filtered to `com.preppilot.app` and `AndroidRuntime`.
- Confirm no `SQLiteConstraintException`, no `setGraph` exception, no ANR.
- Verify counts in the device DB after repeat imports (read-only pull):
  topics, subjects, sources, resources, videos, import sessions.

### 10.2 Performance verification

- `adb shell dumpsys gfxinfo com.preppilot.app reset`
- Scroll for 5 seconds, `adb shell dumpsys gfxinfo com.preppilot.app`
- Compare `Janky frames`, 90th/95th/99th percentile.
- Perfetto/systrace for `generatePlan` and import commit.
- Optional Macrobenchmark module (recommended but not required for P0/P1).
- StrictMode on Main for `detectDiskReads`, `detectDiskWrites`,
  `detectCustomSlowCalls` in debug.

### 10.3 Data-integrity verification

- Before/after row counts for every import mode.
- Session/mastery/progress/plan preservation after `FULL_UPDATE`.
- Backup round-trip after A and C changes.

---

## 11. Regression risk

| Area | Risk | Mitigation |
| --- | --- | --- |
| `commitImport` source update | Medium: wrong branch could still insert | Instrumentation test with changed fields; code comment |
| Commit re-entry guard | Low: could block a legitimate retry | Reset `committing` in `finally`/`onFailure`; test |
| NavHost restructuring | High: could break back stack or tab state | Keep graph stable; screenshot + 20× manual; test first-project and project-switch |
| Snapshot `catch`/retry | Medium: could hide real errors | Expose an explicit Error state; never map errors to empty data |
| Prompt change to fences | Low: assistants may still add prose | Parser tolerance + wrong-paste detection |
| JSON sanitizer | Medium: could “fix” genuinely wrong JSON | Only syntax repair; semantic validation unchanged; warnings visible |
| Welcome AI path | High: orphan projects / duplicate identity | Shell marker + delete on untouched cancel; overwrite only for shells |
| Dispatcher offload | Low: Room calls remain safe | Keep suspend calls; test plan results identical |
| Lazy row flattening | Medium: visual regressions | Screenshot parity; keep card styling |
| Timestamped names | Very low | Unit test + export once |

---

## 12. Risks, dependencies, open questions

### Dependencies

- The uncommitted dynamic-import work must be preserved. Implement on top of it.
- DB v6 and backup v2 are already in place; avoid a new migration unless C
  truly needs a marker column.
- Instrumentation tests need the device via `127.0.0.1:5555`.
- Builds are slow on the phone; announce them before starting.

### Risks

- **E and G may share a navigation fix but have different triggers.** Do not
  close both because one reproduction passes; run both scripts.
- **The source upsert fix may reveal other repeat-import bugs** (e.g. ambiguous
  keys, archived topics, playlist items). Fix them only with evidence.
- **The AI onboarding shell project could pollute the project list** if cancel
  handling is incomplete.
- **Performance fixes can change planning behaviour** if `generatePlan` is
  refactored carelessly. Keep the pure engines untouched.

### Open questions

1. **C:** Is AI import the primary onboarding CTA? Recommended: yes.
2. **C:** Default dates for the shell project? Recommended: today → +12 weeks.
3. **C:** Should cancelling an untouched shell delete it silently or ask?
   Recommended: ask.
4. **D:** Should the app ask the AI for a fenced block even though some
   assistants ignore it? Recommended: yes, and keep the tolerant parser.
5. **F:** Should “no changes” still create an import-history row? Recommended:
   yes, as a `NO_CHANGES` record, so the user sees the attempt.
6. **E:** Is `ProjectSnapshot` load failure ever expected after an import? If
   yes, define the retry UX; if no, still add the error state as a guard.

### Explicit non-goals

- No full rewrite of navigation or the import architecture.
- No change to the planning methodology or `PlanningEngine` outputs.
- No change to the import schema, merge policy or DB version unless required.
- No new cloud sync or auto-backup feature in this scope.

---

## 13. Final checklist

Before marking this plan done:

- [x] P0.1 source `@Update` shipped; `CommitImportTest` changed-source test green.
- [x] P0.2 commit guard + visible disabled reason shipped; double-tap test green.
      (Disabled-state screenshot deferred to the final device pass.)
- [x] P0.3 pre-commit preview + “no changes” outcome shipped; repeat-import
      instrumentation green. (UI screenshots deferred to the final device pass.)
- [x] P0.4 stable NavHost, snapshot `catch`/retry, Syllabus error+retry,
      pending destination, safe navigate shipped. (E/G 20-run device matrix and
      retry screenshot deferred to the final device pass.)
- [ ] E reproduction (import → Syllabus) passes 20/20. (Not run: no in-app
      JSON fixture yet; a 20-cycle tab-navigation matrix passed 20/20 with no
      `setGraph` hits or PrepPilot fatals.)
- [ ] G reproduction (fresh wizard finish, AI import finish, project switch)
      passes 20/20 with no `setGraph` exception.
- [x] P1.1 prompt asks for one fenced `json` block; parser repair + wrong-paste
      detection + tests green.
- [x] P1.2 Welcome AI import works end-to-end without duplicate entry; cancel
      leaves no orphan; manual setup unchanged. (Instrumentation verified;
      Welcome/dialog screenshots deferred.)
- [x] P1.3 timestamped filenames for JSON + both CSVs.
- [x] P2.1 no plan/progress work on Main. (`generatePlan` runs on
      `Dispatchers.Default`; Home `overview` / `allOverviews` / `combined` use
      `flowOn(Dispatchers.Default)`.)
- [x] P2.2 O(n²) filtering removed; topic rows lazy. (`Snapshot` builds
      `associateBy` indexes once and memoizes active lists; `filterSubjects`
      is `remember`ed on `(snapshot, overview, search, filter)`; Syllabus
      topic rows are flattened into the parent `LazyColumn` with stable keys.)
- [ ] P2.0 profiling baseline recorded. (Not captured pre-change: the tree was
      already dirty and reverting P2 edits would have disturbed user work.)
- [ ] P2.3 before/after numbers recorded. (Rough debug-build numbers and
      screenshots captured on a seeded 500-topic project; no baseline and not
      a release/Macrobenchmark measurement, so acceptance is still pending.)
- [x] Full JVM suite green. (238 tests / 28 classes.)
- [x] Full instrumentation suite green. (24 tests.)
- [x] `lintDebug` green.
- [ ] Device smoke test: launch, import, repeat import, Syllabus tab, backup.
      (Launch, demo-project Home/Planner/Syllabus, filter, 20-cycle navigation
      and timestamped backup export verified; import/repeat-import still need
      an in-app JSON fixture.)
- [ ] `docs/IMPLEMENTATION_STATUS.md`, `docs/FINAL_VALIDATION_REPORT.md` and the
      dynamic-import progress table updated with verified evidence.
- [ ] Working tree preserved; no unrelated files reverted.
