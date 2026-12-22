package com.esurfing.dialer.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import com.esurfing.dialer.core.engine.WifiPhyTelemetry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.net.Inet4Address

data class WifiLinkSnapshot(
    val wifiNetwork: Network? = null,
    val wifiConnected: Boolean = false,
    val cellularConnected: Boolean = false,
    val ssid: String? = null,
    val ipv4Address: String? = null,
    val macAddress: String? = null,
    val validated: Boolean = false,
    val captivePortal: Boolean = false,
    val phy: WifiPhyTelemetry = WifiPhyTelemetry(),
)

class WifiNetworkMonitor(context: Context) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val appContext: Context = context.applicationContext

    private val _snapshot = MutableStateFlow(WifiLinkSnapshot())
    val snapshot: StateFlow<WifiLinkSnapshot> = _snapshot.asStateFlow()

    @Volatile
    private var started = false

    @Volatile
    private var activeKeepAliveRequested = false

    @Volatile
    private var processBoundNetwork: Network? = null

    private val wifiCallback = object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
        override fun onAvailable(network: Network) {
            val caps = runCatching { cm.getNetworkCapabilities(network) }.getOrNull()
            val lp = runCatching { cm.getLinkProperties(network) }.getOrNull()
            updateWifi(network, caps, lp)
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            updateWifiFromCapabilities(network, networkCapabilities)
        }

        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            updateWifiFromLinkProperties(network, linkProperties)
        }

        override fun onLost(network: Network) {
            _snapshot.update { current ->
                if (current.wifiNetwork == null || current.wifiNetwork == network) {
                    current.copy(
                        wifiNetwork = null,
                        wifiConnected = false,
                        ssid = null,
                        ipv4Address = null,
                        macAddress = null,
                        validated = false,
                        captivePortal = false,
                        phy = WifiPhyTelemetry(),
                    )
                } else {
                    current
                }
            }
        }
    }

    private val cellularCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            _snapshot.update { it.copy(cellularConnected = true) }
        }

        override fun onLost(network: Network) {
            _snapshot.update { it.copy(cellularConnected = false) }
        }
    }

    private var keepAliveWifiCallback: ConnectivityManager.NetworkCallback? = null

    @Synchronized
    fun start() {
        if (started) {
            seedFromCurrentNetworks()
            return
        }
        started = true
        seedFromCurrentNetworks()

        val wifiRequest = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()

        runCatching { cm.registerNetworkCallback(wifiRequest, wifiCallback) }

        val cellRequest = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        runCatching { cm.registerNetworkCallback(cellRequest, cellularCallback) }
    }

    fun refreshNow() {
        if (!started) {
            start()
        } else {
            seedFromCurrentNetworks()
        }
    }

    @Synchronized
    fun bindProcessToWifi(network: Network?): Boolean {
        if (processBoundNetwork == network) return true
        val ok = runCatching { cm.bindProcessToNetwork(network) }.getOrDefault(false)
        if (ok) {
            processBoundNetwork = network
        }
        return ok
    }

    @Suppress("DEPRECATION")
    private fun seedFromCurrentNetworks() {
        runCatching {
            val networks = cm.allNetworks
            var foundWifi: Network? = null
            var foundWifiCaps: NetworkCapabilities? = null
            var foundWifiLp: LinkProperties? = null
            var foundCell = false

            for (net in networks) {
                val caps = cm.getNetworkCapabilities(net) ?: continue
                if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) continue
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                ) {
                    val lp = cm.getLinkProperties(net)
                    val hasIpv4 = extractIpv4(lp) != null
                    if (foundWifi == null || (hasIpv4 && extractIpv4(foundWifiLp) == null)) {
                        foundWifi = net
                        foundWifiCaps = caps
                        foundWifiLp = lp
                    }
                }
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                    foundCell = true
                }
            }

            _snapshot.update { current ->
                if (foundWifi != null) {
                    val sameNet = current.wifiNetwork == foundWifi
                    val ipv4 = extractIpv4(foundWifiLp) ?: if (sameNet) current.ipv4Address else null
                    val mac = DeviceMacResolver.resolveWifiMac(foundWifiCaps, foundWifiLp, ipv4)
                        ?: if (sameNet) current.macAddress else null
                    current.copy(
                        wifiNetwork = foundWifi,
                        wifiConnected = true,
                        cellularConnected = foundCell,
                        ssid = extractSsid(foundWifiCaps) ?: if (sameNet) current.ssid else null,
                        ipv4Address = ipv4,
                        macAddress = mac,
                        validated = foundWifiCaps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
                        captivePortal = foundWifiCaps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) == true,
                        phy = extractPhy(foundWifiCaps, foundWifiLp, if (sameNet) current.phy else WifiPhyTelemetry()),
                    )
                } else {
                    current.copy(
                        wifiNetwork = null,
                        wifiConnected = false,
                        cellularConnected = foundCell,
                        ssid = null,
                        ipv4Address = null,
                        macAddress = null,
                        validated = false,
                        captivePortal = false,
                        phy = WifiPhyTelemetry(),
                    )
                }
            }
        }
    }

    @Synchronized
    fun setActiveKeepAlive(enabled: Boolean) {
        if (enabled == activeKeepAliveRequested) return
        activeKeepAliveRequested = enabled
        if (enabled) {
            val wifiRequest = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build()
            val cb = object : ConnectivityManager.NetworkCallback() {}
            val ok = runCatching { cm.requestNetwork(wifiRequest, cb) }.isSuccess
            if (ok) {
                keepAliveWifiCallback = cb
            } else {
                activeKeepAliveRequested = false
            }
        } else {
            keepAliveWifiCallback?.let { runCatching { cm.unregisterNetworkCallback(it) } }
            keepAliveWifiCallback = null
        }
    }

    @Synchronized
    fun stop() {
        if (!started) return
        started = false
        bindProcessToWifi(null)
        setActiveKeepAlive(false)
        runCatching { cm.unregisterNetworkCallback(wifiCallback) }
        runCatching { cm.unregisterNetworkCallback(cellularCallback) }
        _snapshot.value = WifiLinkSnapshot()
    }

    fun reportWifiConnectivity(network: Network) {
        runCatching { cm.reportNetworkConnectivity(network, true) }
    }

    /**
     * Try to force the system to re-associate Wi-Fi, which triggers a fresh DHCP
     * handshake. On Android 10+ apps targeting Q or later, WifiManager.reconnect()
     * always returns false (see Android SDK docs); callers must handle `false` by
     * asking the user to toggle Wi-Fi / forgetting the network manually.
     * Returns true when the platform accepted the request.
     */
    fun requestWifiReconnect(): Boolean {
        val wm = appContext.getSystemService(WifiManager::class.java) ?: return false
        val accepted = runCatching { wm.reconnect() }.getOrDefault(false)
        if (accepted) {
            runCatching { wm.reassociate() }
        }
        return accepted
    }

    private fun extractSsid(caps: NetworkCapabilities?): String? {
        val rawSsid = (caps?.transportInfo as? WifiInfo)?.ssid
        return rawSsid
            ?.trim()
            ?.removePrefix("\"")
            ?.removeSuffix("\"")
            ?.takeIf { it.isNotEmpty() && !it.equals("<unknown ssid>", ignoreCase = true) }
    }

    private fun extractIpv4(lp: LinkProperties?): String? = lp?.linkAddresses
        ?.map { it.address }
        ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
        ?.hostAddress

    private fun updateWifi(
        network: Network,
        caps: NetworkCapabilities?,
        lp: LinkProperties?,
    ) {
        if (caps != null && !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            return
        }
        val cleanSsid = extractSsid(caps)
        val ipv4 = extractIpv4(lp)
        val mac = DeviceMacResolver.resolveWifiMac(caps, lp, ipv4)
        val validated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        val captive = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) == true

        _snapshot.update { current ->
            current.copy(
                wifiNetwork = network,
                wifiConnected = true,
                ssid = cleanSsid ?: current.ssid,
                ipv4Address = ipv4 ?: current.ipv4Address,
                macAddress = mac ?: current.macAddress,
                validated = validated,
                captivePortal = captive,
                phy = extractPhy(caps, lp, current.phy),
            )
        }
    }

    private fun updateWifiFromCapabilities(network: Network, caps: NetworkCapabilities) {
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            return
        }
        val cleanSsid = extractSsid(caps)
        val mac = DeviceMacResolver.resolveWifiMac(caps, null, _snapshot.value.ipv4Address)
        val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val captive = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)

        _snapshot.update { current ->
            val nextSsid = cleanSsid ?: current.ssid
            val nextMac = mac ?: current.macAddress
            val nextPhy = extractPhy(caps, null, current.phy)
            if (current.wifiNetwork == network &&
                current.wifiConnected &&
                current.ssid == nextSsid &&
                current.macAddress == nextMac &&
                current.validated == validated &&
                current.captivePortal == captive &&
                current.phy == nextPhy
            ) {
                current
            } else {
                current.copy(
                    wifiNetwork = network,
                    wifiConnected = true,
                    ssid = nextSsid,
                    macAddress = nextMac,
                    validated = validated,
                    captivePortal = captive,
                    phy = nextPhy,
                )
            }
        }
    }

    private fun updateWifiFromLinkProperties(network: Network, lp: LinkProperties) {
        val ipv4 = extractIpv4(lp)
        val mac = DeviceMacResolver.resolveWifiMac(null, lp, ipv4)
        _snapshot.update { current ->
            val nextIp = ipv4 ?: current.ipv4Address
            val nextMac = mac ?: current.macAddress
            val nextPhy = extractPhy(null, lp, current.phy)
            if (current.wifiNetwork == network &&
                current.wifiConnected &&
                current.ipv4Address == nextIp &&
                current.macAddress == nextMac &&
                current.phy == nextPhy
            ) {
                current
            } else {
                current.copy(
                    wifiNetwork = network,
                    wifiConnected = true,
                    ipv4Address = nextIp,
                    macAddress = nextMac,
                    phy = nextPhy,
                )
            }
        }
    }

    private fun extractPhy(
        caps: NetworkCapabilities?,
        lp: LinkProperties?,
        fallback: WifiPhyTelemetry,
    ): WifiPhyTelemetry {
        val info = caps?.transportInfo as? WifiInfo
        val freq = info?.frequency?.takeIf { it > 0 } ?: fallback.frequencyMhz
        val txLink = info?.linkSpeed?.takeIf { it > 0 } ?: fallback.linkSpeedMbps
        val rxLink = info?.rxLinkSpeedMbps?.takeIf { it > 0 } ?: fallback.rxLinkSpeedMbps
        val rssi = info?.rssi?.takeIf { it > -120 && it < 0 } ?: fallback.rssiDbm
        val stdLabel = info?.let { formatWifiStandard(it.wifiStandard) }?.ifEmpty { fallback.wifiStandardLabel }
            ?: fallback.wifiStandardLabel

        val gw = lp?.routes
            ?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
            ?.gateway
            ?.hostAddress
            ?.takeIf { it.isNotBlank() }
            ?: fallback.gatewayIp

        val dns = lp?.dnsServers
            ?.mapNotNull { it.hostAddress }
            ?.filter { it.isNotBlank() }
            ?.take(2)
            ?.takeIf { it.isNotEmpty() }
            ?: fallback.dnsServers

        return WifiPhyTelemetry(
            frequencyMhz = freq,
            linkSpeedMbps = txLink,
            rxLinkSpeedMbps = rxLink,
            rssiDbm = rssi,
            wifiStandardLabel = stdLabel,
            gatewayIp = gw,
            dnsServers = dns,
        )
    }

    private fun formatWifiStandard(standard: Int): String = when (standard) {
        ScanResult.WIFI_STANDARD_11BE -> "Wi-Fi 7"
        ScanResult.WIFI_STANDARD_11AX -> "Wi-Fi 6"
        ScanResult.WIFI_STANDARD_11AC -> "Wi-Fi 5"
        ScanResult.WIFI_STANDARD_11N -> "Wi-Fi 4"
        ScanResult.WIFI_STANDARD_LEGACY -> "Wi-Fi Legacy"
        else -> ""
    }
}
