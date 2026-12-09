package com.esurfing.dialer.core.crypto

import java.security.MessageDigest

object CipherUtils {
    private val HEX_UPPER = "0123456789ABCDEF".toCharArray()
    private val HEX_LOWER = "0123456789abcdef".toCharArray()

    fun padZeroString(text: String, blockSize: Int): ByteArray {
        val raw = text.toByteArray(Charsets.UTF_8)
        var length = raw.size
        if (blockSize > 0 && length % blockSize != 0) {
            length += blockSize - (length % blockSize)
        }
        val out = ByteArray(length)
        System.arraycopy(raw, 0, out, 0, raw.size)
        return out
    }

    fun padZeroThenPkcs5String(text: String, blockSize: Int): ByteArray {
        val raw = text.toByteArray(Charsets.UTF_8)
        var zeroPaddedLength = raw.size
        if (zeroPaddedLength % blockSize != 0) {
            zeroPaddedLength += blockSize - (zeroPaddedLength % blockSize)
        }
        val out = ByteArray(zeroPaddedLength + blockSize)
        System.arraycopy(raw, 0, out, 0, raw.size)
        for (i in zeroPaddedLength until out.size) {
            out[i] = blockSize.toByte()
        }
        return out
    }

    fun pkcs5Unpad(data: ByteArray, blockSize: Int): ByteArray {
        if (data.isEmpty() || data.size % blockSize != 0) {
            throw IllegalArgumentException("invalid padding length")
        }
        val padLen = data[data.size - 1].toInt() and 0xFF
        if (padLen == 0 || padLen > blockSize) {
            throw IllegalArgumentException("invalid padding length")
        }
        for (i in (data.size - padLen) until data.size) {
            if ((data[i].toInt() and 0xFF) != padLen) {
                throw IllegalArgumentException("invalid padding bytes")
            }
        }
        return data.copyOf(data.size - padLen)
    }

    fun trimZeroSuffix(data: ByteArray): ByteArray {
        var end = data.size
        while (end > 0 && data[end - 1].toInt() == 0) {
            end--
        }
        return data.copyOf(end)
    }

    fun decodeHexString(input: String): ByteArray {
        val clean = input.trim()
        if (clean.length % 2 != 0) {
            throw IllegalArgumentException("odd hex length: ${clean.length}")
        }
        val out = ByteArray(clean.length / 2)
        for (i in out.indices) {
            val hi = Character.digit(clean[i * 2], 16)
            val lo = Character.digit(clean[i * 2 + 1], 16)
            if (hi < 0 || lo < 0) {
                throw IllegalArgumentException("invalid hex character at index ${i * 2}")
            }
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    fun encodeHexUpper(data: ByteArray): String {
        val chars = CharArray(data.size * 2)
        for (i in data.indices) {
            val v = data[i].toInt() and 0xFF
            chars[i * 2] = HEX_UPPER[v ushr 4]
            chars[i * 2 + 1] = HEX_UPPER[v and 0x0F]
        }
        return String(chars)
    }

    fun encodeHexLower(data: ByteArray): String {
        val chars = CharArray(data.size * 2)
        for (i in data.indices) {
            val v = data[i].toInt() and 0xFF
            chars[i * 2] = HEX_LOWER[v ushr 4]
            chars[i * 2 + 1] = HEX_LOWER[v and 0x0F]
        }
        return String(chars)
    }

    fun md5HexLower(text: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8))
        return encodeHexLower(digest)
    }

    fun md5HexUpper(text: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8))
        return encodeHexUpper(digest)
    }

    fun sha256HexLower(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return encodeHexLower(digest)
    }
}
