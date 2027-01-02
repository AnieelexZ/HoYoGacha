<div align="center">

# HoYo Wish

**原生 Android 抽卡记录管理、实时便笺与福利签到工具**

原神（含千星奇域） · 崩坏：星穹铁道 · 绝区零 ｜ MIUIX ｜ UIGF v4.2

<p>
  <a href="https://github.com/AnieelexZ/HoYoGacha/releases/latest"><img src="https://img.shields.io/github/v/release/AnieelexZ/HoYoGacha?style=flat-square&label=Release&color=0D84FF" alt="Latest Release" /></a>
  <img src="https://img.shields.io/badge/License-GPL--3.0-blue?style=flat-square" alt="License: GPL-3.0" />
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Kotlin-2.5.0-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin 2.5.0" />
  <img src="https://img.shields.io/badge/MIUIX-0.9.5--rc06-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white" alt="MIUIX 0.9.5-rc06" />
  <img src="https://img.shields.io/badge/UIGF-v4.2%20%2F%20v4.1%20%2F%20v4.0-FF9800?style=flat-square" alt="UIGF v4.2" />
  <img src="https://img.shields.io/badge/Release_APK-~2.2_MiB-2E7D32?style=flat-square" alt="Release APK ~2.2 MiB" />
</p>

<p>
  <a href="#核心功能">核心功能</a> ·
  <a href="#支持的游戏与卡池">支持的游戏</a> ·
  <a href="#同步与数据互通">同步方式</a> ·
  <a href="#安装与升级">安装与升级</a> ·
  <a href="#开发与构建">开发与构建</a> ·
  <a href="#致谢与数据源">致谢</a> ·
  <a href="#隐私安全与开源协议">隐私与协议</a> ·
  <a href="CHANGELOG.md">更新日志</a>
</p>
</div>

---

## 核心功能

<table>
  <tr>
    <td width="50%" valign="top">
      <strong> MIUIX 柔光玻璃 UI 与丝滑交互</strong><br />
      基于 <a href="https://github.com/compose-miuix-ui/miuix"><code>compose-miuix-ui/miuix</code></a>（<code>0.9.5-rc06</code>），提供可折叠大标题 <code>GlassTopAppBar</code>、底部 4 Tab 柔光玻璃 Dock（滑动切页 + 双击回顶）、双边果冻弹簧 Tab 指示器（<code>JellyTabRow</code>）与轻量物理动效（尊重系统减弱动画设置）、原生弹簧侧滑动画（<code>PagerNavigationSpringSpec</code>）与冷启动自动记忆上次游戏/账号。
    </td>
    <td width="50%" valign="top">
      <strong>多维抽卡分析与明细检索</strong><br />
      核心 KPI、稀有度环形图、保底进度条、可展开出金柱状图与五星/S 级出货一览，自动匹配角色/武器/音擎/邦布头像，支持三游时间窗 50/50 歪池判定、原神角色活动祈愿「捕获明光」独立识别、次数统计与专属渐变视觉，以及按卡池、稀有度、类型、关键词的多条件明细筛选。
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <strong>三游实时便笺与每日福利签到</strong><br />
      「我的」页支持国服三游实时便笺、每日 <code>00:05</code> 自动福利签到（可折叠签到卡片），以及三游前瞻直播兑换码自动获取与一键复制。
    </td>
    <td width="50%" valign="top">
      <strong>极致轻量与本地离线安全</strong><br />
      内联 18 个矢量图标、单份高压缩 WebP 自适应图标与 R8 全量压缩，单 DEX 正式包约 <strong>2.2 MiB</strong>（Coil 缓存封顶 24 MB）；Room 本地存储、Keystore <code>AES-256-GCM</code> 加密凭证（fail-closed）、不落盘 <code>authkey</code>、禁用系统备份；支持 48 小时周期静默检查更新与「关于」页手动检查，内置 jsDelivr CDN / GitHub Pages / GitHub 多线路下载与 SHA-256 校验一键安装。
    </td>
  </tr>
</table>

## 支持的游戏与卡池

| 游戏 | 代码 | 覆盖卡池 | 特性适配 |
| :--- | :--- | :--- | :--- |
| **原神** | `hk4e` / `hk4e_ugc` | 角色活动（`301`/`400`）、武器活动（`302`）、集录（`500`）、常驻（`200`）、新手（`100`）、千星奇域（`1000`/`2000`/`20011`/`20012`/`20021`/`20022`） | 自动合并角色双池共享保底，识别角色活动祈愿「捕获明光」保底机制，融合 `getBeyondGachaLog` 千星奇域卡池 |
| **崩坏：星穹铁道** | `hkrpg` | 角色活动（`11`）、光锥活动（`12`）、角色/光锥联动跃迁（`21`/`22`）、群星（`1`）、始发（`2`） | 升级 `/common/hkrpg_gacha_record/api/` 接口，联动跃迁自动路由 `getLdGachaLog` |
| **绝区零** | `nap` | 独家频段（`2`）、音擎频段（`3`）、常驻频段（`1`）、邦布频段（`5`）、独家重映（`102`）、音擎回响（`103`） | 自动携带 `real_gacha_type`，原生适配 `S级 / A级 / B级` 稀有度体系 |

> [!NOTE]
> 内置三游时间窗 50/50 歪池判定规则（`OffBannerRules`），覆盖星铁「星缘相邀」、绝区零「定制调频」与原神常驻历史时间窗，优先按 `itemId` 精确匹配。

## 同步与数据互通

| 方式 | 适用范围 | 说明 |
| :--- | :--- | :--- |
| **米游社扫码登录（国服）** | 原神 / 绝区零一键同步，三游便笺与福利签到 | 原生二维码登录（支持保存二维码唤起米游社相册识别），凭证经 `AES-256-GCM` 加密保存；绝区零同步时自动融合米游社开服 S 级统计（独立隔离表存储，不污染 UIGF 导出）；支持移除不玩的角色，点击刷新可恢复完整角色列表 |
| **内置云游戏自动抓链（官服）** | 《云·星穹铁道》/《云·原神》 | 全屏横屏加固 WebView，打开抽卡历史页自动拦截 `authkey` 并触发增量同步（免 Root、免装游戏本体） |
| **抽卡链接 URL 同步（全区服）** | 全游戏官服 / B服 / 国际服 / 千星奇域 | 粘贴含 `authkey` 的历史链接增量拉取，同步完成后不落盘原始链接 |
| **UIGF / SRGF JSON 互通** | 跨工具备份与迁移 | 导出支持 **UIGF `v4.2`（含 `hk4e_ugc`） / `v4.1` / `v4.0`**，导入兼容 **UIGF `v2.x/v3.0`** 与 **SRGF `v1.0`** |

## 安装与升级

前往 [GitHub Releases](https://github.com/AnieelexZ/HoYoGacha/releases/latest) 下载最新正式版 `app-release-v<version>.apk`（最低支持 **Android 8.0 / API 26**），版本变更详见 [CHANGELOG.md](CHANGELOG.md)。

- **应用内多线路更新**：首次安装后，后续正式版可直接在应用内「关于」页通过 jsDelivr 镜像或 GitHub Pages 高速下载，自动校验 SHA-256 后调起系统安装器覆盖升级，无需手动前往 GitHub Releases 页面下载。
- **固定正式签名**：CI 会强制校验以下证书指纹，所有正式版均支持直接覆盖升级并保留全部本地数据：
  ```text
  SHA-256: 55cc8b6abe41aa368ff7ceb8d4c39505d6817ab810bdd8abffc673048b930cb6
  ```
  
## 开发与构建

| 类别 | 选型 |
| :--- | :--- |
| 语言与编译 | Kotlin `2.5.0` · AGP `9.4.1` · KSP `2.3.16` · `compileSdk 37.2` / `minSdk 26` / `targetSdk 37` |
| UI 与动画 | Jetpack Compose · `compose-miuix-ui/miuix 0.9.5-rc06`（Apache-2.0）· 内联矢量图标 `AppIcons`（Apache-2.0） |
| 存储与安全 | Room `2.8.5` · SharedPreferences · Android Keystore `AES-256-GCM`（fail-closed） |
| 网络与媒体 | OkHttp `4.12.0` · `kotlinx-serialization-json 1.11.0` · Coil `2.7.0`（24 MB 磁盘缓存上限）· ZXing `3.5.3` |
| 构建优化 | R8 全量代码与资源压缩 |

<details>
<summary>项目目录结构</summary>

```text
app/src/main/java/com/hoyogacha/app/
├── data/
│   ├── local/       # Room 数据库、账号/记录实体、偏好记忆、便笺/签到缓存与 fail-closed Keystore 凭证存储
│   ├── remote/      # 抽卡 API、实时便笺/福利签到、应用内多线路更新检查与下载（含 SHA-256 校验）、前瞻兑换码拉取、通行证客户端与头像图库
│   └── repository/  # 数据合并、去重与迁移协调（不落盘 authkey）
├── domain/          # 保底/统计计算器、时间窗 50/50 歪池规则、UIGF v4.2/v4.1/v4.0 编解码
├── model/           # 游戏、卡池、实时便笺、签到与统计模型定义
└── ui/
    ├── components/  # 图表、头像、二维码、内联图标 AppIcons 与加固后的云游戏与 Geetest 安全验证 WebView 弹窗
    ├── screens/     # 概览（Overview）、同步（Sync）、我的（Profile）、关于（About）
    └── theme/       # MIUIX配色与主题配置
```

</details>

<details>
<summary>本地构建与 GitHub Actions 自动发版</summary>

环境要求：**JDK 17+**、**Android SDK（`compileSdk 37.2` / `minSdk 26` / `targetSdk 37`）**。

**Linux / macOS**

```bash
# 运行全部单元测试
./gradlew --no-daemon :app:testDebugUnitTest

# 打包 Debug APK（输出：app/build/outputs/apk/debug/app-debug-v<versionName>.apk）
./gradlew --no-daemon :app:assembleDebug

# 打包 Release APK（未配置 RELEASE_STORE_FILE 时本地自动回退为 debug 签名）
./gradlew --no-daemon :app:assembleRelease
```

**Windows（PowerShell）**

```powershell
.\build.ps1            # 运行单元测试并打包 Debug APK
.\build.ps1 -Task test # 仅运行单元测试
.\build.ps1 -Task apk  # 仅打包 Debug APK
```

**GitHub Actions 自动发版**

工作流位于 [`.github/workflows/release.yml`](.github/workflows/release.yml)。推送 `v*` 标签或手动触发 `workflow_dispatch` 时，会自动解码 Secrets 中的永久签名密钥库、执行单测与 R8 Release 构建、校验签名证书指纹并发布 GitHub Release（标签含 `-` 时自动标为 Pre-release）。

</details>

## 致谢与数据源

感谢以下开源项目与社区数据源（完整许可说明见 [`NOTICE`](NOTICE)）：

- **UI 组件与图标**：[`compose-miuix-ui/miuix`](https://github.com/compose-miuix-ui/miuix)（Apache-2.0）、AndroidX Material Icons（Apache-2.0，内联于 [`AppIcons.kt`](app/src/main/java/com/hoyogacha/app/ui/components/AppIcons.kt)）
- **标准与规则参考**：
  - [UIGF-org](https://uigf.org)（UIGF v4.2 / v4.1 / v4.0、SRGF v1.0、[`mihoyo-api-sdk`](https://github.com/UIGF-org/mihoyo-api-sdk) MIT）
  - [`Scighost/Starward`](https://github.com/Scighost/Starward)（MIT，参考时间窗 50/50 规则与三游实时便笺接口/签名/设备头规范）
  - [`seriaati/genshin.py`](https://github.com/seriaati/genshin.py)（MIT，参考绝区零 2.0 随便观/百通宝字段与游戏福利签到接口/签名）
  - [`Ljzd-PRO/nonebot-plugin-mystool`](https://github.com/Ljzd-PRO/nonebot-plugin-mystool)（MIT，参考国服星铁小组件便笺接口与签名）
  - [`AUTO-MAS-Project/AUTO-MAS`](https://github.com/AUTO-MAS-Project/AUTO-MAS)（AGPL-3.0，仅参考米游社风控验证码错误码集合与星铁小组件请求头兼容说明，未复制源码）
  - [`atian25/zzz-stats`](https://github.com/atian25/zzz-stats)（MIT，参考米游社绝区零「调频统计工具」`nap_gacha_record` 接口路径、版本分片上限与响应结构）
- **运行时图标数据源**（均由客户端动态拉取，**不随源码或 APK 分发**）：
  - [`Mar-7th/StarRailRes`](https://github.com/Mar-7th/StarRailRes)（AGPL-3.0，经 jsDelivr 加载角色/光锥与开拓力图标）
  - [`ZZZure/ZZZ-Plugin`](https://github.com/ZZZure/ZZZ-Plugin)（AGPL-3.0，经 jsDelivr 加载绝区零电量图标）
  - [`EnkaNetwork/API-docs`](https://github.com/EnkaNetwork/API-docs) & `enka.network`
  - Project Amber（`gi.yatta.moe`，原神角色/武器与原粹树脂图标）
  - Hakush.in（`api.hakush.in`）
  - 米游社观测枢公开静态接口（`api-takumi-static.mihoyo.com`、`act-webstatic.mihoyo.com`）
- **前瞻直播兑换码社区数据源**（由客户端动态拉取，作为米游社官方前瞻接口的限时补充镜像）：
  - [`babalae/genshin-redeem-code`](https://github.com/babalae/genshin-redeem-code)（原神前瞻兑换码社区镜像）
  - [`moesnow/March7thAssistant`](https://github.com/moesnow/March7thAssistant)（星铁前瞻兑换码社区镜像）

## 隐私安全与开源协议

- **非官方与商标声明**：本项目为非官方、免费、无广告的个人开源工具，与 **米哈游（miHoYo Co., Ltd. / Cognosphere Pte. Ltd. / HoYoverse）** 及 **小米（Xiaomi Corporation / HyperOS / 澎湃OS）** 无任何隶属、合作、赞助或授权关系。
- **游戏素材与启动图标版权**：所有游戏名称、角色名称及运行时动态加载的图标/素材版权归米哈游所有。本仓库中的应用启动图标（`ic_launcher_*`）为维护者使用 AI 生成的非商业同人图，角色 IP 版权仍归米哈游所有，不包含在 GPL-3.0 商业/商标再授权范围内（详见 [`NOTICE`](NOTICE)）。
- **漏洞报告与安全模型**：应用不设任何开发者自有服务器或统计 SDK，安全策略与漏洞报告方式见 [`SECURITY.md`](SECURITY.md)。
- **开源协议**：除 [`NOTICE`](NOTICE) 中单独声明排除的启动图标外，本项目源代码遵循 [**GNU General Public License v3.0（GPL-3.0）**](LICENSE) 发布。

<details>
<summary>完整外部网络请求域名清单</summary>

仅在用户主动同步、查看实时便笺、执行每日游戏福利签到、48 小时周期静默检查更新元数据或用户主动检查/下载更新、拉取前瞻兑换码及刷新图库时访问以下域名：

- **官方抽卡、便笺、签到、前瞻公告与通行证接口**：`public-operation-{hk4e,hkrpg,nap}.mihoyo.com`、`public-operation-{hk4e,hkrpg,nap}-sg.hoyoverse.com`、`passport-api.miyoushe.com`、`api-takumi.miyoushe.com`、`api-takumi.mihoyo.com`、`api-takumi-record.mihoyo.com`、`act-api-takumi.mihoyo.com`、`act-nap-api.mihoyo.com`、`act.mihoyo.com`、`public-data-api.mihoyo.com`、`ys.mihoyo.com`、`sr.mihoyo.com`、`bbs-api.miyoushe.com`、`bbs-api.mihoyo.com`
- **交互式安全验证与更新检查**：`static.geetest.com`（仅在触发风控时供用户手动完成验证）、`gitee.com` / `fastly.jsdelivr.net` / `cdn.jsdelivr.net` / `anieelexz.github.io` / `github.com`（用于每 48 小时静默检查或手动检查更新元数据，以及在用户确认后多线路下载正式版 APK）
- **图库、公开静态资源与社区镜像**：`gi.yatta.moe`、`cdn.jsdelivr.net`、`enka.network`、`api.hakush.in`、`api-takumi-static.mihoyo.com`、`act-webstatic.mihoyo.com`、`cnb.cool`、`m7a.top`、`raw.githubusercontent.com`

</details>
