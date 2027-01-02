package com.hoyogacha.app.ui.screens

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
import com.hoyogacha.app.data.remote.AppUpdateState
import com.hoyogacha.app.domain.UigfExportVersion
import com.hoyogacha.app.ui.MainUiState
import com.hoyogacha.app.ui.components.rememberAppHaptics
import com.hoyogacha.app.ui.components.scrollBoundaryHaptics
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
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
                ArrowPreference(
                    title = "检查正式版更新",
                    summary = when (updateState) {
                        AppUpdateState.Idle -> "当前版本 v${BuildConfig.VERSION_NAME} · 点击检查最新正式版"
                        AppUpdateState.Checking -> "正在多线路检查最新正式版..."
                        is AppUpdateState.UpToDate -> "当前已是最新正式版 (${updateState.latestTag})"
                        is AppUpdateState.UpdateAvailable -> "发现新正式版 ${updateState.info.tagName} · 点击查看并下载"
                        is AppUpdateState.Error -> "${updateState.message} · 点击重试"
                    },
                    enabled = updateState !is AppUpdateState.Checking,
                    onClick = {
                        haptics.tap()
                        if (updateState is AppUpdateState.UpdateAvailable) {
                            onOpenUpdateDialog()
                        } else {
                            onCheckForUpdate()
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

    // Dialog: Update available (zero extra permissions — opens system browser)
    val availableUpdate = (updateState as? AppUpdateState.UpdateAvailable)?.info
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
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(
                    modifier = Modifier
                        .heightIn(max = 320.dp)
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
                GlassDialogButton(
                    onClick = {
                        haptics.confirm()
                        if (safeOpenUri(availableUpdate.apkDownloadUrl.ifBlank { availableUpdate.releaseUrl })) {
                            onDismissUpdateDialog()
                        }
                    },
                    role = GlassDialogButtonRole.Primary,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("浏览器下载安装包")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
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
                }
                GlassDialogButton(
                    onClick = {
                        haptics.tap()
                        onDismissUpdateDialog()
                    },
                    role = GlassDialogButtonRole.Normal,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("暂不更新")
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
