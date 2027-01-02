package com.hoyogacha.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import com.hoyogacha.app.ui.components.AppIcons
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hoyogacha.app.data.local.GachaAccountEntity
import com.hoyogacha.app.model.BannerStats
import com.hoyogacha.app.model.GameType
import com.hoyogacha.app.ui.GameUiSlice
import com.hoyogacha.app.ui.MainUiState
import com.hoyogacha.app.ui.RecordDisplayItem
import com.hoyogacha.app.ui.components.AppMotionSpecs
import com.hoyogacha.app.ui.components.HighRankHorizontalStrip
import com.hoyogacha.app.ui.components.HyperPillChip
import com.hoyogacha.app.ui.components.ItemAvatar
import com.hoyogacha.app.ui.components.JellyTabRow
import com.hoyogacha.app.ui.components.MiniBadge
import com.hoyogacha.app.ui.components.PityHistoryBarChart
import com.hoyogacha.app.ui.components.PityProgressBar
import com.hoyogacha.app.ui.components.PressStyle
import com.hoyogacha.app.ui.components.RarityDonutChart
import com.hoyogacha.app.ui.components.SpringValue
import com.hoyogacha.app.ui.components.TabularNumbersTextStyle
import com.hoyogacha.app.ui.components.blockParentHorizontalSwipe
import com.hoyogacha.app.ui.components.consumeHorizontalNestedScroll
import com.hoyogacha.app.ui.components.folmePress
import com.hoyogacha.app.ui.components.rememberAnimatorDurationScale
import com.hoyogacha.app.ui.components.rememberAppHaptics
import com.hoyogacha.app.ui.components.runMotionFrames
import com.hoyogacha.app.ui.components.scrollBoundaryHaptics
import com.hoyogacha.app.ui.components.tabularNumbers
import com.hoyogacha.app.ui.theme.GachaColors
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import java.util.Locale
import kotlin.math.roundToInt

private enum class SlideScope { NONE, GAME, SUB_TAB }

private class SnapshotCaptureController {
    var pendingDeferred: CompletableDeferred<Unit>? = null
}

@Composable
fun OverviewScreen(
    uiState: MainUiState,
    backdrop: Backdrop,
    contentPadding: PaddingValues,
    scrollBehavior: ScrollBehavior? = null,
    scrollToTopTrigger: Int = 0,
    backToAnalyticsTrigger: Int = 0,
    onSubTabIndexChange: (Int) -> Unit = {},
    onRecordsTabVisited: (GameType) -> Unit,
    onSelectGame: (GameType) -> Unit,
    onSelectAccount: (GameType, String) -> Unit,
    onSearchQueryChange: (GameType, String) -> Unit,
    onBannerFilterChange: (GameType, String?) -> Unit,
    onInspectBannerRecords: (GameType, String) -> Unit = { g, code -> onBannerFilterChange(g, code) },
    onRankFilterChange: (GameType, String?) -> Unit,
    onItemTypeFilterChange: (GameType, String?) -> Unit,
    onToggleSortOrder: (GameType) -> Unit,
    onResetFilters: (GameType) -> Unit,
    onNavigateToSync: () -> Unit,
    onLoadDemoData: () -> Unit,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    val haptics = rememberAppHaptics()
    val listState = rememberLazyListState()
    val game = uiState.selectedGame
    val slice = uiState.gameSlices[game] ?: GameUiSlice(game)
    val stats = slice.overviewStats
    val gameLabels = remember { GameType.entries.map { it.shortName } }
    val selectedGameIndex = GameType.entries.indexOf(game).coerceAtLeast(0)
    val subTabs = remember { listOf("统计分析", "抽卡明细") }
    val subTabByGame = remember { mutableStateMapOf<GameType, Int>() }
    val subTabIndex = subTabByGame[game] ?: 0
    var selectedBannerCode by rememberSaveable(game.code, slice.selectedAccount?.uid) {
        mutableStateOf<String?>(null)
    }

    var visualSelectedGameIndex by remember { mutableIntStateOf(selectedGameIndex) }
    var visualSubTabIndex by remember(game.code) { mutableIntStateOf(subTabIndex) }
    LaunchedEffect(selectedGameIndex) { visualSelectedGameIndex = selectedGameIndex }
    val hasOverviewData = slice.selectedAccount != null && stats.totalPulls > 0
    LaunchedEffect(game.code, subTabIndex, hasOverviewData) {
        visualSubTabIndex = subTabIndex
        onSubTabIndexChange(if (hasOverviewData) subTabIndex else 0)
    }

    val activeBanners = remember(stats.bannerStats) {
        stats.bannerStats.filter { it.totalPulls > 0 }
            .ifEmpty { stats.bannerStats.filterNot { it.bannerCode in GameType.GENSHIN_UGC_BANNER_CODES } }
    }
    val effectiveSelectedBannerCode = remember(activeBanners, selectedBannerCode) {
        selectedBannerCode?.takeIf { code -> activeBanners.any { it.bannerCode == code } }
    }
    val visibleBanners = remember(activeBanners, effectiveSelectedBannerCode) {
        if (effectiveSelectedBannerCode == null) {
            activeBanners
        } else {
            activeBanners.filter { it.bannerCode == effectiveSelectedBannerCode }.ifEmpty { activeBanners }
        }
    }

    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger > 0) {
            if (listState.firstVisibleItemIndex > 12) {
                listState.scrollToItem(12)
            }
            listState.animateScrollToItem(0)
        }
    }

    val outgoingLayer = rememberGraphicsLayer()
    val captureController = remember { SnapshotCaptureController() }
    var captureTick by remember { mutableIntStateOf(0) }
    var viewportWidthPx by remember { mutableFloatStateOf(0f) }
    val slideSpring = remember { SpringValue(0f) }
    var slideOffsetPx by remember { mutableFloatStateOf(0f) }
    val slideKick = remember { Channel<Unit>(Channel.CONFLATED) }
    val durationScale = rememberAnimatorDurationScale()
    var activeSlideScope by remember { mutableStateOf(SlideScope.NONE) }
    var activeSlideDir by remember { mutableFloatStateOf(1f) }
    var hasOutgoingSnapshot by remember { mutableStateOf(false) }
    var outgoingClipTopPx by remember { mutableFloatStateOf(0f) }
    var transitionJob by remember { mutableStateOf<Job?>(null) }
    var transitionToken by remember { mutableIntStateOf(0) }

    LaunchedEffect(slideSpring, durationScale) {
        do {
            runMotionFrames(durationScale, { slideSpring.running }) { dt ->
                slideSpring.step(dt)
                slideOffsetPx = slideSpring.value
            }
            if (!slideSpring.running) {
                slideOffsetPx = 0f
                hasOutgoingSnapshot = false
                activeSlideScope = SlideScope.NONE
            }
        } while (slideKick.receiveCatching().isSuccess)
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { scrolling ->
                if (scrolling && hasOutgoingSnapshot) {
                    hasOutgoingSnapshot = false
                }
            }
    }

    fun visibleItemBottomPx(itemKey: Any): Float? {
        val info = listState.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.key == itemKey } ?: return null
        return (item.offset - info.viewportStartOffset + item.size).toFloat().coerceAtLeast(0f)
    }

    fun startSlideTransition(
        scope: SlideScope,
        dir: Float,
        clipTopPx: Float,
        captureOutgoing: Boolean,
        applyState: suspend () -> Unit
    ) {
        transitionJob?.cancel()
        captureController.pendingDeferred?.cancel()
        captureController.pendingDeferred = null
        val token = ++transitionToken
        transitionJob = coroutineScope.launch {
            val widthPx = viewportWidthPx
            val wasIdle = activeSlideScope == SlideScope.NONE
            val canCapture = captureOutgoing && widthPx > 0f && wasIdle
            val captured = if (canCapture) {
                val deferred = CompletableDeferred<Unit>()
                captureController.pendingDeferred = deferred
                captureTick += 1
                val ok = withTimeoutOrNull(64L) { deferred.await() } != null
                if (!ok && captureController.pendingDeferred === deferred) {
                    captureController.pendingDeferred = null
                }
                ok
            } else {
                false
            }
            if (transitionToken != token) return@launch

            hasOutgoingSnapshot = captured
            outgoingClipTopPx = clipTopPx
            activeSlideDir = dir
            activeSlideScope = scope

            if (widthPx > 0f) {
                if (wasIdle) {
                    slideSpring.snapTo(dir * widthPx)
                } else {
                    slideSpring.shiftValuePreservingVelocity(
                        (slideSpring.value + dir * widthPx).coerceIn(-widthPx, widthPx)
                    )
                }
            }
            applyState()
            if (widthPx <= 0f || durationScale <= 0f) {
                slideSpring.snapTo(0f)
                slideOffsetPx = 0f
                hasOutgoingSnapshot = false
                activeSlideScope = SlideScope.NONE
            } else {
                slideSpring.retarget(0f, AppMotionSpecs.PageSlide)
                slideOffsetPx = slideSpring.value
                slideKick.trySend(Unit)
            }
        }
    }

    LaunchedEffect(backToAnalyticsTrigger) {
        if (backToAnalyticsTrigger > 0 && (subTabByGame[game] ?: 0) != 0) {
            visualSubTabIndex = 0
            val clipTop = visibleItemBottomPx("overview_sub_tabs")
            startSlideTransition(
                scope = SlideScope.SUB_TAB,
                dir = -1f,
                clipTopPx = clipTop ?: 0f,
                captureOutgoing = clipTop != null,
                applyState = { subTabByGame[game] = 0 }
            )
        }
    }

    val belowGameBarModifier = Modifier.graphicsLayer {
        if (activeSlideScope == SlideScope.GAME) {
            translationX = slideOffsetPx
        }
    }
    val belowSubTabsModifier = Modifier.graphicsLayer {
        if (activeSlideScope == SlideScope.GAME || activeSlideScope == SlideScope.SUB_TAB) {
            translationX = slideOffsetPx
        }
    }
    val itemPlacementSpec = if (durationScale <= 0f || activeSlideScope != SlideScope.NONE) {
        null
    } else {
        AppMotionSpecs.ListPlacementSpring
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { size ->
                if (size.width > 0) viewportWidthPx = size.width.toFloat()
            }
            .drawWithContent {
                val tick = captureTick
                val pending = captureController.pendingDeferred
                if (pending != null && tick >= 0) {
                    captureController.pendingDeferred = null
                    val w = size.width.roundToInt()
                    val h = size.height.roundToInt()
                    if (w > 0 && h > 0) {
                        outgoingLayer.record(
                            density = this,
                            layoutDirection = layoutDirection,
                            size = IntSize(w, h)
                        ) {
                            this@drawWithContent.drawContent()
                        }
                        drawLayer(outgoingLayer)
                    } else {
                        drawContent()
                    }
                    pending.complete(Unit)
                } else {
                    drawContent()
                    if (hasOutgoingSnapshot && activeSlideScope != SlideScope.NONE && size.width > 0f) {
                        val outgoingTx = slideOffsetPx - activeSlideDir * size.width
                        val clipTop = outgoingClipTopPx.coerceIn(0f, size.height)
                        clipRect(
                            left = 0f,
                            top = clipTop,
                            right = size.width,
                            bottom = size.height
                        ) {
                            translate(left = outgoingTx, top = 0f) {
                                drawLayer(outgoingLayer)
                            }
                        }
                    }
                }
            }
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                         .scrollBoundaryHaptics(
                headerOffset = scrollBehavior?.let { { it.state.heightOffset } }
            ) { haptics.boundary() }
            .then(
                if (scrollBehavior != null) {
                    Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
                } else {
                    Modifier
                }
            )
                .overScrollVertical(),
            contentPadding = PaddingValues(
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 24.dp,
                start = 12.dp,
                end = 12.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Item 0: [原神 | 星铁 | 绝区零] — physically inside LazyColumn, stationary horizontally
            item(key = "game_switcher", contentType = "game_switcher") {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    JellyTabRow(
                        tabs = gameLabels,
                        selectedTabIndex = visualSelectedGameIndex,
                        onTabSelected = { idx ->
                            if (idx == visualSelectedGameIndex) return@JellyTabRow
                            val targetGame = GameType.entries.getOrNull(idx) ?: return@JellyTabRow
                            haptics.tick()
                            val dir = if (idx > visualSelectedGameIndex) 1f else -1f
                            visualSelectedGameIndex = idx
                            if ((subTabByGame[targetGame] ?: 0) == 1) {
                                onRecordsTabVisited(targetGame)
                            }
                            val clipTop = visibleItemBottomPx("game_switcher")
                            startSlideTransition(
                                scope = SlideScope.GAME,
                                dir = dir,
                                clipTopPx = clipTop ?: 0f,
                                captureOutgoing = clipTop != null,
                                applyState = { onSelectGame(targetGame) }
                            )
                        },
                        withContour = true,
                        modifier = Modifier.width(264.dp)
                    )
                }
            }

            // Item 1: Current account dropdown — slides ONLY on game switch, STILL on sub-tab switch
            if (slice.accounts.isNotEmpty() && slice.selectedAccount != null) {
                item(key = "account_selector", contentType = "account_selector") {
                    Box(modifier = belowGameBarModifier) {
                        AccountDropdownCard(
                            selectedGame = game,
                            accounts = slice.accounts,
                            selectedAccount = slice.selectedAccount,
                            backdrop = backdrop,
                            onSelectAccount = onSelectAccount
                        )
                    }
                }
            }

            if (slice.selectedAccount == null || stats.totalPulls == 0) {
                if (slice.isLoaded) {
                    item(key = "empty_state", contentType = "empty_state") {
                        Box(modifier = belowGameBarModifier) {
                            EmptyOverviewCard(
                                game = game,
                                onNavigateToSync = onNavigateToSync,
                                onLoadDemoData = onLoadDemoData
                            )
                        }
                    }
                }
            } else {
                // Item 2: [统计分析 | 抽卡明细] — slides ONLY on game switch, STILL on sub-tab switch
                item(key = "overview_sub_tabs", contentType = "overview_sub_tabs") {
                    Box(modifier = belowGameBarModifier) {
                        JellyTabRow(
                            tabs = subTabs,
                            selectedTabIndex = visualSubTabIndex,
                            onTabSelected = { target ->
                                if (target == visualSubTabIndex) return@JellyTabRow
                                haptics.tick()
                                val dir = if (target > visualSubTabIndex) 1f else -1f
                                visualSubTabIndex = target
                                if (target == 1) {
                                    onRecordsTabVisited(game)
                                }
                                val clipTop = visibleItemBottomPx("overview_sub_tabs")
                                startSlideTransition(
                                    scope = SlideScope.SUB_TAB,
                                    dir = dir,
                                    clipTopPx = clipTop ?: 0f,
                                    captureOutgoing = clipTop != null,
                                    applyState = { subTabByGame[game] = target }
                                )
                            },
                            withContour = false,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                if (subTabIndex == 0) {
                    item(key = "kpi_title", contentType = "section_title") {
                        Box(modifier = belowSubTabsModifier) {
                            SmallTitle(text = "核心数据概览")
                        }
                    }

                    item(key = "kpi_grid", contentType = "kpi_grid") {
                        Box(modifier = belowSubTabsModifier) {
                            KpiSummaryGrid(
                                game = game,
                                totalPulls = stats.totalPulls,
                                highRankCount = stats.totalHighRank,
                                averagePulls = stats.overallAveragePulls,
                                winRate = stats.overallFiftyFiftyWinRate,
                                wins = stats.fiftyFiftyWins,
                                losses = stats.fiftyFiftyLosses
                            )
                        }
                    }

                    item(key = "donut_title", contentType = "section_title") {
                        Box(modifier = belowSubTabsModifier) {
                            SmallTitle(text = "稀有度分布")
                        }
                    }

                    item(key = "donut_card", contentType = "donut_card") {
                        Box(modifier = belowSubTabsModifier) {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                insideMargin = PaddingValues(16.dp)
                            ) {
                                RarityDonutChart(
                                    game = game,
                                    highCount = stats.totalHighRank,
                                    midCount = stats.totalMidRank,
                                    lowCount = stats.totalLowRank,
                                    unknownNonHighCount = stats.totalUnknownNonHigh
                                )
                                if (stats.hasOfficialHistorySupplement) {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    HorizontalDivider()
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = "已融合米游社开服 S 级统计（含 ${stats.detailedRecordsCount} 抽本地详细记录）；UIGF 导出仅包含本地详细记录。",
                                        style = MiuixTheme.textStyles.footnote2,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                }
                            }
                        }
                    }

                    item(key = "banners_title", contentType = "section_title") {
                        Box(modifier = belowSubTabsModifier) {
                            SmallTitle(text = "各卡池保底与出金分析")
                        }
                    }

                    if (activeBanners.size > 1) {
                        item(key = "banners_selector", contentType = "banners_selector") {
                            Box(modifier = belowSubTabsModifier) {
                                LazyRow(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .consumeHorizontalNestedScroll(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    item(key = "banner_chip_all") {
                                        HyperPillChip(
                                            label = "全部卡池 (${activeBanners.size})",
                                            selected = effectiveSelectedBannerCode == null,
                                            onClick = { selectedBannerCode = null }
                                        )
                                    }
                                    items(
                                        items = activeBanners,
                                        key = { "banner_chip_${it.bannerCode}" }
                                    ) { banner ->
                                        HyperPillChip(
                                            label = "${banner.bannerName} · ${banner.totalPulls}",
                                            selected = effectiveSelectedBannerCode == banner.bannerCode,
                                            onClick = {
                                                selectedBannerCode = if (effectiveSelectedBannerCode == banner.bannerCode) {
                                                    null
                                                } else {
                                                    banner.bannerCode
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    items(
                        items = visibleBanners,
                        key = { "banner_${game.code}_${it.bannerCode}" },
                        contentType = { "banner_card" }
                    ) { banner ->
                        Box(
                            modifier = Modifier
                                .animateItem(
                                    fadeInSpec = null,
                                    placementSpec = itemPlacementSpec,
                                    fadeOutSpec = null
                                )
                                .then(belowSubTabsModifier)
                        ) {
                            BannerAnalysisCard(
                                game = game,
                                banner = banner,
                                onInspectBannerRecords = {
                                    onInspectBannerRecords(game, banner.bannerCode)
                                    onRecordsTabVisited(game)
                                    visualSubTabIndex = 1
                                    val clipTop = visibleItemBottomPx("overview_sub_tabs")
                                    startSlideTransition(
                                        scope = SlideScope.SUB_TAB,
                                        dir = 1f,
                                        clipTopPx = clipTop ?: 0f,
                                        captureOutgoing = clipTop != null,
                                        applyState = {
                                            subTabByGame[game] = 1
                                            if (clipTop == null) {
                                                listState.scrollToItem(0)
                                                scrollBehavior?.state?.let {
                                                    it.heightOffset = 0f
                                                    it.contentOffset = 0f
                                                }
                                            }
                                        }
                                    )
                                }
                            )
                        }
                    }
                } else {
                    item(key = "records_filter_panel_${game.code}", contentType = "records_filter") {
                        Box(modifier = belowSubTabsModifier) {
                            RecordsFilterCard(
                                slice = slice,
                                onSearchQueryChange = { onSearchQueryChange(game, it) },
                                onBannerFilterChange = { onBannerFilterChange(game, it) },
                                onRankFilterChange = { onRankFilterChange(game, it) },
                                onItemTypeFilterChange = { onItemTypeFilterChange(game, it) },
                                onToggleSortOrder = { onToggleSortOrder(game) },
                                onResetFilters = { onResetFilters(game) }
                            )
                        }
                    }

                    if (slice.filteredRecords.isEmpty()) {
                        item(key = "empty_filtered_records", contentType = "empty_filtered") {
                            Box(modifier = belowSubTabsModifier) {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    insideMargin = PaddingValues(24.dp)
                                ) {
                                    Text(
                                        text = "没有符合当前筛选条件的高星抽卡记录。",
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                }
                            }
                        }
                    } else {
                        items(
                            items = slice.filteredRecords,
                            key = { "rec_${it.record.gameCode}_${it.record.uid}_${it.record.id}" },
                            contentType = { "record_row" }
                        ) { displayItem ->
                            Box(
                                modifier = Modifier
                                    .animateItem(
                                        fadeInSpec = null,
                                        placementSpec = itemPlacementSpec,
                                        fadeOutSpec = null
                                    )
                                    .then(belowSubTabsModifier)
                            ) {
                                RecordRowCard(game = game, item = displayItem)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AccountDropdownCard(
    selectedGame: GameType,
    accounts: List<GachaAccountEntity>,
    selectedAccount: GachaAccountEntity,
    backdrop: Backdrop,
    onSelectAccount: (GameType, String) -> Unit
) {
    val selectedAccountIndex = accounts.indexOfFirst { it.uid == selectedAccount.uid }
        .coerceAtLeast(0)

    Card(modifier = Modifier.fillMaxWidth()) {
        GlassDropdownPreference(
            title = "当前账号",
            summary = selectedAccount.region.ifBlank { "${selectedGame.displayName} 本地存档" },
            items = accounts.map { it.displayTitle },
            selectedIndex = selectedAccountIndex,
            backdrop = backdrop,
            onSelectedIndexChange = { idx ->
                accounts.getOrNull(idx)?.let { acc ->
                    onSelectAccount(selectedGame, acc.uid)
                }
            }
        )
    }
}

@Composable
private fun RecordsFilterCard(
    slice: GameUiSlice,
    onSearchQueryChange: (String) -> Unit,
    onBannerFilterChange: (String?) -> Unit,
    onRankFilterChange: (String?) -> Unit,
    onItemTypeFilterChange: (String?) -> Unit,
    onToggleSortOrder: () -> Unit,
    onResetFilters: () -> Unit
) {
    val haptics = rememberAppHaptics()
    val game = slice.game
    val filter = slice.filterState
    val searchState = rememberTextFieldState(initialText = filter.searchQuery)
    val latestOnQueryChange by rememberUpdatedState(onSearchQueryChange)
    val latestFilterQuery by rememberUpdatedState(filter.searchQuery)

    LaunchedEffect(searchState) {
        snapshotFlow { searchState.text.toString() }
            .distinctUntilChanged()
            .collect { text ->
                if (text != latestFilterQuery) {
                    latestOnQueryChange(text)
                }
            }
    }

    LaunchedEffect(filter.searchQuery) {
        if (searchState.text.toString() != filter.searchQuery) {
            searchState.setTextAndPlaceCursorAtEnd(filter.searchQuery)
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .blockParentHorizontalSwipe(),
        insideMargin = PaddingValues(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassTextField(
                state = searchState,
                label = game.recordsSearchPlaceholder,
                useLabelAsPlaceholder = true,
                lineLimits = TextFieldLineLimits.SingleLine,
                leadingIcon = {
                    Icon(
                        imageVector = AppIcons.Search,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(start = 12.dp)
                    )
                },
                trailingIcon = {
                    if (searchState.text.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                haptics.tap()
                                searchState.edit { replace(0, length, "") }
                            }
                        ) {
                            Icon(
                                imageVector = AppIcons.Clear,
                                contentDescription = "清空搜索",
                                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .consumeHorizontalNestedScroll(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "banner_filter_all") {
                    HyperPillChip(
                        label = "全部卡池",
                        selected = filter.bannerCode == null,
                        onClick = { onBannerFilterChange(null) }
                    )
                }
                items(slice.availableBannersForFilter, key = { it.code }) { banner ->
                    HyperPillChip(
                        label = banner.name,
                        selected = filter.bannerCode == banner.code,
                        onClick = {
                            onBannerFilterChange(
                                if (filter.bannerCode == banner.code) null else banner.code
                            )
                        }
                    )
                }
            }

            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .consumeHorizontalNestedScroll(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "rank_filter_all") {
                    HyperPillChip(
                        label = "全部稀有度",
                        selected = filter.rankFilter == null,
                        onClick = { onRankFilterChange(null) }
                    )
                }
                item(key = "rank_filter_high") {
                    HyperPillChip(
                        label = game.highRankLabel,
                        selected = filter.rankFilter == game.highRankCode,
                        onClick = {
                            onRankFilterChange(
                                if (filter.rankFilter == game.highRankCode) null else game.highRankCode
                            )
                        }
                    )
                }
                item(key = "rank_filter_mid") {
                    HyperPillChip(
                        label = game.midRankLabel,
                        selected = filter.rankFilter == game.midRankCode,
                        onClick = {
                            onRankFilterChange(
                                if (filter.rankFilter == game.midRankCode) null else game.midRankCode
                            )
                        }
                    )
                }
                items(slice.availableItemTypes, key = { "type_$it" }) { itemType ->
                    HyperPillChip(
                        label = itemType,
                        selected = filter.itemTypeFilter == itemType,
                        onClick = {
                            onItemTypeFilterChange(
                                if (filter.itemTypeFilter == itemType) null else itemType
                            )
                        }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val summaryText = if (slice.overviewStats.hasOfficialHistorySupplement) {
                    "筛选 ${slice.filteredRecords.size}/${slice.visibleRecordsTotalCount} 条（隐藏${game.lowRankLabel}·含开服S级）"
                } else {
                    "筛选 ${slice.filteredRecords.size}/${slice.visibleRecordsTotalCount} 条（已隐藏${game.lowRankLabel}）"
                }
                Text(
                    text = summaryText,
                    style = MiuixTheme.textStyles.footnote1.tabularNumbers(),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val hasFilter = filter.bannerCode != null ||
                        filter.rankFilter != null ||
                        filter.itemTypeFilter != null ||
                        filter.searchQuery.isNotBlank()
                    if (hasFilter) {
                        val resetInteraction = remember { MutableInteractionSource() }
                        Text(
                            text = "重置",
                            style = MiuixTheme.textStyles.footnote1,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier
                                .folmePress(resetInteraction, PressStyle.Card)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(interactionSource = resetInteraction, indication = null) {
                                    haptics.tap()
                                    onResetFilters()
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                    val sortInteraction = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .folmePress(sortInteraction, PressStyle.Card)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(interactionSource = sortInteraction, indication = null) {
                                haptics.tick()
                                onToggleSortOrder()
                            }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = AppIcons.SwapVert,
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = if (filter.newestFirst) "最新优先" else "最早优先",
                            style = MiuixTheme.textStyles.footnote1,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecordRowCard(
    game: GameType,
    item: RecordDisplayItem
) {
    val rec = item.record
    val isHigh = game.isHighRank(rec.rankType)
    val isMid = game.isMidRank(rec.rankType)
    val accentColor = when {
        isHigh -> GachaColors.HighRankGold
        isMid -> GachaColors.MidRankPurple
        else -> GachaColors.LowRankBlue
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ItemAvatar(
                name = rec.name.ifBlank { "?" },
                iconUrl = item.iconUrl,
                isHighRank = isHigh,
                isMidRank = isMid,
                size = 44.dp,
                isCapturingRadiance = item.isCapturingRadiance
            )
            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = rec.name.ifBlank { "未知物品 (${rec.itemId})" },
                        style = MiuixTheme.textStyles.body1,
                        fontWeight = if (isHigh) FontWeight.Bold else FontWeight.Medium,
                        color = if (isHigh) GachaColors.HighRankGold else MiuixTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    MiniBadge(text = game.rarityLabel(rec.rankType), color = accentColor)
                    if (item.isCapturingRadiance) {
                        MiniBadge(text = "捕获明光", color = GachaColors.CapturingRadianceViolet)
                    } else if (rec.itemType.isNotBlank()) {
                        MiniBadge(text = rec.itemType, color = Color(0xFF7B8190))
                    }
                    if (item.isOfficialHistoryOnly) {
                        MiniBadge(text = "官方历史", color = GachaColors.HistoryNeutralGray)
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "${item.bannerName} · ${rec.time}",
                    style = MiuixTheme.textStyles.footnote2.tabularNumbers(),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (item.pityUsed != null) {
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(GachaColors.HighRankGoldBg)
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "${item.pityUsed} 抽",
                        style = TabularNumbersTextStyle,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = GachaColors.HighRankGold
                    )
                }
            }
        }
    }
}

@Composable
private fun KpiSummaryGrid(
    game: GameType,
    totalPulls: Int,
    highRankCount: Int,
    averagePulls: Float,
    winRate: Float?,
    wins: Int,
    losses: Int
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            KpiCard(
                title = "累计总抽数",
                value = "$totalPulls",
                subtitle = "${game.displayName} 全部卡池",
                accent = GachaColors.gameAccent(game),
                modifier = Modifier.weight(1f)
            )
            KpiCard(
                title = "${game.highRankLabel}总数",
                value = "$highRankCount",
                subtitle = if (totalPulls > 0) {
                    "出率 ${String.format(Locale.US, "%.2f", highRankCount * 100f / totalPulls)}%"
                } else {
                    "暂无"
                },
                accent = GachaColors.HighRankGold,
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            KpiCard(
                title = "平均出金抽数",
                value = if (highRankCount > 0) {
                    String.format(Locale.US, "%.1f", averagePulls)
                } else {
                    "--"
                },
                subtitle = "每个 ${game.highRankLabel} 平均消耗",
                accent = when {
                    highRankCount == 0 -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                    averagePulls <= 55f -> GachaColors.LuckyGreen
                    averagePulls <= 68f -> GachaColors.NormalAmber
                    else -> GachaColors.UnluckyCoral
                },
                modifier = Modifier.weight(1f)
            )
            KpiCard(
                title = "小保底不歪率",
                value = if (winRate != null) {
                    "${String.format(Locale.US, "%.1f", winRate * 100f)}%"
                } else {
                    "--"
                },
                subtitle = if (wins + losses > 0) "不歪 $wins / 歪 $losses" else "仅统计限定${game.primaryCharacterLabel}池",
                accent = when {
                    winRate == null -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                    winRate >= 0.55f -> GachaColors.LuckyGreen
                    winRate >= 0.4f -> GachaColors.NormalAmber
                    else -> GachaColors.UnluckyCoral
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun KpiCard(
    title: String,
    value: String,
    subtitle: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        insideMargin = PaddingValues(14.dp)
    ) {
        Text(
            text = title,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = value,
            style = TabularNumbersTextStyle,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            color = accent
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = subtitle,
            style = MiuixTheme.textStyles.footnote2.tabularNumbers(),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun BannerAnalysisCard(
    game: GameType,
    banner: BannerStats,
    onInspectBannerRecords: () -> Unit
) {
    val haptics = rememberAppHaptics()
    val reduceMotion = rememberAnimatorDurationScale() <= 0f
    // Collapsed by default so cards stay compact even with 50+ 5-star pulls
    var expandedChart by rememberSaveable(game.code, banner.bannerCode) {
        mutableStateOf(false)
    }
    var showAllChart by rememberSaveable(game.code, banner.bannerCode) {
        mutableStateOf(false)
    }
    // banner.highRankHistory is already ordered newest-first by GachaStatisticsCalculator
    val newestFirstPulls = banner.highRankHistory

    Card(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(16.dp)
    ) {
        val showGuaranteedBadge = banner.tracksFiftyFifty && banner.nextIsGuaranteed
        val showCapturingRadianceBadge = game == GameType.GENSHIN && banner.capturingRadianceCount > 0
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = banner.bannerName,
                style = MiuixTheme.textStyles.title4,
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "共 ${banner.totalPulls} 抽",
                    style = MiuixTheme.textStyles.body2.tabularNumbers(),
                    color = MiuixTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
                if (banner.totalPulls > 0) {
                    val inspectInteraction = remember { MutableInteractionSource() }
                    Text(
                        text = "明细",
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSecondaryContainer,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .folmePress(inspectInteraction, PressStyle.Card)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MiuixTheme.colorScheme.secondaryContainer)
                            .clickable(interactionSource = inspectInteraction, indication = null) {
                                haptics.tap()
                                onInspectBannerRecords()
                            }
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }
        if (showGuaranteedBadge || showCapturingRadianceBadge) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showGuaranteedBadge) {
                    MiniBadge("下个大保底", GachaColors.GuaranteedTeal)
                }
                if (showCapturingRadianceBadge) {
                    MiniBadge("捕获明光 ×${banner.capturingRadianceCount}", GachaColors.CapturingRadianceViolet)
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val pitySummaryText = if (!banner.hasDetailedRecords && banner.hasOfficialHistorySupplement) {
                "已垫 ${banner.currentPity}/${banner.maxPity} 抽 · 官方开服统计"
            } else {
                "已垫 ${banner.currentPity}/${banner.maxPity} 抽 · ${game.midRankLabel}垫 ${banner.currentMidRankPity}/10"
            }
            Text(
                text = pitySummaryText,
                style = MiuixTheme.textStyles.footnote1.tabularNumbers(),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "距硬保底 ${(banner.maxPity - banner.currentPity).coerceAtLeast(0)} 抽",
                style = MiuixTheme.textStyles.footnote1.tabularNumbers(),
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false
            )
        }

        Spacer(modifier = Modifier.height(7.dp))
        PityProgressBar(
            currentPity = banner.currentPity,
            maxPity = banner.maxPity,
            softPity = banner.softPity
        )

        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            StatItem(
                label = "${game.highRankLabel}数量",
                value = "${banner.highRankCount}"
            )
            StatItem(
                label = "平均抽数",
                value = if (banner.highRankCount > 0) {
                    String.format(Locale.US, "%.1f", banner.averageHighRankPulls)
                } else {
                    "--"
                }
            )
            StatItem(
                label = if (banner.hasOfficialHistorySupplement) {
                    "${game.midRankLabel}数量(明细)"
                } else {
                    "${game.midRankLabel}数量"
                },
                value = "${banner.midRankCount}"
            )
            if (banner.tracksFiftyFifty) {
                StatItem(
                    label = "不歪率",
                    value = banner.fiftyFiftyWinRate?.let {
                        "${String.format(Locale.US, "%.0f", it * 100f)}%"
                    } ?: "--"
                )
            }
        }

        if (newestFirstPulls.isNotEmpty()) {
            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${game.highRankLabel} 出货一览 (${newestFirstPulls.size}) · 左滑查看",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                val chartToggleInteraction = remember { MutableInteractionSource() }
                val chartArrowRotation by animateFloatAsState(
                    targetValue = if (expandedChart) 180f else 0f,
                    animationSpec = if (reduceMotion) snap() else AppMotionSpecs.ContentSpring,
                    label = "banner_chart_arrow_rotation"
                )
                Row(
                    modifier = Modifier
                        .folmePress(chartToggleInteraction, PressStyle.Card)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(interactionSource = chartToggleInteraction, indication = null) {
                            haptics.tick()
                            if (!expandedChart) {
                                showAllChart = false
                            }
                            expandedChart = !expandedChart
                        }
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (expandedChart) "收起柱状图" else "柱状图",
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.primary
                    )
                    Icon(
                        imageVector = AppIcons.ExpandMore,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.primary,
                        modifier = Modifier
                            .size(18.dp)
                            .graphicsLayer { rotationZ = chartArrowRotation }
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Compact horizontal scrollable avatar strip — fixed vertical height regardless of pull count
            HighRankHorizontalStrip(
                pulls = newestFirstPulls,
                softPity = banner.softPity
            )

            val expandEnter = if (reduceMotion) {
                EnterTransition.None
            } else {
                expandVertically(animationSpec = AppMotionSpecs.ExpandSizeSpring) +
                    fadeIn(animationSpec = AppMotionSpecs.ContentSpring)
            }
            val expandExit = if (reduceMotion) {
                ExitTransition.None
            } else {
                shrinkVertically(animationSpec = AppMotionSpecs.ExpandSizeSpring) +
                    fadeOut(animationSpec = AppMotionSpecs.ContentSpring)
            }

            AnimatedVisibility(
                visible = expandedChart,
                enter = expandEnter,
                exit = expandExit
            ) {
                val initialPulls = remember(newestFirstPulls) { newestFirstPulls.take(10) }
                val extraPulls = remember(newestFirstPulls) { newestFirstPulls.drop(10) }
                val hasAnyCapturingRadiance = remember(newestFirstPulls) {
                    newestFirstPulls.any { it.isCapturingRadiance }
                }
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider()
                    Column(modifier = Modifier.fillMaxWidth()) {
                        PityHistoryBarChart(
                            pulls = initialPulls,
                            maxPity = banner.maxPity,
                            softPity = banner.softPity,
                            reserveWideBadgeColumn = hasAnyCapturingRadiance
                        )
                        AnimatedVisibility(
                            visible = showAllChart && extraPulls.isNotEmpty(),
                            enter = expandEnter,
                            exit = expandExit
                        ) {
                            PityHistoryBarChart(
                                pulls = extraPulls,
                                maxPity = banner.maxPity,
                                softPity = banner.softPity,
                                reserveWideBadgeColumn = hasAnyCapturingRadiance,
                                modifier = Modifier.padding(top = 9.dp)
                            )
                        }
                    }
                    AnimatedVisibility(
                        visible = !showAllChart && extraPulls.isNotEmpty(),
                        enter = expandEnter,
                        exit = expandExit
                    ) {
                        TextButton(
                            text = "展开全部 (${newestFirstPulls.size} 条)",
                            onClick = {
                                haptics.tap()
                                showAllChart = true
                            },
                            colors = ButtonDefaults.textButtonColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatItem(label: String, value: String) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = MiuixTheme.textStyles.body1.tabularNumbers(),
            fontWeight = FontWeight.Bold,
            color = MiuixTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun EmptyOverviewCard(
    game: GameType,
    onNavigateToSync: () -> Unit,
    onLoadDemoData: () -> Unit
) {
    val haptics = rememberAppHaptics()
    Card(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(24.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = AppIcons.AutoAwesome,
                contentDescription = null,
                tint = GachaColors.HighRankGold,
                modifier = Modifier.size(48.dp)
            )
            Text(
                text = "暂无 ${game.displayName} 抽卡记录",
                style = MiuixTheme.textStyles.title3,
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.onSurface
            )
            Text(
                text = "前往底部「同步」获取抽卡记录，或在「关于」导入 UIGF JSON 备份。",
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            Spacer(modifier = Modifier.height(4.dp))
            TextButton(
                text = "前往同步记录",
                onClick = {
                    haptics.confirm()
                    onNavigateToSync()
                },
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier.fillMaxWidth()
            )
            TextButton(
                text = "加载三游演示数据体验",
                onClick = {
                    haptics.tap()
                    onLoadDemoData()
                },
                colors = ButtonDefaults.textButtonColors(),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
