# AGENTS.md — HoYo Wish (`HoYoGacha`)

> 初稿说明：本文档基于仓库当前代码、构建配置与提交历史生成。每条规则末尾括号内标注依据来源（文件路径或 commit），未在仓库中找到明确依据的推断均标注 `ASSUMPTION`。

---

## Project scope

- **项目定位**：原生 Android 抽卡记录管理、三游实时便笺与每日福利签到应用（对外品牌名 **HoYo Wish**，仓库名 `HoYoGacha`），支持《原神》（含千星奇域 `hk4e_ugc`）、《崩坏：星穹铁道》（`hkrpg`）与《绝区零》（`nap`），兼容 UIGF v4.2 / v4.1 / v4.0 与 SRGF v1.0（`README.md`、`app/src/main/res/values/strings.xml`、`commit e67a9bc`）。
- **核心工具链版本**：
  - **AGP**：`9.4.1`（`gradle/libs.versions.toml`）
  - **Kotlin**：`2.5.0`（`kotlin-compose`、`kotlin-serialization` 插件均复用此版本，`gradle/libs.versions.toml`）
  - **KSP**：`2.3.16`（用于 Room 注解处理，`gradle/libs.versions.toml`、`app/build.gradle.kts`）
  - **Gradle Wrapper**：`9.6.0`（`gradle/wrapper/gradle-wrapper.properties`）
  - **Compose BOM**：**未声明 Compose BOM**；项目通过 `org.jetbrains.kotlin.plugin.compose` (`2.5.0`) 开启 Compose，并由 `compose-miuix-ui/miuix` (`0.9.5-rc06`) 及 `androidx.activity:activity-compose` (`1.13.1`)、`androidx.lifecycle:lifecycle-*-compose` (`2.11.0`)、`androidx.navigationevent:navigationevent-compose` (`1.2.0`)、`io.coil-kt:coil-compose` (`2.7.0`) 传递引入 Compose 依赖（`gradle/libs.versions.toml`、`app/build.gradle.kts`）。
  - **SDK 与 JVM 目标**：`compileSdk = 37`（`minorApiLevel = 2`，即 `37.2`）、`minSdk = 26`、`targetSdk = 37`、`versionCode = 220`、`versionName = "2.2.0"`、Java/Kotlin `JVM_17`（`app/build.gradle.kts`）。
- **模块划分**：
  - 当前为**单模块 Gradle 项目**，仅包含 `:app`，无独立的 `:domain` / `:data` / `:feature` Gradle 子模块（`settings.gradle.kts`）。
  - 逻辑职责在 `:app` 内按包路径分层（`app/src/main/java/com/hoyogacha/app/`、`README.md`）：
    - `com.hoyogacha.app`（根包）：应用入口与依赖容器 `HoYoGachaApplication`、单 Activity 宿主与顶层导航 `MainActivity`。
    - `data/local`：Room 数据库 `AppDatabase`（`v2`）、DAO（`GachaDao`）、实体（`GachaAccountEntity`、`GachaRecordEntity`、`ZzzOfficialBannerSummaryEntity`、`ZzzOfficialSRankRecordEntity`）、偏好与缓存存储（`UserPreferencesStore`、`DailyNoteCacheStore`、`CheckInCacheStore`）及 Keystore 加密凭证存储（`PassportSessionStore`）。
    - `data/remote`：抽卡 API（`GachaApiClient`、`GachaUrlParser`）、云游戏抓链提取（`CloudGameUrlExtractor`）、米游社通行证/便笺/签到/绝区零官方开服统计客户端（`PassportRemoteClient`、`DailyNoteRemoteClient`、`CheckInRemoteClient`、`ZzzOfficialGachaRemoteClient`）、图标目录（`ItemIconRepository`）、多源更新检查（`AppUpdateChecker`）。
    - `data/repository`：`GachaRepository`，协调 `GachaDao`、`GachaApiClient`、`GachaUrlParser`、`UigfV4Codec`，负责抽卡同步、合并去重、UIGF 导出导入、ZZZ 官方表隔离写入及启动清理。
    - `domain`：纯业务逻辑与编解码（`GachaStatisticsCalculator`、`OffBannerRules`、`UigfV4Codec`）。
    - `model`：领域模型与枚举（`GameType`、`GachaModels`、`DailyNoteModels`、`CheckInModels`）。
    - `ui`：根状态容器 `MainViewModel`、系统导航模式探测 `SystemNavigationMode`，以及 `screens/`（`OverviewScreen`、`SyncScreen`、`ProfileScreen`、`AboutScreen`）、`components/`（图表、头像、二维码、内联图标 `AppIcons`、手势修饰符、云游戏与 Geetest WebView 弹窗）、`theme/`（`HoYoGachaTheme`、`GachaColors`）。
- **变体与共存**：Release 包名 `com.hoyogacha.app`（名称 `HoYo Wish`）；Debug 构建附加 `applicationIdSuffix = ".rc"`，包名 `com.hoyogacha.app.rc`（名称 `HoYo Wish RC`），支持测试版与正式版同机并存（`app/build.gradle.kts`、`app/src/main/res/values/strings.xml`、`app/src/debug/res/values/strings.xml`、`commit 43a9b00`）。

---

## Setup

- **JDK**：本地编译要求 **JDK 17+**（`build.ps1` 默认指向 `jdk-17`，`README.md` 标明 JDK 17+；GitHub Actions CI 使用 Temurin **JDK 21**，`.github/workflows/release.yml`）。
- **Android SDK 组件**：需安装 `platforms;android-37.2`、`build-tools;36.0.0` 与 `build-tools;37.0.0`，并接受 SDK licenses（`.agents/environment.json`、`.github/workflows/release.yml`、`commit 3cb544e`）。
- **环境变量**：配置 `ANDROID_HOME` / `ANDROID_SDK_ROOT` 与 `JAVA_HOME`（`.agents/environment.json`、`build.ps1`）。
- **正式签名配置（仅 Release 发版需要）**：通过环境变量 `RELEASE_STORE_FILE`、`RELEASE_STORE_PASSWORD`、`RELEASE_KEY_ALIAS`、`RELEASE_KEY_PASSWORD` 注入；本地未配置时 `assembleRelease` 会自动回退为 debug 签名，若设置 `REQUIRE_RELEASE_SIGNING=true`（CI 默认）则缺失签名文件直接失败（`app/build.gradle.kts`、`.github/workflows/release.yml`）。
- **仓库与依赖源**：Gradle 仅允许 `google()`、`mavenCentral()`（插件另含 `gradlePluginPortal()`），并启用 `RepositoriesMode.FAIL_ON_PROJECT_REPOS`（`settings.gradle.kts`）。

---

## Commands

- **运行全部本地单元测试（Linux / macOS）**：
  ```bash
  ./gradlew --no-daemon :app:testDebugUnitTest
  ```
  （`README.md`、`.agents/environment.json`、`.github/workflows/release.yml`）
- **构建 Debug APK**（完成后自动触发 `copyVersionedDebugApk`，产出 `app/build/outputs/apk/debug/app-debug-v<versionName>.apk`）：
  ```bash
  ./gradlew --no-daemon :app:assembleDebug
  ```
  （`app/build.gradle.kts`、`README.md`）
- **构建 Release APK**（开启 R8 代码与资源压缩，完成后自动触发 `copyVersionedReleaseApk`，产出 `app/build/outputs/apk/release/app-release-v<versionName>.apk`）：
  ```bash
  ./gradlew --no-daemon :app:assembleRelease
  ```
  （`app/build.gradle.kts`、`README.md`）
- **Windows PowerShell 快捷脚本**：
  ```powershell
  .\build.ps1            # 单元测试 + Debug APK
  .\build.ps1 -Task test # 仅单元测试
  .\build.ps1 -Task apk  # 仅 Debug APK
  ```
  （`build.ps1`、`README.md`）
- **CI 发布与元数据同步**：推送 `v*` 标签或手动触发 `.github/workflows/release.yml`（执行单测、R8 Release 构建、固定签名 SHA-256 校验、发布 GitHub Release 并运行 `.github/scripts/publish_update_metadata.py` 同步 `gh-pages` 与 Gitee 镜像）；单独补同步元数据使用 `.github/workflows/sync-update-metadata.yml`（`.github/workflows/release.yml`、`.github/workflows/sync-update-metadata.yml`、`commit f013746`、`commit 7653819`）。
- **静态检查（ASSUMPTION）**：仓库未配置 Ktlint / Detekt / Spotless，如需运行 Android Lint 可尝试 `./gradlew --no-daemon :app:lintDebug`（`build.gradle.kts`、`app/build.gradle.kts`，`ASSUMPTION`：CI 中未运行该命令）。

---

## Architecture rules

- **手动依赖注入（无 Hilt / Koin）**：所有长生命周期单例在 `HoYoGachaApplication` 中通过 `by lazy` 延迟初始化，在 `MainActivity` 中通过 `MainViewModel.Factory` 显式注入到 `MainViewModel`，不引入 Hilt/Koin/Dagger 注解或容器（`HoYoGachaApplication.kt`、`MainActivity.kt`、`MainViewModel.kt`、`gradle/libs.versions.toml`）。
- **ViewModel 与数据层调用关系（无独立 UseCase 层）**：
  - 全应用采用单一根 ViewModel `MainViewModel`，无 `*UseCase` 层（`app/src/main/java/com/hoyogacha/app/`、`MainViewModel.kt`）。
  - `MainViewModel` 直接协调 `GachaRepository`、`ItemIconRepository`、各本地 `*Store`（`UserPreferencesStore`、`PassportSessionStore`、`DailyNoteCacheStore`、`CheckInCacheStore`）、各远端 `*RemoteClient` / `AppUpdateChecker`，以及纯函数工具 `GachaStatisticsCalculator`、`GachaUrlParser`（`MainViewModel.kt`）。
  - `GachaRepository` 负责抽卡库读写、增量同步、UIGF 编解码与 ZZZ 官方统计表写入；新增纯统计/规则逻辑优先放入 `domain/` 下的纯 Kotlin `object` 或类，不依赖 Android Framework，便于 JVM 单测（`GachaRepository.kt`、`domain/`）。
  - `ui/screens/*Screen.kt` 保持状态提升（state hoisting），仅接收 `uiState: MainUiState`（或子状态）与事件回调 lambda，不直接引用 `MainViewModel` 或 `GachaRepository`（`MainActivity.kt`、`OverviewScreen.kt`）。
- **状态管理（StateFlow + SharedFlow，禁止 LiveData）**：
  - 状态管理完全基于 Kotlin Coroutines Flow；`MainViewModel` 将私有 `MutableStateFlow` 与 Room/Store 流经 `combine` + `flatMapLatest` + `flowOn(Dispatchers.Default)` 汇总为单一 `val uiState: StateFlow<MainUiState>`（`SharingStarted.WhileSubscribed(5000)`），UI 层通过 `collectAsStateWithLifecycle()` 收集（`MainViewModel.kt`、`MainActivity.kt`）。
  - 一次性提示消息（Snackbar）通过 `MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)` / `events: SharedFlow<UiEvent>` 发送，不放入持久 `MainUiState`（`MainViewModel.kt`、`MainActivity.kt`）。
  - 页面局部瞬态 UI 状态（如筛选展开、当前子 Tab、图表展开）留在 Composable 的 `remember` / `rememberSaveable` 中（`OverviewScreen.kt`、`MainActivity.kt`）。
  - 项目不使用 `LiveData`（全仓检索确认，`app/src/main/java/`）。
- **导航方式（HorizontalPager + 自适应底栏，无 NavHost）**：
  - 未使用 Jetpack Navigation（`NavHost` / `NavController`）；顶层 4 个页面（`AppTab.OVERVIEW / SYNC / PROFILE / ABOUT`）由 `HorizontalPager` + MIUIX `PagerNavigationSpringSpec` / `springAnimateToPage` 驱动（`MainActivity.kt`）。
  - 底部导航栏由 `rememberUseFloatingNavigationBar()` 自动适配系统导航模式：全面屏手势模式使用悬浮 `GlassNavigationBar`，经典三键/双键模式回退全宽 `NavigationBar`（支持 `textureBlur`）（`MainActivity.kt`、`SystemNavigationMode.kt`、`commit 43a9b00`）。
  - 通过 `LocalNavigationEventDispatcherOwner` 提供导航返回事件支持，配合 Manifest 的 `enableOnBackInvokedCallback="true"`（`MainActivity.kt`、`AndroidManifest.xml`）。
  - 辅助流程（云游戏抓链、Geetest 验证、更新提示等）以全屏或模态 `Dialog` / `GlassDialog` 承载，不新增独立 `Activity`（`MainActivity.kt`、`CloudGameWebViewDialog.kt`、`GeetestVerifyWebViewDialog.kt`、`AndroidManifest.xml`）。
- **冷启动分层预热原则**：
  - `HoYoGachaApplication.onCreate()` 仅触发 `userPreferencesStore` 预热，禁止在启动主线程触碰 Room、Keystore 或图库磁盘 JSON（`HoYoGachaApplication.kt`、`CHANGELOG.md`）。
  - `MainViewModel.init` 分阶段后台执行：立即 IO 加载本地图库缓存 → 延迟 `800ms` 做数据库清理 / Keystore 加载 / 便笺缓存回填 → 延迟 `1000ms` 预热非当前游戏与明细 Tab → 延迟 `1500ms` 异步刷新远端图库；`MainActivity` 首帧 `HorizontalPager.beyondViewportPageCount = 0`，`1500ms` 后升至 `1`（`MainViewModel.kt`、`MainActivity.kt`）。
- **ZZZ 官方开服 S 级数据与 UIGF 物理隔离（红线）**：
  - 米游社绝区零开服 S 级统计只能写入 `zzz_official_banner_summary` 与 `zzz_official_s_records`，**严禁写入 `gacha_records`**；UIGF 导出严禁读取这两张隔离表；概览明细混排仅作内存投影（`ZzzOfficialGachaEntities.kt`、`GachaDao.kt`、`GachaRepository.kt`、`MainViewModel.kt`、`commit 9eb786c`、`commit d5f399b`）。
  - 删除绝区零账号时必须通过 `GachaDao.deleteAccountAndRecords()` 级联清理 `gacha_records` 与两张 ZZZ 官方表（`GachaDao.kt`）。

---

## Code conventions

- **包名与文件命名**：
  - 根包名固定为 `com.hoyogacha.app`，即使应用对外品牌已更名为 HoYo Wish，也不得更改 `namespace` / Release `applicationId` 或数据库名 `hoyogacha.db` / Keystore 别名 `hoyogacha_passport_aes_key`，以保证覆盖升级不丢数据（`app/build.gradle.kts`、`AppDatabase.kt`、`PassportSessionStore.kt`、`CHANGELOG.md`、`commit e67a9bc`）。
  - 类后缀约定：Room 实体 `*Entity`、DAO `*Dao`、本地键值存储 `*Store`、网络客户端 `*RemoteClient` / `*ApiClient`、仓库 `*Repository`、页面 `*Screen`、弹窗 `*Dialog`、单测 `*Test`（`app/src/main/java/com/hoyogacha/app/`、`app/src/test/java/com/hoyogacha/app/`）。
- **Kotlin 与 Compose 规范**：
  - 遵循官方 Kotlin 代码风格（`gradle.properties`: `kotlin.code.style=official`）。
  - 所有传入 Compose UI 的数据类、状态切片、Room 实体及模型类标注 `@Immutable`，避免不必要重组（`MainViewModel.kt`、`GachaAccountEntity.kt`、`GachaRecordEntity.kt`、`ZzzOfficialGachaEntities.kt`、`PassportSessionStore.kt`、`AppUpdateChecker.kt`、`GameType.kt`）。
  - UI 组件优先使用 `compose-miuix-ui/miuix`（`Scaffold`、`GlassTopAppBar`、`GlassNavigationBar`、`NavigationBar`、`Card`、`Text`、`TextButton`、`GlassDialog`、`ArrowPreference` 等），图标内联在 `AppIcons.kt` 中（不引入体积庞大的 `material-icons-extended`）（`app/build.gradle.kts`、`AppIcons.kt`、`NOTICE`、`CHANGELOG.md`）。
  - 异步网络/IO 操作统一在函数内部切 `withContext(Dispatchers.IO)` 并以 `Result<T>` 或 `sealed interface` 显式返回结果，避免把未捕获异常直接抛给 UI（`GachaRepository.kt`、`PassportRemoteClient.kt`、`CheckInRemoteClient.kt`、`ZzzOfficialGachaRemoteClient.kt`）。
  - 为纯逻辑测试需要暴露给同模块测试的构造函数或辅助方法使用 `internal`（而非放宽为 `public`），键值存储通过 `KeyValuePrefs` 接口抽象以支持内存 Fake 注入（`UserPreferencesStore.kt`、`DailyNoteCacheStore.kt`、`CheckInCacheStore.kt`、`AppUpdateChecker.kt`、`PassportSessionStore.kt`）。
- **文案与游戏术语一致性**：
  - 按游戏区分文案与类别排序：原神（`角色 → 武器`）、崩坏：星穹铁道（简称「星铁」，`角色 → 光锥`）、绝区零（`代理人 → 音擎 → 邦布`），搜索占位符按 `GameType.recordsSearchPlaceholder` 区分，中文标点统一使用全角冒号（`GameType.kt`、`CHANGELOG.md`、`commit 43a9b00`、`commit ad3b66d`）。
- **Git Commit 风格（基于最近 20 条提交 `ed195c0..d5f399b`）**：
  - **主流格式（18/20）**：采用 Conventional Commits 风格，常见类型：`feat:`（4）、`fix:` / `fix(ui):`（2）、`chore:` / `chore(ci):`（3）、`release:`（9）。
  - **语言与格式习惯**：
    - 开发提交（`feat` / `fix` / `chore`）使用**英文祈使句**，可选 scope 如 `(ui)` / `(ci)`；预发布候选提交常在末尾标注 `(vX.Y.Z-rcN)`（例：`9eb786c`、`a345bb5`、`e47976c`、`f79ca99`、`ed195c0`）。
    - 近期正式发布提交格式为 `release: vX.Y.Z — <中文摘要>`（例：`d5f399b`、`4b22518`、`f013746`、`ed8c555`）；更早期曾用 `release: HoYo Wish / HoYoGacha vX.Y.Z (<英文摘要>)`（例：`43a9b00`、`e67a9bc`、`22c9e1c`）。
    - 偶有 2 条无前缀英文提交用于轻量 README 修订（`34d1fba`、`07cac66`）；新提交建议统一遵循 Conventional Commits（`ASSUMPTION`：仓库未设 commitlint 强制校验）。
- **行尾换行符注意**：仓库历史中部分文件为 CRLF（如 `app/build.gradle.kts`、`MainViewModel.kt`、`DailyNoteRemoteClient.kt`、`PassportRemoteClient.kt`、`GeetestVerifyWebViewDialog.kt`、`CHANGELOG.md`），其余为 LF；编辑时保持原文件行尾风格，避免产生全文件噪音 diff（仓库文件实测）。

---

## Testing

- **测试框架与位置**：仅包含本地 JVM 单元测试（`app/src/test/java/com/hoyogacha/app/`），使用 **JUnit 4**（`junit:junit:4.13.2`）；目前**无 `androidTest` 目录**、无 Robolectric/MockK/Mockito 依赖（`gradle/libs.versions.toml`、`app/build.gradle.kts`、目录结构）。
- **现有 13 个测试套覆盖范围**（`app/src/test/java/com/hoyogacha/app/`）：
  - 统计与规则：`GachaStatisticsCalculatorTest`、`ZzzOfficialGachaTest`、`UigfV4CodecTest`、`GameTypeAndNavigationTest`
  - 解析与同步：`GachaUrlParserTest`、`CloudAndApiSyncTest`、`PassportSessionRulesTest`、`ItemIconRepositoryTest`
  - 便笺、签到与更新：`DailyNoteParserTest`、`DailyNoteCacheStoreTest`、`CheckInTest`、`AppUpdateCheckerTest`、`UserPreferencesStoreTest`
- **测试编写规范**：
  - 方法名采用 `targetOrScenario_expectedBehavior` 格式（例：`mergedStats_deduplicatesOverlapFixesCutoffPityContinuesFiftyFiftyAndHandlesLag`）（`app/src/test/java/com/hoyogacha/app/*Test.kt`）。
  - 网络与存储测试不发真实外网请求、不依赖 Android 运行时：通过内存 `KeyValuePrefs` 实现、OkHttp 自定义 `Interceptor` / 静态 JSON 解析方法与可注入 `clock: () -> Long` 验证（`AppUpdateCheckerTest.kt`、`UserPreferencesStoreTest.kt`、`ZzzOfficialGachaTest.kt`）。
  - 每次提交或发版前必须保证 `./gradlew --no-daemon :app:testDebugUnitTest` 全部通过（`.github/workflows/release.yml`、`.agents/environment.json`）。

---

## Security boundaries

- **AndroidManifest 权限与暴露面**（`app/src/main/AndroidManifest.xml`）：
  - **已声明权限**：
    - `android.permission.INTERNET`：抽卡记录同步、米游社通行证/便笺/签到、云游戏与 Geetest WebView、运行时图标目录、手动检查更新（`AndroidManifest.xml`、`README.md`）。
    - `android.permission.ACCESS_NETWORK_STATE`：声明于 `AndroidManifest.xml`；主源码未直接引用 `ConnectivityManager`（`ASSUMPTION`：供 Coil 等网络库监听连接状态使用，移除前需验证运行期影响）。
    - **严禁新增不必要权限**（例如更新检查故意跳转系统浏览器下载 APK 以避免 `REQUEST_INSTALL_PACKAGES` 等额外权限，`AppUpdateChecker.kt`、`CHANGELOG.md`）。
  - **包可见性 `<queries>`**：仅声明 `com.mihoyo.hyperion`，用于保存二维码后唤起米游社 App 扫码（`AndroidManifest.xml`、`QrCodeTools.kt`）。
  - **组件暴露与 `intent-filter`**：仅 `.MainActivity` 为 `android:exported="true"`，且仅声明标准桌面启动器 `intent-filter`（`ACTION_MAIN` + `CATEGORY_LAUNCHER`）；无其他 Activity、Service、Receiver、Provider 或自定义 Deep Link（`AndroidManifest.xml`）。
  - **禁用系统备份**：`android:allowBackup="false"`，禁止云备份或 `adb backup` 导出本地数据库与加密偏好（`AndroidManifest.xml`、`SECURITY.md`）。
- **凭证与 `authkey` 防护**：
  - 米游社凭证（`stoken` / `ltoken` / `cookieToken`）必须经 Android Keystore `AES-256-GCM` 加密存入 `PassportSessionStore`；若 Keystore 不可用必须 **fail-closed** 拒绝明文落盘，并将失败 `Result` 上报 UI（`PassportSessionStore.kt`、`SECURITY.md`）。
  - 含临时 `authkey` 的抽卡链接**严禁持久化到数据库**（`GachaAccountEntity.lastUrl` 恒写空串，且启动时自动清理旧版遗留 `lastUrl`），且不要在日志/异常/Issue 中输出真实凭证（`GachaRepository.kt`、`SECURITY.md`）。
  - 已废弃国际服 `OS_HOYOLAB` 登录态，`PassportSessionStore.decodeSupportedSessions()` 读取时会自动清除旧版残余数据（`PassportSessionStore.kt`、`commit e67a9bc`）。
- **WebView 加固边界**：
  - `CloudGameWebViewDialog` 与 `GeetestVerifyWebViewDialog` 均强制 `allowFileAccess = false`、`allowContentAccess = false`、`mixedContentMode = MIXED_CONTENT_NEVER_ALLOW`（`CloudGameWebViewDialog.kt`、`GeetestVerifyWebViewDialog.kt`、`SECURITY.md`）。
  - `CloudGameWebViewDialog`：仅对受信任官方域名（`mihoyo.com` / `miyoushe.com` / `hoyoverse.com` / `hoyolab.com`）授予 `RESOURCE_PROTECTED_MEDIA_ID` DRM 权限；`shouldOverrideUrlLoading` 仅放行 `https://`、`weixin://`、`alipays://` 及清空 `component`/`selector` 且包名在 `ALLOWED_INTENT_PACKAGES`（微信 `com.tencent.mm` / 支付宝 `com.eg.android.AlipayGphone`）内的 `intent://`，屏蔽 `file://`、`content://`、`javascript:`、`http://`（`CloudGameWebViewDialog.kt`、`CloudGameUrlExtractor.kt`）。
  - `GeetestVerifyWebViewDialog`：对 `gt` / `challenge` 执行正则校验 `^[A-Za-z0-9_-]{8,128}$`，导航白名单限定 `geetest.com` / `mihoyo.com` / `miyoushe.com` 且仅允许 `https`；**严禁实现任何自动过码或 CAPTCHA 绕过逻辑**（`GeetestVerifyWebViewDialog.kt`、`CheckInRemoteClient.kt`）。
- **更新检查与签名完整性**：
  - 更新检查仅由用户在「关于」页手动触发，不自动联网；所有镜像源返回的 `releaseUrl` 与 `apkDownloadUrl` 必须经 `sanitizeRepoUrl` 强制校验属于 `https://github.com/AnieelexZ/HoYoGacha/`，防止第三方镜像劫持下载链接（`AppUpdateChecker.kt`、`CHANGELOG.md`）。
  - 正式发版强制校验固定签名证书 SHA-256：`55cc8b6abe41aa368ff7ceb8d4c39505d6817ab810bdd8abffc673048b930cb6`，且禁止打入 `application-debuggable`（`.github/workflows/release.yml`、`README.md`）。
- **开源合规与资产边界**：
  - 源码遵循 GPL-3.0，但启动图标（`ic_launcher_background.xml`、`ic_launcher_foreground.webp`、`ic_launcher_monochrome.xml`）明确排除在 GPL-3.0 商业/再授权范围外；AGPL-3.0 运行时图标源（`StarRailRes`、`ZZZ-Plugin`）仅由客户端动态拉取，**禁止提交到仓库或打入 APK**（`NOTICE`、`README.md`）。
  - 密钥文件（`*.keystore`、`*.jks`、`*.p12`、`*.pem`、`local.properties`、`google-services.json`）已被 `.gitignore` 忽略，严禁提交入库（`.gitignore`）。

---

## Known traps

1. **MIUIX 扩展库 `overrideLibrary` 与 Android 8–12 兼容**：`AndroidManifest.xml` 使用 `tools:overrideLibrary="top.yukonga.miuix.kmp.blur,top.yukonga.miuix.kmp.glass,top.yukonga.miuix.kmp.material"` 强行兼容 `minSdk = 26`。调用模糊/液态玻璃/RuntimeShader 能力时必须做运行时能力检查（如 `isRuntimeShaderSupported()`）并提供降级样式，否则在 API 26–32 设备上可能异常（`AndroidManifest.xml`、`MainActivity.kt`）。
2. **禁止在切换游戏时重建 `ThemeController`**：`HoYoGachaTheme` 刻意保持单个与 `darkTheme` 绑定的 `ThemeController`，切游戏仅局部使用 `GachaColors.gameAccent(game)`；若把 `selectedGame` 放进 `ThemeController` 的 `remember` key，会导致 MIUIX 玻璃着色器和整棵界面树重绘掉帧（`Theme.kt`）。
3. **外层 `HorizontalPager` 与内部横向滑动冲突**：所有嵌套在 4 Tab 页面内的横向滚动组件（筛选 Chip 行、横向高星条、搜索筛选卡片）必须叠加 `consumeHorizontalNestedScroll()` 或 `blockParentHorizontalSwipe()`，否则滑动到边缘时会误触发顶层 Tab 切换（`GestureModifiers.kt`、`OverviewScreen.kt`、`CHANGELOG.md`、`commit 43a9b00`）。
4. **系统导航模式切换与经典三键底栏割裂**：MIUI/HyperOS 与 AOSP 对全面屏手势的标记并不一致，`SystemNavigationMode.kt` 综合了 `navigation_mode`、`force_fsg_nav_bar`、`config_navBarInteractionMode` 与实时 `WindowInsets`；修改底栏或状态栏样式时需保留 `MainActivity.applyEdgeToEdgeSystemBars()` 中的透明栏与 `isNavigationBarContrastEnforced = false`（API 29+），避免经典三键栏出现色带割裂（`SystemNavigationMode.kt`、`MainActivity.kt`、`commit 43a9b00`）。
5. **米游社风控码、设备指纹与拼写怪癖**：
   - 风控码集合为 `1034 / 5003 / 10035 / 10041`，国服便笺会回退官方小组件接口，其中绝区零兼容 `s2_bounty_commission`，星铁需兼容官方字段拼写 `accepted_epedition_num`，Geetest 请求头中工具版本字段名按官方接口为 `x-rpc-tool-verison`（`DailyNoteRemoteClient.kt`、`CHANGELOG.md`、`commit ed8c555`、`commit f79ca99`）。
   - `device-fp/api/getFp` 必须校验 `data.code == 200`，绝不能缓存全零或失败指纹（`DailyNoteRemoteClient.kt`、`CHANGELOG.md`）。
   - 自动实时便笺刷新受 30 分钟冷却保护（含失败冷却，持久化于 `DailyNoteCacheStore`），且仅在 `ON_STOP` 兜底落盘快照；勿移除该冷却以免高频触发风控（`DailyNoteCacheStore.kt`、`MainActivity.kt`、`CHANGELOG.md`）。
6. **绝区零官方开服接口限制与延迟**：`nap_gacha_record` 单次查询最多传 10 个版本（`vers <= 10`），需分片拉取并处理 `-100` 凭据刷新重试；官方统计约有 1 小时延迟，概览合并时依赖 `(itemId, epochSecond)` 一对一消费匹配（兼容同秒十连多金）并叠加本地新抽（`ZzzOfficialGachaRemoteClient.kt`、`GachaStatisticsCalculator.kt`、`CHANGELOG.md`、`commit 9eb786c`）。
7. **Room Schema 无破坏性回退与 R8 混淆**：
   - `AppDatabase` 当前 `version = 2`、`exportSchema = false`，未开启 `fallbackToDestructiveMigration()`；任何表结构修改都必须递增版本并编写无损 `Migration` 注册到 `addMigrations(...)`（`AppDatabase.kt`）。
   - Release 启用 `isMinifyEnabled = true` + `isShrinkResources = true`，新增 `@Serializable` 数据类或反射入口须确认匹配 `app/proguard-rules.pro` 规则（`app/build.gradle.kts`、`app/proguard-rules.pro`）。
8. **API 26–28 保存二维码到相册的存储权限缺口**：`QrCodeTools.saveQrBitmapToGallery()` 在 `Build.VERSION.SDK_INT < Q`（Android 8/9）分支直接写公共外部存储 `Pictures/HoYoWish`，但 `AndroidManifest.xml` 未声明 `WRITE_EXTERNAL_STORAGE`（`maxSdkVersion="28"`），在 API 26–28 设备上该路径可能因权限拒绝返回 `false`（`QrCodeTools.kt`、`AndroidManifest.xml`，`ASSUMPTION`：尚未在 API 26–28 实机验证）。
9. **文档与实现存在少量过时表述**：`README.md` 仍写有 `ART Baseline Profile` 与外部域名 `api.github.com`，但仓库内目前无 `baseline-prof.txt` / `profileinstaller` 依赖，且 `v2.1.0` 起更新检查已停用 `api.github.com` 改走 5 路静态元数据镜像（`README.md`、`app/build.gradle.kts`、`gradle/libs.versions.toml`、`AppUpdateChecker.kt`、`CHANGELOG.md`）。
10. **发版脚本对 `CHANGELOG.md` 与 `app/build.gradle.kts` 格式有正则依赖**：`.github/workflows/release.yml` 与 `.github/scripts/{extract_release_notes.py,publish_update_metadata.py}` 通过正则解析 `versionName`、`versionCode` 以及 `CHANGELOG.md` 的 `## [vX.Y.Z]` 分节，改动版本声明格式或变更日志标题格式前需同步检查脚本（`.github/workflows/release.yml`、`.github/scripts/`）。
11. **特殊 `compileSdk 37.2` 与 AGP 选项**：`app/build.gradle.kts` 使用 `compileSdk { version = release(37) { minorApiLevel = 2 } }`，`gradle.properties` 配置了 `android.overridePathCheck=true` 与 `android.sync.suppressAgpWarnings=UNSUPPORTED_PROJECT_OPTION_USE`；在未安装 `platforms;android-37.2` 的环境下 Gradle 会直接配置失败（`app/build.gradle.kts`、`gradle.properties`、`.agents/environment.json`）。
