package com.example.sophia.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.sophia.model.AiBrainState
import com.example.sophia.model.AppLanguage
import com.example.sophia.model.BrowserThemeMode
import com.example.sophia.model.CloudBrowserStatus
import com.example.sophia.model.OperatingMode
import com.example.sophia.ui.SophiaCopy
import com.example.sophia.ui.SophiaUiState
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.SophiaSkyBlue
import com.example.ui.theme.SophiaViolet
import com.example.ui.theme.SophiaVioletContainer
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusSuccessContainer
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.StatusWarningContainer
import java.util.Locale

private val GEMINI_MODEL_OPTIONS = listOf(
    "gemini-4-hydrogen",
    "gemini-3.5-flash-lite",
    "gemini-3.8-flash"
)

@Composable
fun SettingsScreen(
    uiState: SophiaUiState,
    copy: SophiaCopy,
    onLanguageSelected: (AppLanguage) -> Unit,
    onSignInWithGoogle: () -> Unit,
    onSignOut: () -> Unit,
    onSaveCloudBackendUrl: (String) -> Unit,
    onTestCloudBackend: (String) -> Unit,
    onAiBrainEnabledChanged: (Boolean) -> Unit,
    onModelSelected: (String) -> Unit,
    onTestGeminiConnection: () -> Unit,
    onFloatingPopupChanged: (Boolean) -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onTtsEnabledChanged: (Boolean) -> Unit,
    onTtsRateChanged: (Float) -> Unit,
    onTtsPitchChanged: (Float) -> Unit,
    onTestVoice: () -> Unit,
    onConfirmExternalChanged: (Boolean) -> Unit,
    onSaveHistoryChanged: (Boolean) -> Unit,
    onRequestMicPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onClearChat: () -> Unit,
    onClearTasks: () -> Unit,
    onOperatingModeChanged: (OperatingMode) -> Unit = {},
    onBrowserThemeChanged: (BrowserThemeMode) -> Unit = {},
    onBrowserDesktopDefaultChanged: (Boolean) -> Unit = {},
    onBrowserJsChanged: (Boolean) -> Unit = {},
    onBrowserCookiesChanged: (Boolean) -> Unit = {},
    onBrowserThirdPartyCookiesChanged: (Boolean) -> Unit = {},
    onBrowserTextZoomChanged: (Int) -> Unit = {},
    onClearBrowserHistory: () -> Unit = {},
    onClearBrowserCache: () -> Unit = {},
    onConnectGmail: () -> Unit = {},
    onCheckGmailOtp: () -> Unit = {},
    onDisconnectGmail: () -> Unit = {},
    onOpenAccessibilitySettings: () -> Unit = {},
    onOpenNotificationAccessSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var confirmClearType by remember { mutableStateOf<String?>(null) }
    val settings = uiState.settings
    var backendUrlInput by remember(settings.cloudBackendUrl) { mutableStateOf(settings.cloudBackendUrl) }
    LaunchedEffect(settings.cloudBackendUrl) {
        if (backendUrlInput.isBlank() && settings.cloudBackendUrl.isNotBlank()) {
            backendUrlInput = settings.cloudBackendUrl
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = copy.settingsTab,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground
            )

            // 0a. Google Sign-In & Firestore Account Card (Phase 3)
            SettingsSectionCard(
                title = copy.googleAuthSection,
                icon = Icons.Default.AccountCircle
            ) {
                val user = uiState.authUser
                if (user == null) {
                    Text(
                        text = "Sign in with Google to sync task history & research notes securely with Firestore and authenticate Cloud Browser automation.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = onSignInWithGoogle,
                        colors = ButtonDefaults.buttonColors(containerColor = SophiaViolet),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("google_sign_in_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.AccountCircle,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(copy.signInGoogleButton)
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = user.displayName,
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = user.email.ifBlank { user.uid },
                                style = MaterialTheme.typography.bodySmall,
                                color = SophiaSkyBlue
                            )
                        }
                        OutlinedButton(
                            onClick = onSignOut,
                            border = BorderStroke(1.dp, StatusError.copy(alpha = 0.7f)),
                            modifier = Modifier.testTag("google_sign_out_button")
                        ) {
                            Text(copy.signOutButton, color = StatusError)
                        }
                    }
                }
            }

            // 0b. Cloud Browser Backend URL Card (Phase 3 Playwright)
            SettingsSectionCard(
                title = copy.cloudBackendSection,
                icon = Icons.Default.Cloud
            ) {
                OutlinedTextField(
                    value = backendUrlInput,
                    onValueChange = { backendUrlInput = it },
                    placeholder = { Text(copy.cloudBackendUrlHint) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SophiaViolet,
                        unfocusedBorderColor = ObsidianOutline,
                        focusedContainerColor = ObsidianSurfaceHigh,
                        unfocusedContainerColor = ObsidianSurfaceHigh
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("cloud_backend_url_input")
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { onSaveCloudBackendUrl(backendUrlInput) },
                        colors = ButtonDefaults.buttonColors(containerColor = SophiaViolet),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("save_backend_url_button")
                    ) {
                        Text(copy.saveUrlButton)
                    }
                    OutlinedButton(
                        onClick = { onTestCloudBackend(backendUrlInput) },
                        border = BorderStroke(1.dp, SophiaSkyBlue.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("test_backend_button")
                    ) {
                        Text(copy.testBackendButton, color = SophiaSkyBlue)
                    }
                }

                if (uiState.backendHealthDetail.isNotBlank() || uiState.cloudBrowserStatus != CloudBrowserStatus.NOT_CONFIGURED) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ObsidianSurfaceHigh
                    ) {
                        Text(
                            text = uiState.backendHealthDetail.ifBlank { uiState.cloudBrowserStatus.name },
                            style = MaterialTheme.typography.bodySmall,
                            color = when (uiState.cloudBrowserStatus) {
                                CloudBrowserStatus.CONNECTED -> StatusSuccess
                                CloudBrowserStatus.ERROR -> StatusError
                                CloudBrowserStatus.CONNECTING -> SophiaSkyBlue
                                CloudBrowserStatus.NOT_CONFIGURED -> StatusWarning
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp)
                        )
                    }
                }
            }

            // 0c. Dual Operator Mode Card
            SettingsSectionCard(
                title = copy.operatingModeSection,
                icon = Icons.Default.Tune
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OperatingMode.entries.forEach { mode ->
                        val selected = settings.operatingMode == mode
                        FilterChip(
                            selected = selected,
                            onClick = { onOperatingModeChanged(mode) },
                            label = { Text(mode.localizedLabel(settings.language)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SophiaVioletContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                containerColor = ObsidianSurfaceHigh
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = ObsidianOutline,
                                selectedBorderColor = SophiaViolet
                            ),
                            modifier = Modifier.testTag("settings_mode_${mode.name.lowercase()}")
                        )
                    }
                }
            }

            // 0d. Built-in Browser Preferences (₹0 Local WebView)
            SettingsSectionCard(
                title = copy.browserSettingsLabel,
                icon = Icons.Default.Public
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    BrowserThemeMode.entries.forEach { themeMode ->
                        val selected = settings.browserThemeMode == themeMode
                        FilterChip(
                            selected = selected,
                            onClick = { onBrowserThemeChanged(themeMode) },
                            label = { Text(themeMode.name) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SophiaVioletContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                containerColor = ObsidianSurfaceHigh
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = ObsidianOutline,
                                selectedBorderColor = SophiaViolet
                            )
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(copy.desktopModeLabel, style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = settings.browserDesktopDefault,
                        onCheckedChange = onBrowserDesktopDefaultChanged
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("JavaScript Enabled", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = settings.browserJavascriptEnabled,
                        onCheckedChange = onBrowserJsChanged
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Allow Cookies", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = settings.browserCookiesEnabled,
                        onCheckedChange = onBrowserCookiesChanged
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Allow 3rd-Party Cookies", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = settings.browserThirdPartyCookies,
                        onCheckedChange = onBrowserThirdPartyCookiesChanged
                    )
                }
                Text(
                    text = "Text Zoom: ${settings.browserTextZoom}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = settings.browserTextZoom.toFloat(),
                    onValueChange = { onBrowserTextZoomChanged(it.toInt()) },
                    valueRange = 75f..160f,
                    colors = SliderDefaults.colors(
                        thumbColor = SophiaSkyBlue,
                        activeTrackColor = SophiaSkyBlue
                    )
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = onClearBrowserHistory,
                        border = BorderStroke(1.dp, ObsidianOutline),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Clear History")
                    }
                    OutlinedButton(
                        onClick = onClearBrowserCache,
                        border = BorderStroke(1.dp, StatusError.copy(alpha = 0.6f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Clear Cache", color = StatusError)
                    }
                }
            }

            // 0e. Gmail Read-Only Integration (Ephemeral OTP Notices)
            SettingsSectionCard(
                title = copy.gmailSection,
                icon = Icons.Default.MarkEmailRead
            ) {
                Text(
                    text = uiState.gmailState.statusMessage.ifBlank {
                        "Read-only Gmail access checks recent verification notices in memory when you ask. OTPs are never stored in databases or logs."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (uiState.gmailState.connected) StatusSuccess else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                if (!uiState.gmailState.connected) {
                    Button(
                        onClick = onConnectGmail,
                        colors = ButtonDefaults.buttonColors(containerColor = SophiaViolet),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("connect_gmail_button")
                    ) {
                        Text(copy.connectGmailBtn)
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = onCheckGmailOtp,
                            colors = ButtonDefaults.buttonColors(containerColor = SophiaSkyBlue),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("check_gmail_otp_button")
                        ) {
                            Text(copy.checkOtpBtn)
                        }
                        OutlinedButton(
                            onClick = onDisconnectGmail,
                            border = BorderStroke(1.dp, StatusError.copy(alpha = 0.7f)),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("disconnect_gmail_button")
                        ) {
                            Text(copy.disconnectGmailBtn, color = StatusError)
                        }
                    }
                }
            }

            // 0f. Optional Android Helpers (Accessibility & Notification Access - OFF by default)
            SettingsSectionCard(
                title = copy.optionalHelpersSection,
                icon = Icons.Default.AccessibilityNew
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(copy.accessibilityHelperLabel, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = if (uiState.hasAccessibilityEnabled) copy.grantedLabel else copy.notGrantedLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (uiState.hasAccessibilityEnabled) StatusSuccess else StatusWarning
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenAccessibilitySettings,
                        border = BorderStroke(1.dp, ObsidianOutline),
                        modifier = Modifier.testTag("open_accessibility_settings_button")
                    ) {
                        Text(copy.openSettingsBtn)
                    }
                }

                HorizontalDivider(color = ObsidianOutline, modifier = Modifier.padding(vertical = 10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(copy.notificationAccessLabel, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = if (uiState.hasNotificationAccess) copy.grantedLabel else copy.notGrantedLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (uiState.hasNotificationAccess) StatusSuccess else StatusWarning
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenNotificationAccessSettings,
                        border = BorderStroke(1.dp, ObsidianOutline),
                        modifier = Modifier.testTag("open_notification_access_button")
                    ) {
                        Text(copy.openSettingsBtn)
                    }
                }
            }

            // 1. Language Card
            SettingsSectionCard(
                title = copy.languageSection,
                icon = Icons.Default.Language
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AppLanguage.entries.forEach { lang ->
                        val selected = settings.language == lang
                        FilterChip(
                            selected = selected,
                            onClick = { onLanguageSelected(lang) },
                            label = { Text(lang.displayName) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SophiaVioletContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                containerColor = ObsidianSurfaceHigh
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = ObsidianOutline,
                                selectedBorderColor = SophiaViolet
                            ),
                            modifier = Modifier.testTag("lang_chip_${lang.code}")
                        )
                    }
                }
            }

            // 2. Gemini AI Brain Card (Phase 2)
            SettingsSectionCard(
                title = copy.aiBrainSection,
                icon = Icons.Default.Psychology
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = copy.aiBrainToggleLabel,
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = copy.aiBrainToggleDesc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = settings.aiBrainEnabled,
                        onCheckedChange = onAiBrainEnabledChanged,
                        colors = SwitchDefaults.colors(checkedThumbColor = SophiaViolet),
                        modifier = Modifier.testTag("ai_brain_enabled_switch")
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = copy.aiModelLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GEMINI_MODEL_OPTIONS.forEach { modelId ->
                        val selected = settings.selectedModelId == modelId
                        FilterChip(
                            selected = selected,
                            onClick = { onModelSelected(modelId) },
                            label = { Text(modelId) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SophiaVioletContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                containerColor = ObsidianSurfaceHigh
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = ObsidianOutline,
                                selectedBorderColor = SophiaViolet
                            ),
                            modifier = Modifier.testTag("model_chip_$modelId")
                        )
                    }
                }

                if (uiState.aiStatusDetail.isNotBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ObsidianSurfaceHigh
                    ) {
                        Text(
                            text = uiState.aiStatusDetail,
                            style = MaterialTheme.typography.bodySmall,
                            color = when (uiState.aiBrainState) {
                                AiBrainState.ERROR -> StatusError
                                AiBrainState.OFFLINE_FALLBACK -> StatusWarning
                                else -> StatusSuccess
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onTestGeminiConnection,
                    border = BorderStroke(1.dp, SophiaSkyBlue.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("test_gemini_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Psychology,
                        contentDescription = null,
                        tint = SophiaSkyBlue,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(copy.testGeminiButton, color = SophiaSkyBlue)
                }
            }

            // 3. Floating Sophia Popup Card (Phase 2 Module 3)
            SettingsSectionCard(
                title = copy.floatingSection,
                icon = Icons.Default.Layers
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = copy.floatingToggleLabel,
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = copy.floatingToggleDesc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = settings.floatingPopupEnabled,
                        onCheckedChange = onFloatingPopupChanged,
                        colors = SwitchDefaults.colors(checkedThumbColor = SophiaViolet),
                        modifier = Modifier.testTag("floating_popup_switch")
                    )
                }

                HorizontalDivider(
                    color = ObsidianOutline,
                    modifier = Modifier.padding(vertical = 12.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = copy.overlayPermissionLabel,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (uiState.hasOverlayPermission) StatusSuccessContainer else StatusWarningContainer
                            ) {
                                Text(
                                    text = if (uiState.hasOverlayPermission) copy.grantedLabel else copy.notGrantedLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (uiState.hasOverlayPermission) StatusSuccess else StatusWarning,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = ObsidianSurfaceHigh
                            ) {
                                Text(
                                    text = "${copy.floatingServiceLabel}: " +
                                        if (uiState.floatingServiceRunning) copy.serviceActiveLabel else copy.serviceStoppedLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (uiState.floatingServiceRunning) SophiaSkyBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = onOpenOverlaySettings,
                        border = BorderStroke(1.dp, ObsidianOutline),
                        modifier = Modifier.testTag("open_overlay_settings_button")
                    ) {
                        Text(copy.openOverlaySettingsBtn)
                    }
                }
            }

            // 4. Voice & TTS Card
            SettingsSectionCard(
                title = copy.voiceSection,
                icon = Icons.AutoMirrored.Filled.VolumeUp
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = copy.ttsToggleLabel,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = settings.ttsEnabled,
                        onCheckedChange = onTtsEnabledChanged,
                        colors = SwitchDefaults.colors(checkedThumbColor = SophiaViolet),
                        modifier = Modifier.testTag("tts_enabled_switch")
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "${copy.ttsRateLabel}: ${String.format(Locale.US, "%.1fx", settings.ttsSpeechRate)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = settings.ttsSpeechRate,
                    onValueChange = onTtsRateChanged,
                    valueRange = 0.6f..1.6f,
                    colors = SliderDefaults.colors(
                        thumbColor = SophiaViolet,
                        activeTrackColor = SophiaViolet
                    ),
                    modifier = Modifier.testTag("tts_rate_slider")
                )

                Text(
                    text = "${copy.ttsPitchLabel}: ${String.format(Locale.US, "%.1fx", settings.ttsPitch)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = settings.ttsPitch,
                    onValueChange = onTtsPitchChanged,
                    valueRange = 0.7f..1.4f,
                    colors = SliderDefaults.colors(
                        thumbColor = SophiaSkyBlue,
                        activeTrackColor = SophiaSkyBlue
                    ),
                    modifier = Modifier.testTag("tts_pitch_slider")
                )

                Spacer(modifier = Modifier.height(6.dp))
                OutlinedButton(
                    onClick = onTestVoice,
                    border = BorderStroke(1.dp, SophiaViolet.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("test_voice_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = null,
                        tint = SophiaViolet,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(copy.testVoiceButton, color = SophiaViolet)
                }
            }

            // 5. Safety & Permissions Card
            SettingsSectionCard(
                title = copy.safetySection,
                icon = Icons.Default.Security
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = copy.confirmExternalLabel,
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = copy.confirmExternalDesc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = settings.confirmBeforeExternalAction,
                        onCheckedChange = onConfirmExternalChanged,
                        modifier = Modifier.testTag("confirm_external_switch")
                    )
                }

                HorizontalDivider(
                    color = ObsidianOutline,
                    modifier = Modifier.padding(vertical = 12.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = copy.saveHistoryLabel,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = settings.saveHistoryLocally,
                        onCheckedChange = onSaveHistoryChanged,
                        modifier = Modifier.testTag("save_history_switch")
                    )
                }

                HorizontalDivider(
                    color = ObsidianOutline,
                    modifier = Modifier.padding(vertical = 12.dp)
                )

                // Live Microphone Permission Status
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
                            imageVector = Icons.Default.Mic,
                            contentDescription = null,
                            tint = if (uiState.hasMicPermission) StatusSuccess else StatusWarning,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = copy.micPermissionLabel,
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (uiState.hasMicPermission) StatusSuccessContainer else StatusWarningContainer
                            ) {
                                Text(
                                    text = if (uiState.hasMicPermission) copy.grantedLabel else copy.notGrantedLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (uiState.hasMicPermission) StatusSuccess else StatusWarning,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    if (!uiState.hasMicPermission) {
                        Button(
                            onClick = onRequestMicPermission,
                            colors = ButtonDefaults.buttonColors(containerColor = SophiaViolet),
                            modifier = Modifier.testTag("grant_mic_button")
                        ) {
                            Text(copy.grantPermissionBtn)
                        }
                    } else {
                        OutlinedButton(
                            onClick = onOpenAppSettings,
                            border = BorderStroke(1.dp, ObsidianOutline),
                            modifier = Modifier.testTag("open_app_settings_button")
                        ) {
                            Text(copy.openAppSettingsBtn)
                        }
                    }
                }
            }

            // 6. Data Controls Card
            SettingsSectionCard(
                title = copy.dataControlSection,
                icon = Icons.Default.DeleteForever
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = { confirmClearType = "chat" },
                        border = BorderStroke(1.dp, StatusError.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("clear_chat_button")
                    ) {
                        Text(copy.clearChatBtn, color = StatusError)
                    }
                    OutlinedButton(
                        onClick = { confirmClearType = "tasks" },
                        border = BorderStroke(1.dp, StatusError.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("clear_tasks_button")
                    ) {
                        Text(copy.clearTasksBtn, color = StatusError)
                    }
                }
            }

            // 7. Device & Phase 3 Transparency Card
            SettingsSectionCard(
                title = copy.deviceSection,
                icon = Icons.Default.PhoneAndroid
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    InfoRow("Device", uiState.deviceSummary.modelName)
                    InfoRow("OS", uiState.deviceSummary.androidVersion)
                    InfoRow("Active Phase", "Phase 3 — Cloud Browser + Gemini AI + 3D Avatar")
                    InfoRow("AI Backend", "Firebase AI Logic (${settings.selectedModelId})")
                    InfoRow("Cloud Browser", uiState.cloudBrowserStatus.name)
                    InfoRow(
                        "Voice Recognition",
                        if (uiState.voiceStatus.speechRecognitionAvailable) "Available" else "Text Mode Fallback"
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ObsidianSurfaceHigh
                ) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            tint = StatusSuccess,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = copy.freeFirstNotice,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = SophiaSkyBlue,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = copy.nextPhaseNotice,
                        style = MaterialTheme.typography.bodySmall,
                        color = SophiaSkyBlue
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (confirmClearType != null) {
        val isChat = confirmClearType == "chat"
        AlertDialog(
            onDismissRequest = { confirmClearType = null },
            containerColor = ObsidianSurfaceVariant,
            title = {
                Text(if (isChat) copy.clearChatBtn else copy.clearTasksBtn)
            },
            text = {
                Text(
                    if (uiState.settings.language == AppLanguage.HINDI) {
                        "यह आपके फ़ोन की लोकल Room Database हिस्ट्री को स्थायी रूप से मिटा देगा। क्या आप जारी रखना चाहते हैं?"
                    } else {
                        "This permanently deletes the local Room database records on your phone. Continue?"
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (isChat) onClearChat() else onClearTasks()
                        confirmClearType = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusError)
                ) {
                    Text(copy.approveButton)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearType = null }) {
                    Text(copy.cancelButton)
                }
            }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = ObsidianSurfaceVariant),
        border = BorderStroke(1.dp, ObsidianOutline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = SophiaViolet,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
