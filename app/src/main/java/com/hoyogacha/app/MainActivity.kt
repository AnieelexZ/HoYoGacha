package com.hoyogacha.app

import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Person
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.hoyogacha.app.ui.MainViewModel
import com.hoyogacha.app.ui.UiEvent
import com.hoyogacha.app.ui.screens.OverviewScreen
import com.hoyogacha.app.ui.screens.ProfileScreen
import com.hoyogacha.app.ui.screens.SyncScreen
import com.hoyogacha.app.ui.theme.HoYoGachaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class AppTab(
    val label: String,
    val pageTitle: String,
    val icon: ImageVector
) {
    OVERVIEW("概览", "抽卡概览", Icons.Rounded.Analytics),
    SYNC("同步", "抽卡同步", Icons.Rounded.CloudSync),
    PROFILE("我的", "我的", Icons.Rounded.Person)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as HoYoGachaApplication
        setContent {
            CompositionLocalProvider(
                LocalNavigationEventDispatcherOwner provides this@MainActivity
            ) {
                val viewModel: MainViewModel = viewModel(
                    factory = MainViewModel.Factory(
                        repository = app.repository,
                        iconRepository = app.iconRepository,
                        passportSessionStore = app.passportSessionStore,
                        passportRemoteClient = app.passportRemoteClient
                    )
                )
                HoYoGachaRoot(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun HoYoGachaRoot(viewModel: MainViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current

    val pagerState = rememberPagerState(initialPage = 0, pageCount = { AppTab.entries.size })
    val currentTab = AppTab.entries[pagerState.currentPage]
    var pendingExportAll by remember { mutableStateOf(false) }

    // Cold-start optimization: render ONLY the first screen on Frame 1, then silently pre-warm offscreen Dock tabs
    var warmOffscreenTabs by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(320L)
        warmOffscreenTabs = true
    }

    val overviewListState = rememberLazyListState()
    val syncListState = rememberLazyListState()
    val profileListState = rememberLazyListState()

    val overviewScrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
    val syncScrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
    val profileScrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    val activeScrollBehavior = when (currentTab) {
        AppTab.OVERVIEW -> overviewScrollBehavior
        AppTab.SYNC -> syncScrollBehavior
        AppTab.PROFILE -> profileScrollBehavior
    }

    // Double-tap active Dock tab to scroll back to top
    var lastDockTapIndex by remember { mutableIntStateOf(-1) }
    var lastDockTapTimeMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is UiEvent.ShowMessage -> {
                    snackbarHostState.showSnackbar(message = event.text)
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                val rawJson = withContext(Dispatchers.IO) {
                    try {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            stream.readBytes().toString(StandardCharsets.UTF_8)
                        }
                    } catch (_: Exception) {
                        null
                    }
                }
                if (rawJson.isNullOrBlank()) {
                    viewModel.notifyMessage("读取文件失败或文件内容为空")
                } else {
                    viewModel.importUigfJson(rawJson)
                }
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                val exportResult = viewModel.buildExportJson(exportAll = pendingExportAll)
                exportResult.onSuccess { jsonContent ->
                    val writeOk = withContext(Dispatchers.IO) {
                        try {
                            context.contentResolver.openOutputStream(uri)?.use { stream ->
                                stream.write(jsonContent.toByteArray(StandardCharsets.UTF_8))
                            }
                            true
                        } catch (_: Exception) {
                            false
                        }
                    }
                    if (writeOk) {
                        viewModel.notifyMessage("UIGF ${uiState.uigfExportVersion.versionString} JSON 导出成功")
                    } else {
                        viewModel.notifyMessage("写入文件失败，请重试")
                    }
                }.onFailure { err ->
                    viewModel.notifyMessage("导出失败：${err.message ?: "未知错误"}")
                }
            }
        }
    }

    val navItems = remember {
        AppTab.entries.map { tab ->
            GlassNavigationItem(
                icon = tab.icon,
                label = tab.label
            )
        }
    }

    HoYoGachaTheme {
        val backdrop = rememberLayerBackdrop(
            backgroundColor = MiuixTheme.colorScheme.surface
        )

        Scaffold(
            topBar = {
                GlassTopAppBar(
                    title = currentTab.pageTitle,
                    expandable = true,
                    backdrop = backdrop,
                    scrollBehavior = activeScrollBehavior,
                    progressiveBlur = true
                )
            },
            snackbarHost = {
                SnackbarHost(state = snackbarHostState)
            },
            bottomBar = {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    GlassNavigationBar(
                        items = navItems,
                        selectedIndex = pagerState.currentPage,
                        onSelect = { idx ->
                            val now = SystemClock.elapsedRealtime()
                            if (idx != pagerState.currentPage) {
                                lastDockTapIndex = idx
                                lastDockTapTimeMs = now
                                coroutineScope.launch {
                                    pagerState.animateScrollToPage(idx)
                                }
                            } else {
                                if (lastDockTapIndex == idx && (now - lastDockTapTimeMs) <= 450L) {
                                    lastDockTapTimeMs = 0L
                                    val targetListState = when (AppTab.entries[idx]) {
                                        AppTab.OVERVIEW -> overviewListState
                                        AppTab.SYNC -> syncListState
                                        AppTab.PROFILE -> profileListState
                                    }
                                    val targetScrollBehavior = when (AppTab.entries[idx]) {
                                        AppTab.OVERVIEW -> overviewScrollBehavior
                                        AppTab.SYNC -> syncScrollBehavior
                                        AppTab.PROFILE -> profileScrollBehavior
                                    }
                                    coroutineScope.launch {
                                        if (targetListState.firstVisibleItemIndex > 12) {
                                            targetListState.scrollToItem(12)
                                        }
                                        targetListState.animateScrollToItem(0)
                                        targetScrollBehavior.state.heightOffset = 0f
                                        targetScrollBehavior.state.contentOffset = 0f
                                    }
                                } else {
                                    lastDockTapIndex = idx
                                    lastDockTapTimeMs = now
                                }
                            }
                        },
                        backdrop = backdrop,
                        modifier = Modifier.widthIn(max = 264.dp)
                    )
                }
            }
        ) { innerPadding ->
            // Horizontal swipe across Overview / Sync / Profile is exclusively bound to the bottom Dock
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = if (warmOffscreenTabs) 2 else 0,
                userScrollEnabled = true,
                modifier = Modifier
                    .fillMaxSize()
                    .layerBackdrop(backdrop)
            ) { page ->
                when (AppTab.entries[page]) {
                    AppTab.OVERVIEW -> OverviewScreen(
                        uiState = uiState,
                        backdrop = backdrop,
                        contentPadding = innerPadding,
                        listState = overviewListState,
                        scrollBehavior = overviewScrollBehavior,
                        resolveIconUrl = { game, itemId, itemName, itemType ->
                            viewModel.resolveIconUrl(
                                game = game,
                                itemId = itemId,
                                itemName = itemName,
                                itemType = itemType,
                                catalog = uiState.iconCatalog
                            )
                        },
                        onSelectGame = viewModel::selectGame,
                        onSelectAccount = viewModel::selectAccount,
                        onSearchQueryChange = viewModel::updateSearchQuery,
                        onBannerFilterChange = viewModel::updateBannerFilter,
                        onRankFilterChange = viewModel::updateRankFilter,
                        onItemTypeFilterChange = viewModel::updateItemTypeFilter,
                        onToggleSortOrder = viewModel::toggleSortOrder,
                        onResetFilters = viewModel::resetFilters,
                        onNavigateToSync = {
                            coroutineScope.launch { pagerState.animateScrollToPage(AppTab.SYNC.ordinal) }
                        },
                        onLoadDemoData = viewModel::loadDemoData
                    )

                    AppTab.SYNC -> SyncScreen(
                        uiState = uiState,
                        backdrop = backdrop,
                        contentPadding = innerPadding,
                        listState = syncListState,
                        scrollBehavior = syncScrollBehavior,
                        onStartCnQrLogin = viewModel::startCnQrLogin,
                        onCancelQrLogin = viewModel::cancelQrLogin,
                        onCompleteHoyolabLogin = viewModel::completeHoyolabWebLogin,
                        onRefreshPassportRoles = viewModel::refreshPassportRoles,
                        onRemovePassportSession = viewModel::removePassportSession,
                        onRemoveBoundRole = viewModel::removeBoundRole,
                        onRestoreHiddenRoles = viewModel::restoreHiddenRoles,
                        onSyncBoundRole = viewModel::syncBoundRole,
                        onSyncAllBoundRoles = viewModel::syncAllBoundRoles,
                        onNotifyMessage = viewModel::notifyMessage,
                        onUrlInputChange = viewModel::updateUrlInput,
                        onFullSyncToggle = viewModel::setFullSyncMode,
                        onStartSync = viewModel::startSyncFromUrl,
                        onCancelSync = viewModel::cancelSync
                    )

                    AppTab.PROFILE -> ProfileScreen(
                        uiState = uiState,
                        backdrop = backdrop,
                        contentPadding = innerPadding,
                        listState = profileListState,
                        scrollBehavior = profileScrollBehavior,
                        onUigfExportVersionChange = viewModel::setUigfExportVersion,
                        onRequestImportJson = {
                            importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                        },
                        onRequestExportCurrentJson = {
                            pendingExportAll = false
                            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                            val uid = uiState.selectedAccount?.uid ?: "account"
                            val ver = uiState.uigfExportVersion.versionString
                            exportLauncher.launch("uigf_${ver}_${uiState.selectedGame.code}_${uid}_$stamp.json")
                        },
                        onRequestExportAllJson = {
                            pendingExportAll = true
                            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                            val ver = uiState.uigfExportVersion.versionString
                            exportLauncher.launch("uigf_${ver}_all_games_$stamp.json")
                        },
                        onSwitchAccount = { game, uid ->
                            viewModel.selectAccount(game, uid)
                            coroutineScope.launch { pagerState.animateScrollToPage(AppTab.OVERVIEW.ordinal) }
                        },
                        onRenameAccount = viewModel::renameAccount,
                        onDeleteAccount = viewModel::deleteAccount,
                        onRefreshIconCatalog = viewModel::refreshIconCatalog,
                        onLoadDemoData = viewModel::loadDemoData
                    )
                }
            }
        }
    }
}
