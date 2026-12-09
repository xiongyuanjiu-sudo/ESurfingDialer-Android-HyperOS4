package com.esurfing.dialer.core.protocol

object ProtocolConstants {
    const val INITIAL_ALGO_ID = "00000000-0000-0000-0000-000000000000"
    const val DEFAULT_USER_AGENT = "CCTP/android64_vpn/2093"
    const val DEFAULT_LEGACY_USER_AGENT = "CCTP/android64_vpn/2089"
    const val DEFAULT_CAPTIVE_URL = "http://connect.rom.miui.com/generate_204"
    const val REQUEST_ACCEPT = "text/html,text/xml,application/xhtml+xml,application/x-javascript,*/*"

    const val AUTH_KEY = "Eshore!@#"
    const val PORTAL_START = "<!--//config.campus.js.chinatelecom.com"
    const val PORTAL_END = "//config.campus.js.chinatelecom.com-->"

    const val PORTAL_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36"
    const val PORTAL_ACCEPT =
        "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8"

    const val NATIVE_SYSINFO =
        "<sysinfo><sysname>Linux</sysname><machine>armv8l</machine><ifname>wlan0</ifname><gsm.network.type>Unknown</gsm.network.type><ro.build.version.sdk>23</ro.build.version.sdk></sysinfo>"

    const val MAX_REDIRECTS = 5
    const val HTTP_TIMEOUT_SECONDS = 10L
    const val SHUTDOWN_TERM_TIMEOUT_MS = 4_000L
    const val MAX_RESPONSE_BODY_BYTES = 1 shl 20 // 1 MiB
}
