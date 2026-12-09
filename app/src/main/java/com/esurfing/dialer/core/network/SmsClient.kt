package com.esurfing.dialer.core.network

import com.esurfing.dialer.core.crypto.CipherUtils
import com.esurfing.dialer.core.protocol.DialerState
import com.esurfing.dialer.core.protocol.ProtocolConstants
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class SmsClient(
    private val state: DialerState,
    private val http: DialerHttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class SmsRequest(
        val schoolid: String,
        val username: String,
        val timestamp: String,
        val authenticator: String,
    )

    @Serializable
    private data class SmsResponse(
        val rescode: String = "",
    )

    fun checkVerifyCodeStatus(username: String): Boolean =
        requestVerifyCode(username, "QueryVerificateCodeStatus", "11062000")

    fun getVerifyCode(username: String): Boolean =
        requestVerifyCode(username, "QueryAuthCode", "0")

    private fun requestVerifyCode(username: String, reqType: String, successCode: String): Boolean {
        val url = state.getExtraCfgUrl(reqType).trim()
        if (url.isEmpty()) return false

        val timestamp = System.currentTimeMillis().toString()
        val schoolId = state.schoolId
        val token = CipherUtils.md5HexUpper(schoolId + timestamp + ProtocolConstants.AUTH_KEY)
        val payload = json.encodeToString(
            SmsRequest(
                schoolid = schoolId,
                username = username,
                timestamp = timestamp,
                authenticator = token,
            ),
        )
        return try {
            val resp = http.postFollowingRedirects(
                rawUrl = url,
                payload = payload,
                contentType = "application/json",
                includeCommonCctpHeaders = false,
                extraHeaders = mapOf(
                    "User-Agent" to ProtocolConstants.DEFAULT_USER_AGENT,
                    "Accept" to "okhttp/3.4.1",
                ),
            )
            if (resp.statusCode !in 200..299) return false
            val parsed = json.decodeFromString<SmsResponse>(String(resp.body, Charsets.UTF_8))
            parsed.rescode == successCode
        } catch (_: Exception) {
            false
        }
    }
}
