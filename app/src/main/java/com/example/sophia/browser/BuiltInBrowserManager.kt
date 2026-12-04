package com.example.sophia.browser

import android.app.DownloadManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.sophia.model.BrowserTabState
import com.example.sophia.model.BrowserThemeMode
import com.example.sophia.model.FormFieldPreview
import com.example.sophia.model.FormSubmissionPreview
import com.example.sophia.model.InspectedPageContext
import com.example.sophia.model.SophiaSettings
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.coroutines.resume

data class BrowserFileUploadRequest(
    val tabId: String,
    val pageUrl: String,
    val acceptTypes: List<String>,
    val allowMultiple: Boolean
)

/**
 * Manages the ₹0 local Built-in Android WebView Multi-Tab Browser and AI Browser Operator.
 */
class BuiltInBrowserManager(
    private val appContext: Context,
    private val onRecordHistory: (title: String, url: String) -> Unit,
    private val onRecordDownload: (fileName: String, url: String, mimeType: String, statusLabel: String) -> Unit
) {
    private val webViews = ConcurrentHashMap<String, WebView>()
    private var currentSettings: SophiaSettings = SophiaSettings()
    private var pendingUploadCallback: ValueCallback<Array<Uri>>? = null

    private val initialTabId = "tab_${UUID.randomUUID().toString().take(8)}"
    private val _tabs = MutableStateFlow(
        listOf(
            BrowserTabState(
                id = initialTabId,
                title = "Google",
                url = "https://www.google.com"
            )
        )
    )
    val tabs: StateFlow<List<BrowserTabState>> = _tabs.asStateFlow()

    private val _activeTabIndex = MutableStateFlow(0)
    val activeTabIndex: StateFlow<Int> = _activeTabIndex.asStateFlow()

    private val _inspectedPage = MutableStateFlow<InspectedPageContext?>(null)
    val inspectedPage: StateFlow<InspectedPageContext?> = _inspectedPage.asStateFlow()

    private val _pendingFileUpload = MutableStateFlow<BrowserFileUploadRequest?>(null)
    val pendingFileUpload: StateFlow<BrowserFileUploadRequest?> = _pendingFileUpload.asStateFlow()

    val activeTab: BrowserTabState
        get() {
            val list = _tabs.value
            val idx = _activeTabIndex.value.coerceIn(0, (list.lastIndex).coerceAtLeast(0))
            return list.getOrElse(idx) {
                BrowserTabState(id = initialTabId, title = "Google", url = "https://www.google.com")
            }
        }

    fun applySettings(settings: SophiaSettings) {
        currentSettings = settings
        webViews.forEach { (tabId, webView) ->
            val tab = _tabs.value.firstOrNull { it.id == tabId }
            configureWebSettings(webView, tab?.isDesktopMode ?: settings.browserDesktopDefault, tab?.textZoomPercent ?: settings.browserTextZoom, settings)
        }
    }

    /**
     * Gets or creates the live Android WebView bound to [tabId].
     */
    fun getOrCreateWebView(tabId: String, contextForView: Context): WebView {
        val existing = webViews[tabId]
        if (existing != null) {
            return existing
        }
        val tab = _tabs.value.firstOrNull { it.id == tabId }
            ?: BrowserTabState(id = tabId)
        val wv = WebView(contextForView).apply {
            configureWebSettings(
                webView = this,
                desktopMode = tab.isDesktopMode,
                textZoom = tab.textZoomPercent,
                settings = currentSettings
            )

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val uri = request?.url ?: return false
                    val scheme = uri.scheme?.lowercase() ?: return true
                    // Block file:, content:, javascript:, intent: schemes cleanly
                    return scheme != "http" && scheme != "https"
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    val safeUrl = url ?: return
                    updateTab(tabId) {
                        it.copy(
                            url = safeUrl,
                            isLoading = true,
                            progress = 15,
                            isSecureHttps = safeUrl.startsWith("https://"),
                            canGoBack = view?.canGoBack() ?: it.canGoBack,
                            canGoForward = view?.canGoForward() ?: it.canGoForward,
                            errorMessage = null
                        )
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    val safeUrl = url ?: return
                    val pageTitle = view?.title?.takeIf { it.isNotBlank() } ?: safeUrl
                    val currentTab = _tabs.value.firstOrNull { it.id == tabId }
                    updateTab(tabId) {
                        it.copy(
                            title = pageTitle,
                            url = safeUrl,
                            isLoading = false,
                            progress = 100,
                            isSecureHttps = safeUrl.startsWith("https://"),
                            canGoBack = view?.canGoBack() ?: it.canGoBack,
                            canGoForward = view?.canGoForward() ?: it.canGoForward
                        )
                    }
                    if (currentTab?.isPrivate == false && SophiaWebViewJsBridge.isSafeHttpUrl(safeUrl)) {
                        onRecordHistory(pageTitle, safeUrl)
                    }
                    // Auto-refresh lightweight page inspection for active tab so Sophia AI always has context
                    if (activeTab.id == tabId) {
                        view?.evaluateJavascript(SophiaWebViewJsBridge.INSPECT_PAGE_JS) { raw ->
                            val parsed = SophiaWebViewJsBridge.parseInspectedPageJson(tabId, raw)
                            if (parsed != null) {
                                _inspectedPage.value = parsed
                            }
                        }
                    }
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    if (request?.isForMainFrame == true) {
                        updateTab(tabId) {
                            it.copy(
                                isLoading = false,
                                errorMessage = error?.description?.toString() ?: "Page failed to load"
                            )
                        }
                    }
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    updateTab(tabId) { it.copy(progress = newProgress, isLoading = newProgress < 100) }
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                    if (!title.isNullOrBlank()) {
                        updateTab(tabId) { it.copy(title = title) }
                    }
                }

                override fun onShowFileChooser(
                    webView: WebView?,
                    filePathCallback: ValueCallback<Array<Uri>>?,
                    fileChooserParams: FileChooserParams?
                ): Boolean {
                    pendingUploadCallback?.onReceiveValue(null)
                    pendingUploadCallback = filePathCallback
                    val accept = fileChooserParams?.acceptTypes?.filter { it.isNotBlank() }.orEmpty()
                    val allowMulti = fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE
                    _pendingFileUpload.value = BrowserFileUploadRequest(
                        tabId = tabId,
                        pageUrl = webView?.url.orEmpty(),
                        acceptTypes = accept,
                        allowMultiple = allowMulti
                    )
                    return true
                }
            }

            setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
                if (!SophiaWebViewJsBridge.isSafeHttpUrl(url)) return@setDownloadListener
                val guessedName = URLUtil.guessFileName(url, contentDisposition, mimetype)
                val statusLabel = enqueueAndroidDownload(url, userAgent, contentDisposition, mimetype, guessedName)
                onRecordDownload(guessedName, url, mimetype ?: "", statusLabel)
            }

            if (SophiaWebViewJsBridge.isSafeHttpUrl(tab.url)) {
                loadUrl(tab.url)
            }
        }
        webViews[tabId] = wv
        return wv
    }

    fun resolveFileUpload(uris: List<Uri>?) {
        val cb = pendingUploadCallback
        pendingUploadCallback = null
        _pendingFileUpload.value = null
        if (uris.isNullOrEmpty()) {
            cb?.onReceiveValue(null)
        } else {
            cb?.onReceiveValue(uris.toTypedArray())
        }
    }

    fun openUrlInActiveTab(rawInput: String): String? {
        val safeUrl = SophiaWebViewJsBridge.sanitizeBrowserUrlOrSearch(rawInput) ?: return null
        val targetTab = activeTab
        updateTab(targetTab.id) {
            it.copy(
                url = safeUrl,
                isLoading = true,
                progress = 10,
                isSecureHttps = safeUrl.startsWith("https://"),
                errorMessage = null
            )
        }
        webViews[targetTab.id]?.loadUrl(safeUrl)
        return safeUrl
    }

    fun newTab(
        rawUrl: String = "https://www.google.com",
        privateMode: Boolean = false,
        makeActive: Boolean = true
    ): BrowserTabState {
        val safeUrl = SophiaWebViewJsBridge.sanitizeBrowserUrlOrSearch(rawUrl) ?: "https://www.google.com"
        val newState = BrowserTabState(
            id = "tab_${UUID.randomUUID().toString().take(8)}",
            title = if (privateMode) "Private Tab" else "New Tab",
            url = safeUrl,
            isPrivate = privateMode,
            isDesktopMode = currentSettings.browserDesktopDefault,
            isSecureHttps = safeUrl.startsWith("https://"),
            textZoomPercent = currentSettings.browserTextZoom
        )
        _tabs.update { it + newState }
        if (makeActive) {
            _activeTabIndex.value = _tabs.value.lastIndex
        }
        return newState
    }

    fun closeTab(tabId: String) {
        val current = _tabs.value
        if (current.size <= 1) {
            openUrlInActiveTab("https://www.google.com")
            return
        }
        val idxToRemove = current.indexOfFirst { it.id == tabId }
        if (idxToRemove == -1) return
        webViews.remove(tabId)?.let { wv ->
            wv.stopLoading()
            wv.destroy()
        }
        val nextList = current.filterNot { it.id == tabId }
        _tabs.value = nextList
        val nextIdx = _activeTabIndex.value.coerceIn(0, nextList.lastIndex)
        _activeTabIndex.value = nextIdx
        refreshInspectionForActiveTab()
    }

    fun switchToTab(index: Int) {
        val list = _tabs.value
        if (list.isEmpty()) return
        val safeIdx = index.coerceIn(0, list.lastIndex)
        _activeTabIndex.value = safeIdx
        refreshInspectionForActiveTab()
    }

    fun switchTabByQuery(query: String): Boolean {
        val trimmed = query.trim().lowercase()
        if (trimmed.isBlank()) return false
        val list = _tabs.value
        val number = Regex("\\d+").find(trimmed)?.value?.toIntOrNull()
        if (number != null && number in 1..list.size) {
            switchToTab(number - 1)
            return true
        }
        val matchIdx = list.indexOfFirst {
            it.title.lowercase().contains(trimmed) || it.url.lowercase().contains(trimmed)
        }
        if (matchIdx >= 0) {
            switchToTab(matchIdx)
            return true
        }
        return false
    }

    fun goBack(): Boolean {
        val tab = activeTab
        val wv = webViews[tab.id] ?: return false
        return if (wv.canGoBack()) {
            wv.goBack()
            true
        } else {
            false
        }
    }

    fun goForward(): Boolean {
        val tab = activeTab
        val wv = webViews[tab.id] ?: return false
        return if (wv.canGoForward()) {
            wv.goForward()
            true
        } else {
            false
        }
    }

    fun refresh() {
        val tab = activeTab
        webViews[tab.id]?.reload()
    }

    fun stopLoading() {
        webViews[activeTab.id]?.stopLoading()
    }

    fun togglePrivateOnActiveTab(): BrowserTabState {
        val tab = activeTab
        return newTab(
            rawUrl = tab.url,
            privateMode = !tab.isPrivate,
            makeActive = true
        )
    }

    fun toggleDesktopMode(): Boolean {
        val tab = activeTab
        val nextDesktop = !tab.isDesktopMode
        updateTab(tab.id) { it.copy(isDesktopMode = nextDesktop) }
        webViews[tab.id]?.let { wv ->
            configureWebSettings(wv, nextDesktop, tab.textZoomPercent, currentSettings)
            wv.reload()
        }
        return nextDesktop
    }

    fun setActiveTabTextZoom(zoomPercent: Int) {
        val clamped = zoomPercent.coerceIn(75, 160)
        val tab = activeTab
        updateTab(tab.id) { it.copy(textZoomPercent = clamped) }
        webViews[tab.id]?.let { wv ->
            configureWebSettings(wv, tab.isDesktopMode, clamped, currentSettings)
        }
    }

    suspend fun scrollDown(): Boolean = evaluateSimpleJs(SophiaWebViewJsBridge.SCROLL_DOWN_JS) == "OK"

    suspend fun scrollUp(): Boolean = evaluateSimpleJs(SophiaWebViewJsBridge.SCROLL_UP_JS) == "OK"

    suspend fun inspectActiveTab(): InspectedPageContext? = withContext(Dispatchers.Main) {
        val tab = activeTab
        val wv = webViews[tab.id] ?: return@withContext _inspectedPage.value
        val raw = evaluateJsSuspend(wv, SophiaWebViewJsBridge.INSPECT_PAGE_JS)
        val parsed = SophiaWebViewJsBridge.parseInspectedPageJson(tab.id, raw)
        if (parsed != null) {
            _inspectedPage.value = parsed
        }
        parsed ?: _inspectedPage.value
    }

    suspend fun clickElementInActiveTab(targetQuery: String): String = withContext(Dispatchers.Main) {
        val wv = webViews[activeTab.id] ?: return@withContext "NO_WEBVIEW"
        val raw = evaluateJsSuspend(wv, SophiaWebViewJsBridge.buildClickElementJs(targetQuery))
        SophiaWebViewJsBridge.unwrapEvaluateJsString(raw) ?: "NOT_FOUND"
    }

    suspend fun fillFormPreviewInActiveTab(fields: Map<String, String>): FormSubmissionPreview? =
        withContext(Dispatchers.Main) {
            val tab = activeTab
            val wv = webViews[tab.id] ?: return@withContext null
            val raw = evaluateJsSuspend(wv, SophiaWebViewJsBridge.buildFillFieldsJs(fields))
            val unwrapped = SophiaWebViewJsBridge.unwrapEvaluateJsString(raw) ?: return@withContext null
            runCatching {
                val obj = JSONObject(unwrapped)
                val filledArr = obj.optJSONArray("filled")
                val filledList = mutableListOf<FormFieldPreview>()
                if (filledArr != null) {
                    for (i in 0 until filledArr.length()) {
                        val item = filledArr.optJSONObject(i) ?: continue
                        filledList.add(
                            FormFieldPreview(
                                field = item.optString("field"),
                                valuePreview = item.optString("valuePreview"),
                                filled = item.optBoolean("filled", true)
                            )
                        )
                    }
                }
                val missingArr = obj.optJSONArray("missing")
                val missing = mutableListOf<String>()
                if (missingArr != null) {
                    for (i in 0 until missingArr.length()) {
                        missing.add(missingArr.optString(i))
                    }
                }
                val skippedArr = obj.optJSONArray("skippedSensitive")
                val skipped = mutableListOf<String>()
                if (skippedArr != null) {
                    for (i in 0 until skippedArr.length()) {
                        skipped.add(skippedArr.optString(i))
                    }
                }
                val warnNote = buildString {
                    append("Form fields filled on page WITHOUT submitting. Review in browser and tap Submit yourself, or confirm.")
                    if (skipped.isNotEmpty()) {
                        append(" Skipped sensitive fields (${skipped.joinToString(", ")}) for your safety.")
                    }
                }
                FormSubmissionPreview(
                    backendTaskId = "webview_local_${tab.id}",
                    pageUrl = tab.url,
                    pageTitle = tab.title,
                    filledFields = filledList,
                    missingRequiredFields = missing,
                    submitButtons = listOf("User Manual Submit Recommended"),
                    warning = warnNote
                )
            }.getOrNull()
        }

    fun clearCookiesAndCache() {
        runCatching {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            webViews.values.forEach { it.clearCache(true) }
        }
    }

    private fun refreshInspectionForActiveTab() {
        val tab = activeTab
        val wv = webViews[tab.id] ?: return
        wv.evaluateJavascript(SophiaWebViewJsBridge.INSPECT_PAGE_JS) { raw ->
            val parsed = SophiaWebViewJsBridge.parseInspectedPageJson(tab.id, raw)
            if (parsed != null) _inspectedPage.value = parsed
        }
    }

    private suspend fun evaluateSimpleJs(js: String): String? = withContext(Dispatchers.Main) {
        val wv = webViews[activeTab.id] ?: return@withContext null
        val raw = evaluateJsSuspend(wv, js)
        SophiaWebViewJsBridge.unwrapEvaluateJsString(raw)
    }

    private suspend fun evaluateJsSuspend(webView: WebView, script: String): String? =
        suspendCancellableCoroutine { cont ->
            webView.evaluateJavascript(script) { value ->
                if (cont.isActive) cont.resume(value)
            }
        }

    private fun configureWebSettings(
        webView: WebView,
        desktopMode: Boolean,
        textZoom: Int,
        settings: SophiaSettings
    ) {
        val tab = _tabs.value.firstOrNull { webViews[it.id] === webView }
        val isPrivate = tab?.isPrivate == true
        webView.settings.apply {
            javaScriptEnabled = settings.browserJavascriptEnabled
            domStorageEnabled = !isPrivate
            allowFileAccess = false
            allowContentAccess = false
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = false
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = desktopMode
            loadWithOverviewMode = desktopMode
            this.textZoom = textZoom.coerceIn(75, 160)
            userAgentString = if (desktopMode) {
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
            } else {
                null // System default WebView user-agent
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                isAlgorithmicDarkeningAllowed = settings.browserThemeMode != BrowserThemeMode.LIGHT
            }
        }
        runCatching {
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(!isPrivate && settings.browserCookiesEnabled)
            cm.setAcceptThirdPartyCookies(webView, !isPrivate && settings.browserCookiesEnabled && settings.browserThirdPartyCookies)
        }
    }

    private fun enqueueAndroidDownload(
        url: String,
        userAgent: String,
        contentDisposition: String,
        mimeType: String?,
        fileName: String
    ): String {
        return try {
            val dm = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val req = DownloadManager.Request(Uri.parse(url)).apply {
                setMimeType(mimeType)
                addRequestHeader("User-Agent", userAgent)
                setTitle(fileName)
                setDescription("Downloaded via Sophia Browser")
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            }
            dm.enqueue(req)
            "Downloading"
        } catch (_: Throwable) {
            "Failed"
        }
    }

    private fun updateTab(tabId: String, transform: (BrowserTabState) -> BrowserTabState) {
        _tabs.update { list ->
            list.map { if (it.id == tabId) transform(it) else it }
        }
    }
}
