package com.example.sophia.ui.screens

import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.sophia.browser.BuiltInBrowserManager
import com.example.sophia.model.BrowserTabState
import com.example.sophia.ui.SophiaCopy
import com.example.sophia.ui.SophiaUiState
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.SophiaSkyBlue
import com.example.ui.theme.SophiaViolet
import com.example.ui.theme.SophiaVioletContainer
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.StatusWarningContainer

private enum class BrowserDrawerDialog {
    NONE,
    BOOKMARKS,
    HISTORY,
    DOWNLOADS
}

@Composable
fun BuiltInBrowserScreen(
    uiState: SophiaUiState,
    copy: SophiaCopy,
    browserManager: BuiltInBrowserManager,
    onOpenUrl: (String) -> Unit,
    onNewTab: (Boolean) -> Unit,
    onCloseTab: (String) -> Unit,
    onSwitchTab: (Int) -> Unit,
    onToggleDesktop: () -> Unit,
    onBookmarkPage: () -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onClearHistory: () -> Unit,
    onClearDownloads: () -> Unit,
    onClearCookiesAndCache: () -> Unit,
    onSummarizeCurrentPage: () -> Unit,
    onLaunchFilePicker: () -> Unit,
    onCancelFileUpload: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = uiState.browserTabs
    val activeIdx = uiState.activeTabIndex.coerceIn(0, (tabs.lastIndex).coerceAtLeast(0))
    val activeTab = tabs.getOrElse(activeIdx) { BrowserTabState(id = "default_tab") }
    val isBookmarked = uiState.bookmarks.any { it.url == activeTab.url }

    var addressInput by remember(activeTab.id) { mutableStateOf(activeTab.url) }
    LaunchedEffect(activeTab.url) {
        addressInput = activeTab.url
    }

    var menuExpanded by remember { mutableStateOf(false) }
    var activeDialog by remember { mutableStateOf(BrowserDrawerDialog.NONE) }

    BackHandler(enabled = activeTab.canGoBack) {
        browserManager.goBack()
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Tab Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { idx, tab ->
                val isSelected = idx == activeIdx
                Surface(
                    onClick = { onSwitchTab(idx) },
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) SophiaVioletContainer else ObsidianSurfaceVariant,
                    border = BorderStroke(
                        1.dp,
                        when {
                            tab.isPrivate && isSelected -> SophiaViolet
                            isSelected -> SophiaSkyBlue
                            else -> ObsidianOutline
                        }
                    ),
                    modifier = Modifier.testTag("browser_tab_$idx")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                    ) {
                        if (tab.isPrivate) {
                            Icon(
                                imageVector = Icons.Default.VisibilityOff,
                                contentDescription = copy.privateTabLabel,
                                tint = SophiaViolet,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            text = tab.title.take(18),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        IconButton(
                            onClick = { onCloseTab(tab.id) },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close tab",
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = { onNewTab(false) },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier.testTag("browser_new_tab_button")
            ) {
                Icon(Icons.Default.Add, contentDescription = "New tab", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(2.dp))
                Text("Tab", style = MaterialTheme.typography.labelMedium)
            }

            OutlinedButton(
                onClick = { onNewTab(true) },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier.testTag("browser_new_private_tab_button")
            ) {
                Icon(Icons.Default.VisibilityOff, contentDescription = copy.privateTabLabel, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(3.dp))
                Text("Private", style = MaterialTheme.typography.labelMedium)
            }
        }

        // Address Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedTextField(
                value = addressInput,
                onValueChange = { addressInput = it },
                singleLine = true,
                placeholder = { Text("Search Google or enter https://...", maxLines = 1) },
                leadingIcon = {
                    Icon(
                        imageVector = if (activeTab.isSecureHttps) Icons.Default.Lock else Icons.Default.Warning,
                        contentDescription = if (activeTab.isSecureHttps) "HTTPS Secure" else "Not HTTPS",
                        tint = if (activeTab.isSecureHttps) StatusSuccess else StatusWarning,
                        modifier = Modifier.size(18.dp)
                    )
                },
                trailingIcon = {
                    IconButton(
                        onClick = {
                            if (addressInput.isNotBlank()) onOpenUrl(addressInput)
                        },
                        modifier = Modifier.testTag("browser_go_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Go", tint = SophiaViolet)
                    }
                },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SophiaViolet,
                    unfocusedBorderColor = ObsidianOutline,
                    focusedContainerColor = ObsidianSurfaceVariant,
                    unfocusedContainerColor = ObsidianSurfaceVariant
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(
                    onGo = { if (addressInput.isNotBlank()) onOpenUrl(addressInput) }
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("browser_address_input")
            )

            IconButton(
                onClick = {
                    if (activeTab.isLoading) browserManager.stopLoading() else browserManager.refresh()
                },
                modifier = Modifier.testTag("browser_refresh_button")
            ) {
                Icon(
                    imageVector = if (activeTab.isLoading) Icons.Default.Close else Icons.Default.Refresh,
                    contentDescription = stringResource(R.string.cd_browser_refresh),
                    tint = SophiaSkyBlue
                )
            }

            IconButton(
                onClick = onBookmarkPage,
                modifier = Modifier.testTag("browser_bookmark_button")
            ) {
                Icon(
                    imageVector = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                    contentDescription = copy.bookmarksLabel,
                    tint = if (isBookmarked) SophiaViolet else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (activeTab.isLoading) {
            LinearProgressIndicator(
                progress = { (activeTab.progress.coerceIn(0, 100)) / 100f },
                color = SophiaViolet,
                trackColor = ObsidianSurfaceHigh,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Level 3 Security Notice when page has password/OTP/CAPTCHA/payment barrier
        if (uiState.inspectedPage?.hasLevel3Barrier == true &&
            uiState.inspectedPage.tabId == activeTab.id
        ) {
            Surface(
                color = StatusWarningContainer,
                border = BorderStroke(1.dp, StatusWarning.copy(alpha = 0.6f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Security, contentDescription = null, tint = StatusWarning, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Login, OTP, CAPTCHA, or Payment detected — please complete sensitive steps yourself.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Live WebView Surface
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            key(activeTab.id) {
                AndroidView(
                    factory = { ctx ->
                        browserManager.getOrCreateWebView(activeTab.id, ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        }
                    },
                    update = { wv: WebView ->
                        if (wv.layoutParams == null) {
                            wv.layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("builtin_webview_container")
                )
            }
        }

        // Bottom Browser Controls Toolbar
        Surface(
            color = ObsidianSurface,
            border = BorderStroke(1.dp, ObsidianOutline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { browserManager.goBack() },
                    enabled = activeTab.canGoBack,
                    modifier = Modifier.testTag("browser_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.cd_browser_back)
                    )
                }

                IconButton(
                    onClick = { browserManager.goForward() },
                    enabled = activeTab.canGoForward,
                    modifier = Modifier.testTag("browser_forward_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = stringResource(R.string.cd_browser_forward)
                    )
                }

                IconButton(
                    onClick = onToggleDesktop,
                    modifier = Modifier.testTag("browser_desktop_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Computer,
                        contentDescription = copy.desktopModeLabel,
                        tint = if (activeTab.isDesktopMode) SophiaViolet else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedButton(
                    onClick = onSummarizeCurrentPage,
                    border = BorderStroke(1.dp, SophiaSkyBlue.copy(alpha = 0.6f)),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.testTag("browser_summarize_button")
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = SophiaSkyBlue, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Ask Sophia", style = MaterialTheme.typography.labelMedium, color = SophiaSkyBlue)
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("browser_more_button")
                    ) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Browser menu")
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("${copy.bookmarksLabel} (${uiState.bookmarks.size})") },
                            leadingIcon = { Icon(Icons.Default.Bookmark, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                activeDialog = BrowserDrawerDialog.BOOKMARKS
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("${copy.historyLabel} (${uiState.browserHistory.size})") },
                            leadingIcon = { Icon(Icons.Default.History, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                activeDialog = BrowserDrawerDialog.HISTORY
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("${copy.downloadsLabel} (${uiState.browserDownloads.size})") },
                            leadingIcon = { Icon(Icons.Default.Download, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                activeDialog = BrowserDrawerDialog.DOWNLOADS
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Clear Cookies & Cache") },
                            leadingIcon = { Icon(Icons.Default.DeleteOutline, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onClearCookiesAndCache()
                            }
                        )
                    }
                }
            }
        }
    }

    // Level 2 Confirmation for WebView <input type="file">
    uiState.pendingFileUpload?.let { req ->
        AlertDialog(
            onDismissRequest = onCancelFileUpload,
            containerColor = ObsidianSurfaceVariant,
            title = { Text("File Upload Requested") },
            text = {
                Text(
                    "The webpage (${req.pageUrl.ifBlank { "active tab" }}) wants to select a file. Choose a file only if you trust this website."
                )
            },
            confirmButton = {
                Button(
                    onClick = onLaunchFilePicker,
                    colors = ButtonDefaults.buttonColors(containerColor = SophiaViolet),
                    modifier = Modifier.testTag("confirm_browser_upload_button")
                ) {
                    Text("Choose File")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onCancelFileUpload,
                    modifier = Modifier.testTag("cancel_browser_upload_button")
                ) {
                    Text(copy.cancelButton)
                }
            }
        )
    }

    when (activeDialog) {
        BrowserDrawerDialog.BOOKMARKS -> AlertDialog(
            onDismissRequest = { activeDialog = BrowserDrawerDialog.NONE },
            containerColor = ObsidianSurfaceVariant,
            title = { Text(copy.bookmarksLabel) },
            text = {
                if (uiState.bookmarks.isEmpty()) {
                    Text("No bookmarks saved yet.")
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.height(280.dp)
                    ) {
                        items(uiState.bookmarks, key = { it.id }) { bm ->
                            Card(
                                onClick = {
                                    onOpenUrl(bm.url)
                                    activeDialog = BrowserDrawerDialog.NONE
                                },
                                colors = CardDefaults.cardColors(containerColor = ObsidianSurfaceHigh)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(bm.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(bm.url, style = MaterialTheme.typography.bodySmall, color = SophiaSkyBlue, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    IconButton(onClick = { onDeleteBookmark(bm.id) }) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = "Delete bookmark", tint = StatusError)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { activeDialog = BrowserDrawerDialog.NONE }) {
                    Text(copy.dismissBtn)
                }
            }
        )

        BrowserDrawerDialog.HISTORY -> AlertDialog(
            onDismissRequest = { activeDialog = BrowserDrawerDialog.NONE },
            containerColor = ObsidianSurfaceVariant,
            title = { Text(copy.historyLabel) },
            text = {
                if (uiState.browserHistory.isEmpty()) {
                    Text("Browsing history is empty.")
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.height(280.dp)
                    ) {
                        items(uiState.browserHistory, key = { it.id }) { item ->
                            Card(
                                onClick = {
                                    onOpenUrl(item.url)
                                    activeDialog = BrowserDrawerDialog.NONE
                                },
                                colors = CardDefaults.cardColors(containerColor = ObsidianSurfaceHigh)
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(item.title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(item.url, style = MaterialTheme.typography.bodySmall, color = SophiaSkyBlue, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (uiState.browserHistory.isNotEmpty()) {
                    TextButton(onClick = onClearHistory) {
                        Text("Clear History", color = StatusError)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { activeDialog = BrowserDrawerDialog.NONE }) {
                    Text(copy.dismissBtn)
                }
            }
        )

        BrowserDrawerDialog.DOWNLOADS -> AlertDialog(
            onDismissRequest = { activeDialog = BrowserDrawerDialog.NONE },
            containerColor = ObsidianSurfaceVariant,
            title = { Text(copy.downloadsLabel) },
            text = {
                if (uiState.browserDownloads.isEmpty()) {
                    Text("No downloads recorded yet.")
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.height(280.dp)
                    ) {
                        items(uiState.browserDownloads, key = { it.id }) { dl ->
                            Card(colors = CardDefaults.cardColors(containerColor = ObsidianSurfaceHigh)) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(dl.fileName, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${dl.statusLabel} • ${dl.url}", style = MaterialTheme.typography.bodySmall, color = Color.Gray, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (uiState.browserDownloads.isNotEmpty()) {
                    TextButton(onClick = onClearDownloads) {
                        Text("Clear", color = StatusError)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { activeDialog = BrowserDrawerDialog.NONE }) {
                    Text(copy.dismissBtn)
                }
            }
        )

        BrowserDrawerDialog.NONE -> Unit
    }
}
