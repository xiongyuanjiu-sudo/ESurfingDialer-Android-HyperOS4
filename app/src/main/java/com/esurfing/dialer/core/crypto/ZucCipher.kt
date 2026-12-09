package com.esurfing.dialer.core.crypto

import org.bouncycastle.crypto.engines.Zuc128Engine
import org.bouncycastle.crypto.params.KeyParameter
import org.bouncycastle.crypto.params.ParametersWithIV

class ZucCipher(
    private val key: ByteArray,
    private val iv: ByteArray,
) : CipherInterface {
    override val algorithmName: String = "ZUC-128"

    override fun encrypt(text: String): String {
        val data = CipherUtils.padZeroString(text, 4)
        val out = process(data)
        return CipherUtils.encodeHexUpper(out)
    }

    override fun decrypt(hexText: String): String {
        val raw = CipherUtils.decodeHexString(hexText)
        val out = process(raw)
        return String(CipherUtils.trimZeroSuffix(out), Charsets.UTF_8)
    }

    private fun process(input: ByteArray): ByteArray {
        val engine = Zuc128Engine()
        engine.init(true, ParametersWithIV(KeyParameter(key), iv))
        val out = ByteArray(input.size)
        engine.processBytes(input, 0, input.size, out, 0)
        return out
    }
}
