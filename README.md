# 米游抽卡记录（HoYoGacha）

一款基于 **Kotlin + Jetpack Compose + 澎湃OS 风格 UI（`compose-miuix-ui/miuix`）** 开发的原生 Android 抽卡记录管理与分析应用，支持 **原神（含千星奇域）**、**崩坏：星穹铁道** 与 **绝区零** 的抽卡记录同步、统计分析、明细筛选与 UIGF 数据备份互通。

---

## 核心特性

1. **三游统一支持（国服 & 国际服全覆盖）**
   - **原神（`hk4e` / `hk4e_ugc`）**：支持角色活动祈愿（自动合并 `301`/`400` 双池共享保底）、武器活动祈愿（`302`）、集录祈愿（`500`）、常驻祈愿（`200`）、新手祈愿（`100`），并内置融合 **千星奇域**（`getBeyondGachaLog`）卡池。
   - **崩坏：星穹铁道（`hkrpg`）**：支持角色活动跃迁（`11`）、光锥活动跃迁（`12`）、角色/光锥联动跃迁（`21`/`22`，自动路由 `getLdGachaLog`）、群星跃迁（`1`）与始发跃迁（`2`）。
   - **绝区零（`nap`）**：自动携带 `real_gacha_type` 参数，支持独家频段（`2`）、音擎频段（`3`）、常驻频段（`1`）与邦布频段（`5`），原生适配 `S级 / A级 / B级` 稀有度体系。

2. **澎湃OS（HyperOS）液态柔光玻璃 UI**
   - 完全基于 [`compose-miuix-ui/miuix`](https://github.com/compose-miuix-ui/miuix)（`0.9.5-rc06`，零 Material 3 依赖）。
   - 支持可折叠大标题 `GlassTopAppBar`、居中紧凑底部 `GlassNavigationBar`（支持双击回到顶部与左右滑动切页）、`GlassDialog` 弹窗与浅色 / 深色模式自适应。

3. **米游社 / HoYoLAB 登录态一键同步 & URL 手动同步**
   - **米游社（国服）**：原生二维码扫码登录（支持单机保存二维码并唤起米游社相册识别），凭证经 Android Keystore `AES-256-GCM` 加密保存于本机；支持原神国服一键同步、绑定角色移除与恢复。
   - **HoYoLAB（国际服）**：官方内嵌网页登录自动提取凭证并本地加密保存，支持国际服角色一键同步。
   - **抽卡链接 URL 同步**：全游戏、全区服（含国服官服 / B服 / 星铁 / 绝区零 / 千星奇域）支持粘贴含 `authkey` 的抽卡历史链接增量拉取。

4. **深度统计分析、角色/武器头像与明细筛选**
   - 核心 KPI、稀有度环形图、各卡池保底进度条、可展开柱状图与五星出货时间线，自动匹配加载角色与武器头像。
   - 多账号（UID）Room 本地持久化与增量合并去重，支持明细按卡池、稀有度、类型、关键词组合筛选。

5. **UIGF v4.2 / v4.1 / v4.0 标准数据互通**
   - 支持导出 **UIGF v4.2（含千星奇域 `hk4e_ugc`） / v4.1 / v4.0** JSON，向下兼容导入旧版 **UIGF v2.x/v3.0** 与 **SRGF v1.0**。

---

## 构建与运行

需要 **JDK 17** 与 **Android SDK（compileSdk 37 / minSdk 26）**。

```powershell
# 运行全部单元测试并打包带版本号的 Debug APK
.\build.ps1

# 仅运行单元测试
.\build.ps1 -Task test

# 仅打包 Debug APK
.\build.ps1 -Task apk
```

输出安装包路径：`app/build/outputs/apk/debug/app-debug-v<versionName>.apk`。
