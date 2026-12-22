package com.preppilot.app.domain.syllabusimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FieldMergePolicyTest {

    private fun use(
        current: String?,
        incoming: String?,
        origin: String = FieldMergePolicy.IMPORTED,
        userEdited: String = "",
        decisions: Map<String, ConflictChoice> = emptyMap(),
    ) = FieldMergePolicy.useIncoming(
        recordType = ImportRecordTypes.TOPIC,
        importedKey = "topic-1",
        field = UserEditTracker.NAME,
        current = current,
        incoming = incoming,
        userEditedFields = userEdited,
        origin = origin,
        decisions = decisions,
    )

    @Test
    fun blankIncomingNeverWipesStoredValue() {
        assertFalse(use("Stored", null))
        assertFalse(use("Stored", ""))
        assertFalse(use("Stored", "   "))
    }

    @Test
    fun importedRecordAcceptsIncomingWhenNotUserEdited() {
        assertTrue(use("Stored", "Incoming"))
    }

    @Test
    fun userEditedFieldKeepsStoredValue() {
        assertFalse(use("Stored", "Incoming", userEdited = "name"))
    }

    @Test
    fun explicitUseIncomingOverridesUserEdit() {
        assertTrue(
            use(
                "Stored",
                "Incoming",
                userEdited = "name",
                decisions = mapOf(
                    "TOPIC:topic-1:name" to ConflictChoice.USE_INCOMING,
                ),
            ),
        )
    }

    @Test
    fun explicitKeepCurrentBlocksIncomingOnImportedRecord() {
        assertFalse(
            use(
                "Stored",
                "Incoming",
                decisions = mapOf(
                    "TOPIC:topic-1:name" to ConflictChoice.KEEP_CURRENT,
                ),
            ),
        )
    }

    @Test
    fun manualRecordOnlyHasBlankFieldsFilled() {
        assertFalse(use("Stored", "Incoming", origin = FieldMergePolicy.MANUAL))
        assertTrue(use("", "Incoming", origin = FieldMergePolicy.MANUAL))
        assertTrue(use(null, "Incoming", origin = FieldMergePolicy.MANUAL))
    }

    @Test
    fun defaultChoiceKeepsUserEditedOrManualValues() {
        assertEquals(
            ConflictChoice.KEEP_CURRENT,
            FieldMergePolicy.defaultChoice(
                current = "Stored",
                incoming = "Incoming",
                userEditedFields = "name",
                field = UserEditTracker.NAME,
                origin = FieldMergePolicy.IMPORTED,
            ),
        )
        assertEquals(
            ConflictChoice.KEEP_CURRENT,
            FieldMergePolicy.defaultChoice(
                current = "Stored",
                incoming = "Incoming",
                userEditedFields = "",
                field = UserEditTracker.NAME,
                origin = FieldMergePolicy.MANUAL,
            ),
        )
        assertEquals(
            ConflictChoice.USE_INCOMING,
            FieldMergePolicy.defaultChoice(
                current = "Stored",
                incoming = "Incoming",
                userEditedFields = "",
                field = UserEditTracker.NAME,
                origin = FieldMergePolicy.IMPORTED,
            ),
        )
        assertEquals(
            ConflictChoice.KEEP_CURRENT,
            FieldMergePolicy.defaultChoice(
                current = "Stored",
                incoming = null,
                userEditedFields = "",
                field = UserEditTracker.NAME,
                origin = FieldMergePolicy.IMPORTED,
            ),
        )
    }

    @Test
    fun decisionKeyIsStable() {
        assertEquals(
            "TOPIC:topic-1:name",
            FieldMergePolicy.decisionKey(ImportRecordTypes.TOPIC, "topic-1", UserEditTracker.NAME),
        )
    }
}
