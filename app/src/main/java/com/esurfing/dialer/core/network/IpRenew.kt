package com.esurfing.dialer.core.network

/**
 * Mirrors ESurfingDialer-Core `src/protocol/ip_renew.rs` and `spec/protocol.json`
 * (`ip_renew`). A campus DHCP server usually hands back the same lease on a
 * plain renew; only releasing and re-acquiring the lease (on Android: disconnect
 * and reconnect Wi-Fi) can yield a new address. Cooldown and messages stay in
 * sync with OpenWrt / Windows so the UX is identical across platforms.
 */
object IpRenew {
    const val COOLDOWN_MS: Long = 30_000L

    sealed class Outcome {
        data class Changed(val old: String, val new: String) : Outcome()
        data class Unchanged(val ip: String) : Outcome()

        val isChanged: Boolean
            get() = this is Changed

        fun message(): String = when (this) {
            is Changed -> if (old.isBlank()) "已重新获取 IP：$new" else "更换 IP 成功：$old -> $new"
            is Unchanged -> if (ip.isBlank()) {
                "已重新获取 DHCP 租约，但未拿到 IPv4，请稍后再试"
            } else {
                "已重新获取 DHCP 租约，但 IP 未变化（$ip），可稍后再试"
            }
        }
    }

    fun classify(oldIp: String?, newIp: String?): Outcome {
        val old = oldIp?.trim().orEmpty()
        val new = newIp?.trim().orEmpty()
        return if (new.isNotEmpty() && old != new) {
            Outcome.Changed(old, new)
        } else {
            Outcome.Unchanged(if (new.isEmpty()) old else new)
        }
    }

    /**
     * Remaining cooldown in seconds; `lastMs <= 0` means "never renewed".
     * Same-millisecond (or same-second) calls are still inside cooldown; only a
     * strictly earlier `nowMs` (wall clock moved backwards) disables it.
     */
    fun cooldownRemainingSec(lastMs: Long, nowMs: Long): Long {
        if (lastMs <= 0L || nowMs < lastMs) return 0L
        val elapsed = nowMs - lastMs
        return ((COOLDOWN_MS - elapsed).coerceAtLeast(0L) + 999L) / 1000L
    }
}
