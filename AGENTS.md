# AGENTS.md — HoYo Wish (`HoYoGacha`)

原生 Android 抽卡记录管理、三游实时便笺与每日福利签到应用。
支持《原神》（含千星奇域 `hk4e_ugc`）、《崩坏：星穹铁道》（`hkrpg`）与《绝区零》（`nap`），兼容 UIGF v4.2 / v4.1 / v4.0 与 SRGF v1.0。

---

## 1. Project Scope

### 工具链与 SDK

| 项目 | 当前配置 |
| --- | --- |
| AGP / Gradle Wrapper | `9.4.1` / `9.6.0` |
| Kotlin / KSP | `2.5.0` / `2.3.16` |
| Compose | 通过 `kotlin-compose` 开启（未声明 Compose BOM），由 MIUIX `0.9.5-rc06` 与 AndroidX Compose 依赖引入 |
| SDK / JVM | `compileSdk = 37.2`、`minSdk = 26`、`targetSdk = 37`、Java/Kotlin `JVM_17` |
| 变体共存 | Release：`com.hoyogacha.app`（HoYo Wish）；Debug：`com.hoyogacha.app.rc`（HoYo Wish RC） |

### 模块与包分层（单模块 `:app`）

| 包路径 | 职责 |
| --- | --- |
| `com.hoyogacha.app` | `HoYoGachaApplication`（手写 DI 容器）、`MainActivity`（单 Activity 宿主） |
| `data/local` | Room `AppDatabase`（v2）、`GachaDao`、实体、`*Store` 偏好/缓存、Keystore 加密 `PassportSessionStore` |
| `data/remote` | 抽卡/通行证/便笺/签到/绝区零官方统计客户端、`OkHttpExtensions`、云游戏抓链、图库目录、更新检查 |
| `data/repository` | `GachaRepository`（抽卡同步、合并去重、UIGF 编解码、ZZZ 官方表隔离写入） |
| `domain` | 纯 Kotlin 业务规则（`GachaStatisticsCalculator`、`OffBannerRules`、`UigfV4Codec`） |
| `model` | 领域模型与枚举（`GameType`、`GachaModels`、`DailyNoteModels`、`CheckInModels`） |
| `ui` | `MainViewModel`、`SystemNavigationMode`、`screens/`、`components/`、`theme/` |

---

## 2. Setup & Commands

### 环境要求

- **JDK**：本地需要 JDK 17+，GitHub Actions CI 使用 Temurin JDK 21。
- **Android SDK**：需安装 `platforms;android-37.2`、`build-tools;36.0.0`、`build-tools;37.0.0` 并接受 licenses。
- **正式签名**：仅 Release 发版需要注入 `RELEASE_STORE_FILE`、`RELEASE_STORE_PASSWORD`、`RELEASE_KEY_ALIAS`、`RELEASE_KEY_PASSWORD`；本地未配置时自动回退 debug 签名（CI 设置 `REQUIRE_RELEASE_SIGNING=true`）。
- **依赖源**：`settings.gradle.kts` 依赖仅允许 `google()` 与 `mavenCentral()`（插件源另含 `gradlePluginPortal()`），启用 `FAIL_ON_PROJECT_REPOS`。

### 常用命令

```bash
# 运行全部本地 JVM 单元测试
./gradlew --no-daemon :app:testDebugUnitTest

# 构建 Debug APK（自动产出 app-debug-v<versionName>.apk）
./gradlew --no-daemon :app:assembleDebug

# 构建 Release APK（开启 R8 与资源压缩，自动产出 app-release-v<versionName>.apk）
./gradlew --no-daemon :app:assembleRelease
```

Windows PowerShell 快捷脚本：`.\build.ps1`（单测 + Debug APK）、`.\build.ps1 -Task test`、`.\build.ps1 -Task apk`。

---

## 3. Architecture Rules

### 依赖注入与分层

- **手动 DI，不引入 Hilt / Koin**：长生命周期单例在 `HoYoGachaApplication` 中 `by lazy` 创建，由 `MainViewModel.Factory` 注入（非首帧依赖以 `() -> T` 惰性提供）。
- **单一根 ViewModel，无独立 UseCase 层**：`MainViewModel` 统一协调仓库、远端客户端与本地存储；纯业务逻辑放 `domain/` 以便 JVM 单测。
- **UI 状态提升**：`ui/screens/*Screen.kt` 仅接收 `MainUiState` 与事件回调 lambda，不直接持有 `MainViewModel` 或 `GachaRepository`。

### 状态与导航

- **纯 Flow，禁止 LiveData**：`MainViewModel` 汇总单一 `StateFlow<MainUiState>`，UI 使用 `collectAsStateWithLifecycle()`；一次性提示通过 `SharedFlow<UiEvent>` 发送。
- **HorizontalPager + 自适应底栏，无 NavHost**：顶层 4 Tab 由 `HorizontalPager` 驱动；`rememberUseFloatingNavigationBar()` 在手势模式下使用悬浮 `GlassNavigationBar`，经典三键/双键模式回退全宽 `NavigationBar`。
- **辅助流程走 Dialog**：云游戏抓链、Geetest 验证与更新弹窗均用 `Dialog` / `GlassDialog` 承载，不新增独立 `Activity`。

### 冷启动分层预热

- `HoYoGachaApplication.onCreate()` 仅预热 `userPreferencesStore`，禁止在主线程触碰 Room、Keystore 或图库磁盘缓存。
- `MainViewModel.init` 分阶段后台执行：
  1. 立即 IO 加载本地图库缓存；
  2. 延迟 `800ms` 执行数据库清理、Keystore 加载与便笺缓存回填；
  3. 延迟 `1000ms` 预热非当前游戏与明细 Tab；
  4. 延迟 `1500ms` 异步刷新远端图库，并把 `beyondViewportPageCount` 从 `0` 升至 `1`；
  5. 延迟 `2500ms` 检查北京时间 `00:05` 后静默每日自动签到。

### ZZZ 官方开服 S 级数据隔离（红线）

- 米游社绝区零开服 S 级统计只允许写入 `zzz_official_banner_summary` 与 `zzz_official_s_records`，**严禁写入 `gacha_records`**。
- UIGF 导出**严禁读取**上述两张隔离表；概览明细混排仅作内存投影。
- 删除绝区零账号必须通过 `GachaDao.deleteAccountAndRecords()` 级联清理全部关联表。

---

## 4. Code & Release Conventions

### 命名与 Kotlin / Compose 规范

- **持久化标识不可更改**：即使对外品牌为 HoYo Wish，也不得修改 `namespace` / Release `applicationId`（`com.hoyogacha.app`）、数据库名（`hoyogacha.db`）或 Keystore 别名（`hoyogacha_passport_aes_key`）。
- **类后缀**：`*Entity`、`*Dao`、`*Store`、`*RemoteClient` / `*ApiClient`、`*Repository`、`*Screen`、`*Dialog`、`*Test`。
- **Compose 性能**：所有传入 UI 的数据类、状态切片与实体标注 `@Immutable`；优先使用 MIUIX 组件与内联 `AppIcons.kt`（不引入 `material-icons-extended`）；列表异构项补充 `contentType` 与稳定 `key`。
- **动效、触感与数值对齐**：动效统一复用 `MotionPhysics.kt`（`AppMotionSpecs` + `rememberAnimatorDurationScale()`，系统减弱动效时回退 `snap()` / `None`）；触感复用 `AppHaptics.kt`；动态数值使用 `TextStyle.tabularNumbers()`（`tnum`）。
- **异步与可测性**：IO 操作内部切 `withContext(Dispatchers.IO)` 并以 `Result<T>` / `sealed interface` 返回；测试用构造与辅助方法标 `internal`，存储通过 `KeyValuePrefs` 注入 Fake。
- **游戏文案一致性**：
  - 原神：`角色 → 武器`
  - 崩坏：星穹铁道（简称「星铁」）：`角色 → 光锥`
  - 绝区零：`代理人 → 音擎 → 邦布`
  - 中文标点统一使用全角冒号。
- **行尾换行符**：保留原文件行尾（部分历史文件为 CRLF，如 `app/build.gradle.kts`、`MainViewModel.kt`、`CHANGELOG.md` 等），避免产生全文件噪音 diff。

### Git Commit 与发版更新日志规范（重要）

- **Commit 格式**：遵循 Conventional Commits。
  - 开发提交使用英文祈使句，如 `feat(ui): ...`、`fix: ...`、`chore(ci): ...`；预发布提交末尾可附 `(vX.Y.Z-rcN)`。
  - 正式发版提交使用 `release: vX.Y.Z — <中文摘要>`。
- **面向用户的 Release / Tag 更新日志**：
  - Annotated git tag message、GitHub Release 正文及应用内更新弹窗面向普通用户，**每条只写一句简洁的用户视角标题**（无类名、无文件名、无代码参数、无长篇解释）。
- **详细技术变更归档**：
  - 所有具体实现、类名、架构细节与兼容性说明**统一写入 `CHANGELOG.md`**。
  - 根目录 `CHANGELOG.md` 仅保留当前活跃大版本线及最近 1 个稳定大版本，更早版本归档至 `docs/changelog/`（按大版本分文件，如 `v2.0-v2.3.md`、`v1.x.md`）。
  - 发布正式版（`vX.Y.Z`）时，将同版本号下的 `-rcN` 过程条目合并归纳进正式版小节，不再在热日志中长期堆叠冗余 RC 段落。
  - **上下文防膨胀硬约束**：日常开发与新会话严禁主动读取或全局搜索 `docs/changelog/`（仅在用户明确点名追溯旧版本历史时按需读取）；更新 `CHANGELOG.md` 时只需读取文件前 60 行对齐格式并在顶部追加，严禁整文件读入。

---

## 5. Testing

- 仅使用本地 JVM 单元测试（JUnit 4，位于 `app/src/test/java/com/hoyogacha/app/`），无 `androidTest`、无 Robolectric / Mockito。
- 命名遵循 `targetOrScenario_expectedBehavior`。
- 禁止发起真实外网请求：通过内存 `KeyValuePrefs`、OkHttp 自定义 `Interceptor`、静态解析函数与可注入 `clock` 验证。
- 每次提交与发版前必须保证 `./gradlew --no-daemon :app:testDebugUnitTest` 全部通过。

---

## 6. Security Boundaries

### 权限与组件暴露

- 仅声明必要权限：`INTERNET`、`ACCESS_NETWORK_STATE` 与 `REQUEST_INSTALL_PACKAGES`（用于应用内多线路下载并校验 SHA-256 后调起系统安装器更新；已移除不再需要的 `WRITE_EXTERNAL_STORAGE`），严禁新增其他不必要权限。
- `<queries>` 仅声明 `com.mihoyo.hyperion`；仅 `.MainActivity` 为 `exported="true"` 且只含桌面启动器 `intent-filter`；`android:allowBackup="false"`。

### 凭证与 WebView 加固

- 米游社凭证（`stoken` / `ltoken` / `cookieToken`）必须经 Android Keystore `AES-256-GCM` 加密存入 `PassportSessionStore`，Keystore 不可用时 **fail-closed** 拒绝明文落盘。
- 含临时 `authkey` 的抽卡链接**严禁持久化**（`GachaAccountEntity.lastUrl` 恒为空串），且禁止在日志/异常中输出真实凭证。
- `CloudGameWebViewDialog` 与 `GeetestVerifyWebViewDialog` 强制 `allowFileAccess = false`、`allowContentAccess = false`、`MIXED_CONTENT_NEVER_ALLOW`。
  - 云游戏仅对官方域名授 DRM 权限，仅放行 `https://`、`weixin://`、`alipays://` 及白名单包名（微信/支付宝）的清理后 `intent://`。
  - Geetest 校验 `gt` / `challenge` 正则 `^[A-Za-z0-9_-]{8,128}$`，导航白名单限定官方与极验 HTTPS 域名；**严禁实现任何自动过码或 CAPTCHA 绕过**。

### 更新检查与开源合规

- 更新检查支持用户手动触发与 48 小时为周期的静默自动检查（仅发现新版本时展示非侵入式提示，严禁自动弹窗或后台自动下载），所有更新元数据与 APK 下载链接须经域名白名单校验、拒绝非 HTTPS 降级与 HTML 错误页，且安装前强制通过 SHA-256 完整性校验。
- 正式发版强制校验固定签名证书 SHA-256（`55cc8b6abe41aa368ff7ceb8d4c39505d6817ab810bdd8abffc673048b930cb6`）且 `isDebuggable = false`。
- 源码遵循 GPL-3.0，但启动图标排除在商业/再授权范围外；AGPL-3.0 运行时图标源（`StarRailRes`、`ZZZ-Plugin`）仅动态拉取，**禁止提交入库或打入 APK**。

---

## 7. Known Traps

1. **MIUIX 与 Android 8–12 兼容**：`AndroidManifest.xml` 对 `miuix-blur/glass/material` 使用了 `tools:overrideLibrary`；调用模糊或 `RuntimeShader` 前必须做运行时检查（如 `isRuntimeShaderSupported()`）并提供降级样式。
2. **禁止切游戏时重建 `ThemeController`**：`HoYoGachaTheme` 仅以 `darkTheme` 作为 `remember` key，切游戏只局部替换 `GachaColors.gameAccent(game)`，避免玻璃着色器与整棵界面树重绘掉帧。
3. **横向滚动手势冲突**：4 Tab 内所有横向滚动组件必须叠加 `consumeHorizontalNestedScroll()` 或 `blockParentHorizontalSwipe()`，防止误切顶层 Tab。
4. **系统导航模式与三键栏色带**：修改底栏或系统栏时需保留 `MainActivity.applyEdgeToEdgeSystemBars()` 的全透明栏与 `isNavigationBarContrastEnforced = false`（API 29+），且导航模式探测需兼顾横屏左右 inset。
5. **米游社风控与接口怪癖**：
   - 风控码为 `1034 / 5003 / 10035 / 10041`；绝区零小组件兼容 `s2_bounty_commission`；Geetest 工具头官方拼写为 `x-rpc-tool-verison`。
   - `device-fp/api/getFp` 必须校验 `data.code == 200`，不得缓存全零或失败指纹。
   - 自动实时便笺刷新与每日 `00:05` 自动签到均受 30 分钟冷却保护，切勿移除冷却以免触发高频风控。
   - 实时便笺展示约定：原神固定按 `每日委托 → 探索派遣 → 洞天财瓮 → 砺行修远`（后接周本减半）排序；星铁已移除官方下线的「委托派遣」栏。
6. **绝区零官方开服接口分片与延迟**：`nap_gacha_record` 单次最多查 10 个版本，需分片拉取并处理 `-100` 刷新重试；官方统计约有 1 小时延迟，概览合并依赖 `(itemId, epochSecond)` 一对一匹配并叠加本地新抽。
7. **Room Schema 与 R8 混淆**：
   - `AppDatabase` 未开启破坏性迁移，改表结构必须递增版本并编写无损 `Migration`。
   - Release 启用 R8 与 `zh` 资源裁剪，新增 `@Serializable` 模型或 WebView `@JavascriptInterface` 时须确认匹配 `app/proguard-rules.pro`。
8. **CI 发版脚本正则依赖**：`.github/workflows/release.yml` 与 `.github/scripts/` 通过正则解析 `app/build.gradle.kts` 的 `versionName` / `versionCode` 以及 `CHANGELOG.md` 的 `## [vX.Y.Z]` 标题，调整格式前需同步检查脚本。
9. **特殊 `compileSdk 37.2` 配置**：未安装 `platforms;android-37.2` 时 Gradle 会直接配置失败；`gradle.properties` 中保留 `android.overridePathCheck=true` 与 AGP 告警抑制项。
