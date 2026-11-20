package com.preppilot.app.ui.screens

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.preppilot.app.domain.Dates
import com.preppilot.app.notifications.ReminderScheduler
import com.preppilot.app.ui.AppViewModel
import com.preppilot.app.ui.components.BannerTone
import com.preppilot.app.ui.components.ConfirmDialog
import com.preppilot.app.ui.components.InfoBanner
import com.preppilot.app.ui.components.PrepScreen
import com.preppilot.app.ui.components.SectionCard
import com.preppilot.app.ui.theme.Semantic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val MAX_IMPORT_BYTES = 40_000_000

@Composable
fun BackupScreen(appVm: AppViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var busy by remember { mutableStateOf(false) }
    var lastBackupAt by remember { mutableStateOf<Long?>(null) }
    var pendingImport by remember { mutableStateOf<Pair<String, String>?>(null) }
    var warnings by remember { mutableStateOf<List<String>>(emptyList()) }

    suspend fun refreshLastBackup() {
        val state = runCatching { appVm.repository.cloudState() }.getOrNull()
        lastBackupAt = state?.lastBackupAt
    }

    LaunchedEffect(Unit) { refreshLastBackup() }

    fun showMessage(text: String) {
        scope.launch { snackbar.showSnackbar(text) }
    }

    val jsonExport = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            runCatching {
                val json = withContext(Dispatchers.IO) { appVm.repository.exportBackup() }
                writeText(context, uri, json)
            }.onSuccess {
                showMessage("Full JSON backup exported.")
                refreshLastBackup()
            }.onFailure {
                showMessage(it.message ?: "Could not export the backup.")
            }
            busy = false
        }
    }

    val sessionsExport = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            runCatching {
                val csv = withContext(Dispatchers.IO) { appVm.repository.sessionsCsv() }
                writeText(context, uri, csv)
            }.onSuccess { showMessage("Sessions CSV exported.") }
                .onFailure { showMessage(it.message ?: "Could not export sessions CSV.") }
            busy = false
        }
    }

    val syllabusExport = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            runCatching {
                val csv = withContext(Dispatchers.IO) { appVm.repository.syllabusCsv() }
                writeText(context, uri, csv)
            }.onSuccess { showMessage("Syllabus CSV exported.") }
                .onFailure { showMessage(it.message ?: "Could not export syllabus CSV.") }
            busy = false
        }
    }

    val importPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            runCatching {
                val text = withContext(Dispatchers.IO) { readText(context, uri) }
                if (text.length > MAX_IMPORT_BYTES) {
                    error("This file is too large to be a PrepPilot backup.")
                }
                pendingImport = text to (uri.lastPathSegment?.substringAfterLast('/') ?: "backup.json")
            }.onFailure { showMessage(it.message ?: "Could not read that file.") }
            busy = false
        }
    }

    PrepScreen(title = "Backup & restore", onBack = onBack) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    SectionCard(
                        title = "Full backup",
                        subtitle = "One JSON file with every project and every session",
                    ) {
                        Text(
                            "The backup contains projects, stages, syllabus, resources, availability, plans, sessions, mastery, mocks, errors and settings. PDF files are not embedded; their Android URIs are stored and may not reopen on another device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = { jsonExport.launch("preppilot-backup-${Dates.format(Dates.today())}.json") },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Export full backup")
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            lastBackupAt?.let {
                                "Last backup: " + Instant.ofEpochMilli(it)
                                    .atZone(ZoneId.systemDefault())
                                    .format(DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm"))
                            } ?: "No backup exported from this device yet.",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (lastBackupAt != null) Semantic.done else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                item {
                    SectionCard(title = "Spreadsheet exports", subtitle = "For your own analysis") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { sessionsExport.launch("preppilot-sessions-${Dates.format(Dates.today())}.csv") },
                                enabled = !busy,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Filled.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Sessions CSV")
                            }
                            OutlinedButton(
                                onClick = { syllabusExport.launch("preppilot-syllabus-${Dates.format(Dates.today())}.csv") },
                                enabled = !busy,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Filled.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Syllabus CSV")
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "CSV files are snapshots for reading. They cannot be restored into PrepPilot.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                item {
                    SectionCard(title = "Restore", subtitle = "Replace local data from a JSON backup") {
                        InfoBanner(
                            title = "Restore is transactional, but it replaces data",
                            text = "All current projects and sessions are replaced by the backup contents. If anything is wrong, nothing is applied. Export a fresh backup first if you are unsure.",
                            tone = BannerTone.WARNING,
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = { importPicker.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Choose a backup file")
                        }
                        if (busy) {
                            Spacer(Modifier.height(8.dp))
                            Text("Working…", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                if (warnings.isNotEmpty()) {
                    item {
                        SectionCard(title = "Restore warnings") {
                            warnings.forEach { warning ->
                                Text("• $warning", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                item {
                    InfoBanner(
                        title = "Offline by design",
                        text = "Backups are written wherever you choose with Android's document picker. PrepPilot has no cloud account and no background upload.",
                        tone = BannerTone.INFO,
                    )
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(12.dp))
        }
    }

    val pending = pendingImport
    if (pending != null) {
        ConfirmDialog(
            title = "Restore ${pending.second}?",
            message = "Current projects and sessions will be replaced by the contents of this backup. This cannot be undone unless you exported a backup of the current state.",
            confirmLabel = "Restore",
            onConfirm = {
                pendingImport = null
                scope.launch {
                    busy = true
                    runCatching { withContext(Dispatchers.IO) { appVm.repository.restoreBackup(pending.first) } }
                        .onSuccess { result ->
                            warnings = result.warnings
                            showMessage(
                                "Restored ${result.projects} project(s) and ${result.sessions} session(s).",
                            )
                            refreshLastBackup()
                            runCatching {
                                val restored = appVm.repository.settings.first()
                                if (restored.notificationsEnabled) {
                                    ReminderScheduler.schedule(
                                        context,
                                        restored.reminderHour,
                                        restored.reminderMinute,
                                    )
                                } else {
                                    ReminderScheduler.cancel(context)
                                }
                            }
                        }
                        .onFailure { showMessage(it.message ?: "Could not restore the backup.") }
                    busy = false
                }
            },
            onDismiss = { pendingImport = null },
        )
    }
}

private suspend fun writeText(context: Context, uri: Uri, text: String) = withContext(Dispatchers.IO) {
    context.contentResolver.openOutputStream(uri, "wt")?.use { stream ->
        stream.write(text.toByteArray(Charsets.UTF_8))
        stream.flush()
    } ?: error("Android could not open the chosen file for writing.")
}

private suspend fun readText(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
    context.contentResolver.openInputStream(uri)?.use { stream ->
        val buffer = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(64 * 1024)
        var total = 0
        while (true) {
            val read = stream.read(chunk)
            if (read < 0) break
            total += read
            if (total > MAX_IMPORT_BYTES) error("That file is too large to be a PrepPilot backup.")
            buffer.write(chunk, 0, read)
        }
        buffer.toString(Charsets.UTF_8.name())
    } ?: error("Android could not open the chosen file.")
}
