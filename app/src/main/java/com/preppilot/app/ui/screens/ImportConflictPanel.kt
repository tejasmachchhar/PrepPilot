package com.preppilot.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.preppilot.app.domain.syllabusimport.ConflictChoice
import com.preppilot.app.domain.syllabusimport.ImportConflict
import com.preppilot.app.domain.syllabusimport.ImportRecordTypes
import com.preppilot.app.domain.syllabusimport.UserEditTracker

/**
 * Field-level conflict resolution for matched records.
 *
 * The default selection is [ImportConflict.defaultChoice], computed by the same
 * policy the commit engine uses. Choosing a radio only writes an override, so
 * untouched conflicts keep the safe default (never overwrite a user edit).
 */
@Composable
internal fun ImportConflictPanel(
    conflicts: List<ImportConflict>,
    decisions: Map<String, ConflictChoice>,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onDecision: (String, ConflictChoice) -> Unit,
    onKeepAll: () -> Unit,
    onUseAllIncoming: () -> Unit,
    onResetDefaults: () -> Unit,
) {
    val explicit = conflicts.count { decisions.containsKey(it.decisionKey) }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Conflicts with the saved syllabus",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "${conflicts.size} field(s) differ • $explicit set explicitly • " +
                            "the rest use the safe default",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onToggleExpanded) {
                    Icon(
                        if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(if (expanded) "Hide" else "Resolve")
                }
            }
            if (!expanded) return@Column

            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onKeepAll, modifier = Modifier.weight(1f)) {
                    Text("Keep all current")
                }
                OutlinedButton(onClick = onUseAllIncoming, modifier = Modifier.weight(1f)) {
                    Text("Use all incoming")
                }
            }
            TextButton(onClick = onResetDefaults) {
                Text("Use the default for every field")
            }
            Spacer(Modifier.height(4.dp))

            conflicts.groupBy { it.recordType to it.importedKey }.forEach { (record, fields) ->
                val first = fields.first()
                Text(
                    "${recordTypeLabel(first.recordType)} • ${first.recordLabel}",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                )
                Text(
                    "Key ${first.importedKey}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                fields.forEach { conflict ->
                    val choice = decisions[conflict.decisionKey] ?: conflict.defaultChoice
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                fieldLabel(conflict.fieldName),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f),
                            )
                            if (conflict.userEdited) {
                                Text(
                                    "edited by you",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        Text(
                            "Saved: ${conflict.currentValue ?: "(empty)"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "Incoming: ${conflict.incomingValue ?: "(empty)"}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = choice == ConflictChoice.KEEP_CURRENT,
                                onClick = {
                                    onDecision(conflict.decisionKey, ConflictChoice.KEEP_CURRENT)
                                },
                                label = { Text("Keep current") },
                            )
                            FilterChip(
                                selected = choice == ConflictChoice.USE_INCOMING,
                                onClick = {
                                    onDecision(conflict.decisionKey, ConflictChoice.USE_INCOMING)
                                },
                                label = { Text("Use incoming") },
                            )
                            if (conflict.userEdited && choice == ConflictChoice.USE_INCOMING) {
                                Text(
                                    "Overwrites your edit",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.align(Alignment.CenterVertically),
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "A blank incoming value never clears saved data. Manual records only " +
                    "have blank fields filled unless you choose otherwise.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

internal fun recordTypeLabel(recordType: String): String = when (recordType) {
    ImportRecordTypes.TOPIC -> "Topic"
    ImportRecordTypes.SUBJECT -> "Subject"
    ImportRecordTypes.SOURCE -> "Source"
    ImportRecordTypes.RESOURCE -> "Material"
    ImportRecordTypes.PHASE -> "Stage"
    ImportRecordTypes.SUBTOPIC -> "Subtopic"
    else -> recordType.lowercase().replaceFirstChar { it.uppercase() }
}

internal fun fieldLabel(field: String): String = when (field) {
    UserEditTracker.NAME -> "Name"
    UserEditTracker.PRIORITY -> "Priority"
    UserEditTracker.ESTIMATED_HOURS -> "Estimated hours"
    UserEditTracker.DIFFICULTY -> "Difficulty"
    UserEditTracker.TARGET_QUESTION_COUNT -> "Questions"
    UserEditTracker.TARGET_MARKS -> "Marks"
    UserEditTracker.WEIGHTAGE_PERCENT -> "Weightage"
    UserEditTracker.WEIGHTAGE_BASIS -> "Weightage basis"
    UserEditTracker.NOTES -> "Notes"
    UserEditTracker.TARGET_COMPLETION_DATE -> "Target date"
    UserEditTracker.TYPE -> "Type"
    UserEditTracker.URL -> "Link"
    UserEditTracker.AUTHOR -> "Author"
    UserEditTracker.TOTAL_UNITS -> "Total units"
    UserEditTracker.ESTIMATED_STUDY_MINUTES -> "Study minutes"
    UserEditTracker.CONTENT_DURATION_MINUTES -> "Duration"
    else -> field.replaceFirstChar { it.uppercase() }
}
