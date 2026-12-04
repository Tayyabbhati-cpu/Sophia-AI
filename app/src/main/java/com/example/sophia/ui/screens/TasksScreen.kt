package com.example.sophia.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AssignmentTurnedIn
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.sophia.model.SophiaTask
import com.example.sophia.model.TaskStatus
import com.example.sophia.ui.SophiaCopy
import com.example.sophia.ui.SophiaUiState
import com.example.sophia.ui.components.SophiaTaskCard
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.SophiaSkyBlue
import com.example.ui.theme.SophiaViolet
import com.example.ui.theme.SophiaVioletContainer
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusErrorContainer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class TaskFilter {
    ALL,
    ACTIVE,
    COMPLETED,
    STOPPED
}

@Composable
fun TasksScreen(
    uiState: SophiaUiState,
    copy: SophiaCopy,
    onEmergencyStop: () -> Unit,
    onApproveTask: (Long) -> Unit,
    onRejectTask: (Long) -> Unit,
    onPauseTask: (Long) -> Unit,
    onResumeTask: (Long) -> Unit,
    onCancelTask: (Long) -> Unit,
    onDeleteTask: (Long) -> Unit,
    onRetryTask: (Long) -> Unit = {},
    onClearHistory: () -> Unit = {},
    onOpenExternalUrl: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var selectedFilter by rememberSaveable { mutableStateOf(TaskFilter.ALL) }
    var inspectedTask by remember { mutableStateOf<SophiaTask?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val filteredTasks = uiState.tasks.filter { task ->
        when (selectedFilter) {
            TaskFilter.ALL -> true
            TaskFilter.ACTIVE -> task.status.isActive
            TaskFilter.COMPLETED -> task.status == TaskStatus.COMPLETED
            TaskFilter.STOPPED -> task.status == TaskStatus.CANCELLED ||
                task.status == TaskStatus.FAILED ||
                task.status == TaskStatus.NEEDS_USER
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = copy.tasksTab,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    if (uiState.authUser != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.CloudDone,
                                contentDescription = null,
                                tint = SophiaSkyBlue,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Firestore Synced (${uiState.firestoreTasks.size})",
                                style = MaterialTheme.typography.labelSmall,
                                color = SophiaSkyBlue
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (uiState.tasks.any { it.status.isActive }) {
                        Button(
                            onClick = onEmergencyStop,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StatusErrorContainer,
                                contentColor = StatusError
                            ),
                            border = BorderStroke(1.dp, StatusError.copy(alpha = 0.6f)),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("tasks_stop_all")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Stop,
                                contentDescription = stringResource(R.string.cd_stop_all),
                                modifier = Modifier.size(16.dp)
                            )
                            Text(" ${copy.emergencyStop}")
                        }
                    } else if (uiState.tasks.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { showClearConfirm = true },
                            border = BorderStroke(1.dp, StatusError.copy(alpha = 0.6f)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("tasks_clear_history")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = null,
                                tint = StatusError,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Clear", color = StatusError)
                        }
                    }
                }
            }

            // Filter Chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                val chips = listOf(
                    TaskFilter.ALL to copy.filterAll,
                    TaskFilter.ACTIVE to copy.filterActive,
                    TaskFilter.COMPLETED to copy.filterDone,
                    TaskFilter.STOPPED to copy.filterStopped
                )
                items(chips) { (filter, label) ->
                    val selected = selectedFilter == filter
                    FilterChip(
                        selected = selected,
                        onClick = { selectedFilter = filter },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SophiaVioletContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            containerColor = ObsidianSurfaceVariant,
                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = ObsidianOutline,
                            selectedBorderColor = SophiaViolet
                        ),
                        modifier = Modifier.testTag("task_filter_${filter.name.lowercase()}")
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (filteredTasks.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = SophiaVioletContainer,
                            modifier = Modifier.size(64.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.AssignmentTurnedIn,
                                    contentDescription = null,
                                    tint = SophiaViolet,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = copy.noTasksTitle,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = copy.noTasksSubtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(filteredTasks, key = { it.id }) { task ->
                        SophiaTaskCard(
                            task = task,
                            copy = copy,
                            onApprove = onApproveTask,
                            onReject = onRejectTask,
                            onPause = onPauseTask,
                            onResume = onResumeTask,
                            onCancel = onCancelTask,
                            onDelete = onDeleteTask,
                            onRetry = onRetryTask,
                            onViewDetails = { inspectedTask = it }
                        )
                    }
                }
            }
        }
    }

    inspectedTask?.let { detailTask ->
        val fmt = remember { SimpleDateFormat("dd MMM yyyy, hh:mm:ss a", Locale.getDefault()) }
        val startStr = fmt.format(Date(detailTask.createdAt))
        val endStr = detailTask.completionTimeMs?.let { fmt.format(Date(it)) } ?: "In Progress"
        AlertDialog(
            onDismissRequest = { inspectedTask = null },
            containerColor = ObsidianSurfaceVariant,
            title = {
                Text("Task #${detailTask.id} • ${detailTask.category}")
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(detailTask.userGoal, fontWeight = FontWeight.SemiBold)
                    Text("Status: ${detailTask.status.name} (${detailTask.progressPercent}%)", style = MaterialTheme.typography.bodySmall)
                    Text("Started: $startStr", style = MaterialTheme.typography.bodySmall)
                    Text("Ended: $endStr", style = MaterialTheme.typography.bodySmall)
                    if (detailTask.targetUrl.isNotBlank()) {
                        Text("Target URL: ${detailTask.targetUrl}", style = MaterialTheme.typography.bodySmall, color = SophiaSkyBlue)
                    }
                    if (detailTask.steps.isNotEmpty()) {
                        Text("Steps:", style = MaterialTheme.typography.labelLarge)
                        detailTask.steps.forEach { st ->
                            Text("• [${st.status.name}] ${st.title}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (detailTask.finalResultSummary.isNotBlank()) {
                        Text("Result:\n${detailTask.finalResultSummary}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (detailTask.errorSummary.isNotBlank()) {
                        Text("Error: ${detailTask.errorSummary}", style = MaterialTheme.typography.bodySmall, color = StatusError)
                    }
                    detailTask.sourceUrls.forEach { src ->
                        TextButton(onClick = { onOpenExternalUrl(src) }, contentPadding = PaddingValues(0.dp)) {
                            Text(src, color = SophiaSkyBlue)
                        }
                    }
                }
            },
            confirmButton = {
                if (detailTask.status == TaskStatus.FAILED || detailTask.status == TaskStatus.CANCELLED) {
                    Button(
                        onClick = {
                            onRetryTask(detailTask.id)
                            inspectedTask = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = SophiaViolet)
                    ) {
                        Text(copy.retryButton)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { inspectedTask = null }) {
                    Text("Close")
                }
            }
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = ObsidianSurfaceVariant,
            title = { Text(copy.clearTasksBtn) },
            text = { Text("Delete all local and cloud synced task records?") },
            confirmButton = {
                Button(
                    onClick = {
                        onClearHistory()
                        showClearConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusError)
                ) {
                    Text(copy.approveButton)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text(copy.cancelButton)
                }
            }
        )
    }
}
