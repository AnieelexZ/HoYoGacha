# 更新日志（CHANGELOG）

本项目所有重要变更均记录于此文件。

## [v2.4.1-rc2] - 2027-01-02

`versionCode = 236` · 预发布测试版（最低支持 Android 8.0 / API 26）

### 视觉细节与物理动效打磨
- **头像视觉去描边**：移除 `ItemAvatar` 外围 `1.2.dp` 描边与 `borderColor` 定义，保留圆角裁切与稀有度/捕获明光专属渐变底色（`GachaColors.CapturingRadianceBrush`），全局头像视觉更通透干净。
- **原神「捕获明光」多处视觉统一与防截断**：
  - `OverviewScreen.kt` 的 `BannerAnalysisCard` 将「明光 ×N」改为完整文案「捕获明光 ×N」，并将「下个大保底」与「捕获明光 ×N」徽章移至标题行下方独立横向徽章栏，防止窄屏下挤压卡池名与右侧「共 N 抽 / 明细」；
  - `Charts.kt` 的 `HighRankHorizontalStrip` 移除捕获明光右上角「明光」文字角标（保留头像专属渐变底色及「歪」「保」角标）；
  - `PityHistoryBarChart` 为捕获明光出金使用 `GachaColors.CapturingRadianceBrush` 渐变柱体、`ratio <= 0.22f` 外部抽数使用 `GachaColors.CapturingRadianceViolet`，右侧补齐「捕获明光」徽章并按同卡池统一 `58.dp` 最小列宽对齐两段柱状图右边界。
- **高频 Tab 双边果冻弹簧指示器（`JellyTabRow`）**：在 `MotionPhysics.kt` 的 `AppMotionSpecs` 新增 `TabLeadingSpring`（`0.76f / 0.24f`）与 `TabTrailingSpring`（`0.82f / 0.36f`），新建 `JellyTabRow.kt` 通过 `drawBehind` 零重组绘制双边弹性药丸指示器（带 `coerceIn` 防过冲保护、`Role.Tab` 语义、文字颜色过渡与 `reduceMotion` 退化 `snap()`），替换 `OverviewScreen.kt` 顶部游戏切换与子页切换两处高频 Tab。
- **折叠卡片箭头 180° 弹簧旋转统一**：将 `OverviewScreen.kt` 柱状图展开按钮与 `ProfileScreen.kt` 每日签到折叠卡片箭头统一改为固定 `AppIcons.ExpandMore` + `animateFloatAsState`（`0f <-> 180f`，`ContentSpring` / `snap()`）驱动 `graphicsLayer { rotationZ = ... }`，并移除 `AppIcons.kt` 中已无引用的 `ExpandLess`。

---

## [v2.4.1-rc1] - 2027-01-02

`versionCode = 235` · 预发布测试版（最低支持 Android 8.0 / API 26）

### 48 小时静默自动检查更新与体验打磨
- **2 天周期静默自动更新检查**：在 `UserPreferencesStore` 新增 `last_auto_update_check_millis` 与 `dismissed_update_tag` 持久化读写；`MainViewModel` 新增 `triggerAutoUpdateCheckIfEligible`（进程内防重入、48 小时周期冷却、异常静默忽略不弹窗/不覆盖状态、同步或极验中不打断）与 `dismissUpdateForVersion`，并在 `MainActivity` 的 `ON_RESUME` 延迟 `2500ms` 挂载触发；手动检查成功时同步刷新检查时间戳且不受忽略版本限制。
- **更新弹窗交互微调**：`AboutScreen` 更新弹窗中点击「暂不更新」记录当前版本不再自动弹窗（点击「后台下载」关闭弹窗不计入忽略），下载失败态主按钮文案改为「重试下载」。

### 网络加速、下载校验加固与安装包精简
- **前瞻兑换码双路并发加速**：`RedeemCodeRemoteClient.fetchForGame` 改用 `coroutineScope` + `async` 并发拉取米游社官方前瞻源与社区镜像源，避免 GitHub raw 备用源超时拖慢官方源返回。
- **下载器响应头拦截增强**：`AppUpdateDownloader` 拦截全部 `text/*` 与 `application/json` 响应，及时切线避免无效流式读取。
- **权限清理与 APK 体积无痛精简**：移除 `AndroidManifest.xml` 中废弃的 `WRITE_EXTERNAL_STORAGE` 声明；`app/build.gradle.kts` 新增 `arm64-v8a` / `armeabi-v7a` ABI 过滤并排除冗余 `META-INF` 与 `kotlin_builtins` 资源（保留 `baseline.prof`、`publicsuffixes.gz` 及 `MainActivity` 所需的 `libs.miuix.material`）；`app/proguard-rules.pro` 新增 `-renamesourcefileattribute SourceFile`。

---

## [v2.4.0] - 2027-01-02

`versionCode = 234` · 正式签名 Release 构建（最低支持 Android 8.0 / API 26）

### 应用内高速镜像更新闭环
- **国内 CDN 镜像分发与多线路自动回退**：发布工作流同步正式版 APK 至 `gh-pages`（经 Fastly jsDelivr、jsDelivr CDN、GitHub Pages 与 GitHub Releases 四线路分发），并在 `latest.json` 中向后兼容提供 `apkMirrorUrls`；客户端内置严格 HTTPS 域名/前缀白名单校验。
- **应用内下载进度条、SHA-256 校验与自动唤起安装**：支持零存储权限私有缓存目录流式下载、实时网速与等宽数字进度展示、后台下载/取消清理及同版本缓存复用；下载完成后自动校验 SHA-256 并唤起系统安装器（未授权「安装未知应用」时自动跳转授权并在返回后接续安装）。

### 前瞻兑换码、原神「捕获明光」与「我的」页优化
- **三游前瞻兑换码自动获取与一键复制**：自动抓取原神、星铁、绝区零有效限时前瞻兑换码（过滤常驻码并内置过期防复活），有码时于「我的」页置顶展示并支持单条/全部复制，无码时顶部零占位。
- **原神 5.0+「捕获明光」判定与视觉标注**：依据社区主流 0–3 计数器判定角色活动祈愿中的「捕获明光」五星，并在头像角标、出货一览、柱状图、卡池标题栏与抽卡明细中统一标注。
- **每日签到布局优化**：将每日签到移至实时便笺下方「日常工具」区块并改为默认收起的可展开卡片。

### 升级说明
- 安装包：`app-release-v2.4.0.apk`（`versionCode = 234`，固定正式签名），支持 `v2.4.0-rc2`、`v2.4.0-rc1`、`v2.3.0` 及更早 CI 正式版直接覆盖安装并保留全部本地数据。

---

## [v2.4.0-rc2] - 2027-01-02

`versionCode = 233` · 预发布测试版（最低支持 Android 8.0 / API 26）

### 国内 CDN 镜像分发与应用内下载安装闭环
- **发布脚本同步 APK 到 `gh-pages` 与多镜像元数据**：更新 `.github/scripts/publish_update_metadata.py`，支持优先读取 `APK_PATH` 或通过 `gh release download` 回退拉取正式版 APK，单提交 `--force` 同步至 `gh-pages` 分支的 `apk/<apk_name>` 并刷新 jsDelivr 缓存，同时在 `latest.json` 中向后兼容新增 `apkMirrorUrls`（依次为 Fastly jsDelivr、jsDelivr CDN、GitHub Pages），Gitee 镜像仓库保持仅托管轻量元数据文件。
- **严格下载白名单与多线路流式下载器**：在 `AppUpdateChecker` 中新增 `apkMirrorUrls` 解析、`preferredDownloadUrls` 及严格的白名单校验函数 `sanitizeDownloadUrl`（仅放行 HTTPS 与 4 类受信任域名/前缀路径，拦截路径穿越、控制字符与 userinfo）；新增 `AppUpdateDownloader` 实现私有缓存目录 `cacheDir/updates/` 零存储权限下载、同版本 SHA-256 缓存复用与旧包自动清理、多线路自动回退、流式 SHA-256 完整性校验、80ms 节流进度与实时网速上报以及取消即时清理 `.part`。
- **应用内下载进度、权限引导与自动唤起安装**：在 `AndroidManifest.xml` 中新增 `REQUEST_INSTALL_PACKAGES` 权限与 `${applicationId}.fileprovider`（`res/xml/file_paths.xml`）；`MainViewModel` 接入 `AppUpdateDownloadState` 状态流与下载/取消/重置控制；`MainActivity` 封装 `launchApkInstall`，未授权「安装未知应用」时自动跳转系统设置并在返回已授权后自动接续拉起系统安装器；`AboutScreen` 更新列表项与 `GlassDialog` 新增 `AnimatedVisibility` 进度条、`tabularNumbers()` 实时线路/网速展示及后台下载/取消/立即安装状态切换。

---

## [v2.4.0-rc1] - 2027-01-02

`versionCode = 232` · 预发布测试版（最低支持 Android 8.0 / API 26）

### 前瞻兑换码一键复制与「我的」页布局优化
- **三游前瞻兑换码自动抓取与缓存防复活**：新增 `RedeemCodeRemoteClient`、`RedeemCodeCacheStore` 与 `RedeemCodeModels`，通过米游社公开前瞻直播接口（`apihub/api/home/new` → `miyolive/index` → `miyolive/refreshCode`，支持官方预告帖与星铁速览帖回退）并辅以 BetterGI（原神）与三月七助手（星铁）限时镜像自动抓取三游有效前瞻兑换码，主动过滤无截止时间的永久常驻码；内置 15 分钟自动刷新节流与 30 天已过期码墓碑记录防止镜像复活过期码，惰性加载且不影响冷启动。
- **「我的」页自适应双态排布与一键复制**：有有效前瞻码时自动置顶展示 `LivestreamRedeemCodesCard`（多游筛选、单条复制、2 条以上支持「复制全部」、分钟级剩余有效期更新与 24 小时内琥珀色提示）；平时无有效前瞻码时顶部零占位，仅在下方「日常工具」区块保留单行紧凑检查入口 `CompactRedeemCodeCheckRow`。
- **每日签到移至便笺下方并支持收起/展开**：将已自动化的每日签到移至实时便笺下方的「日常工具」区块，改为默认收起的 `DailyCheckInCard`，摘要栏展示当前已签进度/待验证状态与手动刷新按钮，点击整行可按 `AppMotionSpecs.ExpandSizeSpring` 平滑展开/收起各角色签到明细（遵循系统减弱动效）。

### 原神「捕获明光」判定与视觉标注
- **社区主流 0–3 计数器判定**：在 `GachaStatisticsCalculator` 中针对原神角色活动祈愿（`301` 与已合并的 `400`）自 5.0 开服时刻（`2024-08-28 06:00:00` UTC+8）起启用 0–3 计数器（初始 `1`、小保底歪 `+1` 上限 `3`、小保底不歪 `-1` 下限 `0`、大保底不变、计数器满 `3` 时下次小保底出 UP 判定为「捕获明光」并重置回 `1`），严格不做下一次小保底状态预测。
- **概览与明细全链路标注**：新增紫粉星辉主题色与渐变画刷（`Theme.kt`），为触发捕获明光的五星在 `ItemAvatar`、出货一览横向条（`明光` 角标）、出金柱状图、卡池标题栏（`明光 ×N` 徽标）与抽卡明细（`捕获明光` 徽标）中统一展示。

---

## [v2.3.0] - 2027-01-02

`versionCode = 231` · 正式签名 Release 构建（最低支持 Android 8.0 / API 26）

### 每日签到、实时便笺与动效体验升级
- **北京时间 00:05 后静默自动每日签到**：支持在每日北京时间 `00:05` 后冷启动或回到前台时于后台静默触发游戏福利签到，避开零点接口高峰且不阻塞首帧；内置每角色 30 分钟冷却，遇人机验证不打断当前操作，签到成功后提示结果。
- **实时便笺展示优化**：原神实时便笺固定按「每日委托 → 探索派遣 → 洞天财瓮 → 砺行修远 → 周本减半」排序；移除米游社官方已下线的星铁「委托派遣」栏目。
- **图表与列表轻量动效及等宽数字对齐**：为卡池卡片与抽卡明细接入平滑重排弹簧动画，补齐环形图/进度条/出金柱状图轻量入场与两段式「展开全部」弹簧撑开（前 10 条不重播、收起不闪缩、严格遵循系统减弱动效）；全局动态数值统一启用等宽数字（`tnum`）。

### 稳定性、性能与安全边界全面加固
- **并发取消与数据安全**：修复同步与绝区零官方统计取消协程后的底层请求残留、同步重入与验证竞态；UIGF 导入新增 25 MB 有界流式读取与轻量格式探测；更新链接拦截路径穿越与非 HTTPS 降级；通行证加密会话支持单条损坏容错。
- **冷启动与列表性能优化**：惰性初始化非首帧依赖，抽卡链接解析与图标加载减负，补齐列表 `contentType` 与稳定 `key`，浅/深色主题补齐启动窗体背景减轻冷启动闪白，精简资源、依赖与 R8 混淆规则。
- **交互与边界修复**：完善同步中返回键拦截、抽卡明细返回栈、120Hz 碰边触感累积、横屏三键导航栏识别及异常链接/权限提示；同步中禁止删除账号并新增更新弹窗「重新检查」。

### 升级说明
- 安装包：`app-release-v2.3.0.apk`（`versionCode = 231`，固定正式签名），支持 `v2.3.0-rc4`、`v2.2.1` 及更早 CI 正式版直接覆盖安装并保留全部本地数据。

---

## [v2.3.0-rc4] - 2027-01-02

`versionCode = 230` · 预发布测试版（最低支持 Android 8.0 / API 26）

### 柱状图「展开全部」动效打磨
- **两段式展开与柱条生长**：将 `OverviewScreen.kt` 的 `BannerAnalysisCard` 内 `PityHistoryBarChart` 拆分为前 10 条（`initialPulls`）与剩余条数（`extraPulls`）两段；点击「展开全部」时前 10 条保持静止不重播，新增的第 11～N 条经 `AnimatedVisibility`（复用 `AppMotionSpecs.ExpandSizeSpring` / `ContentSpring`）弹簧撑开并自动播放一次柱条生长动画，顶部以 `9.dp` 间距与上半段无缝衔接。
- **按钮平滑退场与收起防闪缩**：「展开全部」按钮改为 `AnimatedVisibility` 包裹平滑收起淡出；切换按钮仅在即将展开前重置 `showAllChart = false`，避免已展开全部时点击「收起柱状图」首帧先瞬缩回 10 条；全部过渡统一复用 `expandEnter` / `expandExit` 并在 `reduceMotion` 下回退为 `None`。

---

## [v2.3.0-rc3] - 2027-01-02

`versionCode = 229` · 预发布测试版（最低支持 Android 8.0 / API 26）

### 数据可视化、列表动效与等宽数字优化
- **列表重排弹簧 Token 与平滑重排**：在 `MotionPhysics.kt` 的 `AppMotionSpecs` 中新增 `ListPlacementSpring`（`FolmeSpring(0.92f, 0.35f)` + `IntOffset.VisibilityThreshold`）；为 `OverviewScreen` 的卡池卡片（`visibleBanners`）与抽卡明细（`filteredRecords`）挂载 `Modifier.animateItem(fadeInSpec = null, placementSpec = itemPlacementSpec, fadeOutSpec = null)`，与横向离屏滑切及系统减弱动效互斥隔离；`BannerAnalysisCard` 柱状图展开/收起同步支持 `reduceMotion` 退化为无动画。
- **图表轻量入场与减弱动效回退**：`RarityDonutChart` 新增首次挂载弧度展开与数据切换平滑过渡（不随切游戏归零闪白）；`PityProgressBar` 接入 `reduceMotion` 回退 `snap()`；`PityHistoryBarChart` 通过单 `Animatable` 与 `drawBehind` 绘制柱体圆角矩形宽度（前 8 行轻微错峰），保持基于目标 `ratio` 的布局与数字位置判定，消除动画中途跳位与重排。
- **全局等宽数字对齐**：在 `Charts.kt` 提供 `TextStyle.tabularNumbers()` 扩展，为环形图中心总数与图例、高星横向抽数、柱状图抽数、概览 KPI 数值与副标题、卡池总抽数/垫抽摘要/距硬保底/`StatItem`、筛选统计及抽卡明细时间戳/抽数统一启用 `fontFeatureSettings = "tnum"`。

---

## [v2.3.0-rc2] - 2027-01-02

`versionCode = 228` · 预发布测试版（最低支持 Android 8.0 / API 26）

### 新增功能与实时便笺调整
- **北京时间 00:05 后静默自动每日签到**：`CheckInCacheStore` 新增 `isAfterDailyAutoCheckInWindow`（按 `Asia/Shanghai` 判断 `≥ 00:05`，避开零点接口拥挤）与每角色 30 分钟冷却记录；`MainViewModel` 在冷启动延迟 `2500ms` 后及前台 `ON_RESUME` 延迟 `600ms` 后于 `Dispatchers.IO` 静默执行未签到角色的游戏福利签到，触发人机验证时不弹窗打断（仅标记 `NEED_VERIFY`），成功新签角色后弹出提示，手动点击签到优先取消后台任务。
- **原神与星铁实时便笺调整**：将原神实时便笺指标顺序调整为「每日委托 → 探索派遣 → 洞天财瓮 → 砺行修远 → 周本减半」；移除米游社官方实时便笺已下线且无有效数据的星铁「委托派遣」栏目。

### P2 / P3 性能、稳定性与构建打磨
- **冷启动与列表性能优化**：`MainViewModel.Factory` 将 7 个非首帧依赖改为惰性提供；抽卡链接预览解析切至 `Dispatchers.Default` 独立流；`OverviewScreen` / `ProfileScreen` 补齐 `LazyColumn` `contentType` 与筛选 Chip 稳定 `key`；`ItemAvatar` 提升渐变画刷常量并缓存圆角形状；`ProfileScreen` 60 秒相对时间刷新随 `ON_START`/`ON_STOP` 启停并将 `SimpleDateFormat` 替换为 `DateTimeFormatter`；浅/深色 `themes.xml` 补齐 `android:windowBackground` 减轻冷启动闪白。
- **交互细节与边界修复**：同步中禁止删除账号并重置筛选态；`loadDemoData` 增加 `AtomicBoolean` 防重入；签到状态查询改为按角色独立追踪；更新弹窗新增「重新检查」支持强制刷新；通行证卡片刷新角色时展示状态提示；横屏 MIUI 经典三键导航栏识别兼顾左右 inset；`AndroidManifest.xml` 补充 `smallestScreenSize`。
- **网络、编解码与构建精简**：提取公共 `OkHttpClient.executeCancellable` 并为全部客户端补齐 `callTimeout`；`AppUpdateChecker` 增加镜像轮询取消检查与 HTTPS 防降级；签到月度奖励缓存按北京自然月隔离；云游戏抓链正则收紧 `.com` 后域名边界；`UigfV4Codec` 降级导出过滤空账号列表并校验非空，原神导入统一归一化 `uigf_gacha_type = 400 -> 301`；`GachaStatisticsCalculator` 支持 10 位 `yyyy-MM-dd` 日期兜底；移除无用 `lifecycle-runtime-ktx` 依赖、清理冗余代码与 `AppIcons` 路径样板，新增 `zh` 资源裁剪、`packaging` 精简并收紧 R8 混淆规则（显式保留 `@JavascriptInterface`）。

---

## [v2.3.0-rc1] - 2027-01-01

`versionCode = 227` · 预发布测试版（最低支持 Android 8.0 / API 26）

### P0 / P1 稳定性、安全与核心体验修复
- **并发、取消与生命周期加固**：修复抽卡同步与 ZZZ 官方统计取消协程后底层 OkHttp 请求未及时中止的问题；修复同步任务并发重入、Geetest 验证通道互斥竞态、账号删除与通行证退出时的缓存及校验残留；UIGF JSON 导入增加 25 MB 有界流式读取并改用无全量 DOM 分配的顶层格式探测。
- **安全边界与防误判修复**：`AppUpdateChecker` 严格拦截路径穿越与编码斜杠 URL 劫持；`PassportSessionStore` 单条损坏会话容错跳过而不清空全部凭证；`GachaAccountEntity.isDemoAccount` 仅匹配固定演示 UID 与前缀避免误伤重命名的真实账号；补齐歪池判定 `itemId = "0"` 名称兜底与异常时间戳容错。
- **交互与提示打磨**：完善同步中返回键拦截与抽卡明细子页返回栈；修复 120Hz 慢滑滚动碰边触感累积；优化图标缓存部分失败后的短窗口重试策略；统一全应用外部链接打开与权限异常容错提示。

---

## [v2.2.1] - 2027-01-01

`versionCode = 226` · 正式签名 Release 构建（最低支持 Android 8.0 / API 26）

### 物理动效与触感反馈全面升级
- **Folme 弹簧物理动效与启动过渡**：引入阻尼-响应弹簧物理曲线（`FolmeSpring` / `SpringValue`），全面升级卡片与列表项按压缩放反馈（`folmePress`）及首帧平滑入场过渡（`StartupReveal`），并自动遵循系统动画缩放偏好。
- **全控件触感适配与小米线性马达分级**：为全应用交互控件适配语义化触感反馈，在支持小米 / 澎湃 OS 线性马达的机型上自动路由原生波形 ID，其他机型无感回落标准系统触感；新增高频 `TICK` 25ms 防连震节流与独立 `BOUNDARY` 碰边档位。
- **滚动边界与 Dock 切换防误震**：修正四页面滚动碰边触感与顶栏大标题收起/展开的联动判定，同时消除高频连点底部 Dock 栏松手后的多余补震。

### 稳定性、并发性能与交互细节修复
- **核心稳定性与返回导航修复**：解决多处状态边界、返回键导航及异常场景下的交互问题，提升日常使用稳定性。
- **并发与 I/O 卸载优化**：优化后台线程并发与 I/O 调度，降低主线程阻塞并进一步打磨整体流畅度。

### 升级说明
- 安装包：`app-release-v2.2.1.apk`（`versionCode = 226`，固定正式签名），支持 `v2.2.1-rc5`、`v2.2.0` 及更早 CI 正式版直接覆盖安装并保留全部本地数据。

---

## [v2.2.0] - 2026-12-30

`versionCode = 220` · 正式签名 Release 构建（最低支持 Android 8.0 / API 26）

### 绝区零米游社开服 S 级抽卡统计与 UIGF 严格隔离
- **新增开服以来全部 S 级记录拉取**：使用米游社扫码登录一键同步绝区零时，自动复用现有国服网页凭证向官方「调频统计工具」（`act-api-takumi.mihoyo.com/event/nap_gacha_record`）追加拉取自开服以来全部 6 个频段（独家、音擎、独家重映、音擎回响、常驻、邦布）的总抽数、保底进度与全部 S 级记录；自动处理单次最多 10 个版本的历史分片与 `-100` 凭据刷新重试，接口异常时优雅降级，不影响近 6 个月详细记录同步，近 6 个月无抽卡的老玩家也可正常建档展示。
- **独立表物理隔离，绝不污染 UIGF 导出**：Room 数据库无损升级 `v1 → v2`（`MIGRATION_1_2`），新增隔离表 `zzz_official_banner_summary` 与 `zzz_official_s_records` 专门存放官方开服统计，永不写入本地详细记录表 `gacha_records`；UIGF v4.2 / v4.1 / v4.0 导出严格仅读取本地详细记录，彻底保证跨工具导出格式纯净规范；删除绝区零账号时自动级联清理两套表数据。
- **概览融合算法与保底/歪池精度提升**：同卡池内按 `(itemId, epochSecond)` 一对一消费匹配去重（支持同秒十连多金），以官方权威保底计数修正 6 个月截断导致的首金抽数虚低，借助官方 `is_up` 贯通自 1.0 起的小保底不歪率与大保底链条，并通过重合锚点自动叠加官方接口约 1 小时延迟期间的本地实时新抽。

### 概览图表与抽卡明细排版优化
- **稀有度环形图与卡池卡片适配**：当绝区零账号包含开服历史补全时，稀有度环形图新增第四段中性灰「历史非S」分片，确保总抽数与顶部 KPI 恒等自洽，并附带 UIGF 导出范围说明；卡池卡片区分展示 `A级数量(明细)`，纯官方历史卡池自动隐藏 A 级垫抽计数。
- **抽卡明细混排与筛选栏布局修复**：绝区零「抽卡明细」页以内存投影方式混排展示历史补全 S 级（附带「官方历史」徽标与米哈游官方 CDN 头像兜底），同时精简筛选结果栏文案并锁定右侧「重置」「最新优先/最早优先」单行不换行，消除窄屏竖排挤压留白。

### 升级说明
- 安装包：`app-release-v2.2.0.apk`（`versionCode = 220`，固定正式签名），支持 `v2.2.0-rc2`、`v2.1.1` 及更早 CI 正式版直接覆盖安装并无损执行数据库 `v1 → v2` 迁移，保留全部本地数据。

---

## [v2.1.1] - 2026-12-30

`versionCode = 211` · 正式签名 Release 构建（最低支持 Android 8.0 / API 26）

### 更新流程验证版本
- **端到端验证多线路检查更新链路**：用于实机验证 `v2.1.0` 新版多线路更新检查、弹窗精简更新说明展示、固定正式签名覆盖安装以及 CI 自动同步（GitHub Release → `gh-pages` / jsDelivr / Gitee）全流程，无其他功能改动。

### 升级说明
- 安装包：`app-release-v2.1.1.apk`（`versionCode = 211`，固定正式签名），支持 `v2.1.0` 及更早 CI 正式版直接覆盖安装并保留全部本地数据。

---

## [v2.1.0] - 2026-12-30

`versionCode = 210` · 正式签名 Release 构建（最低支持 Android 8.0 / API 26）

### 零成本多线路正式版检查更新
- **彻底告别 GitHub API 限流与单点超时**：停用受 60 次/小时/IP 限制的 `api.github.com`，改为 CI 发版自动生成静态元数据 `latest.json` 并同步分发，客户端按 **Gitee 国内主源 → Fastly jsDelivr → 标准 jsDelivr → GitHub Pages → GitHub `/releases/latest` 302 跳转** 5 路短超时自动回退，大幅提升国内直连稳定性与响应速度。
- **缓存防抖与安全护栏**：新增 5 分钟内存结果缓存（失败不缓存，重试立即发起请求）、`versionCode` + SemVer 双重版本判定与 256 KB 响应体上限；无论元数据来自哪条线路，均强制校验 `releaseUrl` 与 `apkDownloadUrl` 必须属于官方 GitHub 仓库域名，严防镜像劫持。
- **发版工作流全自动同步**：更新 `release.yml` 并新增 `sync-update-metadata.yml`，正式版发布时自动推送 `gh-pages` 分支、刷新 jsDelivr 缓存并容错同步至 Gitee 元数据小仓库。

### 升级说明
- 安装包：`app-release-v2.1.0.apk`（`versionCode = 210`，固定正式签名），支持 `v2.0.3` 及更早 CI 正式版直接覆盖安装并保留全部本地数据。

---

## [v2.0.3] - 2026-12-30

`versionCode = 203` · 正式签名 Release 构建（最低支持 Android 8.0 / API 26）

### 绝区零实时便笺风控修复与小组件兜底
- **新增绝区零官方小组件兜底**：当绝区零网页端实时便笺触发米游社安全风控（`10041` / `1034` / `10035` / `5003`）时，自动使用已登录的 SToken 回退至官方小组件端点（`/event/game_record_zzz/api/zzz/widget`），支持双协议头自动回退并兼容 `s2_bounty_commission` 悬赏委托字段，大幅降低触发验证码的概率。
- **修复设备指纹注册与请求头一致性**：补全 `device-fp/api/getFp` 的 Android 设备扩展字段并严格校验 `data.code == 200`（不再缓存失效或全零指纹），统一三游请求的设备模型、`User-Agent` 与系统版本头，同时对齐绝区零便笺请求头规范。
- **完善手动安全验证链路**：当多角色场景或小组件不可用仍需人机验证时，使用官方 `/game_record/app/card/wapi/createVerification` 与 `verifyVerification` 配合正确的 `x-rpc-challenge_game` / `x-rpc-page` / `x-rpc-tool-verison` 头及国内 `api.geetest.com` 服务完成手动校验并自动刷新，修复验证后返回 `-1` 的问题；拉宽批量刷新与签到状态查询的请求间隔以减少并发风控。

### 实时便笺界面精简
- **移除冗余错误重试按钮**：实时便笺卡片报错时不再额外展示底部「重试」按钮，统一使用卡片右上角刷新按钮发起刷新；同步为便笺游戏筛选条补充横向嵌套滑动拦截。

### 升级说明
- 安装包：`app-release-v2.0.3.apk`（`versionCode = 203`，固定正式签名），支持 `v2.0.2` 及更早 CI 正式版直接覆盖安装并保留全部本地数据。

---

## [v2.0.2] - 2026-12-30

`versionCode = 202` · 正式签名 Release 构建（最低支持 Android 8.0 / API 26）

### 抽卡明细术语、排序与交互优化
- **三游类别文案区分与补全**：「关于」页工具栏图库更新文案及提示补齐角色、武器、光锥、代理人、音擎与邦布；「概览 → 抽卡明细」搜索框占位符按游戏分别显示为「搜索角色、武器或日期」（原神）、「搜索角色、光锥或日期」（崩坏：星穹铁道）与「搜索代理人、音擎、邦布或日期」（绝区零）；绝区零小保底不歪率副标题同步显示「仅统计限定代理人池」。
- **修正类别筛选次序**：抽卡明细「全部稀有度」行后的类别标签不再按字符编码排序，改为按各游戏标准顺序展示：原神（角色 → 武器）、崩坏：星穹铁道（角色 → 光锥）、绝区零（代理人 → 音擎 → 邦布）。
- **修复横向滑动冲突**：为抽卡明细搜索/筛选卡片及其中的卡池、稀有度/类别横向筛选条，以及统计页卡池筛选条与高星横向出货条补齐横向嵌套滑动与手势拦截，左右横滑切换筛选条件时不再误触发外层页面切换。

### 系统导航模式自适应底栏与无割裂模糊
- **悬浮底栏自动开关**：新增系统导航模式实时检测（综合 `navigation_mode`、`force_fsg_nav_bar`、`config_navBarInteractionMode` 与实时 `WindowInsets` 并监听系统设置变化），检测到全面屏手势时自动启用液态玻璃悬浮底栏（`GlassNavigationBar`），检测到经典导航键（三键/双键）时自动回退至 Miuix 整体底栏（`NavigationBar`）。
- **消除经典三键导航栏割裂感**：参照 MIUIX 官方方案将系统状态栏与导航栏设为全透明并在 Android 10+ 禁用强制对比度遮罩（`isNavigationBarContrastEnforced = false`），同步动态维护深浅色图标外观，使整体底栏的 `textureBlur` 磨砂效果无缝延伸至经典三键导航栏底部。

### 开发与测试体验
- **Debug 测试包共存支持**：为 `debug` 构建配置 `applicationIdSuffix = ".rc"`（包名 `com.hoyogacha.app.rc`，桌面名称 `HoYo Wish RC`），方便测试版与正式版同机并存，不影响 Release 包名与签名。

### 升级说明
- 安装包：`app-release-v2.0.2.apk`（`versionCode = 202`，固定正式签名），支持 `v2.0.1` 及更早 CI 正式版直接覆盖安装并保留全部本地数据。

---

## [v2.0.1] - 2026-12-29

`versionCode = 201` · 正式签名 Release 构建（最低支持 Android 8.0 / API 26）

### 应用内文案修正与精简
- **修正过时与遗漏提示**：「概览」空状态页 UIGF 导入引导由「我的」修正为「关于」并简化同步按钮为「前往同步记录」；搜索框占位符补齐「邦布」；移除绑定角色确认弹窗补齐「每日签到」影响说明；批量同步跳过提示补齐「云游戏」方式。
- **术语与格式统一**：统一使用「星铁」简称与中文全角冒号；空记录提示由「近 6 个月」调整为「近期」（兼容多游戏保留时长）；精简米游社扫码卡片、云游戏卡片、URL 指南弹窗与扫码成功 Toast 文案；图库请求 `User-Agent` 统一为 `HoYoWish`。

### 文档重构与合规同步
- **重构 README.md**：采用居中 Hero + 动态 Release 徽章、2×2 核心功能卡片与 `<details>` 折叠块，修正安装包体积标注（`~2.1 MiB`）与目录说明。
- **安全与合规文档同步**：更新 `SECURITY.md` 支持版本为 `2.x` 并修正 WebView 加固说明（云游戏与交互式 Geetest 安全验证）；补全 `NOTICE` 与 `README.md` 运行时官方域名清单。

### 升级说明
- 安装包：`app-release-v2.0.1.apk`（`versionCode = 201`，固定正式签名），支持 `v2.0.0` 及更早 CI 正式版直接覆盖安装并保留全部本地数据。

---

## [v2.0.0] - 2026-12-29

`versionCode = 200` · 正式签名 Release 构建（最低支持 Android 8.0 / API 26）

### 品牌与版本升级
- **应用更名为 HoYo Wish**：桌面图标名称、「关于」页面与 UIGF 导出元数据（`export_app`）统一由「米游抽卡记录」更新为 **HoYo Wish**（同时将 `export_app_version` 绑定至 `BuildConfig.VERSION_NAME`）。
- **无缝覆盖升级**：保持包名 `com.hoyogacha.app`、本地数据库、Keystore 加密密钥别名与永久正式签名不变；已安装 `v1.8.1` 及更早 CI 正式版的设备**直接覆盖安装即可保留全部本地数据**。

### 移除 HoYoLAB（国际服）登录态一键同步
- **彻底清理不可用链路**：移除 HoYoLAB 网页登录弹窗、国际服通行证角色/authkey 获取、国际服登录态实时便笺与福利签到接口、`com.mihoyo.hoyolab` 包查询及对应域名。
- **升级安全兼容**：`PassportSessionStore` 在读取本地加密存储时自动识别并清理旧版残余的 `OS_HOYOLAB` 登录态，不会影响已保存的国服米游社登录态；国际服抽卡记录仍可通过「抽卡链接 URL」方式手动同步。

### 米游社扫码登录样式重构
- **MIUIX 原生卡片排版**：「同步」页顶部重构为单卡紧凑型 `ArrowPreference`（左侧浅蓝圆角 `QrCode2` 图标、右侧「扫码」引导文案），视觉层级与「关于」页及澎湃OS 原生设置项保持一致，并完整保留扫码登录与同步进度展示。

### 升级说明
- 安装包：`app-release-v2.0.0.apk`（`versionCode = 200`，固定正式签名）。

---

## [v1.8.1] - 2026-12-29

`versionCode = 28` · 正式签名 Release 构建（最低支持 Android 8.0 / API 26）

### 应用图标更新
- **全新芙宁娜自适应应用图标**：替换启动图标为单份高压缩 `432×432` `drawable-nodpi` WebP（`23.7 KB`，主画幅按 `76dp` 适配澎湃OS 圆角矩形与 Android 圆形遮罩并辅以边缘柔和延展，正式包体积仅增约 `19 KB`）。
- **配套背景与单色主题层**：更新 `ic_launcher_background.xml` 为天蓝色径向渐变，更新 `ic_launcher_monochrome.xml` 为芙宁娜单色剪影以适配 Android 13+ / 澎湃OS 主题色图标。
- **合规说明同步**：同步更新 `NOTICE`、`README.md` 与「关于」弹窗中的启动图标声明（AI 生成非商业同人图，角色 IP 版权归米哈游所有，排除在 GPL-3.0 再授权之外）。

### 升级说明
- 安装包：`app-release-v1.8.1.apk`（`versionCode = 28`，固定正式签名）。
- 已安装 `v1.8.0` 及更早 CI 正式版的设备，**直接覆盖安装即可保留全部本地数据**。

---

## [v1.8.0] - 2026-12-29

`versionCode = 27` · 正式签名 Release 构建（最低支持 Android 8.0 / API 26）

### 三游每日游戏福利签到（「我的」页）
- **仅保留官方游戏福利签到**：基于「同步」页已登录的米游社（国服）/ HoYoLAB（国际服）通行证绑定角色完成《原神》《崩坏：星穹铁道》《绝区零》每日游戏福利签到（不含高风控风险的社区讨论区打卡或刷帖/点赞任务）。
- **刷新自动签到交互**：顶部与单行采用与「实时便笺」一致的 MIUIX 刷新按钮风格；点击右上角刷新图标自动为今日未签到角色依次签到（全签后仅在缺少天数或奖励时做只读 `/info` 补全）；单行已签到展示绿色「已签到」徽章，未签到可点击行末刷新图标单独签到，并展示本月累计天数与当日奖励。
- **按自然日缓存**：通过 `CheckInCacheStore` 按北京时间（UTC+8）自然日缓存当日已签到状态，避免同日重复请求；移除绑定角色或退出通行证时同步清理缓存。
- **交互式安全验证**：触发风控时弹出加固后的用户手动 Geetest v3 验证弹窗（参数正则校验、域名白名单、禁用文件/内容访问与混合内容），完成后自动续签当前项及剩余队列，并提供官方网页兜底入口（不含任何自动过码逻辑）。

### GitHub 正式版更新检查（「关于」页）
- **手动触发、零新增权限**：新增「检查正式版更新」入口，仅在用户手动点击时请求 GitHub Releases 正式版接口（冷启动不自动联网、不新增任何 Android 权限），自动过滤 `draft` 与 `prerelease`。
- **更新弹窗与浏览器下载**：检测到新正式版时弹出 MIUIX `GlassDialog`，展示版本对比、发布日期、APK 大小、可滚动更新日志与 SHA-256 摘要，并支持跳转系统浏览器下载或打开 GitHub 发布页。

### 升级说明
- 安装包：`app-release-v1.8.0.apk`（`versionCode = 27`，固定正式签名）。
- 已安装 `v1.8.0-rc1` / `v1.7.0` / `v1.6.0` 及更早 CI 正式版的设备，**直接覆盖安装即可保留全部本地数据**。

---

## [v1.7.0] - 2026-12-29

`versionCode = 25` · 正式签名 Release 构建（最低支持 Android 8.0 / API 26）

### 三游实时便笺（「我的」页）
- **新增原神、崩坏：星穹铁道、绝区零实时便笺**：自动基于「同步」页已登录的米游社 / HoYoLAB 通行证角色拉取，采用参考原神的两栏 MIUIX 卡片排版，支持多游戏筛选胶囊、顶部全部刷新与单卡独立刷新。
- **游戏内体力图标与简洁排版**：原粹树脂、开拓力与电量移除百分数与外围进度圆环，改为运行时经 CDN 直接加载游戏内图标（`ContentScale.Fit`，失败时文字兜底，不随包分发）；「更新于 x 分钟前」移至角色昵称后方并支持跨天显示（`HH:mm` / `昨天 HH:mm` / `M月d日 HH:mm`），取消底部独立栏，`Lv.x` 与可选 `· 小组件` 标记合并至区服与 UID 行。
- **精选日常/周常指标**：
  - 原神：原粹树脂、探索派遣、洞天财瓮、每日委托、周本减半、砺行修远（已按实测精简移除参量质变仪）。
  - 星铁：开拓力、后备开拓力、每日实训、历战余响剩余、周期积分、委托派遣（兼容官方 `accepted_epedition_num` 拼写）。
  - 绝区零：电量、今日活跃度、刮刮卡 / 占卜、录像店经营、悬赏委托、丽都周纪、百通宝、随便观托管。
- **风控兼容与防报错**：补齐 `x-rpc-device_name` / `device_model` / `sys_version` 设备头；风险验证码族（`1034` / `5003` / `10035` / `10041`）支持国服单角色自动回退小组件（已对齐星铁 iOS 小组件请求头合同）；未走小组件触发 `10035` 时自动刷新 `DeviceFp` 并重试一次。

### 实时便笺本地持久化与 30 分钟自动冷却
- **跨重启保存**：新增 `DailyNoteCacheStore`，每次刷新成功即时落盘，并在退出/切后台（`ON_STOP`）兜底保存当前便笺快照。
- **30 分钟自动查询间隔**：冷启动首帧稳定后异步回填缓存便笺；两次自动查询间隔至少 **30 分钟**（含失败冷却，避免短时间频繁冷启动触发接口风控），**手动刷新始终不受限制**。
- **同步清理**：移除绑定角色或退出通行证时同步删除对应本地便笺缓存与冷却时间戳。

### 交互与导航升级
- **「同步」页移除角色交互优化**：移除不玩的角色后不再展示卡片底部「已移除 N 个不玩的角色 / 恢复显示」提示栏；误移除时点击通行证卡片右上角刷新按钮即可重新拉取并恢复完整角色列表。
- **底部 Dock 新增第 4 个「关于」Tab**：升级为「概览 / 同步 / 我的 / 关于」4 Tab（内联新增 Apache-2.0 `AppIcons.Info`，栏宽放宽至 `336.dp`，接入大标题滚动联动与双击回顶），将原「我的」页中的 **UIGF v4.2 / v4.1 / v4.0 数据备份与互通** 和 **工具与关于** 完整迁入「关于」页。

### 开源致谢与合规更新
- 在 `NOTICE`、`README.md`、`AboutScreen.kt` 及代码注释中补齐本次参考的开源项目与数据源：`Scighost/Starward`（MIT）、`UIGF-org/mihoyo-api-sdk`（MIT）、`seriaati/genshin.py`（MIT）、`Ljzd-PRO/nonebot-plugin-mystool`（MIT）、`AUTO-MAS-Project/AUTO-MAS`（AGPL-3.0，仅参考接口风控规范，未复制源码）、`ZZZure/ZZZ-Plugin`（AGPL-3.0，运行时拉取绝区零电量图标）、`Mar-7th/StarRailRes`（AGPL-3.0，运行时拉取开拓力图标）与 Project Amber（运行时拉取原粹树脂图标）。

### 升级说明
- 安装包：`app-release-v1.7.0.apk`（`versionCode = 25`，固定正式签名）。
- 已安装 `v1.7.0-rc1` / `v1.7.0-rc2` / `v1.6.0` 及更早 CI 正式版的设备，**直接覆盖安装即可保留全部本地数据**。

---

## [v1.6.0] - 2026-12-28

`versionCode = 22` · 首个 GPL-3.0 公开发布版（正式签名 Release 构建，最低支持 Android 8.0 / API 26）

### 开源合规与品牌资源
- **正式采用 GNU GPL v3.0 协议**：新增 [`LICENSE`](LICENSE)、[`NOTICE`](NOTICE) 与 [`SECURITY.md`](SECURITY.md)；为 [`AppIcons.kt`](app/src/main/java/com/hoyogacha/app/ui/components/AppIcons.kt) 补齐 Apache-2.0 版权与归属声明头，为 [`OffBannerRules.kt`](app/src/main/java/com/hoyogacha/app/domain/OffBannerRules.kt) 补齐 `Scighost/Starward`（MIT）规则参考说明。
- **全新原创 Q 版可莉自适应矢量图标**：移除全部旧版位图 PNG 图标（共 11 个文件），替换为原创纯矢量 `ic_launcher_background.xml`、`ic_launcher_foreground.xml` 及 Android 13+/澎湃OS 单色主题层 `ic_launcher_monochrome.xml`（详见 `NOTICE` 中的角色 IP 与非商业同人说明）。
- **应用内「关于」弹窗合规完善**：改为可滚动布局，补充 GPL-3.0 协议与 GitHub 链接、隐私与安全模型、非官方/商标/图标版权声明及第三方开源与数据源致谢。
- **仓库卫生清理**：移除 `.agents/` 云端脚本目录，扩展 `.gitignore`（排除 `*.p12`、`*.pfx`、`*.pem`、`*.db*`、`google-services.json` 与 `.agents/`），并重构清理 Git 提交历史、旧测试标签与旧版发布包。

### 安全加固
- **禁止系统备份**：`AndroidManifest.xml` 设置 `android:allowBackup="false"`，防止导出加密凭证或本地数据库。
- **凭证加密 fail-closed**：`PassportSessionStore` 移除 Keystore 加密失败时的明文静默回退，新增密钥重建单次重试；加载旧版遗留明文时自动重新加密（失败则清除不留盘）；所有写入方法返回 `Result<Unit>` 并由 `MainViewModel` 显式提示错误。
- **停止落盘 `authkey` 链接**：`GachaRepository` 不再向 Room `gacha_accounts.lastUrl` 持久化原始抽卡链接，并在启动时自动清理历史遗留的 `lastUrl`。
- **WebView 全方位加固**：
  - `CloudGameWebViewDialog` 与 `HoyolabLoginWebViewDialog` 禁用文件访问（`allowFileAccess = false`）、内容访问（`allowContentAccess = false`）与混合内容（`MIXED_CONTENT_NEVER_ALLOW`）。
  - 云游戏 DRM 权限仅对受信任官方域名（`mihoyo.com` / `miyoushe.com` / `hoyoverse.com` / `hoyolab.com`）授予；`shouldOverrideUrlLoading` 仅放行 `https://`、`weixin://`、`alipays://` 及清空 `component`/`selector` 且包名在白名单内的 `intent://`（微信 / 支付宝）。
  - HoYoLAB 登录弹窗补齐 `onRelease` 销毁逻辑、仅允许 `https://` 导航，并将全局 `removeAllCookies` 替换为仅清理 HoYoLAB 相关域名的认证 Cookie，避免清除云游戏会话。

### 第三方资源规范化
- 移除对 `starward-static.scighost.com` 的无条件热链依赖，绝区零邦布图库统一使用 `Hakush.in` 与米游社观测枢公开静态接口（保留 Enka 角色圆形头像优先）。
- `ItemIconRepository` HTTP 请求统一附加可识别的 `User-Agent: HoYoGacha/1.6.0`。

### 升级说明
- 已安装 `v1.4.3` / `v1.4.4`（固定正式签名）的设备，**直接覆盖安装即可保留全部本地数据**，启动时将自动清理数据库遗留的 `lastUrl`。
- 从更早临时调试签名版本升级，请先在「我的 → 数据管理」导出 UIGF JSON 备份，卸载旧版一次后安装本版。

---

## [v1.4.4] - 2026-12-28

`versionCode = 21` · 内部正式签名构建

### 同步能力扩展与接口升级
- **绝区零国服（`nap_cn`）米游社一键同步**：解锁米游社登录态 `genAuthKey` 直连同步绝区零国服，补全 `gacha_type` / `real_gacha_type` 兼容，并新增可选复刻频段 `独家重映（102）` 与 `音擎回响（103）`。
- **内置云游戏全屏横屏 WebView 自动抓链**：新增 `CloudGameWebViewDialog` 与 `CloudGameUrlExtractor`，支持在 App 内打开《云·星穹铁道》与《云·原神》并自动拦截抽卡历史链接触发一键增量同步。
- **崩坏：星穹铁道接口路径升级**：升级至 `/common/hkrpg_gacha_record/api/getGachaLog` 与 `getLdGachaLog`，适配最长 12 个月常规记录与 24 个月联动记录。

### 图库与统计准确性
- **绝区零邦布（Bangboo）头像图库补全**：提升图库缓存版本（`catalogVersion = 2`），覆盖升级后首次启动自动刷新本地图库缓存。
- **三游时间窗 50/50 歪池判定（`OffBannerRules`）与大保底不变量修复**：优先基于 `itemId` 匹配，覆盖星铁「星缘相邀」3.2/4.2（排除刃 3.4 复刻期、区分银狼 LV.999）、绝区零 3.1 定制调频（凯撒 / 月城柳 / 朱鸢）及原神常驻历史变更时间窗，确保大保底出金不会被误标为「歪」。

---

## [v1.4.3] - 2026-12-28

`versionCode = 18` · 首个永久正式签名 Release 构建

- **冷启动状态记忆**：自动恢复上次退出前的游戏分类与对应账号 UID。
- **丝滑 Tab 切换动画与统一列表锁定**：底部 Dock、顶部游戏分类与「统计分析 / 抽卡明细」统一采用 MIUIX `PagerNavigationSpringSpec` 侧滑动画；单一 `LazyColumn` 锁定顶部三栏与大标题模糊区。
- **冷启动流畅度优化**：消除主线程 JSON I/O 与无意义全表失效刷新，分阶段预热并补充 `@Immutable` 稳定性注解。
- **极致无损瘦身**：内联 16 个实际使用的矢量图标并移除 `material-icons-extended`，开启 R8 代码/资源压缩与 ART Baseline Profile，Coil 磁盘缓存封顶 `24 MB`。
- **永久正式签名与 CI 自动发版**：锁定证书 SHA-256 指纹 `55cc8b6abe41aa368ff7ceb8d4c39505d6817ab810bdd8abffc673048b930cb6`。

---

## [v1.4.2] - 2026-12-28

`versionCode = 14` · 内部构建

- 修复绝区零「星见雅」等头像匹配问题，补充角色别名与书名号归一化逻辑。
- 全面核查并修正三游演示账号的 `itemId` / `itemType`。
- 引入 GitHub Actions 自动发版工作流（`.github/workflows/release.yml`）。

---

## [v1.4.1] - 2026-12-28

`versionCode = 13` · 内部初始版本

- 基于 `compose-miuix-ui/miuix 0.9.5-rc06`（零 Material 3 依赖）的澎湃OS 液态柔光玻璃 UI。
- 支持原神（含千星奇域）、崩坏：星穹铁道、绝区零（国服 & 国际服）。
- 支持米游社扫码登录、HoYoLAB 网页登录、抽卡链接 URL 同步及 UIGF `v4.2 / v4.1 / v4.0` 双向互通。
