package com.preppilot.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoGraph
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import com.preppilot.app.ui.components.DateField
import com.preppilot.app.ui.theme.PrepBlue
import com.preppilot.app.ui.theme.PrepNavy
import java.time.LocalDate

@Composable
fun WelcomeScreen(
    onStartSetup: () -> Unit,
    onRestoreBackup: () -> Unit,
    onImportWithAi: (String, LocalDate) -> Unit = { _, _ -> },
    onCreateAiPlan: () -> Unit = {},
) {
    var showAiSetup by rememberSaveable { mutableStateOf(false) }
    val insets = WindowInsets.statusBars.asPaddingValues()
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(PrepNavy, PrepBlue, MaterialTheme.colorScheme.background),
                ),
            ),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = 22.dp,
                    end = 22.dp,
                    top = insets.calculateTopPadding() + 36.dp,
                    bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp,
                ),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.16f)) {
                    Text(
                        "PP",
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    "PrepPilot",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                )
            }
            Spacer(Modifier.height(30.dp))
            Text(
                "Plan the work.\nLog the hours.\nKnow what is next.",
                style = MaterialTheme.typography.headlineSmall,
                color = Color.White,
                lineHeight = MaterialTheme.typography.headlineSmall.lineHeight * 1.05f,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "A configurable preparation planner for any exam. Build your own stages, subjects, topics and resources — then let PrepPilot turn your real availability into a week-by-week plan.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.84f),
            )
            Spacer(Modifier.height(26.dp))
            Button(
                onClick = onCreateAiPlan,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
            ) {
                Icon(Icons.Filled.AutoGraph, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Create my AI study plan")
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "Answer 4 quick questions. Get a prompt for your AI chat.",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.78f),
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { showAiSetup = true },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
            ) {
                Icon(Icons.Filled.AutoGraph, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Import my syllabus with AI")
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "Paste an assistant's reply and PrepPilot builds the structure for you.",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.78f),
            )
            Spacer(Modifier.height(10.dp))
            FilledTonalButton(
                onClick = onStartSetup,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
            ) {
                Text("Start guided setup")
                Spacer(Modifier.width(8.dp))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = onRestoreBackup,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
            ) {
                Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Restore from a backup")
            }
            Spacer(Modifier.height(30.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FeatureRow(
                    Icons.Filled.EventAvailable,
                    "Feasibility before optimism",
                    "PrepPilot compares your workload with a realistic 24-hour budget and shows the shortfall before you commit.",
                )
                FeatureRow(
                    Icons.Filled.Timer,
                    "Time logged is history",
                    "Sessions are preserved exactly as recorded. Regenerating the plan only changes future work.",
                )
                FeatureRow(
                    Icons.Filled.AutoGraph,
                    "Mastery is separate",
                    "Hours measure effort; mastery steps measure recall and confidence. Both are tracked per topic.",
                )
                FeatureRow(
                    Icons.Filled.CloudOff,
                    "Offline-first",
                    "Everything lives on your device. Export a full JSON backup whenever you want a copy.",
                )
            }
            Spacer(Modifier.height(20.dp))
            Text(
                "No exam or subject is hardcoded. You decide the structure.",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.7f),
            )
        }
    }

    if (showAiSetup) {
        AiSetupDialog(
            onDismiss = { showAiSetup = false },
            onConfirm = { name, date ->
                showAiSetup = false
                onImportWithAi(name, date)
            },
        )
    }
}

/**
 * The only information collected before the AI import: a working exam name and
 * a target date. Both are prefilled and can be edited later, so this never asks
 * for identity twice.
 */
@Composable
private fun AiSetupDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, LocalDate) -> Unit,
) {
    var examName by rememberSaveable { mutableStateOf("") }
    var examDate by rememberSaveable { mutableStateOf(LocalDate.now().plusWeeks(12)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import my syllabus with AI") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "PrepPilot creates a project first, then asks you to copy a research " +
                        "prompt and paste the AI's reply. Nothing is sent to a server.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = examName,
                    onValueChange = { examName = it },
                    label = { Text("Exam name (optional)") },
                    placeholder = { Text("My exam") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                DateField(
                    label = "Exam date (sets the plan end)",
                    date = examDate,
                    onDate = { examDate = it },
                )
                Text(
                    "You can change both values in the import form.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(examName.trim(), examDate) }) {
                Text("Create and import")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun FeatureRow(icon: ImageVector, title: String, text: String) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color.White.copy(alpha = 0.10f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.16f)) {
                Icon(
                    icon,
                    contentDescription = null,
                    modifier = Modifier.padding(9.dp).size(20.dp),
                    tint = Color.White,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = Color.White)
                Spacer(Modifier.height(2.dp))
                Text(
                    text,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.78f),
                )
            }
        }
    }
}
