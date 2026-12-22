# ESurfingDialer Android (HyperOS 4 / Android 14+)

基于纯原生 Kotlin 与 Jetpack Compose 编写的**中国电信「天翼校园网」**（ESurfing，CCTP + 可选 H3C 网页 Portal）开源客户端，界面采用 **Miuix (`0.9.5-rc05`)** 打造，贴合小米澎湃 OS 4 的视觉体验。

> **多仓库拆分说明**：
> - **上游核心仓库**：[ESurfingDialer-Core](https://gitee.com/xiong-yuanjiu/ESurfingDialer-Core)（共享 CCTP 加解密、协议解析、核心数据模型 `esurfing-core` 与跨端 `spec/` 规范及测试向量）
> - **Windows 客户端仓库**：[ESurfingDialer-Windows](https://gitee.com/xiong-yuanjiu/ESurfingDialer-Windows)（纯 Rust + `eframe`/`egui`，直接依赖 `esurfing-core`）
> - **OpenWrt 路由器仓库**：[ESurfingDialer-OpenWrt](https://gitee.com/xiong-yuanjiu/ESurfingDialer-OpenWrt)（纯 Rust `musl` 多拨多腿守护进程 + LuCI，直接依赖 `esurfing-core`）
> - **Android 客户端仓库**：本仓库（当前保留原生 Kotlin 实现，协议规范与测试向量以 `ESurfingDialer-Core/spec/` 为上游）

> **适配说明**：
> - **纯 App 客户端认证（默认）**：开箱即用，支持标准天翼校园网（CCTP）自动认证与后台心跳保活，**不会触发网页 Portal 登录**，适合只需要天翼客户端认证的高校。
> - **网页 Portal 自动登录（可选）**：目前**仅针对五邑大学的 H3C 网页 Portal 完成适配与测试**；如果所在高校同样需要先过网页认证再走天翼客户端，可在账号编辑页手动开启并填写本校 Portal 地址尝试（不保证兼容其他学校的网页 Portal 形态）。

## 核心特性

- **纯原生零 `.so` 依赖**：完整实现 9 种 CCTP 加密算法（AES-CBC/ECB、3DES-CBC/ECB、SM4-CBC/ECB、ZUC、ModXTEA、ModXTEA-IV）、固定 ZSM 与动态 ZSM v2 头部解析。
- **Wi-Fi 独占路由**：通过 Android 14+ `ConnectivityManager` 监听 Wi-Fi 状态，仅在连上 Wi-Fi 时自动认证；移动网络与 Wi-Fi 并存时，所有 Socket 与 DNS 解析均绑定到 Wi-Fi 网卡，避免认证和心跳流量误走移动数据。
- **可靠的会话与重连机制**：重连前先尝试发送 `TERM` 清理旧会话并轮换 `Client-ID`；登录响应异常时输出脱敏诊断摘要并按 1s→30s 指数退避重试；在线期间直接以 `KEEP` 心跳检测连接状态，减少无效探测。
- **澎湃 OS 4 风格界面**：使用 `MiuixTheme` + `GlassTopAppBar` + `GlassNavigationBar` + `GlassBottomSheet` + `Card` / `SwitchPreference` / `ArrowPreference`。
- **完整系统集成**：支持 Android 14+ `specialUse` 前台保活服务、通知栏快捷磁贴、Android Keystore AES-GCM 账号加密存储、Wi-Fi SSID 白名单、IP 变更自动重连、短信验证码异步弹窗与脱敏日志导出。

## 后台保活与稳定性

- **双网隔离不串网**：同时开启 Wi-Fi 和移动数据时，部分客户端容易因系统默认路由切换而掉线或走流量。本应用将进程、Socket 与本地 Wi-Fi IPv4 源地址锁定在 Wi-Fi 网卡上，确保认证和心跳只走校园网。
- **多策略后台保活**：
  - **前台常驻 + 划卡拉起**：通过 `specialUse` 前台服务常驻后台，若在最近任务中不小心划掉卡片，会自动预约 2 秒后重新拉起；
  - **零流量本地 VPN 占位**：可开启仅路由 `10.255.254.0/30` 的本地虚拟通道（不接管 `0.0.0.0/0` 默认路由，并排除自身流量），在不影响正常网速的前提下提高后台存活权重，减少息屏冻结；
  - **多重唤醒兜底**：支持 `WifiLock`、可选息屏 `WakeLock`、`AlarmManager` 定时心跳唤醒、15 分钟看门狗以及 `JobScheduler` 补位，并支持开机自启。
- **会话恢复与自动重连**：活跃会话会加密缓存在本地，进程被清理重启后可直接恢复 `KEEP` 心跳，减少重复顶号或误报“已在线”；IP 变化时自动重连，断开 Wi-Fi 后进入深度待机。
- **轻量驻留与快捷设置**：纯原生实现，无多余后台组件；内置澎湃 OS / MIUI / OriginOS / 鸿蒙等系统的自启动和省电策略快捷跳转，免 Root 即可完成基础保活配置。
- **一键更换公网 IP**：首页「更换公网 IP」按钮请求系统断开并重连 Wi-Fi 以重新获取 DHCP 租约（30 秒冷却）；Android 10+ 限制应用直接重连 Wi-Fi 时会转为打开系统 Wi-Fi 面板引导手动重连，拿到新 IP 后自动重新认证。

> **关于系统保活反馈的说明**：
> - **ColorOS 系统的保活问题请勿反馈**：由于 OPPO 为换取系统流畅的假象强杀后台，本应用无法绕过此类系统级强杀策略，因此暂不受理 ColorOS 相关的保活问题反馈。
> - 除 ColorOS 外，**其他任何定制 ROM 的适配或保活问题均欢迎提交 Issue 反馈**。

## 使用说明

1. **账号配置**：
   - **纯天翼客户端认证（通用默认）**：点击「+ 纯天翼账号」填写天翼客户端账号密码即可，App 会自动探测并完成 CCTP 认证与心跳保活，不执行任何网页认证。
   - **五邑大学双重认证**：点击「+ 五邑大学预设」可一键填入预设的五邑大学 Portal 配置，按提示填写天翼客户端账密及独立的网页 Portal 账密（若相同可留空自动复用）。
   - **其他高校网页 Portal**：目前仅对五邑大学完成网页登录适配；若所在学校也使用同类 H3C 网页 Portal，可手动开启「启用网页 Portal 认证（H3C）」并修改 Portal 地址自行测试。
2. **保活策略**：可在首页/设置中按需组合开启：
   - **本地零流量 VPN 占位通道**（`10.255.254.0/30` TUN，用于提升系统后台存活权重，不转发实际网络流量）；
   - **WifiLock** 与 **息屏 WakeLock**；
   - **15 分钟定时看门狗**与 **开机自启**；
   - **通知栏快捷磁贴**：可在系统控制中心直接触发连接/断开。
3. **HyperOS 4 后台保活建议**：
   - 首次启动授予通知权限（用于前台保活状态栏常驻通知）；如需读取当前 Wi-Fi SSID 用于白名单匹配，请授予精确定位权限。
   - 在系统「应用设置 → 省电策略」中将该应用设为 **无限制**，并在最近任务界面锁定，以提升后台驻留稳定性。

## 项目结构

```text
app/src/main/java/com/esurfing/dialer/
├── core/
│   ├── crypto/      # 9 种 CCTP 加密算法与密钥派生实现
│   ├── engine/      # 认证状态机、心跳调度与脱敏日志存储
│   ├── network/     # Wi-Fi 网卡绑定 HTTP 客户端、Portal/SMS/MAC 解析
│   ├── protocol/    # ZSM/ZSM v2 报文、XML 载荷与会话管理
│   └── rom/         # ROM 后台保活辅助
├── data/            # DataStore 配置与 Android Keystore AES-GCM 凭据加密
├── service/         # 前台保活服务、本地占位 VPN、Tile 磁贴、看门狗与开机自启
└── ui/              # 基于 Miuix 的 Compose 界面与 ViewModel
```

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

### Release 签名配置（可选）

项目默认在未配置正式签名时自动回退到 `debug` 签名，便于直接克隆编译。若需打正式签名包，可在项目根目录创建 `keystore.properties`（已被 `.gitignore` 忽略）或设置同名环境变量：

```properties
storeFile=release.jks
storePassword=your_store_password
keyAlias=your_key_alias
keyPassword=your_key_password
```

对应环境变量为 `RELEASE_STORE_FILE`、`RELEASE_STORE_PASSWORD`、`RELEASE_KEY_ALIAS`、`RELEASE_KEY_PASSWORD`。

## 开源协议与免责声明

- 本项目基于 [MIT License](LICENSE) 开源，为独立开发的第三方客户端，与任何电信运营商及高校均无隶属或官方合作关系。
- 本项目仅用于技术学习与个人合法校园网接入辅助，使用者应自行遵守所在学校的网络管理规定及相关法律法规。

