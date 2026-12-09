package com.esurfing.dialer.core.crypto

import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class DesEdeCbcCipher(
    key1: ByteArray,
    key2: ByteArray,
    iv: ByteArray,
) : CipherInterface {
    override val algorithmName: String = "3DES-CBC"

    private val keySpec1 = SecretKeySpec(key1, "DESede")
    private val keySpec2 = SecretKeySpec(key2, "DESede")
    private val ivSpec = IvParameterSpec(iv)

    override fun encrypt(text: String): String {
        val data = CipherUtils.padZeroString(text, 16)
        val c1 = Cipher.getInstance("DESede/CBC/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, keySpec1, ivSpec)
        }
        val step1 = c1.doFinal(data)
        val c2 = Cipher.getInstance("DESede/CBC/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, keySpec2, ivSpec)
        }
        val step2 = c2.doFinal(step1)
        return CipherUtils.encodeHexUpper(step2)
    }

    override fun decrypt(hexText: String): String {
        val raw = CipherUtils.decodeHexString(hexText)
        if (raw.size % 8 != 0) {
            throw IllegalArgumentException("invalid block size")
        }
        val c2 = Cipher.getInstance("DESede/CBC/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, keySpec2, ivSpec)
        }
        val step1 = c2.doFinal(raw)
        val c1 = Cipher.getInstance("DESede/CBC/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, keySpec1, ivSpec)
        }
        val plain = c1.doFinal(step1)
        return String(CipherUtils.trimZeroSuffix(plain), Charsets.UTF_8)
    }
}
