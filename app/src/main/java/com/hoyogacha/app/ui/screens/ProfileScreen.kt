package com.hoyogacha.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.hoyogacha.app.data.local.BoundGameRole
import com.hoyogacha.app.data.local.GachaAccountEntity
import com.hoyogacha.app.data.local.SavedPassportSession
import com.hoyogacha.app.model.CheckInRecordState
import com.hoyogacha.app.model.CheckInStatus
import com.hoyogacha.app.model.DailyNoteItemTone
import com.hoyogacha.app.model.DailyNoteMetricRow
import com.hoyogacha.app.model.GameType
import com.hoyogacha.app.model.RedeemCodeFeedState
import com.hoyogacha.app.model.RedeemCodeItem
import com.hoyogacha.app.model.RoleDailyNote
import com.hoyogacha.app.model.RoleDailyNoteState
import com.hoyogacha.app.ui.MainUiState
import com.hoyogacha.app.ui.components.AppIcons
import com.hoyogacha.app.ui.components.AppMotionSpecs
import com.hoyogacha.app.ui.components.HyperPillChip
import com.hoyogacha.app.ui.components.MiniBadge
import com.hoyogacha.app.ui.components.PressStyle
import com.hoyogacha.app.ui.components.consumeHorizontalNestedScroll
import com.hoyogacha.app.ui.components.folmePress
import com.hoyogacha.app.ui.components.rememberAnimatorDurationScale
import com.hoyogacha.app.ui.components.rememberAppHaptics
import com.hoyogacha.app.ui.components.scrollBoundaryHaptics
import com.hoyogacha.app.ui.components.tabularNumbers
import com.hoyogacha.app.ui.theme.GachaColors
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private data class PassportRoleEntry(
    val session: SavedPassportSession,
    val role: BoundGameRole
) {
    val noteKey: String
        get() = "${session.sessionKey}::${role.roleKey}"
    val gameCheckInKey: String
        get() = "game::${session.sessionKey}::${role.roleKey}"
}

@Composable
fun ProfileScreen(
    uiState: MainUiState,
    backdrop: Backdrop,
    contentPadding: PaddingValues,
    listState: LazyListState = rememberLazyListState(),
    scrollBehavior: ScrollBehavior? = null,
    onNavigateToSync: () -> Unit,
    onRefreshRedeemCodes: () -> Unit,
    onNotifyMessage: (String) -> Unit,
    onRunAllCheckIns: () -> Unit,
    onRunGameBenefitSign: (SavedPassportSession, BoundGameRole) -> Unit,
    onRefreshAllDailyNotes: () -> Unit,
    onRefreshSingleDailyNote: (SavedPassportSession, BoundGameRole) -> Unit,
    onSwitchAccount: (GameType, String) -> Unit,
    onRenameAccount: (GameType, String, String) -> Unit,
    onDeleteAccount: (GameType, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = rememberAppHaptics()
    val context = LocalContext.current
    var renameTarget by remember { mutableStateOf<GachaAccountEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<GachaAccountEntity?>(null) }
    var selectedGameFilter by remember { mutableStateOf<GameType?>(null) }
    var selectedRedeemGameFilter by remember { mutableStateOf<GameType?>(null) }
    var recentlyCopiedKey by remember { mutableStateOf<String?>(null) }
    var checkInExpanded by rememberSaveable { mutableStateOf(false) }
    var relativeTimeTick by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    var isStarted by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }

    val roleEntries = remember(uiState.passportSessions) {
        uiState.passportSessions.flatMap { session ->
            session.boundRoles.map { role -> PassportRoleEntry(session, role) }
        }
    }

    val redeemState = uiState.redeemCodeState
    val activeRedeemCodes = remember(redeemState.items, relativeTimeTick) {
        val now = System.currentTimeMillis()
        redeemState.items.filterNot { it.isExpired(now) }
    }
    val redeemDistinctGames = remember(activeRedeemCodes) {
        GameType.entries.filter { game -> activeRedeemCodes.any { it.gameType == game } }
    }
    val activeRedeemFilter = selectedRedeemGameFilter?.takeIf { it in redeemDistinctGames }
    val visibleRedeemCodes = remember(activeRedeemCodes, activeRedeemFilter) {
        if (activeRedeemFilter == null) activeRedeemCodes else activeRedeemCodes.filter { it.gameType == activeRedeemFilter }
    }

    LaunchedEffect(recentlyCopiedKey) {
        if (recentlyCopiedKey != null) {
            delay(2_000L)
            recentlyCopiedKey = null
        }
    }

    LaunchedEffect(roleEntries.isNotEmpty() || activeRedeemCodes.isNotEmpty(), isStarted) {
        while ((roleEntries.isNotEmpty() || activeRedeemCodes.isNotEmpty()) && isStarted) {
            delay(60_000L)
            relativeTimeTick += 1
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> isStarted = true
                Lifecycle.Event.ON_STOP -> isStarted = false
                Lifecycle.Event.ON_RESUME -> {
                    isStarted = true
                    relativeTimeTick += 1
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val signedTodayCount = remember(roleEntries, uiState.checkInStatesByKey) {
        roleEntries.count { uiState.checkInStatesByKey[it.gameCheckInKey]?.status == CheckInStatus.SIGNED }
    }
    val distinctGames = remember(roleEntries) {
        GameType.entries.filter { game -> roleEntries.any { it.role.gameType == game } }
    }
    val activeFilter = selectedGameFilter?.takeIf { it in distinctGames }
    val filteredEntries = remember(roleEntries, activeFilter) {
        if (activeFilter == null) roleEntries else roleEntries.filter { it.role.gameType == activeFilter }
    }

    fun copyRedeemText(label: String, text: String, key: String, successMessage: String) {
        val ok = copyTextToClipboard(context, label, text)
        if (ok) {
            haptics.confirm()
            recentlyCopiedKey = key
            onNotifyMessage(successMessage)
        } else {
            onNotifyMessage("写入剪贴板失败，请重试")
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier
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
            top = contentPadding.calculateTopPadding() + 10.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
            start = 12.dp,
            end = 12.dp
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Section 0 (Adaptive): Active Livestream Redeem Codes — promoted to top ONLY while active codes exist
        if (activeRedeemCodes.isNotEmpty()) {
            item(key = "redeem_codes_header", contentType = "section_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SmallTitle(text = "前瞻兑换码 (${activeRedeemCodes.size})")
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (visibleRedeemCodes.size >= 2) {
                            val copyAllInteraction = remember { MutableInteractionSource() }
                            val copiedAll = recentlyCopiedKey == "copy_all"
                            Text(
                                text = if (copiedAll) "已复制全部" else "复制全部",
                                style = MiuixTheme.textStyles.footnote1,
                                fontWeight = FontWeight.SemiBold,
                                color = if (copiedAll) GachaColors.LuckyGreen else MiuixTheme.colorScheme.primary,
                                modifier = Modifier
                                    .folmePress(copyAllInteraction, PressStyle.Card)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (copiedAll) GachaColors.LuckyGreen.copy(alpha = 0.14f)
                                        else MiuixTheme.colorScheme.secondaryContainer
                                    )
                                    .clickable(interactionSource = copyAllInteraction, indication = null) {
                                        val joined = visibleRedeemCodes.joinToString("\n") { it.code }
                                        copyRedeemText(
                                            label = "前瞻兑换码",
                                            text = joined,
                                            key = "copy_all",
                                            successMessage = "已复制全部 ${visibleRedeemCodes.size} 条兑换码"
                                        )
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                haptics.tap()
                                onRefreshRedeemCodes()
                            },
                            enabled = !redeemState.isLoading
                        ) {
                            Icon(
                                imageVector = AppIcons.Refresh,
                                contentDescription = "刷新前瞻兑换码",
                                tint = if (redeemState.isLoading) {
                                    MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.45f)
                                } else {
                                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                                }
                            )
                        }
                    }
                }
            }

            item(key = "redeem_codes_card", contentType = "redeem_codes_card") {
                LivestreamRedeemCodesCard(
                    codes = visibleRedeemCodes,
                    distinctGames = redeemDistinctGames,
                    activeFilter = activeRedeemFilter,
                    isLoading = redeemState.isLoading,
                    recentlyCopiedKey = recentlyCopiedKey,
                    relativeTimeTick = relativeTimeTick,
                    onSelectFilter = { selectedRedeemGameFilter = it },
                    onCopyCode = { item ->
                        copyRedeemText(
                            label = "${item.gameType.shortName}兑换码",
                            text = item.code,
                            key = item.stableKey,
                            successMessage = "已复制 ${item.gameType.shortName}兑换码：${item.code}"
                        )
                    }
                )
            }
        }

        // Section 1: Real-Time Notes (实时便笺)
        item(key = "daily_notes_header", contentType = "section_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SmallTitle(
                    text = if (roleEntries.isNotEmpty()) "实时便笺 (${roleEntries.size})" else "实时便笺"
                )
                if (roleEntries.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (uiState.isRefreshingAllDailyNotes) {
                            Text(
                                text = "刷新中...",
                                style = MiuixTheme.textStyles.footnote2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                        IconButton(
                            onClick = {
                                haptics.tap()
                                onRefreshAllDailyNotes()
                            },
                            enabled = !uiState.isRefreshingAllDailyNotes
                        ) {
                            Icon(
                                imageVector = AppIcons.Refresh,
                                contentDescription = "刷新全部实时便笺",
                                tint = if (uiState.isRefreshingAllDailyNotes) {
                                    MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.45f)
                                } else {
                                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                                }
                            )
                        }
                    }
                }
            }
        }

        if (roleEntries.isEmpty()) {
            item(key = "daily_notes_empty", contentType = "empty_card") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = if (uiState.passportSessions.isEmpty()) {
                                "尚未登录米游社通行证。前往「同步」页扫码登录后，这里会自动展示原神、崩坏：星穹铁道与绝区零的实时便笺与每日签到。"
                            } else {
                                "当前通行证暂未显示绑定角色，前往「同步」页点击通行证右上角刷新按钮即可重新获取完整角色列表。"
                            },
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        TextButton(
                            text = if (uiState.passportSessions.isEmpty()) "前往扫码登录" else "前往同步页刷新角色",
                            onClick = {
                                haptics.tap()
                                onNavigateToSync()
                            }
                        )
                    }
                }
            }
        } else {
            if (distinctGames.size >= 2) {
                item(key = "daily_notes_filter_row", contentType = "filter_row") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .consumeHorizontalNestedScroll()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HyperPillChip(
                            label = "全部",
                            selected = activeFilter == null,
                            onClick = { selectedGameFilter = null }
                        )
                        distinctGames.forEach { game ->
                            HyperPillChip(
                                label = game.shortName,
                                selected = activeFilter == game,
                                onClick = { selectedGameFilter = game }
                            )
                        }
                    }
                }
            }

            items(
                items = filteredEntries,
                key = { "note_${it.noteKey}" },
                contentType = { "daily_note_card" }
            ) { entry ->
                RoleDailyNoteCard(
                    session = entry.session,
                    role = entry.role,
                    noteState = uiState.dailyNotesByKey[entry.noteKey] ?: RoleDailyNoteState.Idle,
                    relativeTimeTick = relativeTimeTick,
                    onRefresh = { onRefreshSingleDailyNote(entry.session, entry.role) }
                )
            }
        }

        // Section 2: Daily Tools (每日签到可收起/展开 + 平时无前瞻码时的精简检查入口)
        if (roleEntries.isNotEmpty() || activeRedeemCodes.isEmpty()) {
            item(key = "daily_tools_header", contentType = "section_header") {
                Spacer(modifier = Modifier.height(4.dp))
                SmallTitle(text = "日常工具")
            }
        }

        if (roleEntries.isNotEmpty()) {
            item(key = "daily_checkin_card", contentType = "daily_checkin_card") {
                DailyCheckInCard(
                    roleEntries = roleEntries,
                    signedTodayCount = signedTodayCount,
                    statesByKey = uiState.checkInStatesByKey,
                    isCheckingInAll = uiState.isCheckingInAll,
                    expanded = checkInExpanded,
                    onToggleExpanded = { checkInExpanded = !checkInExpanded },
                    onRunAllCheckIns = onRunAllCheckIns,
                    onSignGameBenefit = onRunGameBenefitSign
                )
            }
        }

        if (activeRedeemCodes.isEmpty()) {
            item(key = "redeem_codes_compact_entry", contentType = "redeem_codes_compact_entry") {
                CompactRedeemCodeCheckRow(
                    state = redeemState,
                    onRefresh = onRefreshRedeemCodes
                )
            }
        }

        // Section 3: Multi-Account Management
        item(key = "accounts_section_title", contentType = "section_header") {
            Spacer(modifier = Modifier.height(4.dp))
            SmallTitle(text = "我的账号管理 (${uiState.allAccounts.size})")
        }

        if (uiState.allAccounts.isEmpty()) {
            item(key = "no_accounts_card", contentType = "empty_card") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(16.dp)
                ) {
                    Text(
                        text = "暂无本地账号记录，在底部「同步」获取抽卡数据，或在「关于」导入 UIGF JSON 后会自动显示在这里。",
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }
        } else {
            items(
                items = uiState.allAccounts,
                key = { "${it.gameCode}_${it.uid}" },
                contentType = { "account_card" }
            ) { account ->
                AccountManageCard(
                    account = account,
                    isActive = uiState.selectedGame.code == account.gameCode &&
                        uiState.selectedAccount?.uid == account.uid,
                    onSelect = {
                        onSwitchAccount(GameType.fromCode(account.gameCode), account.uid)
                    },
                    onRename = { renameTarget = account },
                    onDelete = { deleteTarget = account }
                )
            }
        }
    }

    // Dialog: Rename account
    var cachedRenameTarget by remember { mutableStateOf<GachaAccountEntity?>(null) }
    if (renameTarget != null) {
        cachedRenameTarget = renameTarget
    }
    val activeRename = renameTarget ?: cachedRenameTarget
    val renameState = remember(renameTarget?.gameCode, renameTarget?.uid) {
        TextFieldState(initialText = activeRename?.nickname.orEmpty())
    }
    GlassDialog(
        show = renameTarget != null,
        backdrop = backdrop,
        title = "修改账号备注",
        summary = activeRename?.let { "UID ${it.uid}" },
        onDismissRequest = { renameTarget = null }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            GlassTextField(
                state = renameState,
                label = "输入备注名称",
                useLabelAsPlaceholder = true,
                lineLimits = TextFieldLineLimits.SingleLine,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GlassDialogButton(
                    onClick = {
                        haptics.tap()
                        renameTarget = null
                    },
                    role = GlassDialogButtonRole.Normal,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("取消")
                }
                GlassDialogButton(
                    onClick = {
                        haptics.confirm()
                        renameTarget?.let { target ->
                            onRenameAccount(
                                GameType.fromCode(target.gameCode),
                                target.uid,
                                renameState.text.toString()
                            )
                        }
                        renameTarget = null
                    },
                    role = GlassDialogButtonRole.Primary,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("保存")
                }
            }
        }
    }

    // Dialog: Confirm delete account
    var cachedDeleteTarget by remember { mutableStateOf<GachaAccountEntity?>(null) }
    if (deleteTarget != null) {
        cachedDeleteTarget = deleteTarget
    }
    val activeDelete = deleteTarget ?: cachedDeleteTarget
    GlassDialog(
        show = deleteTarget != null,
        backdrop = backdrop,
        title = "删除账号记录",
        summary = activeDelete?.let { target ->
            val game = GameType.fromCode(target.gameCode)
            "确定删除 ${game.displayName} ${target.displayTitle} 的全部本地抽卡记录吗？建议删除前先在「关于」导出 UIGF 备份。"
        },
        onDismissRequest = { deleteTarget = null }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GlassDialogButton(
                onClick = {
                    haptics.tap()
                    deleteTarget = null
                },
                role = GlassDialogButtonRole.Normal,
                modifier = Modifier.weight(1f)
            ) {
                Text("取消")
            }
            GlassDialogButton(
                onClick = {
                    haptics.destructive()
                    deleteTarget?.let { target ->
                        onDeleteAccount(GameType.fromCode(target.gameCode), target.uid)
                    }
                    deleteTarget = null
                },
                role = GlassDialogButtonRole.Destructive,
                modifier = Modifier.weight(1f)
            ) {
                Text("确认删除")
            }
        }
    }
}

@Composable
private fun RoleDailyNoteCard(
    session: SavedPassportSession,
    role: BoundGameRole,
    noteState: RoleDailyNoteState,
    relativeTimeTick: Int,
    onRefresh: () -> Unit
) {
    val haptics = rememberAppHaptics()
    val game = role.gameType
    val accent = GachaColors.gameAccent(game)
    val isLoading = noteState is RoleDailyNoteState.Loading
    val displayNote: RoleDailyNote? = when (noteState) {
        is RoleDailyNoteState.Success -> noteState.note
        is RoleDailyNoteState.Loading -> noteState.previous
        is RoleDailyNoteState.Error -> noteState.previous
        RoleDailyNoteState.Idle -> null
    }
    val errorMessage = (noteState as? RoleDailyNoteState.Error)?.message
    val relativeUpdateText = remember(displayNote?.fetchedAtMillis, noteState, relativeTimeTick) {
        displayNote?.let { "更新于 ${formatRelativeUpdateTime(it.fetchedAtMillis)}" }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(16.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Card header: game badge + role name + update time / server + level + UID + refresh icon
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MiniBadge(text = game.shortName, color = accent)
                        Text(
                            text = role.nickname.ifBlank { "UID ${role.gameUid}" },
                            style = MiuixTheme.textStyles.body1,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (relativeUpdateText != null) {
                            Text(
                                text = relativeUpdateText,
                                fontSize = 11.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                maxLines = 1
                            )
                        }
                    }
                    Text(
                        text = buildString {
                            val regionLabel = role.regionName.ifBlank { session.region.badgeLabel }
                            append(regionLabel)
                            if (role.level > 0) {
                                append(" · Lv.")
                                append(role.level)
                            }
                            append(" · UID ")
                            append(role.gameUid)
                            if (displayNote?.fromWidgetFallback == true) {
                                append(" · 小组件")
                            }
                        },
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = {
                        haptics.tap()
                        onRefresh()
                    },
                    enabled = !isLoading
                ) {
                    Icon(
                        imageVector = AppIcons.Refresh,
                        contentDescription = "刷新 ${role.nickname.ifBlank { role.gameUid }} 实时便笺",
                        tint = if (isLoading) {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.45f)
                        } else {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(12.dp))

            if (isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(if (displayNote != null) 10.dp else 8.dp))
            }

            if (displayNote != null) {
                // Genshin-style two-column daily note layout
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StaminaHighlightTile(
                        note = displayNote,
                        accent = accent,
                        modifier = Modifier.weight(0.38f)
                    )
                    Column(
                        modifier = Modifier.weight(0.62f),
                        verticalArrangement = Arrangement.Top
                    ) {
                        displayNote.metrics.forEachIndexed { index, metric ->
                            DailyNoteMetricItem(
                                metric = metric,
                                accent = accent
                            )
                            if (index < displayNote.metrics.lastIndex) {
                                HorizontalDivider()
                            }
                        }
                    }
                }

                if (errorMessage != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "刷新失败：$errorMessage",
                        style = MiuixTheme.textStyles.footnote2,
                        color = GachaColors.UnluckyCoral
                    )
                }
            } else if (isLoading) {
                Text(
                    text = "正在获取实时便笺...",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            } else if (errorMessage != null) {
                Text(
                    text = errorMessage,
                    style = MiuixTheme.textStyles.body2,
                    color = GachaColors.UnluckyCoral
                )
            } else {
                Text(
                    text = "点击右上角刷新按钮获取实时便笺",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
        }
    }
}

@Composable
private fun StaminaHighlightTile(
    note: RoleDailyNote,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val fallbackColor = if (note.isStaminaFull) GachaColors.NormalAmber else accent
    val context = LocalContext.current
    val iconUrl = staminaIconUrl(note.gameType)
    val iconSizePx = with(LocalDensity.current) { 42.dp.roundToPx().coerceAtLeast(1) }
    var loadSucceeded by remember(iconUrl) { mutableStateOf(false) }
    val imageRequest = remember(context, iconUrl, iconSizePx) {
        ImageRequest.Builder(context)
            .data(iconUrl)
            .size(iconSizePx)
            .crossfade(false)
            .build()
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MiuixTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier.size(44.dp),
            contentAlignment = Alignment.Center
        ) {
            if (!loadSucceeded) {
                Text(
                    text = staminaFallbackBadge(note.gameType),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = fallbackColor,
                    maxLines = 1
                )
            }
            AsyncImage(
                model = imageRequest,
                contentDescription = note.staminaLabel,
                contentScale = ContentScale.Fit,
                onSuccess = { loadSucceeded = true },
                onError = { loadSucceeded = false },
                modifier = Modifier.size(42.dp)
            )
        }

        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = note.staminaLabel,
            style = MiuixTheme.textStyles.footnote2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "${note.currentStamina}/${note.maxStamina}",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1
        )
        Text(
            text = note.recoveryText,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            color = if (note.isStaminaFull) {
                GachaColors.NormalAmber
            } else {
                MiuixTheme.colorScheme.onSurfaceVariantSummary
            },
            textAlign = TextAlign.Center,
            maxLines = 2
        )

        val secondaryLabel = note.secondaryStaminaLabel
        val secondaryValue = note.secondaryStaminaValue
        if (!secondaryLabel.isNullOrBlank() && !secondaryValue.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(accent.copy(alpha = 0.14f))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "$secondaryLabel $secondaryValue",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun staminaIconUrl(game: GameType): String = when (game) {
    GameType.GENSHIN -> "https://gi.yatta.moe/assets/UI/UI_ItemIcon_210.png"
    GameType.STAR_RAIL -> "https://cdn.jsdelivr.net/gh/Mar-7th/StarRailRes@master/icon/item/11.png"
    GameType.ZZZ -> "https://cdn.jsdelivr.net/gh/ZZZure/ZZZ-Plugin@main/resources/note/images/IconStamina.png"
}

private fun staminaFallbackBadge(game: GameType): String = when (game) {
    GameType.GENSHIN -> "树脂"
    GameType.STAR_RAIL -> "开拓"
    GameType.ZZZ -> "电量"
}

@Composable
private fun DailyNoteMetricItem(
    metric: DailyNoteMetricRow,
    accent: Color
) {
    val valueColor = when (metric.tone) {
        DailyNoteItemTone.POSITIVE -> GachaColors.LuckyGreen
        DailyNoteItemTone.WARNING -> GachaColors.NormalAmber
        DailyNoteItemTone.ACCENT -> accent
        DailyNoteItemTone.NORMAL -> MiuixTheme.colorScheme.onSurface
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = metric.label,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = metric.value,
                style = MiuixTheme.textStyles.footnote1,
                fontWeight = FontWeight.SemiBold,
                color = valueColor,
                maxLines = 1
            )
            if (metric.subValue.isNotBlank()) {
                Text(
                    text = metric.subValue,
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1
                )
            }
        }
    }
}

private val NOTE_TIME_HH_MM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val NOTE_DATE_TIME_M_D: DateTimeFormatter = DateTimeFormatter.ofPattern("M月d日 HH:mm")
private val ACCOUNT_SYNC_TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

private fun formatRelativeUpdateTime(fetchedAtMillis: Long): String {
    val nowMillis = System.currentTimeMillis()
    val diffMs = (nowMillis - fetchedAtMillis).coerceAtLeast(0L)
    val minutes = diffMs / 60_000L
    if (minutes < 1L) return "刚刚"
    if (minutes < 60L) return "${minutes}分钟前"

    val zoneId = ZoneId.systemDefault()
    val targetZoned = Instant.ofEpochMilli(fetchedAtMillis).atZone(zoneId)
    val today = LocalDate.now(zoneId)
    val targetDate = LocalDate.from(targetZoned)
    return when {
        targetDate == today -> targetZoned.format(NOTE_TIME_HH_MM)
        targetDate == today.minusDays(1) -> "昨天 ${targetZoned.format(NOTE_TIME_HH_MM)}"
        else -> targetZoned.format(NOTE_DATE_TIME_M_D)
    }
}

@Composable
private fun AccountManageCard(
    account: GachaAccountEntity,
    isActive: Boolean,
    onSelect: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val haptics = rememberAppHaptics()
    val interaction = remember { MutableInteractionSource() }
    val game = GameType.fromCode(account.gameCode)
    val syncTimeText = remember(account.lastSyncTime) {
        if (account.lastSyncTime > 0L) {
            Instant.ofEpochMilli(account.lastSyncTime)
                .atZone(ZoneId.systemDefault())
                .format(ACCOUNT_SYNC_TIME_FORMAT)
        } else {
            "未同步"
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .folmePress(interaction, PressStyle.Card)
            .clickable(interactionSource = interaction, indication = null) {
                haptics.tap()
                onSelect()
            },
        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MiniBadge(text = game.shortName, color = GachaColors.gameAccent(game))
                    if (isActive) {
                        MiniBadge(text = "当前", color = GachaColors.LuckyGreen)
                    }
                    Text(
                        text = account.displayTitle,
                        style = MiuixTheme.textStyles.body1,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = buildString {
                        if (account.region.isNotBlank()) {
                            append(account.region)
                            append(" · ")
                        }
                        append("最近更新：")
                        append(syncTimeText)
                    },
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }

            IconButton(
                onClick = {
                    haptics.tap()
                    onRename()
                }
            ) {
                Icon(
                    imageVector = AppIcons.Edit,
                    contentDescription = "编辑备注",
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
            IconButton(
                onClick = {
                    haptics.tap()
                    onDelete()
                }
            ) {
                Icon(
                    imageVector = AppIcons.DeleteOutline,
                    contentDescription = "删除账号",
                    tint = GachaColors.UnluckyCoral
                )
            }
        }
    }
}

@Composable
private fun DailyCheckInCard(
    roleEntries: List<PassportRoleEntry>,
    signedTodayCount: Int,
    statesByKey: Map<String, CheckInRecordState>,
    isCheckingInAll: Boolean,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onRunAllCheckIns: () -> Unit,
    onSignGameBenefit: (SavedPassportSession, BoundGameRole) -> Unit
) {
    val haptics = rememberAppHaptics()
    val reduceMotion = rememberAnimatorDurationScale() <= 0f
    val headerInteraction = remember { MutableInteractionSource() }

    val allSigned = signedTodayCount >= roleEntries.size && roleEntries.isNotEmpty()
    val hasNeedVerify = roleEntries.any { statesByKey[it.gameCheckInKey]?.status == CheckInStatus.NEED_VERIFY }
    val hasError = roleEntries.any { statesByKey[it.gameCheckInKey]?.status == CheckInStatus.ERROR }
    val summarySubtitle = when {
        isCheckingInAll -> "正在执行游戏福利签到..."
        hasNeedVerify -> "存在待验证角色，点击展开处理"
        hasError -> "部分角色签到失败，点击展开重试"
        allSigned -> "每日 00:05 后自动签到 · 今日已全部完成"
        else -> "每日 00:05 后自动签到 · 点击展开详情"
    }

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

    Card(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .folmePress(headerInteraction, PressStyle.Card)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(interactionSource = headerInteraction, indication = null) {
                        haptics.tick()
                        onToggleExpanded()
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "每日签到",
                            style = MiuixTheme.textStyles.body2,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                        val (badgeText, badgeColor) = when {
                            hasNeedVerify -> "待验证" to GachaColors.NormalAmber
                            allSigned -> "已全签 $signedTodayCount/${roleEntries.size}" to GachaColors.LuckyGreen
                            else -> "$signedTodayCount/${roleEntries.size}" to MiuixTheme.colorScheme.primary
                        }
                        MiniBadge(text = badgeText, color = badgeColor)
                    }
                    Text(
                        text = summarySubtitle,
                        style = MiuixTheme.textStyles.footnote2.tabularNumbers(),
                        color = if (hasNeedVerify || hasError) {
                            GachaColors.NormalAmber
                        } else {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = {
                        haptics.tap()
                        onRunAllCheckIns()
                    },
                    enabled = !isCheckingInAll
                ) {
                    Icon(
                        imageVector = AppIcons.Refresh,
                        contentDescription = "刷新并自动签到",
                        tint = if (isCheckingInAll) {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.45f)
                        } else {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                        }
                    )
                }

                val checkInArrowRotation by animateFloatAsState(
                    targetValue = if (expanded) 180f else 0f,
                    animationSpec = if (reduceMotion) snap() else AppMotionSpecs.ContentSpring,
                    label = "daily_checkin_arrow_rotation"
                )
                Icon(
                    imageVector = AppIcons.ExpandMore,
                    contentDescription = if (expanded) "收起每日签到" else "展开每日签到",
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer { rotationZ = checkInArrowRotation }
                )
            }

            if (isCheckingInAll) {
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandEnter,
                exit = expandExit
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider()
                    roleEntries.forEachIndexed { index, entry ->
                        val state = statesByKey[entry.gameCheckInKey]
                        val game = entry.role.gameType
                        val roleTitle = entry.role.nickname.ifBlank { "UID ${entry.role.gameUid}" }
                        val subtitle = buildString {
                            val regionLabel = entry.role.regionName.ifBlank { entry.session.region.badgeLabel }
                            when {
                                state?.isRunning == true -> append("正在签到...")
                                state?.status == CheckInStatus.SIGNED -> {
                                    if (state.totalSignDays > 0) append("本月已签 ${state.totalSignDays} 天")
                                    if (state.todayAwardText.isNotBlank()) {
                                        if (isNotEmpty()) append(" · ")
                                        append(state.todayAwardText)
                                    }
                                    if (isEmpty()) append("今日已签到")
                                }
                                state != null && state.message.isNotBlank() -> append(state.message)
                                state?.status == CheckInStatus.NOT_SIGNED -> {
                                    append(regionLabel)
                                    if (state.todayAwardText.isNotBlank()) {
                                        append(" · 今日：")
                                        append(state.todayAwardText)
                                    } else {
                                        append(" · 待签到")
                                    }
                                }
                                else -> {
                                    append(regionLabel)
                                    append(" · UID ")
                                    append(entry.role.gameUid)
                                }
                            }
                        }
                        CheckInRowItem(
                            badgeText = game.shortName,
                            badgeColor = GachaColors.gameAccent(game),
                            title = roleTitle,
                            subtitle = subtitle,
                            state = state,
                            disableAction = isCheckingInAll,
                            onAction = { onSignGameBenefit(entry.session, entry.role) }
                        )
                        if (index < roleEntries.lastIndex) {
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckInRowItem(
    badgeText: String,
    badgeColor: Color,
    title: String,
    subtitle: String,
    state: CheckInRecordState?,
    disableAction: Boolean,
    onAction: () -> Unit
) {
    val haptics = rememberAppHaptics()
    val isSigned = state?.status == CheckInStatus.SIGNED
    val isRunning = state?.isRunning == true
    val isNeedVerify = state?.status == CheckInStatus.NEED_VERIFY
    val isError = state?.status == CheckInStatus.ERROR || isNeedVerify

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MiniBadge(text = badgeText, color = badgeColor)
                Text(
                    text = title,
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = subtitle,
                style = MiuixTheme.textStyles.footnote2,
                color = if (isError) GachaColors.NormalAmber else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (isSigned) {
            MiniBadge(text = "已签到", color = GachaColors.LuckyGreen)
        } else {
            val actionEnabled = !isRunning && !disableAction
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (isNeedVerify && !isRunning) {
                    MiniBadge(text = "待验证", color = GachaColors.NormalAmber)
                }
                IconButton(
                    onClick = {
                        haptics.tap()
                        onAction()
                    },
                    enabled = actionEnabled
                ) {
                    Icon(
                        imageVector = AppIcons.Refresh,
                        contentDescription = if (isNeedVerify) "验证并重试签到 $title" else "签到 $title",
                        tint = when {
                            !actionEnabled -> MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.45f)
                            isNeedVerify -> GachaColors.NormalAmber
                            else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun LivestreamRedeemCodesCard(
    codes: List<RedeemCodeItem>,
    distinctGames: List<GameType>,
    activeFilter: GameType?,
    isLoading: Boolean,
    recentlyCopiedKey: String?,
    relativeTimeTick: Int,
    onSelectFilter: (GameType?) -> Unit,
    onCopyCode: (RedeemCodeItem) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(16.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            if (distinctGames.size >= 2) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .consumeHorizontalNestedScroll()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HyperPillChip(
                        label = "全部",
                        selected = activeFilter == null,
                        onClick = { onSelectFilter(null) }
                    )
                    distinctGames.forEach { game ->
                        HyperPillChip(
                            label = game.shortName,
                            selected = activeFilter == game,
                            onClick = { onSelectFilter(game) }
                        )
                    }
                }
            }

            codes.forEachIndexed { index, item ->
                RedeemCodeRowItem(
                    item = item,
                    copied = recentlyCopiedKey == item.stableKey,
                    relativeTimeTick = relativeTimeTick,
                    onCopy = { onCopyCode(item) }
                )
                if (index < codes.lastIndex) {
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun RedeemCodeRowItem(
    item: RedeemCodeItem,
    copied: Boolean,
    relativeTimeTick: Int,
    onCopy: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val game = item.gameType
    val accent = GachaColors.gameAccent(game)
    val (expiryLabel, isUrgent) = remember(item.expiresAtMillis, item.isDateOnly, relativeTimeTick) {
        formatRedeemExpiry(item.expiresAtMillis, item.isDateOnly)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MiniBadge(text = game.shortName, color = accent)
                Text(
                    text = item.code,
                    style = MiuixTheme.textStyles.body1.copy(fontFamily = FontFamily.Monospace).tabularNumbers(),
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            val metaText = remember(item.reward, expiryLabel) {
                if (item.reward.isNotBlank()) "${item.reward} · $expiryLabel" else expiryLabel
            }
            Text(
                text = metaText,
                style = MiuixTheme.textStyles.footnote2.tabularNumbers(),
                color = if (isUrgent) GachaColors.NormalAmber else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            modifier = Modifier
                .folmePress(interaction, PressStyle.Card)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (copied) GachaColors.LuckyGreen.copy(alpha = 0.16f)
                    else accent.copy(alpha = 0.14f)
                )
                .clickable(interactionSource = interaction, indication = null, onClick = onCopy)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = if (copied) AppIcons.CheckCircle else AppIcons.ContentCopy,
                contentDescription = if (copied) "已复制" else "复制兑换码 ${item.code}",
                tint = if (copied) GachaColors.LuckyGreen else accent,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = if (copied) "已复制" else "复制",
                style = MiuixTheme.textStyles.footnote1,
                fontWeight = FontWeight.SemiBold,
                color = if (copied) GachaColors.LuckyGreen else accent,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun CompactRedeemCodeCheckRow(
    state: RedeemCodeFeedState,
    onRefresh: () -> Unit
) {
    val haptics = rememberAppHaptics()
    val interaction = remember { MutableInteractionSource() }
    val subtitle = when {
        state.isLoading -> "正在检查三游前瞻兑换码..."
        !state.errorMessage.isNullOrBlank() -> "检查失败，点击重试"
        else -> "当前暂无有效前瞻码，有新前瞻时自动置顶"
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .folmePress(interaction, PressStyle.Card)
            .clickable(
                enabled = !state.isLoading,
                interactionSource = interaction,
                indication = null
            ) {
                haptics.tap()
                onRefresh()
            },
        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "前瞻兑换码",
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Text(
                    text = subtitle,
                    style = MiuixTheme.textStyles.footnote2,
                    color = if (!state.errorMessage.isNullOrBlank() && !state.isLoading) {
                        GachaColors.NormalAmber
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = {
                    haptics.tap()
                    onRefresh()
                },
                enabled = !state.isLoading
            ) {
                Icon(
                    imageVector = AppIcons.Refresh,
                    contentDescription = "检查前瞻兑换码",
                    tint = if (state.isLoading) {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.45f)
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    }
                )
            }
        }
    }
}

private fun copyTextToClipboard(context: Context, label: String, text: String): Boolean {
    return try {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return false
        manager.setPrimaryClip(ClipData.newPlainText(label, text))
        true
    } catch (_: Exception) {
        false
    }
}

private val REDEEM_DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("M月d日")
private val REDEEM_DATETIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("M月d日 HH:mm")
private val BEIJING_ZONE_ID: ZoneId = ZoneId.of("Asia/Shanghai")

private fun formatRedeemExpiry(
    expiresAtMillis: Long,
    isDateOnly: Boolean,
    nowMillis: Long = System.currentTimeMillis()
): Pair<String, Boolean> {
    val remainMs = (expiresAtMillis - nowMillis).coerceAtLeast(0L)
    val totalMinutes = remainMs / 60_000L
    val totalHours = totalMinutes / 60L
    val isUrgent = remainMs < 24L * 60L * 60L * 1000L
    val label = when {
        totalMinutes < 60L -> "剩 ${totalMinutes.coerceAtLeast(1L)} 分钟"
        totalHours < 24L -> {
            val mins = totalMinutes % 60L
            if (mins > 0L) "剩 ${totalHours} 小时 ${mins} 分" else "剩 ${totalHours} 小时"
        }
        totalHours < 72L -> {
            val days = totalHours / 24L
            val hrs = totalHours % 24L
            if (hrs > 0L) "剩 ${days} 天 ${hrs} 小时" else "剩 ${days} 天"
        }
        else -> {
            val zoned = Instant.ofEpochMilli(expiresAtMillis).atZone(BEIJING_ZONE_ID)
            val formatter = if (isDateOnly) REDEEM_DATE_FORMAT else REDEEM_DATETIME_FORMAT
            "${zoned.format(formatter)} 截止"
        }
    }
    return label to isUrgent
}


