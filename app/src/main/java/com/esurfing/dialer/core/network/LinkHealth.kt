package com.esurfing.dialer.core.network

/**
 * Shared link-layer health baseline. Mirrors ESurfingDialer-Core
 * `src/protocol/link_health.rs` and `spec/protocol.json` (`link_health`).
 *
 * Two situations motivated this helper:
 * 1. A stale DHCP lease leaves Wi-Fi with an IPv4 whose gateway no longer answers
 *    ARP. Probes then fail with EHOSTUNREACH / ENETUNREACH / "No route to host".
 *    That is a link problem, not an authentication problem: report it as
 *    `LINK_UNREACHABLE` and back off instead of hammering the portal.
 * 2. A successful H3C portal login followed by open internet access must not read
 *    as an authentication failure in the `EXTERNAL_WIFI_ONLINE` status text.
 */
object LinkHealth {
    /** Seconds a portal-logged state may stay without progress before retrying. */
    const val PORTAL_LOGGED_RETRY_MS: Long = 120_000L

    private val LINK_UNREACHABLE_PATTERNS = listOf(
        "host is unreachable",
        "network is unreachable",
        "no route to host",
        "address not available",
        "cannot assign requested address",
        "ehostunreach",
        "enetunreach",
    )

    fun isLinkUnreachableError(error: String?): Boolean {
        val lower = error?.lowercase() ?: return false
        return LINK_UNREACHABLE_PATTERNS.any { lower.contains(it) }
    }

    fun linkUnreachableMessage(ipv4: String?): String = if (ipv4.isNullOrBlank()) {
        "Wi-Fi 无法到达网关（IP 可能已失效），请重新获取 DHCP 租约"
    } else {
        "Wi-Fi ($ipv4) 无法到达网关（IP 可能已失效），请重新获取 DHCP 租约"
    }

    fun externalOnlineMessage(portalLogged: Boolean, remainingSec: Int?): String {
        val prefix = if (portalLogged) "网页 Portal 已登录，上游已放行直连" else "已连通公网"
        return if (remainingSec != null) "$prefix · ${remainingSec}s 后巡检" else "$prefix · 每 25s 巡检"
    }

    fun linkUnreachableBackoffMs(count: Int): Long = when {
        count <= 1 -> 5_000L
        count == 2 -> 10_000L
        count == 3 -> 20_000L
        else -> 30_000L
    }
}
