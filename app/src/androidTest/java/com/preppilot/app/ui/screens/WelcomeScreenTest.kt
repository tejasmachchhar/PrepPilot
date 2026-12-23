package com.preppilot.app.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.preppilot.app.ui.theme.PrepPilotTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Compose UI smoke test for the first-run welcome screen: primary actions exist
 * and the AI onboarding dialog opens, cancels and submits.
 */
class WelcomeScreenTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun welcomeShowsPrimaryActionsAndAiDialog() {
        var started = false
        var restored = false
        var importedName: String? = null

        rule.setContent {
            PrepPilotTheme {
                WelcomeScreen(
                    onStartSetup = { started = true },
                    onRestoreBackup = { restored = true },
                    onImportWithAi = { name, _ -> importedName = name },
                )
            }
        }

        rule.onNodeWithText("Import my syllabus with AI").assertIsDisplayed()
        rule.onNodeWithText("Start guided setup").assertIsDisplayed()
        rule.onNodeWithText("Restore from a backup").assertIsDisplayed()

        rule.onNodeWithText("Start guided setup").performClick()
        rule.runOnIdle { assertTrue(started) }

        rule.onNodeWithText("Restore from a backup").performClick()
        rule.runOnIdle { assertTrue(restored) }

        rule.onNodeWithText("Import my syllabus with AI").performClick()
        rule.onNodeWithText("Create and import").assertIsDisplayed()
        rule.onNodeWithText("Exam name (optional)").assertIsDisplayed()

        rule.onNodeWithText("Cancel").performClick()
        rule.onNodeWithText("Create and import").assertDoesNotExist()
        rule.runOnIdle { assertFalse(importedName != null) }

        rule.onNodeWithText("Import my syllabus with AI").performClick()
        rule.onNodeWithText("Create and import").performClick()
        rule.runOnIdle { assertEquals("", importedName) }
    }
}
