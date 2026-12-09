package com.esurfing.dialer.core.protocol

import java.security.SecureRandom
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap

class DialerState {
    @Volatile var logged: Boolean = false
    @Volatile var clientId: String = ""
    @Volatile var algoId: String = ProtocolConstants.INITIAL_ALGO_ID
    @Volatile var mac: String = ""
    @Volatile var hostName: String = ""
    @Volatile var userAgent: String = ProtocolConstants.DEFAULT_USER_AGENT

    @Volatile var ticket: String = ""
    @Volatile var userIp: String = ""
    @Volatile var acIp: String = ""

    @Volatile var schoolId: String = ""
    @Volatile var domain: String = ""
    @Volatile var area: String = ""

    @Volatile var ticketUrl: String = ""
    @Volatile var authUrl: String = ""
    @Volatile var lastCaptiveRedirectUrl: String = ""

    private val extraCfgUrls = ConcurrentHashMap<String, String>()

    fun setExtraCfgUrl(key: String, value: String) {
        extraCfgUrls[key] = value
    }

    fun getExtraCfgUrl(key: String): String = extraCfgUrls[key].orEmpty()

    fun clearExtraCfgUrls() {
        extraCfgUrls.clear()
    }

    fun initRandomIdentity(defaultUserAgent: String) {
        clientId = randomUuidLower()
        algoId = ProtocolConstants.INITIAL_ALGO_ID
        mac = randomMac()
        hostName = randomHostName(10)
        userAgent = defaultUserAgent.ifBlank { ProtocolConstants.DEFAULT_USER_AGENT }
    }

    fun rotateClientId(): String {
        val next = randomUuidLower()
        clientId = next
        return next
    }

    companion object {
        private val secureRandom = SecureRandom()
        private const val HOST_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        private val CST8_ZONE: ZoneOffset = ZoneOffset.ofHours(8)
        private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

        fun nowCst8String(instant: Instant = Instant.now()): String =
            TIME_FMT.format(instant.atOffset(CST8_ZONE))

        fun nowUtcString(instant: Instant = Instant.now()): String =
            TIME_FMT.format(instant.atOffset(ZoneOffset.UTC))

        fun randomUuidLower(): String {
            val b = ByteArray(16)
            secureRandom.nextBytes(b)
            b[6] = ((b[6].toInt() and 0x0F) or 0x40).toByte()
            b[8] = ((b[8].toInt() and 0x3F) or 0x80).toByte()
            val hex = b.joinToString("") { "%02x".format(it) }
            return "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20, 32)}"
        }

        fun randomMac(): String {
            val b = ByteArray(6)
            secureRandom.nextBytes(b)
            b[0] = (b[0].toInt() and 0xFE).toByte()
            return b.joinToString(":") { "%02x".format(it) }
        }

        fun randomHostName(length: Int): String = buildString(length) {
            repeat(length) {
                append(HOST_CHARS[secureRandom.nextInt(HOST_CHARS.length)])
            }
        }
    }
}
