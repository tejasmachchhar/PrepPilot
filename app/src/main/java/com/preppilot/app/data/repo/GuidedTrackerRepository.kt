package com.preppilot.app.data.repo

import com.preppilot.app.data.db.GuidedDayProgressEntity
import com.preppilot.app.data.db.GuidedMockResultEntity
import com.preppilot.app.data.db.GuidedPlanEntity
import com.preppilot.app.data.db.GuidedRevisionCompletionEntity
import com.preppilot.app.data.db.StudySessionEntity
import com.preppilot.app.data.db.SubjectEntity
import com.preppilot.app.data.db.TopicEntity
import com.preppilot.app.domain.aiplan.GuidedMockCounts
import com.preppilot.app.domain.aiplan.GuidedRevisionStatus
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

enum class GuidedPracticePart { TECHNICAL, PART_A }

data class GuidedPracticeTarget(
    val subjectId: Long,
    val topicId: Long,
    val topicName: String,
    val created: Boolean,
)

data class GuidedMockResultInput(
    val partACounts: GuidedMockCounts? = null,
    val partBCounts: GuidedMockCounts? = null,
    val partAMarks: Double? = null,
    val partBMarks: Double? = null,
    val takenOn: LocalDate,
    val notes: String = "",
)

/** Narrow seam for the tracker ViewModel and instrumentation/unit tests. */
interface GuidedTrackerRepository {
    fun observeGuidedPlan(projectId: Long): Flow<GuidedPlanEntity?>
    suspend fun guidedPlan(projectId: Long): GuidedPlanEntity?
    fun observeGuidedDayProgress(projectId: Long): Flow<List<GuidedDayProgressEntity>>
    suspend fun guidedDayProgress(projectId: Long): List<GuidedDayProgressEntity>
    fun observeGuidedRevisionCompletions(projectId: Long): Flow<List<GuidedRevisionCompletionEntity>>
    suspend fun guidedRevisionCompletions(projectId: Long): List<GuidedRevisionCompletionEntity>
    fun observeGuidedMockResults(projectId: Long): Flow<List<GuidedMockResultEntity>>
    suspend fun guidedMockResults(projectId: Long): List<GuidedMockResultEntity>
    fun observeTopics(projectId: Long): Flow<List<TopicEntity>>
    fun observeSubjects(projectId: Long): Flow<List<SubjectEntity>>
    fun observeSessions(projectId: Long): Flow<List<StudySessionEntity>>

    suspend fun setGuidedTechnicalDone(
        projectId: Long,
        dayNumber: Int,
        done: Boolean,
        onDate: LocalDate,
    )

    suspend fun setGuidedPartADone(
        projectId: Long,
        dayNumber: Int,
        done: Boolean,
        onDate: LocalDate,
    )

    suspend fun setGuidedChecklistItem(
        projectId: Long,
        dayNumber: Int,
        index: Int,
        checked: Boolean,
        checklistSize: Int,
    )

    suspend fun markGuidedRevision(
        projectId: Long,
        sourceDayNumber: Int,
        cycleIndex: Int,
        status: GuidedRevisionStatus,
        onDate: LocalDate,
    )

    suspend fun clearGuidedRevision(projectId: Long, sourceDayNumber: Int, cycleIndex: Int)

    suspend fun resolveGuidedPracticeTarget(
        projectId: Long,
        dayNumber: Int,
        part: GuidedPracticePart,
    ): GuidedPracticeTarget

    suspend fun saveGuidedMockResult(
        projectId: Long,
        mockNumber: Int,
        input: GuidedMockResultInput,
    )

    suspend fun deleteGuidedMockResult(projectId: Long, mockNumber: Int)

    suspend fun logSession(session: NewSession): LogResult
}
