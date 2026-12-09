package com.esurfing.dialer.core.network

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import com.esurfing.dialer.core.engine.LogStore
import com.esurfing.dialer.core.protocol.ProtocolConstants
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Crawls all HTML/JS/JSON assets of an H3C BYOD captive portal flow and writes a single
 * self-contained ZIP archive directly into the device's public Download folder via MediaStore
 * (requiring zero storage permissions on Android 10+ / 14+).
 */
object ByodBundleDumper {
    private val SCRIPT_SRC_REGEX = Regex("""(?is)<script[^>]+src\s*=\s*["']([^"']+)["']""")
    private val SKIP_KEYWORDS = listOf(
        "jquery",
        "axios",
        "pui.min",
        "bootstrap",
        "layer",
        "zh_cn.js",
        "en_us.js",
        "i18n.js",
        ".css",
    )

    fun captureAndSaveToDownloads(
        context: Context,
        http: DialerHttpClient,
        logStore: LogStore,
        captiveUrl: String,
        portalUrl: String,
        cachedByodUrl: String? = null,
    ): String {
        val entries = LinkedHashMap<String, ByteArray>()
        val manifest = StringBuilder()
        val visited = HashSet<String>()
        val queue = ArrayDeque<Pair<HttpUrl, String>>()

        // 1. Discover the live BYOD redirect URL if not already cached
        var byodUrl: HttpUrl? = cachedByodUrl?.toHttpUrlOrNull()
            ?.takeIf { ConnectivityClient.isByodRedirect(it) }

        val probeCandidates = listOf(captiveUrl, "http://189.cn", portalUrl)
            .filter { it.isNotBlank() }
            .distinct()

        for (candidate in probeCandidates) {
            if (byodUrl != null) break
            val resp = runCatching {
                http.getFollowingRedirects(
                    rawUrl = candidate,
                    setReferrer = true,
                    browserHeaders = true,
                    noCache = true,
                    useProbeTimeout = true,
                )
            }.getOrNull() ?: continue
            if (ConnectivityClient.isByodRedirect(resp.finalUrl)) {
                byodUrl = resp.finalUrl
                entries["01_byod_index.html"] = resp.body
                manifest.appendLine("byodUrl=${resp.finalUrl}")
                queueScriptsFromText(resp.finalUrl, String(resp.body, Charsets.UTF_8), visited, queue)
            } else {
                val safeName = "probe_${resp.finalUrl.encodedPath.trim('/').replace('/', '_').ifEmpty { "root" }}.html"
                entries[safeName] = resp.body
                manifest.appendLine("probe(${candidate}) -> ${resp.finalUrl} (${resp.statusCode})")
            }
        }

        if (byodUrl != null) {
            manifest.appendLine("byodUrl=$byodUrl")
            if (!entries.containsKey("01_byod_index.html")) {
                val idxResp = runCatching {
                    http.getFollowingRedirects(
                        rawUrl = byodUrl.toString(),
                        setReferrer = true,
                        browserHeaders = true,
                        noCache = true,
                        useProbeTimeout = true,
                    )
                }.getOrNull()
                if (idxResp != null) {
                    entries["01_byod_index.html"] = idxResp.body
                    queueScriptsFromText(idxResp.finalUrl, String(idxResp.body, Charsets.UTF_8), visited, queue)
                }
            }

            // 2. Call /byod/byodrs/init
            val initUrl = byodUrl.newBuilder()
                .encodedPath("/byod/byodrs/init")
                .query(null)
                .addQueryParameter("wlannasid", byodUrl.queryParameter("wlannasid").orEmpty())
                .addQueryParameter("usermac", byodUrl.queryParameter("usermac").orEmpty())
                .addQueryParameter("userurl", byodUrl.queryParameter("userurl").orEmpty())
                .addQueryParameter("userip", byodUrl.queryParameter("userip").orEmpty())
                .addQueryParameter("ssid", byodUrl.queryParameter("ssid").orEmpty())
                .addQueryParameter("_", System.currentTimeMillis().toString())
                .build()

            val initReq = Request.Builder()
                .url(initUrl)
                .get()
                .header("User-Agent", ProtocolConstants.PORTAL_USER_AGENT)
                .header("Accept", "application/json, text/javascript, */*; q=0.01")
                .header("X-Requested-With", "XMLHttpRequest")
                .header("Referer", byodUrl.toString())
                .build()

            val initResp = runCatching { http.executeRaw(initReq) }.getOrNull()
            if (initResp != null) {
                entries["02_byodrs_init.json"] = initResp.body
                val initBody = String(initResp.body, Charsets.UTF_8)
                manifest.appendLine("initUrl=$initUrl")
                manifest.appendLine("initStatus=${initResp.statusCode}")

                val targetRaw = Regex(""""url"\s*:\s*"([^"]+)"""").find(initBody)?.groupValues?.getOrNull(1)
                if (!targetRaw.isNullOrBlank()) {
                    val targetBase = byodUrl.resolve(targetRaw)
                    if (targetBase != null) {
                        val tb = targetBase.newBuilder()
                        for (name in byodUrl.queryParameterNames) {
                            if (targetBase.queryParameter(name) == null) {
                                for (v in byodUrl.queryParameterValues(name)) {
                                    tb.addQueryParameter(name, v)
                                }
                            }
                        }
                        tb.addQueryParameter("nasRedirectUrl", byodUrl.toString())
                        val targetUrl = tb.build()
                        manifest.appendLine("targetUrl=$targetUrl")

                        val targetResp = runCatching {
                            http.getFollowingRedirects(
                                rawUrl = targetUrl.toString(),
                                setReferrer = true,
                                browserHeaders = true,
                                noCache = true,
                                useProbeTimeout = true,
                            )
                        }.getOrNull()
                        if (targetResp != null) {
                            entries["03_target_page.html"] = targetResp.body
                            queueScriptsFromText(targetResp.finalUrl, String(targetResp.body, Charsets.UTF_8), visited, queue)
                        }
                    }
                }
            }
        }

        // 3. Recursively fetch all referenced JS files (up to 40 files)
        var fetchedScripts = 0
        while (queue.isNotEmpty() && fetchedScripts < 40) {
            val (scriptUrl, relPath) = queue.removeFirst()
            val resp = runCatching {
                http.getFollowingRedirects(
                    rawUrl = scriptUrl.toString(),
                    setReferrer = true,
                    browserHeaders = true,
                    noCache = true,
                    useProbeTimeout = true,
                )
            }.getOrNull() ?: continue
            if (resp.statusCode in 200..299 && resp.body.isNotEmpty()) {
                fetchedScripts++
                val cleanZipPath = "scripts/" + relPath.trimStart('/')
                entries[cleanZipPath] = resp.body
                manifest.appendLine("script=${scriptUrl.encodedPath} (${resp.body.size}B)")
                queueScriptsFromText(resp.finalUrl, String(resp.body, Charsets.UTF_8), visited, queue)
            }
        }

        entries["00_manifest.txt"] = manifest.toString().toByteArray(Charsets.UTF_8)
        entries["99_diag_logs.txt"] = logStore.exportText().toByteArray(Charsets.UTF_8)

        val zipBytes = ByteArrayOutputStream().use { baos ->
            ZipOutputStream(baos).use { zos ->
                for ((name, bytes) in entries) {
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(bytes)
                    zos.closeEntry()
                }
            }
            baos.toByteArray()
        }

        val ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
        val fileName = "ESurfingDialer-BYOD-Capture-$ts.zip"

        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, "application/zip")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("无法在 Download 目录创建文件")

        resolver.openOutputStream(uri)?.use { out ->
            out.write(zipBytes)
        } ?: throw IOException("无法写入 Download 文件流")

        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(uri, values, null, null)

        return "Download/$fileName (${entries.size} 个文件, ${zipBytes.size / 1024} KB)"
    }

    private fun queueScriptsFromText(
        baseUrl: HttpUrl,
        text: String,
        visited: MutableSet<String>,
        queue: ArrayDeque<Pair<HttpUrl, String>>,
    ) {
        for (match in SCRIPT_SRC_REGEX.findAll(text)) {
            val rawSrc = match.groupValues.getOrNull(1)?.trim().orEmpty()
            if (rawSrc.isEmpty() || rawSrc.startsWith("javascript:", ignoreCase = true)) continue
            val lower = rawSrc.lowercase()
            if (SKIP_KEYWORDS.any { lower.contains(it) }) continue
            val resolved = baseUrl.resolve(rawSrc) ?: continue
            val key = resolved.encodedPath
            if (visited.add(key)) {
                queue.addLast(resolved to resolved.encodedPath)
            }
        }
    }
}
