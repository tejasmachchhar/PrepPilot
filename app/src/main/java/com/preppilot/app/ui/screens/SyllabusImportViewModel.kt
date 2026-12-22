package com.preppilot.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.preppilot.app.data.db.ImportSessionEntity
import com.preppilot.app.data.repo.PrepRepository
import com.preppilot.app.domain.ProjectSnapshot
import com.preppilot.app.domain.syllabusimport.ConflictChoice
import com.preppilot.app.domain.syllabusimport.ImportConflict
import com.preppilot.app.domain.syllabusimport.ImportConflicts
import com.preppilot.app.domain.syllabusimport.ImportCoverage
import com.preppilot.app.domain.syllabusimport.ImportCoverageReport
import com.preppilot.app.domain.syllabusimport.ImportFormDraft
import com.preppilot.app.domain.syllabusimport.ImportMatcher
import com.preppilot.app.domain.syllabusimport.ImportMode
import com.preppilot.app.domain.syllabusimport.ImportPreview
import com.preppilot.app.domain.syllabusimport.ImportPreviewEngine
import com.preppilot.app.domain.syllabusimport.ImportOptions
import com.preppilot.app.domain.syllabusimport.ImportStep
import com.preppilot.app.domain.syllabusimport.ImportSummary
import com.preppilot.app.domain.syllabusimport.KnownImportReferences
import com.preppilot.app.domain.syllabusimport.MaterialCoverage
import com.preppilot.app.domain.syllabusimport.MaterialLink
import com.preppilot.app.domain.syllabusimport.ParseMode
import com.preppilot.app.domain.syllabusimport.SyllabusImportEditor
import com.preppilot.app.domain.syllabusimport.SyllabusImportError
import com.preppilot.app.domain.syllabusimport.SyllabusImportParser
import com.preppilot.app.domain.syllabusimport.SyllabusImportIssue
import com.preppilot.app.domain.syllabusimport.SyllabusImportResult
import com.preppilot.app.domain.syllabusimport.SyllabusImportSerializer
import com.preppilot.app.domain.syllabusimport.SyllabusImportValidator
import com.preppilot.app.domain.syllabusimport.SyllabusPromptGenerator
import com.preppilot.app.domain.syllabusimport.SyllabusTopic
import com.preppilot.app.domain.syllabusimport.toExistingSyllabusOutline
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Everything the import wizard renders. It is a pure snapshot of persisted
 * session state plus transient work flags, so a configuration change does not
 * lose anything.
 */
data class ImportWizardUiState(
    val ready: Boolean = false,
    val mode: ImportMode = ImportMode.INITIAL,
    val sessionId: Long? = null,
    val step: ImportStep = ImportStep.FORM,
    val draft: ImportFormDraft = ImportFormDraft(),
    val promptTemplateId: String? = null,
    val promptTemplateVersion: Int? = null,
    val prompt: String = "",
    val promptDirty: Boolean = false,
    val promptEditing: Boolean = false,
    val raw: String = "",
    val parseResult: SyllabusImportResult? = null,
    val parsing: Boolean = false,
    val committing: Boolean = false,
    val summary: ImportSummary? = null,
    val archiveMissing: Boolean = false,
    val decisions: Map<String, ConflictChoice> = emptyMap(),
    /** The document exactly as parsed, for per-record "reset to imported". */
    val original: com.preppilot.app.domain.syllabusimport.SyllabusImportDocument? = null,
    val issues: List<SyllabusImportIssue> = emptyList(),
    val conflicts: List<ImportConflict> = emptyList(),
    /** Form links the AI response did not cover; shown with a one-tap fix. */
    val coverage: ImportCoverageReport = ImportCoverageReport(),
    /** Dry-run estimate of the commit, shown before the button. */
    val preview: ImportPreview? = null,
    /** True once the user typed or changed anything in this session. */
    val dirty: Boolean = false,
    /** An unfinished draft found at launch; the UI asks Resume or Start over. */
    val pendingResume: ImportSessionEntity? = null,
    val message: String? = null,
) {
    val document: com.preppilot.app.domain.syllabusimport.SyllabusImportDocument?
        get() = (parseResult as? SyllabusImportResult.Success)?.document

    val blockingIssues: List<SyllabusImportIssue>
        get() = issues.filter { it.isError }

    /** Materials-only review defaults add-new-topics off; the user can opt in. */
    val includeNewTopics: Boolean
        get() = decisions[SETTING_INCLUDE_NEW_TOPICS] == ConflictChoice.USE_INCOMING

    /**
     * Why Commit is enabled or blocked. The review renders this near the button
     * area so a disabled button never looks dead.
     */
    val commitState: CommitState
        get() = when {
            committing -> CommitState.Committing
            summary != null -> CommitState.AlreadyCommitted
            document == null -> if (parsing) CommitState.Parsing else CommitState.NoDocument
            blockingIssues.isNotEmpty() -> CommitState.BlockingIssues
            else -> CommitState.Ready
        }

    val canCommit: Boolean
        get() = commitState == CommitState.Ready
}

/** Every gate in front of the Commit button, in display order. */
enum class CommitState {
    NoDocument,
    Parsing,
    BlockingIssues,
    Committing,
    AlreadyCommitted,
    Ready,
}

private const val SETTING_INCLUDE_NEW_TOPICS = "@includeNewTopics"

/**
 * Drives the import wizard.
 *
 * The session row is the source of truth: every form edit, step change and
 * prompt/raw text is written back (debounced for typing) so the wizard can be
 * resumed after the process is killed.
 */
class SyllabusImportViewModel(
    private val repo: PrepRepository,
    private val projectId: Long,
    private val initialMode: ImportMode = ImportMode.INITIAL,
    private val requestedSessionId: Long = -1L,
) : ViewModel() {

    private val _state = MutableStateFlow(ImportWizardUiState(mode = initialMode))
    val state: StateFlow<ImportWizardUiState> = _state.asStateFlow()

    private val _hoursOverrides = MutableStateFlow<Map<String, Double>>(emptyMap())
    val hoursOverrides: StateFlow<Map<String, Double>> = _hoursOverrides.asStateFlow()

    val snapshot: StateFlow<ProjectSnapshot?> = repo.snapshot(projectId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private var bound: ImportSessionEntity? = null
    private var saveJob: Job? = null
    private var knownReferences: KnownImportReferences = KnownImportReferences()

    init {
        viewModelScope.launch { bootstrap() }
    }

    // ------------------------------------------------------------- bootstrap

    private suspend fun bootstrap() {
        val existing = if (requestedSessionId > 0) {
            repo.loadImportSession(requestedSessionId)
        } else {
            repo.latestOpenSession(projectId, initialMode)
        }
        if (existing != null && existing.status == "DRAFT") {
            _state.update {
                it.copy(
                    ready = true,
                    mode = runCatching { ImportMode.valueOf(existing.mode) }
                        .getOrDefault(initialMode),
                    pendingResume = existing,
                )
            }
            return
        }
        startNewSession()
    }

    /** The user chose to continue the unfinished draft found at launch. */
    fun resumePending() {
        val session = _state.value.pendingResume ?: return
        viewModelScope.launch { bind(session) }
    }

    /** The user chose to throw the unfinished draft away and start clean. */
    fun discardPendingAndStartNew() {
        val session = _state.value.pendingResume
        _state.update { it.copy(pendingResume = null) }
        viewModelScope.launch {
            session?.let { repo.discardImportSession(it.id) }
            startNewSession()
        }
    }

    private suspend fun startNewSession() {
        val id = try {
            repo.createImportSession(projectId, _state.value.mode)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The shell can be deleted while this ViewModel is still booting;
            // never let that race crash the app.
            _state.update {
                it.copy(
                    ready = true,
                    message = "This project is no longer available, so the import was closed.",
                )
            }
            return
        }
        val session = repo.loadImportSession(id)
        if (session == null) {
            _state.update { it.copy(ready = true, message = "Could not start an import session.") }
            return
        }
        bind(session)
    }

    private suspend fun bind(session: ImportSessionEntity) {
        bound = session
        val mode = runCatching { ImportMode.valueOf(session.mode) }.getOrDefault(initialMode)
        val step = runCatching { ImportStep.valueOf(session.step) }.getOrDefault(ImportStep.FORM)
        // The persisted document is the authoritative draft: it already contains
        // the user's review edits. Re-parsing the raw response here would silently
        // throw those edits away after a process death.
        val restored = session.documentJson?.let { json ->
            runCatching { SyllabusImportSerializer.fromJson(json) }.getOrNull()
        }
        val original = session.originalDocumentJson?.let { json ->
            runCatching { SyllabusImportSerializer.fromJson(json) }.getOrNull()
        } ?: restored
        val restoredResult = restored?.let {
            SyllabusImportResult.Success(it, warnings = it.warnings)
        }
        if (mode == ImportMode.MATERIALS_ONLY) {
            knownReferences = repo.knownImportReferences(projectId)
        }
        _state.update {
            it.copy(
                ready = true,
                mode = mode,
                sessionId = session.id,
                step = step,
                draft = session.toDraft(),
                promptTemplateId = session.promptTemplateId,
                promptTemplateVersion = session.promptTemplateVersion,
                prompt = session.generatedPrompt.orEmpty(),
                promptDirty = false,
                raw = session.rawResponse.orEmpty(),
                parseResult = restoredResult,
                original = original,
                decisions = decodeDecisions(session.decisionsJson),
                issues = restored?.let { document ->
                    SyllabusImportValidator.validate(document, knownReferences)
                }.orEmpty(),
                coverage = restored?.let { document ->
                    ImportCoverage.check(session.toDraft().materialLinks, document)
                } ?: ImportCoverageReport(),
                dirty = false,
                pendingResume = null,
            )
        }
        _hoursOverrides.value = restored?.let { changedHours(it, original) }.orEmpty()
        val raw = session.rawResponse.orEmpty()
        if (restored == null && raw.isNotBlank()) {
            // Older sessions may have raw text but no stored document.
            parseRaw(raw)
        } else if (step == ImportStep.REVIEW && restored != null) {
            refreshConflicts()
        }
    }

    /** Hours the user changed in review, rebuilt after a restart. */
    private fun changedHours(
        document: com.preppilot.app.domain.syllabusimport.SyllabusImportDocument,
        original: com.preppilot.app.domain.syllabusimport.SyllabusImportDocument?,
    ): Map<String, Double> {
        val before = original?.stages
            ?.flatMap { stage -> stage.sections }
            ?.flatMap { section -> section.topics }
            ?.associate { topic -> topic.topicId to topic.estimatedHours }
            .orEmpty()
        return document.stages
            .flatMap { stage -> stage.sections }
            .flatMap { section -> section.topics }
            .mapNotNull { topic ->
                val hours = topic.estimatedHours?.takeIf { it > 0 } ?: return@mapNotNull null
                if (before[topic.topicId] != hours) topic.topicId to hours else null
            }
            .toMap()
    }

    // ------------------------------------------------------------- form edits

    fun updateDraft(transform: (ImportFormDraft) -> ImportFormDraft) {
        _state.update { current ->
            val draft = transform(current.draft)
            current.copy(
                draft = draft,
                dirty = current.dirty || draft != current.draft,
                promptDirty = current.prompt.isNotBlank() && draft != current.draft,
            )
        }
        persist(debounced = true)
    }

    fun addMaterialLinks(text: String) {
        val parsed = ImportFormDraft.parsePastedLinks(text)
        if (parsed.isEmpty()) {
            message("No usable links were found in that text.")
            return
        }
        val room = ImportFormDraft.MAX_MATERIAL_LINKS - _state.value.draft.materialLinks.size
        if (room <= 0) {
            message("The material list is full.")
            return
        }
        val added = minOf(parsed.size, room)
        updateDraft { draft ->
            draft.copy(
                materialLinks = draft.materialLinks + parsed.take(room).map { link ->
                    link.copy(type = link.type ?: ImportFormDraft.TYPE_REFERENCE)
                },
            )
        }
        message("Added $added material link${if (added == 1) "" else "s"}.")
    }

    fun updateMaterialLink(index: Int, link: MaterialLink) = updateDraft { draft ->
        if (index !in draft.materialLinks.indices) {
            draft
        } else {
            draft.copy(
                materialLinks = draft.materialLinks.toMutableList().also { it[index] = link },
            )
        }
    }

    fun removeMaterialLink(index: Int) = updateDraft { draft ->
        if (index !in draft.materialLinks.indices) {
            draft
        } else {
            draft.copy(
                materialLinks = draft.materialLinks.filterIndexed { i, _ -> i != index },
            )
        }
    }

    // ------------------------------------------------------------- prompt

    /** Builds the prompt for the current mode, replacing any previous one. */
    fun generatePrompt(force: Boolean = false) {
        val current = _state.value
        if (current.promptEditedNow() && !force) {
            _state.update { it.copy(message = "The prompt was edited. Regenerate it to pick up form changes.") }
            return
        }
        val draft = current.draft
        if (!draft.isValid()) {
            _state.update { it.copy(step = ImportStep.FORM, message = draft.errors().first()) }
            return
        }
        viewModelScope.launch {
            // The materials prompt must list the stored keys, and the snapshot
            // flow may not have a subscriber yet, so read it explicitly.
            val outline = if (current.mode == ImportMode.MATERIALS_ONLY) {
                repo.loadSnapshot(projectId)?.toExistingSyllabusOutline()
            } else {
                null
            }
            val prompt = runCatching {
                SyllabusPromptGenerator.buildFor(
                    current.mode,
                    draft.toRequest(current.mode, outline),
                )
            }.getOrElse { error ->
                _state.update { it.copy(message = error.message ?: "Could not build the prompt.") }
                return@launch
            }
            val template = SyllabusPromptGenerator.templateFor(current.mode)
            _state.update {
                it.copy(
                    step = ImportStep.PROMPT,
                    prompt = prompt,
                    promptDirty = false,
                    promptEditing = false,
                    promptTemplateId = template.id,
                    promptTemplateVersion = template.version,
                    summary = null,
                )
            }
            persist(debounced = false)
        }
    }

    /** The user typed into the prompt; regenerating now needs confirmation. */
    fun setPrompt(text: String) {
        _state.update {
            it.copy(prompt = text, promptDirty = false, promptEditing = true, dirty = true)
        }
        persist(debounced = true)
    }

    fun setPromptEditing(editing: Boolean) {
        _state.update { it.copy(promptEditing = editing) }
    }

    /**
     * The form's primary action: build the prompt the first time, and otherwise
     * just move on so the user can decide whether to regenerate.
     */
    fun continueFromForm() {
        val current = _state.value
        if (!current.draft.isValid()) {
            message(current.draft.errors().first())
            return
        }
        if (current.prompt.isBlank()) {
            generatePrompt()
        } else {
            _state.update {
                it.copy(
                    step = ImportStep.PROMPT,
                    promptDirty = it.promptDirty,
                )
            }
            persist(debounced = false)
        }
    }

    fun markPromptDirty() {
        _state.update { it.copy(promptDirty = true) }
    }

    // ------------------------------------------------------------- paste

    fun setRaw(text: String) {
        _state.update {
            if (text.isBlank()) {
                it.copy(
                    raw = text,
                    summary = null,
                    parseResult = null,
                    step = if (it.step == ImportStep.REVIEW) ImportStep.PASTE else it.step,
                )
            } else {
                it.copy(raw = text, summary = null, dirty = true)
            }
        }
        persist(debounced = true)
    }

    fun parse() {
        val text = _state.value.raw
        if (text.isBlank()) {
            _state.update {
                it.copy(
                    parseResult = SyllabusImportResult.Failure(
                        listOf(
                            SyllabusImportError(
                                "empty_input",
                                "$",
                                "Paste the AI response before parsing.",
                            ),
                        ),
                    ),
                )
            }
            return
        }
        viewModelScope.launch { parseRaw(text) }
    }

    private suspend fun parseRaw(text: String) {
        _state.update { it.copy(parsing = true) }
        val known = if (_state.value.mode == ImportMode.MATERIALS_ONLY) {
            repo.knownImportReferences(projectId).also { knownReferences = it }
        } else {
            null
        }
        val parsed = runCatching {
            withContext(Dispatchers.Default) {
                SyllabusImportParser.parse(text, ParseMode.LENIENT, known ?: com.preppilot.app.domain.syllabusimport.KnownImportReferences())
            }
        }.getOrElse { throwable ->
            SyllabusImportResult.Failure(
                listOf(
                    SyllabusImportError(
                        "parser_exception",
                        "$",
                        "The pasted text could not be parsed: ${throwable.message ?: "unexpected error"}",
                    ),
                ),
            )
        }
        _state.update {
            val success = parsed as? SyllabusImportResult.Success
            it.copy(
                parsing = false,
                parseResult = parsed,
                original = success?.document ?: it.original,
                issues = success?.let { result ->
                    SyllabusImportValidator.validate(result.document, knownReferences)
                }.orEmpty(),
                coverage = success?.let { result ->
                    ImportCoverage.check(it.draft.materialLinks, result.document)
                } ?: it.coverage,
                step = if (parsed is SyllabusImportResult.Success && it.step == ImportStep.PASTE) {
                    ImportStep.PASTE
                } else {
                    it.step
                },
            )
        }
        persist(debounced = false)
    }

    // ------------------------------------------------------------- review / commit

    fun goTo(step: ImportStep) {
        val current = _state.value
        if (step == ImportStep.REVIEW && current.document == null) {
            message("Parse a valid response before reviewing it.")
            return
        }
        _state.update { it.copy(step = step) }
        if (step == ImportStep.REVIEW) {
            viewModelScope.launch { refreshConflicts() }
        }
        persist(debounced = false)
    }

    fun nextFrom(step: ImportStep) {
        val next = when (step) {
            ImportStep.FORM -> ImportStep.PROMPT
            ImportStep.PROMPT -> ImportStep.PASTE
            ImportStep.PASTE -> ImportStep.REVIEW
            ImportStep.REVIEW -> ImportStep.DONE
            ImportStep.DONE -> ImportStep.DONE
        }
        goTo(next)
    }

    fun previousFrom(step: ImportStep) {
        val previous = when (step) {
            ImportStep.FORM -> ImportStep.FORM
            ImportStep.PROMPT -> ImportStep.FORM
            ImportStep.PASTE -> ImportStep.PROMPT
            ImportStep.REVIEW -> ImportStep.PASTE
            ImportStep.DONE -> ImportStep.REVIEW
        }
        if (previous != step) goTo(previous)
    }

    /** Quick edit from the read-only review: mutates the committed draft. */
    fun updateTopic(
        topicId: String,
        name: String,
        priority: Int,
        included: Boolean,
        estimatedHours: Double,
    ) {
        val current = _state.value.document ?: return
        if (name.isBlank()) {
            message("Topic name cannot be blank.")
            return
        }
        if (estimatedHours <= 0) {
            message("Estimated hours must be greater than zero.")
            return
        }
        val topic = current.allTopics().firstOrNull { it.topicId == topicId } ?: return
        val updated = SyllabusImportEditor.updateTopic(
            current,
            topic.copy(topicName = name.trim(), priority = priority, included = included),
        )
        _state.update {
            it.copy(parseResult = SyllabusImportResult.Success(updated))
        }
        _hoursOverrides.update { it + (topicId to estimatedHours) }
        persist(debounced = false)
    }

    // ------------------------------------------------------------- review edits

    /**
     * The single write path for the review screen. Every editor calls this, so
     * validation, persistence and the conflict list cannot drift from the
     * document the commit will use.
     */
    fun editDocument(
        structural: Boolean = false,
        estimatedHours: Pair<String, Double>? = null,
        transform: (com.preppilot.app.domain.syllabusimport.SyllabusImportDocument) ->
        com.preppilot.app.domain.syllabusimport.SyllabusImportDocument,
    ) {
        val success = _state.value.parseResult as? SyllabusImportResult.Success ?: return
        val updated = transform(success.document)
        if (updated === success.document) return
        _state.update {
            it.copy(
                parseResult = success.copy(document = updated),
                issues = SyllabusImportValidator.validate(updated, knownReferences),
                coverage = ImportCoverage.check(it.draft.materialLinks, updated),
                summary = null,
            )
        }
        estimatedHours?.let { (topicId, hours) ->
            _hoursOverrides.update { it + (topicId to hours) }
        }
        persist(debounced = true)
        if (structural) {
            viewModelScope.launch {
                // Conflicts depend on the incoming values, so recompute when the
                // user changes the draft rather than only when entering review.
                delay(300)
                refreshConflicts()
            }
        }
    }

    /** Restores one record from the document exactly as parsed. */
    fun resetToImported(path: String) {
        val original = _state.value.original ?: return
        editDocument(structural = true) { document ->
            SyllabusImportEditor.resetToOriginal(document, original, path)
        }
        message("Restored the imported version.")
    }

    suspend fun refreshConflicts() {
        val document = _state.value.document ?: return
        val snapshot = repo.loadSnapshot(projectId) ?: return
        val editedKeys = reviewEditedKeys(document)
        val plan = ImportMatcher.match(document, snapshot, editedKeys)
        val conflicts = ImportConflicts.compute(document, plan, snapshot)
        val preview = ImportPreviewEngine.compute(
            document = document,
            snapshot = snapshot,
            plan = plan,
            conflicts = conflicts,
            mode = _state.value.mode,
            includeNewTopics = _state.value.includeNewTopics,
            archiveMissing = _state.value.archiveMissing,
        )
        _state.update { it.copy(conflicts = conflicts, preview = preview) }
    }

    fun setArchiveMissing(value: Boolean) {
        _state.update { it.copy(archiveMissing = value) }
        viewModelScope.launch { refreshConflicts() }
    }

    /** Materials-only: opt in to AI-invented topics (off by default). */
    fun setIncludeNewTopics(value: Boolean) {
        _state.update { state ->
            val decisions = if (value) {
                state.decisions + (SETTING_INCLUDE_NEW_TOPICS to ConflictChoice.USE_INCOMING)
            } else {
                state.decisions - SETTING_INCLUDE_NEW_TOPICS
            }
            state.copy(decisions = decisions)
        }
        persist(debounced = true)
        viewModelScope.launch { refreshConflicts() }
    }

    /** Adds uncovered form links to the draft under a sensible existing parent. */
    fun addCoverageMaterials(items: List<MaterialCoverage> = _state.value.coverage.missing) {
        val document = _state.value.document ?: return
        viewModelScope.launch {
            // `snapshot` is a WhileSubscribed flow; load it directly when the
            // review screen is not currently collecting it.
            val snap = snapshot.value ?: repo.loadSnapshot(projectId)
            val parent = ImportCoverage.defaultParent(document, snap)
            if (parent == null) {
                message("Add a subject or topic before adding learning materials.")
                return@launch
            }
            val resources = ImportCoverage.missingAsResources(
                ImportCoverageReport(items),
                document.resources.map { it.resourceId }.toSet(),
                parent,
            )
            if (resources.isEmpty()) return@launch
            editDocument(structural = true) { current ->
                resources.fold(current) { acc, resource ->
                    SyllabusImportEditor.addResource(acc, resource)
                }
            }
            notify(
                if (resources.size == 1) {
                    "Added the missing material to the draft."
                } else {
                    "Added ${resources.size} missing materials to the draft."
                },
            )
        }
    }

    fun setDecision(key: String, choice: ConflictChoice) {
        _state.update { it.copy(decisions = it.decisions + (key to choice)) }
        persist(debounced = true)
    }

    fun setAllDecisions(choice: ConflictChoice) {
        val keys = _state.value.conflicts.map { it.decisionKey }
        if (keys.isEmpty()) return
        _state.update { state ->
            state.copy(decisions = state.decisions + keys.associateWith { choice })
        }
        persist(debounced = true)
    }

    fun clearDecisions() {
        _state.update { state ->
            state.copy(decisions = state.decisions.filterKeys { it.startsWith("@") })
        }
        persist(debounced = true)
    }

    /** Records the user changed in review, relative to the parsed original. */
    private fun reviewEditedKeys(
        document: com.preppilot.app.domain.syllabusimport.SyllabusImportDocument,
    ): Set<String> = com.preppilot.app.domain.syllabusimport.ImportDraftDiff.changedRecordKeys(
        document,
        _state.value.original,
    )

    /** Writes the syllabus and the materials in one transaction. */
    fun commit() {
        val current = _state.value
        // Flip the guard before dispatching; `viewModelScope.launch` may post to
        // Main, so a second tap could otherwise slip in first.
        if (current.committing || current.summary != null) return
        if (current.blockingIssues.isNotEmpty()) {
            message(
                "${current.blockingIssues.size} blocking issue(s) must be fixed " +
                    "before importing.",
            )
            return
        }
        val result = current.parseResult
        val document = current.document ?: run {
            message("Parse a valid response before importing.")
            return
        }
        if (result !is SyllabusImportResult.Success) return
        _state.update { it.copy(committing = true) }
        viewModelScope.launch {
            val options = ImportOptions(
                mode = current.mode,
                archiveMissing = current.mode == ImportMode.FULL_UPDATE && current.archiveMissing,
                regeneratePlan = null,
                decisions = current.decisions.filterKeys { !it.startsWith("@") },
                includeNewTopics = current.includeNewTopics,
                estimatedHoursByTopicKey = _hoursOverrides.value,
                reviewEditedKeys = reviewEditedKeys(document),
                sessionId = current.sessionId,
                promptTemplateId = current.promptTemplateId,
                promptTemplateVersion = current.promptTemplateVersion,
            )
            runCatching { repo.commitImport(projectId, document, options) }
                .onSuccess { summary ->
                    _state.update {
                        it.copy(
                            committing = false,
                            summary = summary,
                            step = ImportStep.DONE,
                            dirty = false,
                            message = if (summary.planError != null) {
                                "Imported, but the plan could not be regenerated: ${summary.planError}"
                            } else {
                                "Import complete."
                            },
                        )
                    }
                    bound = null
                    saveJob?.cancel()
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            committing = false,
                            message = error.message ?: "Could not import the syllabus.",
                        )
                    }
                }
        }
    }

    /** Screen-level feedback, e.g. "prompt copied". */
    fun notify(text: String) = message(text)

    fun clearMessage() {
        _state.update { it.copy(message = null) }
    }

    private fun message(text: String) {
        _state.update { it.copy(message = text) }
    }

    // ------------------------------------------------------------- persistence

    private fun persist(debounced: Boolean) {
        val session = bound ?: return
        val current = _state.value
        val updated = session.copy(
            mode = current.mode.name,
            step = current.step.name,
            examName = current.draft.examName.trim().ifBlank { null },
            examAuthority = current.draft.examAuthority.trim().ifBlank { null },
            postApplied = current.draft.postApplied.trim().ifBlank { null },
            examYear = current.draft.examYear.trim().ifBlank { null },
            stageName = current.draft.stageName.trim().ifBlank { null },
            examDate = current.draft.examDate?.trim()?.ifBlank { null },
            language = current.draft.language.trim().ifBlank { null },
            notificationUrl = current.draft.notificationUrl.trim().ifBlank { null },
            materialLinksJson = ImportFormDraft.encodeLinksJson(current.draft.materialLinks),
            additionalInstructions = current.draft.additionalInstructions
                .trim()
                .ifBlank { null },
            officialSourceAvailable = current.draft.officialSourceAvailable,
            hasNotificationText = current.draft.hasNotificationText,
            notificationText = current.draft.notificationText.trim().ifBlank { null },
            promptTemplateId = current.promptTemplateId,
            promptTemplateVersion = current.promptTemplateVersion,
            generatedPrompt = current.prompt.ifBlank { null },
            rawResponse = current.raw.ifBlank { null },
            documentJson = if (current.raw.isBlank()) {
                null
            } else {
                current.document?.let { SyllabusImportSerializer.toJson(it) }
                    ?: session.documentJson
            },
            originalDocumentJson = current.original?.let { SyllabusImportSerializer.toJson(it) }
                ?: session.originalDocumentJson,
            decisionsJson = encodeDecisions(current.decisions),
            updatedAt = System.currentTimeMillis(),
        )
        bound = updated
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            if (debounced) delay(SAVE_DEBOUNCE_MS)
            repo.saveImportSession(updated)
        }
    }

    private fun encodeDecisions(decisions: Map<String, ConflictChoice>): String? {
        if (decisions.isEmpty()) return null
        return org.json.JSONObject().apply {
            decisions.forEach { (key, value) -> put(key, value.name) }
        }.toString()
    }

    private fun decodeDecisions(json: String?): Map<String, ConflictChoice> {
        if (json.isNullOrBlank()) return emptyMap()
        val objectValue = runCatching { org.json.JSONObject(json) }.getOrNull() ?: return emptyMap()
        return buildMap {
            objectValue.keys().forEach { key ->
                runCatching { ConflictChoice.valueOf(objectValue.getString(key)) }
                    .getOrNull()
                    ?.let { put(key, it) }
            }
        }
    }

    private companion object {
        const val SAVE_DEBOUNCE_MS = 400L
    }
}

private fun ImportWizardUiState.promptEditedNow(): Boolean =
    prompt.isNotBlank() && (promptDirty || promptEditing)

private fun com.preppilot.app.domain.syllabusimport.SyllabusImportDocument.allTopics():
    List<SyllabusTopic> = stages.flatMap { stage ->
    stage.sections.flatMap { section -> section.topics }
}

private fun ImportSessionEntity.toDraft(): ImportFormDraft = ImportFormDraft(
    examName = examName.orEmpty(),
    examAuthority = examAuthority.orEmpty(),
    postApplied = postApplied.orEmpty(),
    examYear = examYear.orEmpty(),
    stageName = stageName.orEmpty(),
    examDate = examDate,
    language = language?.ifBlank { null } ?: "English",
    notificationUrl = notificationUrl.orEmpty(),
    officialSourceAvailable = officialSourceAvailable,
    hasNotificationText = hasNotificationText,
    notificationText = notificationText.orEmpty(),
    materialLinks = ImportFormDraft.decodeLinksJson(materialLinksJson),
    additionalInstructions = additionalInstructions.orEmpty(),
)
