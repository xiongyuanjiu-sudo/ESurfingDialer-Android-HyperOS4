# ESurfingDialer Android (HyperOS 4 / Android 14+)

纯原生 Kotlin + Jetpack Compose 重写的天翼校园网（CCTP + 可选 H3C 网页 Portal）客户端，采用 **Miuix (`0.9.5-rc05`)** 实现 HyperOS 4 液态玻璃与大圆角视觉规范。

> **适配说明**：
> - **纯 App 客户端认证（默认模式）**：完整支持标准天翼校园网（CCTP）自动认证与心跳保活，**不触发网页 Portal 登录**，适用于仅需天翼客户端认证的高校。
> - **网页 Portal 自动登录（可选）**：目前**仅针对「五邑大学」的 H3C 网页 Portal（`http://172.17.18.2:9092/portal/`）进行了完整抓包与适配**；其他高校如需先过网页认证再走天翼客户端，可在账号编辑页手动开启并填写本校 Portal 地址尝试，不保证兼容非五邑大学形态的网页 Portal。

## 核心特性

- **纯原生零 `.so` 依赖**：完整实现 9 种 CCTP 加密算法（AES-CBC/ECB、3DES-CBC/ECB、SM4-CBC/ECB、ZUC、ModXTEA、ModXTEA-IV）、固定 ZSM 与动态 ZSM v2 头部解析。
- **Wi-Fi 独占强制路由**：基于 Android 14+ `ConnectivityManager` 监听 Wi-Fi 状态，仅在连接 Wi-Fi 时自动触发认证；移动网络与 Wi-Fi 同时在线时，所有 TCP Socket 与 DNS 解析均通过 `Network.socketFactory` 与 `Network.getAllByName` 强制绑定到 Wi-Fi 网卡，绝不走移动流量。
- **2026-09-19 生产级修复全量移植**：
  1. 重认证前先尽力发送 `TERM` 清理旧会话，随后轮换 UUIDv4 `Client-ID` 并清空旧会话状态；
  2. 登录解密 XML 缺少 `<keep-url>` 立即判失败，输出脱敏诊断摘要并执行 1s→30s 指数退避；
  3. 登录成功且会话已初始化后，以 `KEEP` 心跳作为权威在线探针，避免冗余 204 探测。
- **HyperOS 4 风格 UI**：使用 `MiuixTheme` + `GlassTopAppBar` + `GlassNavigationBar` + `GlassBottomSheet` + `Card` / `SwitchPreference` / `ArrowPreference`。
- **完整系统集成**：Android 14+ `specialUse` 前台保活服务、通知栏快捷开关磁贴（Quick Settings Tile）、多账号 Android Keystore AES-GCM 加密存储、Wi-Fi SSID 白名单与 IP 变更自动重认证、异步短信验证码弹窗、脱敏日志查看与导出。

## 使用说明

1. **账号配置**：
   - **纯天翼客户端认证（通用默认）**：点击「+ 纯天翼账号」填写天翼客户端账号密码即可，App 会自动探测并完成 CCTP 认证与心跳保活，不执行任何网页认证。
   - **五邑大学双重认证**：点击「+ 五邑大学预设」可一键填入五邑大学 H3C Portal 地址（`http://172.17.18.2:9092/portal/`），按提示填写天翼客户端账密及独立的网页 Portal 账密（若相同可留空自动复用）。
   - **其他高校网页 Portal**：目前仅对五邑大学完成网页登录适配；若你所在学校也使用同类 H3C 网页 Portal，可手动开启「启用网页 Portal 认证（H3C）」并修改 Portal 地址自行测试。
2. **保活策略**：可在首页/设置中按需组合开启：
   - **本地零流量 VPN 占位通道**（`10.255.254.0/30` TUN，提升系统后台存活权重，不转发实际流量）；
   - **WifiLock** 与 **息屏 WakeLock**；
   - **15 分钟定时看门狗**与 **开机自启**；
   - **通知栏快捷磁贴**：可在系统控制中心直接触发连接/断开。
3. **HyperOS 4 后台保活建议**：
   - 首次启动授予通知权限（用于前台保活状态栏常驻通知）；如需读取当前 Wi-Fi SSID 用于白名单匹配，请授予精确定位权限。
   - 在系统「应用设置 → 省电策略」中将该应用设为 **无限制**，并在最近任务界面下拉锁定，以获得最稳定的长期保活体验。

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

- 本项目基于 [MIT License](LICENSE) 开源。
- 本项目仅用于技术学习、协议研究与个人合法校园网接入辅助，请勿用于任何违反所在学校网络管理规定或相关法律法规的用途。

