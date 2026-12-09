package com.esurfing.dialer.core.crypto

import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class AesCbcCipher(
    key1: ByteArray,
    key2: ByteArray,
    private val iv: ByteArray,
) : CipherInterface {
    override val algorithmName: String = "AES-CBC"

    private val keySpec1 = SecretKeySpec(key1, "AES")
    private val keySpec2 = SecretKeySpec(key2, "AES")
    private val ivSpec = IvParameterSpec(iv)

    override fun encrypt(text: String): String {
        val raw = text.toByteArray(Charsets.UTF_8)
        var paddedLen = raw.size
        if (paddedLen % BLOCK_SIZE != 0) {
            paddedLen += BLOCK_SIZE - (paddedLen % BLOCK_SIZE)
        }
        val out = ByteArray(2 * BLOCK_SIZE + paddedLen)
        System.arraycopy(iv, 0, out, 0, BLOCK_SIZE)
        System.arraycopy(iv, 0, out, BLOCK_SIZE, BLOCK_SIZE)
        System.arraycopy(raw, 0, out, 2 * BLOCK_SIZE, raw.size)

        val c1 = Cipher.getInstance("AES/CBC/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, keySpec1, ivSpec)
        }
        val step1 = c1.doFinal(out, 2 * BLOCK_SIZE, paddedLen)
        System.arraycopy(step1, 0, out, 2 * BLOCK_SIZE, step1.size)

        val c2 = Cipher.getInstance("AES/CBC/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, keySpec2, ivSpec)
        }
        val step2 = c2.doFinal(out, BLOCK_SIZE, BLOCK_SIZE + paddedLen)
        System.arraycopy(step2, 0, out, BLOCK_SIZE, step2.size)

        return CipherUtils.encodeHexUpper(out)
    }

    override fun decrypt(hexText: String): String {
        val raw = CipherUtils.decodeHexString(hexText)
        if (raw.size < 2 * BLOCK_SIZE || raw.size % BLOCK_SIZE != 0) {
            throw IllegalArgumentException("ciphertext too short or invalid block size")
        }
        val c2 = Cipher.getInstance("AES/CBC/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, keySpec2, ivSpec)
        }
        val r1 = c2.doFinal(raw, BLOCK_SIZE, raw.size - BLOCK_SIZE)
        if (r1.size < BLOCK_SIZE) {
            throw IllegalArgumentException("ciphertext too short")
        }
        val c1 = Cipher.getInstance("AES/CBC/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, keySpec1, ivSpec)
        }
        val r2 = c1.doFinal(r1, BLOCK_SIZE, r1.size - BLOCK_SIZE)
        return String(CipherUtils.trimZeroSuffix(r2), Charsets.UTF_8)
    }

    private companion object {
        const val BLOCK_SIZE = 16
    }
}
