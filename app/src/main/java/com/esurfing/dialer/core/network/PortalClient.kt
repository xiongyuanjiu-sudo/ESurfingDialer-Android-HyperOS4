package com.esurfing.dialer.core.network

import com.esurfing.dialer.core.protocol.PortalConfigParser
import com.esurfing.dialer.core.protocol.ProtocolConstants
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Request
import java.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.net.URLDecoder
import java.util.Base64

class PortalClient(
    private val http: DialerHttpClient,
    private val captiveUrl: String = ProtocolConstants.DEFAULT_CAPTIVE_URL,
    private val onDiagnostic: (String) -> Unit = {},
) {
    /**
     * Performs H3C Portal login and returns the effective normalized MAC address used (if resolved
     * from user config, hidden form, AC redirect query parameters, or local device Wi-Fi interface).
     */
    private val json = Json { ignoreUnknownKeys = true }

    private sealed class PortalEntry {
        data class ClassicForm(val entryUrl: HttpUrl, val pageHtml: String) : PortalEntry()
        data class ByodTemplate(
            val targetUrl: HttpUrl,
            val byodUrl: HttpUrl,
            val shopIdE: String,
            val wlannasid: String,
            val resolvedMac: String,
        ) : PortalEntry()
    }

    fun portalLogin(
        rawPortalUrl: String,
        user: String,
        password: String,
        userIp: String,
        mac: String,
        detectedDeviceMac: String = "",
        cachedByodUrl: String = "",
    ): String {
        val trimmed = rawPortalUrl.trim()
        if (trimmed.isEmpty()) throw IOException("portal URL is empty")
        val configuredUrl = trimmed.toHttpUrlOrNull() ?: throw IOException("invalid portal URL")

        return when (val entry = resolvePortalEntry(configuredUrl, cachedByodUrl.toHttpUrlOrNull())) {
            is PortalEntry.ByodTemplate -> performByodTemplateLogin(
                entry = entry,
                user = user,
                password = password,
                mac = mac,
                detectedDeviceMac = detectedDeviceMac,
            )

            is PortalEntry.ClassicForm -> performClassicPortalLogin(
                entryUrl = entry.entryUrl,
                pageHtml = entry.pageHtml,
                user = user,
                password = password,
                userIp = userIp,
                mac = mac,
                detectedDeviceMac = detectedDeviceMac,
            )
        }
    }

    private fun performByodTemplateLogin(
        entry: PortalEntry.ByodTemplate,
        user: String,
        password: String,
        mac: String,
        detectedDeviceMac: String,
    ): String {
        val trimmedUser = user.trim()
        if (trimmedUser.isEmpty() || password.isEmpty()) {
            throw IOException("网页 Portal 账号或密码为空，请先在账号页填写")
        }

        val hp = if (entry.targetUrl.isHttps) "0" else "1"
        val loginInitUrl = entry.targetUrl.newBuilder()
            .encodedPath("/byod/byodrs/login/init")
            .query(null)
            .addQueryParameter("hp", hp)
            .addQueryParameter("_", System.currentTimeMillis().toString())
            .build()

        val initReq = Request.Builder()
            .url(loginInitUrl)
            .get()
            .header("User-Agent", ProtocolConstants.PORTAL_USER_AGENT)
            .header("Accept", "application/json, text/javascript, */*; q=0.01")
            .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Referer", entry.targetUrl.toString())
            .header("Cache-Control", "no-cache, no-store")
            .build()

        val initResp = http.executeRaw(initReq)
        if (initResp.statusCode !in 200..299) {
            throw IOException("BYOD login/init 状态异常: ${initResp.statusCode}")
        }
        val initJson = runCatching {
            json.parseToJsonElement(String(initResp.body, Charsets.UTF_8)) as? JsonObject
        }.getOrNull() ?: throw IOException("BYOD login/init 返回非 JSON")

        val initCode = initJson.str("code")
        val initErrMsg = initJson.str("errormsg")
        if (initCode == "-1" || (initErrMsg.isNotEmpty() && initErrMsg != "success")) {
            val msg = initJson.str("msg").ifEmpty { initErrMsg }
            throw IOException("BYOD login/init 拒绝: $msg")
        }

        val defaultServiceId = resolveDefaultServiceId(initJson)
        val encodedPwd = imcByodBase64WithChinese(password)

        val payloadObj = buildJsonObject {
            put("userName", trimmedUser)
            put("userPassword", encodedPwd)
            put("serviceSuffixId", defaultServiceId)
            put("dynamicPwdAuth", false)
            put("code", "")
            put("codeTime", "")
            put("validateCode", "")
            put("licenseCode", initJson.str("licenseCode"))
            put("userGroupId", initJson.str("userGroupId"))
            put("validationType", initJson.str("validationType"))
            put("guestManagerId", initJson.str("guestManagerId"))
            put("shopIdE", entry.shopIdE)
            put("wlannasid", entry.wlannasid)
        }

        val loginUrl = entry.targetUrl.newBuilder()
            .encodedPath("/byod/byodrs/login/defaultLogin")
            .query(null)
            .build()

        val loginReq = Request.Builder()
            .url(loginUrl)
            .post(payloadObj.toString().toRequestBody("application/json; charset=UTF-8".toMediaType()))
            .header("User-Agent", ProtocolConstants.PORTAL_USER_AGENT)
            .header("Accept", "application/json, text/javascript, */*; q=0.01")
            .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Referer", entry.targetUrl.toString())
            .header("Cache-Control", "no-cache, no-store")
            .build()

        val loginResp = http.executeRaw(loginReq)
        if (loginResp.statusCode !in 200..299) {
            throw IOException("BYOD defaultLogin 状态异常: ${loginResp.statusCode}")
        }
        val loginJson = runCatching {
            json.parseToJsonElement(String(loginResp.body, Charsets.UTF_8)) as? JsonObject
        }.getOrNull() ?: throw IOException("BYOD defaultLogin 返回非 JSON")

        val code = loginJson.str("code")
        val msg = loginJson.str("msg")
        if (code != "0") {
            throw IOException("BYOD 登录被拒绝 (code=$code): ${msg.ifEmpty { "认证失败" }}")
        }

        val dataObj = loginJson["data"] as? JsonObject
        val resultUrl = dataObj?.str("url").orEmpty()
        val isThirdParty = (dataObj?.get("isThirdpartUrl") as? JsonPrimitive)?.contentOrNull == "true"
        if (isThirdParty && resultUrl.isNotBlank()) {
            runCatching {
                http.getFollowingRedirects(
                    rawUrl = entry.targetUrl.resolve(resultUrl)?.toString() ?: resultUrl,
                    setReferrer = true,
                    browserHeaders = true,
                    noCache = true,
                    useProbeTimeout = true,
                )
            }
        }

        return DeviceMacResolver.normalizeMac(mac)
            ?: DeviceMacResolver.normalizeMac(entry.resolvedMac)
            ?: DeviceMacResolver.extractMacFromUrl(entry.byodUrl)
            ?: DeviceMacResolver.normalizeMac(detectedDeviceMac)
            ?: ""
    }

    private fun resolveDefaultServiceId(initJson: JsonObject): String {
        val defaultId = initJson.str("defaultServiceTypeId")
        val list = initJson["serviceList"] as? JsonArray
        if (list == null || list.isEmpty()) return "-1"
        if (list.size == 1) {
            val firstVal = (list[0] as? JsonObject)?.str("value")
            if (firstVal == "-1") return "-1"
        }
        return defaultId.ifEmpty { "-1" }
    }

    private fun performClassicPortalLogin(
        entryUrl: HttpUrl,
        pageHtml: String,
        user: String,
        password: String,
        userIp: String,
        mac: String,
        detectedDeviceMac: String,
    ): String {
        val basePath = entryUrl.encodedPath.trimEnd('/') + "/"
        val entryReferrer = entryUrl.toString()

        val form = PortalConfigParser.parsePortalHiddenFields(pageHtml)
        form["userName"] = user.trim()
        form["userPwd"] = Base64.getEncoder().encodeToString(password.toByteArray(Charsets.UTF_8))
        if (userIp.isNotEmpty()) form["userip"] = userIp

        val explicitMac = DeviceMacResolver.normalizeMac(mac)
        val formMac = DeviceMacResolver.normalizeMac(form["usermac"])
        val urlMac = DeviceMacResolver.extractMacFromUrl(entryUrl)
        val localMac = DeviceMacResolver.normalizeMac(detectedDeviceMac)

        val resolvedMac = explicitMac ?: formMac ?: urlMac ?: localMac.orEmpty()
        if (explicitMac != null) {
            form["usermac"] = explicitMac
        } else if (form["usermac"].isNullOrBlank() && resolvedMac.isNotEmpty()) {
            form["usermac"] = resolvedMac
        }

        if (form["language"].isNullOrEmpty()) form["language"] = "Chinese"
        if (form["pwdMode"].isNullOrEmpty()) form["pwdMode"] = "0"
        if (form["dcPwdNeedEncrypt"].isNullOrEmpty()) form["dcPwdNeedEncrypt"] = "1"

        val pwsUrl = entryUrl.newBuilder()
            .encodedPath(basePath.trimEnd('/') + "/pws")
            .query(null)
            .addQueryParameter("t", "li")
            .addQueryParameter("ifEmailAuth", "false")
            .build()

        val formBodyBuilder = FormBody.Builder(Charsets.UTF_8)
        for ((k, v) in form) {
            formBodyBuilder.add(k, v)
        }

        val postReq = Request.Builder()
            .url(pwsUrl)
            .post(formBodyBuilder.build())
            .header("User-Agent", ProtocolConstants.PORTAL_USER_AGENT)
            .header("Accept", ProtocolConstants.PORTAL_ACCEPT)
            .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
            .header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Referer", entryReferrer)
            .build()

        val resp = http.executeRaw(postReq)
        if (resp.statusCode !in 200..299) {
            throw IOException("portal login status: ${resp.statusCode}")
        }
        val result = PortalConfigParser.decodePortalResponse(resp.body)
        if (result.errorNumber != "1") {
            if (result.errorNumber.isEmpty()) {
                throw IOException("portal login returned no result")
            }
            val details = buildList {
                if (result.errorCode.isNotEmpty()) add("code ${result.errorCode}")
                if (result.errorDescription.isNotEmpty()) add(result.errorDescription)
            }
            val msg = if (details.isEmpty()) {
                "portal login rejected (error number ${result.errorNumber})"
            } else {
                "portal login rejected (error number ${result.errorNumber}: ${details.joinToString("; ")})"
            }
            throw IOException(msg)
        }

        if (result.portalLink.isNotEmpty()) {
            val continuationUrl = entryUrl.newBuilder()
                .encodedPath(basePath.trimEnd('/') + "/page/afterLogin.jsp")
                .query(null)
                .addQueryParameter("pl", result.portalLink)
                .addQueryParameter("custompath", "")
                .addQueryParameter("uamInitCustom", "0")
                .addQueryParameter("uamInitLogo", "H3C")
                .addQueryParameter("loginType", "3")
                .addQueryParameter("v_is_selfLogin", "0")
                .addQueryParameter("byodserverip", "")
                .addQueryParameter("byodserverhttpport", "8080")
                .build()

            val followReq = Request.Builder()
                .url(continuationUrl)
                .get()
                .header("User-Agent", ProtocolConstants.PORTAL_USER_AGENT)
                .header("Accept", ProtocolConstants.PORTAL_ACCEPT)
                .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                .header("Referer", entryReferrer)
                .build()

            val followResp = http.executeRaw(followReq)
            if (followResp.statusCode !in 200..299) {
                throw IOException("portal continuation status: ${followResp.statusCode}")
            }
        }

        return resolvedMac
    }

    private fun resolvePortalEntry(
        configuredUrl: HttpUrl,
        cachedByodUrl: HttpUrl? = null,
    ): PortalEntry {
        val diagNotes = mutableListOf<String>()
        val triedByodKeys = HashSet<String>()
        if (cachedByodUrl != null && ConnectivityClient.isByodRedirect(cachedByodUrl)) {
            triedByodKeys.add(cachedByodUrl.encodedPath)
            resolveByodInitFlow(configuredUrl, cachedByodUrl, diagNotes)?.let { return it }
            tryForwardedPortalUrls(configuredUrl, cachedByodUrl, diagNotes)?.let { return it }
        }

        val candidates = listOf(
            captiveUrl,
            "http://189.cn",
            configuredUrl.toString(),
        ).distinct().filter { it.isNotBlank() }

        var lastError: Exception? = null
        var byodUrlCaptured: HttpUrl? = cachedByodUrl

        for (candidate in candidates) {
            try {
                var resp = http.getFollowingRedirects(
                    rawUrl = candidate,
                    setReferrer = true,
                    browserHeaders = true,
                    noCache = true,
                    useProbeTimeout = true,
                )
                for (hop in 0..2) {
                    if (resp.statusCode !in 200..299) {
                        lastError = IOException("portal page status: ${resp.statusCode}")
                        break
                    }
                    val html = String(resp.body, Charsets.UTF_8)
                    if (ConnectivityClient.isStandalonePortal(resp.finalUrl, html)) {
                        return PortalEntry.ClassicForm(resp.finalUrl, html)
                    }
                    if (ConnectivityClient.isByodRedirect(resp.finalUrl)) {
                        byodUrlCaptured = resp.finalUrl
                        if (triedByodKeys.add(resp.finalUrl.encodedPath)) {
                            resolveByodInitFlow(configuredUrl, resp.finalUrl, diagNotes)?.let { return it }
                            tryForwardedPortalUrls(configuredUrl, resp.finalUrl, diagNotes)?.let { return it }
                        }
                    }
                    val nextUrl = ConnectivityClient.extractHtmlOrJsRedirect(resp.finalUrl, html)
                    if (nextUrl == null || nextUrl == resp.finalUrl.toString()) {
                        lastError = IOException("portal page does not contain a login form (${resp.finalUrl})")
                        break
                    }
                    resp = http.getFollowingRedirects(
                        rawUrl = nextUrl,
                        setReferrer = true,
                        browserHeaders = true,
                        noCache = true,
                        useProbeTimeout = true,
                    )
                }
            } catch (e: Exception) {
                lastError = e
            }
        }

        if (byodUrlCaptured != null) {
            val summary = diagNotes.distinct().joinToString(" | ").ifBlank { "无响应" }
            throw IOException("BYOD (${byodUrlCaptured.encodedPath}) 未能获取登录表单; $summary")
        }
        throw lastError ?: IOException("portal page is unavailable")
    }

    /**
     * Mirrors /byod/resources/byod/index.js:
     * Calls GET /byod/byodrs/init with query parameters from the BYOD redirect URL,
     * parses data.url, appends the BYOD query parameters + nasRedirectUrl, and loads the target page.
     */
    private fun resolveByodInitFlow(
        configuredUrl: HttpUrl,
        byodUrl: HttpUrl,
        diagNotes: MutableList<String>,
    ): PortalEntry? {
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
            .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Referer", byodUrl.toString())
            .header("Cache-Control", "no-cache, no-store")
            .build()

        val initResp = runCatching { http.executeRaw(initReq) }
            .onFailure { err ->
                val note = "byodrs/init->ERR(${err.message})"
                diagNotes.add(note)
                onDiagnostic("BYOD 初始化请求失败: ${err.message}")
            }
            .getOrNull() ?: return null

        if (initResp.statusCode !in 200..299) {
            val note = "byodrs/init->HTTP ${initResp.statusCode}"
            diagNotes.add(note)
            onDiagnostic("BYOD 初始化返回异常状态: HTTP ${initResp.statusCode}")
            return null
        }

        val bodyStr = String(initResp.body, Charsets.UTF_8).trim()
        val root = runCatching { json.parseToJsonElement(bodyStr) as? JsonObject }.getOrNull()
        if (root == null) {
            diagNotes.add("byodrs/init->非JSON(${bodyStr.take(120)})")
            onDiagnostic("BYOD 初始化返回非 JSON: ${bodyStr.take(200)}")
            return null
        }

        val code = (root["code"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val msg = (root["msg"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val dataObj = root["data"] as? JsonObject
        val rawTargetUrl = (dataObj?.get("url") as? JsonPrimitive)?.contentOrNull.orEmpty()
        val macInfo = dataObj?.get("byodMacRegistInfo") as? JsonObject
        val wlannasid = (macInfo?.get("wlannasid") as? JsonPrimitive)?.contentOrNull.orEmpty()
        val shopIdE = (macInfo?.get("shopIdE") as? JsonPrimitive)?.contentOrNull.orEmpty()
        val resolvedMac = (macInfo?.get("mac") as? JsonPrimitive)?.contentOrNull.orEmpty()

        onDiagnostic("BYOD init 结果: code=$code, wlannasid=${wlannasid.ifEmpty { "-" }}, url=${rawTargetUrl.ifEmpty { "-" }}")

        if (rawTargetUrl.isBlank()) {
            diagNotes.add("byodrs/init(code=$code,msg=$msg,no-url)")
            return null
        }

        val targetBase = byodUrl.resolve(rawTargetUrl) ?: configuredUrl.resolve(rawTargetUrl)
        if (targetBase == null) {
            diagNotes.add("byodrs/init(invalid-url=$rawTargetUrl)")
            return null
        }

        val finalTargetBuilder = targetBase.newBuilder()
        for (name in byodUrl.queryParameterNames) {
            if (targetBase.queryParameter(name) == null) {
                for (value in byodUrl.queryParameterValues(name)) {
                    finalTargetBuilder.addQueryParameter(name, value)
                }
            }
        }
        if (wlannasid.isNotEmpty() && targetBase.queryParameter("wlannasid").isNullOrEmpty() && byodUrl.queryParameter("wlannasid").isNullOrEmpty()) {
            finalTargetBuilder.addQueryParameter("wlannasid", wlannasid)
        }
        if (targetBase.queryParameter("nasRedirectUrl") == null) {
            finalTargetBuilder.addQueryParameter("nasRedirectUrl", byodUrl.toString())
        }
        val targetUrl = finalTargetBuilder.build()

        var pageResp = runCatching {
            http.getFollowingRedirects(
                rawUrl = targetUrl.toString(),
                setReferrer = true,
                browserHeaders = true,
                noCache = true,
                useProbeTimeout = true,
            )
        }.onFailure { err ->
            diagNotes.add("byodTarget->ERR(${err.message})")
        }.getOrNull() ?: return null

        for (hop in 0..2) {
            if (pageResp.statusCode !in 200..299) {
                diagNotes.add("byodTarget->HTTP ${pageResp.statusCode}")
                break
            }
            val pageHtml = String(pageResp.body, Charsets.UTF_8)
            if (ConnectivityClient.isStandalonePortal(pageResp.finalUrl, pageHtml)) {
                return PortalEntry.ClassicForm(pageResp.finalUrl, pageHtml)
            }
            if (isByodTemplatePage(pageResp.finalUrl, pageHtml)) {
                return PortalEntry.ByodTemplate(
                    targetUrl = pageResp.finalUrl,
                    byodUrl = byodUrl,
                    shopIdE = shopIdE,
                    wlannasid = wlannasid,
                    resolvedMac = resolvedMac,
                )
            }
            val errInfo = decodeErrorInfoParam(pageResp.finalUrl)
            val compactHtml = pageHtml.replace(Regex("\\s+"), " ").trim()
            val note = buildString {
                append("byodTarget->${pageResp.finalUrl.encodedPath}")
                if (errInfo.isNotEmpty()) append("(errorinfo=$errInfo)")
            }
            diagNotes.add(note)
            logChunked("BYOD 目标页 (${pageResp.finalUrl.encodedPath}, ${pageResp.body.size}B)", compactHtml, 4500)
            inspectTemplateScripts(pageResp.finalUrl, pageHtml)

            val nextUrl = ConnectivityClient.extractHtmlOrJsRedirect(pageResp.finalUrl, pageHtml)
                ?: break
            if (nextUrl == pageResp.finalUrl.toString()) break
            pageResp = runCatching {
                http.getFollowingRedirects(
                    rawUrl = nextUrl,
                    setReferrer = true,
                    browserHeaders = true,
                    noCache = true,
                    useProbeTimeout = true,
                )
            }.getOrNull() ?: break
        }
        return null
    }

    private fun logChunked(prefix: String, text: String, maxChars: Int) {
        val limited = text.take(maxChars)
        if (limited.isEmpty()) return
        val chunkSize = 1500
        val total = (limited.length + chunkSize - 1) / chunkSize
        for (i in 0 until total) {
            val part = limited.substring(i * chunkSize, minOf((i + 1) * chunkSize, limited.length))
            onDiagnostic("$prefix (${i + 1}/$total): $part")
        }
    }

    private fun inspectTemplateScripts(baseUrl: HttpUrl, html: String) {
        val scriptRe = Regex("(?is)<script[^>]+src\\s*=\\s*[\"']([^\"']+)[\"']")
        val urls = scriptRe.findAll(html)
            .mapNotNull { it.groupValues.getOrNull(1)?.trim() }
            .filter { src ->
                val lower = src.lowercase()
                !lower.contains("jquery") &&
                    !lower.contains("axios") &&
                    !lower.contains("zh_cn") &&
                    !lower.contains("en_us") &&
                    !lower.contains("i18n") &&
                    !lower.contains("pui") &&
                    !lower.contains("bootstrap") &&
                    !lower.contains("layer")
            }
            .mapNotNull { baseUrl.resolve(it) }
            .distinct()
            .toList()

        for (u in urls) {
            val resp = runCatching {
                http.getFollowingRedirects(
                    rawUrl = u.toString(),
                    setReferrer = true,
                    browserHeaders = true,
                    noCache = true,
                    useProbeTimeout = true,
                )
            }.getOrNull() ?: continue
            if (resp.statusCode in 200..299 && resp.body.isNotEmpty()) {
                val compact = String(resp.body, Charsets.UTF_8).replace(Regex("\\s+"), " ").trim()
                logChunked("BYOD 模板脚本 ${u.encodedPath} (${resp.body.size}B)", compact, 7500)
            }
        }
    }

    private fun tryForwardedPortalUrls(
        configuredUrl: HttpUrl,
        byodUrl: HttpUrl,
        diagNotes: MutableList<String>,
    ): PortalEntry? {
        val forwardedUrls = buildForwardedPortalUrls(configuredUrl, byodUrl)
        for (fwd in forwardedUrls) {
            var fwdResp = runCatching {
                http.getFollowingRedirects(
                    rawUrl = fwd.toString(),
                    setReferrer = true,
                    browserHeaders = true,
                    noCache = true,
                    useProbeTimeout = true,
                )
            }.onFailure { err ->
                diagNotes.add("${fwd.encodedPath}->ERR(${err.message})")
            }.getOrNull() ?: continue

            for (hop in 0..2) {
                if (fwdResp.statusCode !in 200..299) {
                    diagNotes.add("${fwd.encodedPath}->HTTP ${fwdResp.statusCode}")
                    break
                }
                val fwdHtml = String(fwdResp.body, Charsets.UTF_8)
                if (ConnectivityClient.isStandalonePortal(fwdResp.finalUrl, fwdHtml)) {
                    return PortalEntry.ClassicForm(fwdResp.finalUrl, fwdHtml)
                }
                val errInfo = decodeErrorInfoParam(fwdResp.finalUrl)
                val note = buildString {
                    append("${fwd.encodedPath}->${fwdResp.finalUrl.encodedPath}")
                    if (errInfo.isNotEmpty()) append("(errorinfo=$errInfo)")
                }
                diagNotes.add(note)

                val nextUrl = ConnectivityClient.extractHtmlOrJsRedirect(fwdResp.finalUrl, fwdHtml)
                    ?: break
                if (nextUrl == fwdResp.finalUrl.toString()) break
                fwdResp = runCatching {
                    http.getFollowingRedirects(
                        rawUrl = nextUrl,
                        setReferrer = true,
                        browserHeaders = true,
                        noCache = true,
                        useProbeTimeout = true,
                    )
                }.getOrNull() ?: break
            }
        }
        return null
    }

    private fun decodeErrorInfoParam(url: HttpUrl): String {
        val raw = url.queryParameter("errorinfo")?.trim().orEmpty()
        if (raw.isEmpty()) return ""
        return runCatching {
            val pad = (4 - raw.length % 4) % 4
            val b64 = raw + "=".repeat(pad)
            val decoded = String(Base64.getDecoder().decode(b64), Charsets.UTF_8)
            runCatching { URLDecoder.decode(decoded, "UTF-8") }.getOrDefault(decoded)
        }.getOrDefault(raw.take(80))
    }

    private fun buildForwardedPortalUrls(configuredUrl: HttpUrl, byodUrl: HttpUrl): List<HttpUrl> {
        val query = byodUrl.encodedQuery
        val basePath = configuredUrl.encodedPath.trimEnd('/')
        val paths = listOf(
            "$basePath/",
            "$basePath/index_default.jsp",
            "$basePath/login.jsp",
        ).distinct()

        return paths.mapNotNull { path ->
            val builder = configuredUrl.newBuilder().encodedPath(path)
            if (!query.isNullOrBlank()) {
                builder.encodedQuery(query)
                val userIp = byodUrl.queryParameter("userip")
                if (!userIp.isNullOrBlank() && byodUrl.queryParameter("wlanuserip").isNullOrBlank()) {
                    builder.addQueryParameter("wlanuserip", userIp)
                }
            }
            runCatching { builder.build() }.getOrNull()
        }
    }

    private fun isByodTemplatePage(url: HttpUrl, html: String): Boolean {
        val path = url.encodedPath.lowercase()
        val lower = html.lowercase()
        return path.contains("/byod/view/") ||
            lower.contains("templatepc.js") ||
            lower.contains("id_authentication")
    }

    private fun JsonObject.str(key: String): String {
        val el = this[key] ?: return ""
        if (el is JsonNull) return ""
        return (el as? JsonPrimitive)?.contentOrNull ?: el.toString().trim('"')
    }

    companion object {
        fun imcByodBase64WithChinese(input: String): String {
            val escaped = buildString {
                for (ch in input) {
                    val code = ch.code
                    when {
                        ch == '\\' -> append("\\\\")
                        code <= 0xFF -> append(ch)
                        else -> append("\\u%04X".format(code))
                    }
                }
            }
            return Base64.getEncoder().encodeToString(escaped.toByteArray(Charsets.ISO_8859_1))
        }
    }
}
