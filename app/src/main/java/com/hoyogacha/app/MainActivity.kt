package com.hoyogacha.app

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.Settings
import android.webkit.CookieManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import com.hoyogacha.app.data.remote.AppUpdateDownloadState
import com.hoyogacha.app.domain.UigfExportVersion
import com.hoyogacha.app.model.GameType
import com.hoyogacha.app.ui.components.AppIcons
import com.hoyogacha.app.ui.components.GeetestVerifyWebViewDialog
import com.hoyogacha.app.ui.components.LocalAnimatorDurationScale
import com.hoyogacha.app.ui.components.LocalAppHaptics
import com.hoyogacha.app.ui.components.StartupReveal
import com.hoyogacha.app.ui.components.readSystemAnimatorDurationScale
import com.hoyogacha.app.ui.components.rememberRootAppHaptics
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.hoyogacha.app.ui.MainViewModel
import com.hoyogacha.app.ui.UiEvent
import com.hoyogacha.app.ui.rememberUseFloatingNavigationBar
import com.hoyogacha.app.ui.screens.AboutScreen
import com.hoyogacha.app.ui.screens.OverviewScreen
import com.hoyogacha.app.ui.screens.ProfileScreen
import com.hoyogacha.app.ui.screens.SyncScreen
import com.hoyogacha.app.ui.theme.HoYoGachaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarDisplayMode
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurBlendMode
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PagerNavigationSpringSpec
import top.yukonga.miuix.kmp.utils.springAnimateToPage
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class AppTab(
    val label: String,
    val pageTitle: String,
    val icon: ImageVector
) {
    OVERVIEW("概览", "抽卡概览", AppIcons.Analytics),
    SYNC("同步", "抽卡同步", AppIcons.CloudSync),
    PROFILE("我的", "我的", AppIcons.Person),
    ABOUT("关于", "关于", AppIcons.Info)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyEdgeToEdgeSystemBars()

        val app = application as HoYoGachaApplication
        setContent {
            CompositionLocalProvider(
                LocalNavigationEventDispatcherOwner provides this@MainActivity
            ) {
                val viewModel: MainViewModel = viewModel(
                    factory = MainViewModel.Factory(
                        repository = app.repository,
                        iconRepository = app.iconRepository,
                        userPreferencesStore = app.userPreferencesStore,
                        passportSessionStore = app.passportSessionStore,
                        passportRemoteClientProvider = { app.passportRemoteClient },
                        zzzOfficialGachaRemoteClientProvider = { app.zzzOfficialGachaRemoteClient },
                        dailyNoteRemoteClientProvider = { app.dailyNoteRemoteClient },
                        dailyNoteCacheStoreProvider = { app.dailyNoteCacheStore },
                        checkInCacheStoreProvider = { app.checkInCacheStore },
                        checkInRemoteClientProvider = { app.checkInRemoteClient },
                        redeemCodeCacheStoreProvider = { app.redeemCodeCacheStore },
                        redeemCodeRemoteClientProvider = { app.redeemCodeRemoteClient },
                        appUpdateCheckerProvider = { app.appUpdateChecker },
                        appUpdateDownloaderProvider = { app.appUpdateDownloader }
                    )
                )
                HoYoGachaRoot(viewModel = viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        applyEdgeToEdgeSystemBars()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyEdgeToEdgeSystemBars(newConfig)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyEdgeToEdgeSystemBars()
        }
    }

    private fun applyEdgeToEdgeSystemBars(config: Configuration = resources.configuration) {
        val isDarkTheme =
            (config.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val barStyle = if (isDarkTheme) {
            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        } else {
            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        }
        enableEdgeToEdge(
            statusBarStyle = barStyle,
            navigationBarStyle = barStyle
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        val applyIconAppearance = {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.isAppearanceLightStatusBars = !isDarkTheme
            controller.isAppearanceLightNavigationBars = !isDarkTheme
        }
        applyIconAppearance()
        window.decorView.post { applyIconAppearance() }
    }
}

@Composable
private fun HoYoGachaRoot(viewModel: MainViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptics = rememberRootAppHaptics()
    var animatorDurationScale by remember { mutableFloatStateOf(readSystemAnimatorDurationScale(context)) }

    DisposableEffect(lifecycleOwner, viewModel, context) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    animatorDurationScale = readSystemAnimatorDurationScale(context)
                    viewModel.triggerAutoDailyCheckInIfEligible(initialDelayMillis = 600L)
                    viewModel.triggerAutoUpdateCheckIfEligible(initialDelayMillis = 2500L)
                }

                Lifecycle.Event.ON_STOP -> {
                    viewModel.persistDailyNotesSnapshot()
                }

                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val pagerState = rememberPagerState(initialPage = 0, pageCount = { AppTab.entries.size })
    val currentTab = AppTab.entries[pagerState.currentPage]
    var pendingExportAll by rememberSaveable { mutableStateOf(false) }
    var pendingExportGameCode by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingExportUid by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingExportVersionName by rememberSaveable { mutableStateOf(UigfExportVersion.V4_2.name) }
    var dockNavJob by remember { mutableStateOf<Job?>(null) }
    var lastHapticPage by remember { mutableIntStateOf(0) }
    var programmaticTargetPage by remember { mutableIntStateOf(-1) }

    fun animateDockTo(targetIndex: Int) {
        lastHapticPage = targetIndex
        programmaticTargetPage = targetIndex
        dockNavJob?.cancel()
        dockNavJob = coroutineScope.launch {
            pagerState.springAnimateToPage(targetIndex)
        }
    }

    // Subtle tick when the user finishes swiping to another tab by finger (skip programmatic dock jumps)
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .drop(1)
            .collect { page ->
                if (programmaticTargetPage != -1) {
                    if (dockNavJob?.isActive != true) {
                        val interruptedBySwipe = page != programmaticTargetPage
                        programmaticTargetPage = -1
                        lastHapticPage = page
                        if (interruptedBySwipe) {
                            haptics.tick()
                        }
                    }
                } else if (page != lastHapticPage) {
                    lastHapticPage = page
                    haptics.tick()
                }
            }
    }

    // Cold-start optimization: render ONLY the first screen on Frame 1, then warm adjacent tab after idle
    var warmOffscreenTabs by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(1500L)
        warmOffscreenTabs = true
    }

    LaunchedEffect(pagerState.targetPage) {
        when (AppTab.entries[pagerState.targetPage]) {
            AppTab.SYNC -> viewModel.ensurePassportSessionsLoaded()
            AppTab.PROFILE -> {
                viewModel.ensurePassportSessionsLoaded()
                viewModel.loadDailyNotesIfNeeded()
                viewModel.loadTodayCheckInStatusIfNeeded()
                viewModel.loadRedeemCodesIfNeeded()
            }
            else -> Unit
        }
    }

    var overviewScrollToTopTrigger by remember { mutableIntStateOf(0) }
    var overviewBackToAnalyticsTrigger by remember { mutableIntStateOf(0) }
    var overviewSubTabIndex by remember { mutableIntStateOf(0) }
    val syncListState = rememberLazyListState()
    val profileListState = rememberLazyListState()
    val aboutListState = rememberLazyListState()

    val overviewScrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
    val syncScrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
    val profileScrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
    val aboutScrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    val activeScrollBehavior = when (currentTab) {
        AppTab.OVERVIEW -> overviewScrollBehavior
        AppTab.SYNC -> syncScrollBehavior
        AppTab.PROFILE -> profileScrollBehavior
        AppTab.ABOUT -> aboutScrollBehavior
    }

    val shouldInterceptBack = uiState.isSyncing ||
        (currentTab == AppTab.OVERVIEW && overviewSubTabIndex != 0) ||
        currentTab != AppTab.OVERVIEW
    BackHandler(enabled = shouldInterceptBack) {
        when {
            uiState.isSyncing -> {
                if (currentTab != AppTab.SYNC) {
                    animateDockTo(AppTab.SYNC.ordinal)
                }
                viewModel.notifyMessage("正在同步抽卡记录，请等待完成或点击「取消同步」")
            }

            currentTab == AppTab.OVERVIEW && overviewSubTabIndex != 0 -> {
                overviewBackToAnalyticsTrigger += 1
            }

            currentTab != AppTab.OVERVIEW -> {
                animateDockTo(AppTab.OVERVIEW.ordinal)
            }
        }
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
                val readResult = withContext(Dispatchers.IO) {
                    try {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            readBoundedUtf8Text(stream, MAX_IMPORT_JSON_BYTES)
                        } ?: BoundedReadResult.Failed
                    } catch (_: Exception) {
                        BoundedReadResult.Failed
                    }
                }
                when (readResult) {
                    is BoundedReadResult.Success -> {
                        if (readResult.text.isBlank()) {
                            viewModel.notifyMessage("读取文件失败或文件内容为空")
                        } else {
                            viewModel.importUigfJson(readResult.text)
                        }
                    }

                    BoundedReadResult.TooLarge -> {
                        viewModel.notifyMessage("所选文件超过 25 MB，请确认选择的是 UIGF / SRGF JSON 备份文件")
                    }

                    BoundedReadResult.Failed -> {
                        viewModel.notifyMessage("读取文件失败或文件内容为空")
                    }
                }
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            val exportAll = pendingExportAll
            val exportGame = pendingExportGameCode?.let { GameType.fromCode(it) }
            val exportUid = pendingExportUid
            val exportVersion = UigfExportVersion.entries.firstOrNull {
                it.name == pendingExportVersionName
            } ?: uiState.uigfExportVersion
            coroutineScope.launch {
                val exportResult = viewModel.buildExportJson(
                    exportAll = exportAll,
                    targetGame = exportGame,
                    targetUid = exportUid,
                    version = exportVersion
                )
                exportResult.onSuccess { jsonContent ->
                    val writeOk = withContext(Dispatchers.IO) {
                        try {
                            context.contentResolver.openOutputStream(uri)?.use { stream ->
                                stream.write(jsonContent.toByteArray(StandardCharsets.UTF_8))
                            } ?: return@withContext false
                            true
                        } catch (_: Exception) {
                            false
                        }
                    }
                    if (writeOk) {
                        viewModel.notifyMessage("UIGF ${exportVersion.versionString} JSON 导出成功")
                    } else {
                        withContext(Dispatchers.IO) {
                            runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
                        }
                        viewModel.notifyMessage("写入文件失败，请重试")
                    }
                }.onFailure { err ->
                    withContext(Dispatchers.IO) {
                        runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
                    }
                    viewModel.notifyMessage("导出失败：${err.message ?: "未知错误"}")
                }
            }
        }
    }

    var pendingInstallApkPath by rememberSaveable { mutableStateOf<String?>(null) }
    var lastAutoLaunchedApkKey by rememberSaveable { mutableStateOf<String?>(null) }

    fun startApkInstallerIntent(apkFile: File) {
        runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
        }.onFailure {
            viewModel.notifyMessage("无法拉起系统安装器，请检查系统设置")
        }
    }

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        val pendingPath = pendingInstallApkPath
        pendingInstallApkPath = null
        if (!pendingPath.isNullOrBlank()) {
            if (context.packageManager.canRequestPackageInstalls()) {
                val apkFile = File(pendingPath)
                if (apkFile.isFile) {
                    startApkInstallerIntent(apkFile)
                } else {
                    viewModel.resetAppUpdateDownloadState()
                    viewModel.notifyMessage("安装包文件已失效，请重新下载")
                }
            } else {
                viewModel.notifyMessage("未授予「安装未知应用」权限，请开启后点击「立即安装」")
            }
        }
    }

    fun launchApkInstall(apkFilePath: String) {
        val apkFile = File(apkFilePath)
        if (!apkFile.isFile) {
            viewModel.resetAppUpdateDownloadState()
            viewModel.notifyMessage("安装包文件不存在，请重新下载")
            return
        }
        if (context.packageManager.canRequestPackageInstalls()) {
            startApkInstallerIntent(apkFile)
        } else {
            pendingInstallApkPath = apkFilePath
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            )
            runCatching {
                unknownSourcesLauncher.launch(settingsIntent)
            }.onFailure {
                pendingInstallApkPath = null
                viewModel.notifyMessage("无法打开系统授权页，请手动授予「安装未知应用」权限")
            }
        }
    }

    LaunchedEffect(uiState.appUpdateDownloadState) {
        val ready = uiState.appUpdateDownloadState as? AppUpdateDownloadState.ReadyToInstall
        if (ready != null) {
            val key = "${ready.tagName}|${ready.apkFilePath}"
            if (lastAutoLaunchedApkKey != key) {
                lastAutoLaunchedApkKey = key
                haptics.confirm()
                launchApkInstall(ready.apkFilePath)
            }
        } else if (uiState.appUpdateDownloadState is AppUpdateDownloadState.Idle) {
            lastAutoLaunchedApkKey = null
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

    val dockFlingBehavior = PagerDefaults.flingBehavior(
        state = pagerState,
        snapAnimationSpec = PagerNavigationSpringSpec
    )
    val useFloatingNavigationBar = rememberUseFloatingNavigationBar()
    val dockedBarBlurSupported = remember { isRuntimeShaderSupported() }

    fun handleDockSelect(idx: Int) {
        haptics.tick()
        val now = SystemClock.elapsedRealtime()
        if (idx != pagerState.targetPage) {
            lastDockTapIndex = idx
            lastDockTapTimeMs = now
            animateDockTo(idx)
        } else {
            if (lastDockTapIndex == idx && (now - lastDockTapTimeMs) <= 450L) {
                lastDockTapTimeMs = 0L
                when (AppTab.entries[idx]) {
                    AppTab.OVERVIEW -> {
                        overviewScrollToTopTrigger += 1
                        overviewScrollBehavior.state.heightOffset = 0f
                        overviewScrollBehavior.state.contentOffset = 0f
                    }

                    AppTab.SYNC -> {
                        coroutineScope.launch {
                            if (syncListState.firstVisibleItemIndex > 12) {
                                syncListState.scrollToItem(12)
                            }
                            syncListState.animateScrollToItem(0)
                            syncScrollBehavior.state.heightOffset = 0f
                            syncScrollBehavior.state.contentOffset = 0f
                        }
                    }

                    AppTab.PROFILE -> {
                        coroutineScope.launch {
                            if (profileListState.firstVisibleItemIndex > 12) {
                                profileListState.scrollToItem(12)
                            }
                            profileListState.animateScrollToItem(0)
                            profileScrollBehavior.state.heightOffset = 0f
                            profileScrollBehavior.state.contentOffset = 0f
                        }
                    }

                    AppTab.ABOUT -> {
                        coroutineScope.launch {
                            if (aboutListState.firstVisibleItemIndex > 12) {
                                aboutListState.scrollToItem(12)
                            }
                            aboutListState.animateScrollToItem(0)
                            aboutScrollBehavior.state.heightOffset = 0f
                            aboutScrollBehavior.state.contentOffset = 0f
                        }
                    }
                }
            } else {
                lastDockTapIndex = idx
                lastDockTapTimeMs = now
            }
        }
    }

    CompositionLocalProvider(
        LocalAppHaptics provides haptics,
        LocalAnimatorDurationScale provides animatorDurationScale
    ) {
        HoYoGachaTheme {
        val backdrop = rememberLayerBackdrop(
            backgroundColor = MiuixTheme.colorScheme.surface
        )

        StartupReveal {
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
                    if (useFloatingNavigationBar) {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            GlassNavigationBar(
                                items = navItems,
                                selectedIndex = pagerState.targetPage,
                                onSelect = ::handleDockSelect,
                                backdrop = backdrop,
                                modifier = Modifier.widthIn(max = 336.dp)
                            )
                        }
                    } else {
                        val surfaceColor = MiuixTheme.colorScheme.surface
                        NavigationBar(
                            color = if (dockedBarBlurSupported) Color.Transparent else surfaceColor,
                            showDivider = true,
                            defaultWindowInsetsPadding = true,
                            mode = NavigationBarDisplayMode.IconAndText,
                            modifier = if (dockedBarBlurSupported) {
                                Modifier.textureBlur(
                                    backdrop = backdrop,
                                    shape = RectangleShape,
                                    colors = BlurDefaults.blurColors(
                                        blendColors = listOf(
                                            BlendColorEntry(
                                                color = surfaceColor.copy(alpha = 0.8f),
                                                mode = BlurBlendMode.SrcOver
                                            )
                                        )
                                    )
                                )
                            } else {
                                Modifier
                            }
                        ) {
                            AppTab.entries.forEachIndexed { idx, tab ->
                                NavigationBarItem(
                                    selected = pagerState.targetPage == idx,
                                    onClick = { handleDockSelect(idx) },
                                    icon = tab.icon,
                                    label = tab.label
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                // Horizontal swipe across Overview / Sync / Profile / About is exclusively bound to the bottom Dock
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = if (warmOffscreenTabs) 1 else 0,
                    userScrollEnabled = true,
                    flingBehavior = dockFlingBehavior,
                    modifier = Modifier
                        .fillMaxSize()
                        .layerBackdrop(backdrop)
                ) { page ->
                    when (AppTab.entries[page]) {
                        AppTab.OVERVIEW -> OverviewScreen(
                            uiState = uiState,
                            backdrop = backdrop,
                            contentPadding = innerPadding,
                            scrollBehavior = overviewScrollBehavior,
                            scrollToTopTrigger = overviewScrollToTopTrigger,
                            backToAnalyticsTrigger = overviewBackToAnalyticsTrigger,
                            onSubTabIndexChange = { overviewSubTabIndex = it },
                            onRecordsTabVisited = viewModel::markRecordsTabVisited,
                            onSelectGame = viewModel::selectGame,
                            onSelectAccount = viewModel::selectAccount,
                            onSearchQueryChange = viewModel::updateSearchQuery,
                            onBannerFilterChange = viewModel::updateBannerFilter,
                            onInspectBannerRecords = viewModel::openBannerRecords,
                            onRankFilterChange = viewModel::updateRankFilter,
                            onItemTypeFilterChange = viewModel::updateItemTypeFilter,
                            onToggleSortOrder = viewModel::toggleSortOrder,
                            onResetFilters = viewModel::resetFilters,
                            onNavigateToSync = { animateDockTo(AppTab.SYNC.ordinal) },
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
                            onRefreshPassportRoles = viewModel::refreshPassportRoles,
                            onRemovePassportSession = { sessionKey ->
                                viewModel.removePassportSession(sessionKey)
                                try {
                                    val cookieManager = CookieManager.getInstance()
                                    cookieManager.removeAllCookies(null)
                                    cookieManager.flush()
                                } catch (_: Exception) {
                                }
                            },
                            onRemoveBoundRole = viewModel::removeBoundRole,
                            onSyncBoundRole = viewModel::syncBoundRole,
                            onSyncAllBoundRoles = viewModel::syncAllBoundRoles,
                            onStartCloudCapturedSync = viewModel::startSyncFromCapturedCloudUrl,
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
                            onNavigateToSync = { animateDockTo(AppTab.SYNC.ordinal) },
                            onRefreshRedeemCodes = { viewModel.refreshRedeemCodes(userInitiated = true) },
                            onNotifyMessage = viewModel::notifyMessage,
                            onRunAllCheckIns = viewModel::runAllCheckIns,
                            onRunGameBenefitSign = viewModel::runSingleGameBenefitSign,
                            onRefreshAllDailyNotes = viewModel::refreshAllDailyNotes,
                            onRefreshSingleDailyNote = viewModel::refreshSingleDailyNote,
                            onSwitchAccount = { game, uid ->
                                viewModel.selectAccount(game, uid)
                                animateDockTo(AppTab.OVERVIEW.ordinal)
                            },
                            onRenameAccount = viewModel::renameAccount,
                            onDeleteAccount = viewModel::deleteAccount
                        )

                        AppTab.ABOUT -> AboutScreen(
                            uiState = uiState,
                            backdrop = backdrop,
                            contentPadding = innerPadding,
                            listState = aboutListState,
                            scrollBehavior = aboutScrollBehavior,
                            onUigfExportVersionChange = viewModel::setUigfExportVersion,
                            onRequestImportJson = {
                                importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            },
                            onRequestExportCurrentJson = {
                                pendingExportAll = false
                                pendingExportGameCode = uiState.selectedGame.code
                                pendingExportUid = uiState.selectedAccount?.uid
                                pendingExportVersionName = uiState.uigfExportVersion.name
                                val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                                val uid = uiState.selectedAccount?.uid ?: "account"
                                val ver = uiState.uigfExportVersion.versionString
                                exportLauncher.launch("uigf_${ver}_${uiState.selectedGame.code}_${uid}_$stamp.json")
                            },
                            onRequestExportAllJson = {
                                pendingExportAll = true
                                pendingExportGameCode = null
                                pendingExportUid = null
                                pendingExportVersionName = uiState.uigfExportVersion.name
                                val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                                val ver = uiState.uigfExportVersion.versionString
                                exportLauncher.launch("uigf_${ver}_all_games_$stamp.json")
                            },
                            onRefreshIconCatalog = viewModel::refreshIconCatalog,
                            onLoadDemoData = viewModel::loadDemoData,
                            onCheckForUpdate = { viewModel.checkForFormalUpdate(forceRefresh = false) },
                            onForceCheckForUpdate = { viewModel.checkForFormalUpdate(forceRefresh = true) },
                            onOpenUpdateDialog = viewModel::openUpdateDialog,
                            onDismissUpdateDialog = viewModel::dismissUpdateDialog,
                            onDismissUpdateForVersion = viewModel::dismissUpdateForVersion,
                            onStartUpdateDownload = viewModel::startAppUpdateDownload,
                            onCancelUpdateDownload = viewModel::cancelAppUpdateDownload,
                            onInstallUpdateApk = ::launchApkInstall,
                            onNotifyMessage = viewModel::notifyMessage
                        )
                    }
                }

                GeetestVerifyWebViewDialog(
                    challenge = uiState.pendingGeetestChallenge,
                    onProofReady = viewModel::submitGeetestProof,
                    onDismiss = viewModel::cancelGeetestChallenge
                )
            }
        }
        }
    }
}

internal const val MAX_IMPORT_JSON_BYTES = 25 * 1024 * 1024

internal sealed interface BoundedReadResult {
    data class Success(val text: String) : BoundedReadResult
    data object TooLarge : BoundedReadResult
    data object Failed : BoundedReadResult
}

internal fun readBoundedUtf8Text(
    stream: InputStream,
    maxBytes: Int = MAX_IMPORT_JSON_BYTES
): BoundedReadResult {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    var total = 0
    while (true) {
        val read = stream.read(buffer)
        if (read == -1) break
        total += read
        if (total > maxBytes) {
            return BoundedReadResult.TooLarge
        }
        out.write(buffer, 0, read)
    }
    return BoundedReadResult.Success(out.toString(StandardCharsets.UTF_8.name()))
}
