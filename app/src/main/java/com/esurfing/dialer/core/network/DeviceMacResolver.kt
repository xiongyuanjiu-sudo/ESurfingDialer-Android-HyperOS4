package com.esurfing.dialer.core.network

import android.net.LinkProperties
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import okhttp3.HttpUrl
import java.io.File
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.NetworkInterface

object DeviceMacResolver {
    private val INVALID_MACS = setOf(
        "00:00:00:00:00:00",
        "02:00:00:00:00:00",
        "ff:ff:ff:ff:ff:ff",
    )

    private val MAC_QUERY_KEYS = listOf(
        "usermac",
        "wlanusermac",
        "mac",
        "userMac",
        "wlanUserMac",
        "clientmac",
    )

    /**
     * Attempts to resolve the active Wi-Fi interface's real MAC address across all Android 14+ safe sources:
     * 1. WifiInfo.macAddress (if ROM exposes it)
     * 2. NetworkInterface.hardwareAddress matching the Wi-Fi interface name or IPv4
     * 3. /sys/class/net/<iface>/address (if readable)
     * 4. IPv6 EUI-64 link-local (fe80::) address on the Wi-Fi interface
     */
    fun resolveWifiMac(
        caps: NetworkCapabilities? = null,
        lp: LinkProperties? = null,
        wifiIpv4: String? = null,
    ): String? {
        // 1. WifiInfo from NetworkCapabilities.transportInfo
        val wifiInfoMac = runCatching {
            @Suppress("DEPRECATION")
            (caps?.transportInfo as? WifiInfo)?.macAddress
        }.getOrNull()
        normalizeMac(wifiInfoMac)?.let { return it }

        val ifaceName = lp?.interfaceName?.takeIf { it.isNotBlank() }

        // 2. NetworkInterface matching interface name, IPv4, or wlan*
        resolveFromNetworkInterfaces(ifaceName, wifiIpv4)?.let { return it }

        // 3. /sys/class/net/<iface>/address
        val sysCandidates = listOfNotNull(ifaceName, "wlan0", "wlan1").distinct()
        for (name in sysCandidates) {
            val raw = runCatching { File("/sys/class/net/$name/address").readText().trim() }.getOrNull()
            normalizeMac(raw)?.let { return it }
        }

        // 4. IPv6 EUI-64 link-local address in LinkProperties
        resolveFromEui64(lp)?.let { return it }

        return null
    }

    fun extractMacFromUrl(url: HttpUrl?): String? {
        if (url == null) return null
        for (key in MAC_QUERY_KEYS) {
            val raw = url.queryParameter(key)
            normalizeMac(raw)?.let { return it }
        }
        return null
    }

    /**
     * Normalizes colon, hyphen, or compact 12-hex MAC strings into lowercase colon format (aa:bb:cc:dd:ee:ff).
     * Rejects placeholder/all-zero/broadcast MACs.
     */
    fun normalizeMac(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val hex = raw.trim().replace(":", "").replace("-", "").replace(".", "").lowercase()
        if (hex.length != 12 || !hex.all { it in '0'..'9' || it in 'a'..'f' }) return null
        val formatted = buildString(17) {
            for (i in 0 until 12 step 2) {
                if (i > 0) append(':')
                append(hex[i])
                append(hex[i + 1])
            }
        }
        return if (formatted in INVALID_MACS) null else formatted
    }

    private fun resolveFromNetworkInterfaces(preferredName: String?, wifiIpv4: String?): String? {
        val interfaces = runCatching { NetworkInterface.getNetworkInterfaces()?.toList().orEmpty() }
            .getOrDefault(emptyList())
        if (interfaces.isEmpty()) return null

        // Prioritize exact interface name or matching IPv4, then wlan* interfaces
        val prioritized = interfaces.sortedByDescending { nif ->
            when {
                preferredName != null && nif.name.equals(preferredName, ignoreCase = true) -> 3
                wifiIpv4 != null && nif.inetAddresses.toList().any { it is Inet4Address && it.hostAddress == wifiIpv4 } -> 2
                nif.name.startsWith("wlan", ignoreCase = true) -> 1
                else -> 0
            }
        }

        for (nif in prioritized) {
            val isRelevant = (preferredName != null && nif.name.equals(preferredName, ignoreCase = true)) ||
                (wifiIpv4 != null && nif.inetAddresses.toList().any { it is Inet4Address && it.hostAddress == wifiIpv4 }) ||
                nif.name.startsWith("wlan", ignoreCase = true)
            if (!isRelevant) continue

            val hw = runCatching { nif.hardwareAddress }.getOrNull()
            if (hw != null && hw.size == 6) {
                val formatted = hw.joinToString(":") { "%02x".format(it) }
                normalizeMac(formatted)?.let { return it }
            }
        }
        return null
    }

    private fun resolveFromEui64(lp: LinkProperties?): String? {
        val addrs = lp?.linkAddresses?.map { it.address }.orEmpty()
        for (addr in addrs) {
            if (addr is Inet6Address && addr.isLinkLocalAddress) {
                val bytes = addr.address
                if (bytes.size == 16 && (bytes[11].toInt() and 0xFF) == 0xFF && (bytes[12].toInt() and 0xFF) == 0xFE) {
                    val macBytes = byteArrayOf(
                        (bytes[8].toInt() xor 0x02).toByte(),
                        bytes[9],
                        bytes[10],
                        bytes[13],
                        bytes[14],
                        bytes[15],
                    )
                    val formatted = macBytes.joinToString(":") { "%02x".format(it) }
                    normalizeMac(formatted)?.let { return it }
                }
            }
        }
        return null
    }
}
