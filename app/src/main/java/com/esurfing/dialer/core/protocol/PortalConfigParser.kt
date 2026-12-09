package com.esurfing.dialer.core.protocol

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.net.URLDecoder
import java.util.Base64

data class PortalConfig(
    val authUrl: String,
    val ticketUrl: String,
    val funcfg: Map<String, String>,
)

data class PortalLoginResult(
    val errorNumber: String,
    val portalLink: String,
    val errorCode: String,
    val errorDescription: String,
)

object PortalConfigParser {
    private val json = Json { ignoreUnknownKeys = true }

    private val authRe = Regex("<auth-url>(.*?)</auth-url>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val ticketRe = Regex("<ticket-url>(.*?)</ticket-url>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val funcfgRe = Regex("<funcfg[^>]*>(.*?)</funcfg>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val itemRe = Regex("<([A-Za-z0-9_-]+)\\b([^>]*)>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val attrRe = Regex("\\b(enable|url)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    private val inputTagRe = Regex("<input\\b[^>]*>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val inputAttrRe = Regex("([a-zA-Z_:][a-zA-Z0-9_.:-]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'=<>`]+))", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    fun parsePortalConfig(raw: String): PortalConfig {
        val authUrl = authRe.find(raw)?.groupValues?.get(1)?.let(::cleanPortalValue).orEmpty()
        val ticketUrl = ticketRe.find(raw)?.groupValues?.get(1)?.let(::cleanPortalValue).orEmpty()
        val funcfg = LinkedHashMap<String, String>()

        val block = funcfgRe.find(raw)?.groupValues?.get(1)
        if (block != null) {
            for (item in itemRe.findAll(block)) {
                val tag = item.groupValues[1].trim()
                val attrs = HashMap<String, String>()
                for (attr in attrRe.findAll(item.groupValues[2])) {
                    val value = attr.groupValues[2].ifEmpty { attr.groupValues[3] }
                    attrs[attr.groupValues[1].lowercase()] = value
                }
                val url = cleanPortalValue(attrs["url"].orEmpty())
                if (tag.isNotEmpty() && attrs["enable"] == "1" && url.isNotEmpty()) {
                    funcfg[tag] = url
                }
            }
        }
        return PortalConfig(authUrl = authUrl, ticketUrl = ticketUrl, funcfg = funcfg)
    }

    fun cleanPortalValue(value: String): String {
        var out = XmlPayloadHelper.unescapeXmlEntities(value).trim()
        if (out.startsWith("<![CDATA[")) out = out.removePrefix("<![CDATA[")
        if (out.endsWith("]]>")) out = out.removeSuffix("]]>")
        return out.trim()
    }

    fun parsePortalHiddenFields(rawHtml: String): MutableMap<String, String> {
        val values = LinkedHashMap<String, String>()
        for (tag in inputTagRe.findAll(rawHtml)) {
            val attrs = HashMap<String, String>()
            for (match in inputAttrRe.findAll(tag.value)) {
                val value = match.groupValues[2]
                    .ifEmpty { match.groupValues[3] }
                    .ifEmpty { match.groupValues[4] }
                attrs[match.groupValues[1].lowercase()] = XmlPayloadHelper.unescapeXmlEntities(value)
            }
            val name = attrs["name"]?.trim().orEmpty()
            if (name.isNotEmpty()) {
                values[name] = attrs["value"].orEmpty()
            }
        }
        return values
    }

    fun decodePortalResponse(data: ByteArray): PortalLoginResult {
        var encoded = String(data, Charsets.UTF_8).trim()
        if (encoded.isEmpty()) {
            throw IllegalArgumentException("empty portal login response")
        }
        val pad = (4 - encoded.length % 4) % 4
        if (pad > 0) encoded += "=".repeat(pad)

        val decodedBytes = try {
            Base64.getDecoder().decode(encoded)
        } catch (_: IllegalArgumentException) {
            Base64.getUrlDecoder().decode(encoded.trimEnd('='))
        }
        val unescaped = URLDecoder.decode(String(decodedBytes, Charsets.UTF_8), "UTF-8")
        val obj = json.parseToJsonElement(unescaped) as? JsonObject
            ?: throw IllegalArgumentException("invalid portal login response JSON")

        val errorNumber = obj.stringField("errorNumber")
        val portalLink = obj.stringField("portalLink")
        val errorCodeKey = obj.stringField("e_c")
        val errorDescKey = obj.stringField("e_d")

        val errorCode = if (errorCodeKey.isNotEmpty()) {
            XmlPayloadHelper.sanitizeDiagnosticField(XmlPayloadHelper.unescapeXmlEntities(obj.stringField(errorCodeKey)))
        } else {
            ""
        }
        val errorDesc = if (errorDescKey.isNotEmpty()) {
            XmlPayloadHelper.sanitizeDiagnosticField(XmlPayloadHelper.unescapeXmlEntities(obj.stringField(errorDescKey)))
        } else {
            ""
        }

        return PortalLoginResult(
            errorNumber = errorNumber,
            portalLink = portalLink,
            errorCode = errorCode,
            errorDescription = errorDesc,
        )
    }

    private fun JsonObject.stringField(key: String): String {
        val elem = this[key] ?: return ""
        return (elem as? JsonPrimitive)?.contentOrNull ?: elem.toString().trim('"')
    }
}
