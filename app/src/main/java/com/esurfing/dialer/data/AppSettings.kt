package com.esurfing.dialer.data

import com.esurfing.dialer.core.engine.DialerConfig
import com.esurfing.dialer.core.protocol.ProtocolConstants
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class AccountProfile(
    val id: String = UUID.randomUUID().toString(),
    val label: String = "",
    val user: String = "",
    val password: String = "",
    val smsCode: String = "",
    val portalUrl: String = "",
    val portalAutoLogin: Boolean = false,
    val portalUser: String = "",
    val portalPassword: String = "",
    val portalMac: String = "",
) {
    companion object {
        const val WUYI_PORTAL_URL = "http://172.17.18.2:9092/portal/"

        fun genericPreset(): AccountProfile = AccountProfile(
            label = "天翼校园网",
            portalAutoLogin = false,
            portalUrl = "",
        )

        fun wuyiUniversityPreset(): AccountProfile = AccountProfile(
            label = "五邑大学校园网",
            portalAutoLogin = true,
            portalUrl = WUYI_PORTAL_URL,
        )
    }
}

@Serializable
enum class NavBarStyle(val label: String) {
    GLASS("HyperOS 4 液态玻璃"),
    FLOATING("悬浮胶囊"),
    ATTACHED("经典贴底"),
}

@Serializable
enum class ThemeModeOption(val label: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色模式"),
    DARK("深色模式"),
    MONET_SYSTEM("莫奈动态色"),
}

@Serializable
data class AppSettings(
    val accounts: List<AccountProfile> = emptyList(),
    val activeAccountId: String = "",
    val userAgent: String = ProtocolConstants.DEFAULT_USER_AGENT,
    val legacyUserAgent: String = ProtocolConstants.DEFAULT_LEGACY_USER_AGENT,
    val captiveUrl: String = ProtocolConstants.DEFAULT_CAPTIVE_URL,
    val ssidFilterEnabled: Boolean = false,
    val allowedSsidsCsv: String = "",
    val reauthOnIpChange: Boolean = true,
    val keepAliveVpnEnabled: Boolean = false,
    val keepAliveWifiLock: Boolean = true,
    val keepAliveWatchdogEnabled: Boolean = true,
    val keepScreenOffWakeLock: Boolean = false,
    val autoStartOnBoot: Boolean = false,
    val debugLogging: Boolean = false,
    val navBarStyle: NavBarStyle = NavBarStyle.GLASS,
    val themeMode: ThemeModeOption = ThemeModeOption.SYSTEM,
    val enableBlur: Boolean = true,
) {
    val activeAccount: AccountProfile?
        get() = accounts.firstOrNull { it.id == activeAccountId } ?: accounts.firstOrNull()

    fun toDialerConfig(): DialerConfig {
        val acc = activeAccount
        val ssids = allowedSsidsCsv
            .split(",", ";", "\n")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()

        return DialerConfig(
            accountLabel = acc?.label.orEmpty(),
            user = acc?.user.orEmpty(),
            password = acc?.password.orEmpty(),
            smsCode = acc?.smsCode.orEmpty(),
            portalUrl = acc?.portalUrl.orEmpty(),
            portalAutoLogin = acc?.portalAutoLogin == true,
            portalUser = acc?.portalUser.orEmpty(),
            portalPassword = acc?.portalPassword.orEmpty(),
            portalMac = acc?.portalMac.orEmpty(),
            userAgent = userAgent.ifBlank { ProtocolConstants.DEFAULT_USER_AGENT },
            legacyUserAgent = legacyUserAgent.ifBlank { ProtocolConstants.DEFAULT_LEGACY_USER_AGENT },
            captiveUrl = captiveUrl.ifBlank { ProtocolConstants.DEFAULT_CAPTIVE_URL },
            ssidFilterEnabled = ssidFilterEnabled,
            allowedSsids = ssids,
            reauthOnIpChange = reauthOnIpChange,
        )
    }
}
