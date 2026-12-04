package com.example.sophia.ui.screens

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AddBox
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.sophia.model.AiBrainState
import com.example.sophia.model.CloudBrowserStatus
import com.example.sophia.ui.SophiaCopy
import com.example.sophia.ui.SophiaUiState
import com.example.sophia.ui.components.StatusDot
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.SophiaSkyBlue
import com.example.ui.theme.SophiaViolet
import com.example.ui.theme.SophiaVioletContainer
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusErrorContainer
import com.example.ui.theme.StatusRunning
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusSuccessContainer
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.StatusWarningContainer
import java.util.Locale

private data class AutomationPreset(
    val label: String,
    val command: String,
    val icon: ImageVector,
    val tag: String
)

@Composable
fun AutomationDashboardScreen(
    uiState: SophiaUiState,
    copy: SophiaCopy,
    browserManager: com.example.sophia.browser.BuiltInBrowserManager,
    onOpenBrowserUrl: (String) -> Unit,
    onNewBrowserTab: (Boolean) -> Unit,
    onCloseBrowserTab: (String) -> Unit,
    onSwitchBrowserTab: (Int) -> Unit,
    onToggleBrowserDesktop: () -> Unit,
    onBookmarkBrowserPage: () -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onClearBrowserHistory: () -> Unit,
    onClearBrowserDownloads: () -> Unit,
    onClearBrowserCookiesAndCache: () -> Unit,
    onLaunchFilePicker: () -> Unit,
    onCancelFileUpload: () -> Unit,
    onSubmitCommand: (String) -> Unit,
    onBrowserControl: (String, String) -> Unit,
    onPauseWorkflow: () -> Unit,
    onResumeWorkflow: () -> Unit,
    onCancelWorkflow: () -> Unit,
    onRetryWorkflow: () -> Unit,
    onConfirmSubmitForm: () -> Unit,
    onCancelSubmitForm: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
    onSignInClick: () -> Unit,
    onGoToSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    var urlOrCommand by rememberSaveable { mutableStateOf("") }
    var showMonitorPane by rememberSaveable { mutableStateOf(false) }
    val workflow = uiState.browserWorkflow

    val presets = remember {
        listOf(
            AutomationPreset(
                label = "YouTube AI",
                command = "YouTube automation AI automation latest videos",
                icon = Icons.Default.VideoLibrary,
                tag = "preset_yt_auto"
            ),
            AutomationPreset(
                label = "Web Research",
                command = "Mere liye research karo latest AI tools 2026",
                icon = Icons.Default.Search,
                tag = "preset_research"
            ),
            AutomationPreset(
                label = "Read Page",
                command = "Is website ko padho",
                icon = Icons.Default.Description,
                tag = "preset_read"
            ),
            AutomationPreset(
                label = "Summarize",
                command = "Is page ka summary batao",
                icon = Icons.Default.AutoAwesome,
                tag = "preset_summarize"
            ),
            AutomationPreset(
                label = "Compare",
                command = "Is information ko compare karo Android vs iOS 2026",
                icon = Icons.Default.CompareArrows,
                tag = "preset_compare"
            )
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Top Mode Toggle: Built-in Browser (Free Default) vs AI Monitor & Cloud
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = !showMonitorPane,
                onClick = { showMonitorPane = false },
                label = { Text(copy.builtInBrowserTab) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = SophiaVioletContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    containerColor = ObsidianSurfaceVariant
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = !showMonitorPane,
                    borderColor = ObsidianOutline,
                    selectedBorderColor = SophiaViolet
                ),
                modifier = Modifier.testTag("tab_builtin_browser")
            )
            FilterChip(
                selected = showMonitorPane,
                onClick = { showMonitorPane = true },
                label = {
                    val suffix = if (workflow.isActive) " (${workflow.progressPercent}%)" else ""
                    Text("${copy.cloudMonitorTab}$suffix")
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = SophiaVioletContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    containerColor = ObsidianSurfaceVariant
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = showMonitorPane,
                    borderColor = ObsidianOutline,
                    selectedBorderColor = SophiaViolet
                ),
                modifier = Modifier.testTag("tab_cloud_monitor")
            )
        }

        // Level 2 Form Confirmation Alert Banner visible even over Built-in Browser
        if (!showMonitorPane && workflow.formPreview != null) {
            Surface(
                color = StatusWarningContainer,
                border = BorderStroke(1.dp, StatusWarning),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = copy.formConfirmTitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = StatusWarning,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { showMonitorPane = true }) {
                        Text("Review")
                    }
                }
            }
        }

        if (!showMonitorPane) {
            BuiltInBrowserScreen(
                uiState = uiState,
                copy = copy,
                browserManager = browserManager,
                onOpenUrl = onOpenBrowserUrl,
                onNewTab = onNewBrowserTab,
                onCloseTab = onCloseBrowserTab,
                onSwitchTab = onSwitchBrowserTab,
                onToggleDesktop = onToggleBrowserDesktop,
                onBookmarkPage = onBookmarkBrowserPage,
                onDeleteBookmark = onDeleteBookmark,
                onClearHistory = onClearBrowserHistory,
                onClearDownloads = onClearBrowserDownloads,
                onClearCookiesAndCache = onClearBrowserCookiesAndCache,
                onSummarizeCurrentPage = {
                    onSubmitCommand("Is page ka summary batao")
                    showMonitorPane = true
                },
                onLaunchFilePicker = onLaunchFilePicker,
                onCancelFileUpload = onCancelFileUpload,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )
        } else {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 720.dp)
                        .align(Alignment.TopCenter)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Header
                    Text(
                        text = copy.automationHeader,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )

                    // Connection Status Strip (Cloud Browser + Gemini AI + Google Account)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val (browserColor, browserText) = when (uiState.cloudBrowserStatus) {
                            CloudBrowserStatus.CONNECTED -> StatusSuccess to copy.browserConnectedLabel
                            CloudBrowserStatus.CONNECTING -> StatusRunning to "Connecting..."
                            CloudBrowserStatus.ERROR -> StatusError to "Backend Error"
                            CloudBrowserStatus.NOT_CONFIGURED -> StatusSuccess to copy.browserNotConfiguredLabel
                        }
                        StatusBadgeChip(
                            color = browserColor,
                            label = browserText,
                            onClick = if (uiState.cloudBrowserStatus == CloudBrowserStatus.NOT_CONFIGURED ||
                                uiState.cloudBrowserStatus == CloudBrowserStatus.ERROR
                            ) onGoToSettings else null
                        )

                        val (geminiColor, geminiText) = when (uiState.aiBrainState) {
                            AiBrainState.READY -> StatusSuccess to "Gemini Ready"
                            AiBrainState.THINKING -> StatusRunning to "Gemini Thinking"
                            AiBrainState.OFFLINE_FALLBACK -> StatusWarning to "Offline Local"
                            AiBrainState.ERROR -> StatusError to "Gemini Error"
                        }
                        StatusBadgeChip(color = geminiColor, label = geminiText)

                        if (uiState.authUser == null) {
                            OutlinedButton(
                                onClick = onSignInClick,
                                border = BorderStroke(1.dp, SophiaViolet.copy(alpha = 0.7f)),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("automation_signin_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AccountCircle,
                                    contentDescription = null,
                                    tint = SophiaViolet,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(copy.signInGoogleButton, style = MaterialTheme.typography.labelMedium)
                            }
                        } else {
                            StatusBadgeChip(
                                color = SophiaSkyBlue,
                                label = uiState.authUser.email.ifBlank { uiState.authUser.displayName }
                            )
                        }
                    }

            // Command / Website URL Input Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = urlOrCommand,
                    onValueChange = { urlOrCommand = it },
                    placeholder = {
                        Text(
                            text = "URL (https://...) or Cloud Browser command...",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SophiaViolet,
                        unfocusedBorderColor = ObsidianOutline,
                        focusedContainerColor = ObsidianSurfaceVariant,
                        unfocusedContainerColor = ObsidianSurfaceVariant
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            val txt = urlOrCommand.trim()
                            if (txt.isNotEmpty()) {
                                if (txt.startsWith("http://") || txt.startsWith("https://")) {
                                    onBrowserControl("OPEN_WEBSITE", txt)
                                } else {
                                    onSubmitCommand(txt)
                                }
                                urlOrCommand = ""
                            }
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("automation_command_input")
                )

                FilledIconButton(
                    onClick = {
                        val txt = urlOrCommand.trim()
                        if (txt.isNotEmpty()) {
                            if (txt.startsWith("http://") || txt.startsWith("https://")) {
                                onBrowserControl("OPEN_WEBSITE", txt)
                            } else {
                                onSubmitCommand(txt)
                            }
                            urlOrCommand = ""
                        }
                    },
                    enabled = urlOrCommand.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = SophiaViolet,
                        contentColor = ObsidianBackground
                    ),
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("automation_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = stringResource(R.string.cd_send_command)
                    )
                }
            }

            // Quick Research & YouTube Automation Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                presets.forEach { preset ->
                    FilterChip(
                        selected = false,
                        onClick = { onSubmitCommand(preset.command) },
                        leadingIcon = {
                            Icon(
                                imageVector = preset.icon,
                                contentDescription = null,
                                tint = SophiaSkyBlue,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text(preset.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = ObsidianSurfaceVariant,
                            labelColor = MaterialTheme.colorScheme.onSurface
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = false,
                            borderColor = ObsidianOutline
                        ),
                        modifier = Modifier.testTag(preset.tag)
                    )
                }
            }

            // Live Browser Controls Row (Back, Forward, Refresh, Scroll, Tab)
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = ObsidianSurfaceVariant),
                border = BorderStroke(1.dp, ObsidianOutline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BrowserControlChip("Back", Icons.AutoMirrored.Filled.ArrowBack, "ctrl_back") {
                        onBrowserControl("BACK", "")
                    }
                    BrowserControlChip("Forward", Icons.AutoMirrored.Filled.ArrowForward, "ctrl_forward") {
                        onBrowserControl("FORWARD", "")
                    }
                    BrowserControlChip("Refresh", Icons.Default.Refresh, "ctrl_refresh") {
                        onBrowserControl("REFRESH", "")
                    }
                    BrowserControlChip("Scroll ↓", Icons.Default.ArrowDownward, "ctrl_scroll_down") {
                        onBrowserControl("SCROLL_DOWN", "")
                    }
                    BrowserControlChip("Scroll ↑", Icons.Default.ArrowUpward, "ctrl_scroll_up") {
                        onBrowserControl("SCROLL_UP", "")
                    }
                    BrowserControlChip("New Tab", Icons.Default.AddBox, "ctrl_new_tab") {
                        onBrowserControl("NEW_TAB", "")
                    }
                    BrowserControlChip("Close Tab", Icons.Default.Close, "ctrl_close_tab") {
                        onBrowserControl("CLOSE_TAB", "")
                    }
                }
            }

            // Live Task Execution Card (Progress %, Elapsed Time, URL, Steps, Pause/Resume/Stop/Retry)
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = ObsidianSurfaceVariant),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (workflow.isActive) SophiaViolet.copy(alpha = 0.65f) else ObsidianOutline
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("live_execution_card")
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = copy.liveExecutionTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val elapsedSec = String.format(Locale.US, "%.1fs", workflow.elapsedMs / 1000.0)
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = ObsidianSurfaceHigh
                        ) {
                            Text(
                                text = "${workflow.progressPercent}% • $elapsedSec",
                                style = MaterialTheme.typography.labelMedium,
                                color = SophiaSkyBlue,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    if (workflow.taskName.isNotBlank()) {
                        Text(
                            text = workflow.taskName,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    } else {
                        Text(
                            text = "Ready for Cloud Browser automation. Choose a preset or give a voice/text command.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (workflow.currentUrl.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Language,
                                contentDescription = null,
                                tint = SophiaSkyBlue,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = workflow.currentUrl,
                                style = MaterialTheme.typography.bodySmall,
                                color = SophiaSkyBlue,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    LinearProgressIndicator(
                        progress = { (workflow.progressPercent.coerceIn(0, 100)) / 100f },
                        color = SophiaViolet,
                        trackColor = ObsidianSurfaceHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(999.dp))
                    )

                    if (workflow.currentStep.isNotBlank() || workflow.stageLabel.isNotBlank()) {
                        Text(
                            text = workflow.currentStep.ifBlank { workflow.stageLabel },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Step Breakdown
                    if (workflow.completedSteps.isNotEmpty() || workflow.pendingSteps.isNotEmpty() || workflow.failedSteps.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            workflow.completedSteps.forEach { st ->
                                StepMiniRow(icon = Icons.Default.CheckCircle, tint = StatusSuccess, label = st)
                            }
                            workflow.pendingSteps.forEach { st ->
                                StepMiniRow(icon = Icons.Default.PlayArrow, tint = SophiaSkyBlue, label = st)
                            }
                            workflow.failedSteps.forEach { st ->
                                StepMiniRow(icon = Icons.Default.ErrorOutline, tint = StatusError, label = st)
                            }
                        }
                    }

                    // Execution Controls (Pause, Resume, Stop/Cancel, Retry Failed)
                    if (workflow.isActive || workflow.failedSteps.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (workflow.isPaused) {
                                Button(
                                    onClick = onResumeWorkflow,
                                    colors = ButtonDefaults.buttonColors(containerColor = SophiaSkyBlue),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("automation_resume_button")
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(copy.resumeButton)
                                }
                            } else if (workflow.progressPercent in 1..99) {
                                OutlinedButton(
                                    onClick = onPauseWorkflow,
                                    border = BorderStroke(1.dp, StatusWarning.copy(alpha = 0.7f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("automation_pause_button")
                                ) {
                                    Icon(Icons.Default.Pause, contentDescription = null, tint = StatusWarning, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(copy.pauseButton, color = StatusWarning)
                                }
                            }

                            if (workflow.progressPercent in 1..99) {
                                OutlinedButton(
                                    onClick = onCancelWorkflow,
                                    border = BorderStroke(1.dp, StatusError.copy(alpha = 0.7f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("automation_cancel_button")
                                ) {
                                    Icon(Icons.Default.Stop, contentDescription = null, tint = StatusError, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(copy.cancelButton, color = StatusError)
                                }
                            }

                            if (workflow.failedSteps.isNotEmpty() || workflow.progressPercent == 100) {
                                OutlinedButton(
                                    onClick = onRetryWorkflow,
                                    border = BorderStroke(1.dp, SophiaViolet.copy(alpha = 0.7f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("automation_retry_button")
                                ) {
                                    Icon(Icons.Default.Replay, contentDescription = null, tint = SophiaViolet, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(copy.retryButton, color = SophiaViolet)
                                }
                            }
                        }
                    }
                }
            }

            // Form Submission Preview & Manual Confirmation Gate
            workflow.formPreview?.let { preview ->
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = StatusWarningContainer),
                    border = BorderStroke(1.dp, StatusWarning),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("form_preview_confirmation_card")
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Security, contentDescription = null, tint = StatusWarning)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = copy.formConfirmTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = StatusWarning
                            )
                        }
                        Text(
                            text = "${preview.pageTitle.ifBlank { preview.pageUrl }}\n${preview.warning}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        preview.filledFields.forEach { field ->
                            Text(
                                text = "• ${field.field}: ${field.valuePreview}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (preview.missingRequiredFields.isNotEmpty()) {
                            Text(
                                text = "Missing required: ${preview.missingRequiredFields.joinToString(", ")}",
                                style = MaterialTheme.typography.labelMedium,
                                color = StatusError
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = onConfirmSubmitForm,
                                colors = ButtonDefaults.buttonColors(containerColor = SophiaViolet),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("confirm_submit_form_button")
                            ) {
                                Text(copy.confirmSubmitFormBtn)
                            }
                            OutlinedButton(
                                onClick = onCancelSubmitForm,
                                border = BorderStroke(1.dp, StatusError),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("cancel_submit_form_button")
                            ) {
                                Text(copy.cancelSubmitFormBtn, color = StatusError)
                            }
                        }
                    }
                }
            }

            // Verification Screenshot Preview
            val decodedBitmap = remember(workflow.screenshotBase64) {
                if (workflow.screenshotBase64.isBlank()) null
                else runCatching {
                    val bytes = Base64.decode(workflow.screenshotBase64, Base64.DEFAULT)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                }.getOrNull()
            }
            if (decodedBitmap != null) {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = ObsidianSurfaceVariant),
                    border = BorderStroke(1.dp, ObsidianOutline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Browser Screenshot Verification",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Image(
                            bitmap = decodedBitmap,
                            contentDescription = stringResource(R.string.cd_cloud_screenshot),
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                        )
                    }
                }
            }

            // Extracted Summary / Headings / YouTube Results / Source Links
            if (workflow.extractedSummary.isNotBlank() ||
                workflow.extractedHeadings.isNotEmpty() ||
                workflow.youtubeVideos.isNotEmpty() ||
                workflow.results.isNotEmpty() ||
                workflow.honestStatusNote.isNotBlank()
            ) {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = ObsidianSurfaceVariant),
                    border = BorderStroke(1.dp, ObsidianOutline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (workflow.extractedSummary.isNotBlank()) {
                            Text(
                                text = workflow.extractedSummary,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        } else if (workflow.honestStatusNote.isNotBlank()) {
                            Text(
                                text = workflow.honestStatusNote,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (workflow.barrierDetected) StatusWarning else MaterialTheme.colorScheme.onSurface
                            )
                        }

                        if (workflow.extractedHeadings.isNotEmpty()) {
                            Text(
                                text = "Extracted Headings",
                                style = MaterialTheme.typography.labelLarge,
                                color = SophiaSkyBlue
                            )
                            workflow.extractedHeadings.take(6).forEach { heading ->
                                Text(
                                    text = "• $heading",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (workflow.youtubeVideos.isNotEmpty()) {
                            Text(
                                text = "YouTube Results (${workflow.youtubeVideos.size})",
                                style = MaterialTheme.typography.labelLarge,
                                color = SophiaViolet
                            )
                            workflow.youtubeVideos.forEach { vid ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = ObsidianSurfaceHigh,
                                    onClick = { if (vid.url.startsWith("http")) onOpenExternalUrl(vid.url) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = vid.title,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            if (vid.channel.isNotBlank()) {
                                                Text(
                                                    text = vid.channel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = SophiaSkyBlue
                                                )
                                            }
                                            if (vid.description.isNotBlank()) {
                                                Text(
                                                    text = vid.description,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        Icon(
                                            imageVector = Icons.Default.OpenInNew,
                                            contentDescription = "Open YouTube video",
                                            tint = SophiaSkyBlue,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (workflow.sourceUrls.isNotEmpty()) {
                            Text(
                                text = "Source Links",
                                style = MaterialTheme.typography.labelLarge,
                                color = SophiaSkyBlue
                            )
                            workflow.sourceUrls.distinct().take(6).forEach { srcUrl ->
                                TextButton(
                                    onClick = { onOpenExternalUrl(srcUrl) },
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                                ) {
                                    Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = srcUrl,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        } else if (workflow.handoffUrl.startsWith("http")) {
                            OutlinedButton(
                                onClick = { onOpenExternalUrl(workflow.handoffUrl) },
                                border = BorderStroke(1.dp, SophiaSkyBlue)
                            ) {
                                Icon(Icons.Default.OpenInNew, contentDescription = null, tint = SophiaSkyBlue, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Open in Phone Browser", color = SophiaSkyBlue)
                            }
                        }
                    }
                }
            }

            // Saved Research Notes from Firestore
            if (uiState.researchNotes.isNotEmpty()) {
                Text(
                    text = copy.researchNotesTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                uiState.researchNotes.take(5).forEach { note ->
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = ObsidianSurfaceVariant),
                        border = BorderStroke(1.dp, ObsidianOutline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = note.query,
                                style = MaterialTheme.typography.titleSmall,
                                color = SophiaViolet
                            )
                            Text(
                                text = note.summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 6,
                                overflow = TextOverflow.Ellipsis
                            )
                            note.sourceUrls.take(3).forEach { u ->
                                TextButton(
                                    onClick = { onOpenExternalUrl(u) },
                                    contentPadding = PaddingValues(0.dp)
                                ) {
                                    Text(u, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
                }
            }
        }
    }
}

@Composable
private fun StatusBadgeChip(
    color: Color,
    label: String,
    onClick: (() -> Unit)? = null
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = ObsidianSurfaceVariant,
        border = BorderStroke(1.dp, color.copy(alpha = 0.5f)),
        onClick = onClick ?: {}
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            StatusDot(color = color)
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun BrowserControlChip(
    label: String,
    icon: ImageVector,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ObsidianSurfaceHigh,
        border = BorderStroke(1.dp, ObsidianOutline),
        onClick = onClick,
        modifier = Modifier.testTag(tag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = SophiaSkyBlue,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun StepMiniRow(icon: ImageVector, tint: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
