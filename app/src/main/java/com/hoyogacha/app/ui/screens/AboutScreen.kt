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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hoyogacha.app.BuildConfig
import com.hoyogacha.app.data.remote.AppUpdateDownloadState
import com.hoyogacha.app.data.remote.AppUpdateInfo
import com.hoyogacha.app.data.remote.AppUpdateState
import com.hoyogacha.app.domain.UigfExportVersion
import com.hoyogacha.app.ui.MainUiState
import com.hoyogacha.app.ui.components.AppMotionSpecs
import com.hoyogacha.app.ui.components.rememberAnimatorDurationScale
import com.hoyogacha.app.ui.components.rememberAppHaptics
import com.hoyogacha.app.ui.components.scrollBoundaryHaptics
import com.hoyogacha.app.ui.components.tabularNumbers
import com.hoyogacha.app.ui.theme.GachaColors
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import java.util.Locale

@Composable
fun AboutScreen(
    uiState: MainUiState,
    backdrop: Backdrop,
    contentPadding: PaddingValues,
    listState: LazyListState = rememberLazyListState(),
    scrollBehavior: ScrollBehavior? = null,
    onUigfExportVersionChange: (UigfExportVersion) -> Unit,
    onRequestImportJson: () -> Unit,
    onRequestExportCurrentJson: () -> Unit,
    onRequestExportAllJson: () -> Unit,
    onRefreshIconCatalog: () -> Unit,
    onLoadDemoData: () -> Unit,
    onCheckForUpdate: () -> Unit,
    onForceCheckForUpdate: () -> Unit = onCheckForUpdate,
    onOpenUpdateDialog: () -> Unit,
    onDismissUpdateDialog: () -> Unit,
    onDismissUpdateForVersion: (String) -> Unit = { onDismissUpdateDialog() },
    onStartUpdateDownload: (AppUpdateInfo) -> Unit = {},
    onCancelUpdateDownload: () -> Unit = {},
    onInstallUpdateApk: (String) -> Unit = {},
    onNotifyMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val uriHandler = LocalUriHandler.current
    val haptics = rememberAppHaptics()
    var showAboutDialog by remember { mutableStateOf(false) }

    fun safeOpenUri(url: String): Boolean {
        return runCatching { uriHandler.openUri(url) }
            .onFailure { onNotifyMessage("未找到可用的浏览器应用，请检查系统浏览器设置") }
            .isSuccess
    }

    val totalIndexedIcons = remember(uiState.iconCatalog) {
        uiState.iconCatalog.genshinByName.size +
            uiState.iconCatalog.hsrByName.size +
            uiState.iconCatalog.zzzById.size
    }

    val updateState = uiState.appUpdateState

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
        // Section 1: UIGF v4.2 / v4.1 / v4.0 Data Backup
        item(key = "uigf_section_title") {
            SmallTitle(text = "UIGF v4.2 / v4.1 / v4.0 数据备份与互通")
        }

        item(key = "uigf_actions_card") {
            val exportVersions = UigfExportVersion.entries
            val selectedVersionIndex = exportVersions.indexOf(uiState.uigfExportVersion).coerceAtLeast(0)
            val detailedCount = uiState.overviewStats.detailedRecordsCount
            val canExportCurrent = uiState.selectedAccount != null && detailedCount > 0
            Card(modifier = Modifier.fillMaxWidth()) {
                GlassDropdownPreference(
                    title = "导出格式版本",
                    summary = uiState.uigfExportVersion.summary,
                    items = exportVersions.map { it.displayLabel },
                    selectedIndex = selectedVersionIndex,
                    backdrop = backdrop,
                    onSelectedIndexChange = { idx ->
                        exportVersions.getOrNull(idx)?.let(onUigfExportVersionChange)
                    }
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = "导入 UIGF / SRGF JSON 文件",
                    summary = if (uiState.isImporting) {
                        "正在解析并导入抽卡记录，请稍候..."
                    } else {
                        "支持 UIGF v4.2（含千星奇域）/ v4.1 / v4.0、v2.x/v3.0 与 SRGF v1.0"
                    },
                    enabled = !uiState.isImporting,
                    onClick = {
                        haptics.tap()
                        onRequestImportJson()
                    }
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = "导出当前账号为 UIGF ${uiState.uigfExportVersion.versionString}",
                    summary = uiState.selectedAccount?.let {
                        val extra = when {
                            detailedCount == 0 && uiState.overviewStats.hasOfficialHistorySupplement ->
                                " · 暂无可导出的详细记录（仅含开服 S 级统计）"
                            detailedCount == 0 ->
                                " · 暂无可导出的详细记录"
                            uiState.overviewStats.hasOfficialHistorySupplement ->
                                " · 仅导出 $detailedCount 条详细记录"
                            else -> ""
                        }
                        "${uiState.selectedGame.displayName} · ${it.displayTitle}$extra"
                    } ?: "当前游戏暂无已选账号",
                    enabled = canExportCurrent,
                    onClick = {
                        haptics.tap()
                        onRequestExportCurrentJson()
                    }
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = "导出全部账号为 UIGF ${uiState.uigfExportVersion.versionString}",
                    summary = "共 ${uiState.allAccounts.size} 个本地账号，仅导出符合 UIGF 规范的详细记录",
                    enabled = uiState.allAccounts.isNotEmpty(),
                    onClick = {
                        haptics.tap()
                        onRequestExportAllJson()
                    }
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = "关于 UIGF 统一可交换抽卡记录标准",
                    summary = "访问 uigf.org 查看 v4.2 官方规范",
                    onClick = {
                        haptics.tap()
                        safeOpenUri("https://uigf.org/zh/standards/uigf.html")
                    }
                )
            }
        }

        // Section 2: Misc Tools & About
        item(key = "tools_section_title") {
            SmallTitle(text = "工具与关于")
        }

        item(key = "tools_card") {
            Card(modifier = Modifier.fillMaxWidth()) {
                ArrowPreference(
                    title = "更新角色、武器、光锥、代理人、音擎与邦布图库",
                    summary = when {
                        uiState.isRefreshingIcons -> "正在从在线图库同步图标索引..."
                        totalIndexedIcons > 0 -> "已本地缓存 $totalIndexedIcons 条角色/武器/光锥/代理人/音擎/邦布头像映射"
                        else -> "点击拉取原神、星铁、绝区零最新角色/武器/光锥/代理人/音擎/邦布头像索引"
                    },
                    enabled = !uiState.isRefreshingIcons,
                    onClick = {
                        haptics.tap()
                        onRefreshIconCatalog()
                    }
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = "加载演示数据",
                    summary = "仅为尚无真实账号的游戏生成示例记录（不覆盖已有真实数据）",
                    onClick = {
                        haptics.tap()
                        onLoadDemoData()
                    }
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                val downloadState = uiState.appUpdateDownloadState
                ArrowPreference(
                    title = "检查正式版更新",
                    summary = when (downloadState) {
                        is AppUpdateDownloadState.Downloading -> {
                            if (downloadState.totalBytes > 0L) {
                                val pct = ((downloadState.downloadedBytes * 100L) / downloadState.totalBytes)
                                    .coerceIn(0L, 100L)
                                "正在下载 ${downloadState.tagName} · $pct%"
                            } else {
                                "正在下载 ${downloadState.tagName}..."
                            }
                        }

                        is AppUpdateDownloadState.Verifying ->
                            "正在校验 ${downloadState.tagName} 安装包..."

                        is AppUpdateDownloadState.ReadyToInstall ->
                            "新版本已就绪 · 点击立即安装"

                        else -> when (updateState) {
                            AppUpdateState.Idle -> "当前版本 v${BuildConfig.VERSION_NAME} · 点击检查最新正式版"
                            AppUpdateState.Checking -> "正在多线路检查最新正式版..."
                            is AppUpdateState.UpToDate -> "当前已是最新正式版 (${updateState.latestTag})"
                            is AppUpdateState.UpdateAvailable -> "发现新正式版 ${updateState.info.tagName} · 点击查看并下载"
                            is AppUpdateState.Error -> "${updateState.message} · 点击重试"
                        }
                    },
                    enabled = updateState !is AppUpdateState.Checking,
                    onClick = {
                        haptics.tap()
                        when {
                            downloadState is AppUpdateDownloadState.ReadyToInstall -> {
                                onInstallUpdateApk(downloadState.apkFilePath)
                            }

                            downloadState is AppUpdateDownloadState.Downloading ||
                                downloadState is AppUpdateDownloadState.Verifying ||
                                updateState is AppUpdateState.UpdateAvailable -> {
                                onOpenUpdateDialog()
                            }

                            else -> onCheckForUpdate()
                        }
                    }
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = "关于 HoYo Wish",
                    summary = "版本 v${BuildConfig.VERSION_NAME} · GPL-3.0 开源 · 纯本地存储",
                    onClick = {
                        haptics.tap()
                        showAboutDialog = true
                    }
                )
            }
        }
    }

    // Dialog: Update available (in-app multi-mirror download + SHA-256 verify + install)
    val availableUpdate = (updateState as? AppUpdateState.UpdateAvailable)?.info
    val reduceMotion = rememberAnimatorDurationScale() <= 0f
    GlassDialog(
        show = uiState.showUpdateDialog && availableUpdate != null,
        backdrop = backdrop,
        title = availableUpdate?.let { "发现新正式版 ${it.tagName}" } ?: "发现新版本",
        summary = availableUpdate?.let { info ->
            buildString {
                append("v${BuildConfig.VERSION_NAME} → ${info.tagName}")
                if (info.publishedDate.isNotBlank()) {
                    append(" · ")
                    append(info.publishedDate)
                }
                if (info.apkSizeBytes > 0L) {
                    val mib = info.apkSizeBytes.toDouble() / (1024.0 * 1024.0)
                    append(String.format(Locale.US, " · %.2f MiB", mib))
                }
            }
        },
        onDismissRequest = onDismissUpdateDialog
    ) {
        if (availableUpdate != null) {
            val activeDownloadState = uiState.appUpdateDownloadState.takeIf { state ->
                when (state) {
                    is AppUpdateDownloadState.Downloading -> state.tagName == availableUpdate.tagName
                    is AppUpdateDownloadState.Verifying -> state.tagName == availableUpdate.tagName
                    is AppUpdateDownloadState.ReadyToInstall -> state.tagName == availableUpdate.tagName
                    is AppUpdateDownloadState.Failed -> state.tagName == availableUpdate.tagName
                    AppUpdateDownloadState.Idle -> false
                }
            } ?: AppUpdateDownloadState.Idle

            val progressEnter = remember(reduceMotion) {
                if (reduceMotion) {
                    EnterTransition.None
                } else {
                    expandVertically(animationSpec = AppMotionSpecs.ExpandSizeSpring) +
                        fadeIn(animationSpec = AppMotionSpecs.ContentSpring)
                }
            }
            val progressExit = remember(reduceMotion) {
                if (reduceMotion) {
                    ExitTransition.None
                } else {
                    shrinkVertically(animationSpec = AppMotionSpecs.ExpandSizeSpring) +
                        fadeOut(animationSpec = AppMotionSpecs.ContentSpring)
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(
                    modifier = Modifier
                        .heightIn(max = 280.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = availableUpdate.releaseNotes.ifBlank { "前往 GitHub 发布页查看详细更新说明。" },
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    if (availableUpdate.apkSha256.isNotBlank()) {
                        Text(
                            text = "SHA-256: ${availableUpdate.apkSha256.take(16)}…（固定正式签名，可直接覆盖安装并保留数据）",
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    } else {
                        Text(
                            text = "固定正式签名，可直接覆盖安装并保留本地数据。",
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }

                AnimatedVisibility(
                    visible = activeDownloadState !is AppUpdateDownloadState.Idle,
                    enter = progressEnter,
                    exit = progressExit
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        when (activeDownloadState) {
                            is AppUpdateDownloadState.Downloading -> {
                                if (activeDownloadState.totalBytes > 0L) {
                                    val targetProgress = (
                                        activeDownloadState.downloadedBytes.toFloat() /
                                            activeDownloadState.totalBytes.toFloat()
                                        ).coerceIn(0f, 1f)
                                    val animatedProgress by animateFloatAsState(
                                        targetValue = targetProgress,
                                        animationSpec = if (reduceMotion) snap() else AppMotionSpecs.ContentSpring,
                                        label = "update_download_progress"
                                    )
                                    LinearProgressIndicator(
                                        progress = animatedProgress,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }
                                Text(
                                    text = formatDownloadProgressText(activeDownloadState),
                                    style = MiuixTheme.textStyles.footnote2.tabularNumbers(),
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }

                            is AppUpdateDownloadState.Verifying -> {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                Text(
                                    text = "正在校验安装包 SHA-256 完整性...",
                                    style = MiuixTheme.textStyles.footnote2.tabularNumbers(),
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }

                            is AppUpdateDownloadState.ReadyToInstall -> {
                                LinearProgressIndicator(
                                    progress = 1f,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(
                                    text = "下载并校验完成，点击「立即安装」开始更新",
                                    style = MiuixTheme.textStyles.footnote2.tabularNumbers(),
                                    color = MiuixTheme.colorScheme.primary
                                )
                            }

                            is AppUpdateDownloadState.Failed -> {
                                Text(
                                    text = activeDownloadState.message,
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = GachaColors.OffBannerRed
                                )
                            }

                            AppUpdateDownloadState.Idle -> Unit
                        }
                    }
                }

                when (activeDownloadState) {
                    is AppUpdateDownloadState.Downloading,
                    is AppUpdateDownloadState.Verifying -> {
                        GlassDialogButton(
                            onClick = {
                                haptics.tap()
                                onDismissUpdateDialog()
                            },
                            role = GlassDialogButtonRole.Primary,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("后台下载")
                        }
                        GlassDialogButton(
                            onClick = {
                                haptics.tap()
                                onCancelUpdateDownload()
                            },
                            role = GlassDialogButtonRole.Normal,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("取消下载")
                        }
                    }

                    is AppUpdateDownloadState.ReadyToInstall -> {
                        GlassDialogButton(
                            onClick = {
                                haptics.confirm()
                                onInstallUpdateApk(activeDownloadState.apkFilePath)
                            },
                            role = GlassDialogButtonRole.Primary,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("立即安装")
                        }
                        GlassDialogButton(
                            onClick = {
                                haptics.tap()
                                onDismissUpdateForVersion(availableUpdate.tagName)
                            },
                            role = GlassDialogButtonRole.Normal,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("暂不更新")
                        }
                    }

                    AppUpdateDownloadState.Idle,
                    is AppUpdateDownloadState.Failed -> {
                        val preferredUrls = availableUpdate.preferredDownloadUrls
                        val preferredBrowserUrl = preferredUrls.firstOrNull() ?: availableUpdate.releaseUrl
                        val primaryLabel = when {
                            preferredUrls.isEmpty() -> "浏览器下载安装包"
                            activeDownloadState is AppUpdateDownloadState.Failed -> "重试下载"
                            else -> "应用内下载并安装"
                        }
                        GlassDialogButton(
                            onClick = {
                                haptics.confirm()
                                if (preferredUrls.isNotEmpty()) {
                                    onStartUpdateDownload(availableUpdate)
                                } else if (safeOpenUri(availableUpdate.releaseUrl)) {
                                    onDismissUpdateDialog()
                                }
                            },
                            role = GlassDialogButtonRole.Primary,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(primaryLabel)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            GlassDialogButton(
                                onClick = {
                                    haptics.tap()
                                    if (safeOpenUri(preferredBrowserUrl)) {
                                        onDismissUpdateDialog()
                                    }
                                },
                                role = GlassDialogButtonRole.Normal,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("浏览器下载")
                            }
                            GlassDialogButton(
                                onClick = {
                                    haptics.tap()
                                    if (safeOpenUri(availableUpdate.releaseUrl)) {
                                        onDismissUpdateDialog()
                                    }
                                },
                                role = GlassDialogButtonRole.Normal,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("GitHub 发布页")
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            GlassDialogButton(
                                onClick = {
                                    haptics.tap()
                                    onDismissUpdateDialog()
                                    onForceCheckForUpdate()
                                },
                                role = GlassDialogButtonRole.Normal,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("重新检查")
                            }
                            GlassDialogButton(
                                onClick = {
                                    haptics.tap()
                                    onDismissUpdateForVersion(availableUpdate.tagName)
                                },
                                role = GlassDialogButtonRole.Normal,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("暂不更新")
                            }
                        }
                    }
                }
            }
        }
    }

    // Dialog: About
    GlassDialog(
        show = showAboutDialog,
        backdrop = backdrop,
        title = "HoYo Wish v${BuildConfig.VERSION_NAME}",
        summary = "GNU GPL v3.0 开源 · 支持原神 / 星铁 / 绝区零",
        onDismissRequest = { showAboutDialog = false }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(
                modifier = Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "隐私与安全",
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface
                )
                Text(
                    text = "• 所有抽卡记录仅保存于本机 Room 数据库，零自有服务器、零统计追踪与广告。\n• 登录凭证经 Android Keystore AES-256-GCM 加密（拒绝明文回退），不持久化 authkey 链接，已禁用系统备份（allowBackup=false）。",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Text(
                    text = "开源协议与源代码",
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface
                )
                Text(
                    text = "• 本项目遵循 GNU General Public License v3.0（GPL-3.0）开源发布，支持 UIGF v4.2 / v4.1 / v4.0 标准及旧版 UIGF v3.0 / SRGF v1.0 导入。",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Text(
                    text = "点击访问 GitHub 仓库（AnieelexZ/HoYoGacha）",
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.clickable {
                        haptics.tap()
                        safeOpenUri("https://github.com/AnieelexZ/HoYoGacha")
                    }
                )
                Text(
                    text = "非官方与版权声明",
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface
                )
                Text(
                    text = "• 本项目为非官方个人开源工具，与米哈游（miHoYo / HoYoverse）及小米（Xiaomi / HyperOS）无隶属、赞助或授权关系。\n• 所有游戏名称、角色名称及运行时加载的图标版权归米哈游所有。\n• 应用启动图标为 AI 生成的非商业同人图，角色 IP 版权归米哈游所有，不包含商业或商标再授权。",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
                Text(
                    text = "致谢与第三方数据源",
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface
                )
                Text(
                    text = "• UI 组件：compose-miuix-ui/miuix（Apache-2.0）、Material Icons（Apache-2.0）\n• 规范与规则：UIGF-org / mihoyo-api-sdk（MIT）、Scighost/Starward（MIT）、seriaati/genshin.py（MIT）、Ljzd-PRO/nonebot-plugin-mystool（MIT）、AUTO-MAS（AGPL-3.0，仅参考接口风控规范）\n• 图标数据源（运行时拉取）：Enka.Network、Mar-7th/StarRailRes（AGPL-3.0）、ZZZure/ZZZ-Plugin（AGPL-3.0）、Project Amber（gi.yatta.moe）、Hakush.in、米游社观测枢",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            GlassDialogButton(
                onClick = {
                    haptics.tap()
                    showAboutDialog = false
                },
                role = GlassDialogButtonRole.Primary,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("确定")
            }
        }
    }
}

private fun formatDownloadProgressText(state: AppUpdateDownloadState.Downloading): String {
    val downloadedMib = state.downloadedBytes.toDouble() / (1024.0 * 1024.0)
    val speedPart = if (state.speedBytesPerSec > 0L) {
        " · ${formatTransferSpeed(state.speedBytesPerSec)}"
    } else {
        ""
    }
    return if (state.totalBytes > 0L) {
        val totalMib = state.totalBytes.toDouble() / (1024.0 * 1024.0)
        val pct = ((state.downloadedBytes * 100L) / state.totalBytes).coerceIn(0L, 100L)
        String.format(
            Locale.US,
            "%s · %.2f / %.2f MiB · %d%%%s",
            state.sourceLabel,
            downloadedMib,
            totalMib,
            pct,
            speedPart
        )
    } else {
        String.format(
            Locale.US,
            "%s · %.2f MiB%s",
            state.sourceLabel,
            downloadedMib,
            speedPart
        )
    }
}

private fun formatTransferSpeed(bytesPerSec: Long): String {
    return when {
        bytesPerSec >= 1024L * 1024L ->
            String.format(Locale.US, "%.1f MB/s", bytesPerSec.toDouble() / (1024.0 * 1024.0))

        bytesPerSec >= 1024L ->
            String.format(Locale.US, "%.0f KB/s", bytesPerSec.toDouble() / 1024.0)

        else -> "$bytesPerSec B/s"
    }
}
