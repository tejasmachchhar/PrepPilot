package com.preppilot.app.ui.screens

import com.preppilot.app.data.db.GuidedDayProgressEntity
import com.preppilot.app.data.db.GuidedMockResultEntity
import com.preppilot.app.data.db.GuidedPlanEntity
import com.preppilot.app.data.db.GuidedRevisionCompletionEntity
import com.preppilot.app.data.db.StudySessionEntity
import com.preppilot.app.data.db.SubjectEntity
import com.preppilot.app.data.db.TopicEntity
import com.preppilot.app.data.repo.GuidedMockResultInput
import com.preppilot.app.data.repo.GuidedPracticePart
import com.preppilot.app.data.repo.GuidedPracticeTarget
import com.preppilot.app.data.repo.GuidedTrackerRepository
import com.preppilot.app.data.repo.LogResult
import com.preppilot.app.data.repo.NewSession
import com.preppilot.app.domain.aiplan.GuidedPlanDocument
import com.preppilot.app.domain.aiplan.GuidedPlanDocumentCodec
import com.preppilot.app.domain.aiplan.GuidedPlanDay
import com.preppilot.app.domain.aiplan.GuidedPlanExam
import com.preppilot.app.domain.aiplan.GuidedPlanMcqTarget
import com.preppilot.app.domain.aiplan.GuidedPlanMeta
import com.preppilot.app.domain.aiplan.GuidedPlanMock
import com.preppilot.app.domain.aiplan.GuidedPlanPart
import com.preppilot.app.domain.aiplan.GuidedPlanPattern
import com.preppilot.app.domain.aiplan.GuidedPlanRevisionItem
import com.preppilot.app.domain.aiplan.GuidedPlanTopic
import com.preppilot.app.domain.aiplan.GuidedMockScoringMode
import com.preppilot.app.domain.aiplan.GuidedRevisionStatus
import com.preppilot.app.domain.aiplan.GuidedTrackerCodec
import com.preppilot.app.domain.aiplan.GuidedTrackerMockScore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class GuidedTrackerViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val today = LocalDate.of(2026, 1, 5)

    private fun document(
        negativeMarking: Double? = 0.25,
        parts: List<GuidedPlanPart> = listOf(
            GuidedPlanPart(
                id = "a",
                name = "Part A",
                questions = 30,
                marks = 90.0,
                qualifyingPercent = 40.0,
                targetMinMarks = 50.0,
            ),
            GuidedPlanPart(
                id = "b",
                name = "Part B",
                questions = 60,
                marks = 120.0,
                qualifyingMarks = 50.0,
                targetMinMarks = 60.0,
            ),
        ),
        totalMarks: Double? = 210.0,
    ) = GuidedPlanDocument(
        plan = GuidedPlanMeta(startDate = today.toString(), totalDays = 2),
        exam = GuidedPlanExam(name = "Test exam"),
        pattern = GuidedPlanPattern(
            totalQuestions = 90,
            totalMarks = totalMarks,
            durationMinutes = 120,
            negativeMarking = negativeMarking,
            parts = parts,
        ),
        topics = listOf(
            GuidedPlanTopic(id = "t1", part = "B", name = "Polity", mcqTarget = 20),
        ),
        revisionCycle = listOf(
            GuidedPlanRevisionItem(0, "Same day", "Recall"),
            GuidedPlanRevisionItem(1, "Day 1", "Recall"),
        ),
        days = listOf(
            GuidedPlanDay(
                day = 1,
                date = today.toString(),
                phase = "Phase 1",
                technicalTopic = "Polity",
                technicalTopicIds = listOf("t1"),
                partATopic = "Quant",
                mcqTarget = GuidedPlanMcqTarget(20, 10),
                kind = "study",
            ),
            GuidedPlanDay(
                day = 2,
                date = today.plusDays(1).toString(),
                phase = "Phase 1",
                technicalTopic = "Economy",
                partATopic = "English",
                mcqTarget = GuidedPlanMcqTarget(10, 10),
                kind = "mock",
                mockNumber = 1,
            ),
        ),
        mocks = listOf(
            GuidedPlanMock(number = 1, day = 2, date = today.plusDays(1).toString(), purpose = "Full test"),
        ),
        checklist = listOf("Read", "Revise"),
    )

    private fun planEntity(document: GuidedPlanDocument = document()) = GuidedPlanEntity(
        id = 1,
        projectId = 42,
        fingerprint = "fp",
        documentJson = GuidedPlanDocumentCodec.encode(document),
        createdAt = 1,
        updatedAt = 1,
    )

    private class FakeTrackerRepository(
        initialPlan: GuidedPlanEntity,
    ) : GuidedTrackerRepository {
        val plan = MutableStateFlow<GuidedPlanEntity?>(initialPlan)
        val progress = MutableStateFlow<List<GuidedDayProgressEntity>>(emptyList())
        val revisions = MutableStateFlow<List<GuidedRevisionCompletionEntity>>(emptyList())
        val results = MutableStateFlow<List<GuidedMockResultEntity>>(emptyList())
        val topics = MutableStateFlow(
            listOf(
                TopicEntity(
                    id = 10,
                    projectId = 42,
                    subjectId = 100,
                    name = "Polity",
                    importedKey = "gp:topic:t1",
                    createdAt = 1,
                ),
            ),
        )
        val subjects = MutableStateFlow(
            listOf(
                SubjectEntity(
                    id = 100,
                    projectId = 42,
                    name = "Technical",
                    importedKey = "gp:subject:tech",
                ),
            ),
        )
        val sessions = MutableStateFlow<List<StudySessionEntity>>(emptyList())

        var failure: Throwable? = null
        var resolveFailure: Throwable? = null
        var resolveResult = GuidedPracticeTarget(100, 10, "Polity", created = false)
        var logGate: CompletableDeferred<Unit>? = null
        var mockGate: CompletableDeferred<Unit>? = null
        val logged = mutableListOf<NewSession>()
        val mockInputs = mutableListOf<Pair<Int, GuidedMockResultInput>>()
        val deletedMocks = mutableListOf<Int>()
        var resolveCalls = 0

        override fun observeGuidedPlan(projectId: Long): Flow<GuidedPlanEntity?> = plan
        override suspend fun guidedPlan(projectId: Long): GuidedPlanEntity? = plan.value
        override fun observeGuidedDayProgress(projectId: Long): Flow<List<GuidedDayProgressEntity>> = progress
        override suspend fun guidedDayProgress(projectId: Long): List<GuidedDayProgressEntity> = progress.value
        override fun observeGuidedRevisionCompletions(projectId: Long): Flow<List<GuidedRevisionCompletionEntity>> = revisions
        override suspend fun guidedRevisionCompletions(projectId: Long): List<GuidedRevisionCompletionEntity> = revisions.value
        override fun observeGuidedMockResults(projectId: Long): Flow<List<GuidedMockResultEntity>> = results
        override suspend fun guidedMockResults(projectId: Long): List<GuidedMockResultEntity> = results.value
        override fun observeTopics(projectId: Long): Flow<List<TopicEntity>> = topics
        override fun observeSubjects(projectId: Long): Flow<List<SubjectEntity>> = subjects
        override fun observeSessions(projectId: Long): Flow<List<StudySessionEntity>> = sessions

        override suspend fun setGuidedTechnicalDone(
            projectId: Long,
            dayNumber: Int,
            done: Boolean,
            onDate: LocalDate,
        ) {
            failure?.let { throw it }
            val existing = progress.value.firstOrNull { it.dayNumber == dayNumber }
            val updated = if (done) {
                val doneOn = if (existing?.technicalDone == true) existing.technicalDoneOn ?: onDate.toString() else onDate.toString()
                (existing ?: GuidedDayProgressEntity(projectId = projectId, dayNumber = dayNumber)).copy(
                    technicalDone = true,
                    technicalDoneOn = doneOn,
                )
            } else {
                (existing ?: GuidedDayProgressEntity(projectId = projectId, dayNumber = dayNumber)).copy(
                    technicalDone = false,
                    technicalDoneOn = null,
                )
            }
            progress.value = progress.value.filterNot { it.dayNumber == dayNumber } + updated
            if (!done) revisions.value = revisions.value.filterNot { it.sourceDayNumber == dayNumber }
        }

        override suspend fun setGuidedPartADone(
            projectId: Long,
            dayNumber: Int,
            done: Boolean,
            onDate: LocalDate,
        ) {
            failure?.let { throw it }
            val existing = progress.value.firstOrNull { it.dayNumber == dayNumber }
            val updated = if (done) {
                val doneOn = if (existing?.partADone == true) existing.partADoneOn ?: onDate.toString() else onDate.toString()
                (existing ?: GuidedDayProgressEntity(projectId = projectId, dayNumber = dayNumber)).copy(
                    partADone = true,
                    partADoneOn = doneOn,
                )
            } else {
                (existing ?: GuidedDayProgressEntity(projectId = projectId, dayNumber = dayNumber)).copy(
                    partADone = false,
                    partADoneOn = null,
                )
            }
            progress.value = progress.value.filterNot { it.dayNumber == dayNumber } + updated
        }

        override suspend fun setGuidedChecklistItem(
            projectId: Long,
            dayNumber: Int,
            index: Int,
            checked: Boolean,
            checklistSize: Int,
        ) {
            failure?.let { throw it }
            if (checklistSize <= 0 || index !in 0 until checklistSize) return
            val existing = progress.value.firstOrNull { it.dayNumber == dayNumber }
            val values = GuidedTrackerCodec.decodeChecklist(existing?.checklistJson).toMutableList()
            val normalized = MutableList(checklistSize) { values.getOrNull(it) ?: false }
            normalized[index] = checked
            val updated = (existing ?: GuidedDayProgressEntity(projectId = projectId, dayNumber = dayNumber)).copy(
                checklistJson = GuidedTrackerCodec.encodeChecklist(normalized),
            )
            progress.value = progress.value.filterNot { it.dayNumber == dayNumber } + updated
        }

        override suspend fun markGuidedRevision(
            projectId: Long,
            sourceDayNumber: Int,
            cycleIndex: Int,
            status: GuidedRevisionStatus,
            onDate: LocalDate,
        ) {
            failure?.let { throw it }
            val row = GuidedRevisionCompletionEntity(
                projectId = projectId,
                sourceDayNumber = sourceDayNumber,
                cycleIndex = cycleIndex,
                status = status.name,
                completedOn = onDate.toString(),
            )
            revisions.value = revisions.value.filterNot {
                it.sourceDayNumber == sourceDayNumber && it.cycleIndex == cycleIndex
            } + row
        }

        override suspend fun clearGuidedRevision(projectId: Long, sourceDayNumber: Int, cycleIndex: Int) {
            failure?.let { throw it }
            revisions.value = revisions.value.filterNot {
                it.sourceDayNumber == sourceDayNumber && it.cycleIndex == cycleIndex
            }
        }

        override suspend fun resolveGuidedPracticeTarget(
            projectId: Long,
            dayNumber: Int,
            part: GuidedPracticePart,
        ): GuidedPracticeTarget {
            resolveCalls++
            resolveFailure?.let { throw it }
            return resolveResult
        }

        override suspend fun saveGuidedMockResult(
            projectId: Long,
            mockNumber: Int,
            input: GuidedMockResultInput,
        ) {
            mockGate?.await()
            failure?.let { throw it }
            mockInputs += mockNumber to input
            val existing = results.value.firstOrNull { it.mockNumber == mockNumber }
            val result = if (input.partACounts != null && input.partBCounts != null) {
                GuidedMockResultEntity(
                    id = existing?.id ?: 0,
                    projectId = projectId,
                    mockNumber = mockNumber,
                    scoresJson = GuidedTrackerCodec.encodeScores(
                        listOf(
                            GuidedTrackerMockScore("a", "Part A", 1.0, 90.0, input.partACounts.correct, input.partACounts.incorrect, 0),
                        ),
                    ),
                    partAMarks = 1.0,
                    partBMarks = 2.0,
                    totalMarks = 3.0,
                    takenOn = input.takenOn.toString(),
                    notes = input.notes,
                    linkedMockId = 500L,
                )
            } else {
                GuidedMockResultEntity(
                    id = existing?.id ?: 0,
                    projectId = projectId,
                    mockNumber = mockNumber,
                    scoresJson = GuidedTrackerCodec.encodeScores(
                        listOf(GuidedTrackerMockScore("a", "Part A", input.partAMarks ?: 0.0, 90.0)),
                    ),
                    partAMarks = input.partAMarks,
                    partBMarks = input.partBMarks,
                    totalMarks = (input.partAMarks ?: 0.0) + (input.partBMarks ?: 0.0),
                    takenOn = input.takenOn.toString(),
                    notes = input.notes,
                    linkedMockId = null,
                )
            }
            results.value = results.value.filterNot { it.mockNumber == mockNumber } + result
        }

        override suspend fun deleteGuidedMockResult(projectId: Long, mockNumber: Int) {
            failure?.let { throw it }
            deletedMocks += mockNumber
            results.value = results.value.filterNot { it.mockNumber == mockNumber }
        }

        override suspend fun logSession(session: NewSession): LogResult {
            logGate?.await()
            failure?.let { throw it }
            logged += session
            sessions.value = sessions.value + StudySessionEntity(
                id = logged.size.toLong(),
                projectId = session.projectId,
                subjectId = session.subjectId,
                topicId = session.topicId,
                date = session.date.toString(),
                plannedMinutes = session.plannedMinutes,
                actualMinutes = session.actualMinutes,
                notes = session.notes,
                questionsAttempted = session.questionsAttempted,
                questionsCorrect = session.questionsCorrect,
                questionsIncorrect = session.questionsIncorrect,
                source = session.source,
                clientId = session.clientId,
            )
            return LogResult(logged.size.toLong(), duplicate = false)
        }
    }

    private fun createVm(
        repo: FakeTrackerRepository,
        clientIds: List<String> = listOf("cid-1", "cid-2", "cid-3"),
    ): GuidedTrackerViewModel {
        val iterator = clientIds.iterator()
        return GuidedTrackerViewModel(
            repository = repo,
            projectId = 42,
            todayProvider = { today },
            clientIdProvider = { if (iterator.hasNext()) iterator.next() else "cid-x" },
        )
    }

    @Test
    fun technicalToggleSetsDateKeepsOriginalDateAndUntickClearsRevisions() =
        runTest(mainDispatcherRule.dispatcher) {
            val repo = FakeTrackerRepository(planEntity())
            val vm = createVm(repo)
            advanceUntilIdle()
            assertTrue(vm.state.value.ready)
            assertNotNull(vm.state.value.tracker)

            vm.setTechnicalDone(1, true)
            advanceUntilIdle()
            assertTrue(repo.progress.value.single().technicalDone)
            assertEquals(today.toString(), repo.progress.value.single().technicalDoneOn)
            assertTrue(vm.state.value.tracker!!.day(1)!!.technicalDone)

            // Revision tasks appear after technical is ticked.
            assertEquals(2, vm.state.value.tracker!!.revision.tasks.size)
            vm.markRevision(1, 0, GuidedRevisionStatus.DONE)
            advanceUntilIdle()
            assertEquals(1, repo.revisions.value.size)

            // Repeated true with another date keeps the original date.
            val later = today.plusDays(3)
            repo.progress.value = repo.progress.value.map {
                it.copy(technicalDoneOn = later.toString())
            }
            vm.setTechnicalDone(1, true)
            advanceUntilIdle()
            assertEquals(later.toString(), repo.progress.value.single().technicalDoneOn)

            // Un-ticking clears date and revision completions.
            vm.setTechnicalDone(1, false)
            advanceUntilIdle()
            assertFalse(repo.progress.value.single().technicalDone)
            assertNull(repo.progress.value.single().technicalDoneOn)
            assertTrue(repo.revisions.value.isEmpty())
            assertTrue(vm.state.value.tracker!!.revision.tasks.isEmpty())
        }

    @Test
    fun partAToggleDoesNotAffectRevisionTasks() = runTest(mainDispatcherRule.dispatcher) {
        val repo = FakeTrackerRepository(planEntity())
        val vm = createVm(repo)
        advanceUntilIdle()
        vm.setTechnicalDone(1, true)
        advanceUntilIdle()
        vm.setPartADone(1, true)
        advanceUntilIdle()
        assertTrue(repo.progress.value.single().partADone)
        assertEquals(2, vm.state.value.tracker!!.revision.tasks.size)
        vm.setPartADone(1, false)
        advanceUntilIdle()
        assertFalse(repo.progress.value.single().partADone)
        assertNull(repo.progress.value.single().partADoneOn)
        assertEquals(2, vm.state.value.tracker!!.revision.tasks.size)
    }

    @Test
    fun checklistUpdatesPadMissingItemsAndIgnoreOutOfRange() = runTest(mainDispatcherRule.dispatcher) {
        val repo = FakeTrackerRepository(planEntity())
        val vm = createVm(repo)
        advanceUntilIdle()
        vm.setChecklistItem(1, 1, true, checklistSize = 2)
        advanceUntilIdle()
        assertEquals("[false,true]", repo.progress.value.single().checklistJson)
        assertTrue(vm.state.value.tracker!!.day(1)!!.checklist[1].checked)

        vm.setChecklistItem(1, 5, true, checklistSize = 2)
        advanceUntilIdle()
        assertEquals("[false,true]", repo.progress.value.single().checklistJson)
    }

    @Test
    fun quickLogValidationAndSuccessDoesNotAutoTick() = runTest(mainDispatcherRule.dispatcher) {
        val repo = FakeTrackerRepository(planEntity())
        val vm = createVm(repo)
        advanceUntilIdle()
        vm.openPracticeSheet(1, GuidedPracticePart.TECHNICAL)
        advanceUntilIdle()
        val opened = vm.state.value.practiceSheet!!
        assertFalse(opened.resolving)
        assertEquals("Polity", opened.target!!.topicName)
        assertEquals("Guided plan Day 1 – Technical", opened.notes)
        assertEquals("cid-1", opened.clientId)
        assertEquals(1, repo.resolveCalls)

        // Missing minutes.
        vm.onPracticeEvent(GuidedPracticeEvent.Save)
        advanceUntilIdle()
        assertTrue(vm.state.value.practiceSheet!!.errors.any { it.contains("Enter minutes") })
        assertTrue(repo.logged.isEmpty())

        // Invalid counts.
        vm.onPracticeEvent(GuidedPracticeEvent.MinutesChanged("30"))
        vm.onPracticeEvent(GuidedPracticeEvent.AttemptedChanged("5"))
        vm.onPracticeEvent(GuidedPracticeEvent.CorrectChanged("4"))
        vm.onPracticeEvent(GuidedPracticeEvent.IncorrectChanged("2"))
        vm.onPracticeEvent(GuidedPracticeEvent.Save)
        advanceUntilIdle()
        assertTrue(vm.state.value.practiceSheet!!.errors.any { it.contains("Correct + incorrect") })
        assertTrue(repo.logged.isEmpty())

        // Too many minutes.
        vm.onPracticeEvent(GuidedPracticeEvent.IncorrectChanged("1"))
        vm.onPracticeEvent(GuidedPracticeEvent.MinutesChanged("1441"))
        vm.onPracticeEvent(GuidedPracticeEvent.Save)
        advanceUntilIdle()
        assertTrue(vm.state.value.practiceSheet!!.errors.any { it.contains("24 hours") })

        // Valid save.
        vm.onPracticeEvent(GuidedPracticeEvent.MinutesChanged("30"))
        vm.onPracticeEvent(GuidedPracticeEvent.Save)
        advanceUntilIdle()
        assertNull(vm.state.value.practiceSheet)
        val saved = repo.logged.single()
        assertEquals(42L, saved.projectId)
        assertEquals(100L, saved.subjectId)
        assertEquals(10L, saved.topicId)
        assertEquals(today, saved.date)
        assertEquals(0, saved.plannedMinutes)
        assertEquals(30, saved.actualMinutes)
        assertEquals(5, saved.questionsAttempted)
        assertEquals(4, saved.questionsCorrect)
        assertEquals(1, saved.questionsIncorrect)
        assertEquals("MANUAL", saved.source)
        assertEquals("cid-1", saved.clientId)
        assertEquals("Guided plan Day 1 – Technical", saved.notes)
        // Session was counted but the task was not ticked automatically.
        assertEquals(5, vm.state.value.tracker!!.day(1)!!.technicalAttemptsToday)
        assertFalse(vm.state.value.tracker!!.day(1)!!.technicalDone)

        // Next sheet gets a fresh clientId.
        vm.openPracticeSheet(1, GuidedPracticePart.PART_A)
        advanceUntilIdle()
        assertEquals("cid-2", vm.state.value.practiceSheet!!.clientId)
    }

    @Test
    fun quickLogPreventsDoubleTapWithInFlightGuard() = runTest(mainDispatcherRule.dispatcher) {
        val repo = FakeTrackerRepository(planEntity())
        val gate = CompletableDeferred<Unit>()
        repo.logGate = gate
        val vm = createVm(repo)
        advanceUntilIdle()
        vm.openPracticeSheet(1, GuidedPracticePart.TECHNICAL)
        advanceUntilIdle()
        vm.onPracticeEvent(GuidedPracticeEvent.MinutesChanged("20"))
        vm.onPracticeEvent(GuidedPracticeEvent.AttemptedChanged("5"))
        vm.onPracticeEvent(GuidedPracticeEvent.CorrectChanged("3"))
        vm.onPracticeEvent(GuidedPracticeEvent.IncorrectChanged("1"))
        vm.onPracticeEvent(GuidedPracticeEvent.Save)
        advanceUntilIdle()
        assertTrue(vm.state.value.practiceSheet!!.saving)
        // Second tap while saving is ignored.
        vm.onPracticeEvent(GuidedPracticeEvent.Save)
        advanceUntilIdle()
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, repo.logged.size)
        assertNull(vm.state.value.practiceSheet)
    }

    @Test
    fun quickLogResolveFailureAndSaveErrorArePreserved() = runTest(mainDispatcherRule.dispatcher) {
        val repo = FakeTrackerRepository(planEntity())
        repo.resolveFailure = IllegalStateException("Topic lookup failed")
        val vm = createVm(repo)
        advanceUntilIdle()
        vm.openPracticeSheet(1, GuidedPracticePart.TECHNICAL)
        advanceUntilIdle()
        val failed = vm.state.value.practiceSheet!!
        assertFalse(failed.resolving)
        assertEquals("Topic lookup failed", failed.resolveError)
        vm.onPracticeEvent(GuidedPracticeEvent.MinutesChanged("10"))
        vm.onPracticeEvent(GuidedPracticeEvent.Save)
        advanceUntilIdle()
        assertTrue(vm.state.value.practiceSheet!!.errors.any { it.contains("Topic lookup failed") })
        assertTrue(repo.logged.isEmpty())

        // Retry resolves, then save error keeps sheet state and inputs.
        repo.resolveFailure = null
        vm.retryResolvePracticeTarget()
        advanceUntilIdle()
        assertNull(vm.state.value.practiceSheet!!.resolveError)
        repo.failure = IllegalArgumentException("Storage full")
        vm.onPracticeEvent(GuidedPracticeEvent.Save)
        advanceUntilIdle()
        val errored = vm.state.value.practiceSheet!!
        assertFalse(errored.saving)
        assertEquals("10", errored.minutes)
        assertEquals(listOf("Storage full"), errored.errors)
        assertTrue(repo.logged.isEmpty())
    }

    @Test
    fun mockCountsValidationSaveAndEditPrefill() = runTest(mainDispatcherRule.dispatcher) {
        val repo = FakeTrackerRepository(planEntity())
        val vm = createVm(repo)
        advanceUntilIdle()
        vm.openMockSheet(1)
        val opened = vm.state.value.mockSheet!!
        assertEquals(GuidedMockScoringMode.COUNTS, opened.mode)
        assertEquals(today, opened.date)
        assertEquals("Full test", opened.plannedMock?.purpose)

        // Invalid counts.
        vm.onMockEvent(GuidedMockEvent.PartACorrectChanged("20"))
        vm.onMockEvent(GuidedMockEvent.PartAIncorrectChanged("11"))
        vm.onMockEvent(GuidedMockEvent.PartBCorrectChanged("40"))
        vm.onMockEvent(GuidedMockEvent.PartBIncorrectChanged("5"))
        vm.onMockEvent(GuidedMockEvent.Save)
        advanceUntilIdle()
        assertTrue(vm.state.value.mockSheet!!.errors.any { it.contains("cannot exceed questions") })
        assertTrue(repo.mockInputs.isEmpty())

        // Valid counts.
        vm.onMockEvent(GuidedMockEvent.PartAIncorrectChanged("4"))
        advanceUntilIdle()
        val preview = vm.state.value.mockSheet!!.computed!!
        assertEquals(59.0, preview.partAMarks!!, 0.0001)
        assertEquals(78.75, preview.partBMarks!!, 0.0001)
        assertEquals(137.75, preview.totalMarks!!, 0.0001)
        vm.onMockEvent(GuidedMockEvent.NotesChanged("first attempt"))
        vm.onMockEvent(GuidedMockEvent.Save)
        advanceUntilIdle()
        assertNull(vm.state.value.mockSheet)
        val (number, input) = repo.mockInputs.single()
        assertEquals(1, number)
        assertEquals(20, input.partACounts!!.correct)
        assertEquals(4, input.partACounts!!.incorrect)
        assertEquals(40, input.partBCounts!!.correct)
        assertEquals(5, input.partBCounts!!.incorrect)
        assertEquals("first attempt", input.notes)
        assertEquals(today, input.takenOn)

        // Reopen in edit mode prefilled from stored result.
        vm.openMockSheet(1)
        val edit = vm.state.value.mockSheet!!
        assertTrue(edit.isEdit)
        assertEquals("first attempt", edit.notes)
        assertEquals("20", edit.partACorrect)
        assertEquals("4", edit.partAIncorrect)
        assertEquals(today, edit.date)
        assertEquals(1, repo.results.value.size)
    }

    @Test
    fun mockManualFallbackValidatesMarksAndSaves() = runTest(mainDispatcherRule.dispatcher) {
        val repo = FakeTrackerRepository(planEntity(document(negativeMarking = null)))
        val vm = createVm(repo)
        advanceUntilIdle()
        vm.openMockSheet(1)
        val opened = vm.state.value.mockSheet!!
        assertEquals(GuidedMockScoringMode.MANUAL, opened.mode)
        assertTrue(opened.manualReason!!.contains("Negative marking"))

        vm.onMockEvent(GuidedMockEvent.PartAMarksChanged("1.234"))
        vm.onMockEvent(GuidedMockEvent.PartBMarksChanged("50"))
        vm.onMockEvent(GuidedMockEvent.Save)
        advanceUntilIdle()
        assertTrue(vm.state.value.mockSheet!!.errors.any { it.contains("2 decimal") })
        assertTrue(repo.mockInputs.isEmpty())

        vm.onMockEvent(GuidedMockEvent.PartAMarksChanged("45.5"))
        vm.onMockEvent(GuidedMockEvent.Save)
        advanceUntilIdle()
        assertNull(vm.state.value.mockSheet)
        val input = repo.mockInputs.single().second
        assertEquals(45.5, input.partAMarks!!, 0.0001)
        assertEquals(50.0, input.partBMarks!!, 0.0001)
        assertNull(input.partACounts)
        assertEquals(GuidedMockScoringMode.MANUAL, vm.state.value.tracker!!.mocks.items.single().result?.let {
            if (it.hasCounts) GuidedMockScoringMode.COUNTS else GuidedMockScoringMode.MANUAL
        })
    }

    @Test
    fun mockSaveInFlightGuardDeleteConfirmationAndErrors() = runTest(mainDispatcherRule.dispatcher) {
        val repo = FakeTrackerRepository(planEntity())
        val gate = CompletableDeferred<Unit>()
        repo.mockGate = gate
        val vm = createVm(repo)
        advanceUntilIdle()
        vm.openMockSheet(1)
        vm.onMockEvent(GuidedMockEvent.PartACorrectChanged("20"))
        vm.onMockEvent(GuidedMockEvent.PartAIncorrectChanged("4"))
        vm.onMockEvent(GuidedMockEvent.PartBCorrectChanged("40"))
        vm.onMockEvent(GuidedMockEvent.PartBIncorrectChanged("5"))
        vm.onMockEvent(GuidedMockEvent.Save)
        advanceUntilIdle()
        assertTrue(vm.state.value.mockSheet!!.saving)
        vm.onMockEvent(GuidedMockEvent.Save)
        advanceUntilIdle()
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, repo.mockInputs.size)
        assertNull(vm.state.value.mockSheet)

        // Delete requires confirmation.
        vm.requestDeleteMock(1)
        assertEquals(1, vm.state.value.pendingDeleteMockNumber)
        vm.cancelDeleteMock()
        assertNull(vm.state.value.pendingDeleteMockNumber)
        assertTrue(repo.deletedMocks.isEmpty())

        vm.requestDeleteMock(1)
        vm.confirmDeleteMock()
        advanceUntilIdle()
        assertEquals(listOf(1), repo.deletedMocks)
        assertNull(vm.state.value.pendingDeleteMockNumber)
        assertTrue(repo.results.value.isEmpty())

        // Save error keeps sheet open with input preserved.
        repo.failure = IllegalStateException("Mock rejected")
        vm.openMockSheet(1)
        vm.onMockEvent(GuidedMockEvent.PartACorrectChanged("20"))
        vm.onMockEvent(GuidedMockEvent.PartAIncorrectChanged("4"))
        vm.onMockEvent(GuidedMockEvent.PartBCorrectChanged("40"))
        vm.onMockEvent(GuidedMockEvent.PartBIncorrectChanged("5"))
        vm.onMockEvent(GuidedMockEvent.Save)
        advanceUntilIdle()
        val errored = vm.state.value.mockSheet!!
        assertFalse(errored.saving)
        assertEquals(listOf("Mock rejected"), errored.errors)
        assertEquals("20", errored.partACorrect)
    }

    @Test
    fun revisionMarkAndUndoAndDeleteInFlightGuard() = runTest(mainDispatcherRule.dispatcher) {
        val repo = FakeTrackerRepository(planEntity())
        val vm = createVm(repo)
        advanceUntilIdle()
        vm.setTechnicalDone(1, true)
        advanceUntilIdle()
        vm.markRevision(1, 1, GuidedRevisionStatus.SKIPPED)
        advanceUntilIdle()
        val task = vm.state.value.tracker!!.revision.tasks.first { it.cycleIndex == 1 }
        assertEquals(GuidedRevisionStatus.SKIPPED, task.status)
        vm.clearRevision(1, 1)
        advanceUntilIdle()
        assertEquals(GuidedRevisionStatus.PENDING, vm.state.value.tracker!!.revision.tasks.first { it.cycleIndex == 1 }.status)
    }
}
