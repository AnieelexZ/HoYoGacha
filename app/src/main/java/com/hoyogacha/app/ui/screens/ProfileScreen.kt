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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.hoyogacha.app.ui.components.AppIcons
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hoyogacha.app.BuildConfig
import com.hoyogacha.app.data.local.GachaAccountEntity
import com.hoyogacha.app.domain.UigfExportVersion
import com.hoyogacha.app.model.GameType
import com.hoyogacha.app.ui.MainUiState
import com.hoyogacha.app.ui.components.MiniBadge
import com.hoyogacha.app.ui.theme.GachaColors
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ProfileScreen(
    uiState: MainUiState,
    backdrop: Backdrop,
    contentPadding: PaddingValues,
    listState: LazyListState = rememberLazyListState(),
    scrollBehavior: ScrollBehavior? = null,
    onUigfExportVersionChange: (UigfExportVersion) -> Unit,
    onRequestImportJson: () -> Unit,
    onRequestExportCurrentJson: () -> Unit,
    onRequestExportAllJson: () -> Unit,
    onSwitchAccount: (GameType, String) -> Unit,
    onRenameAccount: (GameType, String, String) -> Unit,
    onDeleteAccount: (GameType, String) -> Unit,
    onRefreshIconCatalog: () -> Unit,
    onLoadDemoData: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uriHandler = LocalUriHandler.current
    var renameTarget by remember { mutableStateOf<GachaAccountEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<GachaAccountEntity?>(null) }
    var showAboutDialog by remember { mutableStateOf(false) }

    val totalIndexedIcons = remember(uiState.iconCatalog) {
        uiState.iconCatalog.genshinByName.size +
            uiState.iconCatalog.hsrByName.size +
            uiState.iconCatalog.zzzById.size
    }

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
            top = contentPadding.calculateTopPadding() + 10.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
            start = 12.dp,
            end = 12.dp
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Section 1: Multi-Account Management
        item(key = "accounts_section_title") {
            SmallTitle(text = "我的账号管理 (${uiState.allAccounts.size})")
        }

        if (uiState.allAccounts.isEmpty()) {
            item(key = "no_accounts_card") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(16.dp)
                ) {
                    Text(
                        text = "暂无本地账号记录，在底部「同步」粘贴 URL 或下方导入 UIGF JSON 后会自动显示在这里。",
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }
        } else {
            items(
                items = uiState.allAccounts,
                key = { "${it.gameCode}_${it.uid}" }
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

        // Section 2: UIGF v4.2 / v4.1 / v4.0 Data Backup
        item(key = "uigf_section_title") {
            SmallTitle(text = "UIGF v4.2 / v4.1 / v4.0 数据备份与互通")
        }

        item(key = "uigf_actions_card") {
            val exportVersions = UigfExportVersion.entries
            val selectedVersionIndex = exportVersions.indexOf(uiState.uigfExportVersion).coerceAtLeast(0)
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
                    summary = "支持 UIGF v4.2（含千星奇域）/ v4.1 / v4.0、旧版 v3.0 与 SRGF v1.0",
                    onClick = onRequestImportJson
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = "导出当前账号为 UIGF ${uiState.uigfExportVersion.versionString}",
                    summary = uiState.selectedAccount?.let {
                        "${uiState.selectedGame.displayName} · ${it.displayTitle}"
                    } ?: "当前游戏暂无已选账号",
                    enabled = uiState.selectedAccount != null,
                    onClick = onRequestExportCurrentJson
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = "导出全部账号为 UIGF ${uiState.uigfExportVersion.versionString}",
                    summary = "共 ${uiState.allAccounts.size} 个本地账号打包至单个 JSON",
                    enabled = uiState.allAccounts.isNotEmpty(),
                    onClick = onRequestExportAllJson
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = "关于 UIGF 统一可交换抽卡记录标准",
                    summary = "访问 uigf.org 查看 v4.2 官方规范",
                    onClick = { uriHandler.openUri("https://uigf.org/zh/standards/uigf.html") }
                )
            }
        }

        // Section 3: Misc Tools & About
        item(key = "tools_section_title") {
            SmallTitle(text = "工具与关于")
        }

        item(key = "tools_card") {
            Card(modifier = Modifier.fillMaxWidth()) {
                ArrowPreference(
                    title = "更新角色、武器与邦布头像图库",
                    summary = when {
                        uiState.isRefreshingIcons -> "正在从在线图库同步图标索引..."
                        totalIndexedIcons > 0 -> "已本地缓存 $totalIndexedIcons 条角色/武器/邦布头像映射"
                        else -> "点击拉取原神、星铁、绝区零最新头像索引"
                    },
                    enabled = !uiState.isRefreshingIcons,
                    onClick = onRefreshIconCatalog
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = "加载演示数据",
                    summary = "仅为尚无真实账号的游戏生成示例记录（不覆盖已有真实数据）",
                    onClick = onLoadDemoData
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = "关于米游抽卡记录",
                    summary = "版本 v${BuildConfig.VERSION_NAME} · 纯本地离线存储",
                    onClick = { showAboutDialog = true }
                )
            }
        }
    }

    // Dialog: Rename account
    val activeRename = renameTarget
    var renameInput by remember(activeRename) { mutableStateOf(activeRename?.nickname.orEmpty()) }
    GlassDialog(
        show = activeRename != null,
        backdrop = backdrop,
        title = "修改账号备注",
        summary = activeRename?.let { "UID ${it.uid}" },
        onDismissRequest = { renameTarget = null }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            GlassTextField(
                value = renameInput,
                onValueChange = { renameInput = it },
                label = "输入备注名称",
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GlassDialogButton(
                    onClick = { renameTarget = null },
                    role = GlassDialogButtonRole.Normal,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("取消")
                }
                GlassDialogButton(
                    onClick = {
                        activeRename?.let { target ->
                            onRenameAccount(GameType.fromCode(target.gameCode), target.uid, renameInput)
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
    val activeDelete = deleteTarget
    GlassDialog(
        show = activeDelete != null,
        backdrop = backdrop,
        title = "删除账号记录",
        summary = activeDelete?.let { target ->
            val game = GameType.fromCode(target.gameCode)
            "确定删除 ${game.displayName} ${target.displayTitle} 的全部本地抽卡记录吗？建议删除前先导出 UIGF 备份。"
        },
        onDismissRequest = { deleteTarget = null }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GlassDialogButton(
                onClick = { deleteTarget = null },
                role = GlassDialogButtonRole.Normal,
                modifier = Modifier.weight(1f)
            ) {
                Text("取消")
            }
            GlassDialogButton(
                onClick = {
                    activeDelete?.let { target ->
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

    // Dialog: About
    GlassDialog(
        show = showAboutDialog,
        backdrop = backdrop,
        title = "米游抽卡记录 v${BuildConfig.VERSION_NAME}",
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
                        uriHandler.openUri("https://github.com/AnieelexZ/HoYoGacha")
                    }
                )
                Text(
                    text = "非官方与版权声明",
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface
                )
                Text(
                    text = "• 本项目为非官方个人开源工具，与米哈游（miHoYo / HoYoverse）及小米（Xiaomi / HyperOS）无隶属、赞助或授权关系。\n• 所有游戏名称、角色名称及运行时加载的图标版权归米哈游所有。\n• 应用启动图标为原创非商业同人矢量绘制，不包含商业或商标再授权。",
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
                    text = "• UI 组件：compose-miuix-ui/miuix（Apache-2.0）、Material Icons（Apache-2.0）\n• 规范与规则：UIGF-org、Scighost/Starward（MIT）\n• 图标数据源（运行时拉取）：Enka.Network、Mar-7th/StarRailRes（AGPL-3.0）、Project Amber（gi.yatta.moe）、Hakush.in、米游社观测枢",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            GlassDialogButton(
                onClick = { showAboutDialog = false },
                role = GlassDialogButtonRole.Primary,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("确定")
            }
        }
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
    val game = GameType.fromCode(account.gameCode)
    val syncTimeText = remember(account.lastSyncTime) {
        if (account.lastSyncTime > 0L) {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(account.lastSyncTime))
        } else {
            "未同步"
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect),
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
                        append("最近更新: ")
                        append(syncTimeText)
                    },
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }

            IconButton(onClick = onRename) {
                Icon(
                    imageVector = AppIcons.Edit,
                    contentDescription = "编辑备注",
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = AppIcons.DeleteOutline,
                    contentDescription = "删除账号",
                    tint = GachaColors.UnluckyCoral
                )
            }
        }
    }
}
