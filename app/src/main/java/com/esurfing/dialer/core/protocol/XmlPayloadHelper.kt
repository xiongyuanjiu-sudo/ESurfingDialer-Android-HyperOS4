package com.esurfing.dialer.core.protocol

import com.esurfing.dialer.core.crypto.CipherUtils

object XmlPayloadHelper {
    fun buildTicketPayload(state: DialerState): String =
        """<?xml version="1.0" encoding="utf-8"?>
<request>
    <user-agent>${state.userAgent}</user-agent>
    <client-id>${state.clientId}</client-id>
    <local-time>${DialerState.nowCst8String()}</local-time>
    <host-name>${state.hostName}</host-name>
    <ipv4>${state.userIp}</ipv4>
    <ipv6></ipv6>
    <mac>${state.mac}</mac>
    <ostag>${state.hostName}</ostag>
    <gwip>${state.acIp}</gwip>
</request>"""

    fun buildLoginPayload(state: DialerState, user: String, password: String, smsCode: String): String {
        val verify = if (smsCode.trim().isNotEmpty()) "<verify>${smsCode.trim()}</verify>" else ""
        return """<?xml version="1.0" encoding="utf-8"?>
<request>
    <user-agent>${state.userAgent}</user-agent>
    <client-id>${state.clientId}</client-id>
    <ticket>${state.ticket}</ticket>
    <local-time>${DialerState.nowCst8String()}</local-time>
    <userid>$user</userid>
    <passwd>$password</passwd>
    $verify
</request>"""
    }

    fun buildHeartbeatPayload(state: DialerState, ticket: String = state.ticket): String =
        """<?xml version="1.0" encoding="utf-8"?>
<request>
    <user-agent>${state.userAgent}</user-agent>
    <client-id>${state.clientId}</client-id>
    <local-time>${DialerState.nowCst8String()}</local-time>
    <host-name>${state.hostName}</host-name>
    <ipv4>${state.userIp}</ipv4>
    <ticket>$ticket</ticket>
    <ipv6></ipv6>
    <mac>${state.mac}</mac>
    <ostag>${state.hostName}</ostag>
</request>"""

    fun buildTermPayload(state: DialerState): String = buildHeartbeatPayload(state, state.ticket)

    fun extractBetweenTags(input: String, startTag: String, endTag: String): String {
        val start = input.indexOf(startTag)
        if (start == -1) return ""
        val contentStart = start + startTag.length
        val end = input.indexOf(endTag, contentStart)
        if (end == -1) return ""
        return input.substring(contentStart, end)
    }

    /**
     * Case-insensitive XML tag text extractor matching Go's extractTag semantics:
     * captures text inside the first matching <tag>...</tag> (including nested child text),
     * unescapes standard XML entities, and collapses whitespace runs into single spaces.
     */
    fun extractTag(input: String, tag: String): String {
        val pattern = Regex(
            "<(?:[A-Za-z0-9_-]+:)?${Regex.escape(tag)}(?:\\s[^>]*)?>(.*?)</(?:[A-Za-z0-9_-]+:)?${Regex.escape(tag)}>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        val match = pattern.find(input) ?: return ""
        val inner = match.groupValues[1]
            .replace(Regex("<!\\[CDATA\\[(.*?)]]>", RegexOption.DOT_MATCHES_ALL), "$1")
            .replace(Regex("<[^>]+>"), " ")
        val unescaped = unescapeXmlEntities(inner)
        return unescaped.trim().replace(Regex("\\s+"), " ")
    }

    fun summarizeLoginFailure(response: String): String {
        val tags = listOf(
            "error-code", "errorcode", "code", "result-code", "result",
            "message", "error-message", "description", "reason",
        )
        val seen = LinkedHashSet<String>()
        val fields = mutableListOf<String>()
        for (tag in tags) {
            val value = sanitizeDiagnosticField(extractTag(response, tag))
            if (value.isEmpty()) continue
            val entry = "$tag=$value"
            if (seen.add(entry)) {
                fields.add(entry)
            }
        }
        val bytes = response.toByteArray(Charsets.UTF_8)
        val sha = CipherUtils.sha256HexLower(bytes)
        return if (fields.isEmpty()) {
            "login response missing keep-url: bytes=${bytes.size} sha256=$sha"
        } else {
            "login rejected: ${fields.joinToString(", ")}; bytes=${bytes.size} sha256=$sha"
        }
    }

    fun sanitizeDiagnosticField(value: String): String {
        val cleaned = buildString {
            for (ch in value.trim()) {
                if (ch.code >= 0x20 && ch.code != 0x7F) append(ch)
            }
        }.replace(Regex("\\s+"), " ")
        return if (cleaned.length > 160) cleaned.substring(0, 160) + "..." else cleaned
    }

    fun unescapeXmlEntities(input: String): String = input
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&#39;", "'")
}
