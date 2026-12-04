package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Assignment
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.sophia.ai.configureAppCheck
import com.example.sophia.floating.SophiaFloatingService
import com.example.sophia.model.SophiaTab
import com.example.sophia.model.TaskStatus
import com.example.sophia.ui.SophiaViewModel
import com.example.sophia.ui.screens.AutomationDashboardScreen
import com.example.sophia.ui.screens.ConversationScreen
import com.example.sophia.ui.screens.HomeDashboardScreen
import com.example.sophia.ui.screens.SettingsScreen
import com.example.sophia.ui.screens.TasksScreen
import com.example.sophia.ui.sophiaCopyFor
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.SophiaTheme
import com.example.ui.theme.SophiaViolet
import com.example.ui.theme.SophiaVioletContainer
import com.example.ui.theme.StatusWarning

class MainActivity : ComponentActivity() {
    private val pendingOpenTab = mutableStateOf<SophiaTab?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // CRITICAL: Configure Firebase App Check BEFORE enableEdgeToEdge, setContent, or ViewModels.
        configureAppCheck(this, intent)
        updatePendingTabFromIntent(intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            SophiaAppRoot(
                requestedTab = pendingOpenTab.value,
                onConsumeRequestedTab = { pendingOpenTab.value = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        updatePendingTabFromIntent(intent)
    }

    private fun updatePendingTabFromIntent(intent: Intent?) {
        val target = intent?.getStringExtra(SophiaFloatingService.EXTRA_OPEN_TAB) ?: return
        if (target.equals("AUTOMATION", ignoreCase = true)) {
            pendingOpenTab.value = SophiaTab.AUTOMATION
        }
    }
}

private data class NavDestination(
    val tab: SophiaTab,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

@Composable
fun SophiaAppRoot(
    viewModel: SophiaViewModel = viewModel(),
    requestedTab: SophiaTab? = null,
    onConsumeRequestedTab: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val copy = remember(uiState.settings.language) { sophiaCopyFor(uiState.settings.language) }
    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current

    LaunchedEffect(requestedTab) {
        if (requestedTab != null) {
            viewModel.selectTab(requestedTab)
            onConsumeRequestedTab()
        }
    }

    // Refresh mic, overlay, accessibility, and notification access state when returning from Android Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onMicPermissionResult(granted)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        viewModel.setFloatingPopupEnabled(true)
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5)
    ) { uris ->
        viewModel.onPhotoPickedResult(uris)
    }

    val gmailConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        (context as? Activity)?.let { act ->
            viewModel.handleGmailConsentResult(act, result.data)
        }
    }

    val browserFileUploadLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        viewModel.resolveBrowserFileUpload(uris.takeIf { it.isNotEmpty() })
    }

    LaunchedEffect(uiState.pendingPhotoPickRequest?.id) {
        if (uiState.pendingPhotoPickRequest != null) {
            photoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
            )
            viewModel.dismissPhotoPickRequest()
        }
    }

    val handleMicClick: () -> Unit = {
        if (uiState.hasMicPermission) {
            viewModel.toggleVoiceListening()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val handleFloatingPopupToggle: (Boolean) -> Unit = { enabled ->
        if (!enabled) {
            viewModel.setFloatingPopupEnabled(false)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.setFloatingPopupEnabled(true)
        }
    }

    LaunchedEffect(uiState.bannerMessage) {
        val msg = uiState.bannerMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.dismissBanner()
    }

    // BackHandler for non-Home tabs to navigate cleanly back to Home
    BackHandler(enabled = uiState.selectedTab != SophiaTab.HOME) {
        viewModel.selectTab(SophiaTab.HOME)
    }

    val pendingApprovalCount = uiState.tasks.count { it.status == TaskStatus.AWAITING_APPROVAL }
    val pendingFormConfirmation = if (uiState.browserWorkflow.formPreview != null) 1 else 0

    val destinations = listOf(
        NavDestination(
            tab = SophiaTab.HOME,
            label = copy.homeTab,
            selectedIcon = Icons.Filled.GraphicEq,
            unselectedIcon = Icons.Outlined.GraphicEq,
            testTag = "nav_home"
        ),
        NavDestination(
            tab = SophiaTab.CHAT,
            label = copy.chatTab,
            selectedIcon = Icons.Filled.Forum,
            unselectedIcon = Icons.Outlined.Forum,
            testTag = "nav_chat"
        ),
        NavDestination(
            tab = SophiaTab.AUTOMATION,
            label = copy.automationTab,
            selectedIcon = Icons.Filled.Public,
            unselectedIcon = Icons.Outlined.Public,
            testTag = "nav_automation"
        ),
        NavDestination(
            tab = SophiaTab.TASKS,
            label = copy.tasksTab,
            selectedIcon = Icons.Filled.Assignment,
            unselectedIcon = Icons.Outlined.Assignment,
            testTag = "nav_tasks"
        ),
        NavDestination(
            tab = SophiaTab.SETTINGS,
            label = copy.settingsTab,
            selectedIcon = Icons.Filled.Tune,
            unselectedIcon = Icons.Outlined.Tune,
            testTag = "nav_settings"
        )
    )

    SophiaTheme(language = uiState.settings.language) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavigationRail = maxWidth >= 600.dp

            Scaffold(
                containerColor = ObsidianBackground,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (!useNavigationRail) {
                        NavigationBar(
                            containerColor = ObsidianSurface,
                            tonalElevation = 0.dp
                        ) {
                            destinations.forEach { dest ->
                                val selected = uiState.selectedTab == dest.tab
                                val badge = when (dest.tab) {
                                    SophiaTab.TASKS -> pendingApprovalCount
                                    SophiaTab.AUTOMATION -> pendingFormConfirmation
                                    else -> 0
                                }
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(dest.tab) },
                                    icon = {
                                        NavIconWithBadge(
                                            icon = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label,
                                            badgeCount = badge
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = dest.label,
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = SophiaViolet,
                                        selectedTextColor = SophiaViolet,
                                        indicatorColor = SophiaVioletContainer,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useNavigationRail) {
                        NavigationRail(containerColor = ObsidianSurface) {
                            destinations.forEach { dest ->
                                val selected = uiState.selectedTab == dest.tab
                                val badge = when (dest.tab) {
                                    SophiaTab.TASKS -> pendingApprovalCount
                                    SophiaTab.AUTOMATION -> pendingFormConfirmation
                                    else -> 0
                                }
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(dest.tab) },
                                    icon = {
                                        NavIconWithBadge(
                                            icon = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label,
                                            badgeCount = badge
                                        )
                                    },
                                    label = { Text(dest.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = SophiaViolet,
                                        selectedTextColor = SophiaViolet,
                                        indicatorColor = SophiaVioletContainer
                                    ),
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                        key(uiState.authUser?.uid ?: "guest") {
                            when (uiState.selectedTab) {
                                SophiaTab.HOME -> HomeDashboardScreen(
                                    uiState = uiState,
                                    copy = copy,
                                    onMicClick = handleMicClick,
                                    onStopVoice = viewModel::stopSpeaking,
                                    onEmergencyStop = viewModel::emergencyStopAll,
                                    onSubmitCommand = { viewModel.submitCommand(it, isVoice = false) },
                                    onPreviewAvatar = viewModel::previewAvatarAnimation,
                                    onDismissWorkflow = viewModel::dismissBrowserWorkflow,
                                    onApproveTask = viewModel::approveTask,
                                    onRejectTask = viewModel::rejectTask,
                                    onPauseTask = viewModel::pauseTask,
                                    onResumeTask = viewModel::resumeTask,
                                    onCancelTask = viewModel::cancelTask,
                                    onOperatingModeChange = viewModel::setOperatingMode,
                                    onDismissOtpNotice = viewModel::clearEphemeralOtp
                                )

                                SophiaTab.CHAT -> ConversationScreen(
                                    uiState = uiState,
                                    copy = copy,
                                    onMicClick = handleMicClick,
                                    onSubmitCommand = { viewModel.submitCommand(it, isVoice = false) },
                                    onSpeakText = viewModel::speakMessage
                                )

                                SophiaTab.AUTOMATION -> AutomationDashboardScreen(
                                    uiState = uiState,
                                    copy = copy,
                                    browserManager = viewModel.browserManager,
                                    onOpenBrowserUrl = viewModel::browserOpenUrl,
                                    onNewBrowserTab = viewModel::browserNewTab,
                                    onCloseBrowserTab = viewModel::browserCloseTab,
                                    onSwitchBrowserTab = viewModel::browserSwitchTab,
                                    onToggleBrowserDesktop = viewModel::browserToggleDesktop,
                                    onBookmarkBrowserPage = viewModel::browserBookmarkActiveTab,
                                    onDeleteBookmark = viewModel::deleteBookmark,
                                    onClearBrowserHistory = viewModel::clearBrowserHistory,
                                    onClearBrowserDownloads = viewModel::clearBrowserDownloads,
                                    onClearBrowserCookiesAndCache = viewModel::clearBrowserCookiesAndCache,
                                    onLaunchFilePicker = {
                                        val types = uiState.pendingFileUpload?.acceptTypes
                                            ?.takeIf { it.isNotEmpty() }
                                            ?.toTypedArray()
                                            ?: arrayOf("*/*")
                                        browserFileUploadLauncher.launch(types)
                                    },
                                    onCancelFileUpload = { viewModel.resolveBrowserFileUpload(null) },
                                    onSubmitCommand = { viewModel.submitCommand(it, isVoice = false) },
                                    onBrowserControl = viewModel::browserControlAction,
                                    onPauseWorkflow = viewModel::pauseActiveBrowserTask,
                                    onResumeWorkflow = viewModel::resumeActiveBrowserTask,
                                    onCancelWorkflow = viewModel::cancelActiveBrowserTask,
                                    onRetryWorkflow = viewModel::retryLatestWorkflow,
                                    onConfirmSubmitForm = viewModel::confirmBrowserFormSubmit,
                                    onCancelSubmitForm = viewModel::rejectBrowserFormSubmit,
                                    onOpenExternalUrl = viewModel::openExternalUrlInPhoneBrowser,
                                    onSignInClick = { viewModel.signInWithGoogle(context) },
                                    onGoToSettings = { viewModel.selectTab(SophiaTab.SETTINGS) }
                                )

                                SophiaTab.TASKS -> TasksScreen(
                                    uiState = uiState,
                                    copy = copy,
                                    onEmergencyStop = viewModel::emergencyStopAll,
                                    onApproveTask = viewModel::approveTask,
                                    onRejectTask = viewModel::rejectTask,
                                    onPauseTask = viewModel::pauseTask,
                                    onResumeTask = viewModel::resumeTask,
                                    onCancelTask = viewModel::cancelTask,
                                    onDeleteTask = viewModel::deleteTask,
                                    onRetryTask = viewModel::retryTask,
                                    onClearHistory = viewModel::clearTaskHistory,
                                    onOpenExternalUrl = viewModel::openExternalUrlInPhoneBrowser
                                )

                                SophiaTab.SETTINGS -> SettingsScreen(
                                    uiState = uiState,
                                    copy = copy,
                                    onLanguageSelected = viewModel::setLanguage,
                                    onSignInWithGoogle = { viewModel.signInWithGoogle(context) },
                                    onSignOut = viewModel::signOut,
                                    onSaveCloudBackendUrl = viewModel::setCloudBackendUrl,
                                    onTestCloudBackend = { url -> viewModel.testCloudBackendConnection(url) },
                                    onAiBrainEnabledChanged = viewModel::setAiBrainEnabled,
                                    onModelSelected = viewModel::setSelectedModelId,
                                    onTestGeminiConnection = viewModel::testGeminiConnection,
                                    onFloatingPopupChanged = handleFloatingPopupToggle,
                                    onOpenOverlaySettings = viewModel::openOverlayPermissionSettings,
                                    onTtsEnabledChanged = viewModel::setTtsEnabled,
                                    onTtsRateChanged = viewModel::setTtsRate,
                                    onTtsPitchChanged = viewModel::setTtsPitch,
                                    onTestVoice = viewModel::testVoiceOutput,
                                    onConfirmExternalChanged = viewModel::setConfirmExternal,
                                    onSaveHistoryChanged = viewModel::setSaveHistory,
                                    onRequestMicPermission = {
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    },
                                    onOpenAppSettings = viewModel::openAppPermissionSettings,
                                    onClearChat = viewModel::clearChatHistory,
                                    onClearTasks = viewModel::clearTaskHistory,
                                    onOperatingModeChanged = viewModel::setOperatingMode,
                                    onBrowserThemeChanged = viewModel::setBrowserThemeMode,
                                    onBrowserDesktopDefaultChanged = viewModel::setBrowserDesktopDefault,
                                    onBrowserJsChanged = viewModel::setBrowserJavascriptEnabled,
                                    onBrowserCookiesChanged = viewModel::setBrowserCookiesEnabled,
                                    onBrowserThirdPartyCookiesChanged = viewModel::setBrowserThirdPartyCookies,
                                    onBrowserTextZoomChanged = viewModel::setBrowserTextZoom,
                                    onClearBrowserHistory = viewModel::clearBrowserHistory,
                                    onClearBrowserCache = viewModel::clearBrowserCookiesAndCache,
                                    onConnectGmail = {
                                        (context as? Activity)?.let { act ->
                                            viewModel.startGmailConnect(act) { req ->
                                                gmailConsentLauncher.launch(req)
                                            }
                                        }
                                    },
                                    onCheckGmailOtp = viewModel::checkGmailOtpNow,
                                    onDisconnectGmail = viewModel::disconnectGmail,
                                    onOpenAccessibilitySettings = viewModel::openAccessibilitySettings,
                                    onOpenNotificationAccessSettings = viewModel::openNotificationAccessSettings
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NavIconWithBadge(
    icon: ImageVector,
    contentDescription: String,
    badgeCount: Int
) {
    if (badgeCount > 0) {
        BadgedBox(
            badge = {
                Badge(containerColor = StatusWarning, contentColor = ObsidianBackground) {
                    Text(badgeCount.toString())
                }
            }
        ) {
            Icon(imageVector = icon, contentDescription = contentDescription)
        }
    } else {
        Icon(imageVector = icon, contentDescription = contentDescription)
    }
}
