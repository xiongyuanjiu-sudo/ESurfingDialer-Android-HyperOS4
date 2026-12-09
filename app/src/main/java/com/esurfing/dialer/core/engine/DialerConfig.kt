package com.esurfing.dialer.core.engine

import com.esurfing.dialer.core.protocol.ProtocolConstants

data class DialerConfig(
    val accountLabel: String = "",
    val user: String = "",
    val password: String = "",
    val smsCode: String = "",
    val portalUrl: String = "",
    val portalAutoLogin: Boolean = false,
    val portalUser: String = "",
    val portalPassword: String = "",
    val portalMac: String = "",
    val userAgent: String = ProtocolConstants.DEFAULT_USER_AGENT,
    val legacyUserAgent: String = ProtocolConstants.DEFAULT_LEGACY_USER_AGENT,
    val captiveUrl: String = ProtocolConstants.DEFAULT_CAPTIVE_URL,
    val ssidFilterEnabled: Boolean = false,
    val allowedSsids: Set<String> = emptySet(),
    val reauthOnIpChange: Boolean = true,
) {
    val hasCredentials: Boolean
        get() = user.isNotBlank() && password.isNotBlank()

    val effectivePortalUser: String
        get() = portalUser.ifBlank { user }

    val effectivePortalPassword: String
        get() = portalPassword.ifBlank { password }
}
