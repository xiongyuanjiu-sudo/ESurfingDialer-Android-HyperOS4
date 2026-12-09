package com.esurfing.dialer.core.network

import com.esurfing.dialer.core.protocol.DialerState
import com.esurfing.dialer.core.protocol.PortalConfigParser
import com.esurfing.dialer.core.protocol.ProtocolConstants
import com.esurfing.dialer.core.protocol.XmlPayloadHelper
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException

enum class ConnectivityStatus {
    SUCCESS,
    REQUIRE_AUTHORIZATION,
    REQUIRE_PORTAL_LOGIN,
    REQUEST_ERROR,
}

class ConnectivityClient(
    private val state: DialerState,
    private val http: DialerHttpClient,
    private val captiveUrl: String = ProtocolConstants.DEFAULT_CAPTIVE_URL,
) {
    fun detectConnectivity(overrideUrl: String? = null): ConnectivityStatus {
        val targetUrl = overrideUrl?.takeIf { it.isNotBlank() } ?: captiveUrl
        val resp = http.getFollowingRedirects(targetUrl, noCache = true, useProbeTimeout = true)
        return classifyResponse(
            resp = resp,
            strict204Required = is204ProbeUrl(targetUrl),
            remainingJsHops = 3,
        )
    }

    /**
     * Probes an arbitrary HTTP URL (such as http://189.cn) strictly to discover a captive
     * CCTP config or standalone H3C Portal. It NEVER returns ConnectivityStatus.SUCCESS.
     */
    fun probePortalDiscovery(url: String): ConnectivityStatus {
        val resp = http.getFollowingRedirects(url, noCache = true, useProbeTimeout = true)
        return classifyResponse(
            resp = resp,
            strict204Required = true,
            remainingJsHops = 3,
        )
    }

    private fun classifyResponse(
        resp: DialerHttpResponse,
        strict204Required: Boolean,
        remainingJsHops: Int,
    ): ConnectivityStatus {
        if (resp.statusCode !in 200..299) {
            throw IOException("unexpected status: ${resp.statusCode}")
        }
        val bodyText = String(resp.body, Charsets.UTF_8)
        val portalConfigRaw = XmlPayloadHelper.extractBetweenTags(
            bodyText,
            ProtocolConstants.PORTAL_START,
            ProtocolConstants.PORTAL_END,
        )
        if (portalConfigRaw.isNotEmpty()) {
            return parseCctpConfig(portalConfigRaw)
        }

        if (isStandalonePortal(resp.finalUrl, bodyText)) {
            state.authUrl = ""
            state.ticketUrl = ""
            return ConnectivityStatus.REQUIRE_PORTAL_LOGIN
        }

        // Follow HTML meta-refresh, JS location/top.self.location, or auto-submitted form redirects.
        if (remainingJsHops > 0 && bodyText.isNotBlank()) {
            val nextUrl = extractHtmlOrJsRedirect(resp.finalUrl, bodyText)
            if (nextUrl != null && nextUrl != resp.finalUrl.toString()) {
                val followed = http.getFollowingRedirects(nextUrl, setReferrer = true, noCache = true, useProbeTimeout = strict204Required)
                return classifyResponse(
                    resp = followed,
                    strict204Required = strict204Required,
                    remainingJsHops = remainingJsHops - 1,
                )
            }
        }

        // H3C BYOD captive redirect (e.g. http://172.17.18.2:30004/byod/index.html?usermac=...&userip=...&ssid=...).
        if (isByodRedirect(resp.finalUrl)) {
            syncParamsFromPortalUrl(resp.finalUrl)
            state.lastCaptiveRedirectUrl = resp.finalUrl.toString()
            state.authUrl = ""
            state.ticketUrl = ""
            return ConnectivityStatus.REQUIRE_PORTAL_LOGIN
        }

        if (resp.statusCode == 204 && resp.body.isEmpty()) {
            return ConnectivityStatus.SUCCESS
        }

        if (strict204Required) {
            val preview = summarizeUnexpectedHtml(bodyText, resp.finalUrl.toString())
            throw IOException("探测返回 HTTP ${resp.statusCode}（${resp.body.size}B）$preview")
        }

        return ConnectivityStatus.SUCCESS
    }

    private fun syncParamsFromPortalUrl(url: HttpUrl) {
        val ip = url.queryParameter("wlanuserip")?.takeIf { it.isNotBlank() }
            ?: url.queryParameter("userip")?.takeIf { it.isNotBlank() }
        if (!ip.isNullOrBlank()) {
            state.userIp = ip
        }
        val mac = DeviceMacResolver.extractMacFromUrl(url)
        if (!mac.isNullOrBlank()) {
            state.mac = mac
        }
    }

    private fun parseCctpConfig(portalConfigRaw: String): ConnectivityStatus {
        val parsed = PortalConfigParser.parsePortalConfig(portalConfigRaw)
        if (parsed.authUrl.isEmpty() || parsed.ticketUrl.isEmpty()) {
            throw IOException("missing auth-url or ticket-url")
        }

        state.authUrl = parsed.authUrl
        state.ticketUrl = parsed.ticketUrl
        for ((k, v) in parsed.funcfg) {
            state.setExtraCfgUrl(k, v)
        }

        val ticketHttpUrl = parsed.ticketUrl.toHttpUrlOrNull()
            ?: throw IOException("invalid ticket-url")
        val userIp = ticketHttpUrl.queryParameter("wlanuserip").orEmpty()
        val acIp = ticketHttpUrl.queryParameter("wlanacip").orEmpty()
        if (userIp.isEmpty() || acIp.isEmpty()) {
            throw IOException("missing wlanuserip or wlanacip")
        }
        state.userIp = userIp
        state.acIp = acIp

        return ConnectivityStatus.REQUIRE_AUTHORIZATION
    }

    fun detectStandalonePortal(portalUrl: String): Boolean {
        if (portalUrl.isBlank()) return false
        var resp = http.getFollowingRedirects(
            rawUrl = portalUrl.trim(),
            setReferrer = true,
            browserHeaders = true,
            noCache = true,
            useProbeTimeout = true,
        )
        for (hop in 0..2) {
            if (resp.statusCode !in 200..299) return false
            val bodyText = String(resp.body, Charsets.UTF_8)
            if (isStandalonePortal(resp.finalUrl, bodyText)) {
                return true
            }
            val nextUrl = extractHtmlOrJsRedirect(resp.finalUrl, bodyText) ?: return false
            if (nextUrl == resp.finalUrl.toString()) return false
            resp = http.getFollowingRedirects(
                rawUrl = nextUrl,
                setReferrer = true,
                browserHeaders = true,
                noCache = true,
            )
        }
        return false
    }

    companion object {
        private val META_REFRESH_FWD = Regex(
            """(?is)<meta[^>]+http-equiv\s*=\s*["']?refresh["']?[^>]+content\s*=\s*["'][^"']*url\s*=\s*([^"'\s>]+)""",
        )
        private val META_REFRESH_REV = Regex(
            """(?is)<meta[^>]+content\s*=\s*["'][^"']*url\s*=\s*([^"'\s>]+)[^>]+http-equiv\s*=\s*["']?refresh["']?""",
        )
        private val JS_LOCATION_REGEX = Regex(
            """(?is)(?:(?:top|window|self|parent|document)\.)*location(?:\.href)?\s*=\s*["']([^"']+)["']""",
        )
        private val JS_CALL_REGEX = Regex(
            """(?is)(?:(?:top|window|self|parent|document)\.)*location\.(?:replace|assign)\(\s*["']([^"']+)["']\s*\)""",
        )
        private val FORM_ACTION_REGEX = Regex(
            """(?is)<form[^>]+action\s*=\s*["']([^"']+)["']""",
        )
        private val INLINE_PORTAL_URL_REGEX = Regex(
            """(?is)https?://[^\s"'<>]+?(?:wlanuserip|wlanacip|/portal|config\.campus|eportal|webauth)[^\s"'<>]*""",
        )
        private val TITLE_REGEX = Regex("""(?is)<title[^>]*>(.*?)</title>""")

        fun is204ProbeUrl(url: String): Boolean =
            url.contains("204", ignoreCase = true) || url.contains("generate_204", ignoreCase = true)

        fun isByodRedirect(url: HttpUrl?): Boolean {
            if (url == null) return false
            val path = url.encodedPath.lowercase()
            return path.contains("/byod/") || path.endsWith("/byod")
        }

        fun extractHtmlOrJsRedirect(baseUrl: HttpUrl, html: String): String? {
            val candidates = listOfNotNull(
                META_REFRESH_FWD.find(html)?.groupValues?.getOrNull(1),
                META_REFRESH_REV.find(html)?.groupValues?.getOrNull(1),
                JS_LOCATION_REGEX.find(html)?.groupValues?.getOrNull(1),
                JS_CALL_REGEX.find(html)?.groupValues?.getOrNull(1),
                if (html.contains(".submit(", ignoreCase = true)) {
                    FORM_ACTION_REGEX.find(html)?.groupValues?.getOrNull(1)
                } else {
                    null
                },
                INLINE_PORTAL_URL_REGEX.find(html)?.value,
            )
            for (raw in candidates) {
                val cleaned = raw.trim().replace("&amp;", "&")
                if (cleaned.isEmpty() || cleaned.startsWith("javascript:", ignoreCase = true)) continue
                val resolved = baseUrl.resolve(cleaned)?.toString()
                if (resolved != null) return resolved
            }
            return null
        }

        private fun summarizeUnexpectedHtml(html: String, finalUrl: String): String {
            val title = TITLE_REGEX.find(html)?.groupValues?.getOrNull(1)
                ?.replace(Regex("\\s+"), " ")
                ?.trim()
                ?.take(40)
                .orEmpty()
            val urlHint = Regex("""https?://[^\s"'<>]+""").find(html)?.value?.take(80).orEmpty()
            return buildString {
                if (finalUrl.isNotEmpty()) append(" [final=$finalUrl]")
                if (title.isNotEmpty()) append(" [title=$title]")
                if (urlHint.isNotEmpty()) append(" [hint=$urlHint]")
            }
        }

        fun isStandalonePortal(url: HttpUrl?, bodyText: String): Boolean {
            val lower = bodyText.lowercase()
            if (isPortalEndpoint(url)) {
                return lower.contains("id_username") || lower.contains("/portal/pws")
            }
            return lower.contains("/portal/pws") &&
                (lower.contains("id_username") || lower.contains("username"))
        }

        fun isPortalEndpoint(url: HttpUrl?): Boolean {
            if (url == null) return false
            val host = url.host.lowercase()
            val path = url.encodedPath.lowercase()
            return host == "172.17.18.2" && path.startsWith("/portal")
        }
    }
}
