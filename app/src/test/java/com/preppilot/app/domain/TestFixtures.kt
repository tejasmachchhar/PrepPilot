package com.preppilot.app.domain

import com.preppilot.app.data.db.AppSettingsEntity
import com.preppilot.app.data.db.ProjectEntity
import com.preppilot.app.data.db.SubjectEntity
import com.preppilot.app.data.db.TopicEntity
import java.time.LocalDate

/** Shared fixtures for the pure domain tests. */
object TestFixtures {

    const val PROJECT_ID = 1L
    val START: LocalDate = LocalDate.of(2026, 1, 5) // Monday
    val TODAY: LocalDate = LocalDate.of(2026, 1, 7)

    fun project(
        start: LocalDate = START,
        end: LocalDate = LocalDate.of(2026, 1, 18),
    ) = ProjectEntity(
        id = PROJECT_ID,
        name = "Test project",
        examName = "Test exam",
        startDate = Dates.format(start),
        endDate = Dates.format(end),
        createdAt = 0,
        updatedAt = 0,
    )

    fun subject(id: Long = 10L, name: String = "Subject") = SubjectEntity(
        id = id,
        projectId = PROJECT_ID,
        name = name,
        phaseId = null,
    )

    fun topic(
        id: Long = 100L,
        subjectId: Long = 10L,
        name: String = "Topic",
        estimatedHours: Double = 10.0,
        target: LocalDate? = null,
    ) = TopicEntity(
        id = id,
        projectId = PROJECT_ID,
        subjectId = subjectId,
        phaseId = null,
        name = name,
        estimatedHours = estimatedHours,
        targetCompletionDate = target?.let { Dates.format(it) },
        isActive = true,
    )

    fun settings(
        weekStartDay: Int = 1,
        learningRatio: Double = 0.6,
        revisionSharePct: Double = 35.0,
        utilization: Double = 0.85,
        buffer: Double = 0.12,
    ) = AppSettingsEntity(
        id = 1,
        weekStartDay = weekStartDay,
        learningRatio = learningRatio,
        revisionSharePct = revisionSharePct,
        planningUtilization = utilization,
        weeklyBufferPct = buffer,
    )
}
