package com.example.sophia.ui

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.result.IntentSenderRequest
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.sophia.agent.DeviceSummary
import com.example.sophia.agent.SophiaAgentEngine
import com.example.sophia.agent.SophiaEngineSnapshot
import com.example.sophia.auth.SophiaAuthUser
import com.example.sophia.browser.BrowserFileUploadRequest
import com.example.sophia.browser.BuiltInBrowserManager
import com.example.sophia.data.remote.AutomationHistoryRecord
import com.example.sophia.data.remote.ResearchNoteRecord
import com.example.sophia.floating.SophiaFloatingService
import com.example.sophia.model.ActionType
import com.example.sophia.model.AiBrainState
import com.example.sophia.model.AppLanguage
import com.example.sophia.model.AvatarAnimationState
import com.example.sophia.model.BrowserBookmark
import com.example.sophia.model.BrowserDownloadItem
import com.example.sophia.model.BrowserHistoryEntry
import com.example.sophia.model.BrowserTabState
import com.example.sophia.model.BrowserThemeMode
import com.example.sophia.model.BrowserWorkflowState
import com.example.sophia.model.ChatMessage
import com.example.sophia.model.CloudBrowserStatus
import com.example.sophia.model.GmailConnectionState
import com.example.sophia.model.GmailOtpNotice
import com.example.sophia.model.InspectedPageContext
import com.example.sophia.model.LocalPhotoPickRequest
import com.example.sophia.model.OperatingMode
import com.example.sophia.model.SophiaSettings
import com.example.sophia.model.SophiaTab
import com.example.sophia.model.SophiaTask
import com.example.sophia.model.TaskStatus
import com.example.sophia.model.VoiceState
import com.example.sophia.model.VoiceUiStatus
import com.example.sophia.system.SophiaAccessibilityService
import com.example.sophia.system.SophiaNotificationListenerService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SophiaUiState(
    val selectedTab: SophiaTab = SophiaTab.HOME,
    val settings: SophiaSettings = SophiaSettings(),
    val messages: List<ChatMessage> = emptyList(),
    val tasks: List<SophiaTask> = emptyList(),
    val voiceStatus: VoiceUiStatus = VoiceUiStatus(),
    val avatarState: AvatarAnimationState = AvatarAnimationState.GREETING,
    val aiBrainState: AiBrainState = AiBrainState.READY,
    val aiStatusDetail: String = "",
    val browserWorkflow: BrowserWorkflowState = BrowserWorkflowState(),
    val hasMicPermission: Boolean = false,
    val hasOverlayPermission: Boolean = false,
    val hasAccessibilityEnabled: Boolean = false,
    val hasNotificationAccess: Boolean = false,
    val floatingServiceRunning: Boolean = false,
    val latestReplyPreview: String = "",
    val deviceSummary: DeviceSummary = DeviceSummary("Android Device", "Android", null),
    val bannerMessage: String? = null,
    // Phase 3 fields
    val authUser: SophiaAuthUser? = null,
    val cloudBrowserStatus: CloudBrowserStatus = CloudBrowserStatus.NOT_CONFIGURED,
    val backendHealthDetail: String = "",
    val firestoreTasks: List<AutomationHistoryRecord> = emptyList(),
    val researchNotes: List<ResearchNoteRecord> = emptyList(),
    // Built-in Browser + Gmail Ephemeral OTP + Photo Picker + File Upload
    val browserTabs: List<BrowserTabState> = emptyList(),
    val activeTabIndex: Int = 0,
    val inspectedPage: InspectedPageContext? = null,
    val bookmarks: List<BrowserBookmark> = emptyList(),
    val browserHistory: List<BrowserHistoryEntry> = emptyList(),
    val browserDownloads: List<BrowserDownloadItem> = emptyList(),
    val gmailState: GmailConnectionState = GmailConnectionState(),
    val ephemeralOtpNotice: GmailOtpNotice? = null,
    val pendingPhotoPickRequest: LocalPhotoPickRequest? = null,
    val pendingFileUpload: BrowserFileUploadRequest? = null
) {
    val hasActiveOperation: Boolean
        get() = voiceStatus.state == VoiceState.LISTENING ||
            voiceStatus.state == VoiceState.SPEAKING ||
            voiceStatus.state == VoiceState.PROCESSING ||
            aiBrainState == AiBrainState.THINKING ||
            browserWorkflow.isActive ||
            tasks.any {
                it.status == TaskStatus.RUNNING ||
                    it.status == TaskStatus.PLANNING ||
                    it.status == TaskStatus.VERIFYING
            }

    val latestActiveOrPendingTask: SophiaTask?
        get() = tasks.firstOrNull { it.status.isActive } ?: tasks.firstOrNull()
}

private data class LocalPermissionsState(
    val micGranted: Boolean,
    val overlayGranted: Boolean,
    val accessibilityGranted: Boolean,
    val notificationListenerGranted: Boolean
)

class SophiaViewModel(application: Application) : AndroidViewModel(application) {

    private val engine = SophiaAgentEngine.getInstance(application)
    val browserManager: BuiltInBrowserManager = engine.browserManager
    private val deviceSummary = engine.actionAdapter.readDeviceSummary()

    private val _selectedTab = MutableStateFlow(SophiaTab.HOME)
    private val _permissions = MutableStateFlow(readPermissions())
    private val _localBanner = MutableStateFlow<String?>(null)

    val uiState: StateFlow<SophiaUiState> = combine(
        engine.snapshot,
        _selectedTab,
        _permissions,
        engine.bannerMessage,
        _localBanner
    ) { snap: SophiaEngineSnapshot, tab, perms, engineBanner, localBanner ->
        SophiaUiState(
            selectedTab = tab,
            settings = snap.settings,
            messages = snap.messages,
            tasks = snap.tasks,
            voiceStatus = snap.voiceStatus,
            avatarState = snap.avatarState,
            aiBrainState = snap.aiBrainState,
            aiStatusDetail = snap.aiStatusDetail,
            browserWorkflow = snap.browserWorkflow,
            hasMicPermission = perms.micGranted,
            hasOverlayPermission = perms.overlayGranted,
            hasAccessibilityEnabled = perms.accessibilityGranted,
            hasNotificationAccess = perms.notificationListenerGranted,
            floatingServiceRunning = snap.floatingServiceRunning,
            latestReplyPreview = snap.latestReplyPreview,
            deviceSummary = deviceSummary,
            bannerMessage = localBanner ?: engineBanner,
            authUser = snap.authUser,
            cloudBrowserStatus = snap.cloudBrowserStatus,
            backendHealthDetail = snap.backendHealthDetail,
            firestoreTasks = snap.firestoreTasks,
            researchNotes = snap.researchNotes,
            browserTabs = snap.browserTabs,
            activeTabIndex = snap.activeTabIndex,
            inspectedPage = snap.inspectedPage,
            bookmarks = snap.bookmarks,
            browserHistory = snap.browserHistory,
            browserDownloads = snap.browserDownloads,
            gmailState = snap.gmailState,
            ephemeralOtpNotice = snap.ephemeralOtpNotice,
            pendingPhotoPickRequest = snap.pendingPhotoPickRequest,
            pendingFileUpload = snap.pendingFileUpload
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SophiaUiState(
            hasMicPermission = _permissions.value.micGranted,
            hasOverlayPermission = _permissions.value.overlayGranted,
            hasAccessibilityEnabled = _permissions.value.accessibilityGranted,
            hasNotificationAccess = _permissions.value.notificationListenerGranted,
            deviceSummary = deviceSummary,
            browserTabs = engine.snapshot.value.browserTabs,
            activeTabIndex = engine.snapshot.value.activeTabIndex
        )
    )

    fun selectTab(tab: SophiaTab) {
        _selectedTab.value = tab
    }

    fun dismissBanner() {
        _localBanner.value = null
        engine.dismissBanner()
    }

    fun refreshPermissions() {
        val current = readPermissions()
        _permissions.value = current
        if (current.overlayGranted && uiState.value.settings.floatingPopupEnabled && !uiState.value.floatingServiceRunning) {
            SophiaFloatingService.start(getApplication())
        }
    }

    fun refreshMicPermission() = refreshPermissions()

    fun onMicPermissionResult(granted: Boolean) {
        refreshPermissions()
        val lang = uiState.value.settings.language
        if (granted) {
            engine.startVoiceListening()
        } else {
            _localBanner.value = when (lang) {
                AppLanguage.HINDI -> "माइक्रोफ़ोन अनुमति नहीं मिली। आप टेक्स्ट कमांड इस्तेमाल कर सकते हैं या सेटिंग्स से अनुमति दें।"
                AppLanguage.HINGLISH -> "Microphone permission nahi mili. Aap text command use kar sakte hain ya Settings se allow karein."
                AppLanguage.ENGLISH -> "Microphone permission denied. You can still type commands or grant permission in Settings."
            }
        }
    }

    fun toggleVoiceListening() = engine.toggleVoiceListening()

    fun stopSpeaking() = engine.stopSpeaking()

    fun speakMessage(text: String) = engine.speakMessage(text)

    fun testVoiceOutput() = engine.testVoiceOutput()

    fun testGeminiConnection() = engine.testGeminiConnection()

    fun signInWithGoogle(activityContext: Context) = engine.signInWithGoogle(activityContext)

    fun signOut() = engine.signOut()

    fun setCloudBackendUrl(url: String) {
        viewModelScope.launch { engine.repository.setCloudBackendUrl(url.trim()) }
    }

    fun testCloudBackendConnection(urlOverride: String? = null) =
        engine.testCloudBackendConnection(urlOverride)

    fun previewAvatarAnimation(state: AvatarAnimationState) = engine.setManualAvatarPreview(state)

    fun dismissBrowserWorkflow() = engine.dismissBrowserWorkflow()

    fun emergencyStopAll() = engine.emergencyStopAll()

    fun submitCommand(rawCommand: String, isVoice: Boolean = false) =
        engine.submitCommand(rawCommand = rawCommand, isVoice = isVoice)

    fun approveTask(taskId: Long) = engine.approveTask(taskId)

    fun rejectTask(taskId: Long) = engine.rejectTask(taskId)

    fun pauseTask(taskId: Long) = engine.pauseTask(taskId)

    fun resumeTask(taskId: Long) = engine.resumeTask(taskId)

    fun cancelTask(taskId: Long) = engine.cancelTask(taskId)

    fun deleteTask(taskId: Long) = engine.deleteTask(taskId)

    fun retryTask(taskId: Long) = engine.retryTask(taskId)

    fun retryLatestWorkflow() = engine.retryLatestWorkflow()

    fun pauseActiveBrowserTask() = engine.pauseActiveBrowserTask()

    fun resumeActiveBrowserTask() = engine.resumeActiveBrowserTask()

    fun cancelActiveBrowserTask() = engine.cancelActiveBrowserTask()

    fun confirmBrowserFormSubmit() = engine.confirmBrowserFormSubmit()

    fun rejectBrowserFormSubmit() = engine.rejectBrowserFormSubmit()

    fun browserControlAction(controlAction: String, urlOrText: String = "") =
        engine.browserControlAction(controlAction, urlOrText)

    fun deleteFirestoreTask(docId: String) = engine.deleteFirestoreTask(docId)

    fun openExternalUrlInPhoneBrowser(url: String) {
        engine.actionAdapter.execute(
            actionType = ActionType.OPEN_BROWSER_URL,
            payload = url,
            language = uiState.value.settings.language
        )
    }

    // Dual Operator & Built-in Browser controls
    fun setOperatingMode(mode: OperatingMode) = engine.setOperatingMode(mode)

    fun clearEphemeralOtp() = engine.clearEphemeralOtp()

    fun dismissPhotoPickRequest() = engine.dismissPhotoPickRequest()

    fun onPhotoPickedResult(uris: List<Uri>) = engine.onPhotoPickedResult(uris)

    fun resolveBrowserFileUpload(uris: List<Uri>?) = engine.resolveBrowserFileUpload(uris)

    fun browserOpenUrl(rawInput: String) = engine.browserOpenUrl(rawInput)

    fun browserNewTab(privateMode: Boolean = false) = engine.browserNewTab(privateMode)

    fun browserCloseTab(tabId: String) = engine.browserCloseTab(tabId)

    fun browserSwitchTab(index: Int) = engine.browserSwitchTab(index)

    fun browserToggleDesktop() = engine.browserToggleDesktop()

    fun browserTogglePrivateTab() = engine.browserTogglePrivateTab()

    fun browserBookmarkActiveTab() = engine.browserBookmarkActiveTab()

    fun deleteBookmark(id: Long) = engine.deleteBookmark(id)

    fun clearBrowserHistory() = engine.clearBrowserHistory()

    fun clearBrowserDownloads() = engine.clearBrowserDownloads()

    fun clearBrowserCookiesAndCache() = engine.clearBrowserCookiesAndCache()

    // Gmail OAuth Read-Only
    fun startGmailConnect(activity: Activity, onNeedsResolution: (IntentSenderRequest) -> Unit) =
        engine.startGmailConnect(activity, onNeedsResolution)

    fun handleGmailConsentResult(activity: Activity, data: Intent?) =
        engine.handleGmailConsentResult(activity, data)

    fun disconnectGmail() = engine.disconnectGmail()

    fun checkGmailOtpNow() = engine.checkGmailOtpNow()

    // Optional Android Helpers (explicit settings jump)
    fun openAccessibilitySettings() {
        runCatching {
            getApplication<Application>().startActivity(SophiaAccessibilityService.openAccessibilitySettingsIntent())
        }
    }

    fun openNotificationAccessSettings() {
        runCatching {
            getApplication<Application>().startActivity(
                SophiaNotificationListenerService.openNotificationListenerSettingsIntent()
            )
        }
    }

    // Settings mutations
    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch { engine.repository.setLanguage(language) }
    }

    fun setTtsEnabled(enabled: Boolean) {
        if (!enabled) engine.stopSpeaking()
        viewModelScope.launch { engine.repository.setTtsEnabled(enabled) }
    }

    fun setTtsRate(rate: Float) {
        viewModelScope.launch { engine.repository.setTtsRate(rate) }
    }

    fun setTtsPitch(pitch: Float) {
        viewModelScope.launch { engine.repository.setTtsPitch(pitch) }
    }

    fun setConfirmExternal(confirm: Boolean) {
        viewModelScope.launch { engine.repository.setConfirmExternal(confirm) }
    }

    fun setSaveHistory(save: Boolean) {
        viewModelScope.launch { engine.repository.setSaveHistory(save) }
    }

    fun setAiBrainEnabled(enabled: Boolean) {
        viewModelScope.launch { engine.repository.setAiBrainEnabled(enabled) }
    }

    fun setSelectedModelId(modelId: String) {
        viewModelScope.launch { engine.repository.setSelectedModelId(modelId) }
    }

    fun setBrowserThemeMode(mode: BrowserThemeMode) {
        viewModelScope.launch { engine.repository.setBrowserThemeMode(mode) }
    }

    fun setBrowserDesktopDefault(enabled: Boolean) {
        viewModelScope.launch { engine.repository.setBrowserDesktopDefault(enabled) }
    }

    fun setBrowserJavascriptEnabled(enabled: Boolean) {
        viewModelScope.launch { engine.repository.setBrowserJavascriptEnabled(enabled) }
    }

    fun setBrowserCookiesEnabled(enabled: Boolean) {
        viewModelScope.launch { engine.repository.setBrowserCookiesEnabled(enabled) }
    }

    fun setBrowserThirdPartyCookies(enabled: Boolean) {
        viewModelScope.launch { engine.repository.setBrowserThirdPartyCookies(enabled) }
    }

    fun setBrowserTextZoom(zoom: Int) {
        viewModelScope.launch { engine.repository.setBrowserTextZoom(zoom) }
    }

    fun setFloatingPopupEnabled(enabled: Boolean) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            if (!enabled) {
                engine.repository.setFloatingPopupEnabled(false)
                SophiaFloatingService.stop(ctx)
                return@launch
            }
            if (!Settings.canDrawOverlays(ctx)) {
                engine.repository.setFloatingPopupEnabled(false)
                openOverlayPermissionSettings()
                _localBanner.value = when (uiState.value.settings.language) {
                    AppLanguage.HINDI -> "कृपया 'Display over other apps' की अनुमति दें, फिर Floating Sophia चालू करें।"
                    AppLanguage.HINGLISH -> "Kripya 'Display over other apps' permission allow karein, phir Floating Sophia on karein."
                    AppLanguage.ENGLISH -> "Please grant 'Display over other apps' permission, then toggle Floating Sophia on."
                }
                return@launch
            }
            engine.repository.setFloatingPopupEnabled(true)
            SophiaFloatingService.start(ctx)
        }
    }

    fun openOverlayPermissionSettings() {
        val ctx = getApplication<Application>()
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${ctx.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { ctx.startActivity(intent) }
    }

    fun clearChatHistory() = engine.clearChatHistory()

    fun clearTaskHistory() = engine.clearTaskHistory()

    fun openAppPermissionSettings() {
        engine.actionAdapter.execute(
            actionType = ActionType.OPEN_APP_SETTINGS,
            payload = "",
            language = uiState.value.settings.language
        )
    }

    private fun readPermissions(): LocalPermissionsState {
        val ctx = getApplication<Application>()
        return LocalPermissionsState(
            micGranted = engine.hasMicPermission(),
            overlayGranted = Settings.canDrawOverlays(ctx),
            accessibilityGranted = SophiaAccessibilityService.isEnabled(ctx),
            notificationListenerGranted = SophiaNotificationListenerService.isEnabled(ctx)
        )
    }
}

