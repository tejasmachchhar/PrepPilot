package com.preppilot.app.ui.screens

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Error
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.preppilot.app.domain.syllabusimport.ImportStep
import com.preppilot.app.domain.syllabusimport.SyllabusImportResult
import com.preppilot.app.ui.components.BannerTone
import com.preppilot.app.ui.components.InfoBanner
import com.preppilot.app.ui.components.SectionCard
import com.preppilot.app.ui.components.StatTile

@Composable
internal fun ImportPasteStep(state: ImportWizardUiState, vm: SyllabusImportViewModel) {
    val context = LocalContext.current
    val result = state.parseResult
    var showTechnical by remember { mutableStateOf(false) }
    val document = state.document

    Column(Modifier.fillMaxSize().imePadding()) {
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SectionCard(
                    title = "Step 2 of 2 · Paste the full reply",
                    subtitle = "Include the complete ```json block, from the first line to the last",
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                                    as ClipboardManager
                                val text = clipboard.primaryClip
                                    ?.takeIf { it.itemCount > 0 }
                                    ?.getItemAt(0)
                                    ?.coerceToText(context)
                                    ?.toString()
                                if (text.isNullOrBlank()) {
                                    vm.notify("The clipboard is empty.")
                                } else {
                                    vm.setRaw(text)
                                }
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                Icons.Filled.ContentPaste,
                                contentDescription = null,
                                modifier = Modifier.height(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Paste from clipboard")
                        }
                        OutlinedButton(
                            onClick = {
                                vm.setRaw("")
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text("Clear") }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = state.raw,
                        onValueChange = { vm.setRaw(it) },
                        label = { Text("AI response") },
                        placeholder = {
                            Text("Paste the assistant's complete reply, including the ```json block")
                        },
                        modifier = Modifier.fillMaxWidth().height(240.dp),
                        maxLines = Int.MAX_VALUE,
                        isError = result is SyllabusImportResult.Failure,
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { vm.parse() },
                        enabled = state.raw.isNotBlank() && !state.parsing,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (state.parsing) "Parsing…" else "Parse response") }
                    Text(
                        "Nothing is saved until you review and commit. Parse failures keep your text.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            when (result) {
                null -> item {
                    InfoBanner(
                        title = "Waiting for a response",
                        text = "Run the prompt in your assistant, then paste its whole reply above. " +
                            "Include the ```json block if it added one.",
                        tone = BannerTone.INFO,
                    )
                }

                is SyllabusImportResult.Failure -> {
                    item {
                        SectionCard(
                            title = "The response could not be read",
                            subtitle = "${result.errors.size} problem(s)",
                        ) {
                            result.errors.groupBy { it.code }.forEach { (code, errors) ->
                                Text(
                                    humanErrorTitle(code, errors.first().message),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                                errors.take(if (showTechnical) errors.size else 3).forEach { error ->
                                    Row(Modifier.fillMaxWidth()) {
                                        Icon(
                                            Icons.Filled.Error,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.height(16.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Column {
                                            Text(error.message, style = MaterialTheme.typography.bodySmall)
                                            if (showTechnical) {
                                                Text(
                                                    "${error.code} @ ${error.path}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                }
                                if (!showTechnical && errors.size > 3) {
                                    Text(
                                        "…and ${errors.size - 3} more",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                            }
                            TextButton(onClick = { showTechnical = !showTechnical }) {
                                Text(
                                    if (showTechnical) "Hide technical details"
                                    else "Show technical details",
                                )
                            }
                            Text(
                                "Your text is kept. Fix the response on the assistant's side and " +
                                    "paste it again, or edit it above.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                is SyllabusImportResult.Success -> {
                    item {
                        SectionCard(
                            title = "Response understood",
                            subtitle = document?.exam?.examName ?: "Imported document",
                        ) {
                            val topics = document?.stages?.sumOf { stage ->
                                stage.sections.sumOf { section -> section.topics.size }
                            } ?: 0
                            val subtopics = document?.stages?.sumOf { stage ->
                                stage.sections.sumOf { section ->
                                    section.topics.sumOf { topic -> topic.subtopics.size }
                                }
                            } ?: 0
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StatTile(
                                    "Stages",
                                    document?.stages?.size?.toString() ?: "0",
                                    modifier = Modifier.weight(1f),
                                )
                                StatTile(
                                    "Sections",
                                    document?.stages?.sumOf { it.sections.size }?.toString() ?: "0",
                                    modifier = Modifier.weight(1f),
                                )
                                StatTile("Topics", topics.toString(), modifier = Modifier.weight(1f))
                                StatTile("Subtopics", subtopics.toString(), modifier = Modifier.weight(1f))
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Materials: ${document?.resources?.size ?: 0} • " +
                                    "Sources: ${document?.exam?.sources?.size ?: 0}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }

                    val warnings = (document?.warnings.orEmpty() + result.warnings).distinct()
                    if (warnings.isNotEmpty()) {
                        item {
                            SectionCard(title = "Warnings", subtitle = "Nothing is blocked") {
                                warnings.forEach { warning ->
                                    Text("• $warning", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                    if (document?.discrepancies?.isNotEmpty() == true) {
                        item {
                            SectionCard(
                                title = "Source discrepancies",
                                subtitle = "Reported by the response",
                            ) {
                                document.discrepancies.forEach { discrepancy ->
                                    Text("• $discrepancy", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                    if (document?.unresolvedReferences?.isNotEmpty() == true) {
                        item {
                            SectionCard(
                                title = "Unresolved references",
                                subtitle = "Links that could not be matched",
                            ) {
                                document.unresolvedReferences.forEach { reference ->
                                    Text("• $reference", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = { vm.previousFrom(ImportStep.PASTE) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Back to the prompt") }
            }
        }

        if (result is SyllabusImportResult.Success) {
            ImportPasteActionBar(onReview = { vm.goTo(ImportStep.REVIEW) })
        }
    }
}

/**
 * Pinned under the scroll area so warnings, discrepancies and unresolved
 * references never push the primary action off-screen. The parent Scaffold
 * already applies the navigation-bar inset; the root column applies IME insets.
 */
@Composable
private fun ImportPasteActionBar(onReview: () -> Unit) {
    Surface(
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Text(
                "Next, review the parsed syllabus. You can adjust topic names, " +
                    "priorities, inclusion and hours before committing.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onReview,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Review and import") }
        }
    }
}

private fun humanErrorTitle(code: String, fallback: String): String = when (code) {
    "json_not_found" -> "No JSON object was found"
    "invalid_json" -> "The JSON is not valid"
    "prompt_pasted" -> "This is the prompt, not the response"
    "truncated_response" -> "The response is incomplete"
    "missing_field" -> "A required field is missing"
    "invalid_type" -> "A field has the wrong type"
    "invalid_reference" -> "A reference points at something that does not exist"
    "unsupported_schema_version" -> "This response uses an unsupported schema version"
    "empty_input" -> "Nothing was pasted"
    "too_many_topics", "too_many_resources" -> "The response is too large"
    else -> fallback.substringBefore('.').ifBlank { "Issue" }
}
