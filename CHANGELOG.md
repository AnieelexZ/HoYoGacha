# 更新日志（CHANGELOG）

本项目所有重要变更均记录于此文件。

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
