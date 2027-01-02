package com.hoyogacha.app.ui.screens

import android.Manifest
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import com.hoyogacha.app.ui.components.AppIcons
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hoyogacha.app.data.local.BoundGameRole
import com.hoyogacha.app.data.local.SavedPassportSession
import com.hoyogacha.app.data.remote.CloudGameTarget
import com.hoyogacha.app.model.GameType
import com.hoyogacha.app.ui.MainUiState
import com.hoyogacha.app.ui.components.CloudGameWebViewDialog
import com.hoyogacha.app.ui.components.MiniBadge
import com.hoyogacha.app.ui.components.QrCodeTools
import com.hoyogacha.app.ui.components.rememberAppHaptics
import com.hoyogacha.app.ui.components.scrollBoundaryHaptics
import com.hoyogacha.app.ui.theme.GachaColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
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
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

private const val SYNC_PASSPORT_HEADER_ITEMS = 2 // passport_section_title + passport_login_card
private const val SYNC_CLOUD_SECTION_ITEMS = 2   // cloud_section_title + cloud_game_card

@Composable
fun SyncScreen(
    uiState: MainUiState,
    backdrop: Backdrop,
    contentPadding: PaddingValues,
    listState: LazyListState = rememberLazyListState(),
    scrollBehavior: ScrollBehavior? = null,
    onStartCnQrLogin: () -> Unit,
    onCancelQrLogin: () -> Unit,
    onRefreshPassportRoles: (SavedPassportSession) -> Unit,
    onRemovePassportSession: (String) -> Unit,
    onRemoveBoundRole: (String, BoundGameRole) -> Unit,
    onSyncBoundRole: (SavedPassportSession, BoundGameRole) -> Unit,
    onSyncAllBoundRoles: (SavedPassportSession) -> Unit,
    onStartCloudCapturedSync: (String, String) -> Unit,
    onNotifyMessage: (String) -> Unit,
    onUrlInputChange: (String) -> Unit,
    onFullSyncToggle: (Boolean) -> Unit,
    onStartSync: () -> Unit,
    onCancelSync: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val haptics = rememberAppHaptics()
    val scope = rememberCoroutineScope()
    var showGuideDialog by remember { mutableStateOf(false) }
    var activeCloudTarget by remember { mutableStateOf<CloudGameTarget?>(null) }
    var rolePendingRemove by remember { mutableStateOf<Pair<String, BoundGameRole>?>(null) }
    var sessionPendingLogout by remember { mutableStateOf<SavedPassportSession?>(null) }
    var pendingSaveQrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isSavingQr by remember { mutableStateOf(false) }

    // Clear stale pending bitmap whenever the QR dialog closes or the QR URL rotates
    LaunchedEffect(uiState.qrLoginState.visible, uiState.qrLoginState.qrUrl) {
        pendingSaveQrBitmap = null
    }

    fun saveQrAndOpenMiyoushe(bitmap: Bitmap) {
        if (isSavingQr) return
        scope.launch {
            isSavingQr = true
            try {
                val saved = withContext(Dispatchers.IO) {
                    QrCodeTools.saveQrBitmapToGallery(context, bitmap)
                }
                if (saved) {
                    val opened = QrCodeTools.launchMiyousheApp(context)
                    if (opened) {
                        onNotifyMessage("二维码已保存至相册，请在米游社「扫一扫 → 相册」识别并确认")
                    } else {
                        onNotifyMessage("二维码已保存至相册，请打开米游社扫一扫识别")
                    }
                } else {
                    onNotifyMessage("保存二维码失败，请手动截屏后在米游社识别")
                }
            } finally {
                isSavingQr = false
            }
        }
    }

    val legacyStoragePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val bmp = pendingSaveQrBitmap
        pendingSaveQrBitmap = null
        if (granted && bmp != null && uiState.qrLoginState.visible) {
            saveQrAndOpenMiyoushe(bmp)
        } else if (!granted) {
            onNotifyMessage("未授予存储权限，请手动截屏后在米游社「扫一扫 → 相册」识别")
        }
    }

    // Bring top SyncProgressBox into view whenever a sync starts from lower cards (Cloud / URL)
    LaunchedEffect(uiState.isSyncing) {
        if (uiState.isSyncing && listState.firstVisibleItemIndex > 1) {
            listState.animateScrollToItem(1)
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
        // =====================================================================
        // Section 1: 米游社 (国服) 扫码登录
        // =====================================================================
        item(key = "passport_section_title") {
            SmallTitle(text = "米游社扫码登录（国服）")
        }

        item(key = "passport_login_card") {
            Card(modifier = Modifier.fillMaxWidth()) {
                ArrowPreference(
                    title = if (uiState.passportSessions.isEmpty()) "米游社扫码登录" else "添加其他米游社账号",
                    summary = "本地加密保存；支持原神/绝区零一键同步（含绝区零开服 S 级统计）、三游实时便笺与签到",
                    startAction = {
                        Box(
                            modifier = Modifier
                                .padding(end = 12.dp)
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(GachaColors.HyperBlue.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = AppIcons.QrCode2,
                                contentDescription = null,
                                tint = GachaColors.HyperBlue,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    },
                    endActions = {
                        Text(
                            text = "扫码",
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.primary
                        )
                    },
                    enabled = !uiState.isSyncing,
                    onClick = {
                        haptics.tap()
                        onStartCnQrLogin()
                    }
                )

                if (uiState.isSyncing) {
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    Box(modifier = Modifier.padding(16.dp)) {
                        SyncProgressBox(
                            uiState = uiState,
                            onCancelSync = onCancelSync
                        )
                    }
                }
            }
        }

        if (uiState.passportSessions.isNotEmpty()) {
            items(
                items = uiState.passportSessions,
                key = { "passport_${it.sessionKey}" }
            ) { session ->
                PassportSessionCard(
                    session = session,
                    isSyncing = uiState.isSyncing,
                    isRefreshingRoles = uiState.isRefreshingPassportRoles,
                    onRefreshRoles = { onRefreshPassportRoles(session) },
                    onLogout = { sessionPendingLogout = session },
                    onSyncRole = { role -> onSyncBoundRole(session, role) },
                    onUseCloudSyncForRole = { target -> activeCloudTarget = target },
                    onUseUrlSyncForRole = { role ->
                        scope.launch {
                            val urlSectionIndex = listState.layoutInfo.visibleItemsInfo
                                .firstOrNull { it.key == "sync_section_title" }
                                ?.index
                                ?: (SYNC_PASSPORT_HEADER_ITEMS + uiState.passportSessions.size + SYNC_CLOUD_SECTION_ITEMS)
                            listState.animateScrollToItem(urlSectionIndex)
                        }
                        onNotifyMessage(
                            "${role.gameType.displayName}国服受米游社接口限制，请在此粘贴游戏内抽卡链接同步"
                        )
                    },
                    onRemoveRole = { role -> rolePendingRemove = session.sessionKey to role },
                    onSyncAll = { onSyncAllBoundRoles(session) }
                )
            }
        }

        // =====================================================================
        // Section 2: 云游戏自动抓取（官服 · 免权限）
        // =====================================================================
        item(key = "cloud_section_title") {
            SmallTitle(text = "云游戏一键抓取（官服 · 免权限）")
        }

        item(key = "cloud_game_card") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "免 Root、免装游戏本体，内置打开官方网页版云游戏并进入抽卡历史页即可自动抓链同步（仅官服；绝区零国服请用上方米游社一键同步）。",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TextButton(
                            text = "云·星穹铁道",
                            onClick = {
                                haptics.tap()
                                activeCloudTarget = CloudGameTarget.STAR_RAIL
                            },
                            enabled = !uiState.isSyncing,
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "云·原神",
                            onClick = {
                                haptics.tap()
                                activeCloudTarget = CloudGameTarget.GENSHIN
                            },
                            enabled = !uiState.isSyncing,
                            colors = ButtonDefaults.textButtonColors(),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // =====================================================================
        // Section 3: 手动 URL 拉取（保留作为 B服 / 千星奇域 / 兜底方案）
        // =====================================================================
        item(key = "sync_section_title") {
            SmallTitle(text = "通过抽卡链接 URL 拉取（支持 B服 / 全区服）")
        }

        item(key = "url_input_card") {
            Card(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "自动识别原神（含千星奇域）、崩坏：星穹铁道与绝区零，支持国服（官服/B服）与国际服全部卡池。",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )

                    GlassTextField(
                        value = uiState.urlInput,
                        onValueChange = onUrlInputChange,
                        label = "粘贴包含 authkey 的抽卡记录链接 (https://...)",
                        enabled = !uiState.isSyncing,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )

                    when {
                        uiState.parsedUrlPreview != null -> {
                            val preview = uiState.parsedUrlPreview
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(GachaColors.LuckyGreen.copy(alpha = 0.14f))
                                    .padding(horizontal = 12.dp, vertical = 9.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = AppIcons.CheckCircle,
                                        contentDescription = null,
                                        tint = GachaColors.LuckyGreen,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "已识别：${preview.game.displayName} · ${preview.serverLabel}",
                                        style = MiuixTheme.textStyles.footnote1,
                                        fontWeight = FontWeight.SemiBold,
                                        color = GachaColors.LuckyGreen
                                    )
                                }
                            }
                        }

                        uiState.urlPreviewError != null -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(GachaColors.UnluckyCoral.copy(alpha = 0.12f))
                                    .padding(horizontal = 12.dp, vertical = 9.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = AppIcons.ErrorOutline,
                                        contentDescription = null,
                                        tint = GachaColors.UnluckyCoral,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = uiState.urlPreviewError,
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = GachaColors.UnluckyCoral
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TextButton(
                            text = "粘贴剪贴板",
                            onClick = {
                                haptics.tap()
                                scope.launch {
                                    val clip = clipboard.getClipEntry()?.clipData
                                    val text = if (clip != null && clip.itemCount > 0) {
                                        clip.getItemAt(0).text?.toString().orEmpty()
                                    } else {
                                        ""
                                    }
                                    if (text.isNotBlank()) {
                                        onUrlInputChange(text)
                                    } else {
                                        onNotifyMessage("剪贴板为空或不包含文本链接")
                                    }
                                }
                            },
                            enabled = !uiState.isSyncing,
                            colors = ButtonDefaults.textButtonColors(),
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            text = "清空",
                            onClick = {
                                haptics.tap()
                                onUrlInputChange("")
                            },
                            enabled = !uiState.isSyncing && uiState.urlInput.isNotEmpty(),
                            colors = ButtonDefaults.textButtonColors(),
                            modifier = Modifier.weight(0.6f)
                        )
                    }

                    TextButton(
                        text = if (uiState.isSyncing) "同步进行中..." else "通过链接拉取并保存记录",
                        onClick = {
                            haptics.confirm()
                            onStartSync()
                        },
                        enabled = !uiState.isSyncing && uiState.parsedUrlPreview != null,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        item(key = "sync_options_title") {
            SmallTitle(text = "拉取选项与帮助")
        }

        item(key = "sync_options_card") {
            Card(modifier = Modifier.fillMaxWidth()) {
                SwitchPreference(
                    title = "全量重新拉取",
                    summary = "关闭时自动增量合并，遇到本地已有记录即停止",
                    checked = uiState.fullSyncMode,
                    onCheckedChange = onFullSyncToggle,
                    enabled = !uiState.isSyncing
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = "如何获取抽卡历史链接（URL）",
                    summary = "查看原神、星铁、绝区零的链接提取方法",
                    onClick = {
                        haptics.tap()
                        showGuideDialog = true
                    }
                )
            }
        }
    }

    // === Dialog 1: 米游社扫码登录 ===
    val qrState = uiState.qrLoginState
    val qrRenderResult by produceState<Pair<Boolean, Bitmap?>>(
        initialValue = false to null,
        key1 = qrState.qrUrl
    ) {
        if (qrState.qrUrl.isBlank()) {
            value = false to null
        } else {
            value = false to null
            val bmp = withContext(Dispatchers.Default) {
                QrCodeTools.generateQrBitmap(qrState.qrUrl, 520)
            }
            value = true to bmp
        }
    }
    GlassDialog(
        show = qrState.visible,
        backdrop = backdrop,
        title = "米游社扫码登录（国服）",
        summary = "登录态仅加密保存在本地，不上传任何服务器。",
        onDismissRequest = onCancelQrLogin
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 380.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val (qrRenderFinished, readyQrBitmap) = qrRenderResult
            val effectiveQrError = qrState.errorText
                ?: if (qrState.qrUrl.isNotBlank() && qrRenderFinished && readyQrBitmap == null) {
                    "二维码图像生成失败，请刷新重试。"
                } else {
                    null
                }
            when {
                qrState.isLoading || (effectiveQrError == null && qrState.qrUrl.isNotBlank() && !qrRenderFinished) -> {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        text = if (qrState.isLoading) qrState.statusText else "正在生成登录二维码...",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    GlassDialogButton(
                        onClick = {
                            haptics.tap()
                            onCancelQrLogin()
                        },
                        role = GlassDialogButtonRole.Normal,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("取消")
                    }
                }

                effectiveQrError != null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(GachaColors.UnluckyCoral.copy(alpha = 0.12f))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = effectiveQrError,
                            style = MiuixTheme.textStyles.body2,
                            color = GachaColors.UnluckyCoral
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        GlassDialogButton(
                            onClick = {
                                haptics.tap()
                                onCancelQrLogin()
                            },
                            role = GlassDialogButtonRole.Normal,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("关闭")
                        }
                        GlassDialogButton(
                            onClick = {
                                haptics.tap()
                                onStartCnQrLogin()
                            },
                            role = GlassDialogButtonRole.Primary,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("刷新二维码")
                        }
                    }
                }

                readyQrBitmap != null -> {
                    Box(
                        modifier = Modifier
                            .size(216.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White)
                            .padding(10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = readyQrBitmap.asImageBitmap(),
                            contentDescription = "米游社登录二维码",
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Text(
                        text = qrState.statusText,
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = if (qrState.isScanned) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (qrState.isScanned) GachaColors.LuckyGreen else MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )

                    GlassDialogButton(
                        onClick = {
                            if (isSavingQr) return@GlassDialogButton
                            haptics.confirm()
                            if (QrCodeTools.needsLegacyStoragePermission(context)) {
                                pendingSaveQrBitmap = readyQrBitmap
                                legacyStoragePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                            } else {
                                saveQrAndOpenMiyoushe(readyQrBitmap)
                            }
                        },
                        enabled = !isSavingQr,
                        role = GlassDialogButtonRole.Primary,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (isSavingQr) "正在保存..." else "保存二维码并打开米游社")
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        GlassDialogButton(
                            onClick = {
                                haptics.tap()
                                onCancelQrLogin()
                            },
                            role = GlassDialogButtonRole.Normal,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("取消")
                        }
                        GlassDialogButton(
                            onClick = {
                                haptics.tap()
                                onStartCnQrLogin()
                            },
                            role = GlassDialogButtonRole.Normal,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("刷新二维码")
                        }
                    }
                }

                else -> {
                    Icon(
                        imageVector = AppIcons.QrCode2,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.size(64.dp)
                    )
                }
            }
        }
    }

    // === Dialog 2: URL Guide ===
    GlassDialog(
        show = showGuideDialog,
        backdrop = backdrop,
        title = "如何获取抽卡历史链接",
        summary = "本应用仅在本地处理数据，不会上传 authkey 或抽卡记录。",
        onDismissRequest = { showGuideDialog = false }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "1. 打开原神 / 崩坏：星穹铁道 / 绝区零，进入祈愿/跃迁/调频页面并点击「历史记录」，翻 1~2 页确保刷新。",
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurface
            )
            Text(
                text = "2. PC 端可使用 PowerShell 提取脚本读取游戏网页缓存（webCaches/Cache_Data/data_2），一键复制含 authkey 的链接发送到手机。",
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurface
            )
            Text(
                text = "3. 手机端也可通过抓包工具抓取 getGachaLog 接口请求 URL 并粘贴到输入框。",
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurface
            )
            Text(
                text = "提示：原神与绝区零国服推荐直接使用「米游社扫码登录」；崩坏：星穹铁道官服推荐使用「云·星穹铁道一键抓取」（免安装游戏与权限）；B服与国际服请使用抽卡历史链接（URL）同步。",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(6.dp))
            GlassDialogButton(
                onClick = {
                    haptics.tap()
                    showGuideDialog = false
                },
                role = GlassDialogButtonRole.Primary,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("我知道了")
            }
        }
    }

    val cloudTarget = activeCloudTarget
    if (cloudTarget != null) {
        CloudGameWebViewDialog(
            target = cloudTarget,
            onDismiss = { activeCloudTarget = null },
            onUrlCaptured = { capturedUrl ->
                activeCloudTarget = null
                onStartCloudCapturedSync(capturedUrl, cloudTarget.title)
            }
        )
    }

    // === Dialog 3: 移除不玩的绑定角色确认 ===
    var cachedRemoveTarget by remember { mutableStateOf<Pair<String, BoundGameRole>?>(null) }
    if (rolePendingRemove != null) {
        cachedRemoveTarget = rolePendingRemove
    }
    val displayRemove = rolePendingRemove ?: cachedRemoveTarget
    GlassDialog(
        show = rolePendingRemove != null,
        backdrop = backdrop,
        title = "移除绑定角色",
        summary = "移除后该角色将不再显示在同步列表及「我的」每日签到与实时便笺中；误移除可点击通行证右上角刷新按钮恢复，已保存的本地抽卡记录不受影响。",
        onDismissRequest = { rolePendingRemove = null }
    ) {
        if (displayRemove != null) {
            val (sessionKey, role) = displayRemove
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "${role.gameType.displayName} · ${role.displayName}",
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GlassDialogButton(
                        onClick = {
                            haptics.tap()
                            rolePendingRemove = null
                        },
                        role = GlassDialogButtonRole.Normal,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("取消")
                    }
                    GlassDialogButton(
                        onClick = {
                            haptics.destructive()
                            rolePendingRemove = null
                            onRemoveBoundRole(sessionKey, role)
                        },
                        role = GlassDialogButtonRole.Destructive,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("确认移除")
                    }
                }
            }
        }
    }

    // === Dialog 4: 退出米游社通行证确认 ===
    var cachedLogoutTarget by remember { mutableStateOf<SavedPassportSession?>(null) }
    if (sessionPendingLogout != null) {
        cachedLogoutTarget = sessionPendingLogout
    }
    val displayLogout = sessionPendingLogout ?: cachedLogoutTarget
    GlassDialog(
        show = sessionPendingLogout != null,
        backdrop = backdrop,
        title = "退出米游社通行证",
        summary = displayLogout?.let {
            "退出后将清除本地加密保存的 ${it.displayTitle} 登录凭证，以及对应的实时便笺与每日签到缓存；已保存的本地抽卡记录不受影响。"
        },
        onDismissRequest = { sessionPendingLogout = null }
    ) {
        if (displayLogout != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlassDialogButton(
                    onClick = {
                        haptics.tap()
                        sessionPendingLogout = null
                    },
                    role = GlassDialogButtonRole.Normal,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("取消")
                }
                GlassDialogButton(
                    onClick = {
                        haptics.destructive()
                        sessionPendingLogout = null
                        onRemovePassportSession(displayLogout.sessionKey)
                    },
                    role = GlassDialogButtonRole.Destructive,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("确认退出")
                }
            }
        }
    }
}

@Composable
private fun SyncProgressBox(
    uiState: MainUiState,
    onCancelSync: () -> Unit
) {
    val haptics = rememberAppHaptics()
    val progress = uiState.syncProgress
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MiuixTheme.colorScheme.secondaryContainer)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = progress?.statusText ?: "正在连接米哈游服务器...",
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface
        )
        if (progress != null && progress.totalBanners > 0) {
            LinearProgressIndicator(
                progress = (progress.currentBannerIndex.toFloat() / progress.totalBanners.toFloat())
                    .coerceIn(0f, 1f),
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = "进度 ${progress.currentBannerIndex}/${progress.totalBanners} · 已拉取 ${progress.totalFetched} 条",
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        TextButton(
            text = "取消同步",
            onClick = {
                haptics.tap()
                onCancelSync()
            },
            colors = ButtonDefaults.textButtonColors(),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun PassportSessionCard(
    session: SavedPassportSession,
    isSyncing: Boolean,
    isRefreshingRoles: Boolean,
    onRefreshRoles: () -> Unit,
    onLogout: () -> Unit,
    onSyncRole: (BoundGameRole) -> Unit,
    onUseCloudSyncForRole: (CloudGameTarget) -> Unit,
    onUseUrlSyncForRole: (BoundGameRole) -> Unit,
    onRemoveRole: (BoundGameRole) -> Unit,
    onSyncAll: () -> Unit
) {
    val haptics = rememberAppHaptics()
    val regionColor = GachaColors.HyperBlue

    Card(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MiniBadge(text = session.region.badgeLabel, color = regionColor)
                        MiniBadge(text = "已保存本地", color = GachaColors.LuckyGreen)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = session.displayTitle,
                        style = MiuixTheme.textStyles.body1,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (isRefreshingRoles) {
                    Text(
                        text = "刷新中...",
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
                IconButton(
                    onClick = {
                        haptics.tap()
                        onRefreshRoles()
                    },
                    enabled = !isSyncing && !isRefreshingRoles
                ) {
                    Icon(
                        imageVector = AppIcons.Refresh,
                        contentDescription = "刷新绑定角色",
                        tint = if (isRefreshingRoles || isSyncing) {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.45f)
                        } else {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                        }
                    )
                }
                IconButton(
                    onClick = {
                        haptics.tap()
                        onLogout()
                    },
                    enabled = !isSyncing
                ) {
                    Icon(
                        imageVector = AppIcons.Logout,
                        contentDescription = "退出并清除凭证",
                        tint = GachaColors.UnluckyCoral
                    )
                }
            }

            if (session.boundRoles.isEmpty()) {
                Text(
                    text = "暂未显示绑定角色，点击右上角刷新按钮即可重新获取米游社完整角色列表。",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            } else {
                HorizontalDivider()
                val syncableRoles = remember(session.boundRoles, session.region) {
                    session.boundRoles.filter { it.supportsDirectPassportSync(session.region) }
                }
                session.boundRoles.forEach { role ->
                    val supportsDirectSync = role.supportsDirectPassportSync(session.region)
                    val canUseCloudSync = !supportsDirectSync && role.gameType == GameType.STAR_RAIL
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                MiniBadge(
                                    text = role.gameType.shortName,
                                    color = GachaColors.gameAccent(role.gameType)
                                )
                                Text(
                                    text = role.nickname.ifBlank { "UID ${role.gameUid}" },
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = buildString {
                                    append("UID ").append(role.gameUid)
                                    if (role.regionName.isNotBlank()) {
                                        append(" · ").append(role.regionName)
                                    }
                                    if (role.level > 0) {
                                        append(" · Lv.").append(role.level)
                                    }
                                    if (!supportsDirectSync) {
                                        append(if (canUseCloudSync) " · 支持云游戏同步" else " · 需链接同步")
                                    }
                                },
                                style = MiuixTheme.textStyles.footnote2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }

                        when {
                            supportsDirectSync -> {
                                TextButton(
                                    text = "一键同步",
                                    onClick = {
                                        haptics.confirm()
                                        onSyncRole(role)
                                    },
                                    enabled = !isSyncing,
                                    colors = ButtonDefaults.textButtonColors()
                                )
                            }

                            canUseCloudSync -> {
                                TextButton(
                                    text = "云游戏同步",
                                    onClick = {
                                        haptics.tap()
                                        onUseCloudSyncForRole(CloudGameTarget.STAR_RAIL)
                                    },
                                    enabled = !isSyncing,
                                    colors = ButtonDefaults.textButtonColors()
                                )
                            }

                            else -> {
                                TextButton(
                                    text = "链接同步",
                                    onClick = {
                                        haptics.tap()
                                        onUseUrlSyncForRole(role)
                                    },
                                    enabled = !isSyncing,
                                    colors = ButtonDefaults.textButtonColors()
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                haptics.tap()
                                onRemoveRole(role)
                            },
                            enabled = !isSyncing
                        ) {
                            Icon(
                                imageVector = AppIcons.DeleteOutline,
                                contentDescription = "移除该角色",
                                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }

                if (syncableRoles.size > 1) {
                    TextButton(
                        text = "一键同步全部 ${syncableRoles.size} 个可用角色",
                        onClick = {
                            haptics.confirm()
                            onSyncAll()
                        },
                        enabled = !isSyncing,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}
