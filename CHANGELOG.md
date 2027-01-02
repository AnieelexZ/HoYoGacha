# 更新日志（CHANGELOG）

本项目所有重要变更均记录于此文件。

## [v2.4.1] - 2027-01-02

`versionCode = 237` · 正式签名 Release 构建（最低支持 Android 8.0 / API 26）

### 48 小时静默自动检查更新与体验打磨
- **2 天周期静默自动更新检查**：在 `UserPreferencesStore` 新增 `last_auto_update_check_millis` 与 `dismissed_update_tag` 持久化读写；`MainViewModel` 新增 `triggerAutoUpdateCheckIfEligible`（进程内防重入、48 小时周期冷却、异常静默忽略不弹窗/不覆盖状态、同步或极验中不打断）与 `dismissUpdateForVersion`，并在 `MainActivity` 的 `ON_RESUME` 延迟 `2500ms` 挂载触发；手动检查成功时同步刷新检查时间戳且不受忽略版本限制。
- **更新弹窗交互微调**：`AboutScreen` 更新弹窗中点击「暂不更新」记录当前版本不再自动弹窗（点击「后台下载」关闭弹窗不计入忽略），下载失败态主按钮文案改为「重试下载」。

### 视觉细节与物理动效打磨
- **头像视觉去描边**：移除 `ItemAvatar` 外围 `1.2.dp` 描边与 `borderColor` 定义，保留圆角裁切与稀有度/捕获明光专属渐变底色（`GachaColors.CapturingRadianceBrush`），全局头像视觉更通透干净。
- **原神「捕获明光」多处视觉统一与防截断**：
  - `OverviewScreen.kt` 的 `BannerAnalysisCard` 将「明光 ×N」改为完整文案「捕获明光 ×N」，并将「下个大保底」与「捕获明光 ×N」徽章移至标题行下方独立横向徽章栏，防止窄屏下挤压卡池名与右侧「共 N 抽 / 明细」；
  - `Charts.kt` 的 `HighRankHorizontalStrip` 移除捕获明光右上角「明光」文字角标（保留头像专属渐变底色及「歪」「保」角标）；
  - `PityHistoryBarChart` 为捕获明光出金使用 `GachaColors.CapturingRadianceBrush` 渐变柱体、`ratio <= 0.22f` 外部抽数使用 `GachaColors.CapturingRadianceViolet`，右侧补齐「捕获明光」徽章并按同卡池统一 `58.dp` 最小列宽对齐两段柱状图右边界。
- **高频 Tab 双边果冻弹簧指示器（`JellyTabRow`）**：在 `MotionPhysics.kt` 的 `AppMotionSpecs` 新增 `TabLeadingSpring`（`0.76f / 0.24f`）与 `TabTrailingSpring`（`0.82f / 0.36f`），新建 `JellyTabRow.kt` 通过 `drawBehind` 零重组绘制双边弹性药丸指示器（带 `coerceIn` 防过冲保护、`Role.Tab` 语义、文字颜色过渡与 `reduceMotion` 退化 `snap()`），替换 `OverviewScreen.kt` 顶部游戏切换与子页切换两处高频 Tab。
- **折叠卡片箭头 180° 弹簧旋转统一**：将 `OverviewScreen.kt` 柱状图展开按钮与 `ProfileScreen.kt` 每日签到折叠卡片箭头统一改为固定 `AppIcons.ExpandMore` + `animateFloatAsState`（`0f <-> 180f`，`ContentSpring` / `snap()`）驱动 `graphicsLayer { rotationZ = ... }`，并移除 `AppIcons.kt` 中已无引用的 `ExpandLess`。

### 网络加速、下载校验加固与安装包精简
- **前瞻兑换码双路并发加速**：`RedeemCodeRemoteClient.fetchForGame` 改用 `coroutineScope` + `async` 并发拉取米游社官方前瞻源与社区镜像源，避免 GitHub raw 备用源超时拖慢官方源返回。
- **下载器响应头拦截增强**：`AppUpdateDownloader` 拦截全部 `text/*` 与 `application/json` 响应，及时切线避免无效流式读取。
- **权限清理与 APK 体积无痛精简**：移除 `AndroidManifest.xml` 中废弃的 `WRITE_EXTERNAL_STORAGE` 声明；`app/build.gradle.kts` 新增 `arm64-v8a` / `armeabi-v7a` ABI 过滤并排除冗余 `META-INF` 与 `kotlin_builtins` 资源（保留 `baseline.prof`、`publicsuffixes.gz` 及 `MainActivity` 所需的 `libs.miuix.material`）；`app/proguard-rules.pro` 新增 `-renamesourcefileattribute SourceFile`。

### 升级说明
- 安装包：`app-release-v2.4.1.apk`（`versionCode = 237`，固定正式签名），支持 `v2.4.1-rc2`、`v2.4.1-rc1`、`v2.4.0` 及更早 CI 正式版直接覆盖安装并保留全部本地数据。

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

## 历史版本归档

更早版本的完整技术变更记录已按大版本线归档至 `docs/changelog/`：

- [v2.0.0 – v2.3.x（含历史 RC 记录）](docs/changelog/v2.0-v2.3.md)
- [v1.4.1 – v1.8.1](docs/changelog/v1.x.md)
