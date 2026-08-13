/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package org.servo.servoshell

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.system.ErrnoException
import android.system.Os
import android.util.Log
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.selectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.getSystemService
import androidx.preference.PreferenceManager
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import org.servo.servoview.Servo
import org.servo.servoview.ServoView

class MainActivity : ComponentActivity(), Servo.Client {
    private lateinit var servoView: ServoView

    private val urlTextFieldState = TextFieldState()
    private var canGoBackState = mutableStateOf(false)
    private var canGoForwardState = mutableStateOf(false)
    private var isRefreshingState = mutableStateOf(false)
    private var showReportState = mutableStateOf(false)
    private var blockedPageState = mutableStateOf(0L)
    private var blockedTotalState = mutableStateOf(0L)
    private var blockingActiveState = mutableStateOf(false)
    private var overflowMenuExpanded = mutableStateOf(false)
    // KOTISATAMA-PATCH: hakuwidget / EXTRA_FOCUS_SEARCH — 搜索小组件聚焦地址栏。
    private var focusSearchState = mutableStateOf(false)
    // KOTISATAMA-PATCH: välilehtivalitsin — 标签页选择器。
    private var tabsDialogOpen = mutableStateOf(false)
    private var tabEntriesState = mutableStateOf<List<TabEntry>>(emptyList())
    private var tabCountState = mutableStateOf(1)
    private var mediaSession: MediaSession? = null
    private lateinit var historyManager: HistoryManager
    private lateinit var tabSessionManager: TabSessionManager
    private var pendingSessionRestore: TabSessionManager.TabSession? = null
    private var sessionRestoreInProgress = false
    private var awaitingFirstLoadCallback = false
    private var deferredLaunch: DeferredLaunch = DeferredLaunch.None
    private var currentUrl = ""
    private var currentTitle = ""

    private sealed class DeferredLaunch {
        data object None : DeferredLaunch()

        data class ExternalUrl(val url: String) : DeferredLaunch()

        data object Widget : DeferredLaunch()
    }

    // KOTISATAMA-PATCH: kokeelliset web-alustan prefs oletuksena päällä (sama kuin desktop Kotisatama) — 实验性web平台prefs默认开启（与桌面Kotisatama相同）。
    private class Settings(preferences: SharedPreferences) {
        var experimental = preferences.getBoolean("experimental", true)
    }

    private lateinit var settings: Settings

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // KOTISATAMA-PATCH: valmistele whitelist, hakuindeksi ja Meilisearch-polku ennen ServoView:ta — 在ServoView之前准备白名单、搜索索引和Meilisearch路径。
        KotisatamaAssets.prepare(this)

        tabSessionManager = TabSessionManager(this)
        val savedSession = tabSessionManager.loadSession()
        val launchIntent = intent
        deferredLaunch = resolveDeferredLaunch(launchIntent)

        servoView = ServoView(this)

        historyManager = HistoryManager(this)

        updateSettingsIfNecessary(true)

        setContent {
            val isWindowWidthAtLeastMedium = currentWindowAdaptiveInfo().windowSizeClass.isWidthAtLeastBreakpoint(600)

            Scaffold(
                topBar = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (isWindowWidthAtLeastMedium) {
                            IconButton(onClick = ::onHistoryBackMenuItemClicked, enabled = canGoBackState.value) {
                                Icon(painterResource(R.drawable.arrow_back), stringResource(R.string.history_back))
                            }
                            IconButton(onClick = ::onHistoryForwardMenuItemClicked, enabled = canGoForwardState.value) {
                                Icon(painterResource(R.drawable.arrow_forward), stringResource(R.string.history_forward))
                            }
                            IconButton(onClick = { if (isRefreshingState.value) onCancelMenuItemClicked() else onRefreshMenuItemClicked() }) {
                                if (isRefreshingState.value) {
                                    Icon(painterResource(R.drawable.cancel), stringResource(R.string.cancel))
                                } else {
                                    Icon(painterResource(R.drawable.refresh), stringResource(R.string.refresh))
                                }
                            }
                        }
                        Omnibox(
                            urlTextFieldState,
                            requestFocus = focusSearchState.value,
                            onFocusHandled = { focusSearchState.value = false },
                            onSearch = { search ->
                                loadUrl(search)
                                servoView.requestFocus()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp),
                        )
                        if (isRefreshingState.value) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .padding(end = 10.dp)
                                    .size(20.dp),
                            )
                        }
                        // KOTISATAMA-PATCH: "Avaa sovelluksessa" yläpalkissa; Lokikirja overflow-valikossa — "在应用中打开"在顶栏；日志本在溢出菜单
                        TextButton(onClick = ::onOpenInAppMenuItemClicked) {
                            Text(stringResource(R.string.open_in_app))
                        }
                        Box {
                            IconButton(onClick = { overflowMenuExpanded.value = true }) {
                                Icon(painterResource(R.drawable.more_vert), stringResource(R.string.more_options))
                            }
                            DropdownMenu(
                                expanded = overflowMenuExpanded.value,
                                onDismissRequest = { overflowMenuExpanded.value = false },
                            ) {
                                if (showReportState.value) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.report)) },
                                        onClick = {
                                            overflowMenuExpanded.value = false
                                            onReportMenuItemClicked()
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.options)) },
                                    onClick = {
                                        overflowMenuExpanded.value = false
                                        onSettingsMenuItemClicked()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.history_title)) },
                                    onClick = {
                                        overflowMenuExpanded.value = false
                                        onHistoryMenuItemClicked()
                                    },
                                )
                            }
                        }
                        // KOTISATAMA-PATCH: Asetukset/Historia vain overflowissa; välilehdet yläpalkissa leveällä — 设置/历史仅在溢出菜单；宽屏标签页在顶栏。
                        if (isWindowWidthAtLeastMedium) {
                            IconButton(onClick = ::onTabsMenuItemClicked) {
                                Text(tabCountState.value.toString())
                            }
                        }
                    }
                },
                bottomBar = {
                    if (!isWindowWidthAtLeastMedium) {
                        NavigationBar {
                            NavigationBarItem(
                                selected = false,
                                enabled = canGoBackState.value,
                                onClick = ::onHistoryBackMenuItemClicked,
                                icon = { Icon(painterResource(R.drawable.arrow_back), null) },
                                label = { Text(stringResource(R.string.history_back)) },
                            )
                            NavigationBarItem(
                                selected = false,
                                enabled = canGoForwardState.value,
                                onClick = { onHistoryForwardMenuItemClicked() },
                                icon = { Icon(painterResource(R.drawable.arrow_forward), null) },
                                label = { Text(stringResource(R.string.history_forward)) },
                            )
                            if (isRefreshingState.value) {
                                NavigationBarItem(
                                    selected = false,
                                    onClick = ::onCancelMenuItemClicked,
                                    icon = { Icon(painterResource(R.drawable.cancel), null) },
                                    label = { Text(stringResource(R.string.cancel)) },
                                )
                            } else {
                                NavigationBarItem(
                                    selected = false,
                                    onClick = ::onRefreshMenuItemClicked,
                                    icon = { Icon(painterResource(R.drawable.refresh), null) },
                                    label = { Text(stringResource(R.string.refresh)) },
                                )
                            }
                            // KOTISATAMA-PATCH: alapalkin estolaskuri (Lokikirja siirtyi overflow-valikkoon) — 底栏拦截计数器（日志本移至溢出菜单）
                            NavigationBarItem(
                                selected = false,
                                onClick = ::onBlockedStatsClicked,
                                icon = {
                                    Text(
                                        if (blockingActiveState.value) {
                                            blockedPageState.value.toString()
                                        } else {
                                            "!"
                                        },
                                    )
                                },
                                label = { Text(stringResource(R.string.blocked_trackers)) },
                            )
                            // KOTISATAMA-PATCH: Asetukset/Historia → Välilehdet — 设置/历史→标签页
                            NavigationBarItem(
                                selected = tabsDialogOpen.value,
                                onClick = ::onTabsMenuItemClicked,
                                icon = {
                                    Text(tabCountState.value.toString())
                                },
                                label = { Text(stringResource(R.string.tabs_title)) },
                            )
                        }
                    }
                },
            ) { innerPadding ->
                AndroidView(
                    factory = { _ -> servoView },
                    modifier = Modifier.padding(innerPadding),
                )
                // KOTISATAMA-PATCH: järjestelmän takaisin-painike/ele tekee täsmälleen saman kuin oma Takaisin-painike; kun historia loppuu, BackHandler on pois käytöstä ja Android suorittaa oletustoiminnon — 系统返回键/手势执行与自带返回按钮完全相同的操作；历史耗尽时BackHandler被禁用，Android执行默认行为
                BackHandler(enabled = canGoBackState.value) {
                    onHistoryBackMenuItemClicked()
                }
                if (tabsDialogOpen.value) {
                    TabsDialog(
                        tabs = tabEntriesState.value,
                        onDismiss = { tabsDialogOpen.value = false },
                        onNewTab = ::onNewTabClicked,
                        onActivate = ::onActivateTabClicked,
                        onClose = ::onCloseTabClicked,
                    )
                }
            }
        }

        servoView.setClient(this)
        servoView.requestFocus()

        val sdcard = getExternalFilesDir("")
        val host = sdcard!!.toPath().resolve("android_hosts").toString()
        try {
            Os.setenv("HOST_FILE", host, false)
        } catch (e: ErrnoException) {
            e.printStackTrace()
        }

        val args = launchIntent.getStringExtra("servoargs")
        val log = launchIntent.getStringExtra("servolog")
        servoView.setServoArgs(args, log, settings.experimental)

        // KOTISATAMA-PATCH: palauta tallennettu istunto tai käynnistä intent/widget — 恢复保存的会话或按Intent/小组件启动。
        // Istunto rajataan MAX_TABS:iin (Testit 2026-08-06: vaihe 3 discard ei buildissa → hard-raja live-webviewille).
        if (savedSession != null) {
            val capped = savedSession.cappedTo(MAX_TABS)
            if (capped.tabs.size < savedSession.tabs.size) {
                Log.i(TAG, "Session trimmed ${savedSession.tabs.size} → ${capped.tabs.size} (max live tabs)")
            }
            servoView.loadUri(capped.tabs.first().url)
            pendingSessionRestore = capped
            awaitingFirstLoadCallback = true
        } else {
            when (val launch = deferredLaunch) {
                is DeferredLaunch.ExternalUrl -> servoView.loadUri(launch.url)
                is DeferredLaunch.Widget -> openBlankSearchPage()
                DeferredLaunch.None -> Unit
            }
            deferredLaunch = DeferredLaunch.None
        }
    }

    override fun onStop() {
        saveTabSession()
        super.onStop()
    }

    override fun onDestroy() {
        saveTabSession()
        super.onDestroy()
        mediaSession?.hideMediaSessionControls()
    }

    /**
     * We’re unsetting all the loading UI just in case loading got stuck, and we’re
     * navigating to a cached page, which doesn’t trigger [onLoadEnded]. The "stop
     * loading" button is implemented by [onCancelMenuItemClicked], but the underlying
     * Servo view can’t actually [ServoView.stop] yet.
     */
    private fun onHistoryItemClicked() {
        onLoadEnded()
    }

    private fun onHistoryBackMenuItemClicked() {
        onHistoryItemClicked()
        servoView.goBack()
    }

    private fun onHistoryForwardMenuItemClicked() {
        onHistoryItemClicked()
        servoView.goForward()
    }

    private fun onRefreshMenuItemClicked() {
        servoView.reload()
    }

    private fun onCancelMenuItemClicked() {
        servoView.stop()
    }

    private fun onSettingsMenuItemClicked() {
        startActivityForResult(Intent(this, SettingsActivity::class.java), SETTINGS_REQUEST_CODE)
    }

    private fun onHistoryMenuItemClicked() {
        startActivityForResult(Intent(this, HistoryActivity::class.java), HISTORY_REQUEST_CODE)
    }

    private fun onTabsMenuItemClicked() {
        refreshTabEntries()
        tabsDialogOpen.value = true
    }

    private fun onNewTabClicked() {
        // KOTISATAMA-PATCH: max 5 välilehteä — Rust LRU sulkee vanhimman; näytä ilmoitus — 最多5个标签页，Rust LRU关闭最旧并提示。
        // Perustelu: android/Testit/2026-08-06-tab-session-persistence.md (vaihe 3 discard ei buildissa).
        maybeToastTabEviction()
        servoView.newWebView()
        servoView.postDelayed({
            refreshTabEntries()
            openBlankSearchPage()
            focusSearchState.value = true
            tabsDialogOpen.value = false
        }, 150)
    }

    private fun onActivateTabClicked(index: Int) {
        servoView.activateWebView(index)
        tabsDialogOpen.value = false
        servoView.postDelayed({ refreshTabEntries() }, 150)
    }

    private fun onCloseTabClicked(index: Int) {
        servoView.closeWebView(index)
        servoView.postDelayed({
            refreshTabEntries()
            if (tabEntriesState.value.isEmpty()) {
                tabsDialogOpen.value = false
            }
        }, 150)
    }

    private fun refreshTabEntries() {
        val json = servoView.listWebViews()
        val tabs = parseTabEntries(json)
        tabEntriesState.value = tabs
        tabCountState.value = tabs.size.coerceAtLeast(1)
    }

    private fun onReportMenuItemClicked() {
        KotisatamaUi.showReportDialog(this, servoView, currentUrl)
    }

    // KOTISATAMA-PATCH: estolaskurin yksityiskohdat — 拦截计数器详情
    private fun onBlockedStatsClicked() {
        refreshBlockedStats()
        val status = if (blockingActiveState.value) {
            getString(R.string.blocked_stats_active)
        } else {
            getString(R.string.blocked_stats_inactive)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.blocked_stats_title)
            .setMessage(
                getString(R.string.blocked_stats_page, blockedPageState.value.toInt()) +
                    "\n" +
                    getString(R.string.blocked_stats_total, blockedTotalState.value.toInt()) +
                    "\n" +
                    status,
            )
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun refreshBlockedStats() {
        try {
            val json = JSONObject(servoView.kotisatamaBlockedStats())
            blockedPageState.value = json.optLong("page", 0)
            blockedTotalState.value = json.optLong("total", 0)
            blockingActiveState.value = json.optBoolean("active", false)
        } catch (e: Exception) {
            Log.w(TAG, "refreshBlockedStats failed", e)
        }
    }

    private fun onOpenInAppMenuItemClicked() {
        KotisatamaUi.openInApp(this, currentUrl)
    }

    private fun loadUrl(search: String) {
        KotisatamaUi.handleUrlOrSearch(this, servoView, search)
    }

    override fun onImeShow() {
        // KOTISATAMA-PATCH: sivun kenttä fokusissa → Enter ei jää omniboxiin — 页面输入框聚焦时Enter不要留在地址栏。
        servoView.requestFocus()
        getSystemService<InputMethodManager>()?.showSoftInput(servoView, InputMethodManager.SHOW_IMPLICIT)
    }

    override fun onImeHide() {
        getSystemService<InputMethodManager>()?.hideSoftInputFromWindow(servoView.windowToken, InputMethodManager.SHOW_IMPLICIT)
    }

    override fun onShowSelectElement(json: String) {
        PlatformDialogs.showSelectElement(this, servoView, json)
    }

    override fun onAlert(message: String) {
        AlertDialog.Builder(this)
            .setMessage(message)
            .show()
    }

    override fun onLoadStarted() {
        // This doesn’t seem to actually happen when navigating
        // back to a page that is already cached.
        Log.i(TAG, "onLoadStarted: ")
        isRefreshingState.value = true
    }

    // INFO: This currently gets called multiple times on each load.
    override fun onLoadEnded() {
        Log.i(TAG, "onLoadEnded: ")
        if (awaitingFirstLoadCallback) {
            awaitingFirstLoadCallback = false
            val session = pendingSessionRestore
            pendingSessionRestore = null
            if (session != null) {
                completeSessionRestore(session)
            } else {
                runDeferredLaunch()
            }
        }
        if (currentUrl.isNotEmpty()) {
            // HistoryManager has a basic method of preventing clobbering
            // by the fact that onLoadEnded gets called multiple times
            // per page.
            historyManager.addEntry(currentUrl, currentTitle)
        }
        isRefreshingState.value = false
        refreshBlockedStats()
    }

    override fun onTitleChanged(title: String) {
        currentTitle = title
        refreshTabEntries()
    }

    override fun onUrlChanged(url: String) {
        urlTextFieldState.edit { replace(0, length, omniboxDisplayUrl(url)) }
        currentUrl = url
        showReportState.value = servoView.kotisatamaShouldShowReport(currentUrl)
        refreshBlockedStats()
        refreshTabEntries()
    }

    override fun onHistoryChanged(canGoBack: Boolean, canGoForward: Boolean) {
        Log.i(TAG, "onHistoryChanged: $canGoBack<->$canGoForward")
        canGoBackState.value = canGoBack
        canGoForwardState.value = canGoForward
    }

    override fun onOpenExternalResource(url: String, mimeType: String, filename: String) {
        isRefreshingState.value = false
        KotisatamaUi.enqueueDownload(this, url, mimeType, filename)
    }

    override fun onRedrawing(redrawing: Boolean) {
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        deferredLaunch = resolveDeferredLaunch(intent)
        when (val launch = deferredLaunch) {
            is DeferredLaunch.ExternalUrl -> {
                servoView.newWebView()
                servoView.postDelayed({
                    loadUrl(launch.url)
                    refreshTabEntries()
                    deferredLaunch = DeferredLaunch.None
                }, 150)
            }
            is DeferredLaunch.Widget -> {
                focusSearchState.value = intent.getBooleanExtra(EXTRA_FOCUS_SEARCH, false)
                openNewTabFromWidget()
                deferredLaunch = DeferredLaunch.None
            }
            DeferredLaunch.None -> Unit
        }
    }

    private fun resolveDeferredLaunch(intent: Intent?): DeferredLaunch {
        if (Intent.ACTION_VIEW == intent?.action && intent.data != null) {
            return DeferredLaunch.ExternalUrl(intent.data.toString())
        }
        if (isWidgetLaunch(intent)) {
            focusSearchState.value = intent?.getBooleanExtra(EXTRA_FOCUS_SEARCH, false) == true
            return DeferredLaunch.Widget
        }
        return DeferredLaunch.None
    }

    private fun completeSessionRestore(session: TabSessionManager.TabSession) {
        sessionRestoreInProgress = true
        restoreAdditionalTabs(session, fromIndex = 1) {
            servoView.activateWebView(session.activeIndex)
            servoView.postDelayed({
                refreshTabEntries()
                sessionRestoreInProgress = false
                runDeferredLaunch()
            }, 150)
        }
    }

    private fun restoreAdditionalTabs(
        session: TabSessionManager.TabSession,
        fromIndex: Int,
        onComplete: () -> Unit,
    ) {
        if (fromIndex >= session.tabs.size) {
            onComplete()
            return
        }
        servoView.newWebView()
        val url = session.tabs[fromIndex].url
        servoView.postDelayed({
            servoView.loadUri(url)
            servoView.postDelayed({
                restoreAdditionalTabs(session, fromIndex + 1, onComplete)
            }, 200)
        }, 150)
    }

    private fun runDeferredLaunch() {
        when (val launch = deferredLaunch) {
            DeferredLaunch.None -> Unit
            is DeferredLaunch.ExternalUrl -> {
                maybeToastTabEviction()
                servoView.newWebView()
                servoView.postDelayed({
                    loadUrl(launch.url)
                    refreshTabEntries()
                }, 150)
            }
            DeferredLaunch.Widget -> openNewTabFromWidget()
        }
        deferredLaunch = DeferredLaunch.None
    }

    /** Näytä LRU-ilmoitus jos ollaan jo live-katossa (ennen newWebView). */
    private fun maybeToastTabEviction() {
        if (tabCountState.value >= MAX_TABS) {
            Toast.makeText(this, R.string.tabs_evicted, Toast.LENGTH_SHORT).show()
        }
    }

    private fun saveTabSession() {
        if (!::servoView.isInitialized || sessionRestoreInProgress) {
            return
        }
        val tabs = parseTabEntries(servoView.listWebViews())
        if (tabs.isEmpty()) {
            return
        }
        val activeIndex = tabs.indexOfFirst { it.active }.takeIf { it >= 0 } ?: 0
        tabSessionManager.saveSession(
            tabs.map { TabSessionManager.SavedTab(url = it.url, title = it.title) },
            activeIndex,
        )
    }

    private fun isWidgetLaunch(intent: Intent?): Boolean {
        return intent?.getBooleanExtra(EXTRA_FOCUS_SEARCH, false) == true ||
            intent?.getBooleanExtra(EXTRA_OPEN_BLANK, false) == true
    }

    private fun openNewTabFromWidget() {
        urlTextFieldState.edit { replace(0, length, "") }
        focusSearchState.value = true
        maybeToastTabEviction()
        servoView.newWebView()
        servoView.postDelayed({
            refreshTabEntries()
            urlTextFieldState.edit { replace(0, length, "") }
            focusSearchState.value = true
        }, 150)
    }

    private fun omniboxDisplayUrl(url: String): String {
        return if (url.equals("about:blank", ignoreCase = true)) "" else url
    }

    private fun openBlankSearchPage() {
        servoView.loadUri("about:blank")
        urlTextFieldState.edit { replace(0, length, "") }
    }

    public override fun onPause() {
        servoView.onPause()
        super.onPause()
    }

    public override fun onResume() {
        servoView.onResume()
        super.onResume()
        updateSettingsIfNecessary(false)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == HISTORY_REQUEST_CODE && resultCode == RESULT_OK && data != null) {
            val url = data.getStringExtra("url")
            if (!url.isNullOrEmpty()) {
                urlTextFieldState.edit { replace(0, length, url) }
                loadUrl(urlTextFieldState.text.toString())
            }
        }
        if (requestCode == SETTINGS_REQUEST_CODE && resultCode == RESULT_OK && data != null) {
            val url = data.getStringExtra(SettingsActivity.EXTRA_LOAD_URL)
            if (!url.isNullOrEmpty()) {
                servoView.loadUri(url)
            }
        }
    }

    override fun onMediaSessionMetadata(title: String, artist: String, album: String) {
        Log.d("onMediaSessionMetadata", "$title $artist $album")
        val mediaSession = mediaSession ?: MediaSession(servoView, applicationContext).also { mediaSession = it }
        mediaSession.updateMetadata(title, artist, album)
    }

    override fun onMediaSessionPlaybackStateChange(state: Int) {
        Log.d("onMediaSessionPlaybackStateChange", state.toString())
        val mediaSession = mediaSession ?: MediaSession(servoView, applicationContext).also { mediaSession = it }

        mediaSession.setPlaybackState(state)

        if (state == MediaSession.PLAYBACK_STATE_NONE) {
            mediaSession.hideMediaSessionControls()
            return
        }
        if (state == MediaSession.PLAYBACK_STATE_PLAYING ||
            state == MediaSession.PLAYBACK_STATE_PAUSED
        ) {
            mediaSession.showMediaSessionControls()
        }
    }

    override fun onMediaSessionSetPositionState(duration: Float, position: Float, playbackRate: Float) {
        Log.d("onMediaSessionSetPositionState", "$duration $position $playbackRate")
    }

    private fun onExperimentalPrefChanged(value: Boolean) {
        servoView.setExperimentalMode(value)
    }

    private fun updateSettingsIfNecessary(force: Boolean) {
        val preferences = PreferenceManager.getDefaultSharedPreferences(applicationContext)
        val updated = Settings(preferences)

        if (force || updated.experimental != settings.experimental) {
            onExperimentalPrefChanged(updated.experimental)
        }

        settings = updated
    }

    companion object {
        private const val TAG = "MainActivity"

        // Identify which activity a result came from, if we ever have more
        // than one
        private const val HISTORY_REQUEST_CODE = 1
        private const val SETTINGS_REQUEST_CODE = 2

        // KOTISATAMA-PATCH: sama katto kuin Rust MAX_WEBVIEWS — 与Rust MAX_WEBVIEWS相同上限。
        private const val MAX_TABS = 5

        /** Intent extra: focus the omnibox (used by SearchWidgetProvider). */
        const val EXTRA_FOCUS_SEARCH = "org.servo.servoshell.extra.FOCUS_SEARCH"

        /** Intent extra: open about:blank instead of the default homepage (widget). */
        const val EXTRA_OPEN_BLANK = "org.servo.servoshell.extra.OPEN_BLANK"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Omnibox(
    textFieldState: TextFieldState,
    onSearch: (String) -> Unit,
    modifier: Modifier = Modifier,
    requestFocus: Boolean = false,
    onFocusHandled: () -> Unit = {},
) {
    val searchBarState = rememberSearchBarState()
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(requestFocus) {
        if (requestFocus) {
            focusRequester.requestFocus()
            keyboardController?.show()
            textFieldState.edit { selectAll() }
            onFocusHandled()
        }
    }

    SearchBar(
        state = searchBarState,
        inputField = {
            val coroutineScope = rememberCoroutineScope()

            SearchBarDefaults.InputField(
                textFieldState = textFieldState,
                searchBarState = searchBarState,
                onSearch = onSearch,
                modifier = Modifier
                    .focusRequester(focusRequester)
                    .onFocusChanged { focusState ->
                        if (focusState.isFocused) {
                            coroutineScope.launch {
                                textFieldState.edit { selectAll() }
                            }
                        }
                    },
                placeholder = { Text(stringResource(R.string.url_or_search)) },
            )
        },
        modifier = modifier,
    )
}

private data class TabEntry(
    val index: Int,
    val title: String,
    val url: String,
    val active: Boolean,
    val discarded: Boolean = false,
)

private fun parseTabEntries(json: String): List<TabEntry> {
    return try {
        val array = JSONArray(json)
        buildList {
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                add(
                    TabEntry(
                        index = obj.optInt("index", i),
                        title = obj.optString("title"),
                        url = obj.optString("url"),
                        active = obj.optBoolean("active"),
                        discarded = obj.optBoolean("discarded"),
                    ),
                )
            }
        }
    } catch (_: Exception) {
        emptyList()
    }
}

@Composable
private fun TabsDialog(
    tabs: List<TabEntry>,
    onDismiss: () -> Unit,
    onNewTab: () -> Unit,
    onActivate: (Int) -> Unit,
    onClose: (Int) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tabs_title)) },
        text = {
            Column {
                TextButton(onClick = onNewTab) {
                    Text(stringResource(R.string.tabs_new))
                }
                LazyColumn {
                    items(tabs, key = { it.index }) { tab ->
                        val emptyTitle = stringResource(R.string.tabs_empty_title)
                        val discardedLabel = stringResource(R.string.tabs_discarded)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onActivate(tab.index) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = buildString {
                                        append(tab.title.ifBlank { emptyTitle })
                                        if (tab.discarded) {
                                            append(" · ")
                                            append(discardedLabel)
                                        }
                                        if (tab.active) {
                                            append(" *")
                                        }
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = if (tab.discarded) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                )
                                Text(
                                    text = tab.url.ifBlank { "about:blank" },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            TextButton(onClick = { onClose(tab.index) }) {
                                Text(stringResource(R.string.tabs_close))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}
