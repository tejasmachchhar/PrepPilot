package com.preppilot.app.domain.syllabusimport

/**
 * Pure field-level merge rules shared by the commit engine and the conflict
 * panel (P5).
 *
 * Precedence, highest first:
 * 1. an explicit user decision for this field (`USE_INCOMING` / `KEEP_CURRENT`);
 * 2. a blank/missing incoming value never wipes the stored value;
 * 3. a field the user has edited is kept;
 * 4. a `MANUAL` record only has blank fields filled in;
 * 5. an `IMPORTED` record that is not user-edited accepts the incoming value.
 */
object FieldMergePolicy {

    const val MANUAL = "MANUAL"
    const val IMPORTED = "IMPORTED"

    fun isBlank(value: Any?): Boolean = when (value) {
        null -> true
        is String -> value.isBlank()
        is Collection<*> -> value.isEmpty()
        else -> false
    }

    fun decisionKey(recordType: String, importedKey: String, field: String): String =
        "$recordType:$importedKey:$field"

    /**
     * Whether the incoming value should replace the stored value.
     *
     * [current] and [incoming] are only compared for blankness here; callers
     * decide whether a non-blank value is actually different.
     */
    fun useIncoming(
        recordType: String,
        importedKey: String,
        field: String,
        current: Any?,
        incoming: Any?,
        userEditedFields: String?,
        origin: String?,
        decisions: Map<String, ConflictChoice> = emptyMap(),
    ): Boolean {
        if (isBlank(incoming)) return false

        when (decisions[decisionKey(recordType, importedKey, field)]) {
            ConflictChoice.USE_INCOMING -> return true
            ConflictChoice.KEEP_CURRENT -> return false
            null -> Unit
        }

        if (UserEditTracker.contains(userEditedFields, field)) return false

        if (origin.equals(MANUAL, ignoreCase = true)) {
            return isBlank(current)
        }
        return true
    }

    /** Default choice shown in the review conflict panel. */
    fun defaultChoice(
        current: Any?,
        incoming: Any?,
        userEditedFields: String?,
        field: String,
        origin: String?,
    ): ConflictChoice {
        if (isBlank(incoming)) return ConflictChoice.KEEP_CURRENT
        if (UserEditTracker.contains(userEditedFields, field)) return ConflictChoice.KEEP_CURRENT
        if (origin.equals(MANUAL, ignoreCase = true) && !isBlank(current)) {
            return ConflictChoice.KEEP_CURRENT
        }
        return ConflictChoice.USE_INCOMING
    }
}
