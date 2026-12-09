package com.esurfing.dialer.core.protocol

import com.esurfing.dialer.core.crypto.CipherFactory
import com.esurfing.dialer.core.crypto.CipherInterface
import java.time.Instant

class SessionManager(private val state: DialerState) {
    @Volatile
    private var cipher: CipherInterface? = null

    @Volatile
    var isInitialized: Boolean = false
        private set

    @Volatile
    var isDynamic: Boolean = false
        private set

    val algorithmName: String
        get() = cipher?.algorithmName ?: "未协商"

    @Synchronized
    fun initialize(zsm: ByteArray) {
        reset()
        val algoId = parseAlgoId(zsm) ?: throw IllegalArgumentException("invalid zsm data")
        val impl = CipherFactory.create(algoId)
        state.algoId = algoId
        cipher = impl
        isDynamic = false
        isInitialized = true
    }

    @Synchronized
    fun initializeDynamicModule(module: ByteArray) {
        reset()
        val aid = parseDynamicModule(module)
        val impl = CipherFactory.create(aid)
        state.algoId = aid
        cipher = impl
        isDynamic = true
        isInitialized = true
    }

    @Synchronized
    fun restore(algoId: String, dynamic: Boolean) {
        reset()
        val impl = CipherFactory.create(algoId)
        state.algoId = algoId
        cipher = impl
        isDynamic = dynamic
        isInitialized = true
    }

    @Synchronized
    fun reset() {
        isInitialized = false
        cipher = null
        isDynamic = false
    }

    fun encrypt(text: String, nowUtc: Instant = Instant.now()): String {
        val active = cipher
        if (!isInitialized || active == null) {
            throw IllegalStateException("session not initialized")
        }
        val payload = if (isDynamic) normalizeNativePayload(text, nowUtc) else text
        return active.encrypt(payload)
    }

    fun decrypt(hex: String): String {
        val active = cipher
        if (!isInitialized || active == null) {
            throw IllegalStateException("session not initialized")
        }
        return active.decrypt(hex)
    }

    companion object {
        private val LOCAL_TIME_REGEX = Regex("<local-time>.*?</local-time>", setOf(RegexOption.DOT_MATCHES_ALL))

        fun normalizeNativePayload(text: String, nowUtc: Instant = Instant.now()): String {
            var out = text.replaceFirst("?>\n<request>", "?><request>")
            val utcTime = DialerState.nowUtcString(nowUtc)
            out = LOCAL_TIME_REGEX.replace(out, "<local-time>$utcTime</local-time>")
            if (out.contains("</request>") && !out.contains("<sysinfo>")) {
                out = out.replaceFirst("</request>", "${ProtocolConstants.NATIVE_SYSINFO}</request>")
            }
            return out
        }

        fun parseAlgoId(zsm: ByteArray): String? {
            if (zsm.size < 4) return null
            var pos = 4
            val keyLen = zsm[3].toInt() and 0xFF
            if (pos + keyLen > zsm.size) return null
            pos += keyLen
            if (pos >= zsm.size) return null
            val algoLen = zsm[pos].toInt() and 0xFF
            pos++
            if (pos + algoLen > zsm.size) return null
            return String(zsm, pos, algoLen, Charsets.UTF_8)
        }

        fun parseDynamicModule(module: ByteArray): String {
            if (module.size < 4) {
                throw IllegalArgumentException("invalid dynamic zsm module: short header")
            }
            val keyLen = module[3].toInt() and 0xFF
            val aidLenPos = 4 + keyLen
            if (aidLenPos >= module.size) {
                throw IllegalArgumentException("invalid dynamic zsm module: key length")
            }
            val aidLen = module[aidLenPos].toInt() and 0xFF
            val aidPos = aidLenPos + 1
            val metaEnd = aidPos + aidLen
            if (metaEnd + 9 > module.size) {
                throw IllegalArgumentException("invalid dynamic zsm module: aid length")
            }
            val prop0 = module[metaEnd].toInt() and 0xFF
            val packed = ((module[metaEnd + 5].toInt() and 0xFF)) or
                ((module[metaEnd + 6].toInt() and 0xFF) shl 8) or
                ((module[metaEnd + 7].toInt() and 0xFF) shl 16) or
                ((module[metaEnd + 8].toInt() and 0xFF) shl 24)
            val variant = packed ushr 28
            val decodedSize = packed and 0x0FFF_FFFF
            if (prop0 >= 225 || decodedSize == 0 || decodedSize > 0x0800_0000 || variant > 3) {
                throw IllegalArgumentException("invalid dynamic zsm module: variant=$variant size=$decodedSize")
            }
            return String(module, aidPos, aidLen, Charsets.UTF_8)
        }
    }
}
