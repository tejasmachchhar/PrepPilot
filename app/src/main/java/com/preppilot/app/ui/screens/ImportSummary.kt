package com.preppilot.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.preppilot.app.domain.syllabusimport.ImportCounts
import com.preppilot.app.domain.syllabusimport.ImportMode
import com.preppilot.app.domain.syllabusimport.ImportSummary
import com.preppilot.app.ui.components.BannerTone
import com.preppilot.app.ui.components.InfoBanner
import com.preppilot.app.ui.components.SectionCard
import com.preppilot.app.ui.components.StatTile

/**
 * The post-commit screen. Counts come from the commit engine, not from the
 * draft, so they show exactly what was written.
 */
@Composable
internal fun ImportCommittedStep(
    state: ImportWizardUiState,
    onOpenPlanner: () -> Unit,
    onDone: () -> Unit,
    onAddMaterials: () -> Unit = {},
) {
    val summary = state.summary ?: return
    val noChanges = summary.totalCreated == 0 &&
        summary.totalUpdated == 0 &&
        summary.totalSuperseded == 0
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            InfoBanner(
                title = if (noChanges) {
                    "No changes — this syllabus is already up to date"
                } else {
                    "Import complete"
                },
                text = if (noChanges) {
                    "Stable imported keys matched every record, so no duplicates were created. " +
                        "Existing sessions and progress were not changed."
                } else {
                    "The syllabus was saved on this device. Existing sessions and progress " +
                        "were not changed."
                },
                tone = BannerTone.SUCCESS,
            )
        }
        item {
            SectionCard(
                title = "What changed",
                subtitle = if (noChanges) "Already up to date" else summaryLabel(summary),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("Created", summary.totalCreated.toString(), modifier = Modifier.weight(1f))
                    StatTile("Updated", summary.totalUpdated.toString(), modifier = Modifier.weight(1f))
                    StatTile(
                        "Unchanged",
                        summary.totalUnchanged.toString(),
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("Skipped", summary.totalSkipped.toString(), modifier = Modifier.weight(1f))
                    StatTile(
                        "Deactivated",
                        summary.totalSuperseded.toString(),
                        modifier = Modifier.weight(1f),
                    )
                    StatTile(
                        "Conflicts",
                        summary.conflictsResolved.toString(),
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Stages ${countLabel(summary.phases)} • Sections ${countLabel(summary.subjects)} • " +
                        "Topics ${countLabel(summary.topics)} • Subtopics ${countLabel(summary.subtopics)}",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "Sources ${countLabel(summary.sources)} • Materials ${countLabel(summary.resources)} • " +
                        "Videos ${countLabel(summary.videos)}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        if (summary.planError != null) {
            item {
                InfoBanner(
                    title = "The plan was not regenerated",
                    text = summary.planError + " Your syllabus is saved; open the planner to retry.",
                    tone = BannerTone.WARNING,
                )
            }
        } else if (summary.planRegenerated) {
            item {
                InfoBanner(
                    title = "Plan regenerated",
                    text = "Open the planner to review the new weekly allocation.",
                    tone = BannerTone.INFO,
                )
            }
        }
        if (summary.warnings.isNotEmpty()) {
            item {
                SectionCard(title = "Warnings", subtitle = "${summary.warnings.size} item(s)") {
                    summary.warnings.forEach { warning ->
                        Text("• $warning", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        if (summary.ambiguous.isNotEmpty()) {
            item {
                SectionCard(
                    title = "Not applied automatically",
                    subtitle = "Ambiguous matches need a manual decision",
                ) {
                    summary.ambiguous.forEach { ambiguous ->
                        Text(
                            "• ${ambiguous.label} (${ambiguous.recordType}): ${ambiguous.reason}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
        item {
            Button(onClick = onOpenPlanner, modifier = Modifier.fillMaxWidth()) {
                Text("Open planner")
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onAddMaterials, modifier = Modifier.fillMaxWidth()) {
                Text("Add more learning materials")
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onDone, modifier = Modifier.fillMaxWidth()) {
                Text(if (noChanges) "Close" else "Done")
            }
        }
    }
}

private fun summaryLabel(summary: ImportSummary): String = when (summary.mode) {
    ImportMode.FULL_UPDATE -> "Syllabus updated"
    ImportMode.MATERIALS_ONLY -> "Learning materials added"
    ImportMode.INITIAL -> "Syllabus imported"
}

private fun countLabel(counts: ImportCounts): String =
    "${counts.created} new, ${counts.updated} updated"
