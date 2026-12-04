package com.example.sophia.agent

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.result.IntentSenderRequest
import androidx.core.content.ContextCompat
import com.example.sophia.ai.AiBrainResult
import com.example.sophia.ai.AiIntentType
import com.example.sophia.ai.BackendHealthResult
import com.example.sophia.ai.BrowserAgentStatus
import com.example.sophia.ai.BrowserSearchRequest
import com.example.sophia.ai.CloudBrowserAgent
import com.example.sophia.ai.GeminiAiBrainProvider
import com.example.sophia.ai.Phase2BrowserAgentStub
import com.example.sophia.ai.RemoteBrowserAction
import com.example.sophia.ai.RemoteBrowserRequest
import com.example.sophia.ai.RemoteBrowserTaskResponse
import com.example.sophia.ai.RemotePlaywrightBrowserAgent
import com.example.sophia.ai.SophiaAiProvider
import com.example.sophia.auth.SophiaAuthManager
import com.example.sophia.auth.SophiaAuthUser
import com.example.sophia.browser.BrowserFileUploadRequest
import com.example.sophia.browser.BuiltInBrowserManager
import com.example.sophia.browser.BuiltInBrowserOperator
import com.example.sophia.browser.SophiaWebViewJsBridge
import com.example.sophia.data.SophiaRepository
import com.example.sophia.data.local.SettingsDataStore
import com.example.sophia.data.local.SophiaDatabase
import com.example.sophia.data.remote.AutomationHistoryRecord
import com.example.sophia.data.remote.FirestoreHistoryRepository
import com.example.sophia.data.remote.ResearchNoteRecord
import com.example.sophia.gmail.GmailAuthLaunchResult
import com.example.sophia.gmail.GmailOAuthManager
import com.example.sophia.gmail.SophiaGmailClient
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
import com.example.sophia.model.PermissionLevel
import com.example.sophia.model.SophiaSettings
import com.example.sophia.model.SophiaTask
import com.example.sophia.model.StepStatus
import com.example.sophia.model.TaskStatus
import com.example.sophia.model.TaskStep
import com.example.sophia.model.VoiceState
import com.example.sophia.model.VoiceUiStatus
import com.example.sophia.voice.SophiaVoiceManager
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class SophiaEngineSnapshot(
    val settings: SophiaSettings = SophiaSettings(),
    val messages: List<ChatMessage> = emptyList(),
    val tasks: List<SophiaTask> = emptyList(),
    val voiceStatus: VoiceUiStatus = VoiceUiStatus(),
    val avatarState: AvatarAnimationState = AvatarAnimationState.GREETING,
    val aiBrainState: AiBrainState = AiBrainState.READY,
    val aiStatusDetail: String = "",
    val browserWorkflow: BrowserWorkflowState = BrowserWorkflowState(),
    val floatingServiceRunning: Boolean = false,
    val latestReplyPreview: String = "",
    // Phase 3 Auth, Cloud Browser Backend & Firestore State
    val authUser: SophiaAuthUser? = null,
    val cloudBrowserStatus: CloudBrowserStatus = CloudBrowserStatus.NOT_CONFIGURED,
    val backendHealthDetail: String = "",
    val firestoreTasks: List<AutomationHistoryRecord> = emptyList(),
    val researchNotes: List<ResearchNoteRecord> = emptyList(),
    // Final Upgrade: Built-in Browser + Gmail Ephemeral OTP + Photo Picker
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
)

/**
 * Single shared coordinator used by SophiaViewModel (Main App UI) and SophiaFloatingService
 * (System Overlay Popup), powering Phase 1 Local Foundation, Phase 2 Gemini AI + 3D Avatar +
 * Floating Overlay, and Phase 3 Cloud Browser Automation + Google Sign-In + Firestore Sync.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SophiaAgentEngine private constructor(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val database = SophiaDatabase.getInstance(appContext)
    private val settingsStore = SettingsDataStore(appContext)
    val repository = SophiaRepository(
        chatDao = database.chatMessageDao(),
        taskDao = database.taskDao(),
        settingsDataStore = settingsStore,
        bookmarkDao = database.bookmarkDao(),
        historyDao = database.historyDao(),
        downloadDao = database.downloadDao()
    )
    val actionAdapter = AndroidActionAdapter(appContext)
    val aiProvider: SophiaAiProvider = GeminiAiBrainProvider(appContext)
    val authManager = SophiaAuthManager(appContext)
    val firestoreHistory = FirestoreHistoryRepository(appContext)
    val gmailOAuth = GmailOAuthManager(appContext)
    private val gmailClient = SophiaGmailClient()

    val browserManager = BuiltInBrowserManager(
        appContext = appContext,
        onRecordHistory = { title, url ->
            scope.launch { repository.addHistoryEntry(title, url) }
        },
        onRecordDownload = { fileName, url, mimeType, status ->
            scope.launch { repository.recordDownload(fileName, url, mimeType, status) }
        }
    )
    private val builtInBrowserOperator = BuiltInBrowserOperator(
        browserManager = browserManager,
        aiProvider = aiProvider
    )

    private val legacyBrowserStub: CloudBrowserAgent = Phase2BrowserAgentStub()
    private val remoteBrowserAgent: CloudBrowserAgent = RemotePlaywrightBrowserAgent(
        idTokenProvider = { authManager.getFreshFirebaseIdToken() }
    )

    private val activeJobs = ConcurrentHashMap<Long, Job>()
    private var moodResetJob: Job? = null

    private val _snapshot = MutableStateFlow(
        SophiaEngineSnapshot(
            browserTabs = browserManager.tabs.value,
            activeTabIndex = browserManager.activeTabIndex.value
        )
    )
    val snapshot: StateFlow<SophiaEngineSnapshot> = _snapshot.asStateFlow()

    private val _ephemeralMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    private val _bannerMessage = MutableStateFlow<String?>(null)
    val bannerMessage: StateFlow<String?> = _bannerMessage.asStateFlow()

    private val voiceManager = SophiaVoiceManager(
        context = appContext,
        onFinalSpeechResult = { transcript ->
            submitCommand(rawCommand = transcript, isVoice = true)
        }
    )

    init {
        // Recover interrupted active tasks from prior session cleanly to PAUSED
        scope.launch {
            repository.recoverInterruptedTasks()
        }

        scope.launch {
            repository.settings.collect { settings ->
                voiceManager.updateVoicePreferences(
                    language = settings.language,
                    rate = settings.ttsSpeechRate,
                    pitch = settings.ttsPitch
                )
                browserManager.applySettings(settings)
                _snapshot.update { state ->
                    val nextBrowserStatus = when {
                        settings.cloudBackendUrl.isBlank() -> CloudBrowserStatus.NOT_CONFIGURED
                        state.cloudBrowserStatus == CloudBrowserStatus.NOT_CONFIGURED ->
                            if (remoteBrowserAgent.isConnected) CloudBrowserStatus.CONNECTED else CloudBrowserStatus.ERROR
                        else -> state.cloudBrowserStatus
                    }
                    state.copy(
                        settings = settings,
                        cloudBrowserStatus = nextBrowserStatus
                    )
                }
            }
        }
        scope.launch {
            repository.messages.collect { dbMsgs ->
                if (_snapshot.value.settings.saveHistoryLocally) {
                    _snapshot.update { state ->
                        val latestSophia = dbMsgs.lastOrNull { !it.isUser }?.text.orEmpty()
                        state.copy(
                            messages = dbMsgs,
                            latestReplyPreview = latestSophia.ifBlank { state.latestReplyPreview }
                        )
                    }
                }
            }
        }
        scope.launch {
            repository.tasks.collect { tasks ->
                _snapshot.update { it.copy(tasks = tasks) }
            }
        }
        scope.launch {
            browserManager.tabs.collect { tabs ->
                _snapshot.update { it.copy(browserTabs = tabs) }
            }
        }
        scope.launch {
            browserManager.activeTabIndex.collect { idx ->
                _snapshot.update { it.copy(activeTabIndex = idx) }
            }
        }
        scope.launch {
            browserManager.inspectedPage.collect { ctx ->
                _snapshot.update { it.copy(inspectedPage = ctx) }
            }
        }
        scope.launch {
            browserManager.pendingFileUpload.collect { req ->
                _snapshot.update { it.copy(pendingFileUpload = req) }
            }
        }
        scope.launch {
            repository.bookmarks?.collect { items ->
                _snapshot.update { it.copy(bookmarks = items) }
            }
        }
        scope.launch {
            repository.browserHistory?.collect { items ->
                _snapshot.update { it.copy(browserHistory = items) }
            }
        }
        scope.launch {
            repository.browserDownloads?.collect { items ->
                _snapshot.update { it.copy(browserDownloads = items) }
            }
        }
        scope.launch {
            gmailOAuth.state.collect { gs ->
                _snapshot.update { it.copy(gmailState = gs) }
            }
        }
        scope.launch {
            voiceManager.voiceStatus.collect { voice ->
                _snapshot.update { state ->
                    val nextAvatar = when (voice.state) {
                        VoiceState.LISTENING -> AvatarAnimationState.LISTENING
                        VoiceState.SPEAKING -> AvatarAnimationState.SPEAKING
                        VoiceState.PROCESSING -> AvatarAnimationState.THINKING
                        VoiceState.ERROR -> AvatarAnimationState.ERROR
                        VoiceState.IDLE -> if (state.avatarState == AvatarAnimationState.LISTENING ||
                            state.avatarState == AvatarAnimationState.SPEAKING
                        ) {
                            AvatarAnimationState.IDLE
                        } else {
                            state.avatarState
                        }
                    }
                    state.copy(voiceStatus = voice, avatarState = nextAvatar)
                }
            }
        }

        // Auth state & Firestore user-scoped history listeners (canceled cleanly on sign-out)
        scope.launch {
            authManager.currentUser.collect { user ->
                _snapshot.update { state ->
                    if (user == null) {
                        state.copy(
                            authUser = null,
                            firestoreTasks = emptyList(),
                            researchNotes = emptyList()
                        )
                    } else {
                        state.copy(authUser = user)
                    }
                }
            }
        }
        scope.launch {
            authManager.currentUser
                .flatMapLatest { user ->
                    if (user == null) {
                        flowOf(Result.success(emptyList()))
                    } else {
                        firestoreHistory.observeAutomationHistory(user.uid)
                    }
                }
                .collect { res ->
                    res.onSuccess { list ->
                        _snapshot.update { it.copy(firestoreTasks = list) }
                    }
                }
        }
        scope.launch {
            authManager.currentUser
                .flatMapLatest { user ->
                    if (user == null) {
                        flowOf(Result.success(emptyList()))
                    } else {
                        firestoreHistory.observeResearchNotes(user.uid)
                    }
                }
                .collect { res ->
                    res.onSuccess { notes ->
                        _snapshot.update { it.copy(researchNotes = notes) }
                    }
                }
        }

        // Gentle silent auto sign-in for returning users (never blocks UI)
        authManager.attemptSilentAutoSignIn()

        // Initial warm Greeting animation on startup then settle to IDLE
        scheduleMoodReset(AvatarAnimationState.GREETING, delayMs = 2_800L)
    }

    fun setFloatingServiceRunning(running: Boolean) {
        _snapshot.update { it.copy(floatingServiceRunning = running) }
    }

    fun setManualAvatarPreview(state: AvatarAnimationState) {
        moodResetJob?.cancel()
        _snapshot.update { it.copy(avatarState = state) }
    }

    fun dismissBanner() {
        _bannerMessage.value = null
    }

    fun setOperatingMode(mode: OperatingMode) {
        scope.launch { repository.setOperatingMode(mode) }
    }

    fun clearEphemeralOtp() {
        _snapshot.update { it.copy(ephemeralOtpNotice = null) }
    }

    fun dismissPhotoPickRequest() {
        _snapshot.update { it.copy(pendingPhotoPickRequest = null) }
    }

    fun onPhotoPickedResult(uris: List<Uri>) {
        _snapshot.update { it.copy(pendingPhotoPickRequest = null) }
        val lang = _snapshot.value.settings.language
        val msg = if (uris.isEmpty()) {
            when (lang) {
                AppLanguage.HINDI -> "कोई फ़ोटो नहीं चुना गया।"
                AppLanguage.HINGLISH -> "Koi photo select nahi ki gayi."
                AppLanguage.ENGLISH -> "No photo was selected."
            }
        } else {
            when (lang) {
                AppLanguage.HINDI -> "आपने ${uris.size} फ़ोटो सुरक्षित रूप से चुनी है!"
                AppLanguage.HINGLISH -> "Aapne ${uris.size} photo safely select kar li hai!"
                AppLanguage.ENGLISH -> "Selected ${uris.size} photo(s) safely via Android Photo Picker!"
            }
        }
        _bannerMessage.value = msg
    }

    fun resolveBrowserFileUpload(uris: List<Uri>?) {
        browserManager.resolveFileUpload(uris)
    }

    fun browserOpenUrl(rawInput: String) {
        val opened = browserManager.openUrlInActiveTab(rawInput)
        if (opened == null) {
            _bannerMessage.value = "Unsafe or invalid URL blocked."
        }
    }

    fun browserNewTab(privateMode: Boolean = false) {
        browserManager.newTab(privateMode = privateMode, makeActive = true)
    }

    fun browserCloseTab(tabId: String) {
        browserManager.closeTab(tabId)
    }

    fun browserSwitchTab(index: Int) {
        browserManager.switchToTab(index)
    }

    fun browserToggleDesktop() {
        browserManager.toggleDesktopMode()
    }

    fun browserTogglePrivateTab() {
        browserManager.togglePrivateOnActiveTab()
    }

    fun browserBookmarkActiveTab() {
        val tab = browserManager.activeTab
        if (!SophiaWebViewJsBridge.isSafeHttpUrl(tab.url)) return
        scope.launch {
            repository.addBookmark(tab.title, tab.url)
            val lang = _snapshot.value.settings.language
            _bannerMessage.value = when (lang) {
                AppLanguage.HINDI -> "बुकमार्क सेव किया गया: ${tab.title}"
                AppLanguage.HINGLISH -> "Bookmark save ho gaya: ${tab.title}"
                AppLanguage.ENGLISH -> "Bookmarked: ${tab.title}"
            }
        }
    }

    fun deleteBookmark(id: Long) {
        scope.launch { repository.deleteBookmarkById(id) }
    }

    fun clearBrowserHistory() {
        scope.launch { repository.clearBrowserHistory() }
    }

    fun clearBrowserDownloads() {
        scope.launch { repository.clearBrowserDownloads() }
    }

    fun clearBrowserCookiesAndCache() {
        browserManager.clearCookiesAndCache()
        val lang = _snapshot.value.settings.language
        _bannerMessage.value = when (lang) {
            AppLanguage.HINDI -> "ब्राउज़र कुकीज़ और कैश साफ़ कर दिए गए।"
            AppLanguage.HINGLISH -> "Browser cookies aur cache clear ho gaye."
            AppLanguage.ENGLISH -> "Cleared browser cookies and cache."
        }
    }

    fun startGmailConnect(activity: Activity, onNeedsResolution: (IntentSenderRequest) -> Unit) {
        gmailOAuth.startAuthorization(activity) { res ->
            when (res) {
                is GmailAuthLaunchResult.NeedsConsentResolution -> onNeedsResolution(res.intentSenderRequest)
                is GmailAuthLaunchResult.AlreadyAuthorized -> {
                    _bannerMessage.value = "Gmail read-only connected (${res.email.ifBlank { "authorized" }})."
                }
                is GmailAuthLaunchResult.Failed -> {
                    _bannerMessage.value = res.message
                }
            }
        }
    }

    fun handleGmailConsentResult(activity: Activity, data: Intent?) {
        val ok = gmailOAuth.handleAuthorizationResultIntent(activity, data)
        if (ok) {
            _bannerMessage.value = "Gmail read-only access connected!"
        }
    }

    fun disconnectGmail() {
        scope.launch {
            clearEphemeralOtp()
            gmailOAuth.disconnectAndRevoke()
            _bannerMessage.value = "Gmail disconnected & session cleared."
        }
    }

    fun checkGmailOtpNow() {
        scope.launch {
            executeGmailOtpLookup(
                query = "(OTP OR verification OR code) newer_than:2d",
                taskId = null,
                settings = _snapshot.value.settings,
                language = _snapshot.value.settings.language
            )
        }
    }

    fun hasMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            android.Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun signInWithGoogle(activityContext: Context) {
        scope.launch {
            val lang = _snapshot.value.settings.language
            val res = authManager.signInInteractive(activityContext)
            res.onSuccess { user ->
                _bannerMessage.value = when (lang) {
                    AppLanguage.HINDI -> "Google Sign-In सफल: ${user.email.ifBlank { user.displayName }}"
                    AppLanguage.HINGLISH -> "Google Sign-In successful: ${user.email.ifBlank { user.displayName }}"
                    AppLanguage.ENGLISH -> "Signed in as ${user.email.ifBlank { user.displayName }}"
                }
            }.onFailure { err ->
                _bannerMessage.value = err.localizedMessage ?: "Google Sign-In cancelled or failed."
            }
        }
    }

    fun signOut() {
        emergencyStopAll()
        scope.launch {
            val lang = _snapshot.value.settings.language
            authManager.signOut(
                beforeFirebaseSignOut = {
                    _snapshot.update {
                        it.copy(
                            firestoreTasks = emptyList(),
                            researchNotes = emptyList(),
                            browserWorkflow = BrowserWorkflowState()
                        )
                    }
                }
            )
            _bannerMessage.value = when (lang) {
                AppLanguage.HINDI -> "आप सफलतापूर्वक Sign out हो गए हैं।"
                AppLanguage.HINGLISH -> "Aap safely Sign out ho gaye hain."
                AppLanguage.ENGLISH -> "Signed out safely."
            }
        }
    }

    fun testCloudBackendConnection(urlOverride: String? = null) {
        scope.launch {
            val lang = _snapshot.value.settings.language
            val urlToTest = (urlOverride ?: _snapshot.value.settings.cloudBackendUrl).trim()
            if (urlToTest.isBlank()) {
                val emptyMsg = when (lang) {
                    AppLanguage.HINDI -> "Cloud Browser Backend URL खाली है।"
                    AppLanguage.HINGLISH -> "Cloud Browser Backend URL khali hai."
                    AppLanguage.ENGLISH -> "Cloud Browser Backend URL is empty."
                }
                _snapshot.update {
                    it.copy(
                        cloudBrowserStatus = CloudBrowserStatus.NOT_CONFIGURED,
                        backendHealthDetail = emptyMsg
                    )
                }
                _bannerMessage.value = when (lang) {
                    AppLanguage.HINDI -> "कृपया पहले अपना Cloud Browser Backend URL डालें।"
                    AppLanguage.HINGLISH -> "Kripya pehle apna Cloud Browser Backend URL daalein."
                    AppLanguage.ENGLISH -> "Please enter your deployed Cloud Browser Backend URL first."
                }
                return@launch
            }
            if (urlOverride != null) {
                repository.setCloudBackendUrl(urlToTest)
            }
            val initialChecking = when (lang) {
                AppLanguage.HINDI -> "सर्वर से कनेक्ट किया जा रहा है ($urlToTest/health)…"
                AppLanguage.HINGLISH -> "Server se connect kiya ja raha hai ($urlToTest/health)…"
                AppLanguage.ENGLISH -> "Checking $urlToTest/health..."
            }
            _snapshot.update {
                it.copy(
                    cloudBrowserStatus = CloudBrowserStatus.CONNECTING,
                    backendHealthDetail = initialChecking
                )
            }
            val result: BackendHealthResult =
                (remoteBrowserAgent as? RemotePlaywrightBrowserAgent)?.checkHealthWithWakeUp(
                    baseUrl = urlToTest,
                    language = lang
                ) { _, _, detail ->
                    _snapshot.update {
                        it.copy(
                            cloudBrowserStatus = CloudBrowserStatus.CONNECTING,
                            backendHealthDetail = detail
                        )
                    }
                } ?: remoteBrowserAgent.checkHealth(urlToTest)
            _snapshot.update {
                it.copy(
                    cloudBrowserStatus = if (result.reachable) CloudBrowserStatus.CONNECTED else CloudBrowserStatus.ERROR,
                    backendHealthDetail = result.message
                )
            }
            _bannerMessage.value = result.message
        }
    }

    fun toggleVoiceListening() {
        val currentVoice = _snapshot.value.voiceStatus.state
        when (currentVoice) {
            VoiceState.LISTENING -> voiceManager.stopListening()
            VoiceState.SPEAKING -> {
                voiceManager.stopSpeaking()
                startVoiceListening()
            }
            else -> startVoiceListening()
        }
    }

    fun startVoiceListening() {
        if (!hasMicPermission()) {
            val lang = _snapshot.value.settings.language
            _bannerMessage.value = when (lang) {
                AppLanguage.HINDI -> "कृपया पहले माइक्रोफ़ोन की अनुमति दें।"
                AppLanguage.HINGLISH -> "Kripya pehle microphone permission allow karein."
                AppLanguage.ENGLISH -> "Please grant Microphone permission first."
            }
            return
        }
        voiceManager.startListening(_snapshot.value.settings.language)
    }

    fun stopSpeaking() {
        voiceManager.stopSpeaking()
    }

    fun speakMessage(text: String, languageOverride: AppLanguage? = null) {
        val settings = _snapshot.value.settings
        voiceManager.speak(
            text = text,
            language = languageOverride ?: settings.language,
            rate = settings.ttsSpeechRate,
            pitch = settings.ttsPitch
        )
    }

    fun testVoiceOutput() {
        val settings = _snapshot.value.settings
        val sample = when (settings.language) {
            AppLanguage.HINDI -> "नमस्ते Sir! मैं सोफ़िया हूँ। मेरी आवाज़ और लिप-सिंक दोनों तैयार हैं!"
            AppLanguage.HINGLISH -> "Hello Sir! Main Sophia hoon. Meri voice aur lip-sync dono bilkul ready hain!"
            AppLanguage.ENGLISH -> "Hello Sir! I am Sophia. My voice output and lip-sync animations are ready!"
        }
        speakMessage(sample, settings.language)
    }

    fun testGeminiConnection() {
        scope.launch {
            val modelId = _snapshot.value.settings.selectedModelId
            _snapshot.update {
                it.copy(
                    aiBrainState = AiBrainState.THINKING,
                    aiStatusDetail = "Testing Gemini ($modelId)...",
                    avatarState = AvatarAnimationState.THINKING
                )
            }
            val (ok, detail) = aiProvider.testConnection(modelId)
            _snapshot.update {
                it.copy(
                    aiBrainState = if (ok) AiBrainState.READY else AiBrainState.ERROR,
                    aiStatusDetail = detail,
                    avatarState = if (ok) AvatarAnimationState.SUCCESS else AvatarAnimationState.ERROR
                )
            }
            _bannerMessage.value = detail
            scheduleMoodReset(if (ok) AvatarAnimationState.SUCCESS else AvatarAnimationState.ERROR, 3_000L)
        }
    }

    fun emergencyStopAll() {
        voiceManager.cancelAllVoice()
        moodResetJob?.cancel()
        val activeBackendId = _snapshot.value.browserWorkflow.backendTaskId
        val backendUrl = _snapshot.value.settings.cloudBackendUrl
        if (activeBackendId.isNotBlank() && backendUrl.isNotBlank()) {
            scope.launch { remoteBrowserAgent.cancelBackendTask(backendUrl, activeBackendId) }
        }
        val runningIds = activeJobs.keys.toList()
        runningIds.forEach { activeJobs.remove(it)?.cancel() }
        _snapshot.update {
            it.copy(
                avatarState = AvatarAnimationState.IDLE,
                aiBrainState = AiBrainState.READY,
                browserWorkflow = it.browserWorkflow.copy(
                    isActive = false,
                    isPaused = false,
                    formPreview = null
                )
            )
        }
        scope.launch {
            val activeTasks = _snapshot.value.tasks.filter { it.status.isActive }
            activeTasks.forEach { task ->
                val cancelled = task.copy(
                    status = TaskStatus.CANCELLED,
                    completionTimeMs = System.currentTimeMillis(),
                    errorSummary = "Stopped by user via Emergency Stop"
                )
                repository.updateTask(cancelled)
                syncTaskToFirestore(cancelled)
            }
        }
    }

    fun submitCommand(rawCommand: String, isVoice: Boolean = false) {
        val trimmed = rawCommand.trim()
        if (trimmed.isEmpty()) return

        voiceManager.stopSpeaking()

        scope.launch {
            val settings = repository.settings.first()
            val historySnapshot = _snapshot.value.messages

            val localParsed = LocalCommandParser.parse(
                rawCommand = trimmed,
                language = settings.language,
                confirmBeforeExternal = settings.confirmBeforeExternalAction,
                operatingMode = settings.operatingMode
            )

            // Handle Voice Wake / Standby smoothly
            if (localParsed.actionType == ActionType.VOICE_STANDBY) {
                repository.setVoiceStandby(true)
                voiceManager.stopListening()
                deliverSophiaReply(localParsed.summaryReply, 0L, settings, settings.language)
                return@launch
            }
            if (settings.voiceStandby || localParsed.actionType == ActionType.VOICE_WAKE) {
                repository.setVoiceStandby(false)
                if (localParsed.actionType == ActionType.VOICE_WAKE) {
                    _snapshot.update { it.copy(avatarState = AvatarAnimationState.GREETING) }
                    deliverSophiaReply(localParsed.summaryReply, 0L, settings, settings.language)
                    scheduleMoodReset(AvatarAnimationState.GREETING, 2_800L)
                    return@launch
                }
            }

            // Handle immediate STOP command before creating a new conflicting active job
            if (localParsed.actionType == ActionType.STOP_ACTIVE_TASK) {
                emergencyStopAll()
                val stopTask = SophiaTask(
                    userGoal = trimmed,
                    steps = localParsed.steps.map { it.copy(status = StepStatus.COMPLETED) },
                    currentStepIndex = localParsed.steps.lastIndex.coerceAtLeast(0),
                    progressPercent = 100,
                    category = "ANDROID_ACTION",
                    status = TaskStatus.COMPLETED,
                    completionTimeMs = System.currentTimeMillis(),
                    finalResultSummary = localParsed.summaryReply,
                    verificationEvidence = "Emergency stop completed",
                    actionType = ActionType.STOP_ACTIVE_TASK,
                    operatingMode = settings.operatingMode
                )
                val stopId = repository.createTask(stopTask)
                val savedStop = stopTask.copy(id = stopId)
                syncTaskToFirestore(savedStop)
                appendMessage(
                    ChatMessage(
                        isUser = true,
                        text = trimmed,
                        languageCode = settings.language.code,
                        linkedTaskId = stopId,
                        isVoiceInput = isVoice
                    ),
                    saveLocally = settings.saveHistoryLocally
                )
                deliverSophiaReply(localParsed.summaryReply, stopId, settings, settings.language)
                return@launch
            }

            val taskCategory = categoryForAction(localParsed.actionType)
            val taskStub = SophiaTask(
                userGoal = trimmed,
                steps = localParsed.steps,
                currentStepIndex = 0,
                progressPercent = 10,
                category = taskCategory,
                targetUrl = if (localParsed.payload.startsWith("http")) localParsed.payload else "",
                approvalRequired = localParsed.requiresApproval,
                approvalReason = localParsed.approvalReason,
                status = TaskStatus.PLANNING,
                actionType = localParsed.actionType,
                actionPayload = localParsed.payload,
                operatingMode = localParsed.operatingMode,
                permissionLevel = localParsed.permissionLevel
            )
            val taskId = repository.createTask(taskStub)
            appendMessage(
                ChatMessage(
                    isUser = true,
                    text = trimmed,
                    languageCode = settings.language.code,
                    linkedTaskId = taskId,
                    isVoiceInput = isVoice
                ),
                saveLocally = settings.saveHistoryLocally
            )

            val createdTask = taskStub.copy(id = taskId)
            syncTaskToFirestore(createdTask)

            if (localParsed.actionType == ActionType.GMAIL_SEARCH_OTP) {
                executeGmailOtpLookup(
                    query = localParsed.payload,
                    taskId = taskId,
                    settings = settings,
                    language = settings.language
                )
                return@launch
            }

            // Route Browser Automation actions (Cloud Playwright if configured+signed-in, else Built-in WebView at ₹0)
            if (isCloudBrowserAction(localParsed.actionType)) {
                runCloudBrowserPipeline(
                    task = createdTask,
                    parsed = localParsed,
                    settings = settings,
                    replyLanguage = settings.language,
                    skipInitialApproval = false
                )
                return@launch
            }

            if (localParsed.actionType == ActionType.BROWSER_SEARCH_WORKFLOW) {
                if (settings.cloudBackendUrl.isNotBlank() && _snapshot.value.authUser != null) {
                    val researchParsed = localParsed.copy(
                        actionType = ActionType.BROWSER_RESEARCH,
                        requiresApproval = false
                    )
                    val upgradedTask = createdTask.copy(
                        actionType = ActionType.BROWSER_RESEARCH,
                        category = "BROWSER_RESEARCH",
                        approvalRequired = false
                    )
                    repository.updateTask(upgradedTask)
                    runCloudBrowserPipeline(
                        task = upgradedTask,
                        parsed = researchParsed,
                        settings = settings,
                        replyLanguage = settings.language,
                        skipInitialApproval = true
                    )
                } else {
                    // Run directly in Built-in WebView Browser or ask approval if confirmBeforeExternal is enabled
                    val wfTask = createdTask.copy(
                        actionType = ActionType.BROWSER_RESEARCH,
                        category = "BROWSER_RESEARCH",
                        operatingMode = OperatingMode.BROWSER
                    )
                    repository.updateTask(wfTask)
                    runBuiltInBrowserPipeline(
                        task = wfTask,
                        actionType = ActionType.BROWSER_RESEARCH,
                        payload = localParsed.payload,
                        settings = settings,
                        replyLanguage = settings.language
                    )
                }
                return@launch
            }

            if (localParsed.isDirectDeviceCommand && localParsed.actionType != ActionType.AI_CONVERSATION) {
                if (localParsed.requiresApproval) {
                    pauseTaskForApproval(createdTask, localParsed.approvalReason, settings)
                } else {
                    launchLocalTaskExecution(createdTask, localParsed.summaryReply, 0, settings.language)
                }
                return@launch
            }

            if (settings.aiBrainEnabled) {
                runGeminiAiPipeline(
                    task = createdTask,
                    userMessage = trimmed,
                    recentHistory = historySnapshot,
                    settings = settings,
                    offlineFallback = localParsed
                )
            } else {
                launchLocalTaskExecution(createdTask, localParsed.summaryReply, 0, settings.language)
            }
        }
    }

    fun browserControlAction(controlAction: String, urlOrText: String = "") {
        val upper = controlAction.uppercase()
        val commandLabel = when (upper) {
            "OPEN_WEBSITE" -> "Browser: $urlOrText"
            else -> "Browser: $upper"
        }
        scope.launch {
            val settings = repository.settings.first()
            val actionType = when (upper) {
                "OPEN_WEBSITE" -> ActionType.BROWSER_OPEN_WEBSITE
                "BOOKMARK" -> ActionType.BROWSER_BOOKMARK_PAGE
                "PRIVATE_TAB" -> ActionType.BROWSER_TOGGLE_PRIVATE
                "DESKTOP_MODE" -> ActionType.BROWSER_TOGGLE_DESKTOP
                "READ_PAGE" -> ActionType.BROWSER_READ_PAGE
                "SUMMARIZE_PAGE" -> ActionType.BROWSER_SUMMARIZE_PAGE
                else -> ActionType.BROWSER_CONTROL
            }
            val payload = if (actionType == ActionType.BROWSER_OPEN_WEBSITE) urlOrText else upper
            val steps = listOf(
                TaskStep(0, "Validate browser control & URL safety", "policy_verifier"),
                TaskStep(1, "Execute $commandLabel", "built_in_or_cloud_browser"),
                TaskStep(2, "Capture verification snapshot", "result_verifier")
            )
            val taskStub = SophiaTask(
                userGoal = commandLabel,
                steps = steps,
                progressPercent = 10,
                category = "WEBSITE_CONTROL",
                targetUrl = if (urlOrText.startsWith("http")) urlOrText else "",
                status = TaskStatus.PLANNING,
                actionType = actionType,
                actionPayload = payload,
                operatingMode = OperatingMode.BROWSER
            )
            val taskId = repository.createTask(taskStub)
            val created = taskStub.copy(id = taskId)
            syncTaskToFirestore(created)
            runCloudBrowserPipeline(
                task = created,
                parsed = ParsedCommand(
                    actionType = actionType,
                    payload = payload,
                    requiresApproval = false,
                    steps = steps,
                    summaryReply = "",
                    operatingMode = OperatingMode.BROWSER
                ),
                settings = settings,
                replyLanguage = settings.language,
                skipInitialApproval = true,
                extraClickText = if (upper == "CLICK_TEXT") urlOrText else null
            )
        }
    }

    private fun runGeminiAiPipeline(
        task: SophiaTask,
        userMessage: String,
        recentHistory: List<ChatMessage>,
        settings: SophiaSettings,
        offlineFallback: ParsedCommand
    ) {
        activeJobs.remove(task.id)?.cancel()
        val job = scope.launch {
            _snapshot.update {
                it.copy(
                    avatarState = AvatarAnimationState.THINKING,
                    aiBrainState = AiBrainState.THINKING,
                    aiStatusDetail = "Sophia is thinking (${settings.selectedModelId})..."
                )
            }

            val thinkingSteps = listOf(
                TaskStep(0, "Understand request with Gemini AI Brain", "gemini_ai_logic", StepStatus.RUNNING, settings.selectedModelId),
                TaskStep(1, "Validate plan & safety policy", "policy_validator", StepStatus.PENDING),
                TaskStep(2, "Deliver verified response / action", "sophia_executor", StepStatus.PENDING)
            )
            var workingTask = task.copy(steps = thinkingSteps, status = TaskStatus.RUNNING, progressPercent = 25)
            repository.updateTask(workingTask)

            when (
                val result = aiProvider.processCommand(
                    userMessage = userMessage,
                    recentHistory = recentHistory,
                    preferredLanguage = settings.language,
                    modelId = settings.selectedModelId,
                    operatingMode = settings.operatingMode,
                    browserContext = _snapshot.value.inspectedPage,
                    gmailConnected = _snapshot.value.gmailState.connected
                )
            ) {
                is AiBrainResult.Offline -> {
                    _snapshot.update {
                        it.copy(
                            aiBrainState = AiBrainState.OFFLINE_FALLBACK,
                            aiStatusDetail = result.reason,
                            avatarState = AvatarAnimationState.IDLE
                        )
                    }
                    workingTask = workingTask.copy(
                        steps = offlineFallback.steps,
                        verificationEvidence = "Offline — continued with Local Mode"
                    )
                    repository.updateTask(workingTask)
                    launchLocalTaskExecution(workingTask, offlineFallback.summaryReply, 0, settings.language)
                }

                is AiBrainResult.Error -> {
                    val errorMsg = when (settings.language) {
                        AppLanguage.HINDI -> "Gemini AI से कनेक्शन में समस्या आई: ${result.message}\nआप अभी भी लोकल कमांड (जैसे 'YouTube kholo', 'Wi-Fi खोलो') इस्तेमाल कर सकते हैं।"
                        AppLanguage.HINGLISH -> "Gemini AI connection error: ${result.message}\nAap abhi bhi local commands (jaise 'YouTube kholo', 'Wi-Fi kholo') use kar sakte hain."
                        AppLanguage.ENGLISH -> "Gemini AI error: ${result.message}\nLocal commands (e.g., 'Open YouTube', 'Open Wi-Fi') remain available."
                    }
                    _snapshot.update {
                        it.copy(
                            aiBrainState = AiBrainState.ERROR,
                            aiStatusDetail = result.message,
                            avatarState = AvatarAnimationState.ERROR
                        )
                    }
                    val failedSteps = thinkingSteps.mapIndexed { idx, s ->
                        if (idx == 0) s.copy(status = StepStatus.FAILED, detail = result.message)
                        else s.copy(status = StepStatus.SKIPPED)
                    }
                    val failedTask = workingTask.copy(
                        steps = failedSteps,
                        status = TaskStatus.FAILED,
                        progressPercent = 100,
                        completionTimeMs = System.currentTimeMillis(),
                        errorSummary = result.message
                    )
                    repository.updateTask(failedTask)
                    syncTaskToFirestore(failedTask)
                    deliverSophiaReply(errorMsg, workingTask.id, settings, settings.language)
                    scheduleMoodReset(AvatarAnimationState.ERROR, 3_500L)
                }

                is AiBrainResult.Success -> {
                    val ai = result.response
                    _snapshot.update {
                        it.copy(
                            aiBrainState = AiBrainState.READY,
                            aiStatusDetail = "Connected • ${result.modelId}"
                        )
                    }

                    val plannedSteps = if (ai.planSteps.isNotEmpty()) {
                        ai.planSteps.mapIndexed { idx, title ->
                            TaskStep(
                                stepIndex = idx,
                                title = title,
                                toolName = if (idx == 0) "gemini_ai_logic" else "sophia_planner",
                                status = if (idx == 0) StepStatus.COMPLETED else StepStatus.PENDING
                            )
                        }
                    } else {
                        thinkingSteps.mapIndexed { idx, s ->
                            if (idx == 0) s.copy(status = StepStatus.COMPLETED, detail = "Model: ${result.modelId}")
                            else s
                        }
                    }

                    val routedAction = ai.androidAction
                    if (routedAction == ActionType.STOP_ACTIVE_TASK) {
                        emergencyStopAll()
                        deliverSophiaReply(ai.replyText, workingTask.id, settings, ai.detectedLanguage)
                        return@launch
                    }

                    if (routedAction == ActionType.VOICE_STANDBY) {
                        repository.setVoiceStandby(true)
                        voiceManager.stopListening()
                        deliverSophiaReply(ai.replyText, workingTask.id, settings, ai.detectedLanguage)
                        return@launch
                    }

                    if (routedAction == ActionType.GMAIL_SEARCH_OTP) {
                        executeGmailOtpLookup(
                            query = ai.actionPayload.ifBlank { userMessage },
                            taskId = workingTask.id,
                            settings = settings,
                            language = ai.detectedLanguage
                        )
                        return@launch
                    }

                    if (routedAction != null && isCloudBrowserAction(routedAction)) {
                        val cloudTask = workingTask.copy(
                            steps = plannedSteps,
                            actionType = routedAction,
                            category = categoryForAction(routedAction),
                            actionPayload = ai.actionPayload.ifBlank { userMessage },
                            approvalRequired = ai.requiresApproval,
                            approvalReason = ai.approvalReason.ifBlank { ai.replyText },
                            operatingMode = OperatingMode.BROWSER,
                            permissionLevel = ai.permissionLevel
                        )
                        repository.updateTask(cloudTask)
                        runCloudBrowserPipeline(
                            task = cloudTask,
                            parsed = ParsedCommand(
                                actionType = routedAction,
                                payload = cloudTask.actionPayload,
                                requiresApproval = cloudTask.approvalRequired,
                                approvalReason = cloudTask.approvalReason,
                                steps = plannedSteps,
                                summaryReply = ai.replyText,
                                operatingMode = OperatingMode.BROWSER,
                                permissionLevel = ai.permissionLevel
                            ),
                            settings = settings,
                            replyLanguage = ai.detectedLanguage,
                            skipInitialApproval = false
                        )
                        return@launch
                    }

                    if (ai.intentType == AiIntentType.BROWSER_SEARCH_WORKFLOW ||
                        ai.intentType == AiIntentType.BROWSER_AUTOMATION
                    ) {
                        val wfTask = workingTask.copy(
                            steps = plannedSteps,
                            actionType = ActionType.BROWSER_RESEARCH,
                            category = "BROWSER_RESEARCH",
                            actionPayload = ai.actionPayload.ifBlank { userMessage },
                            approvalRequired = false,
                            approvalReason = ai.approvalReason.ifBlank { ai.replyText },
                            operatingMode = OperatingMode.BROWSER,
                            permissionLevel = ai.permissionLevel
                        )
                        repository.updateTask(wfTask)
                        if (settings.cloudBackendUrl.isNotBlank() && _snapshot.value.authUser != null) {
                            runCloudBrowserPipeline(
                                task = wfTask,
                                parsed = ParsedCommand(
                                    actionType = ActionType.BROWSER_RESEARCH,
                                    payload = wfTask.actionPayload,
                                    requiresApproval = false,
                                    approvalReason = wfTask.approvalReason,
                                    steps = plannedSteps,
                                    summaryReply = ai.replyText,
                                    operatingMode = OperatingMode.BROWSER
                                ),
                                settings = settings,
                                replyLanguage = ai.detectedLanguage,
                                skipInitialApproval = true
                            )
                        } else {
                            runBuiltInBrowserPipeline(
                                task = wfTask,
                                actionType = ActionType.BROWSER_RESEARCH,
                                payload = wfTask.actionPayload,
                                settings = settings,
                                replyLanguage = ai.detectedLanguage
                            )
                        }
                        return@launch
                    }

                    if (routedAction != null) {
                        val mustApprove = if (routedAction == ActionType.OPEN_DIALER && ai.actionPayload.isNotBlank()) {
                            true
                        } else {
                            ai.requiresApproval && settings.confirmBeforeExternalAction
                        }
                        val actionTask = workingTask.copy(
                            steps = plannedSteps,
                            actionType = routedAction,
                            category = categoryForAction(routedAction),
                            actionPayload = ai.actionPayload,
                            approvalRequired = mustApprove,
                            approvalReason = ai.approvalReason.ifBlank { ai.replyText },
                            operatingMode = ai.operatingMode,
                            permissionLevel = ai.permissionLevel
                        )
                        repository.updateTask(actionTask)
                        if (actionTask.approvalRequired) {
                            pauseTaskForApproval(actionTask, actionTask.approvalReason, settings, ai.detectedLanguage)
                        } else {
                            launchLocalTaskExecution(actionTask, ai.replyText, 0, ai.detectedLanguage)
                        }
                        return@launch
                    }

                    val finalStatus = if (ai.intentType == AiIntentType.FILE_TASK_PHASE4) {
                        TaskStatus.NEEDS_USER
                    } else {
                        TaskStatus.COMPLETED
                    }
                    val completedSteps = plannedSteps.map {
                        it.copy(
                            status = if (finalStatus == TaskStatus.COMPLETED) StepStatus.COMPLETED else StepStatus.SKIPPED,
                            detail = if (it.detail.isBlank()) "Verified by Gemini (${result.modelId})" else it.detail
                        )
                    }
                    val doneTask = workingTask.copy(
                        steps = completedSteps,
                        currentStepIndex = completedSteps.lastIndex.coerceAtLeast(0),
                        progressPercent = 100,
                        status = finalStatus,
                        completionTimeMs = System.currentTimeMillis(),
                        finalResultSummary = ai.replyText,
                        actionType = when (ai.intentType) {
                            AiIntentType.MULTI_STEP_PLAN -> ActionType.AI_TASK_PLAN
                            AiIntentType.GOODBYE -> ActionType.GOODBYE_ACTION
                            AiIntentType.FILE_TASK_PHASE4 -> ActionType.UNSUPPORTED_PHASE_FEATURE
                            else -> ActionType.AI_CONVERSATION
                        },
                        category = if (ai.intentType == AiIntentType.FILE_TASK_PHASE4) "UNSUPPORTED" else "AI_CONVERSATION",
                        verificationEvidence = "Gemini AI (${result.modelId}) • ${ai.detectedLanguage.displayName}"
                    )
                    repository.updateTask(doneTask)
                    syncTaskToFirestore(doneTask)

                    _snapshot.update { it.copy(avatarState = ai.avatarMood) }
                    deliverSophiaReply(ai.replyText, workingTask.id, settings, ai.detectedLanguage)
                    if (ai.avatarMood == AvatarAnimationState.GOODBYE || ai.avatarMood == AvatarAnimationState.GREETING) {
                        scheduleMoodReset(ai.avatarMood, 4_000L)
                    }
                }
            }
        }
        activeJobs[task.id] = job
        job.invokeOnCompletion { activeJobs.remove(task.id) }
    }

    /**
     * Phase 3: Full 8-Step Intelligent Execution Pipeline
     * Listen -> Understand -> Plan -> Permission Check -> Execute -> Monitor -> Verify -> Report
     */
    private fun runCloudBrowserPipeline(
        task: SophiaTask,
        parsed: ParsedCommand,
        settings: SophiaSettings,
        replyLanguage: AppLanguage,
        skipInitialApproval: Boolean,
        extraClickText: String? = null
    ) {
        activeJobs.remove(task.id)?.cancel()
        val job = scope.launch {
            val startTime = System.currentTimeMillis()
            val category = categoryForAction(parsed.actionType)
            val steps = task.steps.ifEmpty { parsed.steps }

            // STEP 1 & 2 & 3: Understand + Plan
            var workingTask = task.copy(
                steps = steps,
                category = category,
                status = TaskStatus.PLANNING,
                progressPercent = 15
            )
            workingTask = updateStepState(workingTask, 0, StepStatus.COMPLETED, "Intent understood & steps planned")
            repository.updateTask(workingTask)
            syncTaskToFirestore(workingTask)

            // STEP 4: Permission Check (initial confirmation for form interaction or explicit gate)
            if (parsed.requiresApproval && !skipInitialApproval) {
                val awaiting = workingTask.copy(
                    status = TaskStatus.AWAITING_APPROVAL,
                    progressPercent = 25,
                    approvalRequired = true,
                    approvalReason = parsed.approvalReason
                )
                repository.updateTask(awaiting)
                syncTaskToFirestore(awaiting)
                _snapshot.update { it.copy(avatarState = AvatarAnimationState.THINKING) }
                deliverSophiaReply(parsed.approvalReason, awaiting.id, settings, replyLanguage)
                return@launch
            }

            workingTask = updateStepState(
                workingTask,
                1.coerceAtMost(steps.lastIndex.coerceAtLeast(0)),
                StepStatus.COMPLETED,
                "Permissions & safety policy checked"
            )

            val previousUrl = _snapshot.value.browserWorkflow.currentUrl.takeIf { it.startsWith("http") }
            val backendRequest = buildRemoteBrowserRequest(
                actionType = parsed.actionType,
                payload = parsed.payload,
                userGoal = workingTask.userGoal,
                previousUrl = previousUrl,
                extraClickText = extraClickText
            )
            val fallbackUrl = backendRequest.url ?: "https://www.google.com/search?q=${
                java.net.URLEncoder.encode(backendRequest.query ?: workingTask.userGoal, "UTF-8")
            }"

            // When no remote Cloud Playwright URL is configured (₹0 mode) or for Built-in Browser-only actions,
            // execute directly inside Sophia's Built-in Android WebView Browser!
            val localOnlyActions = setOf(
                ActionType.BROWSER_SWITCH_TAB,
                ActionType.BROWSER_BOOKMARK_PAGE,
                ActionType.BROWSER_TOGGLE_PRIVATE,
                ActionType.BROWSER_TOGGLE_DESKTOP,
                ActionType.BROWSER_CLICK_ELEMENT,
                ActionType.BROWSER_FILL_FORM_WEBVIEW
            )
            if (settings.cloudBackendUrl.isBlank() || parsed.actionType in localOnlyActions) {
                runBuiltInBrowserPipeline(
                    task = workingTask,
                    actionType = parsed.actionType,
                    payload = parsed.payload,
                    settings = settings,
                    replyLanguage = replyLanguage,
                    extraClickText = extraClickText
                )
                return@launch
            }

            // Honest check: Firebase Auth (Google Sign-In) required for Cloud Browser Backend
            if (_snapshot.value.authUser == null) {
                val authMsg = when (replyLanguage) {
                    AppLanguage.HINDI -> "Cloud Browser Backend उपयोग करने के लिए पहले Settings में 'Sign in with Google' करें।"
                    AppLanguage.HINGLISH -> "Cloud Browser Backend use karne ke liye pehle Settings mein 'Sign in with Google' karein."
                    AppLanguage.ENGLISH -> "Please Sign in with Google in Settings before running authenticated Cloud Browser automation."
                }
                _snapshot.update {
                    it.copy(
                        avatarState = AvatarAnimationState.THINKING,
                        browserWorkflow = BrowserWorkflowState(
                            isActive = true,
                            taskId = workingTask.id,
                            taskName = workingTask.userGoal,
                            category = category,
                            currentUrl = fallbackUrl,
                            stageLabel = "Google Sign-In Required",
                            progressPercent = 35,
                            phase3Connected = true,
                            honestStatusNote = authMsg,
                            handoffUrl = fallbackUrl
                        )
                    )
                }
                val authTask = workingTask.copy(
                    status = TaskStatus.NEEDS_USER,
                    progressPercent = 35,
                    errorSummary = authMsg,
                    completionTimeMs = System.currentTimeMillis()
                )
                repository.updateTask(authTask)
                deliverSophiaReply(authMsg, authTask.id, settings, replyLanguage)
                return@launch
            }

            // STEP 5 & 6: Execute & Live Monitor with Elapsed Timer
            val execIndex = 2.coerceAtMost(steps.lastIndex.coerceAtLeast(0))
            workingTask = updateStepState(workingTask, execIndex, StepStatus.RUNNING, "Running in Cloud Browser...")
                .copy(status = TaskStatus.RUNNING, progressPercent = 50)
            repository.updateTask(workingTask)
            syncTaskToFirestore(workingTask)

            _snapshot.update {
                it.copy(
                    avatarState = if (parsed.actionType == ActionType.BROWSER_RESEARCH ||
                        parsed.actionType == ActionType.BROWSER_YOUTUBE_AUTOMATION ||
                        parsed.actionType == ActionType.BROWSER_COMPARE_PAGES
                    ) AvatarAnimationState.SEARCHING else AvatarAnimationState.WORKING,
                    cloudBrowserStatus = CloudBrowserStatus.CONNECTING,
                    browserWorkflow = BrowserWorkflowState(
                        isActive = true,
                        taskId = workingTask.id,
                        taskName = workingTask.userGoal,
                        category = category,
                        query = parsed.payload,
                        currentUrl = backendRequest.url ?: previousUrl.orEmpty(),
                        currentStep = workingTask.steps.getOrNull(execIndex)?.title ?: "Executing in Cloud Browser",
                        stageLabel = if (replyLanguage == AppLanguage.HINDI) "Cloud Browser चल रहा है..." else "Executing in Cloud Browser...",
                        progressPercent = 50,
                        startTimeMs = startTime,
                        elapsedMs = 0L,
                        phase3Connected = true,
                        completedSteps = workingTask.steps.take(execIndex).map { it.title },
                        pendingSteps = workingTask.steps.drop(execIndex).map { it.title }
                    )
                )
            }

            val tickerJob = scope.launch {
                while (isActive) {
                    delay(500L)
                    _snapshot.update { state ->
                        if (!state.browserWorkflow.isActive || state.browserWorkflow.taskId != workingTask.id) state
                        else state.copy(
                            browserWorkflow = state.browserWorkflow.copy(
                                elapsedMs = System.currentTimeMillis() - startTime
                            )
                        )
                    }
                }
            }

            val remoteResp: RemoteBrowserTaskResponse = try {
                (remoteBrowserAgent as? RemotePlaywrightBrowserAgent)?.executeTaskWithWakeUp(
                    baseUrl = settings.cloudBackendUrl,
                    request = backendRequest,
                    language = replyLanguage
                ) { attempt, maxAttempts, detail ->
                    val wakeStage = when (replyLanguage) {
                        AppLanguage.HINDI -> "सर्वर जाग रहा है ($attempt/$maxAttempts)…"
                        AppLanguage.HINGLISH -> "Server wake up ($attempt/$maxAttempts)…"
                        AppLanguage.ENGLISH -> "Waking server ($attempt/$maxAttempts)…"
                    }
                    _snapshot.update { state ->
                        if (!state.browserWorkflow.isActive || state.browserWorkflow.taskId != workingTask.id) {
                            state.copy(
                                cloudBrowserStatus = CloudBrowserStatus.CONNECTING,
                                backendHealthDetail = detail
                            )
                        } else {
                            state.copy(
                                cloudBrowserStatus = CloudBrowserStatus.CONNECTING,
                                backendHealthDetail = detail,
                                browserWorkflow = state.browserWorkflow.copy(
                                    stageLabel = wakeStage,
                                    currentStep = detail,
                                    honestStatusNote = detail
                                )
                            )
                        }
                    }
                } ?: remoteBrowserAgent.executeTask(
                    baseUrl = settings.cloudBackendUrl,
                    request = backendRequest,
                    language = replyLanguage
                )
            } finally {
                tickerJob.cancel()
            }

            val elapsedMs = System.currentTimeMillis() - startTime

            // STEP 7: Verify Outcome & Handle CAPTCHA / Login / Form Confirmation / Success
            when (remoteResp.status) {
                BrowserAgentStatus.PHASE_3_NOT_CONNECTED,
                BrowserAgentStatus.AUTH_REQUIRED,
                BrowserAgentStatus.FAILED,
                BrowserAgentStatus.CANCELLED -> {
                    val isCancelled = remoteResp.status == BrowserAgentStatus.CANCELLED
                    val finalStatus = when (remoteResp.status) {
                        BrowserAgentStatus.CANCELLED -> TaskStatus.CANCELLED
                        BrowserAgentStatus.AUTH_REQUIRED -> TaskStatus.NEEDS_USER
                        else -> TaskStatus.FAILED
                    }
                    val errText = remoteResp.honestNotice.ifBlank { remoteResp.errorDetail ?: "Cloud Browser task failed." }
                    val updatedSteps = workingTask.steps.mapIndexed { idx, st ->
                        if (idx == execIndex) st.copy(status = StepStatus.FAILED, detail = errText)
                        else if (idx > execIndex) st.copy(status = StepStatus.SKIPPED)
                        else st
                    }
                    val failedTask = workingTask.copy(
                        steps = updatedSteps,
                        status = finalStatus,
                        progressPercent = remoteResp.progressPercent.coerceAtLeast(workingTask.progressPercent),
                        completionTimeMs = System.currentTimeMillis(),
                        errorSummary = errText,
                        targetUrl = remoteResp.currentUrl
                    )
                    repository.updateTask(failedTask)
                    syncTaskToFirestore(failedTask)

                    _snapshot.update {
                        it.copy(
                            avatarState = if (isCancelled) AvatarAnimationState.IDLE else AvatarAnimationState.ERROR,
                            cloudBrowserStatus = if (remoteResp.status == BrowserAgentStatus.PHASE_3_NOT_CONNECTED) {
                                CloudBrowserStatus.NOT_CONFIGURED
                            } else {
                                CloudBrowserStatus.ERROR
                            },
                            backendHealthDetail = remoteResp.errorDetail ?: errText,
                            browserWorkflow = it.browserWorkflow.copy(
                                isActive = true,
                                backendTaskId = remoteResp.backendTaskId,
                                progressPercent = remoteResp.progressPercent,
                                elapsedMs = elapsedMs,
                                currentStep = remoteResp.currentStep.ifBlank { "Stopped" },
                                failedSteps = remoteResp.failedSteps.ifEmpty { listOf(errText) },
                                honestStatusNote = errText,
                                handoffUrl = remoteResp.safeHandoffUrl
                            )
                        )
                    }
                    deliverSophiaReply(errText, failedTask.id, settings, replyLanguage)
                    scheduleMoodReset(if (isCancelled) AvatarAnimationState.IDLE else AvatarAnimationState.ERROR, 3_500L)
                }

                BrowserAgentStatus.NEEDS_USER -> {
                    val barrierMsg = remoteResp.honestNotice.ifBlank {
                        "Website requested manual verification (Login / CAPTCHA / 2FA). Sophia paused honestly without bypassing it."
                    }
                    val pausedSteps = workingTask.steps.mapIndexed { idx, st ->
                        if (idx == execIndex) st.copy(status = StepStatus.PAUSED, detail = barrierMsg)
                        else st
                    }
                    val needsUserTask = workingTask.copy(
                        steps = pausedSteps,
                        status = TaskStatus.NEEDS_USER,
                        progressPercent = remoteResp.progressPercent.coerceIn(40, 90),
                        targetUrl = remoteResp.currentUrl,
                        sourceUrls = remoteResp.sourceUrls,
                        errorSummary = barrierMsg,
                        verificationEvidence = "Manual verification barrier detected safely"
                    )
                    repository.updateTask(needsUserTask)
                    syncTaskToFirestore(needsUserTask)

                    _snapshot.update {
                        it.copy(
                            avatarState = AvatarAnimationState.THINKING,
                            cloudBrowserStatus = CloudBrowserStatus.CONNECTED,
                            browserWorkflow = it.browserWorkflow.copy(
                                isActive = true,
                                backendTaskId = remoteResp.backendTaskId,
                                currentUrl = remoteResp.currentUrl,
                                pageTitle = remoteResp.pageTitle,
                                progressPercent = needsUserTask.progressPercent,
                                elapsedMs = elapsedMs,
                                barrierDetected = true,
                                screenshotBase64 = remoteResp.screenshotBase64,
                                honestStatusNote = barrierMsg,
                                handoffUrl = remoteResp.safeHandoffUrl
                            )
                        )
                    }
                    deliverSophiaReply(barrierMsg, needsUserTask.id, settings, replyLanguage)
                }

                BrowserAgentStatus.AWAITING_CONFIRMATION -> {
                    val previewMsg = remoteResp.formPreview?.warning?.takeIf { it.isNotBlank() }
                        ?: when (replyLanguage) {
                            AppLanguage.HINDI -> "फॉर्म प्रीव्यू तैयार है! कृपया जाँचें और केवल सही होने पर 'Confirm Submit Form' दबाएँ।"
                            AppLanguage.HINGLISH -> "Form preview ready hai! Please check karein aur sahi lagne par hi 'Confirm Submit Form' dabayein."
                            AppLanguage.ENGLISH -> "Form preview is ready! Please review the filled fields and tap 'Confirm Submit Form' to submit."
                        }
                    val awaitingTask = workingTask.copy(
                        steps = updateStepState(workingTask, execIndex, StepStatus.COMPLETED, "Form filled safely without submitting").steps,
                        status = TaskStatus.AWAITING_APPROVAL,
                        progressPercent = 85,
                        targetUrl = remoteResp.currentUrl,
                        sourceUrls = remoteResp.sourceUrls,
                        approvalRequired = true,
                        approvalReason = previewMsg,
                        verificationEvidence = "Form stopped safely before submission"
                    )
                    repository.updateTask(awaitingTask)
                    syncTaskToFirestore(awaitingTask)

                    _snapshot.update {
                        it.copy(
                            avatarState = AvatarAnimationState.THINKING,
                            cloudBrowserStatus = CloudBrowserStatus.CONNECTED,
                            browserWorkflow = BrowserWorkflowState(
                                isActive = true,
                                taskId = awaitingTask.id,
                                backendTaskId = remoteResp.backendTaskId,
                                taskName = awaitingTask.userGoal,
                                category = category,
                                currentUrl = remoteResp.currentUrl,
                                pageTitle = remoteResp.pageTitle,
                                currentStep = "Awaiting manual form submit confirmation",
                                stageLabel = "Form Preview Ready",
                                progressPercent = 85,
                                startTimeMs = startTime,
                                elapsedMs = elapsedMs,
                                phase3Connected = true,
                                completedSteps = remoteResp.completedSteps,
                                pendingSteps = remoteResp.pendingSteps,
                                screenshotBase64 = remoteResp.screenshotBase64,
                                formPreview = remoteResp.formPreview,
                                sourceUrls = remoteResp.sourceUrls,
                                honestStatusNote = previewMsg
                            )
                        )
                    }
                    deliverSophiaReply(previewMsg, awaitingTask.id, settings, replyLanguage)
                }

                BrowserAgentStatus.SUCCESS -> {
                    // STEP 7b & 8: Gemini multi-source synthesis + Report
                    val summaryBlock = buildExtractedBlocksForGemini(remoteResp)
                    val shouldSynthesizeWithGemini = settings.aiBrainEnabled &&
                        summaryBlock.isNotEmpty() &&
                        parsed.actionType in setOf(
                            ActionType.BROWSER_RESEARCH,
                            ActionType.BROWSER_COMPARE_PAGES,
                            ActionType.BROWSER_SUMMARIZE_PAGE,
                            ActionType.BROWSER_YOUTUBE_AUTOMATION,
                            ActionType.BROWSER_READ_PAGE
                        )

                    var finalSummary = ""
                    if (shouldSynthesizeWithGemini) {
                        val aiSum = aiProvider.summarizeBrowserContent(
                            topic = workingTask.userGoal,
                            extractedSourceBlocks = summaryBlock,
                            compareMode = parsed.actionType == ActionType.BROWSER_COMPARE_PAGES,
                            preferredLanguage = replyLanguage,
                            modelId = settings.selectedModelId
                        )
                        finalSummary = aiSum.getOrElse { "" }
                    }
                    if (finalSummary.isBlank()) {
                        finalSummary = buildDeterministicSummary(remoteResp, parsed.actionType, replyLanguage)
                    }

                    val completedSteps = workingTask.steps.map {
                        it.copy(status = StepStatus.COMPLETED, detail = it.detail.ifBlank { "Verified" })
                    }
                    val doneTask = workingTask.copy(
                        steps = completedSteps,
                        currentStepIndex = completedSteps.lastIndex.coerceAtLeast(0),
                        progressPercent = 100,
                        status = TaskStatus.COMPLETED,
                        completionTimeMs = System.currentTimeMillis(),
                        targetUrl = remoteResp.currentUrl,
                        sourceUrls = remoteResp.sourceUrls,
                        finalResultSummary = finalSummary,
                        verificationEvidence = "Cloud Browser Verified • ${remoteResp.sourceUrls.size} source(s) • ${elapsedMs}ms"
                    )
                    repository.updateTask(doneTask)
                    syncTaskToFirestore(doneTask)

                    if (parsed.actionType in setOf(
                            ActionType.BROWSER_RESEARCH,
                            ActionType.BROWSER_COMPARE_PAGES,
                            ActionType.BROWSER_SUMMARIZE_PAGE
                        ) && _snapshot.value.authUser != null
                    ) {
                        firestoreHistory.saveResearchNote(
                            query = parsed.payload.ifBlank { workingTask.userGoal },
                            languageCode = replyLanguage.code,
                            summary = finalSummary,
                            comparisonSummary = if (parsed.actionType == ActionType.BROWSER_COMPARE_PAGES) finalSummary else null,
                            sourceUrls = remoteResp.sourceUrls
                        )
                    }

                    _snapshot.update {
                        it.copy(
                            avatarState = AvatarAnimationState.SUCCESS,
                            cloudBrowserStatus = CloudBrowserStatus.CONNECTED,
                            backendHealthDetail = "Connected • Last task ${elapsedMs}ms",
                            browserWorkflow = BrowserWorkflowState(
                                isActive = true,
                                taskId = doneTask.id,
                                backendTaskId = remoteResp.backendTaskId,
                                taskName = doneTask.userGoal,
                                category = category,
                                query = parsed.payload,
                                currentUrl = remoteResp.currentUrl,
                                pageTitle = remoteResp.pageTitle,
                                currentStep = "Completed",
                                stageLabel = if (replyLanguage == AppLanguage.HINDI) "पूरा हुआ!" else "Completed!",
                                progressPercent = 100,
                                startTimeMs = startTime,
                                elapsedMs = elapsedMs,
                                phase3Connected = true,
                                completedSteps = remoteResp.completedSteps.ifEmpty { completedSteps.map { s -> s.title } },
                                pendingSteps = emptyList(),
                                results = remoteResp.results,
                                youtubeVideos = remoteResp.youtubeVideos,
                                extractedHeadings = remoteResp.headings,
                                extractedSummary = finalSummary,
                                comparisonSummary = if (parsed.actionType == ActionType.BROWSER_COMPARE_PAGES) finalSummary else "",
                                sourceUrls = remoteResp.sourceUrls,
                                screenshotBase64 = remoteResp.screenshotBase64,
                                handoffUrl = remoteResp.safeHandoffUrl,
                                honestStatusNote = finalSummary
                            )
                        )
                    }
                    deliverSophiaReply(finalSummary, doneTask.id, settings, replyLanguage)
                    scheduleMoodReset(AvatarAnimationState.SUCCESS, 3_500L)
                }
            }
        }
        activeJobs[task.id] = job
        job.invokeOnCompletion { activeJobs.remove(task.id) }
    }

    fun confirmBrowserFormSubmit() {
        scope.launch {
            val preview = _snapshot.value.browserWorkflow.formPreview ?: return@launch
            val settings = _snapshot.value.settings
            val taskId = _snapshot.value.browserWorkflow.taskId
            val lang = settings.language

            // Built-in WebView local form safety: NEVER auto-click final Submit button on untrusted sites;
            // guide user to inspect the highlighted form directly in the Built-in WebView tab!
            if (preview.backendTaskId.startsWith("webview_local_")) {
                val filledMsg = when (lang) {
                    AppLanguage.HINDI -> "फ़ॉर्म प्रीव्यू सत्यापित हुआ! आपकी सुरक्षा के लिए अंतिम सबमिट बटन आप स्वयं Browser टैब में दबाएँ।"
                    AppLanguage.HINGLISH -> "Form preview verify ho gaya! Aapki safety ke liye final Submit button khud Browser tab mein tap karein."
                    AppLanguage.ENGLISH -> "Form preview confirmed! For safety, please tap the final Submit button yourself inside the Browser tab."
                }
                taskId?.let { id ->
                    repository.getTask(id)?.let { t ->
                        val done = t.copy(
                            status = TaskStatus.COMPLETED,
                            progressPercent = 100,
                            completionTimeMs = System.currentTimeMillis(),
                            finalResultSummary = filledMsg,
                            verificationEvidence = "Built-in Browser form preview approved (manual submit safety)"
                        )
                        repository.updateTask(done)
                        syncTaskToFirestore(done)
                    }
                }
                _snapshot.update {
                    it.copy(
                        avatarState = AvatarAnimationState.SUCCESS,
                        browserWorkflow = it.browserWorkflow.copy(
                            progressPercent = 100,
                            formPreview = null,
                            extractedSummary = filledMsg,
                            honestStatusNote = filledMsg
                        )
                    )
                }
                deliverSophiaReply(filledMsg, taskId ?: 0L, settings, lang)
                scheduleMoodReset(AvatarAnimationState.SUCCESS, 3_000L)
                return@launch
            }

            _snapshot.update {
                it.copy(
                    avatarState = AvatarAnimationState.WORKING,
                    browserWorkflow = it.browserWorkflow.copy(
                        stageLabel = "Submitting after explicit confirmation...",
                        progressPercent = 92
                    )
                )
            }
            val resp = remoteBrowserAgent.confirmSubmitForm(
                baseUrl = settings.cloudBackendUrl,
                backendTaskId = preview.backendTaskId,
                userConfirmedSubmit = true
            )
            val existingTask = taskId?.let { repository.getTask(it) }
            if (resp.status == BrowserAgentStatus.SUCCESS) {
                val msg = when (lang) {
                    AppLanguage.HINDI -> "आपकी पुष्टि के बाद फॉर्म सफलतापूर्वक सबमिट हो गया! (${resp.pageTitle.ifBlank { resp.currentUrl }})"
                    AppLanguage.HINGLISH -> "Aapki confirmation ke baad form submit ho gaya! (${resp.pageTitle.ifBlank { resp.currentUrl }})"
                    AppLanguage.ENGLISH -> "Form submitted successfully after your confirmation (${resp.pageTitle.ifBlank { resp.currentUrl }})."
                }
                existingTask?.let { t ->
                    val done = t.copy(
                        status = TaskStatus.COMPLETED,
                        progressPercent = 100,
                        completionTimeMs = System.currentTimeMillis(),
                        finalResultSummary = msg,
                        targetUrl = resp.currentUrl,
                        verificationEvidence = "Submitted strictly after manual confirmation"
                    )
                    repository.updateTask(done)
                    syncTaskToFirestore(done)
                }
                _snapshot.update {
                    it.copy(
                        avatarState = AvatarAnimationState.SUCCESS,
                        browserWorkflow = it.browserWorkflow.copy(
                            progressPercent = 100,
                            currentUrl = resp.currentUrl,
                            pageTitle = resp.pageTitle,
                            screenshotBase64 = resp.screenshotBase64,
                            formPreview = null,
                            extractedSummary = msg,
                            honestStatusNote = msg
                        )
                    )
                }
                deliverSophiaReply(msg, taskId ?: 0L, settings, lang)
                scheduleMoodReset(AvatarAnimationState.SUCCESS, 3_200L)
            } else {
                val err = resp.errorDetail ?: "Form submit failed"
                existingTask?.let { t ->
                    val failed = t.copy(
                        status = TaskStatus.FAILED,
                        completionTimeMs = System.currentTimeMillis(),
                        errorSummary = err
                    )
                    repository.updateTask(failed)
                    syncTaskToFirestore(failed)
                }
                _snapshot.update {
                    it.copy(
                        avatarState = AvatarAnimationState.ERROR,
                        browserWorkflow = it.browserWorkflow.copy(
                            formPreview = null,
                            honestStatusNote = err
                        )
                    )
                }
                deliverSophiaReply(err, taskId ?: 0L, settings, lang)
                scheduleMoodReset(AvatarAnimationState.ERROR, 3_200L)
            }
        }
    }

    fun rejectBrowserFormSubmit() {
        scope.launch {
            val wf = _snapshot.value.browserWorkflow
            val settings = _snapshot.value.settings
            if (wf.backendTaskId.isNotBlank() && settings.cloudBackendUrl.isNotBlank()) {
                remoteBrowserAgent.cancelBackendTask(settings.cloudBackendUrl, wf.backendTaskId)
            }
            wf.taskId?.let { id ->
                repository.getTask(id)?.let { t ->
                    val cancelled = t.copy(
                        status = TaskStatus.CANCELLED,
                        completionTimeMs = System.currentTimeMillis(),
                        errorSummary = "Form submission cancelled by user before submitting"
                    )
                    repository.updateTask(cancelled)
                    syncTaskToFirestore(cancelled)
                }
            }
            val msg = when (settings.language) {
                AppLanguage.HINDI -> "ठीक है Sir, फॉर्म सबमिशन रद्द कर दिया गया। डेटा सबमिट नहीं हुआ।"
                AppLanguage.HINGLISH -> "Theek hai Sir, form submission cancel kar diya gaya. Data submit nahi hua."
                AppLanguage.ENGLISH -> "Form submission cancelled safely. Nothing was submitted."
            }
            _snapshot.update {
                it.copy(
                    avatarState = AvatarAnimationState.IDLE,
                    browserWorkflow = it.browserWorkflow.copy(
                        formPreview = null,
                        honestStatusNote = msg
                    )
                )
            }
            deliverSophiaReply(msg, wf.taskId ?: 0L, settings, settings.language)
        }
    }

    fun pauseActiveBrowserTask() {
        val wf = _snapshot.value.browserWorkflow
        val taskId = wf.taskId
        if (taskId != null) {
            pauseTask(taskId)
        }
        if (wf.backendTaskId.isNotBlank() && _snapshot.value.settings.cloudBackendUrl.isNotBlank()) {
            scope.launch {
                remoteBrowserAgent.pauseBackendTask(_snapshot.value.settings.cloudBackendUrl, wf.backendTaskId)
            }
        }
        _snapshot.update { it.copy(browserWorkflow = it.browserWorkflow.copy(isPaused = true)) }
    }

    fun resumeActiveBrowserTask() {
        val wf = _snapshot.value.browserWorkflow
        val taskId = wf.taskId
        if (wf.backendTaskId.isNotBlank() && _snapshot.value.settings.cloudBackendUrl.isNotBlank()) {
            scope.launch {
                remoteBrowserAgent.resumeBackendTask(_snapshot.value.settings.cloudBackendUrl, wf.backendTaskId)
            }
        }
        if (taskId != null) {
            resumeTask(taskId)
        }
        _snapshot.update { it.copy(browserWorkflow = it.browserWorkflow.copy(isPaused = false)) }
    }

    fun cancelActiveBrowserTask() {
        val wf = _snapshot.value.browserWorkflow
        wf.taskId?.let { cancelTask(it) } ?: emergencyStopAll()
    }

    fun retryTask(taskId: Long) {
        scope.launch {
            val task = repository.getTask(taskId) ?: return@launch
            // Terminal Firestore records are immutable by rule, so retrying creates a brand-new task run
            submitCommand(rawCommand = task.userGoal, isVoice = false)
        }
    }

    fun retryLatestWorkflow() {
        val wf = _snapshot.value.browserWorkflow
        val id = wf.taskId
        if (id != null) {
            retryTask(id)
        } else if (wf.taskName.isNotBlank()) {
            submitCommand(wf.taskName, isVoice = false)
        }
    }

    fun deleteFirestoreTask(docId: String) {
        scope.launch {
            firestoreHistory.deleteAutomationTask(docId)
        }
    }

    private fun runAnimatedBrowserSearchWorkflow(
        task: SophiaTask,
        parsed: ParsedCommand,
        settings: SophiaSettings,
        replyLanguage: AppLanguage = settings.language
    ) {
        activeJobs.remove(task.id)?.cancel()
        val job = scope.launch {
            val query = parsed.payload.ifBlank { task.userGoal }

            val introAck = when (replyLanguage) {
                AppLanguage.HINDI -> "बिल्कुल Sir, अभी देखती हूँ!"
                AppLanguage.HINGLISH -> "Bilkul Sir, abhi dekhti hoon!"
                AppLanguage.ENGLISH -> "Right away Sir, let me check!"
            }
            if (settings.ttsEnabled) {
                speakMessage(introAck, replyLanguage)
            }

            _snapshot.update {
                it.copy(
                    avatarState = AvatarAnimationState.WORKING,
                    browserWorkflow = BrowserWorkflowState(
                        isActive = true,
                        taskId = task.id,
                        taskName = task.userGoal,
                        category = "BROWSER_RESEARCH",
                        query = query,
                        stageLabel = if (replyLanguage == AppLanguage.HINDI) "लैपटॉप खोल रही हूँ..." else "Opening laptop workspace...",
                        progressPercent = 20,
                        phase3Connected = false
                    )
                )
            }
            var workingTask = task.copy(status = TaskStatus.RUNNING, progressPercent = 20)
            workingTask = updateStepState(workingTask, 0, StepStatus.COMPLETED, "Goal recognized")
            if (workingTask.steps.size > 1) {
                workingTask = updateStepState(workingTask, 1, StepStatus.RUNNING, "Laptop working mode active")
            }
            repository.updateTask(workingTask)
            delay(900L)

            _snapshot.update {
                it.copy(
                    avatarState = AvatarAnimationState.SEARCHING,
                    browserWorkflow = it.browserWorkflow.copy(
                        progressPercent = 45,
                        stageLabel = if (replyLanguage == AppLanguage.HINDI) {
                            "Cloud Browser कनेक्शन जांच रही हूँ..."
                        } else {
                            "Checking Cloud Browser Backend..."
                        }
                    )
                )
            }
            delay(800L)

            val browserResult = legacyBrowserStub.searchAndExtract(
                request = BrowserSearchRequest(query = query, maxItems = 10),
                language = replyLanguage
            )

            _snapshot.update {
                it.copy(
                    avatarState = AvatarAnimationState.THINKING,
                    browserWorkflow = BrowserWorkflowState(
                        isActive = true,
                        taskId = workingTask.id,
                        taskName = workingTask.userGoal,
                        category = "BROWSER_RESEARCH",
                        query = query,
                        stageLabel = if (replyLanguage == AppLanguage.HINDI) {
                            "Cloud Browser URL आवश्यक • फ़ोन ब्राउज़र विकल्प तैयार"
                        } else {
                            "Cloud Backend URL not configured • Phone browser handoff ready"
                        },
                        progressPercent = 50,
                        phase3Connected = false,
                        results = browserResult.items,
                        handoffUrl = browserResult.safeHandoffUrl,
                        honestStatusNote = browserResult.honestNotice
                    )
                )
            }

            val awaitingTask = workingTask.copy(
                steps = workingTask.steps.mapIndexed { idx, s ->
                    when (idx) {
                        0 -> s.copy(status = StepStatus.COMPLETED)
                        1 -> s.copy(status = StepStatus.COMPLETED, detail = "Checked Cloud Browser Backend URL")
                        else -> s.copy(status = StepStatus.PENDING, detail = "Awaiting user approval for phone browser")
                    }
                },
                status = TaskStatus.AWAITING_APPROVAL,
                progressPercent = 50,
                actionType = ActionType.WEB_SEARCH,
                actionPayload = query,
                approvalRequired = true,
                approvalReason = parsed.approvalReason,
                verificationEvidence = "Honest check: Backend URL blank; ready to launch phone browser on approval."
            )
            repository.updateTask(awaitingTask)
            syncTaskToFirestore(awaitingTask)
            deliverSophiaReply(browserResult.honestNotice, awaitingTask.id, settings, replyLanguage)
        }
        activeJobs[task.id] = job
        job.invokeOnCompletion { activeJobs.remove(task.id) }
    }

    private suspend fun pauseTaskForApproval(
        task: SophiaTask,
        reason: String,
        settings: SophiaSettings,
        replyLanguage: AppLanguage = settings.language
    ) {
        val awaitingSteps = task.steps.mapIndexed { idx, step ->
            if (idx == 0) step.copy(status = StepStatus.COMPLETED, detail = "Validated safely") else step
        }
        val paused = task.copy(
            steps = awaitingSteps,
            currentStepIndex = 1.coerceAtMost(awaitingSteps.lastIndex.coerceAtLeast(0)),
            progressPercent = 30,
            status = TaskStatus.AWAITING_APPROVAL,
            approvalRequired = true,
            approvalReason = reason
        )
        repository.updateTask(paused)
        syncTaskToFirestore(paused)
        _snapshot.update { it.copy(avatarState = AvatarAnimationState.THINKING) }
        deliverSophiaReply(reason, task.id, settings, replyLanguage)
    }

    fun approveTask(taskId: Long) {
        scope.launch {
            val task = repository.getTask(taskId) ?: return@launch
            if (task.status != TaskStatus.AWAITING_APPROVAL) return@launch
            val settings = _snapshot.value.settings
            if (isCloudBrowserAction(task.actionType)) {
                runCloudBrowserPipeline(
                    task = task.copy(approvalRequired = false),
                    parsed = ParsedCommand(
                        actionType = task.actionType,
                        payload = task.actionPayload,
                        requiresApproval = false,
                        steps = task.steps,
                        summaryReply = ""
                    ),
                    settings = settings,
                    replyLanguage = settings.language,
                    skipInitialApproval = true
                )
                return@launch
            }
            _snapshot.update { it.copy(browserWorkflow = BrowserWorkflowState()) }
            launchLocalTaskExecution(
                task = task.copy(approvalRequired = false),
                summaryReply = "",
                startStepIndex = 1,
                replyLanguage = settings.language
            )
        }
    }

    fun rejectTask(taskId: Long) {
        activeJobs.remove(taskId)?.cancel()
        scope.launch {
            val task = repository.getTask(taskId) ?: return@launch
            val settings = _snapshot.value.settings
            val msg = when (settings.language) {
                AppLanguage.HINDI -> "ठीक है Sir, अनुमति रद्द कर दी गई। कोई बाहरी ऐप या लिंक नहीं खोला गया।"
                AppLanguage.HINGLISH -> "Theek hai Sir, approval cancel kar di gayi. Koi external app ya link nahi khola gaya."
                AppLanguage.ENGLISH -> "Understood Sir, action cancelled. No external app or link was opened."
            }
            _snapshot.update {
                it.copy(
                    avatarState = AvatarAnimationState.IDLE,
                    browserWorkflow = BrowserWorkflowState()
                )
            }
            val cancelled = task.copy(
                status = TaskStatus.CANCELLED,
                completionTimeMs = System.currentTimeMillis(),
                errorSummary = msg
            )
            repository.updateTask(cancelled)
            syncTaskToFirestore(cancelled)
            deliverSophiaReply(msg, taskId, settings, settings.language)
        }
    }

    fun pauseTask(taskId: Long) {
        activeJobs.remove(taskId)?.cancel()
        scope.launch {
            val task = repository.getTask(taskId) ?: return@launch
            if (!task.status.isActive || task.status == TaskStatus.PAUSED) return@launch
            val pausedSteps = task.steps.mapIndexed { idx, step ->
                if (idx == task.currentStepIndex && step.status != StepStatus.COMPLETED) {
                    step.copy(status = StepStatus.PAUSED, detail = "Paused by user")
                } else {
                    step
                }
            }
            val paused = task.copy(steps = pausedSteps, status = TaskStatus.PAUSED)
            repository.updateTask(paused)
            syncTaskToFirestore(paused)
        }
    }

    fun resumeTask(taskId: Long) {
        scope.launch {
            val task = repository.getTask(taskId) ?: return@launch
            if (task.status != TaskStatus.PAUSED) return@launch
            val settings = _snapshot.value.settings
            if (isCloudBrowserAction(task.actionType)) {
                runCloudBrowserPipeline(
                    task = task,
                    parsed = ParsedCommand(
                        actionType = task.actionType,
                        payload = task.actionPayload,
                        requiresApproval = false,
                        steps = task.steps,
                        summaryReply = ""
                    ),
                    settings = settings,
                    replyLanguage = settings.language,
                    skipInitialApproval = true
                )
            } else {
                launchLocalTaskExecution(task, "", task.currentStepIndex, settings.language)
            }
        }
    }

    fun cancelTask(taskId: Long) {
        val activeBackendId = _snapshot.value.browserWorkflow.takeIf { it.taskId == taskId }?.backendTaskId
        val backendUrl = _snapshot.value.settings.cloudBackendUrl
        if (!activeBackendId.isNullOrBlank() && backendUrl.isNotBlank()) {
            scope.launch { remoteBrowserAgent.cancelBackendTask(backendUrl, activeBackendId) }
        }
        activeJobs.remove(taskId)?.cancel()
        scope.launch {
            val task = repository.getTask(taskId) ?: return@launch
            val cancelled = task.copy(
                status = TaskStatus.CANCELLED,
                completionTimeMs = System.currentTimeMillis(),
                errorSummary = "Cancelled by user"
            )
            repository.updateTask(cancelled)
            syncTaskToFirestore(cancelled)
            _snapshot.update { state ->
                if (state.browserWorkflow.taskId == taskId) {
                    state.copy(
                        avatarState = AvatarAnimationState.IDLE,
                        browserWorkflow = state.browserWorkflow.copy(isActive = false, isPaused = false)
                    )
                } else {
                    state
                }
            }
        }
    }

    fun deleteTask(taskId: Long) {
        activeJobs.remove(taskId)?.cancel()
        scope.launch { repository.deleteTask(taskId) }
    }

    fun dismissBrowserWorkflow() {
        _snapshot.update { it.copy(browserWorkflow = BrowserWorkflowState(), avatarState = AvatarAnimationState.IDLE) }
    }

    private fun launchLocalTaskExecution(
        task: SophiaTask,
        summaryReply: String,
        startStepIndex: Int,
        replyLanguage: AppLanguage
    ) {
        activeJobs.remove(task.id)?.cancel()
        val job = scope.launch {
            val settings = _snapshot.value.settings
            var workingTask = task.copy(status = TaskStatus.RUNNING, progressPercent = 25, errorSummary = "")
            _snapshot.update {
                it.copy(
                    avatarState = when (workingTask.actionType) {
                        ActionType.GOODBYE_ACTION -> AvatarAnimationState.GOODBYE
                        ActionType.SEARCH_YOUTUBE, ActionType.WEB_SEARCH -> AvatarAnimationState.SEARCHING
                        else -> AvatarAnimationState.WORKING
                    }
                )
            }

            if (startStepIndex <= 0 && workingTask.steps.isNotEmpty()) {
                workingTask = updateStepState(workingTask, 0, StepStatus.RUNNING, "Validating allowlist...")
                repository.updateTask(workingTask)
                delay(180)
                workingTask = updateStepState(workingTask, 0, StepStatus.COMPLETED, "Validated safely")
                    .copy(progressPercent = 45)
                repository.updateTask(workingTask)
            }

            if (workingTask.actionType == ActionType.UNSUPPORTED_PHASE_FEATURE) {
                val stopped = updateStepState(
                    workingTask,
                    1.coerceAtMost(workingTask.steps.lastIndex.coerceAtLeast(0)),
                    StepStatus.SKIPPED,
                    "Scheduled for Phase 4"
                ).copy(
                    status = TaskStatus.NEEDS_USER,
                    progressPercent = 100,
                    completionTimeMs = System.currentTimeMillis(),
                    verificationEvidence = "Stopped honestly without simulating unsupported feature"
                )
                repository.updateTask(stopped)
                syncTaskToFirestore(stopped)
                deliverSophiaReply(summaryReply, workingTask.id, settings, replyLanguage)
                scheduleMoodReset(AvatarAnimationState.THINKING, 3_000L)
                return@launch
            }

            val execIndex = 1.coerceAtMost(workingTask.steps.lastIndex.coerceAtLeast(0))
            if (startStepIndex <= execIndex) {
                workingTask = updateStepState(workingTask, execIndex, StepStatus.RUNNING, "Executing...")
                    .copy(progressPercent = 70)
                repository.updateTask(workingTask)
                delay(200)
            }

            if (workingTask.actionType == ActionType.SWITCH_LANGUAGE) {
                repository.setLanguage(AppLanguage.fromCode(workingTask.actionPayload))
            }

            if (workingTask.actionType == ActionType.PICK_LOCAL_PHOTO) {
                _snapshot.update {
                    it.copy(
                        pendingPhotoPickRequest = LocalPhotoPickRequest(
                            queryHint = workingTask.actionPayload
                        )
                    )
                }
            }

            val result = actionAdapter.execute(
                actionType = workingTask.actionType,
                payload = workingTask.actionPayload,
                language = replyLanguage
            )

            workingTask = workingTask.copy(status = TaskStatus.VERIFYING, progressPercent = 90)
            val verifyIndex = 2.coerceAtMost(workingTask.steps.lastIndex.coerceAtLeast(0))
            if (result.verified) {
                workingTask = updateStepState(workingTask, execIndex, StepStatus.COMPLETED, "Executed")
                workingTask = updateStepState(workingTask, verifyIndex, StepStatus.COMPLETED, result.evidence)
                val finalReply = summaryReply.ifBlank { result.message }
                val done = workingTask.copy(
                    status = TaskStatus.COMPLETED,
                    progressPercent = 100,
                    completionTimeMs = System.currentTimeMillis(),
                    finalResultSummary = finalReply,
                    verificationEvidence = result.evidence,
                    errorSummary = ""
                )
                repository.updateTask(done)
                syncTaskToFirestore(done)
                val targetMood = if (workingTask.actionType == ActionType.GOODBYE_ACTION) {
                    AvatarAnimationState.GOODBYE
                } else {
                    AvatarAnimationState.SUCCESS
                }
                _snapshot.update { it.copy(avatarState = targetMood) }
                deliverSophiaReply(finalReply, workingTask.id, settings, replyLanguage)
                scheduleMoodReset(targetMood, 3_200L)
            } else {
                workingTask = updateStepState(workingTask, execIndex, StepStatus.FAILED, result.error ?: "Failed")
                workingTask = updateStepState(workingTask, verifyIndex, StepStatus.FAILED, result.evidence)
                val failReply = result.message.ifBlank { summaryReply }
                val failed = workingTask.copy(
                    status = TaskStatus.FAILED,
                    progressPercent = 100,
                    completionTimeMs = System.currentTimeMillis(),
                    verificationEvidence = result.evidence,
                    errorSummary = result.error ?: result.message
                )
                repository.updateTask(failed)
                syncTaskToFirestore(failed)
                _snapshot.update { it.copy(avatarState = AvatarAnimationState.ERROR) }
                deliverSophiaReply(failReply, workingTask.id, settings, replyLanguage)
                scheduleMoodReset(AvatarAnimationState.ERROR, 3_500L)
            }
        }
        activeJobs[task.id] = job
        job.invokeOnCompletion { activeJobs.remove(task.id) }
    }

    private fun runBuiltInBrowserPipeline(
        task: SophiaTask,
        actionType: ActionType,
        payload: String,
        settings: SophiaSettings,
        replyLanguage: AppLanguage,
        extraClickText: String? = null
    ) {
        activeJobs.remove(task.id)?.cancel()
        val job = scope.launch {
            val startTime = System.currentTimeMillis()
            val execIndex = 2.coerceAtMost(task.steps.lastIndex.coerceAtLeast(0))
            var workingTask = updateStepState(task, execIndex, StepStatus.RUNNING, "Built-in WebView running...")
                .copy(status = TaskStatus.RUNNING, progressPercent = 45, operatingMode = OperatingMode.BROWSER)
            repository.updateTask(workingTask)

            _snapshot.update {
                it.copy(
                    avatarState = if (actionType == ActionType.BROWSER_RESEARCH ||
                        actionType == ActionType.BROWSER_YOUTUBE_AUTOMATION ||
                        actionType == ActionType.BROWSER_COMPARE_PAGES
                    ) AvatarAnimationState.SEARCHING else AvatarAnimationState.WORKING,
                    browserWorkflow = BrowserWorkflowState(
                        isActive = true,
                        taskId = workingTask.id,
                        taskName = workingTask.userGoal,
                        category = workingTask.category,
                        query = payload,
                        currentUrl = browserManager.activeTab.url,
                        pageTitle = browserManager.activeTab.title,
                        currentStep = "Running in Built-in Browser...",
                        stageLabel = if (replyLanguage == AppLanguage.HINDI) "Built-in ब्राउज़र चल रहा है..." else "Built-in Browser active...",
                        progressPercent = 50,
                        startTimeMs = startTime,
                        elapsedMs = 0L,
                        phase3Connected = false,
                        operatingModeLabel = "Built-in Browser",
                        activeTabTitle = browserManager.activeTab.title
                    )
                )
            }

            if (actionType == ActionType.BROWSER_BOOKMARK_PAGE) {
                val tab = browserManager.activeTab
                repository.addBookmark(tab.title, tab.url)
                val msg = when (replyLanguage) {
                    AppLanguage.HINDI -> "बुकमार्क सेव हो गया: ${tab.title}"
                    AppLanguage.HINGLISH -> "Bookmark save ho gaya: ${tab.title}"
                    AppLanguage.ENGLISH -> "Bookmarked \"${tab.title}\"!"
                }
                val done = workingTask.copy(
                    steps = workingTask.steps.map { it.copy(status = StepStatus.COMPLETED) },
                    status = TaskStatus.COMPLETED,
                    progressPercent = 100,
                    completionTimeMs = System.currentTimeMillis(),
                    targetUrl = tab.url,
                    finalResultSummary = msg,
                    verificationEvidence = "Saved bookmark to Room DB"
                )
                repository.updateTask(done)
                syncTaskToFirestore(done)
                _snapshot.update {
                    it.copy(
                        avatarState = AvatarAnimationState.SUCCESS,
                        browserWorkflow = it.browserWorkflow.copy(
                            progressPercent = 100,
                            currentStep = "Bookmarked",
                            stageLabel = "Completed!",
                            honestStatusNote = msg
                        )
                    )
                }
                deliverSophiaReply(msg, done.id, settings, replyLanguage)
                scheduleMoodReset(AvatarAnimationState.SUCCESS, 2_800L)
                return@launch
            }

            val outcome = builtInBrowserOperator.execute(
                actionType = actionType,
                payload = payload,
                userGoal = workingTask.userGoal,
                settings = settings,
                language = replyLanguage,
                extraClickText = extraClickText
            )
            val elapsedMs = System.currentTimeMillis() - startTime
            val doneSteps = workingTask.steps.map {
                it.copy(
                    status = if (outcome.resultStatus == TaskStatus.FAILED) StepStatus.FAILED else StepStatus.COMPLETED,
                    detail = outcome.evidence
                )
            }
            val finalTask = workingTask.copy(
                steps = doneSteps,
                currentStepIndex = doneSteps.lastIndex.coerceAtLeast(0),
                progressPercent = if (outcome.resultStatus == TaskStatus.AWAITING_APPROVAL) 85 else 100,
                status = outcome.resultStatus,
                completionTimeMs = if (outcome.resultStatus.isActive) null else System.currentTimeMillis(),
                targetUrl = outcome.currentUrl,
                sourceUrls = outcome.results.map { it.url }.ifEmpty { listOfNotNull(outcome.currentUrl.takeIf { it.startsWith("http") }) },
                finalResultSummary = outcome.replyMessage,
                approvalRequired = outcome.resultStatus == TaskStatus.AWAITING_APPROVAL,
                approvalReason = if (outcome.resultStatus == TaskStatus.AWAITING_APPROVAL) outcome.replyMessage else "",
                verificationEvidence = outcome.evidence
            )
            repository.updateTask(finalTask)
            syncTaskToFirestore(finalTask)

            _snapshot.update {
                it.copy(
                    avatarState = when (outcome.resultStatus) {
                        TaskStatus.FAILED -> AvatarAnimationState.ERROR
                        TaskStatus.AWAITING_APPROVAL, TaskStatus.NEEDS_USER -> AvatarAnimationState.THINKING
                        else -> AvatarAnimationState.SUCCESS
                    },
                    browserWorkflow = BrowserWorkflowState(
                        isActive = true,
                        taskId = finalTask.id,
                        backendTaskId = outcome.formPreview?.backendTaskId.orEmpty(),
                        taskName = finalTask.userGoal,
                        category = finalTask.category,
                        query = payload,
                        currentUrl = outcome.currentUrl,
                        pageTitle = outcome.pageTitle,
                        currentStep = if (outcome.resultStatus == TaskStatus.AWAITING_APPROVAL) "Form Preview Ready" else "Completed",
                        stageLabel = if (replyLanguage == AppLanguage.HINDI) "Built-in ब्राउज़र तैयार" else "Built-in Browser Ready",
                        progressPercent = finalTask.progressPercent,
                        startTimeMs = startTime,
                        elapsedMs = elapsedMs,
                        phase3Connected = false,
                        completedSteps = doneSteps.map { s -> s.title },
                        results = outcome.results,
                        extractedHeadings = outcome.headings,
                        extractedSummary = outcome.replyMessage,
                        sourceUrls = finalTask.sourceUrls,
                        formPreview = outcome.formPreview,
                        handoffUrl = outcome.currentUrl,
                        honestStatusNote = outcome.replyMessage,
                        barrierDetected = outcome.barrierDetected,
                        operatingModeLabel = "Built-in Browser",
                        activeTabTitle = outcome.pageTitle,
                        localWebViewFormFill = outcome.formPreview != null
                    )
                )
            }
            deliverSophiaReply(outcome.replyMessage, finalTask.id, settings, replyLanguage)
            scheduleMoodReset(AvatarAnimationState.SUCCESS, 3_200L)
        }
        activeJobs[task.id] = job
        job.invokeOnCompletion { activeJobs.remove(task.id) }
    }

    private suspend fun executeGmailOtpLookup(
        query: String,
        taskId: Long?,
        settings: SophiaSettings,
        language: AppLanguage
    ) {
        val token = gmailOAuth.currentAccessToken()
        if (token.isNullOrBlank()) {
            val connectMsg = when (language) {
                AppLanguage.HINDI -> "जीमेल से कोड देखने के लिए कृपया पहले Settings में 'Connect Gmail (Read-Only)' से अनुमति दें।"
                AppLanguage.HINGLISH -> "Gmail se code dekhne ke liye please pehle Settings mein 'Connect Gmail (Read-Only)' enable karein."
                AppLanguage.ENGLISH -> "Please connect Gmail (Read-Only) in Settings first so I can check verification notices safely."
            }
            taskId?.let { id ->
                repository.getTask(id)?.let { t ->
                    repository.updateTask(
                        t.copy(
                            status = TaskStatus.NEEDS_USER,
                            progressPercent = 100,
                            completionTimeMs = System.currentTimeMillis(),
                            errorSummary = connectMsg
                        )
                    )
                }
            }
            deliverSophiaReply(connectMsg, taskId ?: 0L, settings, language)
            return
        }

        gmailOAuth.setChecking(true)
        val res = gmailClient.fetchRecentOtpNotices(token, query)
        gmailOAuth.setChecking(false)

        res.onSuccess { notices ->
            val topNotice = notices.firstOrNull()
            // Ephemeral ONLY: update volatile StateFlow, NEVER write OTP text to Room, DataStore, Firestore, or Logs!
            _snapshot.update {
                it.copy(
                    ephemeralOtpNotice = topNotice,
                    avatarState = if (topNotice != null) AvatarAnimationState.SUCCESS else AvatarAnimationState.THINKING
                )
            }
            val safeReply = if (topNotice != null) {
                when (language) {
                    AppLanguage.HINDI -> "ईमेल से सत्यापन सूचना मिल गई है — कृपया ऊपर सुरक्षित OTP कार्ड देखें (सुरक्षा के लिए चैट हिस्ट्री में कोड सेव नहीं किया गया है)।"
                    AppLanguage.HINGLISH -> "Email se verification notice mil gaya hai — upar secure OTP card dekhein (safety ke liye code chat mein save nahi kiya gaya)."
                    AppLanguage.ENGLISH -> "Found a verification notice from ${topNotice.sender} — check the secure ephemeral card above (OTP is not saved to history)."
                }
            } else {
                when (language) {
                    AppLanguage.HINDI -> "पिछले 2 दिनों में कोई नया OTP या सत्यापन ईमेल नहीं मिला।"
                    AppLanguage.HINGLISH -> "Pichle 2 din mein koi naya OTP ya verification email nahi mila."
                    AppLanguage.ENGLISH -> "No recent OTP or verification emails found in the last 2 days."
                }
            }
            taskId?.let { id ->
                repository.getTask(id)?.let { t ->
                    val done = t.copy(
                        steps = t.steps.map { s -> s.copy(status = StepStatus.COMPLETED) },
                        status = TaskStatus.COMPLETED,
                        progressPercent = 100,
                        completionTimeMs = System.currentTimeMillis(),
                        finalResultSummary = safeReply,
                        verificationEvidence = "Checked Gmail read-only in-memory without persisting OTP"
                    )
                    repository.updateTask(done)
                }
            }
            deliverSophiaReply(safeReply, taskId ?: 0L, settings, language)
        }.onFailure { err ->
            val errMsg = err.localizedMessage ?: "Gmail check failed."
            gmailOAuth.updateStatusMessage(errMsg)
            taskId?.let { id ->
                repository.getTask(id)?.let { t ->
                    repository.updateTask(
                        t.copy(
                            status = TaskStatus.FAILED,
                            progressPercent = 100,
                            completionTimeMs = System.currentTimeMillis(),
                            errorSummary = errMsg
                        )
                    )
                }
            }
            deliverSophiaReply(errMsg, taskId ?: 0L, settings, language)
        }
    }

    private fun buildRemoteBrowserRequest(
        actionType: ActionType,
        payload: String,
        userGoal: String,
        previousUrl: String?,
        extraClickText: String? = null
    ): RemoteBrowserRequest {
        return when (actionType) {
            ActionType.BROWSER_OPEN_WEBSITE -> RemoteBrowserRequest(
                action = RemoteBrowserAction.OPEN_WEBSITE,
                command = userGoal,
                url = payload.takeIf { it.startsWith("http") } ?: previousUrl
            )
            ActionType.BROWSER_CONTROL -> RemoteBrowserRequest(
                action = RemoteBrowserAction.BROWSER_CONTROL,
                command = userGoal,
                controlAction = payload.ifBlank { "REFRESH" },
                clickText = extraClickText
            )
            ActionType.BROWSER_READ_PAGE,
            ActionType.BROWSER_SUMMARIZE_PAGE -> {
                val explicitUrl = payload.takeIf { it.startsWith("http") }
                if (explicitUrl != null) {
                    RemoteBrowserRequest(
                        action = RemoteBrowserAction.OPEN_WEBSITE,
                        command = userGoal,
                        url = explicitUrl
                    )
                } else if (previousUrl != null) {
                    RemoteBrowserRequest(
                        action = RemoteBrowserAction.OPEN_WEBSITE,
                        command = userGoal,
                        url = previousUrl
                    )
                } else {
                    RemoteBrowserRequest(
                        action = RemoteBrowserAction.BROWSER_CONTROL,
                        command = userGoal,
                        controlAction = "REFRESH"
                    )
                }
            }
            ActionType.BROWSER_RESEARCH,
            ActionType.BROWSER_COMPARE_PAGES -> RemoteBrowserRequest(
                action = RemoteBrowserAction.WEB_RESEARCH,
                command = userGoal,
                query = payload.ifBlank { userGoal }
            )
            ActionType.BROWSER_YOUTUBE_AUTOMATION -> RemoteBrowserRequest(
                action = RemoteBrowserAction.YOUTUBE_AUTOMATION,
                command = userGoal,
                query = payload.ifBlank { userGoal },
                youtubeMode = if (userGoal.contains("channel", ignoreCase = true) ||
                    userGoal.contains("चैनल")
                ) {
                    "SEARCH_CHANNELS"
                } else {
                    "SEARCH_VIDEOS"
                }
            )
            ActionType.BROWSER_FORM_FILL_PREVIEW -> {
                val formUrl = payload.takeIf { it.startsWith("http") } ?: previousUrl ?: "https://example.com"
                RemoteBrowserRequest(
                    action = RemoteBrowserAction.FILL_FORM_PREVIEW,
                    command = userGoal,
                    url = formUrl
                )
            }
            else -> RemoteBrowserRequest(
                action = RemoteBrowserAction.WEB_RESEARCH,
                command = userGoal,
                query = payload.ifBlank { userGoal }
            )
        }
    }

    private fun buildExtractedBlocksForGemini(resp: RemoteBrowserTaskResponse): List<String> {
        val blocks = ArrayList<String>()
        if (resp.results.isNotEmpty()) {
            resp.results.take(5).forEach { item ->
                val text = buildString {
                    appendLine("Title: ${item.title}")
                    appendLine("URL: ${item.url}")
                    if (item.snippet.isNotBlank()) appendLine("Excerpt: ${item.snippet}")
                }
                blocks.add(text)
            }
        }
        if (resp.youtubeVideos.isNotEmpty()) {
            val ytBlock = resp.youtubeVideos.take(6).joinToString("\n") { v ->
                "${v.rank}. ${v.title} (${v.channel}) - ${v.description} [${v.url}]"
            }
            blocks.add("YouTube Search Results:\n$ytBlock")
        }
        if (resp.headings.isNotEmpty() || resp.paragraphs.isNotEmpty()) {
            val pageBlock = buildString {
                if (resp.pageTitle.isNotBlank()) appendLine("Page: ${resp.pageTitle} (${resp.currentUrl})")
                if (resp.headings.isNotEmpty()) appendLine("Headings: ${resp.headings.joinToString(" | ")}")
                if (resp.paragraphs.isNotEmpty()) appendLine("Content: ${resp.paragraphs.joinToString(" ")}")
            }
            blocks.add(pageBlock)
        }
        return blocks
    }

    private fun buildDeterministicSummary(
        resp: RemoteBrowserTaskResponse,
        actionType: ActionType,
        language: AppLanguage
    ): String {
        if (actionType == ActionType.BROWSER_YOUTUBE_AUTOMATION && resp.youtubeVideos.isNotEmpty()) {
            val topTitles = resp.youtubeVideos.take(4).joinToString("\n") { v ->
                "• ${v.title}${if (v.channel.isNotBlank()) " (${v.channel})" else ""}"
            }
            return when (language) {
                AppLanguage.HINDI -> "YouTube से ${resp.youtubeVideos.size} वीडियो मिले Sir:\n$topTitles"
                AppLanguage.HINGLISH -> "YouTube se ${resp.youtubeVideos.size} videos mile Sir:\n$topTitles"
                AppLanguage.ENGLISH -> "Found ${resp.youtubeVideos.size} YouTube videos, Sir:\n$topTitles"
            }
        }
        if (resp.results.isNotEmpty()) {
            val lines = resp.results.take(4).joinToString("\n") { r ->
                "• ${r.title} (${r.source})"
            }
            return when (language) {
                AppLanguage.HINDI -> "${resp.results.size} स्रोतों से जानकारी मिली:\n$lines"
                AppLanguage.HINGLISH -> "${resp.results.size} sources se information mili:\n$lines"
                AppLanguage.ENGLISH -> "Collected info from ${resp.results.size} web sources:\n$lines"
            }
        }
        val heading = resp.headings.firstOrNull().orEmpty()
        val para = resp.paragraphs.firstOrNull().orEmpty().take(240)
        val combined = listOfNotNull(
            resp.pageTitle.takeIf { it.isNotBlank() },
            heading.takeIf { it.isNotBlank() && it != resp.pageTitle },
            para.takeIf { it.isNotBlank() }
        ).joinToString("\n")
        return combined.ifBlank {
            when (language) {
                AppLanguage.HINDI -> "वेबपेज (${resp.currentUrl}) सफलतापूर्वक खुल गया है।"
                AppLanguage.HINGLISH -> "Webpage (${resp.currentUrl}) open ho gaya hai."
                AppLanguage.ENGLISH -> "Opened ${resp.currentUrl} in Cloud Browser."
            }
        }
    }

    private suspend fun syncTaskToFirestore(task: SophiaTask) {
        if (_snapshot.value.authUser == null) return
        val statusStr = when (task.status) {
            TaskStatus.CREATED -> "QUEUED"
            TaskStatus.VERIFYING -> "RUNNING"
            else -> task.status.name
        }
        val record = AutomationHistoryRecord(
            taskId = "task_${task.id}_${task.createdAt}",
            command = task.userGoal,
            category = task.category,
            status = statusStr,
            progressPercent = task.progressPercent,
            stepsCompleted = task.steps.count { it.status == StepStatus.COMPLETED },
            totalSteps = task.steps.size,
            startTimeMs = task.createdAt,
            completionTimeMs = task.completionTimeMs,
            targetUrl = task.targetUrl.takeIf { it.isNotBlank() },
            finalResultSummary = task.finalResultSummary.takeIf { it.isNotBlank() },
            errorSummary = task.errorSummary.takeIf { it.isNotBlank() },
            sourceUrls = task.sourceUrls,
            stepTitles = task.steps.map { it.title }
        )
        firestoreHistory.upsertAutomationTask(record)
    }

    private suspend fun deliverSophiaReply(
        text: String,
        taskId: Long,
        settings: SophiaSettings,
        replyLanguage: AppLanguage
    ) {
        if (text.isBlank()) return
        _snapshot.update { it.copy(latestReplyPreview = text) }
        appendMessage(
            ChatMessage(
                isUser = false,
                text = text,
                languageCode = replyLanguage.code,
                linkedTaskId = taskId
            ),
            saveLocally = settings.saveHistoryLocally
        )
        if (settings.ttsEnabled) {
            speakMessage(text, replyLanguage)
        }
    }

    private suspend fun appendMessage(message: ChatMessage, saveLocally: Boolean) {
        if (saveLocally) {
            repository.saveMessage(message)
        } else {
            _ephemeralMessages.update { it + message.copy(id = System.nanoTime()) }
            _snapshot.update { it.copy(messages = _ephemeralMessages.value) }
        }
    }

    private fun updateStepState(
        task: SophiaTask,
        stepIndex: Int,
        status: StepStatus,
        detail: String
    ): SophiaTask {
        val updated = task.steps.mapIndexed { idx, step ->
            if (idx == stepIndex) step.copy(status = status, detail = detail) else step
        }
        return task.copy(steps = updated, currentStepIndex = stepIndex)
    }

    private fun scheduleMoodReset(expectedMood: AvatarAnimationState, delayMs: Long) {
        moodResetJob?.cancel()
        moodResetJob = scope.launch {
            delay(delayMs)
            _snapshot.update { state ->
                if (state.avatarState == expectedMood && state.voiceStatus.state == VoiceState.IDLE) {
                    state.copy(avatarState = AvatarAnimationState.IDLE)
                } else {
                    state
                }
            }
        }
    }

    fun clearChatHistory() {
        _ephemeralMessages.value = emptyList()
        _snapshot.update { it.copy(messages = emptyList(), latestReplyPreview = "") }
        scope.launch { repository.clearMessages() }
    }

    fun clearTaskHistory() {
        emergencyStopAll()
        scope.launch {
            repository.clearTasks()
            if (_snapshot.value.authUser != null) {
                firestoreHistory.clearAllAutomationHistory()
            }
        }
    }

    private fun isCloudBrowserAction(actionType: ActionType): Boolean = actionType in setOf(
        ActionType.BROWSER_OPEN_WEBSITE,
        ActionType.BROWSER_CONTROL,
        ActionType.BROWSER_RESEARCH,
        ActionType.BROWSER_READ_PAGE,
        ActionType.BROWSER_SUMMARIZE_PAGE,
        ActionType.BROWSER_COMPARE_PAGES,
        ActionType.BROWSER_YOUTUBE_AUTOMATION,
        ActionType.BROWSER_FORM_FILL_PREVIEW,
        ActionType.BROWSER_SWITCH_TAB,
        ActionType.BROWSER_BOOKMARK_PAGE,
        ActionType.BROWSER_TOGGLE_PRIVATE,
        ActionType.BROWSER_TOGGLE_DESKTOP,
        ActionType.BROWSER_CLICK_ELEMENT,
        ActionType.BROWSER_FILL_FORM_WEBVIEW
    )

    private fun categoryForAction(actionType: ActionType): String = when (actionType) {
        ActionType.BROWSER_RESEARCH,
        ActionType.BROWSER_COMPARE_PAGES,
        ActionType.BROWSER_SEARCH_WORKFLOW -> "BROWSER_RESEARCH"
        ActionType.BROWSER_YOUTUBE_AUTOMATION,
        ActionType.SEARCH_YOUTUBE -> "YOUTUBE_AUTOMATION"
        ActionType.BROWSER_OPEN_WEBSITE,
        ActionType.BROWSER_CONTROL,
        ActionType.BROWSER_READ_PAGE,
        ActionType.BROWSER_SUMMARIZE_PAGE,
        ActionType.BROWSER_SWITCH_TAB,
        ActionType.BROWSER_BOOKMARK_PAGE,
        ActionType.BROWSER_TOGGLE_PRIVATE,
        ActionType.BROWSER_TOGGLE_DESKTOP,
        ActionType.BROWSER_CLICK_ELEMENT -> "WEBSITE_CONTROL"
        ActionType.BROWSER_FORM_FILL_PREVIEW,
        ActionType.BROWSER_FILL_FORM_WEBVIEW -> "FORM_INTERACTION"
        ActionType.GMAIL_SEARCH_OTP,
        ActionType.GMAIL_CONNECT -> "GMAIL_READONLY"
        ActionType.AI_CONVERSATION,
        ActionType.AI_TASK_PLAN -> "AI_CONVERSATION"
        ActionType.UNSUPPORTED_PHASE_FEATURE -> "UNSUPPORTED"
        else -> "ANDROID_ACTION"
    }

    companion object {
        @Volatile
        private var INSTANCE: SophiaAgentEngine? = null

        fun getInstance(context: Context): SophiaAgentEngine {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: SophiaAgentEngine(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
