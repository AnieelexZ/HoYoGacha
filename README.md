<div align="center">

# 米游抽卡记录 · HoYoGacha

**基于 Kotlin + Jetpack Compose + 澎湃OS 液态玻璃（MIUIX）的原生 Android 抽卡记录管理与分析工具**

原神（含千星奇域） · 崩坏：星穹铁道 · 绝区零 — 纯本地离线存储 · UIGF v4.2 生态互通

<p>
  <img src="https://img.shields.io/badge/License-GPLv3-blue?style=flat-square" alt="License: GPL-3.0" />
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Kotlin-2.5.0-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin 2.5.0" />
  <img src="https://img.shields.io/badge/Jetpack_Compose-MIUIX_0.9.5-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose + MIUIX" />
  <img src="https://img.shields.io/badge/UIGF-v4.2%20%2F%20v4.1%20%2F%20v4.0-FF9800?style=flat-square" alt="UIGF v4.2" />
  <img src="https://img.shields.io/badge/Release_APK-~2.1_MiB-2E7D32?style=flat-square" alt="Release APK ~2.1 MiB" />
</p>

<p>
  <a href="#-核心亮点">核心亮点</a> ·
  <a href="#-支持的游戏与卡池">支持游戏</a> ·
  <a href="#-同步与数据互通">同步方式</a> ·
  <a href="#-安装与覆盖升级">安装与升级</a> ·
  <a href="#-本地构建与-ci-发布">构建与发布</a> ·
  <a href="#-致谢与第三方资源">致谢</a> ·
  <a href="#-隐私安全与免责声明">免责声明</a> ·
  <a href="CHANGELOG.md">更新日志</a>
</p>

</div>

---

## ✨ 核心亮点

- **澎湃OS（HyperOS）液态柔光玻璃 UI**
  完全基于 [`compose-miuix-ui/miuix`](https://github.com/compose-miuix-ui/miuix)（`0.9.5-rc06`，零 Material 3 依赖），提供可折叠大标题 `GlassTopAppBar`、居中紧凑底部 `GlassNavigationBar`（左右滑动切页 + 双击回到顶部）、`GlassDialog` 弹窗与浅/深色自适应。
- **丝滑交互与冷启动记忆**
  底部 Dock、顶部游戏分类与「统计分析 / 抽卡明细」统一采用 MIUIX 原生弹簧曲线（`PagerNavigationSpringSpec`）全宽侧滑动画；单一 `LazyColumn` 物理锁定顶部三栏与大标题模糊区，冷启动自动恢复上次退出的游戏分类与对应账号。
- **极简体积与自适应图标**
  内联实际用到的 17 个矢量图标（Apache-2.0）、采用单份高压缩 WebP 自适应启动图标（支持 Android 13+/澎湃OS 单色主题图标），并开启 R8 全量代码/资源压缩与 ART Baseline Profile，单 dex 体积仅 **3.80 MB**、正式安装包约 **2.1 MiB**，Coil 头像磁盘缓存封顶 **24 MB**。
- **三游实时便笺、游戏福利签到与纯本地离线安全**
  「我的」页基于米游社 / HoYoLAB 登录态展示原神、星铁与绝区零的实时便笺（支持国服防 1034 / 10035 小组件回退、游戏内体力图标与 30 分钟本地缓存冷却，手动刷新随时可用）与每日游戏福利签到（刷新自动签到、按北京时间自然日缓存、触发风控时提供用户手动 Geetest 验证弹窗）；「关于」页支持手动检查 GitHub 正式版更新（冷启动不自动联网、零新增权限）。抽卡记录全部保存在本地 Room 数据库（多 UID 增量合并去重，无任何开发者自有服务器或统计 SDK），登录凭证经 Android Keystore `AES-256-GCM` 加密保存（拒绝明文回退），不落盘临时 `authkey` 链接，并已禁用系统备份（`android:allowBackup="false"`）。

---

## 🎮 支持的游戏与卡池

| 游戏 | 代码 | 覆盖卡池 | 特性适配 |
| :--- | :--- | :--- | :--- |
| **原神** | `hk4e` / `hk4e_ugc` | 角色活动（`301`/`400`）、武器活动（`302`）、集录（`500`）、常驻（`200`）、新手（`100`）、千星奇域（`1000`/`2000`/`20011`/`20012`/`20021`/`20022`） | 自动合并角色双池共享保底，融合 `getBeyondGachaLog` 千星奇域卡池 |
| **崩坏：星穹铁道** | `hkrpg` | 角色活动（`11`）、光锥活动（`12`）、角色/光锥联动跃迁（`21`/`22`）、群星（`1`）、始发（`2`） | 升级 `/common/hkrpg_gacha_record/api/` 接口，联动跃迁自动路由 `getLdGachaLog` |
| **绝区零** | `nap` | 独家频段（`2`）、音擎频段（`3`）、常驻频段（`1`）、邦布频段（`5`）、独家重映（`102`）、音擎回响（`103`） | 自动携带 `real_gacha_type`，原生适配 `S级 / A级 / B级` 稀有度体系 |

> **数据分析能力**：核心 KPI 卡片、稀有度分布环形图、各卡池保底进度条、可展开出金柱状图、五星/S 级出货时间线与自动匹配的角色/武器/音擎/邦布头像，以及按卡池、稀有度、类型、关键词组合的明细筛选，支持三游时间窗 50/50 歪池判定（含星铁星缘相邀、绝区零定制调频与原神常驻历史时间窗）。

---

## 🔄 同步与数据互通

| 方式 | 适用范围 | 说明 |
| :--- | :--- | :--- |
| **米游社扫码一键同步** | 国服（原神 / 绝区零一键同步） | 原生二维码登录（支持单机保存二维码并唤起米游社相册识别），凭证经 `AES-256-GCM` 加密保存；支持移除不玩的角色，点击刷新按钮重新拉取完整角色列表 |
| **内置云游戏自动抓链** | 国服（《云·星穹铁道》/《云·原神》） | 内置全屏横屏云游戏 WebView（禁用文件访问与混合内容，限制外部协议白名单），打开抽卡历史页自动拦截 `authkey` 链接并触发增量同步 |
| **HoYoLAB 网页登录** | 国际服全游戏 | 官方内嵌网页登录自动提取凭证并本地加密保存（与云游戏 Cookie 隔离），支持一键同步 |
| **抽卡链接 URL 同步** | 全游戏 · 全区服 | 支持粘贴含 `authkey` 的历史链接增量拉取（含官服 / B 服 / 星铁 / 绝区零 / 千星奇域），同步后不保存原始 `authkey` 链接 |
| **UIGF / SRGF JSON** | 跨工具备份与迁移 | 导出支持 **UIGF `v4.2`（含 `hk4e_ugc`） / `v4.1` / `v4.0`**，导入向下兼容 **UIGF `v2.x/v3.0`** 与 **SRGF `v1.0`** |

---

## 📦 安装与覆盖升级

前往 [GitHub Releases](https://github.com/AnieelexZ/HoYoGacha/releases) 下载最新正式版 `app-release-v<version>.apk`（最低支持 **Android 8.0 / API 26**）。

- **永久正式签名**：所有正式版均使用固定正式签名证书，CI 会强制校验证书指纹：
  ```text
  SHA-256: 55cc8b6abe41aa368ff7ceb8d4c39505d6817ab810bdd8abffc673048b930cb6
  ```
- **直接覆盖升级**：已安装 `v1.4.3` / `v1.4.4` 及后续 CI 正式版的用户可直接安装覆盖，数据完整保留（启动时会自动清理旧版遗留的数据库 `lastUrl` 字段）。
- **从更早临时调试签名包升级**：请先在 App「关于 → UIGF 数据备份与互通」中导出 UIGF JSON 备份，卸载旧版一次后安装新版，再导入备份恢复数据。

---

## 🧱 技术栈与目录结构

| 类别 | 选型 |
| :--- | :--- |
| 语言与编译 | Kotlin `2.5.0` · AGP `9.4.1` · KSP `2.3.16` · JDK 17（编译）/ JDK 21（CI） |
| UI 与动画 | Jetpack Compose · `compose-miuix-ui/miuix 0.9.5-rc06`（Apache-2.0）· 内联矢量图标 `AppIcons`（Apache-2.0） |
| 本地存储与安全 | Room `2.8.5` · SharedPreferences（启动偏好记忆）· Android Keystore `AES-256-GCM`（fail-closed） |
| 网络与媒体 | OkHttp `4.12.0` · `kotlinx-serialization-json 1.11.0` · Coil `2.7.0`（24 MB 磁盘缓存上限）· ZXing `3.5.3` |
| 构建优化 | R8 代码优化与资源压缩 · ART Baseline Profile |

```text
app/src/main/java/com/hoyogacha/app/
├── data/
│   ├── local/       # Room 数据库、账号/记录实体、偏好记忆、便笺/签到本地缓存与 fail-closed Keystore 凭证存储
│   ├── remote/      # 抽卡 API 客户端、实时便笺/福利签到客户端、手动更新检查、通行证客户端与头像图库
│   └── repository/  # 数据合并、去重与迁移协调（不落盘 authkey）
├── domain/          # 保底/统计计算器、时间窗 50/50 歪池规则、UIGF v4.2/v4.1/v4.0 编解码
├── model/           # 游戏、卡池、实时便笺、签到与统计模型定义
└── ui/
    ├── components/  # 图表、头像、二维码、内联图标 AppIcons 与加固后的登录/云游戏/Geetest WebView 弹窗
    ├── screens/     # 概览（Overview）、同步（Sync）、我的（Profile）、关于（About）
    └── theme/       # 澎湃OS 配色与主题配置
```

---

## 🛠️ 本地构建与 CI 发布

环境要求：**JDK 17+**、**Android SDK（`compileSdk 37.2` / `minSdk 26` / `targetSdk 37`）**。

### Linux / macOS

```bash
# 运行全部单元测试
./gradlew --no-daemon :app:testDebugUnitTest

# 打包 Debug APK（输出：app/build/outputs/apk/debug/app-debug-v<versionName>.apk）
./gradlew --no-daemon :app:assembleDebug

# 打包非调试 Release APK（未配置 RELEASE_STORE_FILE 时本地自动回退为 debug 签名）
./gradlew --no-daemon :app:assembleRelease
```

### Windows（PowerShell）

```powershell
# 运行单元测试并打包 Debug APK
.\build.ps1

# 仅运行单元测试 / 仅打包 Debug APK
.\build.ps1 -Task test
.\build.ps1 -Task apk
```

### GitHub Actions 自动发版

工作流位于 [`.github/workflows/release.yml`](.github/workflows/release.yml)，推送 `v*` 标签或手动触发 `workflow_dispatch` 时自动解码 Secrets 中的永久签名密钥库、执行测试与 R8 Release 构建、校验证书指纹并发布 GitHub Release（标签含 `-` 时自动标为 Pre-release）。

---

## 🤝 致谢与第三方资源

感谢以下开源项目与社区数据源（完整说明见 [`NOTICE`](NOTICE)）：

- **UI 组件与图标**：[`compose-miuix-ui/miuix`](https://github.com/compose-miuix-ui/miuix)（Apache-2.0）、AndroidX Material Icons（Apache-2.0，内联于 [`AppIcons.kt`](app/src/main/java/com/hoyogacha/app/ui/components/AppIcons.kt)）
- **标准与规则参考**：
  - [UIGF-org](https://uigf.org)（UIGF v4.2 / v4.1 / v4.0、SRGF v1.0、[`mihoyo-api-sdk`](https://github.com/UIGF-org/mihoyo-api-sdk) MIT）
  - [`Scighost/Starward`](https://github.com/Scighost/Starward)（MIT，参考时间窗 50/50 规则与三游实时便笺接口/签名/设备头规范）
  - [`seriaati/genshin.py`](https://github.com/seriaati/genshin.py)（MIT，参考绝区零 2.0 随便观/百通宝实时便笺字段与游戏福利签到接口/签名）
  - [`Ljzd-PRO/nonebot-plugin-mystool`](https://github.com/Ljzd-PRO/nonebot-plugin-mystool)（MIT，参考国服星铁小组件便笺接口与签名）
  - [`AUTO-MAS-Project/AUTO-MAS`](https://github.com/AUTO-MAS-Project/AUTO-MAS)（AGPL-3.0，仅参考米游社风控验证码错误码集合与星铁小组件请求头兼容说明，未复制源码）
- **运行时图标数据源**（均由客户端在运行时动态请求，**不随源码或 APK 分发**）：
  - [`Mar-7th/StarRailRes`](https://github.com/Mar-7th/StarRailRes)（AGPL-3.0，经 jsDelivr 加载角色/光锥与开拓力图标）
  - [`ZZZure/ZZZ-Plugin`](https://github.com/ZZZure/ZZZ-Plugin)（AGPL-3.0，经 jsDelivr 加载绝区零电量图标）
  - [`EnkaNetwork/API-docs`](https://github.com/EnkaNetwork/API-docs) & `enka.network`
  - Project Amber（`gi.yatta.moe`，原神角色/武器与原粹树脂图标）
  - Hakush.in（`api.hakush.in`）
  - 米游社观测枢公开静态接口（`api-takumi-static.mihoyo.com`）

---

## 🔒 隐私、安全与免责声明

- **非官方与商标声明**：本项目为非官方、免费、无广告的个人开源工具，与 **米哈游（miHoYo Co., Ltd. / Cognosphere Pte. Ltd. / HoYoverse）** 及 **小米（Xiaomi Corporation / HyperOS / 澎湃OS）** 无任何隶属、合作、赞助或授权关系。
- **游戏素材与启动图标版权**：所有游戏名称、角色名称及运行时动态加载的图标/素材版权归米哈游所有。本仓库中的应用启动图标（`ic_launcher_*`）为维护者使用 AI 生成的非商业同人图，其角色 IP 版权仍归米哈游所有，不包含在 GPL-3.0 商业/商标再授权范围内（详见 [`NOTICE`](NOTICE)）。
- **外部网络请求域名**：应用不设任何开发者自有后端，仅在用户主动同步、查看实时便笺、执行每日游戏福利签到、手动检查正式版更新或刷新图库时访问以下域名：
  - 官方同步、实时便笺、签到与通行证接口：`public-operation-{hk4e,hkrpg,nap}.mihoyo.com`、`public-operation-{hk4e,hkrpg,nap}-sg.hoyoverse.com`、`passport-api.miyoushe.com`、`api-takumi.miyoushe.com`、`api-takumi.mihoyo.com`、`api-takumi-record.mihoyo.com`、`act-nap-api.mihoyo.com`、`public-data-api.mihoyo.com`、`api-account-os.hoyolab.com`、`api-account-os.hoyoverse.com`、`sg-act-public-api.hoyolab.com`、`sg-hk4e-api.hoyolab.com`、`sg-public-api.hoyolab.com`、`sg-public-data-api.hoyoverse.com`、`sr.mihoyo.com`、`ys.mihoyo.com`、`www.hoyolab.com`
  - 交互式安全验证与更新检查：`static.geetest.com`（仅在风控时加载官方验证组件供用户手动完成）、`api.github.com`（仅在「关于」页手动点击检查更新时请求）
  - 图库与公开静态资源：`gi.yatta.moe`、`cdn.jsdelivr.net`、`enka.network`、`api.hakush.in`、`api-takumi-static.mihoyo.com`
- **安全漏洞报告**：请阅读 [`SECURITY.md`](SECURITY.md)。

---

## 📝 更新日志

完整版本历史与变更详情请查看 [**CHANGELOG.md**](CHANGELOG.md)。

---

## 📄 开源协议

除 [`NOTICE`](NOTICE) 中单独声明排除的启动图标外，本项目源代码遵循 [**GNU General Public License v3.0（GPL-3.0）**](LICENSE) 开源许可发布。
