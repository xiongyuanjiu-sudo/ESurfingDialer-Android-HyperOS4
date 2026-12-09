# ESurfingDialer Android (HyperOS 4 / Android 14+)

纯原生 Kotlin + Jetpack Compose 重写的天翼校园网（CCTP + 可选 H3C Portal）客户端，采用 **Miuix (`0.9.5-rc05`)** 实现 HyperOS 4 液态玻璃与大圆角视觉规范。

## 核心特性

- **纯原生零 `.so` 依赖**：完整实现 9 种 CCTP 加密算法（AES-CBC/ECB、3DES-CBC/ECB、SM4-CBC/ECB、ZUC、ModXTEA、ModXTEA-IV）、固定 ZSM 与动态 ZSM v2 头部解析。
- **Wi-Fi 独占强制路由**：基于 Android 14+ `ConnectivityManager` 监听 Wi-Fi 状态，仅在连接 Wi-Fi 时自动触发认证；移动网络与 Wi-Fi 同时在线时，所有 TCP Socket 与 DNS 解析均通过 `Network.socketFactory` 与 `Network.getAllByName` 强制绑定到 Wi-Fi 网卡，绝不走移动流量。
- **2026-09-19 生产级修复全量移植**：
  1. 重认证前先尽力发送 `TERM` 清理旧会话，随后轮换 UUIDv4 `Client-ID` 并清空旧会话状态；
  2. 登录解密 XML 缺少 `<keep-url>` 立即判失败，输出脱敏诊断摘要并执行 1s→30s 指数退避；
  3. 登录成功且会话已初始化后，以 `KEEP` 心跳作为权威在线探针，避免冗余 204 探测。
- **HyperOS 4 风格 UI**：使用 `MiuixTheme` + `GlassTopAppBar` + `GlassNavigationBar` + `GlassBottomSheet` + `Card` / `SwitchPreference` / `ArrowPreference`。
- **完整系统集成**：Android 14+ `specialUse` 前台保活服务、通知栏快捷开关磁贴（Quick Settings Tile）、多账号 Android Keystore AES-GCM 加密存储、Wi-Fi SSID 白名单与 IP 变更自动重认证、异步短信验证码弹窗、脱敏日志查看与导出。

## 构建环境要求

- **Android 系统要求**：Android 14+（`minSdk = 34`, `targetSdk = 35`, `compileSdk = 37`）
- **JDK**：JDK 17
- **构建工具链**：AGP 9.1.1 + Gradle 9.3.1（项目内置 Gradle Wrapper）+ Kotlin 2.5.0

## 编译与测试

```bash
# 运行全部单元测试（9 种加密算法、动态 ZSM v2、Portal 解析、状态轮换）
./gradlew testDebugUnitTest

# 构建 Debug APK
./gradlew assembleDebug
```

编译产物位于 `app/build/outputs/apk/debug/app-debug.apk`。

## HyperOS 4 后台保活建议

1. 首次启动授予通知权限（用于前台保活状态栏常驻通知）；如需读取当前 Wi-Fi SSID 用于白名单匹配，请授予精确定位权限。
2. 在系统「应用设置 → 省电策略」中将该应用设为 **无限制**，并在最近任务界面下拉锁定，以获得最稳定的长期保活体验。
