package com.example.sophia.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GppMaybe
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.sophia.model.SophiaTask
import com.example.sophia.model.StepStatus
import com.example.sophia.model.TaskStatus
import com.example.sophia.ui.SophiaCopy
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.SophiaSkyBlue
import com.example.ui.theme.SophiaViolet
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusErrorContainer
import com.example.ui.theme.StatusRunning
import com.example.ui.theme.StatusRunningContainer
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusSuccessContainer
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.StatusWarningContainer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SophiaTaskCard(
    task: SophiaTask,
    copy: SophiaCopy,
    onApprove: (Long) -> Unit,
    onReject: (Long) -> Unit,
    onPause: (Long) -> Unit,
    onResume: (Long) -> Unit,
    onCancel: (Long) -> Unit,
    onDelete: ((Long) -> Unit)? = null,
    onRetry: ((Long) -> Unit)? = null,
    onViewDetails: ((SophiaTask) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val (badgeBg, badgeFg, statusLabel) = statusColorsAndLabel(task.status)
    val timeLabel = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(task.createdAt))
    val durationText = task.completionTimeMs?.let { endMs ->
        val sec = ((endMs - task.createdAt).coerceAtLeast(0L)) / 1000.0
        String.format(Locale.US, " • %.1fs", sec)
    }.orEmpty()

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("task_card_${task.id}"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = ObsidianSurfaceVariant),
        border = BorderStroke(
            width = 1.dp,
            color = if (task.status == TaskStatus.AWAITING_APPROVAL) StatusWarning.copy(alpha = 0.7f) else ObsidianOutline
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = badgeBg
                    ) {
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeFg,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = ObsidianSurfaceHigh
                    ) {
                        Text(
                            text = "${task.operatingMode.name} • ${task.progressPercent}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = SophiaSkyBlue,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    if (task.recoveredFromInterruption) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = StatusWarningContainer
                        ) {
                            Text(
                                text = copy.recoveredBadge,
                                style = MaterialTheme.typography.labelSmall,
                                color = StatusWarning,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "$timeLabel$durationText",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (onDelete != null && !task.status.isActive) {
                        IconButton(
                            onClick = { onDelete(task.id) },
                            modifier = Modifier.testTag("delete_task_${task.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = stringResource(R.string.cd_delete_task),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = task.userGoal,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            // Step-by-step live progress timeline
            if (task.steps.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    task.steps.forEach { step ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val (stepIcon, stepTint) = when (step.status) {
                                StepStatus.COMPLETED -> Icons.Default.CheckCircle to StatusSuccess
                                StepStatus.RUNNING -> Icons.Default.PlayArrow to SophiaSkyBlue
                                StepStatus.PAUSED -> Icons.Default.Pause to StatusWarning
                                StepStatus.FAILED -> Icons.Default.ErrorOutline to StatusError
                                StepStatus.SKIPPED -> Icons.Default.GppMaybe to StatusWarning
                                StepStatus.PENDING -> Icons.Default.RadioButtonUnchecked to MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Icon(
                                imageVector = stepIcon,
                                contentDescription = null,
                                tint = stepTint,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = step.title,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (step.detail.isNotBlank()) {
                                    Text(
                                        text = step.detail,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Explicit Approval Inbox Controls
            if (task.status == TaskStatus.AWAITING_APPROVAL) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = StatusWarningContainer,
                    border = BorderStroke(1.dp, StatusWarning.copy(alpha = 0.45f))
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.GppMaybe,
                                contentDescription = null,
                                tint = StatusWarning,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = copy.approvalNeededTitle,
                                style = MaterialTheme.typography.labelLarge,
                                color = StatusWarning
                            )
                        }
                        if (task.approvalReason.isNotBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = task.approvalReason,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = { onApprove(task.id) },
                                colors = ButtonDefaults.buttonColors(containerColor = SophiaViolet),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("approve_task_${task.id}")
                            ) {
                                Text(copy.approveButton, fontWeight = FontWeight.SemiBold)
                            }
                            OutlinedButton(
                                onClick = { onReject(task.id) },
                                border = BorderStroke(1.dp, StatusError.copy(alpha = 0.7f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("reject_task_${task.id}")
                            ) {
                                Text(copy.rejectButton, color = StatusError)
                            }
                        }
                    }
                }
            }

            // Verification evidence or error detail
            if (task.verificationEvidence.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ObsidianSurfaceHigh
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.VerifiedUser,
                            contentDescription = null,
                            tint = if (task.status == TaskStatus.COMPLETED) StatusSuccess else SophiaSkyBlue,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = task.verificationEvidence,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (task.errorSummary.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(StatusErrorContainer)
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Cancel,
                        contentDescription = null,
                        tint = StatusError,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = task.errorSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusError
                    )
                }
            }

            // Pause / Resume / Stop task controls for active tasks
            if (task.status.isActive && task.status != TaskStatus.AWAITING_APPROVAL) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (task.status == TaskStatus.PAUSED) {
                        Button(
                            onClick = { onResume(task.id) },
                            colors = ButtonDefaults.buttonColors(containerColor = SophiaSkyBlue),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("resume_task_${task.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = stringResource(R.string.cd_resume_task),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(copy.resumeButton)
                        }
                    } else {
                        OutlinedButton(
                            onClick = { onPause(task.id) },
                            border = BorderStroke(1.dp, StatusWarning.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pause_task_${task.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Pause,
                                contentDescription = stringResource(R.string.cd_pause_task),
                                tint = StatusWarning,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(copy.pauseButton, color = StatusWarning)
                        }
                    }

                    OutlinedButton(
                        onClick = { onCancel(task.id) },
                        border = BorderStroke(1.dp, StatusError.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("cancel_task_${task.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Stop,
                            contentDescription = stringResource(R.string.cd_cancel_task),
                            tint = StatusError,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(copy.cancelButton, color = StatusError)
                    }
                }
            }

            if (onViewDetails != null || (onRetry != null && !task.status.isActive &&
                    (task.status == TaskStatus.FAILED || task.status == TaskStatus.CANCELLED))
            ) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onViewDetails != null) {
                        TextButton(
                            onClick = { onViewDetails(task) },
                            modifier = Modifier.testTag("view_details_${task.id}")
                        ) {
                            Text(copy.viewDetailsButton, color = SophiaSkyBlue)
                        }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    if (onRetry != null && (task.status == TaskStatus.FAILED || task.status == TaskStatus.CANCELLED)) {
                        OutlinedButton(
                            onClick = { onRetry(task.id) },
                            border = BorderStroke(1.dp, SophiaViolet.copy(alpha = 0.7f)),
                            modifier = Modifier.testTag("retry_task_${task.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Replay,
                                contentDescription = null,
                                tint = SophiaViolet,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(copy.retryButton, color = SophiaViolet)
                        }
                    }
                }
            }
        }
    }
}

private fun statusColorsAndLabel(status: TaskStatus): Triple<Color, Color, String> = when (status) {
    TaskStatus.COMPLETED -> Triple(StatusSuccessContainer, StatusSuccess, "COMPLETED")
    TaskStatus.RUNNING, TaskStatus.PLANNING, TaskStatus.VERIFYING, TaskStatus.CREATED ->
        Triple(StatusRunningContainer, StatusRunning, status.name)
    TaskStatus.AWAITING_APPROVAL -> Triple(StatusWarningContainer, StatusWarning, "APPROVAL NEEDED")
    TaskStatus.PAUSED -> Triple(StatusWarningContainer, StatusWarning, "PAUSED")
    TaskStatus.NEEDS_USER -> Triple(StatusWarningContainer, StatusWarning, "NEEDS USER")
    TaskStatus.FAILED -> Triple(StatusErrorContainer, StatusError, "FAILED")
    TaskStatus.CANCELLED -> Triple(StatusErrorContainer, StatusError, "CANCELLED")
}

@Composable
fun StatusDot(color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(color)
    )
}
