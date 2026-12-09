package com.esurfing.dialer.core.crypto

import org.bouncycastle.crypto.engines.SM4Engine
import org.bouncycastle.crypto.modes.CBCBlockCipher
import org.bouncycastle.crypto.params.KeyParameter
import org.bouncycastle.crypto.params.ParametersWithIV

class Sm4CbcCipher(
    private val key: ByteArray,
    private val iv: ByteArray,
) : CipherInterface {
    override val algorithmName: String = "SM4-CBC"

    override fun encrypt(text: String): String {
        val data = CipherUtils.padZeroThenPkcs5String(text, BLOCK_SIZE)
        val out = process(forEncryption = true, input = data)
        return CipherUtils.encodeHexUpper(out)
    }

    override fun decrypt(hexText: String): String {
        val raw = CipherUtils.decodeHexString(hexText)
        if (raw.isEmpty() || raw.size % BLOCK_SIZE != 0) {
            throw IllegalArgumentException("invalid block size")
        }
        val dec = process(forEncryption = false, input = raw)
        val unpadded = CipherUtils.pkcs5Unpad(dec, BLOCK_SIZE)
        return String(CipherUtils.trimZeroSuffix(unpadded), Charsets.UTF_8)
    }

    private fun process(forEncryption: Boolean, input: ByteArray): ByteArray {
        val cipher = CBCBlockCipher.newInstance(SM4Engine())
        cipher.init(forEncryption, ParametersWithIV(KeyParameter(key), iv))
        val out = ByteArray(input.size)
        var offset = 0
        while (offset < input.size) {
            cipher.processBlock(input, offset, out, offset)
            offset += BLOCK_SIZE
        }
        return out
    }

    private companion object {
        const val BLOCK_SIZE = 16
    }
}
