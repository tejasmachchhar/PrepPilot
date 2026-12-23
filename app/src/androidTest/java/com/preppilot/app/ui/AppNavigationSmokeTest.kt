package com.preppilot.app.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.printToString
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.preppilot.app.MainActivity
import com.preppilot.app.PrepPilotApp
import com.preppilot.app.data.repo.NewProjectDraft
import com.preppilot.app.domain.Dates
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Compose UI smoke tests against the real MainActivity and app database.
 *
 * A disposable project is created for each test and removed afterwards; any
 * project that already existed stays untouched and its selection is restored.
 */
@RunWith(AndroidJUnit4::class)
class AppNavigationSmokeTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private lateinit var app: PrepPilotApp
    private var projectId = 0L
    private var previousSelected: Long? = null

    @Before
    fun setUp() {
        runBlocking {
            app = ApplicationProvider.getApplicationContext()
            previousSelected = app.container.repository.selectedProjectId.first()
            projectId = app.container.repository.createProject(
                NewProjectDraft(
                    name = "Compose Smoke",
                    examName = "Compose Smoke Exam",
                    startDate = Dates.today(),
                    endDate = Dates.today().plusDays(120),
                    onboardingStep = 7,
                ),
            )
        }
    }

    @After
    fun tearDown() {
        runBlocking {
            if (projectId > 0L) app.container.repository.deleteProject(projectId)
            previousSelected?.let { app.container.repository.setSelectedProject(it) }
        }
    }

    private fun waitForTab() {
        rule.waitUntil(timeoutMillis = 15_000) {
            rule.onAllNodes(hasText("Home") and isSelectable()).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /** Makes sure the disposable project is the selected project on Home. */
    private fun selectTestProject() {
        waitForTab()
        runBlocking { app.container.repository.setSelectedProject(projectId) }
        try {
            rule.waitUntil(timeoutMillis = 15_000) {
                rule.onAllNodesWithText("Compose Smoke").fetchSemanticsNodes().isNotEmpty()
            }
        } catch (e: Throwable) {
            android.util.Log.e("PrepUITest", rule.onRoot().printToString(maxDepth = 8))
            throw e
        }
    }

    private fun clickTab(label: String) {
        rule.onNode(hasText(label) and isSelectable()).performClick()
    }

    private fun waitForDescription(description: String) {
        try {
            rule.waitUntil(timeoutMillis = 15_000) {
                rule.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (e: Throwable) {
            android.util.Log.e("PrepUITest", rule.onRoot().printToString(maxDepth = 8))
            throw e
        }
        rule.onNodeWithContentDescription(description).assertIsDisplayed()
    }

    @Test
    fun bottomNavigationReachesAllTabs() {
        selectTestProject()

        clickTab("Planner")
        waitForDescription("Add a block")

        clickTab("Study")
        waitForDescription("Refresh today")

        clickTab("Syllabus")
        waitForDescription("Add to syllabus")

        clickTab("Insights")
        waitForDescription("Add mock test")

        clickTab("Home")
        waitForDescription("Settings")
    }

    @Test
    fun syllabusMenuOpensAiImportWizard() {
        selectTestProject()

        clickTab("Syllabus")
        waitForDescription("Add to syllabus")

        rule.onNodeWithContentDescription("Add to syllabus").performClick()
        rule.onNodeWithText("Import syllabus").performClick()

        rule.waitUntil(timeoutMillis = 15_000) {
            rule.onAllNodesWithContentDescription("Step 1 of 4, Exam details")
                .fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Everything stays on this phone").assertIsDisplayed()
        rule.onNodeWithText("Exam name *").assertExists()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Generate research prompt"))
        rule.onNodeWithText("Generate research prompt").assertIsDisplayed()
    }
}
