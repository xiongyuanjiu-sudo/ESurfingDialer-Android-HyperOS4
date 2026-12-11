# ESurfingDialer Android (HyperOS 4 / Android 14+)

纯原生 Kotlin + Jetpack Compose 实现的天翼校园网（CCTP + 可选 H3C 网页 Portal）开源客户端，采用 **Miuix (`0.9.5-rc05`)** 适配 HyperOS 4 视觉规范。

> **适配说明**：
> - **纯 App 客户端认证（默认模式）**：支持标准天翼校园网（CCTP）自动认证与心跳保活，**不触发网页 Portal 登录**，适用于仅需天翼客户端认证的高校。
> - **网页 Portal 自动登录（可选）**：目前**仅针对五邑大学的 H3C 网页 Portal 完成了适配与测试**；其他高校如需先完成网页认证再走天翼客户端，可在账号编辑页手动开启并填写本校 Portal 地址自行测试（暂不保证兼容其他形态的网页 Portal）。

## 核心特性

- **纯原生零 `.so` 依赖**：完整实现 9 种 CCTP 加密算法（AES-CBC/ECB、3DES-CBC/ECB、SM4-CBC/ECB、ZUC、ModXTEA、ModXTEA-IV）、固定 ZSM 与动态 ZSM v2 头部解析。
- **Wi-Fi 独占强制路由**：基于 Android 14+ `ConnectivityManager` 监听 Wi-Fi 状态，仅在连接 Wi-Fi 时自动触发认证；移动网络与 Wi-Fi 同时在线时，TCP Socket 与 DNS 解析均通过 `Network.socketFactory` 与 `Network.getAllByName` 绑定到 Wi-Fi 网卡，避免认证流量误走移动网络。
- **稳定的会话与重连机制**：
  1. 重认证前先尽力发送 `TERM` 清理旧会话，随后轮换 UUIDv4 `Client-ID` 并重置会话状态；
  2. 登录响应缺少 `<keep-url>` 时立即判为失败，输出脱敏诊断摘要并执行 1s→30s 指数退避；
  3. 会话建立后以 `KEEP` 心跳作为在线状态依据，减少冗余 204 探测。
- **HyperOS 4 风格 UI**：使用 `MiuixTheme` + `GlassTopAppBar` + `GlassNavigationBar` + `GlassBottomSheet` + `Card` / `SwitchPreference` / `ArrowPreference`。
- **完整系统集成**：Android 14+ `specialUse` 前台保活服务、通知栏快捷开关磁贴（Quick Settings Tile）、多账号 Android Keystore AES-GCM 加密存储、Wi-Fi SSID 白名单与 IP 变更自动重认证、异步短信验证码弹窗、脱敏日志查看与导出。

## 相较官方客户端的保活优势

- **双网并存稳定不掉线**：官方客户端在 Wi-Fi 与移动数据同时开启时，容易因系统默认路由切换导致心跳误走流量或会话失效。本应用通过进程绑定、Socket 绑定与 Wi-Fi IPv4 源地址锁定，使认证与 `KEEP` 心跳始终固定在校园网 Wi-Fi 网卡上。
- **HyperOS 4 / Android 14+ 多维防冻结保活矩阵**：
  - **前台服务 + 划卡自愈**：基于 `specialUse` 前台服务常驻，并在最近任务卡片被移除后自动预约 2 秒自愈拉起，减少误杀断网；
  - **零流量本地 VPN 占位通道**：建立 `10.255.254.0/30` 本地 TUN（不劫持 `0.0.0.0/0` 默认路由并排除自身流量），在不影响网速的前提下提升澎湃 OS 后台进程存活权重，显著降低息屏被冻结概率；
  - **多级唤醒与锁机制**：支持 `WifiLock`、可选息屏 `WakeLock`、`AlarmManager` 精准心跳唤醒、15 分钟定时看门狗及 `JobScheduler` 兜底，并支持开机自启。
- **会话持久化与状态自愈**：活跃会话经 Keystore 加密持久化，应用被系统回收或重启后可直接恢复 `KEEP` 心跳，减少重复踢下线或“已在线”冲突；Wi-Fi IP 变化时自动触发重认证，无 Wi-Fi 时自动进入深度待机、连网即唤醒。
- **轻量纯净与 ROM 一键配置**：纯原生 Kotlin 实现，无臃肿常驻模块与多余后台开销；内置主流国产 ROM（澎湃 OS / MIUI / ColorOS / OriginOS / 鸿蒙等）自启动与省电策略直达入口，无需 Root 即可完成长期稳定保活。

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

