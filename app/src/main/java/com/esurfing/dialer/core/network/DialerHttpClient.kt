package com.esurfing.dialer.core.network

import android.net.Network
import com.esurfing.dialer.core.crypto.CipherUtils
import com.esurfing.dialer.core.engine.LogStore
import com.esurfing.dialer.core.protocol.DialerState
import com.esurfing.dialer.core.protocol.ProtocolConstants
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory

data class DialerHttpResponse(
    val body: ByteArray,
    val finalUrl: HttpUrl,
    val statusCode: Int,
    val contentType: String,
    val errorCode: String,
    val subError: String,
)

class DynamicZsmModuleException(val response: DialerHttpResponse) :
    IOException("server supplied a dynamic ZSM module (Error-Code=${response.errorCode})")

class DialerHttpClient(
    private val state: DialerState,
    private val wifiNetwork: Network,
    private val logStore: LogStore,
    private val wifiIpv4: String? = null,
) {
    private val cookieJar = InMemoryCookieJar()

    private val localIpv4Address: Inet4Address? = wifiIpv4
        ?.takeIf { it.isNotBlank() }
        ?.let { runCatching { InetAddress.getByName(it) as? Inet4Address }.getOrNull() }
        ?.takeIf { !it.isLoopbackAddress }

    val okHttp: OkHttpClient = OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .socketFactory(WifiPinnedSocketFactory(wifiNetwork, localIpv4Address))
        .dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                val resolved = wifiNetwork.getAllByName(hostname).toList()
                val ipv4 = resolved.filterIsInstance<Inet4Address>()
                return if (ipv4.isNotEmpty()) ipv4 else resolved
            }
        })
        .cookieJar(cookieJar)
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(ProtocolConstants.HTTP_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(ProtocolConstants.HTTP_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(ProtocolConstants.HTTP_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .callTimeout(ProtocolConstants.HTTP_TIMEOUT_SECONDS + 2, TimeUnit.SECONDS)
        .build()

    private val probeOkHttp: OkHttpClient = okHttp.newBuilder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(3, TimeUnit.SECONDS)
        .writeTimeout(3, TimeUnit.SECONDS)
        .callTimeout(4, TimeUnit.SECONDS)
        .build()

    fun getFollowingRedirects(
        rawUrl: String,
        maxRedirects: Int = ProtocolConstants.MAX_REDIRECTS,
        setReferrer: Boolean = false,
        browserHeaders: Boolean = false,
        noCache: Boolean = false,
        useProbeTimeout: Boolean = false,
    ): DialerHttpResponse {
        val client = if (useProbeTimeout) probeOkHttp else okHttp
        var currentUrl = rawUrl.toHttpUrl()
        var previousUrl: String? = null

        for (hop in 0..maxRedirects) {
            val builder = Request.Builder().url(currentUrl).get()
            if (browserHeaders) {
                builder.header("User-Agent", ProtocolConstants.PORTAL_USER_AGENT)
                builder.header("Accept", ProtocolConstants.PORTAL_ACCEPT)
                builder.header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
            } else {
                builder.header("User-Agent", effectiveUserAgent())
                builder.header("Accept", ProtocolConstants.REQUEST_ACCEPT)
                builder.header("Client-ID", sanitizeHeaderValue(state.clientId))
            }
            if (noCache) {
                builder.header("Cache-Control", "no-cache, no-store")
                builder.header("Pragma", "no-cache")
                builder.header("Connection", "close")
            }
            if (setReferrer && previousUrl != null) {
                builder.header("Referer", previousUrl)
            }
            if (hop > 0) {
                applyCdcHeaders(builder)
            }

            client.newCall(builder.build()).execute().use { resp ->
                updateRedirectHeaders(resp)
                val code = resp.code
                val location = resp.header("Location")
                if (code in 300..399 && !location.isNullOrBlank() && hop < maxRedirects) {
                    previousUrl = currentUrl.toString()
                    currentUrl = currentUrl.resolve(location)
                        ?: throw IOException("invalid redirect location: $location")
                    return@use
                }
                val body = readLimitedBody(resp)
                logResponseMetadata(resp, body)
                return DialerHttpResponse(
                    body = body,
                    finalUrl = resp.request.url,
                    statusCode = code,
                    contentType = resp.header("Content-Type").orEmpty(),
                    errorCode = resp.header("Error-Code")?.trim().orEmpty(),
                    subError = resp.header("Sub-Error")?.trim().orEmpty(),
                )
            }
        }
        throw IOException("redirect loop exceeded")
    }

    fun postCctp(
        rawUrl: String,
        payload: String,
        extraHeaders: Map<String, String> = emptyMap(),
    ): DialerHttpResponse {
        val resp = postFollowingRedirects(
            rawUrl = rawUrl,
            payload = payload,
            contentType = "application/x-www-form-urlencoded",
            includeCommonCctpHeaders = true,
            extraHeaders = extraHeaders,
        )
        if (resp.statusCode !in 200..299) {
            throw IOException("unexpected status: ${resp.statusCode}")
        }
        if (resp.errorCode == "200") {
            throw DynamicZsmModuleException(resp)
        }
        return resp
    }

    fun postFollowingRedirects(
        rawUrl: String,
        payload: String,
        contentType: String,
        includeCommonCctpHeaders: Boolean,
        extraHeaders: Map<String, String> = emptyMap(),
        maxRedirects: Int = ProtocolConstants.MAX_REDIRECTS,
    ): DialerHttpResponse {
        var currentUrl = rawUrl.toHttpUrl()
        val mediaType = contentType.toMediaType()

        for (hop in 0..maxRedirects) {
            val builder = Request.Builder()
                .url(currentUrl)
                .post(payload.toRequestBody(mediaType))

            if (includeCommonCctpHeaders) {
                addCommonCctpHeaders(builder, payload)
            }
            for ((k, v) in extraHeaders) {
                builder.header(k, v)
            }
            if (hop > 0) {
                applyCdcHeaders(builder)
            }

            val req = builder.build()
            logRequestMetadata(req, payload)

            okHttp.newCall(req).execute().use { resp ->
                val code = resp.code
                if (code in 300..399) {
                    updateRedirectHeaders(resp)
                    val location = resp.header("Location")
                    if (!location.isNullOrBlank() && hop < maxRedirects) {
                        currentUrl = currentUrl.resolve(location)
                            ?: throw IOException("invalid redirect location: $location")
                        return@use
                    }
                }
                val body = readLimitedBody(resp)
                logResponseMetadata(resp, body)
                return DialerHttpResponse(
                    body = body,
                    finalUrl = resp.request.url,
                    statusCode = code,
                    contentType = resp.header("Content-Type").orEmpty(),
                    errorCode = resp.header("Error-Code")?.trim().orEmpty(),
                    subError = resp.header("Sub-Error")?.trim().orEmpty(),
                )
            }
        }
        throw IOException("redirect loop exceeded")
    }

    fun executeRaw(request: Request): DialerHttpResponse {
        okHttp.newCall(request).execute().use { resp ->
            val body = readLimitedBody(resp)
            logResponseMetadata(resp, body)
            return DialerHttpResponse(
                body = body,
                finalUrl = resp.request.url,
                statusCode = resp.code,
                contentType = resp.header("Content-Type").orEmpty(),
                errorCode = resp.header("Error-Code")?.trim().orEmpty(),
                subError = resp.header("Sub-Error")?.trim().orEmpty(),
            )
        }
    }

    fun close() {
        runCatching { okHttp.dispatcher.cancelAll() }
        runCatching { okHttp.connectionPool.evictAll() }
        runCatching { okHttp.dispatcher.executorService.shutdown() }
    }

    private fun addCommonCctpHeaders(builder: Request.Builder, payload: String) {
        builder.header("User-Agent", effectiveUserAgent())
        builder.header("Accept", ProtocolConstants.REQUEST_ACCEPT)
        builder.header("CDC-Checksum", CipherUtils.md5HexLower(payload))
        builder.header("Client-ID", sanitizeHeaderValue(state.clientId))
        builder.header("Algo-ID", sanitizeHeaderValue(state.algoId))
    }

    private fun updateRedirectHeaders(resp: Response) {
        resp.header("area")?.trim()?.takeIf { it.isNotEmpty() }?.let { state.area = it }
        resp.header("schoolid")?.trim()?.takeIf { it.isNotEmpty() }?.let { state.schoolId = it }
        resp.header("domain")?.trim()?.takeIf { it.isNotEmpty() }?.let { state.domain = it }
    }

    private fun applyCdcHeaders(builder: Request.Builder) {
        state.schoolId.takeIf { it.isNotEmpty() }?.let { builder.header("CDC-SchoolId", it) }
        state.domain.takeIf { it.isNotEmpty() }?.let { builder.header("CDC-Domain", it) }
        state.area.takeIf { it.isNotEmpty() }?.let { builder.header("CDC-Area", it) }
    }

    private fun effectiveUserAgent(): String =
        state.userAgent.ifBlank { ProtocolConstants.DEFAULT_USER_AGENT }

    private fun readLimitedBody(resp: Response): ByteArray {
        val body = resp.body ?: return ByteArray(0)
        val input = body.byteStream()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read == -1) break
            total += read
            if (total > ProtocolConstants.MAX_RESPONSE_BODY_BYTES) {
                throw IOException("response body exceeds 1 MiB limit")
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun logRequestMetadata(req: Request, payload: String) {
        val bytes = payload.toByteArray(Charsets.UTF_8)
        val bodySha = CipherUtils.sha256HexLower(bytes).take(12)
        val safeUrl = "${req.url.scheme}://${req.url.host}${req.url.encodedPath}"
        logStore.debug(
            "HTTP ${req.method} $safeUrl via=${wifiIpv4 ?: "wifi"} bytes=${bytes.size} sha=$bodySha algo=${req.header("Algo-ID").orEmpty()}",
        )
    }

    private fun logResponseMetadata(resp: Response, data: ByteArray) {
        val sha = CipherUtils.sha256HexLower(data).take(12)
        val safeUrl = "${resp.request.url.scheme}://${resp.request.url.host}${resp.request.url.encodedPath}"
        val errCode = resp.header("Error-Code").orEmpty()
        logStore.debug("HTTP RESP $safeUrl status=${resp.code} errCode=$errCode bytes=${data.size} sha=$sha")
    }

    private fun sanitizeHeaderValue(value: String): String = buildString {
        for (ch in value.trim()) {
            if (ch != '\r' && ch != '\n' && ch.code >= 0x20 && ch.code != 0x7F) {
                append(ch)
            }
        }
    }

    /**
     * Strictly pins every TCP socket to the target Wi-Fi Network AND local Wi-Fi IPv4 source address.
     * Binding both netd SO_MARK (bindSocket) and local source IP makes kernel fallback to cellular impossible.
     */
    private class WifiPinnedSocketFactory(
        private val network: Network,
        private val localIpv4: Inet4Address?,
    ) : SocketFactory() {

        private fun prepareBoundSocket(): Socket {
            val socket = Socket()
            network.bindSocket(socket)
            if (localIpv4 != null) {
                runCatching { socket.bind(InetSocketAddress(localIpv4, 0)) }
            }
            return socket
        }

        override fun createSocket(): Socket = prepareBoundSocket()

        override fun createSocket(host: String, port: Int): Socket {
            val addrs = network.getAllByName(host)
            val target = addrs.firstOrNull { it is Inet4Address } ?: addrs.first()
            return createSocket(target, port)
        }

        override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket {
            val addrs = network.getAllByName(host)
            val target = addrs.firstOrNull { it is Inet4Address } ?: addrs.first()
            return createSocket(target, port, localHost, localPort)
        }

        override fun createSocket(host: InetAddress, port: Int): Socket {
            val socket = prepareBoundSocket()
            socket.connect(InetSocketAddress(host, port))
            return socket
        }

        override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket {
            val socket = Socket()
            network.bindSocket(socket)
            socket.bind(InetSocketAddress(localIpv4 ?: localAddress, localPort))
            socket.connect(InetSocketAddress(address, port))
            return socket
        }
    }

    private class InMemoryCookieJar : CookieJar {
        private val store = ConcurrentHashMap<String, MutableList<Cookie>>()

        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val list = store.getOrPut(url.host) { mutableListOf() }
            synchronized(list) {
                for (cookie in cookies) {
                    list.removeAll { it.name == cookie.name && it.path == cookie.path }
                    list.add(cookie)
                }
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val list = store[url.host] ?: return emptyList()
            val now = System.currentTimeMillis()
            return synchronized(list) {
                list.removeAll { it.expiresAt < now }
                list.filter { it.matches(url) }
            }
        }
    }
}
