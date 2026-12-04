package com.example.sophia.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.LaptopMac
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shop
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.sophia.model.AiBrainState
import com.example.sophia.model.AppLanguage
import com.example.sophia.model.AvatarAnimationState
import com.example.sophia.model.BrowserWorkflowState
import com.example.sophia.model.OperatingMode
import com.example.sophia.model.VoiceState
import com.example.sophia.ui.SophiaCopy
import com.example.sophia.ui.SophiaUiState
import com.example.sophia.ui.components.SophiaAnimatedAvatar
import com.example.sophia.ui.components.SophiaTaskCard
import com.example.sophia.ui.components.StatusDot
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.SophiaCyanGlow
import com.example.ui.theme.SophiaSkyBlue
import com.example.ui.theme.SophiaViolet
import com.example.ui.theme.SophiaVioletContainer
import com.example.ui.theme.SophiaVioletDeep
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusErrorContainer
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.StatusWarningContainer

private data class QuickCommandItem(
    val label: String,
    val command: String,
    val icon: ImageVector,
    val tag: String
)

@Composable
fun HomeDashboardScreen(
    uiState: SophiaUiState,
    copy: SophiaCopy,
    onMicClick: () -> Unit,
    onStopVoice: () -> Unit,
    onEmergencyStop: () -> Unit,
    onSubmitCommand: (String) -> Unit,
    onPreviewAvatar: (AvatarAnimationState) -> Unit,
    onDismissWorkflow: () -> Unit,
    onApproveTask: (Long) -> Unit,
    onRejectTask: (Long) -> Unit,
    onPauseTask: (Long) -> Unit,
    onResumeTask: (Long) -> Unit,
    onCancelTask: (Long) -> Unit,
    onOperatingModeChange: (OperatingMode) -> Unit = {},
    onDismissOtpNotice: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var commandText by rememberSaveable { mutableStateOf("") }
    val scrollState = rememberScrollState()
    val clipboard = LocalClipboardManager.current
    val voiceState = uiState.voiceStatus.state
    val isListening = voiceState == VoiceState.LISTENING
    val isSpeaking = voiceState == VoiceState.SPEAKING

    val quickCommands = quickCommandsFor(uiState.settings.language)

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(color = ObsidianBackground)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            SophiaViolet.copy(alpha = 0.16f),
                            SophiaSkyBlue.copy(alpha = 0.06f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.22f),
                        radius = size.width * 0.85f
                    )
                )
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .align(Alignment.TopCenter)
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Top Status Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Sophia AI",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusDot(
                            color = when {
                                isListening -> SophiaCyanGlow
                                isSpeaking -> SophiaViolet
                                uiState.aiBrainState == AiBrainState.ERROR -> StatusError
                                uiState.aiBrainState == AiBrainState.THINKING -> StatusWarning
                                uiState.hasActiveOperation -> SophiaSkyBlue
                                else -> StatusSuccess
                            }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = copy.phaseBadge,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (uiState.hasActiveOperation) {
                    Button(
                        onClick = onEmergencyStop,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StatusErrorContainer,
                            contentColor = StatusError
                        ),
                        border = BorderStroke(1.dp, StatusError.copy(alpha = 0.65f)),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("emergency_stop_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Stop,
                            contentDescription = stringResource(R.string.cd_stop_all),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(copy.emergencyStop, fontWeight = FontWeight.Bold)
                    }
                } else {
                    GeminiBrainStatusPill(
                        aiBrainState = uiState.aiBrainState,
                        aiEnabled = uiState.settings.aiBrainEnabled,
                        modelId = uiState.settings.selectedModelId,
                        languageDisplay = uiState.settings.language.displayName
                    )
                }
            }

            // Ephemeral Gmail OTP Card (volatile in-memory ONLY, never persisted)
            uiState.ephemeralOtpNotice?.let { otpNotice ->
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = StatusWarningContainer),
                    border = BorderStroke(1.dp, StatusWarning),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ephemeral_otp_card")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.MarkEmailRead,
                                contentDescription = null,
                                tint = StatusWarning,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = copy.ephemeralOtpTitle,
                                style = MaterialTheme.typography.titleSmall,
                                color = StatusWarning,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (otpNotice.sender.isNotBlank()) {
                            Text(
                                text = otpNotice.sender,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        otpNotice.otpCode?.let { code ->
                            Text(
                                text = "OTP: $code",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = SophiaCyanGlow
                            )
                        }
                        if (otpNotice.snippet.isNotBlank()) {
                            Text(
                                text = otpNotice.snippet,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = copy.ephemeralOtpNote,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            otpNotice.otpCode?.let { code ->
                                Button(
                                    onClick = { clipboard.setText(AnnotatedString(code)) },
                                    colors = ButtonDefaults.buttonColors(containerColor = SophiaViolet),
                                    modifier = Modifier.testTag("copy_otp_button")
                                ) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(copy.copyCodeBtn)
                                }
                            }
                            OutlinedButton(
                                onClick = onDismissOtpNotice,
                                border = BorderStroke(1.dp, ObsidianOutline),
                                modifier = Modifier.testTag("dismiss_otp_button")
                            ) {
                                Text(copy.dismissBtn)
                            }
                        }
                    }
                }
            }

            // Dual Operating Mode Switcher + Voice Standby Pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OperatingMode.entries.forEach { mode ->
                    val selected = uiState.settings.operatingMode == mode
                    FilterChip(
                        selected = selected,
                        onClick = { onOperatingModeChange(mode) },
                        label = { Text(mode.localizedLabel(uiState.settings.language)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SophiaVioletContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            containerColor = ObsidianSurfaceVariant
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = ObsidianOutline,
                            selectedBorderColor = SophiaViolet
                        ),
                        modifier = Modifier.testTag("mode_chip_${mode.name.lowercase()}")
                    )
                }
                if (uiState.settings.voiceStandby) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = ObsidianSurfaceHigh,
                        border = BorderStroke(1.dp, SophiaSkyBlue.copy(alpha = 0.5f)),
                        modifier = Modifier.testTag("voice_standby_badge")
                    ) {
                        Text(
                            text = copy.voiceStandbyLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = SophiaSkyBlue,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // Centerpiece 3D Animated Female Character Hub
            Card(
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = ObsidianSurface.copy(alpha = 0.94f)),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isListening) SophiaCyanGlow.copy(alpha = 0.65f) else ObsidianOutline
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    SophiaAnimatedAvatar(
                        avatarState = uiState.avatarState,
                        language = uiState.settings.language,
                        rmsLevel = uiState.voiceStatus.rmsLevel,
                        onAvatarClick = onMicClick,
                        size = 200.dp
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    val primaryPrompt = when {
                        uiState.voiceStatus.partialTranscript.isNotBlank() ->
                            "\"${uiState.voiceStatus.partialTranscript}\""
                        uiState.voiceStatus.statusMessage.isNotBlank() ->
                            uiState.voiceStatus.statusMessage
                        uiState.aiBrainState == AiBrainState.THINKING ->
                            uiState.aiStatusDetail.ifBlank { "Sophia is thinking..." }
                        uiState.latestReplyPreview.isNotBlank() ->
                            uiState.latestReplyPreview
                        else -> copy.tapToSpeak
                    }

                    Text(
                        text = primaryPrompt,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (voiceState == VoiceState.ERROR) StatusError else MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Primary Accessible Push-to-Talk Button + Stop Speaking
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledIconButton(
                            onClick = onMicClick,
                            modifier = Modifier
                                .size(68.dp)
                                .testTag("mic_button"),
                            shape = CircleShape,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = if (isListening) StatusError else SophiaVioletDeep,
                                contentColor = Color.White
                            )
                        ) {
                            Icon(
                                imageVector = if (isListening) Icons.Default.Stop else Icons.Default.Mic,
                                contentDescription = stringResource(
                                    if (isListening) R.string.cd_mic_stop else R.string.cd_mic_start
                                ),
                                modifier = Modifier.size(30.dp)
                            )
                        }

                        AnimatedVisibility(visible = isSpeaking) {
                            FilledIconButton(
                                onClick = onStopVoice,
                                modifier = Modifier
                                    .size(52.dp)
                                    .testTag("stop_speaking_button"),
                                shape = CircleShape,
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = ObsidianSurfaceHigh,
                                    contentColor = SophiaSkyBlue
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Default.VolumeOff,
                                    contentDescription = stringResource(R.string.cd_stop_voice),
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (isListening) copy.tapToStop else copy.readyStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Module 4: Animated Working & Searching Experience Card (when active)
            AnimatedVisibility(visible = uiState.browserWorkflow.isActive) {
                WorkingExperienceCard(
                    workflow = uiState.browserWorkflow,
                    onDismiss = onDismissWorkflow
                )
            }

            // Text Command Input Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = commandText,
                    onValueChange = { commandText = it },
                    placeholder = {
                        Text(
                            text = copy.commandHint,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SophiaViolet,
                        unfocusedBorderColor = ObsidianOutline,
                        focusedContainerColor = ObsidianSurfaceVariant,
                        unfocusedContainerColor = ObsidianSurfaceVariant
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (commandText.isNotBlank()) {
                                onSubmitCommand(commandText)
                                commandText = ""
                            }
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_command_input")
                )

                FilledIconButton(
                    onClick = {
                        if (commandText.isNotBlank()) {
                            onSubmitCommand(commandText)
                            commandText = ""
                        }
                    },
                    enabled = commandText.isNotBlank(),
                    shape = RoundedCornerShape(16.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = SophiaViolet,
                        contentColor = ObsidianBackground,
                        disabledContainerColor = ObsidianSurfaceHigh,
                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    modifier = Modifier
                        .size(54.dp)
                        .testTag("home_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = stringResource(R.string.cd_send_command)
                    )
                }
            }

            // Quick Working Commands (Phase 2 App Control + Phase 1 Preserved)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = copy.quickActionsTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    quickCommands.forEach { item ->
                        Surface(
                            onClick = { onSubmitCommand(item.command) },
                            shape = RoundedCornerShape(16.dp),
                            color = ObsidianSurfaceVariant,
                            border = BorderStroke(1.dp, ObsidianOutline),
                            modifier = Modifier.testTag(item.tag)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                            ) {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = null,
                                    tint = SophiaSkyBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = item.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            // Interactive 10-Mode 3D Avatar Expression Preview Strip
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = copy.avatarAnimationsTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AvatarAnimationState.entries.forEach { mode ->
                        val selected = uiState.avatarState == mode
                        FilterChip(
                            selected = selected,
                            onClick = { onPreviewAvatar(mode) },
                            label = { Text(mode.localizedLabel(uiState.settings.language)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SophiaVioletContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                containerColor = ObsidianSurfaceVariant
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = ObsidianOutline,
                                selectedBorderColor = SophiaViolet
                            ),
                            modifier = Modifier.testTag("avatar_mode_${mode.name.lowercase()}")
                        )
                    }
                }
            }

            // Latest Active or Pending Approval Task Card on Home
            uiState.latestActiveOrPendingTask?.let { task ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = copy.activeTaskTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    SophiaTaskCard(
                        task = task,
                        copy = copy,
                        onApprove = onApproveTask,
                        onReject = onRejectTask,
                        onPause = onPauseTask,
                        onResume = onResumeTask,
                        onCancel = onCancelTask
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun GeminiBrainStatusPill(
    aiBrainState: AiBrainState,
    aiEnabled: Boolean,
    modelId: String,
    languageDisplay: String
) {
    val label = if (!aiEnabled) {
        "Local • $languageDisplay"
    } else {
        when (aiBrainState) {
            AiBrainState.THINKING -> "Gemini Thinking"
            AiBrainState.OFFLINE_FALLBACK -> "Offline Local"
            AiBrainState.ERROR -> "AI Issue • Local OK"
            AiBrainState.READY -> "${modelId.removePrefix("gemini-")} • $languageDisplay"
        }
    }
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = SophiaVioletContainer,
        border = BorderStroke(1.dp, SophiaViolet.copy(alpha = 0.35f))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Psychology,
                contentDescription = null,
                tint = SophiaViolet,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Composable
private fun WorkingExperienceCard(
    workflow: BrowserWorkflowState,
    onDismiss: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = ObsidianSurfaceVariant),
        border = BorderStroke(1.dp, SophiaSkyBlue.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("working_experience_card")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.LaptopMac,
                        contentDescription = null,
                        tint = SophiaSkyBlue,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = workflow.stageLabel,
                        style = MaterialTheme.typography.titleSmall,
                        color = SophiaSkyBlue
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.cd_dismiss_workflow),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (workflow.honestStatusNote.isBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                LinearProgressIndicator(
                    color = SophiaSkyBlue,
                    trackColor = ObsidianSurfaceHigh,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = workflow.honestStatusNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

private fun quickCommandsFor(language: AppLanguage): List<QuickCommandItem> = when (language) {
    AppLanguage.HINDI -> listOf(
        QuickCommandItem("YouTube", "Hey Sophia, YouTube kholo", Icons.Default.PlayArrow, "quick_youtube"),
        QuickCommandItem("Chrome", "Sophia, Google Chrome kholo", Icons.Default.Public, "quick_chrome"),
        QuickCommandItem("Maps", "Maps mein India Gate search karo", Icons.Default.Map, "quick_maps"),
        QuickCommandItem("Play Store", "Play Store par WhatsApp search karo", Icons.Default.Shop, "quick_playstore"),
        QuickCommandItem("फ़ोटो चुनें", "फोटो चुनो", Icons.Default.PhotoLibrary, "quick_photos"),
        QuickCommandItem("Gmail OTP", "मेरा Gmail OTP चेक करो", Icons.Default.MarkEmailRead, "quick_gmail_otp"),
        QuickCommandItem("नोटिफिकेशन", "मेरी notifications पढ़ो", Icons.Default.Notifications, "quick_notifications"),
        QuickCommandItem("YT सर्च", "Sophia, YouTube par lo-fi music video search karo", Icons.Default.Search, "quick_yt_search"),
        QuickCommandItem("Top 10 न्यूज़", "आज की Top 10 न्यूज़ बताओ", Icons.Default.LaptopMac, "quick_news"),
        QuickCommandItem("मौसम", "Sophia, mujhe weather batao", Icons.Default.WbSunny, "quick_weather"),
        QuickCommandItem("Wi-Fi", "वाई-फाई सेटिंग्स खोलो", Icons.Default.Wifi, "quick_wifi"),
        QuickCommandItem("कैमरा", "कैमरा खोलो", Icons.Default.CameraAlt, "quick_camera"),
        QuickCommandItem("बैटरी / फ़ोन", "बैटरी और डिवाइस स्टेटस बताओ", Icons.Default.BatteryStd, "quick_battery"),
        QuickCommandItem("2 मिनट टाइमर", "2 मिनट का टाइमर लगाओ", Icons.Default.Alarm, "quick_timer"),
        QuickCommandItem("सेटिंग्स", "फ़ोन सेटिंग्स खोलो", Icons.Default.Settings, "quick_settings"),
        QuickCommandItem("मदद", "मदद", Icons.Default.HelpOutline, "quick_help")
    )

    AppLanguage.HINGLISH -> listOf(
        QuickCommandItem("YouTube", "Hey Sophia, YouTube kholo", Icons.Default.PlayArrow, "quick_youtube"),
        QuickCommandItem("Chrome", "Sophia, Google Chrome kholo", Icons.Default.Public, "quick_chrome"),
        QuickCommandItem("Maps", "Maps par Delhi search karo", Icons.Default.Map, "quick_maps"),
        QuickCommandItem("Play Store", "Play Store par WhatsApp search karo", Icons.Default.Shop, "quick_playstore"),
        QuickCommandItem("Pick Photo", "Photo pick karo", Icons.Default.PhotoLibrary, "quick_photos"),
        QuickCommandItem("Gmail OTP", "Mera Gmail OTP check karo", Icons.Default.MarkEmailRead, "quick_gmail_otp"),
        QuickCommandItem("Notifications", "Meri notifications padho", Icons.Default.Notifications, "quick_notifications"),
        QuickCommandItem("YT Search", "Sophia, YouTube par lo-fi music video search karo", Icons.Default.Search, "quick_yt_search"),
        QuickCommandItem("Top 10 News", "Aaj ki Top 10 news batao", Icons.Default.LaptopMac, "quick_news"),
        QuickCommandItem("Weather", "Sophia, mujhe weather batao", Icons.Default.WbSunny, "quick_weather"),
        QuickCommandItem("Wi-Fi", "Wi-Fi settings kholo", Icons.Default.Wifi, "quick_wifi"),
        QuickCommandItem("Camera", "Camera kholo", Icons.Default.CameraAlt, "quick_camera"),
        QuickCommandItem("Battery Info", "Battery aur device status batao", Icons.Default.BatteryStd, "quick_battery"),
        QuickCommandItem("2m Timer", "2 minute ka timer lagao", Icons.Default.Alarm, "quick_timer"),
        QuickCommandItem("Settings", "Phone ki settings kholo", Icons.Default.Settings, "quick_settings"),
        QuickCommandItem("Help", "Help", Icons.Default.HelpOutline, "quick_help")
    )

    AppLanguage.ENGLISH -> listOf(
        QuickCommandItem("YouTube", "Hey Sophia, open YouTube", Icons.Default.PlayArrow, "quick_youtube"),
        QuickCommandItem("Chrome", "Sophia, open Google Chrome", Icons.Default.Public, "quick_chrome"),
        QuickCommandItem("Maps", "Search Google Maps for coffee near me", Icons.Default.Map, "quick_maps"),
        QuickCommandItem("Play Store", "Search Play Store for Spotify", Icons.Default.Shop, "quick_playstore"),
        QuickCommandItem("Pick Photo", "Pick a photo", Icons.Default.PhotoLibrary, "quick_photos"),
        QuickCommandItem("Gmail OTP", "Check my Gmail OTP", Icons.Default.MarkEmailRead, "quick_gmail_otp"),
        QuickCommandItem("Notifications", "Read my notifications", Icons.Default.Notifications, "quick_notifications"),
        QuickCommandItem("YT Search", "Search lo-fi music on YouTube", Icons.Default.Search, "quick_yt_search"),
        QuickCommandItem("Top 10 News", "Search Google for today top 10 news", Icons.Default.LaptopMac, "quick_news"),
        QuickCommandItem("Weather", "Sophia, check today's weather", Icons.Default.WbSunny, "quick_weather"),
        QuickCommandItem("Wi-Fi", "Open Wi-Fi settings", Icons.Default.Wifi, "quick_wifi"),
        QuickCommandItem("Camera", "Open camera", Icons.Default.CameraAlt, "quick_camera"),
        QuickCommandItem("Device Info", "Check battery and device status", Icons.Default.BatteryStd, "quick_battery"),
        QuickCommandItem("2m Timer", "Set a 2 minute timer", Icons.Default.Alarm, "quick_timer"),
        QuickCommandItem("Settings", "Open Android settings", Icons.Default.Settings, "quick_settings"),
        QuickCommandItem("Help", "Help", Icons.Default.HelpOutline, "quick_help")
    )
}
