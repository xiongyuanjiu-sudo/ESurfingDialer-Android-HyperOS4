package com.esurfing.dialer.core.crypto

internal object ModXteaBase {
    private const val ROUNDS = 32
    private const val DELTA = 0x9E3779B9.toInt()

    fun encryptBlock(v0In: Int, v1In: Int, key: IntArray, out: IntArray) {
        var v0 = v0In
        var v1 = v1In
        var sum = 0
        for (i in 0 until ROUNDS) {
            v0 += (v1 xor sum) + key[sum and 3] + ((v1 shl 4) xor (v1 ushr 5))
            sum += DELTA
            v1 += key[(sum ushr 11) and 3] + (v0 xor sum) + ((v0 shl 4) xor (v0 ushr 5))
        }
        out[0] = v0
        out[1] = v1
    }

    fun decryptBlock(v0In: Int, v1In: Int, key: IntArray, out: IntArray) {
        var v0 = v0In
        var v1 = v1In
        var sum = ROUNDS * DELTA
        for (i in 0 until ROUNDS) {
            v1 -= key[(sum ushr 11) and 3] + (v0 xor sum) + ((v0 shl 4) xor (v0 ushr 5))
            sum -= DELTA
            v0 -= (v1 xor sum) + key[sum and 3] + ((v1 shl 4) xor (v1 ushr 5))
        }
        out[0] = v0
        out[1] = v1
    }

    fun getIntBE(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 24) or
            ((data[offset + 1].toInt() and 0xFF) shl 16) or
            ((data[offset + 2].toInt() and 0xFF) shl 8) or
            (data[offset + 3].toInt() and 0xFF)

    fun setIntBE(data: ByteArray, offset: Int, value: Int) {
        data[offset] = (value ushr 24).toByte()
        data[offset + 1] = (value ushr 16).toByte()
        data[offset + 2] = (value ushr 8).toByte()
        data[offset + 3] = value.toByte()
    }
}
