package com.preppilot.app.performance

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.preppilot.app.data.db.ActivityTypeEntity
import com.preppilot.app.data.db.AppSettingsEntity
import com.preppilot.app.data.db.DailyPlanBlockEntity
import com.preppilot.app.data.db.MasteryStepEntity
import com.preppilot.app.data.db.MasteryTemplateEntity
import com.preppilot.app.data.db.ProjectEntity
import com.preppilot.app.data.db.StudyResourceEntity
import com.preppilot.app.data.db.StudySessionEntity
import com.preppilot.app.data.db.SubjectEntity
import com.preppilot.app.data.db.TopicEntity
import com.preppilot.app.data.db.TopicMasteryProgressEntity
import com.preppilot.app.domain.Dates
import com.preppilot.app.domain.ProgressEngine
import com.preppilot.app.domain.ProjectSnapshot
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.Locale

/**
 * On-device timing for the syllabus overview computation.
 *
 * This is a diagnostic benchmark: it asserts correctness of the output, never
 * a wall-clock threshold, and logs the measured median/min/max so debug and
 * release builds can be compared from logcat.
 */
@RunWith(AndroidJUnit4::class)
class ProgressOverviewBenchmarkTest {

    private fun snapshot(): ProjectSnapshot {
        val today = LocalDate.of(2026, 12, 19)
        val subjects = (1L..20L).map {
            SubjectEntity(id = it * 10, projectId = 1, name = "Subject $it", orderIndex = it.toInt())
        }
        val topics = buildList {
            var id = 100L
            for (subject in 1L..20L) {
                for (index in 1..10) {
                    add(
                        TopicEntity(
                            id = id,
                            projectId = 1,
                            subjectId = subject * 10,
                            name = "Topic ${subject}_$index",
                            estimatedHours = 12.0,
                            priority = (index % 3) + 1,
                            orderIndex = index,
                            createdAt = 1,
                        ),
                    )
                    id++
                }
            }
        }
        val sessions = buildList {
            var id = 1L
            for (topic in topics) {
                for (index in 0 until 20) {
                    val day = today.minusDays((index % 30).toLong())
                    add(
                        StudySessionEntity(
                            id = id++,
                            projectId = 1,
                            subjectId = topic.subjectId,
                            topicId = topic.id,
                            activityTypeId = (index % 4 + 1).toLong(),
                            date = Dates.format(day),
                            actualMinutes = 15 + (index % 4) * 10,
                            status = if (index % 9 == 0) "SKIPPED" else "COMPLETED",
                            clientId = "perf-session-$id",
                            createdAt = 1,
                        ),
                    )
                }
            }
        }
        val blocks = buildList {
            var id = 1L
            for (topic in topics) {
                for (index in 0 until 30) {
                    val day = today.plusDays((index - 15).toLong())
                    add(
                        DailyPlanBlockEntity(
                            id = id++,
                            projectId = 1,
                            date = Dates.format(day),
                            topicId = topic.id,
                            label = topic.name,
                            kind = if (index % 3 == 0) "PRACTICE" else "LEARNING",
                            plannedMinutes = 45,
                            status = if (day.isBefore(today)) "DONE" else "PENDING",
                            createdAt = 1,
                        ),
                    )
                }
            }
        }
        val resources = buildList {
            var id = 1L
            for (topic in topics) {
                for (index in 0..1) {
                    add(
                        StudyResourceEntity(
                            id = id++,
                            projectId = 1,
                            subjectId = topic.subjectId,
                            topicId = topic.id,
                            type = if (index == 0) "VIDEO" else "PDF",
                            title = "Resource $id",
                            totalUnits = if (index == 0) 180.0 else 40.0,
                            currentUnit = if (index == 0) 90.0 else 20.0,
                            createdAt = 1,
                        ),
                    )
                }
            }
        }
        val template = MasteryTemplateEntity(id = 1, name = "Default", isBuiltIn = true, isDefault = true)
        val steps = (1..5).map { MasteryStepEntity(id = it.toLong(), templateId = 1, name = "Step $it", orderIndex = it) }
        val masteryProgress = buildList {
            var id = 1L
            for (topic in topics) {
                for (step in steps) {
                    add(
                        TopicMasteryProgressEntity(
                            id = id++,
                            topicId = topic.id,
                            stepId = step.id,
                            status = if (step.id <= (topic.id % 5)) "DONE" else "NOT_STARTED",
                            updatedAt = 1,
                        ),
                    )
                }
            }
        }
        return ProjectSnapshot(
            project = ProjectEntity(
                id = 1,
                name = "Perf project",
                examName = "Perf exam",
                startDate = "2026-10-01",
                endDate = "2027-04-01",
                createdAt = 1,
                updatedAt = 1,
            ),
            subjects = subjects,
            topics = topics,
            resources = resources,
            blocks = blocks,
            sessions = sessions,
            templates = listOf(template),
            masterySteps = steps,
            masteryProgress = masteryProgress,
            activityTypes = listOf(
                ActivityTypeEntity(id = 1, name = "Learning", category = "LEARNING", isBuiltIn = true),
                ActivityTypeEntity(id = 2, name = "Practice", category = "PRACTICE", isBuiltIn = true),
                ActivityTypeEntity(id = 3, name = "Revision", category = "REVISION", isBuiltIn = true),
                ActivityTypeEntity(id = 4, name = "Other", category = "OTHER", isBuiltIn = true),
            ),
            settings = AppSettingsEntity(defaultMasteryTemplateId = 1),
        )
    }

    @Test
    fun measureOverviewOnLargeProject() {
        val snap = snapshot()
        repeat(10) { ProgressEngine.overview(snap, LocalDate.of(2026, 12, 19)) }
        val samples = LongArray(30)
        var overview: com.preppilot.app.domain.ProjectOverview? = null
        for (i in samples.indices) {
            val start = System.nanoTime()
            overview = ProgressEngine.overview(snap, LocalDate.of(2026, 12, 19))
            samples[i] = System.nanoTime() - start
        }
        samples.sort()
        val median = samples[samples.size / 2]
        val line = String.format(
            Locale.US,
            "PERF overview_ns median=%d min=%d max=%d topics=%d sessions=%d blocks=%d",
            median,
            samples.first(),
            samples.last(),
            snap.topics.size,
            snap.sessions.size,
            snap.blocks.size,
        )
        Log.i("PrepPilotPerf", line)
        println(line)
        assertEquals(200, overview!!.topicCount)
        assertEquals(20, overview.subjects.size)
    }
}
