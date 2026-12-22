package com.preppilot.app.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.preppilot.app.domain.IssueSeverity
import com.preppilot.app.ui.AppViewModel
import com.preppilot.app.ui.components.BannerTone
import com.preppilot.app.ui.components.EmptyState
import com.preppilot.app.ui.components.InfoBanner
import com.preppilot.app.ui.components.LoadingState
import com.preppilot.app.ui.components.Pill
import com.preppilot.app.ui.components.PrepScreen
import com.preppilot.app.ui.components.SectionCard
import com.preppilot.app.ui.components.StatTile
import com.preppilot.app.ui.theme.Semantic
import com.preppilot.app.ui.viewModelFactory

@Composable
fun IntegrityScreen(
    appVm: AppViewModel,
    projectId: Long,
    onBack: () -> Unit,
) {
    val vm: IntegrityViewModel = viewModel(
        key = "integrity-$projectId",
        factory = viewModelFactory { IntegrityViewModel(appVm.repository, projectId) },
    )
    val issues by vm.issues.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf<IssueSeverity?>(null) }

    PrepScreen(
        title = "Data integrity",
        onBack = onBack,
        actions = {
            OutlinedButton(onClick = { vm.refresh() }, enabled = !busy) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(6.dp))
                Text(if (busy) "Checking…" else "Run again")
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            val list = issues
            when {
                error != null -> EmptyState(
                    icon = Icons.Filled.Error,
                    title = "The check could not run",
                    message = error ?: "Unknown error.",
                )
                list == null -> LoadingState()
                else -> {
                    val errors = list.count { it.severity == IssueSeverity.ERROR }
                    val warnings = list.count { it.severity == IssueSeverity.WARNING }
                    val infos = list.count { it.severity == IssueSeverity.INFO }
                    val filtered = list.filter { filter == null || it.severity == filter }
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item {
                            SectionCard(
                                title = "Audit summary",
                                subtitle = "Read-only: nothing is changed or repaired automatically",
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    StatTile("Errors", errors.toString(), accent = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                                    StatTile("Warnings", warnings.toString(), accent = Semantic.warning, modifier = Modifier.weight(1f))
                                    StatTile("Notes", infos.toString(), accent = MaterialTheme.colorScheme.secondary, modifier = Modifier.weight(1f))
                                }
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    "PrepPilot checks totals, allocations, sessions, resources, mocks, mastery and availability. " +
                                        "Recovery checks are read-only too: they report minute mismatches, missing settlements " +
                                        "and shield inconsistencies without changing blocks.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = filter == null, onClick = { filter = null }, label = { Text("All ${list.size}") })
                                FilterChip(
                                    selected = filter == IssueSeverity.ERROR,
                                    onClick = { filter = IssueSeverity.ERROR },
                                    label = { Text("Errors $errors") },
                                )
                                FilterChip(
                                    selected = filter == IssueSeverity.WARNING,
                                    onClick = { filter = IssueSeverity.WARNING },
                                    label = { Text("Warnings $warnings") },
                                )
                                FilterChip(
                                    selected = filter == IssueSeverity.INFO,
                                    onClick = { filter = IssueSeverity.INFO },
                                    label = { Text("Notes $infos") },
                                )
                            }
                        }
                        if (filtered.isEmpty()) {
                            item {
                                SectionCard {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Filled.CheckCircle,
                                            contentDescription = null,
                                            tint = Semantic.done,
                                            modifier = Modifier.size(24.dp),
                                        )
                                        Spacer(Modifier.size(10.dp))
                                        Column {
                                            Text(
                                                if (list.isEmpty()) "No issues found" else "No issues in this filter",
                                                style = MaterialTheme.typography.titleSmall,
                                            )
                                            Text(
                                                if (list.isEmpty()) "Your data reconciles across every checked area."
                                                else "Switch the filter to see the remaining notes.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        items(filtered) { issue ->
                            val (color, icon) = when (issue.severity) {
                                IssueSeverity.ERROR -> MaterialTheme.colorScheme.error to Icons.Filled.Error
                                IssueSeverity.WARNING -> Semantic.warning to Icons.Filled.Warning
                                IssueSeverity.INFO -> MaterialTheme.colorScheme.secondary to Icons.Filled.Info
                            }
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surface,
                                tonalElevation = 1.dp,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(Modifier.padding(14.dp)) {
                                    Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.size(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                issue.title,
                                                style = MaterialTheme.typography.titleSmall,
                                                modifier = Modifier.weight(1f),
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Pill(
                                                text = issue.category,
                                                color = color,
                                            )
                                        }
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            issue.detail,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                        item {
                            InfoBanner(
                                title = "History is protected",
                                text = "The audit never deletes sessions, resets mastery or rewrites past plans. Resolve an issue by editing the relevant item yourself.",
                                tone = BannerTone.INFO,
                            )
                        }
                    }
                }
            }
        }
    }
}
