package com.hoyogacha.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import com.hoyogacha.app.data.local.GachaAccountEntity
import com.hoyogacha.app.model.BannerStats
import com.hoyogacha.app.model.GameType
import com.hoyogacha.app.model.HighRankPull
import com.hoyogacha.app.ui.GameUiSlice
import com.hoyogacha.app.ui.MainUiState
import com.hoyogacha.app.ui.RecordDisplayItem
import com.hoyogacha.app.ui.components.HighRankHorizontalStrip
import com.hoyogacha.app.ui.components.HyperPillChip
import com.hoyogacha.app.ui.components.ItemAvatar
import com.hoyogacha.app.ui.components.MiniBadge
import com.hoyogacha.app.ui.components.PityHistoryBarChart
import com.hoyogacha.app.ui.components.PityProgressBar
import com.hoyogacha.app.ui.components.RarityDonutChart
import com.hoyogacha.app.ui.theme.GachaColors
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import java.util.Locale

@Composable
fun OverviewScreen(
    uiState: MainUiState,
    backdrop: Backdrop,
    contentPadding: PaddingValues,
    listState: LazyListState = rememberLazyListState(),
    scrollBehavior: ScrollBehavior? = null,
    resolveIconUrl: (GameType, String, String, String) -> String?,
    onSelectGame: (GameType) -> Unit,
    onSelectAccount: (GameType, String) -> Unit,
    onSearchQueryChange: (GameType, String) -> Unit,
    onBannerFilterChange: (GameType, String?) -> Unit,
    onRankFilterChange: (GameType, String?) -> Unit,
    onItemTypeFilterChange: (GameType, String?) -> Unit,
    onToggleSortOrder: (GameType) -> Unit,
    onResetFilters: (GameType) -> Unit,
    onNavigateToSync: () -> Unit,
    onLoadDemoData: () -> Unit,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val game = uiState.selectedGame
    val slice = uiState.gameSlices[game] ?: GameUiSlice(game)
    val stats = slice.overviewStats

    val gameLabels = remember { GameType.entries.map { it.shortName } }
    val selectedGameIndex = GameType.entries.indexOf(game).coerceAtLeast(0)
    val subTabs = remember { listOf("统计分析", "抽卡明细") }

    // Sub-tab per game (0 = 统计分析, 1 = 抽卡明细)
    var subTabIndex by rememberSaveable(game.code) { mutableIntStateOf(0) }
    var selectedBannerCode by rememberSaveable(game.code) { mutableStateOf<String?>(null) }

    val activeBanners = remember(stats.bannerStats) {
        stats.bannerStats.filter { it.totalPulls > 0 }
            .ifEmpty { stats.bannerStats.filterNot { it.bannerCode in GameType.GENSHIN_UGC_BANNER_CODES } }
    }
    val visibleBanners = remember(activeBanners, selectedBannerCode) {
        if (selectedBannerCode == null) {
            activeBanners
        } else {
            activeBanners.filter { it.bannerCode == selectedBannerCode }.ifEmpty { activeBanners }
        }
    }

    // Scoped GPU-only horizontal slide animations:
    // - gameSlideAnim moves ONLY items BELOW [原神 | 星铁 | 绝区零]
    // - subTabSlideAnim moves ONLY items BELOW [统计分析 | 抽卡明细]
    val slideDistancePx = with(density) { 88.dp.toPx() }
    val gameSlideAnim = remember { Animatable(0f) }
    val subTabSlideAnim = remember { Animatable(0f) }
    var lastGameIndex by remember { mutableIntStateOf(selectedGameIndex) }
    var lastSubTabIndex by remember(game.code) { mutableIntStateOf(subTabIndex) }

    LaunchedEffect(selectedGameIndex) {
        if (selectedGameIndex != lastGameIndex) {
            val dir = if (selectedGameIndex > lastGameIndex) 1f else -1f
            lastGameIndex = selectedGameIndex
            gameSlideAnim.snapTo(dir * slideDistancePx)
            gameSlideAnim.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }

    LaunchedEffect(subTabIndex) {
        if (subTabIndex != lastSubTabIndex) {
            val dir = if (subTabIndex > lastSubTabIndex) 1f else -1f
            lastSubTabIndex = subTabIndex
            subTabSlideAnim.snapTo(dir * slideDistancePx)
            subTabSlideAnim.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }

    // GPU-only slide modifiers (zero recomposition, zero vertical desync!)
    val belowGameBarModifier = Modifier.graphicsLayer {
        val tx = gameSlideAnim.value
        translationX = tx
        if (tx != 0f) {
            alpha = (1f - (abs(tx) / slideDistancePx) * 0.55f).coerceIn(0.45f, 1f)
        }
    }
    val belowSubTabsModifier = Modifier.graphicsLayer {
        val tx = gameSlideAnim.value + subTabSlideAnim.value
        translationX = tx
        if (tx != 0f) {
            alpha = (1f - (abs(tx) / slideDistancePx) * 0.55f).coerceIn(0.45f, 1f)
        }
    }

    // Single unified LazyColumn:
    // 1. 100% physically locked vertical scroll with GlassTopAppBar Large Title & progressive blur (zero tearing!)
    // 2. Zero nested HorizontalPager -> horizontal swipe goes 100% cleanly to the bottom Dock!
    // 3. Single LazyColumn on cold start -> instant launch!
    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .then(
                if (scrollBehavior != null) {
                    Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
                } else {
                    Modifier
                }
            )
            .scrollEndHaptic()
            .overScrollVertical(),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
            start = 12.dp,
            end = 12.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Item 0: 3-game switcher — stays STILL horizontally; scrolls vertically with the page into top blur
        item(key = "game_switcher") {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                TabRowWithContour(
                    tabs = gameLabels,
                    selectedTabIndex = selectedGameIndex,
                    onTabSelected = { idx ->
                        GameType.entries.getOrNull(idx)?.let(onSelectGame)
                    },
                    modifier = Modifier.width(264.dp)
                )
            }
        }

        // Item 1: Current account dropdown — slides ONLY on game switch, STILL on sub-tab switch
        if (slice.accounts.isNotEmpty() && slice.selectedAccount != null) {
            item(key = "account_selector") {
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
            item(key = "empty_state") {
                Box(modifier = belowGameBarModifier) {
                    EmptyOverviewCard(
                        game = game,
                        onNavigateToSync = onNavigateToSync,
                        onLoadDemoData = onLoadDemoData
                    )
                }
            }
        } else {
            // Item 2: [统计分析 | 抽卡明细] — slides ONLY on game switch, STILL on sub-tab switch
            item(key = "overview_sub_tabs") {
                Box(modifier = belowGameBarModifier) {
                    TabRow(
                        tabs = subTabs,
                        selectedTabIndex = subTabIndex,
                        onTabSelected = { target -> subTabIndex = target }
                    )
                }
            }

            if (subTabIndex == 0) {
                item(key = "kpi_title") {
                    Box(modifier = belowSubTabsModifier) {
                        SmallTitle(text = "核心数据概览")
                    }
                }

                item(key = "kpi_grid") {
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

                item(key = "donut_title") {
                    Box(modifier = belowSubTabsModifier) {
                        SmallTitle(text = "稀有度分布")
                    }
                }

                item(key = "donut_card") {
                    Box(modifier = belowSubTabsModifier) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            insideMargin = PaddingValues(16.dp)
                        ) {
                            RarityDonutChart(
                                game = game,
                                highCount = stats.totalHighRank,
                                midCount = stats.totalMidRank,
                                lowCount = stats.totalLowRank
                            )
                        }
                    }
                }

                item(key = "banners_title") {
                    Box(modifier = belowSubTabsModifier) {
                        SmallTitle(text = "各卡池保底与出金分析")
                    }
                }

                if (activeBanners.size > 1) {
                    item(key = "banners_selector") {
                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(belowSubTabsModifier),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item(key = "banner_chip_all") {
                                HyperPillChip(
                                    label = "全部卡池 (${activeBanners.size})",
                                    selected = selectedBannerCode == null,
                                    onClick = { selectedBannerCode = null }
                                )
                            }
                            items(
                                items = activeBanners,
                                key = { "banner_chip_${it.bannerCode}" }
                            ) { banner ->
                                HyperPillChip(
                                    label = "${banner.bannerName} · ${banner.totalPulls}",
                                    selected = selectedBannerCode == banner.bannerCode,
                                    onClick = {
                                        selectedBannerCode = if (selectedBannerCode == banner.bannerCode) {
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

                items(
                    items = visibleBanners,
                    key = { "banner_${game.code}_${it.bannerCode}" }
                ) { banner ->
                    Box(modifier = belowSubTabsModifier) {
                        BannerAnalysisCard(
                            game = game,
                            banner = banner,
                            iconUrlProvider = { pull ->
                                resolveIconUrl(game, pull.itemId, pull.name, pull.itemType)
                            },
                            onInspectBannerRecords = {
                                onBannerFilterChange(game, banner.bannerCode)
                                subTabIndex = 1
                                coroutineScope.launch {
                                    listState.animateScrollToItem(2)
                                }
                            }
                        )
                    }
                }
            } else {
                item(key = "records_filter_panel") {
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
                    item(key = "empty_filtered_records") {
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
                        key = { "rec_${it.record.gameCode}_${it.record.uid}_${it.record.id}" }
                    ) { displayItem ->
                        Box(modifier = belowSubTabsModifier) {
                            RecordRowCard(game = game, item = displayItem)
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
    val game = slice.game
    val filter = slice.filterState

    Card(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassTextField(
                value = filter.searchQuery,
                onValueChange = onSearchQueryChange,
                label = "搜索角色、武器/光锥/音擎名称或日期",
                singleLine = true,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(start = 12.dp)
                    )
                },
                trailingIcon = {
                    if (filter.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Rounded.Clear,
                                contentDescription = "清空搜索",
                                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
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

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    HyperPillChip(
                        label = "全部稀有度",
                        selected = filter.rankFilter == null,
                        onClick = { onRankFilterChange(null) }
                    )
                }
                item {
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
                item {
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
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "筛选结果 ${slice.filteredRecords.size} / ${slice.visibleRecordsTotalCount} 条（已隐藏 ${game.lowRankLabel}）",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val hasFilter = filter.bannerCode != null ||
                        filter.rankFilter != null ||
                        filter.itemTypeFilter != null ||
                        filter.searchQuery.isNotBlank()
                    if (hasFilter) {
                        Text(
                            text = "重置",
                            style = MiuixTheme.textStyles.footnote1,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(onClick = onResetFilters)
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onToggleSortOrder)
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapVert,
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = if (filter.newestFirst) "最新优先" else "最早优先",
                            style = MiuixTheme.textStyles.footnote1,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.primary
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
                size = 44.dp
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
                        overflow = TextOverflow.Ellipsis
                    )
                    MiniBadge(text = game.rarityLabel(rec.rankType), color = accentColor)
                    if (rec.itemType.isNotBlank()) {
                        MiniBadge(text = rec.itemType, color = Color(0xFF7B8190))
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "${item.bannerName} · ${rec.time}",
                    style = MiuixTheme.textStyles.footnote2,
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
                subtitle = if (wins + losses > 0) "不歪 $wins / 歪 $losses" else "仅统计限定角色池",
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
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            color = accent
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = subtitle,
            style = MiuixTheme.textStyles.footnote2,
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
    iconUrlProvider: (HighRankPull) -> String?,
    onInspectBannerRecords: () -> Unit
) {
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
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = banner.bannerName,
                    style = MiuixTheme.textStyles.title4,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (banner.tracksFiftyFifty && banner.nextIsGuaranteed) {
                    MiniBadge("下个大保底", GachaColors.GuaranteedTeal)
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "共 ${banner.totalPulls} 抽",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                if (banner.totalPulls > 0) {
                    Text(
                        text = "明细",
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(MiuixTheme.colorScheme.secondaryContainer)
                            .clickable(onClick = onInspectBannerRecords)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "已垫 ${banner.currentPity}/${banner.maxPity} 抽 · ${game.midRankLabel}垫 ${banner.currentMidRankPity}/10",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            Text(
                text = "距硬保底 ${banner.maxPity - banner.currentPity} 抽",
                style = MiuixTheme.textStyles.footnote1,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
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
                label = "${game.midRankLabel}数量",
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
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${game.highRankLabel} 出货一览 (${newestFirstPulls.size}) · 左滑查看",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            expandedChart = !expandedChart
                            if (!expandedChart) showAllChart = false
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
                        imageVector = if (expandedChart) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Compact horizontal scrollable avatar strip — fixed vertical height regardless of pull count
            HighRankHorizontalStrip(
                pulls = newestFirstPulls,
                softPity = banner.softPity,
                iconUrlProvider = iconUrlProvider
            )

            AnimatedVisibility(visible = expandedChart) {
                val shownPulls = remember(newestFirstPulls, showAllChart) {
                    if (showAllChart) newestFirstPulls else newestFirstPulls.take(10)
                }
                val remaining = (newestFirstPulls.size - shownPulls.size).coerceAtLeast(0)
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider()
                    PityHistoryBarChart(
                        pulls = shownPulls,
                        maxPity = banner.maxPity,
                        softPity = banner.softPity,
                        iconUrlProvider = iconUrlProvider
                    )
                    if (remaining > 0) {
                        TextButton(
                            text = "展开全部 (${newestFirstPulls.size} 条)",
                            onClick = { showAllChart = true },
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
            style = MiuixTheme.textStyles.body1,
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
                imageVector = Icons.Rounded.AutoAwesome,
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
                text = "前往底部「同步」粘贴抽卡历史 URL 自动拉取，或在「我的」中导入 UIGF v4.2 JSON 记录。",
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            Spacer(modifier = Modifier.height(4.dp))
            TextButton(
                text = "去粘贴抽卡链接同步",
                onClick = onNavigateToSync,
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier.fillMaxWidth()
            )
            TextButton(
                text = "加载三游演示数据体验",
                onClick = onLoadDemoData,
                colors = ButtonDefaults.textButtonColors(),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
