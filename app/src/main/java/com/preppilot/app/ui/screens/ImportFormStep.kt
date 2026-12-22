package com.preppilot.app.ui.screens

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.preppilot.app.domain.syllabusimport.ImportFormDraft
import com.preppilot.app.domain.syllabusimport.ImportMode
import com.preppilot.app.domain.syllabusimport.MaterialLink
import com.preppilot.app.ui.components.BannerTone
import com.preppilot.app.ui.components.DateField
import com.preppilot.app.ui.components.InfoBanner
import com.preppilot.app.ui.components.SectionCard
import java.time.LocalDate

@Composable
internal fun ImportFormStep(state: ImportWizardUiState, vm: SyllabusImportViewModel) {
    val draft = state.draft
    val errors = draft.errors()
    val warnings = draft.warnings()
    var showLinksDialog by remember { mutableStateOf(false) }

    LazyColumn(
        Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            InfoBanner(
                title = "Everything stays on this phone",
                text = "PrepPilot does not call any AI service. You copy a prompt into an " +
                    "external assistant, then paste the JSON answer back here.",
                tone = BannerTone.INFO,
            )
        }

        item {
            SectionCard(
                title = "Exam details",
                subtitle = when (state.mode) {
                    ImportMode.MATERIALS_ONLY ->
                        "Only used to label the material search; your syllabus is not changed."
                    ImportMode.FULL_UPDATE ->
                        "New values only replace fields you have not edited."
                    ImportMode.INITIAL ->
                        "Used to research the right exam, post and stage."
                },
            ) {
                if (state.mode == ImportMode.MATERIALS_ONLY) {
                    Text(
                        "These values come from your project. Change them in project settings if needed.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedTextField(
                    value = draft.examName,
                    onValueChange = { value -> vm.updateDraft { it.copy(examName = value) } },
                    enabled = state.mode != ImportMode.MATERIALS_ONLY,
                    label = { Text("Exam name *") },
                    isError = draft.examName.isBlank(),
                    supportingText = if (draft.examName.isBlank()) {
                        { Text("Required") }
                    } else {
                        null
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = draft.examAuthority,
                    onValueChange = { value -> vm.updateDraft { it.copy(examAuthority = value) } },
                    enabled = state.mode != ImportMode.MATERIALS_ONLY,
                    label = { Text("Conducting body (optional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draft.postApplied,
                        onValueChange = { value -> vm.updateDraft { it.copy(postApplied = value) } },
                        enabled = state.mode != ImportMode.MATERIALS_ONLY,
                        label = { Text("Target post") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = draft.examYear,
                        onValueChange = { value ->
                            vm.updateDraft { it.copy(examYear = value.filter(Char::isDigit).take(4)) }
                        },
                        enabled = state.mode != ImportMode.MATERIALS_ONLY,
                        label = { Text("Exam year") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = draft.stageName,
                    onValueChange = { value -> vm.updateDraft { it.copy(stageName = value) } },
                    label = { Text("Exam stage (optional)") },
                    placeholder = { Text("e.g. Prelims, Mains, Paper 1") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                DateField(
                    label = "Target exam date (optional)",
                    date = parseDraftDate(draft.examDate),
                    onDate = { date ->
                        vm.updateDraft { it.copy(examDate = date?.toString()) }
                    },
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = draft.language,
                    onValueChange = { value -> vm.updateDraft { it.copy(language = value) } },
                    label = { Text("Language") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = draft.notificationUrl,
                    onValueChange = { value -> vm.updateDraft { it.copy(notificationUrl = value) } },
                    label = { Text("Notification / official link (optional)") },
                    placeholder = { Text("https://…") },
                    supportingText = if (
                        draft.notificationUrl.isNotBlank() &&
                        !ImportFormDraft.isHttpUrl(draft.notificationUrl)
                    ) {
                        { Text("Not a web link; it will be sent as plain text") }
                    } else {
                        null
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = draft.officialSourceAvailable,
                        onCheckedChange = { value ->
                            vm.updateDraft { it.copy(officialSourceAvailable = value) }
                        },
                    )
                    Text(
                        "An official syllabus or notification exists",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = draft.hasNotificationText,
                        onCheckedChange = { value ->
                            vm.updateDraft { it.copy(hasNotificationText = value) }
                        },
                    )
                    Text(
                        "I have the notification or syllabus text",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (draft.hasNotificationText) {
                    OutlinedTextField(
                        value = draft.notificationText,
                        onValueChange = { value ->
                            vm.updateDraft { it.copy(notificationText = value) }
                        },
                        label = { Text("Notification / syllabus text (optional)") },
                        modifier = Modifier.fillMaxWidth().height(140.dp),
                        maxLines = Int.MAX_VALUE,
                    )
                }
            }
        }

        item {
            SectionCard(
                title = "Study materials",
                subtitle = "Optional. Links or book chapters the assistant should consider.",
            ) {
                Text(
                    "Add up to ${ImportFormDraft.MAX_MATERIAL_LINKS} references. Web links are " +
                        "opened as links; anything else is sent as a plain reference, which is " +
                        "what you want for something like “R. S. Aggarwal, chapter 7”.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                draft.materialLinks.forEachIndexed { index, link ->
                    MaterialLinkRow(
                        link = link,
                        index = index,
                        onRemove = { vm.removeMaterialLink(index) },
                        onEdit = { updated -> vm.updateMaterialLink(index, updated) },
                    )
                    Spacer(Modifier.height(6.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { showLinksDialog = true },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Add links")
                    }
                    Text(
                        "${draft.materialLinks.size}/${ImportFormDraft.MAX_MATERIAL_LINKS}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterVertically),
                    )
                }
            }
        }

        item {
            SectionCard(
                title = "Additional instructions",
                subtitle = "Anything the assistant should focus on or avoid.",
            ) {
                OutlinedTextField(
                    value = draft.additionalInstructions,
                    onValueChange = { value ->
                        vm.updateDraft { it.copy(additionalInstructions = value) }
                    },
                    label = { Text("Advanced instructions (optional)") },
                    isError = draft.additionalInstructions.length > ImportFormDraft.MAX_INSTRUCTIONS,
                    supportingText = {
                        Text(
                            "${draft.additionalInstructions.length}/" +
                                "${ImportFormDraft.MAX_INSTRUCTIONS}",
                        )
                    },
                    modifier = Modifier.fillMaxWidth().height(140.dp),
                    maxLines = Int.MAX_VALUE,
                )
            }
        }

        if (errors.isNotEmpty()) {
            item {
                SectionCard(title = "Fix before continuing", subtitle = "${errors.size} problem(s)") {
                    errors.forEach { error ->
                        Text(
                            "• $error",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
        if (warnings.isNotEmpty()) {
            item {
                SectionCard(title = "Notes", subtitle = "${warnings.size} item(s)") {
                    warnings.forEach { warning ->
                        Text("• $warning", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        item {
            Button(
                onClick = { vm.continueFromForm() },
                enabled = draft.isValid(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (state.prompt.isBlank()) "Generate research prompt" else "Continue") }
        }
    }

    if (showLinksDialog) {
        AddLinksDialog(
            onDismiss = { showLinksDialog = false },
            onAdd = { text ->
                vm.addMaterialLinks(text)
                showLinksDialog = false
            },
        )
    }
}

@Composable
private fun MaterialLinkRow(
    link: MaterialLink,
    index: Int,
    onRemove: () -> Unit,
    onEdit: (MaterialLink) -> Unit,
) {
    var editing by remember(index) { mutableStateOf(false) }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                if (editing) {
                    OutlinedTextField(
                        value = link.url,
                        onValueChange = { onEdit(link.copy(url = it)) },
                        label = { Text("Link or reference") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = link.label.orEmpty(),
                        onValueChange = { onEdit(link.copy(label = it.ifBlank { null })) },
                        label = { Text("Label (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Text(
                        link.url,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    link.label?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        if (link.type == ImportFormDraft.TYPE_URL) "Web link" else "Reference",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            TextButton(onClick = { editing = !editing }) {
                Text(if (editing) "Done" else "Edit")
            }
            IconButton(onClick = onRemove) {
                Icon(Icons.Filled.Close, contentDescription = "Remove material")
            }
        }
    }
}

@Composable
private fun AddLinksDialog(onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add study materials") },
        text = {
            Column(Modifier.fillMaxWidth().imePadding()) {
                Text(
                    "Paste one link or reference per line. You can add a label after a | character.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Links or references") },
                    placeholder = { Text("https://…\nR. S. Aggarwal | Quantitative Aptitude") },
                    modifier = Modifier.fillMaxWidth().height(200.dp),
                    maxLines = Int.MAX_VALUE,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onAdd(text) },
                enabled = text.isNotBlank() &&
                    ImportFormDraft.parsePastedLinks(text).isNotEmpty(),
            ) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

internal fun parseDraftDate(value: String?): LocalDate? =
    value?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
