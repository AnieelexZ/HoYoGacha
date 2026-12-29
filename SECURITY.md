# Security Policy (安全政策)

## 支持的版本

| 版本 | 是否接收安全修复 |
| :--- | :--- |
| `2.x` | ✅ 是 |
| `< 2.0.0` | ❌ 否（请升级至最新正式版） |

## 本地安全模型

- **纯本地离线存储**：所有抽卡记录均保存在本机 Room 数据库，不上传任何开发者自有服务器，无统计分析或广告 SDK。
- **凭证保护**：米游社登录态仅在内存中与经 **Android Keystore `AES-256-GCM`** 加密的 `SharedPreferences` 中处理；若硬件/系统加密不可用，应用会拒绝明文落盘（fail-closed）。
- **不落盘临时 `authkey`**：同步完成后不会将含 `authkey` 的原始抽卡链接持久化至数据库，并在启动时自动清理旧版遗留的 `lastUrl`。
- **禁止系统备份**：`android:allowBackup="false"`，避免加密凭证或本地记录被云备份或 `adb backup` 导出。
- **WebView 加固**：内置云游戏与交互式 Geetest 安全验证 WebView 均禁用文件/内容访问与混合内容（`MIXED_CONTENT_NEVER_ALLOW`），严格限制域名白名单与外部协议/`intent://` 目标包名，云游戏 DRM 权限仅对受信任官方域名授予。

## 报告安全漏洞

如发现潜在安全漏洞、凭证泄露路径或 WebView 越权风险，请**不要**在公开 Issue 中粘贴任何真实的 `stoken`、`ltoken`、`cookie_token`、`authkey` 或个人账号信息：

1. 优先通过 GitHub 仓库页面的 **Security → Advisories → Report a vulnerability** 私密提交；
2. 若私密报告未启用，可提交不含敏感数据的简要 Issue 提醒维护者提供私密联系渠道。

请在报告中尽量包含：
- 受影响版本与 Android 系统版本
- 复现步骤或涉及的文件/代码位置
- 潜在影响与修复建议（可选）

维护者将在收到报告后尽快确认并评估修复。
