package com.preppilot.app.ui.screens

import android.content.ClipData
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.preppilot.app.domain.syllabusimport.ImportStep
import com.preppilot.app.domain.syllabusimport.SyllabusPromptGenerator
import com.preppilot.app.ui.components.BannerTone
import com.preppilot.app.ui.components.InfoBanner
import com.preppilot.app.ui.components.SectionCard

@Composable
internal fun ImportPromptStep(state: ImportWizardUiState, vm: SyllabusImportViewModel) {
    val context = LocalContext.current
    var confirmRegenerate by remember { mutableStateOf(false) }
    val template = remember(state.mode) { SyllabusPromptGenerator.templateFor(state.mode) }
    val templateId = state.promptTemplateId ?: template.id
    val templateVersion = state.promptTemplateVersion ?: template.version
    val prompt = state.prompt

    LazyColumn(
        Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            InfoBanner(
                title = "Nothing is sent by PrepPilot",
                text = "Copy this prompt, run it in the AI assistant of your choice, then come " +
                    "back and paste the whole reply, including the ```json block. " +
                    "PrepPilot never contacts a server.",
                tone = BannerTone.INFO,
            )
        }

        item {
            SectionCard(
                title = "Step 1 of 2 · Copy the research prompt",
                subtitle = "Template $templateId v$templateVersion · run it in your AI app",
                trailing = { WizardSectionTitle("Offline") },
            ) {
                if (state.promptDirty) {
                    InfoBanner(
                        title = "Form changed after this prompt was built",
                        text = "Regenerate to include the new values. Any edits you made " +
                            "directly to the prompt are kept until you regenerate.",
                        tone = BannerTone.WARNING,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { if (state.promptEditing) vm.setPrompt(it) },
                    readOnly = !state.promptEditing,
                    label = { Text(if (state.promptEditing) "Edit prompt" else "Prompt to copy") },
                    modifier = Modifier.fillMaxWidth().height(340.dp),
                    maxLines = Int.MAX_VALUE,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                                as ClipboardManager
                            clipboard.setPrimaryClip(
                                ClipData.newPlainText("PrepPilot research prompt", prompt),
                            )
                            vm.notify("Prompt copied to the clipboard.")
                        },
                        enabled = prompt.isNotBlank(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            Icons.Filled.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.height(18.dp),
                        )
                        Spacer(Modifier.height(6.dp))
                        Text("Copy prompt")
                    }
                    OutlinedButton(
                        onClick = { vm.setPromptEditing(!state.promptEditing) },
                        enabled = prompt.isNotBlank(),
                        modifier = Modifier.weight(1f),
                    ) { Text(if (state.promptEditing) "Done editing" else "Edit prompt") }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        if (state.promptEditing || state.promptDirty) {
                            confirmRegenerate = true
                        } else {
                            vm.generatePrompt(force = true)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Regenerate from the form") }
                Spacer(Modifier.height(6.dp))
                Text(
                    "The prompt is only text. It is stored with this import so you can resume " +
                        "after closing the app.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            Button(
                onClick = { vm.nextFrom(ImportStep.PROMPT) },
                enabled = prompt.isNotBlank(),
                modifier = Modifier.fillMaxWidth().imePadding(),
            ) { Text("I have the response") }
        }
        item {
            OutlinedButton(
                onClick = { vm.previousFrom(ImportStep.PROMPT) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Back to the form") }
        }
    }

    if (confirmRegenerate) {
        AlertDialog(
            onDismissRequest = { confirmRegenerate = false },
            title = { Text("Replace the prompt?") },
            text = {
                Text(
                    "Regenerating rebuilds the prompt from the form and discards edits you " +
                        "made to the prompt text. The pasted response is not affected.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmRegenerate = false
                        vm.generatePrompt(force = true)
                    },
                ) { Text("Regenerate") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRegenerate = false }) { Text("Keep editing") }
            },
        )
    }
}
